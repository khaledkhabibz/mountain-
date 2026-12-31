package dev.mountainrod;

import java.util.Random;

/**
 * Pure-math mountain description (no Minecraft classes). Heights are RELATIVE to the base (0 = base level).
 *
 * All rock (so biome tint can never change how it looks), very wide, with spurs, gullies, ridges and side peaks.
 * Near the top there is an irregular, flat, solid rock PLATFORM for the player to build on, with a horn peak
 * and crags rising beside it. Everything is computed from coordinates RELATIVE to the click point and a fixed
 * seed, so the mountain has the same shape every time, wherever it is built.
 */
final class TerrainShape {
    static final int STONE = 0, ANDESITE = 1, TUFF = 2, GRAVEL = 3, DEEPSLATE = 4;

    final int ox, oz, H, R;
    final double rpl;      // platform radius (before outline wobble)
    final int Hs;          // platform level (relative)
    private final Noise n;
    private final double[] pkX, pkZ, pkH, pkW;
    private final double hornX, hornZ, hornH, hornW;
    private final double platAng, platStretch;

    TerrainShape(long seed, int ox, int oz, int H, int R) {
        this.n = new Noise(seed);
        this.ox = ox; this.oz = oz; this.H = H; this.R = R;
        Random r = new Random(seed ^ 0x5DEECE66DL);

        rpl = Math.max(40, Math.min(130, R * 0.085));
        Hs = (int) Math.floor(0.88 * H);
        platAng = r.nextDouble() * Math.PI;
        platStretch = 1.25 + 0.2 * r.nextDouble();

        double ha = r.nextDouble() * Math.PI * 2;
        hornX = Math.cos(ha) * rpl * 1.3;
        hornZ = Math.sin(ha) * rpl * 1.3;
        hornH = 0.15 * H;
        hornW = rpl * 0.5;

        int count = R >= 900 ? 6 : 5;
        pkX = new double[count]; pkZ = new double[count]; pkH = new double[count]; pkW = new double[count];
        for (int i = 0; i < count; i++) {
            double ang = (i + 0.15 + r.nextDouble() * 0.7) / count * Math.PI * 2;
            double rad = R * (0.34 + 0.32 * r.nextDouble());
            pkX[i] = Math.cos(ang) * rad;
            pkZ[i] = Math.sin(ang) * rad;
            pkH[i] = H * (0.26 + 0.26 * r.nextDouble());
            pkW[i] = R * (0.06 + 0.06 * r.nextDouble());
        }
    }

    // ------------------------------------------------------------------ helpers (all in RELATIVE coordinates)

    private static double smooth(double a, double b, double v) {
        double t = Math.max(0, Math.min(1, (v - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    private double patchRel(double x, double z) { return n.perlin(x * 0.06 + 300, z * 0.06 - 120); }

    /** elliptical, wobbly distance from the platform centre */
    private double platDist(double x, double z) {
        double c = Math.cos(platAng), s = Math.sin(platAng);
        double u = (x * c + z * s) / platStretch, v = -x * s + z * c;
        double d = Math.sqrt(u * u + v * v);
        return d * (1 + 0.32 * n.fbm(x * 0.012 + 77, z * 0.012 - 33, 3));
    }

    private double platformWeightRel(double x, double z) {
        return 1 - smooth(rpl, rpl * 3.0, platDist(x, z));
    }

    /** The mountain itself, no platform. */
    private double massif(double x, double z) {
        double dist = Math.sqrt(x * x + z * z);
        if (dist >= R) return 0;
        double s = dist / R;
        double base = 0.90 * H * Math.pow(1 - s, 1.4);

        double ang = Math.atan2(z, x);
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

        return Math.max(0, base + ridgeTerm - gully + rough + peaks);
    }

    private double heightRel(double x, double z) {
        double h = massif(x, z);
        if (Math.sqrt(x * x + z * z) >= R) return 0;

        // flat rock platform on top, with a natural uneven outline
        double w = platformWeightRel(x, z);
        if (w > 0) {
            double target = Hs + 1.6 * n.fbm(x * 0.05 + 5, z * 0.05 - 9, 3);
            h = h + (target - h) * w;
        }

        // crags along the platform rim (broken, irregular - not a ring)
        double pd = platDist(x, z);
        double rimMask = smooth(rpl * 0.95, rpl * 1.5, pd) * (1 - smooth(rpl * 2.2, rpl * 3.4, pd));
        double crags = n.ridged(x * 0.010 + 40, z * 0.010 - 13, 3);
        h += 0.04 * H * Math.max(0, crags - 0.35) * rimMask;

        // a horn peak right beside the platform
        double ex = x - hornX, ez = z - hornZ;
        h += hornH * Math.exp(-(ex * ex + ez * ez) / (2 * hornW * hornW));

        // soft limit so the very top is never a flat cap
        double lim = 0.97 * H;
        if (h > lim) h = lim + 0.03 * H * Math.tanh((h - lim) / (0.03 * H));
        return Math.max(0, h);
    }

    // ------------------------------------------------------------------ public API (ABSOLUTE world x/z)

    /** Surface height above base, in blocks. 0 or less = no mountain here. */
    int height(int x, int z) { return (int) Math.floor(heightRel(x - ox, z - oz)); }

    double patch(int x, int z) { return patchRel(x - ox, z - oz); }

    /** 0..1: how much this column is the flat build platform (used for a thicker fill underneath). */
    double plainsWeight(int x, int z) { return platformWeightRel(x - ox, z - oz); }

    /** Where to put the owner when finished: the middle of the platform. */
    double[] spawnXZ() { return new double[]{ox + 0.5, oz + 0.5}; }

    /** Which block tops this column. slope = biggest height difference to a neighbouring column. */
    int material(int x, int z, int h, double slope) {
        double rx = x - ox, rz = z - oz;
        double p = patchRel(rx, rz);
        double alt = (double) h / H;
        double a = alt + 0.06 * p;

        // flat build platform: light stone with gravel patches
        if (platformWeightRel(rx, rz) > 0.6 && slope <= 3) {
            return p > 0.35 ? GRAVEL : (p < -0.35 ? ANDESITE : STONE);
        }
        // dark crags up high
        if (a > 0.74 && (p < -0.30 || slope > 3.4)) return DEEPSLATE;
        // scree on gentle slopes
        if (slope < 1.1 && p > 0.0) return GRAVEL;
        // rock strata: layered bands, like real cliffs
        int band = Math.floorMod((int) Math.floor(h / 5.0 + 2.5 * p), 6);
        switch (band) {
            case 3: return ANDESITE;
            case 5: return TUFF;
            default: return STONE;
        }
    }
}
