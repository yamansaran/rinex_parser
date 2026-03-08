package rinex;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Weighted Least Squares position solver for GPS + Galileo.
 * State vector: [X, Y, Z, cdt] (4 unknowns) or [X, Y, Z, cdt_GPS, cdt_GAL]
 * (5 unknowns when >= 2 satellites available from each constellation).
 *
 * Correction models are toggled via SolverSettings.
 * By default only satellite clock corrections are applied.
 */
public class PositionSolver {

    private static final int MAX_ITER = 15;
    private static final double CONV_THRESHOLD = 1e-4;
    private static final int WARMUP_ITERS = 3;

    public static class PosResult {
        public double x, y, z;
        public double lat, lon, alt;
        public double cdtGps;
        public double cdtGal;
        public int    numSatsUsed;
        public double pdop;
        public boolean converged;
        public double residualRms;

        @Override
        public String toString() {
            return String.format("LLA=(%.7f, %.7f, %.2f) ECEF=(%.3f, %.3f, %.3f) nSat=%d PDOP=%.2f RMS=%.2f",
                lat, lon, alt, x, y, z, numSatsUsed, pdop, residualRms);
        }
    }

    private final Map<String, List<Ephemeris>> ephMap;
    private double[] klobucharAlpha;
    private double[] klobucharBeta;
    private SolverSettings settings;

    public PositionSolver(Map<String, List<Ephemeris>> ephMap, SolverSettings settings) {
        this.ephMap = ephMap;
        this.settings = settings;
    }

    public void setKlobucharParams(double[] alpha, double[] beta) {
        this.klobucharAlpha = alpha;
        this.klobucharBeta = beta;
    }

