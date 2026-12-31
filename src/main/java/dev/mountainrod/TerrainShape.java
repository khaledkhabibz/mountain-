package dev.mountainrod;

import java.util.Random;

/**
 * Pure-math mountain description (no Minecraft classes). Heights are RELATIVE to the base (0 = base level).
 * Summit = big flat plateau (village space) with crater lake + island. Radiating spurs/valleys, gullies,
 * side peaks, and a few mountain tarns on flattened shelves. All noise scales with the radius.
 */
final class TerrainShape {
    static final int GRASS = 0, STONE = 1, ANDESITE = 2, TUFF = 3, GRAVEL = 4, SAND = 5, SNOW = 6;

    final int cx, cz, H, R, rp, depth;
    final double rl, ri;
    private final Noise n;
    private final double[] pkX, pkZ, pkH, pkW;
    private final int tarns;
    private final double[] tx, tz, tL, tRt, tRs, tRs2, tDepth;

    TerrainShape(long seed, int cx, int cz, int H, int R) {
        this.n = new Noise(seed);
        this.cx = cx; this.cz = cz; this.H = H; this.R = R;
        this.rp = (int) Math.max(50, Math.min(260, R * 0.20));
        this.rl = rp * 0.33;
        this.ri = rl * 0.2;
        this.depth = (int) Math.max(8, Math.min(20, rl * 0.35));

        Random r = new Random(seed ^ 0x5DEECE66DL);
        int count = R >= 900 ? 6 : 5;
        pkX = new double[count]; pkZ = new double[count]; pkH = new double[count]; pkW = new double[count];
        for (int i = 0; i < count; i++) {
            double ang = (i + 0.15 + r.nextDouble() * 0.7) / count * Math.PI * 2;
            double rad = R * (0.38 + 0.30 * r.nextDouble());
            pkX[i] = cx + Math.cos(ang) * rad;
            pkZ[i] = cz + Math.sin(ang) * rad;
            pkH[i] = H * (0.28 + 0.27 * r.nextDouble());
            pkW[i] = R * (0.07 + 0.07 * r.nextDouble());
        }

        // mountain tarns on flattened shelves
        int want = R >= 900 ? 4 : 3;
        tx = new double[want]; tz = new double[want]; tL = new double[want];
        tRt = new double[want]; tRs = new double[want]; tRs2 = new double[want]; tDepth = new double[want];
        int made = 0;
        for (int attempt = 0; attempt < 60 && made < want; attempt++) {
            double ang = r.nextDouble() * Math.PI * 2;
            double rad = R * (0.34 + 0.26 * r.nextDouble());
            double x = cx + Math.cos(ang) * rad, z = cz + Math.sin(ang) * rad;
            double hh = raw((int) x, (int) z);
            if (hh < H * 0.18 || hh > H * 0.62) continue;
            boolean apart = true;
            for (int k = 0; k < made; k++) {
                double dx = x - tx[k], dz = z - tz[k];
                if (dx * dx + dz * dz < (R * 0.25) * (R * 0.25)) apart = false;
            }
            if (!apart) continue;
            tx[made] = x; tz[made] = z; tL[made] = Math.floor(hh);
            double rt = Math.max(10, R * 0.02);
            tRt[made] = rt; tRs[made] = rt * 1.7; tRs2[made] = rt * 3.2;
            tDepth[made] = Math.max(4, Math.min(8, rt * 0.25));
            made++;
        }
        tarns = made;
    }

    int waterLevel() { return H - 3; }

    /** Relative water level for this column, or -1 if it is not inside any lake basin. */
    int waterAt(int x, int z) {
        double d = dist(x, z);
        if (d < rl) return waterLevel();
        for (int i = 0; i < tarns; i++) {
            double dx = x - tx[i], dz = z - tz[i];
            if (Math.sqrt(dx * dx + dz * dz) < tRt[i] * 1.05) return (int) tL[i] - 2;
        }
        return -1;
    }

    double dist(int x, int z) {
        double dx = x - cx, dz = z - cz;
        return Math.sqrt(dx * dx + dz * dz);
    }

    double patch(int x, int z) { return n.perlin(x * 0.06 + 300, z * 0.06 - 120); }

    /** low-frequency forest mask, roughly -1..1 */
    double forest(int x, int z) { return n.perlin(x * 0.006 + 900, z * 0.006 - 500); }

