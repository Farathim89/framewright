package com.framewright;

/** Height of each sloped shape, seen with its high side to the north (z = 0). */
public enum SlopeShape {
    SLOPE, INNER, OUTER, JUNCTION;

    public double height(double x, double z) {
        double north = 1 - z;
        double west = 1 - x;
        return switch (this) {
            case SLOPE -> north;
            case INNER -> Math.max(north, west);
            case OUTER -> Math.min(north, west);
            case JUNCTION -> Math.max(north, 0.5 - Math.abs(x - 0.5));
        };
    }

    /** Ridge height of the ridge, with arms running out to each connected side. */
    public static double ridge(double x, double z, boolean n, boolean e, boolean s, boolean w) {
        double dx = Math.abs(x - 0.5);
        double dz = Math.abs(z - 0.5);
        double h = 0.5 - Math.max(dx, dz);
        if (n && z <= 0.5 || s && z >= 0.5) {
            h = Math.max(h, 0.5 - dx);
        }
        if (w && x <= 0.5 || e && x >= 0.5) {
            h = Math.max(h, 0.5 - dz);
        }
        return h;
    }
}
