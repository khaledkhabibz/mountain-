package dev.mountainrod;

import java.util.Random;

/**
 * Pure-math mountain description (no Minecraft classes). Heights are RELATIVE to the base (0 = base level).
 * A pointed main peak with spurs, gullies and side peaks. A high alpine basin ("village plains", about
 * 200 x 200 blocks) sits just below the peak, with an irregular lake in its lowest spot. A few rocky tarns
 * on benches lower down. All noise scales with the radius, so small and huge mountains look alike.
 */
final class TerrainShape {
    static final int GRASS = 0, STONE = 1, ANDESITE = 2, TUFF = 3, GRAVEL = 4, SAND = 5, SNOW = 6, DEEPSLATE = 7;

    final int cx, cz, H, R;
    final double rpl;          // plains radius
    final double bx, bz;       // basin (plains) centre
    final int Hb;              // plains level
    final double lx, lz, rl, lakeAng, lakeDepth;
    final int lakeW;           // lake water level (relative)
    final double dirX, dirZ;   // unit vector peak -> basin

    private final Noise n;
    private final double[] pkX, pkZ, pkH, pkW;
    private final double crestUx, crestUz;
    private final int tarns;
    private final double[] tx, tz, tL, tRt, tRs, tRs2, tDepth, tAng;

    TerrainShape(long seed, int cx, int cz, int H, int R) {
        this.n = new Noise(seed);
        this.cx = cx; this.cz = cz; this.H = H; this.R = R;
        Random r = new Random(seed ^ 0x5DEECE66DL);

        rpl = Math.max(36, Math.min(100, R * 0.09));
        double angB = r.nextDouble() * Math.PI * 2;
        dirX = Math.cos(angB); dirZ = Math.sin(angB);
        double bdist = Math.max(0.19 * R, rpl * 3.0);
        bx = cx + dirX * bdist; bz = cz + dirZ * bdist;

        double ca = r.nextDouble() * Math.PI;
        crestUx = Math.cos(ca); crestUz = Math.sin(ca);

        int count = R >= 900 ? 6 : 5;
        pkX = new double[count]; pkZ = new double[count]; pkH = new double[count]; pkW = new double[count];
        for (int i = 0; i < count; i++) {
            // side peaks avoid the sector where the basin is
            double ang = angB + 0.75 + (i + 0.15 + r.nextDouble() * 0.7) / count * (Math.PI * 2 - 1.5);
            double rad = R * (0.34 + 0.32 * r.nextDouble());
            pkX[i] = cx + Math.cos(ang) * rad;
            pkZ[i] = cz + Math.sin(ang) * rad;
            pkH[i] = H * (0.26 + 0.26 * r.nextDouble());
            pkW[i] = R * (0.06 + 0.06 * r.nextDouble());
        }

        // plains level = natural height of the massif at the basin centre
        Hb = (int) Math.floor(massif((int) bx, (int) bz));
        lakeW = Hb - 1;
        lx = bx + dirX * 0.28 * rpl;
        lz = bz + dirZ * 0.28 * rpl;
        rl = rpl * 0.42;
        lakeAng = r.nextDouble() * Math.PI;
        lakeDepth = Math.max(4, Math.min(9, rl * 0.22));

        // rocky tarns on benches, away from the basin
        int want = R >= 900 ? 4 : 3;
        tx = new double[want]; tz = new double[want]; tL = new double[want];
        tRt = new double[want]; tRs = new double[want]; tRs2 = new double[want]; tDepth = new double[want]; tAng = new double[want];
        int made = 0;
        for (int attempt = 0; attempt < 80 && made < want; attempt++) {
            double ang = r.nextDouble() * Math.PI * 2;
            double rad = R * (0.30 + 0.30 * r.nextDouble());
            double x = cx + Math.cos(ang) * rad, z = cz + Math.sin(ang) * rad;
            double hh = massif((int) x, (int) z);
            if (hh < H * 0.15 || hh > H * 0.60) continue;
            if (Math.hypot(x - bx, z - bz) < Math.max(R * 0.28, rpl * 3.5)) continue;
            boolean apart = true;
            for (int k = 0; k < made; k++) if (Math.hypot(x - tx[k], z - tz[k]) < R * 0.25) apart = false;
            if (!apart) continue;
            tx[made] = x; tz[made] = z; tL[made] = Math.floor(hh);
            double rt = Math.max(10, R * 0.02);
            tRt[made] = rt; tRs[made] = rt * 1.7; tRs2[made] = rt * 3.2;
            tDepth[made] = Math.max(4, Math.min(8, rt * 0.25));
            tAng[made] = r.nextDouble() * Math.PI;
            made++;
        }
        tarns = made;
    }

    // ------------------------------------------------------------------ helpers

    double dist(int x, int z) { double dx = x - cx, dz = z - cz; return Math.sqrt(dx * dx + dz * dz); }

    double patch(int x, int z) { return n.perlin(x * 0.06 + 300, z * 0.06 - 120); }

