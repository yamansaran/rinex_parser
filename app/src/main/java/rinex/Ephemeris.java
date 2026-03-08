package rinex;

/**
 * Broadcast ephemeris for GPS and Galileo satellites.
 * Both systems use the same Keplerian orbital model (IS-GPS-200 / Galileo ICD).
 */
public class Ephemeris {
    public char system;   // 'G' or 'E'
    public int  prn;

    // Clock parameters
    public double toc;    // clock reference time [s of GPS week]
    public double af0;    // clock bias [s]
    public double af1;    // clock drift [s/s]
    public double af2;    // clock drift rate [s/s^2]

    // Orbit parameters
    public double iode;   // Issue of Data Ephemeris
    public double crs;    // sin harmonic correction to orbit radius [m]
    public double deltaN; // mean motion correction [rad/s]
    public double m0;     // mean anomaly at reference time [rad]
    public double cuc;    // cos harmonic correction to arg of lat [rad]
    public double ecc;    // eccentricity
    public double cus;    // sin harmonic correction to arg of lat [rad]
    public double sqrtA;  // sqrt of semi-major axis [m^0.5]
    public double toe;    // ephemeris reference time [s of GPS week]
    public double cic;    // cos harmonic correction to inclination [rad]
    public double omega0; // longitude of ascending node at ref time [rad]
    public double cis;    // sin harmonic correction to inclination [rad]
    public double i0;     // inclination at reference time [rad]
    public double crc;    // cos harmonic correction to orbit radius [m]
    public double omega;  // argument of perigee [rad]
    public double omegaDot; // rate of right ascension [rad/s]
    public double iDot;   // rate of inclination [rad/s]

    // Additional
    public double gpsWeek;
    public double tgd;    // group delay [s] (for GPS: TGD, for Galileo: BGD E5a/E1)
    public double tgd2;   // Galileo BGD E5b/E1

    /**
     * Returns the gravitational parameter for this satellite's system.
     */
    public double mu() {
        return (system == 'E') ? Constants.MU_GAL : Constants.MU_GPS;
    }

    /**
     * String identifier like "G03" or "E21".
     */
    public String id() {
        return String.format("%c%02d", system, prn);
    }

    @Override
    public String toString() {
        return id() + " toe=" + toe + " sqrtA=" + sqrtA;
    }
}
