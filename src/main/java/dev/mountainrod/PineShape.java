package dev.mountainrod;

/** Pure geometry of a small spruce/pine, shared by placing and by undo. */
final class PineShape {
    private PineShape() {}

    interface Sink { void put(int x, int y, int z, boolean log); }

    static int heightFor(int x, int z) { return 7 + Math.floorMod(x * 31 + z * 17, 7); }

    /** y = first trunk block (the block just above the ground). */
    static void shape(int x, int y, int z, int h, Sink s) {
        int top = y + h;
        for (int i = 0; i < h; i++) s.put(x, y + i, z, true);
        for (int ly = y + 3; ly <= top; ly++) {
            int k = top - ly;
            int r = k == 0 ? 0 : (k <= 2 ? 1 : (k <= 4 ? 2 : 3));
            if (r >= 2 && (ly & 1) == 1) r--;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dz * dz > r * r + 1) continue;
                    if (dx == 0 && dz == 0 && ly < top) continue;
                    s.put(x + dx, ly, z + dz, false);
                }
            }
        }
        s.put(x, top + 1, z, false);
    }
}
