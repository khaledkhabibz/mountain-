package dev.mountainrod;

import java.util.Random;

/**
 * Pure-math mountain description (no Minecraft classes). Heights are RELATIVE to the base (0 = base level).
 *
 * A wide mountain with a real pointed rocky peak, radiating spurs, gullies and side peaks. High on the mountain,
 * right below the peak, is a big flat, grassy build area (a "basin", about 200 x 200 blocks) with an irregular outline.
 * Grass + pine forests low down, rock higher up, snow on the top.
 *
 * Everything is computed from coordinates RELATIVE to the click point and a fixed seed, so the shape is the
 * same every time, wherever it is built.
 */
final class TerrainShape {
    static final int GRASS = 0, STONE = 1, ANDESITE = 2, TUFF = 3, GRAVEL = 4, SAND = 5, SNOW = 6, DEEPSLATE = 7;

    final int ox, oz, H, R;
    final double rpl;          // build-area radius
    final double bx, bz;       // build-area centre (relative)
    final double dirX, dirZ;   // unit vector peak -> build area
    final int Hb;              // build-area level (relative)

    private final Noise n;
    private final double[] pkX, pkZ, pkH, pkW;
    private final double crestUx, crestUz;
    private final double platAng, platStretch;

    TerrainShape(long seed, int ox, int oz, int H, int R) {
        this.n = new Noise(seed);
        this.ox = ox; this.oz = oz; this.H = H; this.R = R;
        Random r = new Random(seed ^ 0x5DEECE66DL);

        rpl = Math.max(40, Math.min(100, R * 0.09));
        double angB = r.nextDouble() * Math.PI * 2;
        dirX = Math.cos(angB); dirZ = Math.sin(angB);
        double bdist = Math.max(0.17 * R, rpl * 2.9);
        bx = dirX * bdist; bz = dirZ * bdist;
        platAng = r.nextDouble() * Math.PI;
        platStretch = 1.2 + 0.25 * r.nextDouble();

        double ca = r.nextDouble() * Math.PI;
        crestUx = Math.cos(ca); crestUz = Math.sin(ca);

        int count = R >= 900 ? 6 : 5;
        pkX = new double[count]; pkZ = new double[count]; pkH = new double[count]; pkW = new double[count];
        for (int i = 0; i < count; i++) {
            double ang = angB + 0.75 + (i + 0.15 + r.nextDouble() * 0.7) / count * (Math.PI * 2 - 1.5);
            double rad = R * (0.34 + 0.32 * r.nextDouble());
            pkX[i] = Math.cos(ang) * rad;
            pkZ[i] = Math.sin(ang) * rad;
            pkH[i] = H * (0.26 + 0.26 * r.nextDouble());
            pkW[i] = R * (0.06 + 0.06 * r.nextDouble());
        }
        Hb = (int) Math.floor(massif(bx, bz));
    }

    // ------------------------------------------------------------------ helpers (RELATIVE coordinates)

