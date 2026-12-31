package dev.mountainrod;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Builds the mountain a few columns per tick (time-budgeted) so the server never freezes.
 * Work order: chunk by chunk, from the centre outwards.
 */
final class MountainJob {
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState ANDESITE = Blocks.ANDESITE.defaultBlockState();
    private static final BlockState TUFF = Blocks.TUFF.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState COARSE = Blocks.COARSE_DIRT.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState SAND = Blocks.SAND.defaultBlockState();
    private static final BlockState SNOW = Blocks.SNOW_BLOCK.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();

    final ServerLevel level;
    final UUID owner;
    final TerrainShape shape;
    final int baseY;
    final boolean solid;
    final int budgetMs;
    private final int shell = 10;

    private final int[] chunkX, chunkZ;
    private int chunkIdx = 0;
    private int col = 0;
    private boolean gridReady = false;
    private final int[][] grid = new int[18][18];
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    long placed = 0;
    final long startMillis = System.currentTimeMillis();
    private int sinceCheck = 0;

    MountainJob(ServerLevel level, UUID owner, int cx, int cz, int baseY, int H, int R, boolean solid, int budgetMs) {
        this.level = level;
        this.owner = owner;
        this.baseY = baseY;
        this.solid = solid;
        this.budgetMs = budgetMs;
        this.shape = new TerrainShape(System.nanoTime(), cx, cz, H, R);

        List<int[]> list = new ArrayList<>();
        int minCx = (cx - R) >> 4, maxCx = (cx + R) >> 4, minCz = (cz - R) >> 4, maxCz = (cz + R) >> 4;
        for (int a = minCx; a <= maxCx; a++) {
            for (int b = minCz; b <= maxCz; b++) {
                double dx = a * 16 + 8 - cx, dz = b * 16 + 8 - cz;
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d <= R + 12) list.add(new int[]{a, b, (int) d});
            }
        }
        list.sort(Comparator.comparingInt(o -> o[2]));
        chunkX = new int[list.size()];
        chunkZ = new int[list.size()];
        for (int i = 0; i < list.size(); i++) { chunkX[i] = list.get(i)[0]; chunkZ[i] = list.get(i)[1]; }
    }

    int totalChunks() { return chunkX.length; }
    double progress() { return chunkX.length == 0 ? 1.0 : (chunkIdx + col / 256.0) / chunkX.length; }

    /** @return true when finished */
    boolean tick(MinecraftServer server) {
        long deadline = System.nanoTime() + budgetMs * 1_000_000L;
        while (System.nanoTime() < deadline) {
            if (chunkIdx >= chunkX.length) return true;
            int cx = chunkX[chunkIdx], cz = chunkZ[chunkIdx];
            if (!gridReady) {
                Compat.loadChunk(level, cx, cz);
                computeGrid(cx, cz);
                gridReady = true;
                col = 0;
                continue;
            }
            if (col >= 256) { chunkIdx++; gridReady = false; continue; }
            int lx = col & 15, lz = col >> 4;
            col++;
            processColumn(cx * 16 + lx, cz * 16 + lz, lx + 1, lz + 1);
        }
        if (++sinceCheck >= 10) { sinceCheck = 0; rescueOwner(server); }
        return false;
    }

    private void computeGrid(int cx, int cz) {
        for (int i = 0; i < 18; i++)
            for (int j = 0; j < 18; j++)
                grid[i][j] = shape.height(cx * 16 + i - 1, cz * 16 + j - 1);
    }

    private void processColumn(int x, int z, int gx, int gz) {
        int h = grid[gx][gz];
        if (h <= 0) return;
        int topY = baseY + h;
        int ground = Compat.groundTop(level, x, z);
        if (topY <= ground) return;

        int hE = grid[gx + 1][gz], hW = grid[gx - 1][gz], hN = grid[gx][gz - 1], hS = grid[gx][gz + 1];
        int maxDrop = Math.max(0, Math.max(Math.max(h - hE, h - hW), Math.max(h - hN, h - hS)));
        double slope = Math.max(Math.max(Math.abs(h - hE), Math.abs(h - hW)), Math.max(Math.abs(h - hN), Math.abs(h - hS)));

        int bottom = ground - 2;
        if (!solid) bottom = Math.max(bottom, topY - Math.max(shell, maxDrop + 2));
        bottom = Math.max(bottom, Compat.minY(level));
        int top = Math.min(topY, Compat.maxY(level));

        double dist = shape.dist(x, z);
        double alt = (double) h / shape.H;
        double p = shape.patch(x, z);
        boolean underwater = dist < shape.rl && h < shape.waterLevel();

        BlockState topS, fillS;
        if (underwater) { topS = p > 0.2 ? SAND : GRAVEL; fillS = GRAVEL; }
        else if (dist <= shape.rp && slope <= 3) { topS = GRASS; fillS = DIRT; }
        else if (alt < 0.32) {
            if (slope < 2.4) { topS = p < -0.3 ? COARSE : GRASS; fillS = DIRT; }
            else { topS = STONE; fillS = STONE; }
        } else if (alt < 0.55) {
            if (slope < 1.8) { topS = p > 0.05 ? GRASS : COARSE; fillS = DIRT; }
            else { topS = p > 0.2 ? ANDESITE : STONE; fillS = STONE; }
        } else if (alt < 0.72) {
            if (slope < 1.2) { topS = GRAVEL; fillS = STONE; }
            else { topS = p > 0.25 ? ANDESITE : (p < -0.25 ? TUFF : STONE); fillS = STONE; }
        } else {
            if (slope < 2.6) { topS = SNOW; fillS = STONE; }
            else { topS = p > 0.3 ? ANDESITE : STONE; fillS = STONE; }
        }

        for (int y = bottom; y <= top; y++) {
            BlockState s;
            if (y == topY) s = topS;
            else if (y >= topY - 3) s = fillS;
            else s = bodyBlock(x, y, z);
            pos.set(x, y, z);
            Compat.set(level, pos, s);
            placed++;
        }

        if (underwater) {
            int water = Math.min(baseY + shape.waterLevel(), Compat.maxY(level));
            for (int y = topY + 1; y <= water; y++) {
                pos.set(x, y, z);
                Compat.set(level, pos, WATER);
                placed++;
            }
        }
    }

    private static BlockState bodyBlock(int x, int y, int z) {
        int hsh = (x * 73856093) ^ (y * 19349663) ^ (z * 83492791);
        return ((hsh >>> 3) % 31 == 0) ? ANDESITE : STONE;
    }

    /** If the owner got buried by the growing mountain, lift them to the surface. */
    private void rescueOwner(MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        if (player == null || !Compat.inLevel(player, level)) return;
        BlockPos feet = player.blockPosition();
        if (Compat.isSolidish(level, feet) || Compat.isSolidish(level, feet.above())) {
            int y = Compat.surfaceFree(level, feet.getX(), feet.getZ());
            Compat.teleport(player, feet.getX() + 0.5, y, feet.getZ() + 0.5);
        }
    }

    /** Summit viewpoint next to the lake (on the village plateau). */
    double[] summitSpot() {
        return new double[]{shape.cx + shape.rl + 8.5, baseY + shape.H + 1, shape.cz + 0.5};
    }
}
