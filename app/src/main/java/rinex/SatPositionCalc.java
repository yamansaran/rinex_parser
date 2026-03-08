package rinex;

/**
 * Computes satellite ECEF position and clock correction from broadcast ephemeris.
 * Implements the Keplerian orbital model per IS-GPS-200 / Galileo ICD.
 */
public class SatPositionCalc {

    /**
     * Result of satellite position computation.
     */
    public static class SatPosResult {
        public double x, y, z;    // ECEF position [m]
        public double dtSat;      // satellite clock correction [s] (subtract from pseudorange)
        public boolean valid;

        public SatPosResult() { valid = false; }
    }

    /**
     * Compute satellite position and clock correction at the given GPS time.
     *
     * @param eph  broadcast ephemeris
     * @param tGps GPS time of week at signal reception [s]
     * @param pseudorange approximate pseudorange [m] (for signal travel time)
     * @return satellite position in ECEF and clock correction
     */
    public static SatPosResult compute(Ephemeris eph, double tGps, double pseudorange) {
        SatPosResult result = new SatPosResult();

        double mu = eph.mu();
        double A = eph.sqrtA * eph.sqrtA; // semi-major axis [m]

        if (A < 1e6) return result; // sanity check

        // Signal transmission time (approximate)
        double tTransmit = tGps - pseudorange / Constants.C;

        // Time from ephemeris reference epoch
        double tk = tTransmit - eph.toe;
        // Account for week crossovers
        if (tk > Constants.SECONDS_PER_WEEK / 2)  tk -= Constants.SECONDS_PER_WEEK;
        if (tk < -Constants.SECONDS_PER_WEEK / 2) tk += Constants.SECONDS_PER_WEEK;

        // --- Satellite clock correction ---
        double dt = tTransmit - eph.toc;
        if (dt > Constants.SECONDS_PER_WEEK / 2)  dt -= Constants.SECONDS_PER_WEEK;
        if (dt < -Constants.SECONDS_PER_WEEK / 2) dt += Constants.SECONDS_PER_WEEK;

        // Computed mean motion [rad/s]
        double n0 = Math.sqrt(mu / (A * A * A));
        double n = n0 + eph.deltaN;

        // Mean anomaly
        double M = eph.m0 + n * tk;

        // Solve Kepler's equation: E - e*sin(E) = M
        double E = M;
        for (int i = 0; i < 20; i++) {
            double dE = (M - E + eph.ecc * Math.sin(E)) / (1.0 - eph.ecc * Math.cos(E));
            E += dE;
            if (Math.abs(dE) < 1e-14) break;
        }

        // True anomaly
        double sinV = Math.sqrt(1.0 - eph.ecc * eph.ecc) * Math.sin(E) / (1.0 - eph.ecc * Math.cos(E));
        double cosV = (Math.cos(E) - eph.ecc) / (1.0 - eph.ecc * Math.cos(E));
        double v = Math.atan2(sinV, cosV);

        // Argument of latitude
        double phi = v + eph.omega;

        // Second harmonic perturbations
        double sin2phi = Math.sin(2.0 * phi);
        double cos2phi = Math.cos(2.0 * phi);

        double du = eph.cus * sin2phi + eph.cuc * cos2phi; // argument of latitude correction
        double dr = eph.crs * sin2phi + eph.crc * cos2phi; // radius correction
        double di = eph.cis * sin2phi + eph.cic * cos2phi; // inclination correction

        double u = phi + du;                       // corrected argument of latitude
        double r = A * (1.0 - eph.ecc * Math.cos(E)) + dr; // corrected radius
        double inc = eph.i0 + eph.iDot * tk + di; // corrected inclination

        // Position in orbital plane
        double xp = r * Math.cos(u);
        double yp = r * Math.sin(u);

        // Corrected longitude of ascending node
        double omega = eph.omega0 + (eph.omegaDot - Constants.OMEGA_E) * tk
                      - Constants.OMEGA_E * eph.toe;

        // ECEF coordinates
        double cosOmega = Math.cos(omega);
        double sinOmega = Math.sin(omega);
        double cosInc = Math.cos(inc);
        double sinInc = Math.sin(inc);

        result.x = xp * cosOmega - yp * cosInc * sinOmega;
        result.y = xp * sinOmega + yp * cosInc * cosOmega;
        result.z = yp * sinInc;

        // Relativistic correction
        double dtr = Constants.F_REL * eph.ecc * eph.sqrtA * Math.sin(E);

        // Satellite clock correction (positive = sat clock ahead, subtract from pseudorange)
        result.dtSat = eph.af0 + eph.af1 * dt + eph.af2 * dt * dt + dtr - eph.tgd;

        result.valid = true;
        return result;
    }

