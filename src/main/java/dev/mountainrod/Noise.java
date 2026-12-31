package dev.mountainrod;

import java.util.Random;

/** Small self-contained 2D Perlin noise. No Minecraft classes. */
final class Noise {
    private final int[] perm = new int[512];

    Noise(long seed) {
        Random r = new Random(seed);
        int[] p = new int[256];
        for (int i = 0; i < 256; i++) p[i] = i;
        for (int i = 255; i > 0; i--) {
            int j = r.nextInt(i + 1);
            int t = p[i]; p[i] = p[j]; p[j] = t;
        }
        for (int i = 0; i < 512; i++) perm[i] = p[i & 255];
    }

    private static double fade(double t) { return t * t * t * (t * (t * 6 - 15) + 10); }
    private static double lerp(double t, double a, double b) { return a + t * (b - a); }

    private static double grad(int h, double x, double y) {
        switch (h & 7) {
            case 0: return x + y;
            case 1: return x - y;
            case 2: return -x + y;
            case 3: return -x - y;
            case 4: return x;
            case 5: return -x;
            case 6: return y;
            default: return -y;
        }
    }

    /** Roughly -1..1 */
    double perlin(double x, double z) {
        int xi = (int) Math.floor(x), zi = (int) Math.floor(z);
        double xf = x - xi, zf = z - zi;
        xi &= 255; zi &= 255;
        double u = fade(xf), v = fade(zf);
        int aa = perm[perm[xi] + zi], ab = perm[perm[xi] + zi + 1];
        int ba = perm[perm[xi + 1] + zi], bb = perm[perm[xi + 1] + zi + 1];
        double x1 = lerp(u, grad(aa, xf, zf), grad(ba, xf - 1, zf));
        double x2 = lerp(u, grad(ab, xf, zf - 1), grad(bb, xf - 1, zf - 1));
        return lerp(v, x1, x2) * 1.4142;
    }

    /** Fractal noise, roughly -1..1 */
    double fbm(double x, double z, int octaves) {
        double sum = 0, amp = 1, norm = 0, f = 1;
        for (int i = 0; i < octaves; i++) {
            sum += amp * perlin(x * f + i * 17.3, z * f - i * 9.7);
            norm += amp; amp *= 0.5; f *= 2;
        }
        return sum / norm;
    }

    /** Ridged fractal noise, roughly 0..1 (sharp crests). */
    double ridged(double x, double z, int octaves) {
        double sum = 0, amp = 1, norm = 0, f = 1, weight = 1;
        for (int i = 0; i < octaves; i++) {
            double p = Math.min(1.0, Math.abs(perlin(x * f + i * 31.1, z * f + i * 13.7)));
            double r = 1.0 - p;
            r *= r;
            r *= weight;
            weight = Math.max(0, Math.min(1, r * 1.6));
            sum += r * amp;
            norm += amp; amp *= 0.5; f *= 2;
        }
        return sum / norm;
    }
}
