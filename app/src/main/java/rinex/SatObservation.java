package rinex;

/**
 * Observation data for a single satellite at one epoch.
 * Stores pseudorange, carrier phase, Doppler, and SNR for L1 and L5.
 */
public class SatObservation {
    public char   system;  // 'G', 'E', 'R'
    public int    prn;

    // L1 observations
    public double c1c = Double.NaN; // pseudorange [m]
    public double l1c = Double.NaN; // carrier phase [cycles]
    public double d1c = Double.NaN; // Doppler [Hz]
    public double s1c = Double.NaN; // signal strength [dB-Hz]

    // L5 observations (GPS L5 / Galileo E5a)
    public double c5q = Double.NaN; // pseudorange [m]
    public double l5q = Double.NaN; // carrier phase [cycles]
    public double d5q = Double.NaN; // Doppler [Hz]
    public double s5q = Double.NaN; // signal strength [dB-Hz]

    public SatObservation(char system, int prn) {
        this.system = system;
        this.prn = prn;
    }

    public String id() {
        return String.format("%c%02d", system, prn);
    }

    /**
     * Returns true if we have a valid L1 pseudorange.
     */
    public boolean hasL1Pseudorange() {
        return !Double.isNaN(c1c) && c1c > 1e6;
    }

    /**
     * Returns true if we have valid dual-frequency pseudoranges for iono-free combination.
     */
    public boolean hasDualFreq() {
        return hasL1Pseudorange() && !Double.isNaN(c5q) && c5q > 1e6;
    }

    /**
     * Iono-free pseudorange combination (L1/L5).
     * P_IF = (f1^2 * P1 - f5^2 * P5) / (f1^2 - f5^2)
     */
    public double ionoFreePseudorange() {
        double f1sq = Constants.F_L1 * Constants.F_L1;
        double f5sq = Constants.F_L5 * Constants.F_L5;
        return (f1sq * c1c - f5sq * c5q) / (f1sq - f5sq);
    }

    @Override
    public String toString() {
        return String.format("%s C1C=%.3f S1C=%.1f", id(), c1c, s1c);
    }
}