    public PosResult solve(ObservationEpoch epoch) {
        PosResult result = new PosResult();
        result.converged = false;

        double tGps = epoch.gpsTimeOfWeek();
        double elevMaskRad = Math.toRadians(settings.elevMaskDeg);

        // Collect usable satellites (GPS + Galileo with valid pseudorange + ephemeris)
        List<SatObservation> usable = new ArrayList<>();
        for (SatObservation obs : epoch.observations) {
            if ((obs.system == 'G' || obs.system == 'E') && obs.hasL1Pseudorange()) {
                if (ephMap.containsKey(obs.id())) {
                    usable.add(obs);
                }
            }
        }

        if (usable.size() < 4) {
            System.err.println("  Not enough satellites with ephemeris: " + usable.size());
            return result;
        }

        long gpsCount = usable.stream().filter(o -> o.system == 'G').count();
        long galCount = usable.stream().filter(o -> o.system == 'E').count();
        boolean separateClocks = (gpsCount >= 2 && galCount >= 2);
        int nUnknowns = separateClocks ? 5 : 4;

        if (usable.size() < nUnknowns) {
            System.err.println("  Not enough observations (" + usable.size() + ") for " + nUnknowns + " unknowns");
            return result;
        }

        double[] state = new double[nUnknowns];

        for (int iter = 0; iter < MAX_ITER; iter++) {
            boolean warmup = (iter < WARMUP_ITERS);
            double rxNorm = Math.sqrt(state[0]*state[0] + state[1]*state[1] + state[2]*state[2]);
            boolean posValid = (rxNorm > 1e6);

            List<double[]> hRows = new ArrayList<>();
            List<Double> resList = new ArrayList<>();
            List<Double> wList = new ArrayList<>();

            for (SatObservation obs : usable) {
                Ephemeris eph = selectEphemeris(obs.id(), tGps);
                if (eph == null) continue;

                // Pseudorange selection
                double pseudorange;
                if (settings.enableIonoFree && obs.hasDualFreq()) {
                    pseudorange = obs.ionoFreePseudorange();
                } else {
                    pseudorange = obs.c1c;
                }

                // Satellite position + clock correction (always applied)
                SatPositionCalc.SatPosResult satPos = SatPositionCalc.compute(eph, tGps, pseudorange);
                if (!satPos.valid) continue;

                // Satellite clock correction (always on)
                double correctedPR = pseudorange + satPos.dtSat * Constants.C;

                double travelTime = correctedPR / Constants.C;

                // Sagnac / Earth rotation correction (optional)
                double[] satXYZ;
                if (settings.enableSagnac) {
                    satXYZ = SatPositionCalc.earthRotationCorrection(
                        new double[]{satPos.x, satPos.y, satPos.z}, travelTime);
                } else {
                    satXYZ = new double[]{satPos.x, satPos.y, satPos.z};
                }

                double dx = satXYZ[0] - state[0];
                double dy = satXYZ[1] - state[1];
                double dz = satXYZ[2] - state[2];
                double range = Math.sqrt(dx*dx + dy*dy + dz*dz);
                if (range < 1e3) continue;

                // Optional atmospheric corrections (only after warmup with valid position)
                double tropDelay = 0.0;
                double ionoDelay = 0.0;
                double elev = Math.toRadians(45.0);

                if (posValid && !warmup) {
                    elev = elevation(state[0], state[1], state[2], satXYZ);
                    if (elev < elevMaskRad) continue;

                    if (settings.enableTropo) {
                        double[] lla = ecefToLla(state[0], state[1], state[2]);
                        tropDelay = SatPositionCalc.troposphericDelay(elev, lla[2]);
                    }

                    if (settings.enableKlobuchar && !obs.hasDualFreq()) {
                        double[] lla = ecefToLla(state[0], state[1], state[2]);
                        double az = azimuth(state[0], state[1], state[2], satXYZ);
                        ionoDelay = SatPositionCalc.klobucharDelay(
                            Math.toRadians(lla[0]), Math.toRadians(lla[1]),
                            az, elev, tGps, klobucharAlpha, klobucharBeta);
                    }
                }

                int clkCol = (separateClocks && obs.system == 'E') ? 4 : 3;
                double cdt = state[clkCol];

                double res = correctedPR - range - cdt - tropDelay - ionoDelay;

                double[] hRow = new double[nUnknowns];
                hRow[0] = -dx / range;
                hRow[1] = -dy / range;
                hRow[2] = -dz / range;
                hRow[clkCol] = 1.0;

                double w;
                if (settings.enableElevWeighting && posValid && !warmup) {
                    w = Math.max(0.01, Math.pow(Math.sin(elev), 2));
                } else {
                    w = 1.0;
                }

                hRows.add(hRow);
                resList.add(res);
                wList.add(w);
            }

            int validCount = hRows.size();
            if (validCount < nUnknowns) {
                System.err.println("  Insufficient valid satellites at iter " + iter + ": " + validCount);
                return result;
            }

            double[][] Hv = hRows.toArray(new double[0][]);
            double[] resArr = resList.stream().mapToDouble(Double::doubleValue).toArray();

            Matrix Hm = new Matrix(Hv);
            Matrix Ht = Hm.transpose();
            Matrix W = new Matrix(validCount, validCount);
            for (int i = 0; i < validCount; i++) W.set(i, i, wList.get(i));

            try {
                Matrix HtW = Ht.multiply(W);
                Matrix N = HtW.multiply(Hm);
                Matrix Ninv = N.inverse();
                Matrix HtWr = HtW.multiply(Matrix.columnVector(resArr));
                double[] dxVec = Ninv.multiply(HtWr).toVector();

                for (int j = 0; j < nUnknowns; j++) state[j] += dxVec[j];

                double posDelta = Math.sqrt(dxVec[0]*dxVec[0] + dxVec[1]*dxVec[1] + dxVec[2]*dxVec[2]);

                if (posDelta < CONV_THRESHOLD && !warmup) {
                    result.converged = true;
                    result.numSatsUsed = validCount;
                    try {
                        Matrix Q = (Ht.multiply(Hm)).inverse();
                        result.pdop = Math.sqrt(Q.get(0,0) + Q.get(1,1) + Q.get(2,2));
                    } catch (Exception e) {
                        result.pdop = 99.9;
                    }
                    double[] postRes = Hm.multiplyVec(dxVec);
                    double ssq = 0;
                    for (int i = 0; i < validCount; i++) {
                        double pr = resArr[i] - postRes[i];
                        ssq += pr * pr;
                    }
                    result.residualRms = Math.sqrt(ssq / validCount);
                    break;
                }
            } catch (ArithmeticException e) {
                System.err.println("  Singular matrix at iteration " + iter + ": " + e.getMessage());
                return result;
            }
        }

        double rxNorm = Math.sqrt(state[0]*state[0] + state[1]*state[1] + state[2]*state[2]);
        if (!result.converged && rxNorm > 6e6) {
            result.converged = true;
            result.numSatsUsed = usable.size();
            result.pdop = 99.9;
            result.residualRms = 999.9;
        }

        result.x = state[0];
        result.y = state[1];
        result.z = state[2];
        result.cdtGps = state[3];
        result.cdtGal = separateClocks ? state[4] : state[3];

        double[] lla = ecefToLla(state[0], state[1], state[2]);
        result.lat = lla[0];
        result.lon = lla[1];
        result.alt = lla[2];

        return result;
    }

