package id.my.sbmedia.stormpassage;

/**
 * Titik mata + bagian bergerak interior per kapal, dari INTERIOR_LAYOUT /
 * SHIP_EYE / SHIP_RADAR web (juga diekspor ke assets/geo/layout.json oleh
 * tools/export-geometry.mjs). Koordinat lokal kapal: haluan -Z.
 */
public final class ShipLayout {
    public final double[] eye, wheel, lever, speedNeedle, rpmNeedle, wiper, radar;

    private ShipLayout(double[] eye, double[] wheel, double[] lever,
                       double[] speedNeedle, double[] rpmNeedle,
                       double[] wiper, double[] radar) {
        this.eye = eye; this.wheel = wheel; this.lever = lever;
        this.speedNeedle = speedNeedle; this.rpmNeedle = rpmNeedle;
        this.wiper = wiper; this.radar = radar;
    }

    public static final double PANEL_TILT = 0.42;
    public static final double WHEEL_TILT = 0.3;

    public static ShipLayout forShip(String id) {
        switch (id) {
            case "trawler": return new ShipLayout(
                    new double[]{0, 2.88, -3.55}, new double[]{0, 2.44, -4.0088},
                    new double[]{0.75525, 2.3, -3.957},
                    new double[]{-0.9692375, 2.4261299, -4.2154894},
                    new double[]{0.9692375, 2.4261299, -4.2154894},
                    new double[]{0, 3.08, -4.39}, new double[]{0, 3.62, -3.15});
            case "sar": return new ShipLayout(
                    new double[]{0, 2.28, 0.42}, new double[]{0, 1.84, 0.0356},
                    new double[]{0.462, 1.7, 0.079},
                    new double[]{-0.5929, 1.9061299, -0.1254894},
                    new double[]{0.5929, 1.9061299, -0.1254894},
                    null, new double[]{0, 3.72, 0.35});
            case "tug": return new ShipLayout(
                    new double[]{0, 4.42, -1.62}, new double[]{0, 3.98, -2.0912},
                    new double[]{0.75, 3.84, -2.038},
                    new double[]{-0.9625, 3.9661299, -2.3054894},
                    new double[]{0.9625, 3.9661299, -2.3054894},
                    new double[]{0, 4.74, -2.48}, new double[]{0, 5.36, 0.15});
            case "container": return new ShipLayout(
                    new double[]{0, 12.18, 10.35}, new double[]{0, 11.74, 9.7176},
                    new double[]{0.99375, 11.6, 9.789},
                    new double[]{-1.2753125, 11.6261299, 9.4045106},
                    new double[]{1.2753125, 11.6261299, 9.4045106},
                    new double[]{0, 12.56, 9.11}, new double[]{0, 13.55, 11.3});
            case "research": return new ShipLayout(
                    new double[]{0, 5.02, -3.82}, new double[]{0, 4.58, -4.2912},
                    new double[]{0.83475, 4.44, -4.238},
                    new double[]{-1.0712625, 4.5661299, -4.5054894},
                    new double[]{1.0712625, 4.5661299, -4.5054894},
                    new double[]{0, 5.3, -4.66}, null);
            default: return new ShipLayout( // patrol
                    new double[]{0, 3.55, -1.4}, new double[]{0, 3.11, -2.0076},
                    new double[]{0.762, 2.97, -1.939},
                    new double[]{-0.9779, 3.0961299, -2.3054894},
                    new double[]{0.9779, 3.0961299, -2.3054894},
                    new double[]{0, 3.67, -3.04}, new double[]{0, 6.98, 1.054});
        }
    }
}
