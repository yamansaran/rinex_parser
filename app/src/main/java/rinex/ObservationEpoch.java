package rinex;

import java.util.ArrayList;
import java.util.List;

/**
 * One epoch of GNSS observations containing all satellite measurements.
 */
public class ObservationEpoch {
    public int    year, month, day, hour, minute;
    public double second;
    public int    epochFlag;
    public int    numSats;
    public List<SatObservation> observations = new ArrayList<>();

    /**
     * Compute GPS time of week for this epoch.
     * Assumes the observation time is already in GPS time (per RINEX header).
     */
    public double gpsTimeOfWeek() {
        // Convert date to GPS week + seconds
        // Using simplified Julian Day calculation
        int y = year;
        int m = month;
        if (m <= 2) { y -= 1; m += 12; }
        int jd = (int)(365.25 * (y + 4716)) + (int)(30.6001 * (m + 1)) + day - 1537;

        // GPS epoch: January 6, 1980 = JD 2444244.5
        int gpsDay = jd - 2444245; // days since GPS epoch (JD at midnight)
        int gpsWeek = gpsDay / 7;
        int dow = gpsDay - gpsWeek * 7; // day of week (0=Sunday)

        return dow * 86400.0 + hour * 3600.0 + minute * 60.0 + second;
    }

    /**
     * Get GPS week number.
     */
    public int gpsWeek() {
        int y = year;
        int m = month;
        if (m <= 2) { y -= 1; m += 12; }
        int jd = (int)(365.25 * (y + 4716)) + (int)(30.6001 * (m + 1)) + day - 1537;
        int gpsDay = jd - 2444245;
        return gpsDay / 7;
    }

    /**
     * Get observation for a specific satellite.
     */
    public SatObservation getObs(char system, int prn) {
        for (SatObservation obs : observations) {
            if (obs.system == system && obs.prn == prn) return obs;
        }
        return null;
    }

    @Override
    public String toString() {
        return String.format("%04d-%02d-%02d %02d:%02d:%06.3f (%d sats)",
            year, month, day, hour, minute, second, observations.size());
    }
}
