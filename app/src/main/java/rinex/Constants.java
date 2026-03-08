package rinex;

/**
 * Physical and system constants for GNSS positioning.
 * WGS84 ellipsoid parameters, GPS/Galileo system constants.
 */
public final class Constants {
    private Constants() {}

    // Speed of light [m/s]
    public static final double C = 299792458.0;

    // WGS84 ellipsoid
    public static final double WGS84_A  = 6378137.0;           // semi-major axis [m]
    public static final double WGS84_F  = 1.0 / 298.257223563; // flattening
    public static final double WGS84_E2 = 2 * WGS84_F - WGS84_F * WGS84_F; // eccentricity^2

    // Earth rotation rate [rad/s]
    public static final double OMEGA_E = 7.2921151467e-5;

    // Gravitational parameter (GPS) [m^3/s^2]
    public static final double MU_GPS = 3.986005e14;
    // Gravitational parameter (Galileo) [m^3/s^2]
    public static final double MU_GAL = 3.986004418e14;

    // Relativistic correction factor [s/sqrt(m)]
    public static final double F_REL = -4.442807633e-10;

    // Pi (IS-GPS-200 value)
    public static final double PI = 3.1415926535898;

    // GPS-UTC leap seconds (as of 2026)
    public static final int GPS_LEAP_SECONDS = 18;

    // Seconds per GPS week
    public static final double SECONDS_PER_WEEK = 604800.0;

    // L1 frequency [Hz]
    public static final double F_L1 = 1575.42e6;
    // L5 frequency [Hz]
    public static final double F_L5 = 1176.45e6;
}
