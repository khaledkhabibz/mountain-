package dev.mountainrod;

/**
 * Pure-math mountain description. Heights are RELATIVE to the base level (0 = base).
 * Summit = flat plateau (village space) at height H with a crater lake + small island.
 */
final class TerrainShape {
    final int cx, cz, H, R, rp, depth;
    final double rl, ri;
    private final Noise n;

    TerrainShape(long seed, int cx, int cz, int H, int R) {
        this.n = new Noise(seed);
        this.cx = cx; this.cz = cz; this.H = H; this.R = R;
        this.rp = (int) Math.max(40, Math.min(200, R * 0.15));
        this.rl = rp * 0.38;
        this.ri = rl * 0.22;
        this.depth = (int) Math.max(8, Math.min(18, rl * 0.4));
    }

    int waterLevel() { return H - 3; }

    double dist(int x, int z) {
        double dx = x - cx, dz = z - cz;
        return Math.sqrt(dx * dx + dz * dz);
    }

    double patch(int x, int z) { return n.perlin(x * 0.07 + 300, z * 0.07 - 120); }

    private static double smooth(double a, double b, double v) {
        double t = Math.max(0, Math.min(1, (v - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    /** Surface height above base, in blocks. 0 or less = no mountain here. */
    int height(int x, int z) {
        double dist = dist(x, z);
        if (dist >= R) return 0;
        double h;
        if (dist <= rp) {
            h = H;
        } else {
            double s = (dist - rp) / (R - rp);
            double base = H * Math.pow(1 - s, 1.25);
            double wx = x + 70 * n.fbm(x * 0.004 + 11.3, z * 0.004 + 7.1, 3);
            double wz = z + 70 * n.fbm(x * 0.004 - 23.7, z * 0.004 + 41.9, 3);
            double ridge = n.ridged(wx * 0.0032, wz * 0.0032, 5);
            double mid = 4 * s * (1 - s);
            double ridgeTerm = 0.17 * H * (ridge - 0.45) * mid;
            double rough = n.fbm(x * 0.02, z * 0.02, 4) * (6 + H * 0.01) * smooth(0.02, 0.25, s) * (1 - s);
            h = base + ridgeTerm + rough;
            if (h > H) h = H;
        }
        if (dist < rl) {
            double t = dist / rl;
            h = H - depth * (1 - t * t);
        }
        if (dist < ri) {
            double t = dist / ri;
            h = Math.max(h, H - depth + (depth + 3) * (1 - t * t));
        }
        return (int) Math.floor(Math.max(0, h));
    }
}