    private Ephemeris selectEphemeris(String satId, double tGps) {
        List<Ephemeris> list = ephMap.get(satId);
        if (list == null || list.isEmpty()) return null;

        Ephemeris best = null;
        double bestDt = Double.MAX_VALUE;
        for (Ephemeris eph : list) {
            double dt = Math.abs(tGps - eph.toe);
            if (dt > Constants.SECONDS_PER_WEEK / 2) dt = Constants.SECONDS_PER_WEEK - dt;
            if (dt < bestDt) { bestDt = dt; best = eph; }
        }
        return (bestDt > 14400) ? null : best;
    }

    private double elevation(double rx, double ry, double rz, double[] satXYZ) {
        double[] lla = ecefToLla(rx, ry, rz);
        double lat = Math.toRadians(lla[0]);
        double lon = Math.toRadians(lla[1]);

        double dx = satXYZ[0] - rx, dy = satXYZ[1] - ry, dz = satXYZ[2] - rz;
        double sinLat = Math.sin(lat), cosLat = Math.cos(lat);
        double sinLon = Math.sin(lon), cosLon = Math.cos(lon);

        double e = -sinLon*dx + cosLon*dy;
        double n = -sinLat*cosLon*dx - sinLat*sinLon*dy + cosLat*dz;
        double u =  cosLat*cosLon*dx + cosLat*sinLon*dy + sinLat*dz;

        return Math.atan2(u, Math.sqrt(e*e + n*n));
    }

    private double azimuth(double rx, double ry, double rz, double[] satXYZ) {
        double[] lla = ecefToLla(rx, ry, rz);
        double lat = Math.toRadians(lla[0]);
        double lon = Math.toRadians(lla[1]);

        double dx = satXYZ[0] - rx, dy = satXYZ[1] - ry, dz = satXYZ[2] - rz;
        double sinLat = Math.sin(lat), cosLat = Math.cos(lat);
        double sinLon = Math.sin(lon), cosLon = Math.cos(lon);

        double e = -sinLon*dx + cosLon*dy;
        double n = -sinLat*cosLon*dx - sinLat*sinLon*dy + cosLat*dz;

        return Math.atan2(e, n);
    }

    public static double[] ecefToLla(double x, double y, double z) {
        double a = Constants.WGS84_A;
        double e2 = Constants.WGS84_E2;
        double lon = Math.atan2(y, x);
        double p = Math.sqrt(x*x + y*y);

        if (p < 1.0 && Math.abs(z) < 1.0) return new double[]{0.0, 0.0, -a};

        double lat = Math.atan2(z, p * (1.0 - e2));
        double N = a, h = 0;
        for (int i = 0; i < 10; i++) {
            double sinLat = Math.sin(lat);
            N = a / Math.sqrt(1.0 - e2 * sinLat * sinLat);
            if (Math.abs(Math.cos(lat)) > 1e-10) {
                h = p / Math.cos(lat) - N;
            } else {
                h = Math.abs(z) / Math.abs(Math.sin(lat)) - N * (1.0 - e2);
            }
            lat = Math.atan2(z, p * (1.0 - e2 * N / (N + h)));
        }
        return new double[]{Math.toDegrees(lat), Math.toDegrees(lon), h};
    }
}