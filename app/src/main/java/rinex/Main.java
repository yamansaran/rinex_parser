package rinex;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RINEX GNSS Position Solver
 * 
 * Parses RINEX observation files (.26o) and navigation files (.rnx),
 * computes receiver positions using weighted least squares, and outputs
 * a position file with ECEF and geodetic coordinates per epoch.
 *
 * Usage:
 *   java rinex.Main <obs_file.26o> <nav_file1.rnx> [nav_file2.rnx] [-o output.pos]
 *
 * Examples:
 *   java rinex.Main gnss_log_2026_01_30_16_03_04.26o USN700USA_R_20260441900_01H_GN.rnx USN700USA_R_20260441900_01H_EN.rnx
 *   java rinex.Main data.26o gps_nav.rnx -o solution.pos
 */
public class Main {

    public static void main(String[] args) {
        if (args.length < 2) {
            System.out.println("RINEX GNSS Position Solver");
            System.out.println("Usage: java rinex.Main <obs.26o> <nav1.rnx> [nav2.rnx ...] [-o output.pos]");
            System.out.println();
            System.out.println("Arguments:");
            System.out.println("  obs.26o      RINEX observation file (RINEX 3.x/4.x format)");
            System.out.println("  nav.rnx      RINEX navigation file(s) (GPS: _GN.rnx, Galileo: _EN.rnx)");
            System.out.println("  -o file.pos  Output position file (default: <obs_basename>.pos)");
            System.exit(1);
        }

        // Parse command line arguments
        String obsFile = null;
        List<String> navFiles = new ArrayList<>();
        String outputFile = null;

        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("-o") && i + 1 < args.length) {
                outputFile = args[++i];
            } else if (args[i].endsWith(".26o") || args[i].endsWith(".obs")) {
                obsFile = args[i];
            } else if (args[i].endsWith(".rnx") || args[i].endsWith(".nav")) {
                navFiles.add(args[i]);
            } else {
                // Try to guess by extension or just add as nav
                navFiles.add(args[i]);
            }
        }

        if (obsFile == null) {
            System.err.println("Error: No observation file (.26o) specified.");
            System.exit(1);
        }
        if (navFiles.isEmpty()) {
            System.err.println("Error: No navigation file (.rnx) specified.");
            System.exit(1);
        }
        if (outputFile == null) {
            // Default output name: same as obs file with .pos extension
            outputFile = obsFile.replaceAll("\\.[^.]+$", "") + ".pos";
        }

        try {
            run(obsFile, navFiles, outputFile);
        } catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void run(String obsFile, List<String> navFiles, String outputFile) throws IOException {
        System.out.println("=== RINEX GNSS Position Solver ===");
        System.out.println("Observation file: " + obsFile);
        System.out.println("Navigation files: " + navFiles);
        System.out.println("Output file:      " + outputFile);
        System.out.println();

        // --- Parse observation file ---
        RinexObsParser obsParser = new RinexObsParser();
        List<ObservationEpoch> epochs = obsParser.parse(obsFile);

        // --- Parse navigation files ---
        Map<String, List<Ephemeris>> allEph = new HashMap<>();
        double[] klobucharAlpha = null;
        double[] klobucharBeta = null;

        for (String navFile : navFiles) {
            RinexNavParser navParser = new RinexNavParser();
            Map<String, List<Ephemeris>> navEph = navParser.parse(navFile);

            // Merge into combined map
            for (var entry : navEph.entrySet()) {
                allEph.computeIfAbsent(entry.getKey(), k -> new ArrayList<>()).addAll(entry.getValue());
            }

            // Grab ionospheric parameters if available
            if (navParser.gpsAlpha != null) klobucharAlpha = navParser.gpsAlpha;
            if (navParser.gpsBeta  != null) klobucharBeta  = navParser.gpsBeta;
        }

        System.out.println("\nTotal ephemeris satellites: " + allEph.size());
        System.out.println("Klobuchar iono params: " + (klobucharAlpha != null ? "available" : "not available"));
        System.out.println();

        // --- Solve for position at each epoch ---
        SolverSettings settings = new SolverSettings();
        PositionSolver solver = new PositionSolver(allEph, settings);
        solver.setKlobucharParams(klobucharAlpha, klobucharBeta);

        List<EpochResult> results = new ArrayList<>();
        int solved = 0, failed = 0;

        for (ObservationEpoch epoch : epochs) {
            PositionSolver.PosResult pos = solver.solve(epoch);
            results.add(new EpochResult(epoch, pos));

            if (pos.converged) {
                solved++;
                System.out.printf("  %s -> %s%n", epoch, pos);
            } else {
                failed++;
                System.out.printf("  %s -> FAILED (nSat=%d)%n", epoch, pos.numSatsUsed);
            }
        }

        System.out.printf("%nSolved: %d / %d epochs (%.1f%%)%n",
            solved, epochs.size(), 100.0 * solved / Math.max(1, epochs.size()));

        // --- Write output files ---
        String baseName = outputFile.replaceAll("\\.[^.]+$", "");
        writeRtklibPos(baseName + ".pos", results);
        writeCustomPos(baseName + ".posc", results);
        System.out.println("\nRTKLIB position file: " + baseName + ".pos");
        System.out.println("Custom position file: " + baseName + ".posc");
    }

    /**
     * Write position results to output file.
     * Format: epoch | ECEF XYZ | LLA | nSat | PDOP | RMS
     */
    private static void writeRtklibPos(String path, List<EpochResult> results) throws IOException {
        try (PrintWriter pw = new PrintWriter(new FileWriter(path))) {
            pw.println("% program   : rinex.Main");
            pw.println("% solution  : Single");
            pw.println("%  GPST                  latitude(deg) longitude(deg)  height(m)   Q  ns   sdn(m)   sde(m)   sdu(m)  sdne(m)  sdeu(m)  sdun(m) age(s)  ratio");

            for (EpochResult er : results) {
                ObservationEpoch ep = er.epoch;
                PositionSolver.PosResult p = er.pos;

                int Q = p.converged ? 5 : 0; // 5 = single point solution
                pw.printf("%04d/%02d/%02d %02d:%02d:%06.3f %14.9f %14.9f %10.4f %3d %3d %8.4f %8.4f %8.4f %8.4f %8.4f %8.4f %6.2f %8.1f%n",
                    ep.year, ep.month, ep.day, ep.hour, ep.minute, ep.second,
                    p.lat, p.lon, p.alt,
                    Q, p.numSatsUsed,
                    0.0, 0.0, 0.0,   // sdn, sde, sdu (not computed)
                    0.0, 0.0, 0.0,   // sdne, sdeu, sdun
                    0.0, 0.0);        // age, ratio
            }
        }
    }

    private static void writeCustomPos(String path, List<EpochResult> results) throws IOException {
        try (PrintWriter pw = new PrintWriter(new FileWriter(path))) {
            pw.println("% RINEX GNSS Position Solution (Custom Format)");
            pw.println("% Generated by rinex.Main");
            pw.println("%");
            pw.printf("%% Epochs: %d total, %d converged%n",
                results.size(), results.stream().mapToInt(r -> r.pos.converged ? 1 : 0).sum());
            pw.println("%");
            pw.println("% Columns:");
            pw.println("%   1: Year   2: Month   3: Day   4: Hour   5: Minute   6: Second");
            pw.println("%   7: ECEF_X [m]   8: ECEF_Y [m]   9: ECEF_Z [m]");
            pw.println("%  10: Lat [deg]  11: Lon [deg]  12: Height [m]");
            pw.println("%  13: NumSats  14: PDOP  15: Residual RMS [m]  16: Converged (1/0)");
            pw.println("%");
            pw.println("% Year  Mon Day  Hr Min      Sec           ECEF_X           ECEF_Y           ECEF_Z      Lat_deg      Lon_deg   Height_m  nSat   PDOP    RMS  Conv");

            for (EpochResult er : results) {
                ObservationEpoch ep = er.epoch;
                PositionSolver.PosResult p = er.pos;

                pw.printf("%5d %3d %3d %3d %3d %10.4f %16.4f %16.4f %16.4f %12.7f %12.7f %10.3f %5d %6.2f %8.3f %5d%n",
                    ep.year, ep.month, ep.day, ep.hour, ep.minute, ep.second,
                    p.x, p.y, p.z,
                    p.lat, p.lon, p.alt,
                    p.numSatsUsed, p.pdop, p.residualRms,
                    p.converged ? 1 : 0);
            }
        }
    }

    /**
     * Holds epoch + position result pair.
     */
    private static class EpochResult {
        final ObservationEpoch epoch;
        final PositionSolver.PosResult pos;
        EpochResult(ObservationEpoch epoch, PositionSolver.PosResult pos) {
            this.epoch = epoch;
            this.pos = pos;
        }
    }
}