    private static double smooth(double a, double b, double v) {
        double t = Math.max(0, Math.min(1, (v - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    private double raw(int x, int z) {
        double dx = x - cx, dz = z - cz;
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist >= R) return 0;
        double h = H;
        if (dist > rp) {
            double s = (dist - rp) / (R - rp);
            double q = H * Math.pow(1 - s, 1.4);
            double base = H + (q - H) * smooth(0, 0.18, s);

            double ang = Math.atan2(dz, dx);
            double lobes = n.perlin(Math.cos(ang) * 1.7 + 50 + s * 0.8, Math.sin(ang) * 1.7 - 30 + s * 0.8);
            double lobeMask = smooth(0.04, 0.30, s) * (1 - smooth(0.75, 1.0, s));
            base *= 1 + 0.30 * (lobes - 0.7) * lobeMask;

            double f = 2.9 / R;
            double wx = x + 0.08 * R * n.fbm(x * f * 0.5 + 11.3, z * f * 0.5 + 7.1, 3);
            double wz = z + 0.08 * R * n.fbm(x * f * 0.5 - 23.7, z * f * 0.5 + 41.9, 3);
            double ridge = n.ridged(wx * f, wz * f, 5);
            double mask = smooth(0.08, 0.32, s) * (1 - smooth(0.72, 1.0, s));
            double ridgeTerm = 0.16 * H * (ridge - 0.45) * mask;

            // gullies run DOWN the slope: polar coordinates, periodic in angle (no seam)
            double wang = ang + 0.25 * n.fbm(s * 2.0 + 5.5, Math.cos(ang) * 1.3, 2);
            double g = 1 - Math.abs(n.perlin(Math.cos(wang) * 5.0 + 90 + s * 0.6, Math.sin(wang) * 5.0 - 17 + s * 2.2));
            double gully = Math.pow(Math.max(0, g), 7) * 0.07 * H * mask;

            double rough = n.fbm(x * 0.02, z * 0.02, 4) * (4 + H * 0.008) * smooth(0.02, 0.25, s);

            double peaks = 0;
            for (int i = 0; i < pkX.length; i++) {
                double ex = x - pkX[i], ez = z - pkZ[i];
                peaks += pkH[i] * Math.exp(-(ex * ex + ez * ez) / (2 * pkW[i] * pkW[i]));
            }
            peaks *= smooth(0.08, 0.35, s) * (1 - 0.5 * base / H);

            h = base + ridgeTerm - gully + rough + peaks;
            if (h > H - 2) h = H - 2;
        }
        if (dist < rl) {
            double t = dist / rl;
            h = H - depth * (1 - t * t);
        }
        if (dist < ri) {
            double t = dist / ri;
            h = Math.max(h, H - depth + (depth + 3) * (1 - t * t));
        }
        return Math.max(0, h);
    }

    /** Surface height above base, in blocks. 0 or less = no mountain here. */
    int height(int x, int z) {
        double h = raw(x, z);
        for (int i = 0; i < tarns; i++) {
            double dx = x - tx[i], dz = z - tz[i];
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d < tRs2[i]) {
                double w = 1 - smooth(tRs[i], tRs2[i], d);
                h = h + (tL[i] - h) * w;
                if (d < tRt[i]) {
                    double t = d / tRt[i];
                    h = tL[i] - tDepth[i] * (1 - t * t);
                }
            }
        }
        return (int) Math.floor(Math.max(0, h));
    }

    /** Should a pine tree stand here? (columns pre-filtered for margin by the caller) */
    boolean tree(int x, int z, int h, double slope, double dist, boolean underwater) {
        if (underwater || slope > 2.0 || dist < rp + 20) return false;
        double alt = (double) h / H;
        if (alt < 0.02 || alt > 0.40) return false;
        int hash = (x * 73856093) ^ (z * 19349663);
        int m = Math.floorMod(hash >>> 2, 1000);
        double fo = forest(x, z);
        double chance = fo > 0.0 ? 0.035 : 0.004;
        if (alt > 0.30) chance *= (0.40 - alt) / 0.10;
        return m < chance * 1000;
    }

    /** Which block type tops this column. slope = biggest height difference to a neighbouring column. */
    int topMaterial(int h, double slope, double dist, double p, boolean underwater, boolean ridgeTop) {
        if (underwater) return p > 0.2 ? SAND : GRAVEL;
        if (dist <= rp + 8 && slope <= 3) return GRASS;

        double alt = (double) h / H;
        double a = alt + 0.07 * p;
        int rock = p > 0.3 ? ANDESITE : (p < -0.3 ? TUFF : STONE);

        if (ridgeTop && a > 0.50) return SNOW;
        if (a > 0.68 && slope < 1.6 + (a - 0.68) * 8) return SNOW;
        if (a > 0.58 && p > 0.25 && slope < 2.2) return SNOW;
        if (a > 0.55) {
            if (slope < 1.0 && p > 0) return GRAVEL;
            return rock;
        }
        double grassMax = 4.0 - 2.6 * (Math.max(0, a) / 0.55);
        if (slope <= grassMax) return (p > 0.6 && a > 0.3) ? GRAVEL : GRASS;
        return rock;
    }
}