    /**
     * Apply Earth rotation correction (Sagnac effect) to satellite position.
     * Rotates satellite ECEF coordinates to account for Earth rotation
     * during signal travel time.
     *
     * @param satPos satellite position [x,y,z]
     * @param travelTime signal travel time [s]
     * @return corrected satellite position
     */
    public static double[] earthRotationCorrection(double[] satPos, double travelTime) {
        double angle = Constants.OMEGA_E * travelTime;
        double cosA = Math.cos(angle);
        double sinA = Math.sin(angle);
        return new double[] {
            cosA * satPos[0] + sinA * satPos[1],
           -sinA * satPos[0] + cosA * satPos[1],
            satPos[2]
        };
    }

    /**
     * Simple Saastamoinen tropospheric delay model.
     * @param elevRad elevation angle [rad]
     * @param hMeters receiver height above ellipsoid [m]
     * @return tropospheric delay [m]
     */
    public static double troposphericDelay(double elevRad, double hMeters) {
        if (elevRad < Math.toRadians(5.0)) elevRad = Math.toRadians(5.0); // cutoff

        // Standard atmosphere at sea level
        double P = 1013.25 * Math.pow(1.0 - 2.2557e-5 * hMeters, 5.2568); // pressure [mbar]
        double T = 288.15 - 6.5e-3 * hMeters;   // temperature [K]
        double e = 6.108 * Math.exp(17.15 * (T - 273.15) / (T - 38.45)) * 0.5; // partial water vapor pressure

        // Saastamoinen model
        double zhd = 0.0022768 * P / (1.0 - 0.00266 * Math.cos(2.0 * Math.toRadians(37.0)) - 0.00028 * hMeters / 1000.0);
        double zwd = 0.0022768 * (1255.0 / T + 0.05) * e;

        // Mapping function (simple 1/sin(el))
        double mf = 1.0 / Math.sin(elevRad);

        return (zhd + zwd) * mf;
    }

    /**
     * Klobuchar ionospheric delay model (GPS L1).
     * @param rxLat receiver geodetic latitude [rad]
     * @param rxLon receiver geodetic longitude [rad]
     * @param azRad satellite azimuth [rad]
     * @param elRad satellite elevation [rad]
     * @param tGps GPS time of week [s]
     * @param alpha Klobuchar alpha parameters [4]
     * @param beta  Klobuchar beta parameters [4]
     * @return ionospheric delay on L1 [m]
     */
    public static double klobucharDelay(double rxLat, double rxLon, double azRad,
                                         double elRad, double tGps,
                                         double[] alpha, double[] beta) {
        if (alpha == null || beta == null) return 0.0;

        double PI = Constants.PI;

        // Earth-centered angle (semi-circles)
        double psi = 0.0137 / (elRad / PI + 0.11) - 0.022;

        // Subionospheric latitude (semi-circles)
        double phiI = rxLat / PI + psi * Math.cos(azRad);
        if (phiI > 0.416) phiI = 0.416;
        if (phiI < -0.416) phiI = -0.416;

        // Subionospheric longitude (semi-circles)
        double lamI = rxLon / PI + psi * Math.sin(azRad) / Math.cos(phiI * PI);

        // Geomagnetic latitude (semi-circles)
        double phiM = phiI + 0.064 * Math.cos((lamI - 1.617) * PI);

        // Local time [s]
        double t = 43200.0 * lamI + tGps;
        t = t % 86400.0;
        if (t < 0) t += 86400.0;

        // Obliquity factor
        double F = 1.0 + 16.0 * Math.pow(0.53 - elRad / PI, 3);

        // Ionospheric delay
        double amp = alpha[0] + alpha[1] * phiM + alpha[2] * phiM * phiM + alpha[3] * phiM * phiM * phiM;
        if (amp < 0) amp = 0;

        double per = beta[0] + beta[1] * phiM + beta[2] * phiM * phiM + beta[3] * phiM * phiM * phiM;
        if (per < 72000) per = 72000;

        double x = 2.0 * PI * (t - 50400.0) / per;
        double ionoL1;
        if (Math.abs(x) < 1.57) {
            ionoL1 = Constants.C * F * (5e-9 + amp * (1.0 - x * x / 2.0 + x * x * x * x / 24.0));
        } else {
            ionoL1 = Constants.C * F * 5e-9;
        }

        return ionoL1;
    }
}
