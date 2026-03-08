package rinex;

import java.io.*;
import java.util.*;

/**
 * Parser for RINEX 3.x/4.x observation files (.26o format from Android GnssLogger).
 * Extracts pseudorange, carrier phase, Doppler, and SNR observations per satellite per epoch.
 */
public class RinexObsParser {

    // Observation type indices per system (maps obs type code -> column index)
    private final Map<Character, List<String>> obsTypes = new HashMap<>();

    /**
     * Parse a RINEX observation file and return list of epochs.
     */
    public List<ObservationEpoch> parse(String filepath) throws IOException {
        List<ObservationEpoch> epochs = new ArrayList<>();

        try (BufferedReader br = new BufferedReader(new FileReader(filepath))) {
            // --- Parse header ---
            String line;
            boolean headerDone = false;
            while ((line = br.readLine()) != null) {
                String label = (line.length() >= 60) ? line.substring(60).trim() : "";

                if (label.equals("END OF HEADER")) {
                    headerDone = true;
                    break;
                }

                if (label.equals("SYS / # / OBS TYPES")) {
                    parseObsTypeLine(line);
                }
            }

            if (!headerDone) {
                throw new IOException("RINEX header END not found in " + filepath);
            }

            System.out.println("[ObsParser] Observation types per system:");
            for (var entry : obsTypes.entrySet()) {
                System.out.println("  " + entry.getKey() + ": " + entry.getValue());
            }

            // --- Parse observation data ---
            while ((line = br.readLine()) != null) {
                if (line.isEmpty()) continue;

                // Epoch header line starts with '>'
                if (line.charAt(0) == '>') {
                    ObservationEpoch epoch = parseEpochHeader(line);
                    if (epoch == null) continue;

                    // Read satellite observation lines
                    for (int i = 0; i < epoch.numSats; i++) {
                        String satLine = br.readLine();
                        if (satLine == null) break;
                        SatObservation obs = parseSatLine(satLine);
                        if (obs != null) {
                            epoch.observations.add(obs);
                        }
                    }
                    epochs.add(epoch);
                }
            }
        }

        System.out.println("[ObsParser] Parsed " + epochs.size() + " epochs from " + filepath);
        return epochs;
    }

    /**
     * Parse SYS / # / OBS TYPES header line.
     * Format: "G    8 C1C L1C D1C S1C C5Q L5Q D5Q S5Q"
     */
    private void parseObsTypeLine(String line) {
        char sys = line.charAt(0);
        if (sys == ' ') return; // continuation line (not handled for simplicity)

        // Number of obs types
        String numStr = line.substring(1, 6).trim();
        if (numStr.isEmpty()) return;
        int numTypes = Integer.parseInt(numStr);

        List<String> types = new ArrayList<>();
        // Obs type codes start at column 7, each 4 chars wide
        for (int j = 0; j < numTypes; j++) {
            int start = 7 + j * 4;
            if (start + 3 > line.length()) break;
            String code = line.substring(start, Math.min(start + 3, line.length())).trim();
            if (!code.isEmpty()) types.add(code);
        }

        // Handle continuation lines (>13 obs types per line) - store what we have
        obsTypes.put(sys, types);
    }

    /**
     * Parse epoch header line.
     * Format: "> 2026 01 30 21 03 22.0000000  0 23"
     */
    private ObservationEpoch parseEpochHeader(String line) {
        try {
            ObservationEpoch ep = new ObservationEpoch();
            ep.year   = Integer.parseInt(line.substring(2, 6).trim());
            ep.month  = Integer.parseInt(line.substring(7, 9).trim());
            ep.day    = Integer.parseInt(line.substring(10, 12).trim());
            ep.hour   = Integer.parseInt(line.substring(13, 15).trim());
            ep.minute = Integer.parseInt(line.substring(16, 18).trim());
            ep.second = Double.parseDouble(line.substring(18, 29).trim());

            String flagStr = line.substring(29, 32).trim();
            ep.epochFlag = flagStr.isEmpty() ? 0 : Integer.parseInt(flagStr);

            String numStr = line.substring(32, 35).trim();
            ep.numSats = numStr.isEmpty() ? 0 : Integer.parseInt(numStr);

            return ep;
        } catch (Exception e) {
            System.err.println("[ObsParser] Failed to parse epoch header: " + line);
            return null;
        }
    }

    /**
     * Parse one satellite observation line.
     * Format: "G03  22282418.28206    773796.19606  ..."
     * Each obs field is 16 chars: 14-char value + 1-char LLI + 1-char SS
     */
    private SatObservation parseSatLine(String line) {
        if (line.length() < 3) return null;

        char sys = line.charAt(0);
        // Only process GPS and Galileo (skip GLONASS for positioning)
        if (sys != 'G' && sys != 'E') return null;

        int prn;
        try {
            prn = Integer.parseInt(line.substring(1, 3).trim());
        } catch (NumberFormatException e) {
            return null;
        }

        SatObservation obs = new SatObservation(sys, prn);
        List<String> types = obsTypes.get(sys);
        if (types == null) return null;

        // Parse each observation value (16 chars each, starting at column 3)
        for (int j = 0; j < types.size(); j++) {
            int start = 3 + j * 16;
            int end = start + 14; // value portion (14 chars)
            if (start >= line.length()) break;

            String valStr = safeSubstring(line, start, end).trim();
            if (valStr.isEmpty()) continue;

            double val;
            try {
                val = Double.parseDouble(valStr);
            } catch (NumberFormatException e) {
                continue;
            }

            String code = types.get(j);
            switch (code) {
                case "C1C": obs.c1c = val; break;
                case "L1C": obs.l1c = val; break;
                case "D1C": obs.d1c = val; break;
                case "S1C": obs.s1c = val; break;
                case "C5Q": obs.c5q = val; break;
                case "L5Q": obs.l5q = val; break;
                case "D5Q": obs.d5q = val; break;
                case "S5Q": obs.s5q = val; break;
            }
        }

        return obs;
    }

    private static String safeSubstring(String s, int start, int end) {
        if (start >= s.length()) return "";
        return s.substring(start, Math.min(end, s.length()));
    }
}