    private static double smooth(double a, double b, double v) {
        double t = Math.max(0, Math.min(1, (v - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    private double patchRel(double x, double z) { return n.perlin(x * 0.06 + 300, z * 0.06 - 120); }

    private double forestRel(double x, double z) { return n.perlin(x * 0.006 + 900, z * 0.006 - 500); }

    /** elliptical, wobbly distance from the build-area centre */
    private double plainsDist(double x, double z) {
        double dx = x - bx, dz = z - bz;
        double c = Math.cos(platAng), s = Math.sin(platAng);
        double u = (dx * c + dz * s) / platStretch, v = -dx * s + dz * c;
        double d = Math.sqrt(u * u + v * v);
        return d * (1 + 0.24 * n.fbm(x * 0.012 + 77, z * 0.012 - 33, 3));
    }

    private double plainsWeightRel(double x, double z) {
        return 1 - smooth(rpl, rpl * 2.1, plainsDist(x, z));
    }

    /** The mountain itself - no build area. */
    private double massif(double x, double z) {
        double dist = Math.sqrt(x * x + z * z);
        if (dist >= R) return 0;
        double s = dist / R;
        double base = 0.93 * H * Math.pow(1 - s, 1.3);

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

        double along = x * crestUx + z * crestUz, perp = -x * crestUz + z * crestUx;
        double crest = 0.05 * H * Math.exp(-(along * along) / (2 * (0.16 * R) * (0.16 * R)) - (perp * perp) / (2 * (0.035 * R) * (0.035 * R)));
        double tip = 0.05 * H * Math.exp(-(dist * dist) / (2 * (0.03 * R) * (0.03 * R)));

        double h = base + ridgeTerm - gully + rough + peaks + crest + tip;
        double lim = 0.97 * H;
        if (h > lim) h = lim + 0.03 * H * Math.tanh((h - lim) / (0.03 * H));
        return Math.max(0, h);
    }

    private double heightRel(double x, double z) {
        double h = massif(x, z);
        if (Math.sqrt(x * x + z * z) >= R) return 0;
        double w = plainsWeightRel(x, z);
        if (w > 0) {
            double target = Hb + 2.5 * n.fbm(x * 0.015 + 400, z * 0.015 - 200, 3);
            h = h + (target - h) * w;
        }
        return Math.max(0, h);
    }

    // ------------------------------------------------------------------ public API (ABSOLUTE world x/z)

    /** Surface height above base, in blocks. 0 or less = no mountain here. */
    int height(int x, int z) { return (int) Math.floor(heightRel(x - ox, z - oz)); }

    double patch(int x, int z) { return patchRel(x - ox, z - oz); }

    /** 0..1: how much this column belongs to the flat build area (used for a thicker fill underneath). */
    double plainsWeight(int x, int z) { return plainsWeightRel(x - ox, z - oz); }

    /** Where to put the owner when finished: middle of the build area (absolute x/z). */
    double[] spawnXZ() { return new double[]{ox + bx + 0.5, oz + bz + 0.5}; }

    boolean tree(int x, int z, int h, double slope) {
        double rx = x - ox, rz = z - oz;
        if (slope > 2.0) return false;
        double pw = plainsWeightRel(rx, rz);
        if (pw > 0.35) return false;
        double alt = (double) h / H;
        boolean margin = pw > 0.05;
        if (!margin && (alt < 0.02 || alt > 0.40)) return false;
        int hash = (x * 73856093) ^ (z * 19349663);
        int m = Math.floorMod(hash >>> 2, 1000);
        double chance = forestRel(rx, rz) > 0.0 ? 0.035 : 0.004;
        if (margin) chance = 0.012;
        else if (alt > 0.30) chance *= (0.40 - alt) / 0.10;
        return m < chance * 1000;
    }

    /** Which block tops this column. slope = biggest height difference to a neighbouring column. */
    int material(int x, int z, int h, double slope, boolean ridgeTop) {
        double rx = x - ox, rz = z - oz;
        double p = patchRel(rx, rz);
        if (plainsWeightRel(rx, rz) > 0.55 && slope <= 3) return GRASS;

        double alt = (double) h / H;
        double a = alt + 0.07 * p;
        int rock = p > 0.3 ? ANDESITE : (p < -0.3 ? TUFF : STONE);
        if (a > 0.72 && (p < -0.38 || (slope > 3.0 && p > 0.1))) rock = DEEPSLATE;

        // snow: caps on the high ground, ridge tops, and patches that blend into the rock
        if (ridgeTop && a > 0.60) return SNOW;
        if (a > 0.74 && slope < 2.4 + (a - 0.74) * 8) return SNOW;
        if (a > 0.62 && p > 0.30 && slope < 2.2) return SNOW;
        if (a > 0.55) {
            if (slope < 1.0 && p > 0) return GRAVEL;
            return rock;
        }
        double grassMax = 4.0 - 2.6 * (Math.max(0, a) / 0.55);
        if (slope <= grassMax) return (p > 0.6 && a > 0.3) ? GRAVEL : GRASS;
        return rock;
    }
}
