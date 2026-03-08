package rinex;

/**
 * Toggleable correction models for the position solver.
 * By default only satellite clock corrections are applied
 * (af0/af1/af2, relativistic, TGD, Earth rotation).
 */
public class SolverSettings {
    /** Saastamoinen tropospheric delay model */
    public boolean enableTropo = false;

    /** Klobuchar ionospheric delay model (single-freq only) */
    public boolean enableKlobuchar = false;

    /** Iono-free dual-frequency combination (L1/L5) */
    public boolean enableIonoFree = false;

    /** Earth rotation correction (Sagnac effect) */
    public boolean enableSagnac = false;

    /** Elevation-dependent weighting (sin^2 model) */
    public boolean enableElevWeighting = false;

    /** Elevation mask angle [degrees] */
    public double elevMaskDeg = 10.0;
}