    double forest(int x, int z) { return n.perlin(x * 0.006 + 900, z * 0.006 - 500); }

    private static double smooth(double a, double b, double v) {
        double t = Math.max(0, Math.min(1, (v - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    /** distance with an irregular, stretched outline (for lakes) */
    private double lakeDist(double x, double z, double ccx, double ccz, double ang, double stretch, double off) {
        double dx = x - ccx, dz = z - ccz;
        double c = Math.cos(ang), s = Math.sin(ang);
        double u = (dx * c + dz * s) / stretch, v = -dx * s + dz * c;
        double d = Math.sqrt(u * u + v * v);
        return d * (1 + 0.30 * n.fbm(x * 0.04 + off, z * 0.04 - off, 3));
    }

    /** distance from the basin centre with a wobbly outline (so the plains are not a circle) */
    private double plainsDist(double x, double z) {
        double d = Math.hypot(x - bx, z - bz);
        return d * (1 + 0.22 * n.fbm(x * 0.012 + 77, z * 0.012 - 33, 3));
    }

    /** 0..1: how much this column is village plains */
    double plainsWeight(int x, int z) {
        return 1 - smooth(rpl, rpl * 2.4, plainsDist(x, z));
    }

    private double tarnWeight(int x, int z) {
        double best = 0;
        for (int i = 0; i < tarns; i++) {
            double d = Math.hypot(x - tx[i], z - tz[i]);
            if (d < tRs2[i]) best = Math.max(best, 1 - smooth(tRs[i], tRs2[i], d));
        }
        return best;
    }

    /** Relative water level for this column, or -1 if not inside a lake basin. */
    int waterAt(int x, int z) {
        if (lakeDist(x, z, lx, lz, lakeAng, 1.35, 5.0) < rl * 1.02 && plainsWeight(x, z) > 0.9) return lakeW;
        for (int i = 0; i < tarns; i++) {
            if (lakeDist(x, z, tx[i], tz[i], tAng[i], 1.25, 9.0 + i) < tRt[i] * 1.02 && Math.hypot(x - tx[i], z - tz[i]) < tRs[i])
                return (int) tL[i] - 1;
        }
        return -1;
    }

    // ------------------------------------------------------------------ the massif

    /** The mountain itself (peak, spurs, ridges, gullies, side peaks) - no basin, no lakes. */
    private double massif(int x, int z) {
        double dx = x - cx, dz = z - cz;
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist >= R) return 0;
        double s = dist / R;
        double base = 0.93 * H * Math.pow(1 - s, 1.5);

        double ang = Math.atan2(dz, dx);
        double lobes = n.perlin(Math.cos(ang) * 1.7 + 50 + s * 0.8, Math.sin(ang) * 1.7 - 30 + s * 0.8);
        double lobeMask = smooth(0.03, 0.30, s) * (1 - smooth(0.75, 1.0, s));
        base *= 1 + 0.30 * (lobes - 0.7) * lobeMask;

        double f = 2.9 / R;
        double wx = x + 0.08 * R * n.fbm(x * f * 0.5 + 11.3, z * f * 0.5 + 7.1, 3);
        double wz = z + 0.08 * R * n.fbm(x * f * 0.5 - 23.7, z * f * 0.5 + 41.9, 3);
        double ridge = n.ridged(wx * f, wz * f, 5);
        double mask = smooth(0.0, 0.2, s) * (1 - smooth(0.72, 1.0, s));
        double ridgeTerm = 0.16 * H * (ridge - 0.45) * mask;

        double gm = smooth(0.08, 0.32, s) * (1 - smooth(0.72, 1.0, s));
        double wang = ang + 0.25 * n.fbm(s * 2.0 + 5.5, Math.cos(ang) * 1.3, 2);
        double g = 1 - Math.abs(n.perlin(Math.cos(wang) * 5.0 + 90 + s * 0.6, Math.sin(wang) * 5.0 - 17 + s * 2.2));
        double gully = Math.pow(Math.max(0, g), 7) * 0.07 * H * gm;

        double rough = n.fbm(x * 0.02, z * 0.02, 4) * (4 + H * 0.008) * smooth(0.0, 0.2, s);

        double peaks = 0;
        for (int i = 0; i < pkX.length; i++) {
            double ex = x - pkX[i], ez = z - pkZ[i];
            peaks += pkH[i] * Math.exp(-(ex * ex + ez * ez) / (2 * pkW[i] * pkW[i]));
        }
        peaks *= smooth(0.08, 0.35, s) * (1 - 0.5 * base / H);

        // a sharp arete running through the main summit
        double along = dx * crestUx + dz * crestUz, perp = -dx * crestUz + dz * crestUx;
        double crest = 0.05 * H * Math.exp(-(along * along) / (2 * (0.16 * R) * (0.16 * R)) - (perp * perp) / (2 * (0.035 * R) * (0.035 * R)));
        double tip = 0.04 * H * Math.exp(-(dist * dist) / (2 * (0.03 * R) * (0.03 * R)));

        double h = base + ridgeTerm - gully + rough + peaks + crest + tip;
        // soft limit near the top (no flat cap): approaches H smoothly
        double lim = 0.97 * H;
        if (h > lim) h = lim + 0.03 * H * Math.tanh((h - lim) / (0.03 * H));
        return Math.max(0, h);
    }

    /** Surface height above base, in blocks. 0 or less = no mountain here. */
    int height(int x, int z) {
        double h = massif(x, z);

        // village basin: cut/fill the massif toward a gently rolling plain, lake in the lowest spot
        double w = plainsWeight(x, z);
        if (w > 0) {
            double dl = lakeDist(x, z, lx, lz, lakeAng, 1.35, 5.0);
            double dLake = Math.hypot(x - lx, z - lz);
            double rolling = 3.0 * n.fbm(x * 0.015 + 400, z * 0.015 - 200, 3) * smooth(rl * 1.3, rl * 2.6, dLake);
            double target = Hb + rolling + 0.03 * dLake;
            if (dl < rl) {
                double fl = 1 - (dl / rl) * (dl / rl);
                target -= lakeDepth * Math.pow(fl, 1.3);
                target += 0.6 * n.fbm(x * 0.1, z * 0.1, 2); // break up the stair-steps of the bed
            }
            h = h + (target - h) * w;
        }

        // rocky tarns on flattened benches
        for (int i = 0; i < tarns; i++) {
            double d = Math.hypot(x - tx[i], z - tz[i]);
            if (d < tRs2[i]) {
                double tw = 1 - smooth(tRs[i], tRs2[i], d);
                double dd = lakeDist(x, z, tx[i], tz[i], tAng[i], 1.25, 9.0 + i);
                double target = tL[i] + 0.02 * d;
                if (dd < tRt[i]) {
                    double fl = 1 - (dd / tRt[i]) * (dd / tRt[i]);
                    target -= tDepth[i] * Math.pow(fl, 1.3);
                }
                h = h + (target - h) * tw;
            }
        }
        return (int) Math.floor(Math.max(0, h));
    }

    // ------------------------------------------------------------------ surface

    /** Spot on the plains, away from the lake, where the owner is teleported when finished. */
    double[] spawnXZ() {
        return new double[]{bx - dirX * 0.55 * rpl, bz - dirZ * 0.55 * rpl};
    }

    boolean tree(int x, int z, int h, double slope) {
        if (slope > 2.0 || waterAt(x, z) >= 0) return false;
        double pw = plainsWeight(x, z);
        if (pw > 0.35 || tarnWeight(x, z) > 0.2) return false;
        double alt = (double) h / H;
        boolean margin = pw > 0.05;
        if (!margin && (alt < 0.02 || alt > 0.40)) return false;
        int hash = (x * 73856093) ^ (z * 19349663);
        int m = Math.floorMod(hash >>> 2, 1000);
        double fo = forest(x, z);
        double chance = fo > 0.0 ? 0.035 : 0.004;
        if (margin) chance = 0.012;
        else if (alt > 0.30) chance *= (0.40 - alt) / 0.10;
        return m < chance * 1000;
    }

    /** Which block type tops this column. slope = biggest height difference to a neighbouring column. */
    int material(int x, int z, int h, double slope, boolean ridgeTop) {
        double p = patch(x, z);
        int wl = waterAt(x, z);
        if (wl >= 0) {
            if (h < wl) return p > 0.2 ? SAND : GRAVEL;       // lake bed
            if (h <= wl + 2) return p > 0.0 ? GRAVEL : SAND;  // beach
        }
        double pw = plainsWeight(x, z);
        if (pw > 0.55 && slope <= 3) return GRASS;

        double alt = (double) h / H;
        double a = alt + 0.07 * p;
        // rocky palette: stone, andesite, tuff, and dark deepslate crags higher up
        int rock = p > 0.3 ? ANDESITE : (p < -0.3 ? TUFF : STONE);
        if (a > 0.72 && p < -0.38) rock = DEEPSLATE;
        else if (a > 0.72 && slope > 3.0 && p > 0.1) rock = DEEPSLATE;

        if (tarnWeight(x, z) > 0.35 && slope <= 3) {
            if (a < 0.45 && p < -0.1) return GRASS;
            return p > 0.35 ? GRAVEL : rock;                  // rocky bench like the reference photo
        }
        // peaks are bare rock; only thin snow on flat ledges and in sheltered patches
        if (a > 0.80 && slope < 1.2 && p > -0.1) return SNOW;
        if (a > 0.68 && p > 0.42 && slope < 1.8) return SNOW;
        if (a > 0.55) {
            if (slope < 1.0 && p > 0) return GRAVEL;
            return rock;
        }
        double grassMax = 4.0 - 2.6 * (Math.max(0, a) / 0.55);
        if (slope <= grassMax) return (p > 0.6 && a > 0.3) ? GRAVEL : GRASS;
        return rock;
    }
}
