package rinex;

import java.io.*;
import java.util.*;

/**
 * Parser for RINEX 3.x navigation files (.rnx).
 * Supports GPS (G) and Galileo (E) broadcast ephemerides.
 * Auto-detects system from header or filename convention:
 *   _GN.rnx = GPS, _EN.rnx = Galileo, _MN.rnx = Mixed
 */
public class RinexNavParser {

    // Ionospheric correction parameters from header
    public double[] gpsAlpha = null; // Klobuchar alpha [4]
    public double[] gpsBeta  = null; // Klobuchar beta [4]
    public double[] galIono  = null; // Galileo NeQuick [4]

    /**
     * Parse a navigation file and return map of (satId -> list of ephemeris).
     * Multiple ephemerides per satellite for different times.
     */
    public Map<String, List<Ephemeris>> parse(String filepath) throws IOException {
        Map<String, List<Ephemeris>> ephMap = new HashMap<>();

        try (BufferedReader br = new BufferedReader(new FileReader(filepath))) {
            // --- Parse header ---
            String line;
            char defaultSystem = detectSystemFromFilename(filepath);

            while ((line = br.readLine()) != null) {
                String label = (line.length() >= 60) ? line.substring(60).trim() : "";

                if (label.equals("END OF HEADER")) break;

                if (label.equals("IONOSPHERIC CORR")) {
                    parseIonoCorr(line);
                }

                // Detect system from header if present
                if (label.equals("RINEX VERSION / TYPE")) {
                    if (line.length() > 40) {
                        char hdrSys = line.charAt(40);
                        if (hdrSys == 'G' || hdrSys == 'E' || hdrSys == 'M') {
                            defaultSystem = hdrSys;
                        }
                    }
                }
            }

            // --- Parse ephemeris records ---
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) continue;

                // First line of record: satellite ID + epoch + clock params
                char sys = line.charAt(0);
                if (sys != 'G' && sys != 'E') continue; // skip unsupported systems

                Ephemeris eph = new Ephemeris();
                eph.system = sys;

                try {
                    parseEphemerisRecord(eph, line, br);
                } catch (Exception e) {
                    System.err.println("[NavParser] Failed to parse ephemeris at: " + line.substring(0, Math.min(20, line.length())));
                    continue;
                }

                String id = eph.id();
                ephMap.computeIfAbsent(id, k -> new ArrayList<>()).add(eph);
            }
        }

        int total = ephMap.values().stream().mapToInt(List::size).sum();
        System.out.println("[NavParser] Parsed " + total + " ephemeris records for "
            + ephMap.size() + " satellites from " + filepath);
        return ephMap;
    }

    /**
     * Parse one complete ephemeris record (first line + 7 continuation lines).
     * GPS: 8 broadcast orbit lines total
     * Galileo: 8 broadcast orbit lines total
     */
    private void parseEphemerisRecord(Ephemeris eph, String line0, BufferedReader br) throws IOException {
        // Line 0: PRN, epoch, af0, af1, af2
        eph.prn = Integer.parseInt(line0.substring(1, 3).trim());
        int year   = Integer.parseInt(line0.substring(4, 8).trim());
        int month  = Integer.parseInt(line0.substring(9, 11).trim());
        int day    = Integer.parseInt(line0.substring(12, 14).trim());
        int hour   = Integer.parseInt(line0.substring(15, 17).trim());
        int minute = Integer.parseInt(line0.substring(18, 20).trim());
        int sec    = Integer.parseInt(line0.substring(21, 23).trim());

        eph.toc = dateToGpsSeconds(year, month, day, hour, minute, sec);
        eph.gpsWeek = dateToGpsWeek(year, month, day);

        eph.af0 = parseDouble(line0, 23, 42);
        eph.af1 = parseDouble(line0, 42, 61);
        eph.af2 = parseDouble(line0, 61, 80);

        // Line 1: IODE, Crs, deltaN, M0
        String l1 = br.readLine();
        eph.iode   = parseDouble(l1, 4, 23);
        eph.crs    = parseDouble(l1, 23, 42);
        eph.deltaN = parseDouble(l1, 42, 61);
        eph.m0     = parseDouble(l1, 61, 80);

        // Line 2: Cuc, ecc, Cus, sqrtA
        String l2 = br.readLine();
        eph.cuc   = parseDouble(l2, 4, 23);
        eph.ecc   = parseDouble(l2, 23, 42);
        eph.cus   = parseDouble(l2, 42, 61);
        eph.sqrtA = parseDouble(l2, 61, 80);

        // Line 3: Toe, Cic, Omega0, Cis
        String l3 = br.readLine();
        eph.toe    = parseDouble(l3, 4, 23);
        eph.cic    = parseDouble(l3, 23, 42);
        eph.omega0 = parseDouble(l3, 42, 61);
        eph.cis    = parseDouble(l3, 61, 80);

        // Line 4: i0, Crc, omega, OmegaDot
        String l4 = br.readLine();
        eph.i0       = parseDouble(l4, 4, 23);
        eph.crc      = parseDouble(l4, 23, 42);
        eph.omega    = parseDouble(l4, 42, 61);
        eph.omegaDot = parseDouble(l4, 61, 80);

        // Line 5: iDot, codes/dataSource, GPS week, ...
        String l5 = br.readLine();
        eph.iDot = parseDouble(l5, 4, 23);
        // l5 field 2: codes on L2 (GPS) or data source (Galileo)
        // l5 field 3: GPS week
        if (l5.length() > 61) {
            double weekVal = parseDouble(l5, 42, 61);
            if (weekVal > 0) eph.gpsWeek = weekVal;
        }

        // Line 6: SV accuracy, health, TGD, IODC
        String l6 = br.readLine();
        // field 3: TGD (GPS) or BGD E5a/E1 (Galileo)
        if (l6.length() > 61) {
            eph.tgd = parseDouble(l6, 42, 61);
        }
        if (l6.length() > 80) {
            eph.tgd2 = parseDouble(l6, 61, 80);
        }

        // Line 7: transmission time, fit interval (GPS) / spare (Galileo)
        String l7 = br.readLine();
        // We don't strictly need these fields for position computation
    }

    /**
     * Parse a RINEX-style double value (D-exponent notation).
     * Handles both 'E' and 'D' exponent markers.
     */
    private double parseDouble(String line, int start, int end) {
        if (line == null || start >= line.length()) return 0.0;
        String s = line.substring(start, Math.min(end, line.length())).trim();
        if (s.isEmpty()) return 0.0;
        s = s.replace('D', 'E').replace('d', 'e');
        return Double.parseDouble(s);
    }

    /**
     * Detect GNSS system from filename convention.
     * _GN.rnx -> GPS, _EN.rnx -> Galileo
     */
    private char detectSystemFromFilename(String filepath) {
        String name = new File(filepath).getName().toUpperCase();
        if (name.contains("_GN.")) return 'G';
        if (name.contains("_EN.")) return 'E';
        if (name.contains("_MN.")) return 'M';
        return 'M'; // default to mixed
    }

    /**
     * Parse IONOSPHERIC CORR header line.
     */
    private void parseIonoCorr(String line) {
        String type = line.substring(0, 4).trim();
        try {
            double a = parseDouble(line, 5, 17);
            double b = parseDouble(line, 17, 29);
            double c = parseDouble(line, 29, 41);
            double d = parseDouble(line, 41, 53);

            switch (type) {
                case "GPSA":
                    gpsAlpha = new double[]{a, b, c, d};
                    break;
                case "GPSB":
                    gpsBeta = new double[]{a, b, c, d};
                    break;
                case "GAL":
                    galIono = new double[]{a, b, c, d};
                    break;
            }
        } catch (Exception e) {
            // ignore malformed iono lines
        }
    }

    /**
     * Convert calendar date to GPS seconds of week.
     */
    public static double dateToGpsSeconds(int y, int m, int d, int h, int min, int sec) {
        if (m <= 2) { y -= 1; m += 12; }
        int jd = (int)(365.25 * (y + 4716)) + (int)(30.6001 * (m + 1)) + d - 1537;
        int gpsDay = jd - 2444245;
        int gpsWeek = gpsDay / 7;
        int dow = gpsDay - gpsWeek * 7;
        return dow * 86400.0 + h * 3600.0 + min * 60.0 + sec;
    }

    /**
     * Convert calendar date to GPS week number.
     */
    public static int dateToGpsWeek(int y, int m, int d) {
        if (m <= 2) { y -= 1; m += 12; }
        int jd = (int)(365.25 * (y + 4716)) + (int)(30.6001 * (m + 1)) + d - 1537;
        int gpsDay = jd - 2444245;
        return gpsDay / 7;
    }
}
