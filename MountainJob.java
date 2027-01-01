package dev.mountainrod;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Builds the mountain a few columns per tick (time-budgeted). Work order: chunk by chunk, centre outwards.
 * Hollow shell on the slopes, solid in the top part. Every original block is logged for /mountain undo.
 */
final class MountainJob extends Task {
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState ANDESITE = Blocks.ANDESITE.defaultBlockState();
    private static final BlockState TUFF = Blocks.TUFF.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState SAND = Blocks.SAND.defaultBlockState();
    private static final BlockState SNOW = Blocks.SNOW_BLOCK.defaultBlockState();
    private static final BlockState DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState();
    /** indexed by TerrainShape.GRASS, STONE, ANDESITE, TUFF, GRAVEL, SAND, SNOW, DEEPSLATE */
    private static final BlockState[] TOP = {GRASS, STONE, ANDESITE, TUFF, GRAVEL, SAND, SNOW, DEEPSLATE};

    /** Everything at or above this fraction of the height is solid (peaks feel real). */
    /** fixed seed: the same mountain every time */
    static final long FIXED_SEED = 0x4D4F554E5441L;
    static final double SUMMIT_SOLID = 0.94;
    private static final int SHELL = 6;
    private static final int NEAR_CHUNKS = 14;
    /** chunks requested ahead so the server generates them on its worker threads while we build */
    private static final int LOOKAHEAD = 24;
    private static final int MAX_WAIT_TICKS = 400;

    final ServerLevel level;
    final TerrainShape shape;
    final int baseY;
    final boolean solid;
    final int budgetMs;
    final UndoLog undo;

    private final int[] chunkX, chunkZ;
    private int chunkIdx = 0;
    private int col = 0;
    private boolean gridReady = false;
    private boolean nearOwner = true;
    private int ownerCx = Integer.MIN_VALUE, ownerCz = Integer.MIN_VALUE;
    private final int[][] grid = new int[18][18];
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private int sinceCheck = 0;
    private long genNanos = 0, workNanos = 0;
    private int trees = 0;
    private int forcedUpTo = 0;
    private int waitTicks = 0;
    private int memPause = 0;
    private int graceTicks = 0;
    private long workTicks = 0;
    private static final int SAVE_EVERY = 150;
    private long memPauseTotal = 0;
    private int stalledTicks = 0;
    private long ticksRun = 0;

    MountainJob(ServerLevel level, UUID owner, int cx, int cz, int baseY, int H, int R, int style, boolean solid, int budgetMs, UndoLog undo) {
        super(owner);
        this.level = level;
        this.baseY = baseY;
        this.solid = solid;
        this.budgetMs = budgetMs;
        this.undo = undo;
        this.shape = new TerrainShape(FIXED_SEED, cx, cz, H, R, style);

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
    @Override double progress() { return chunkX.length == 0 ? 1.0 : (chunkIdx + col / 256.0) / chunkX.length; }
    @Override String name() { return "Mountain"; }

    private static double liveFraction() {
        long used = 0;
        for (java.lang.management.MemoryPoolMXBean pool : java.lang.management.ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() != java.lang.management.MemoryType.HEAP) continue;
            java.lang.management.MemoryUsage u = pool.getCollectionUsage();
            if (u != null) used += Math.max(0, u.getUsed());
        }
        return used / (double) Runtime.getRuntime().maxMemory();
    }

    @Override
    String details() {
        long ms = Math.max(1, System.currentTimeMillis() - startMillis);
        double rate = placed * 1000.0 / ms;
        double p = Math.max(0.0001, progress());
        long etaSec = (long) (ms / 1000.0 / p - ms / 1000.0);
        long total = Math.max(1, genNanos + workNanos);
        Runtime rt = Runtime.getRuntime();
        return String.format("%,.0f blocks/s, waiting for chunk generation %d%% of ticks, paused for memory %d%% of ticks, memory in use after cleanup %d%%, %d trees, ETA about %d:%02d",
            rate, stalledTicks * 100L / Math.max(1, ticksRun), memPauseTotal * 100L / Math.max(1, ticksRun),
            (long) (liveFraction() * 100), trees, etaSec / 60, etaSec % 60);
    }

    @Override
    boolean tick(MinecraftServer server) throws IOException {
        ticksRun++;
        // memory guard: pause only when the memory that is STILL IN USE after the last garbage collection is nearly full
        // (plain "used" memory also counts garbage that simply hasn't been cleaned yet, which is not a problem)
        if (graceTicks > 0) {
            graceTicks--;
        } else if (liveFraction() > 0.88) {
            memPause++; memPauseTotal++;
            if (memPause == 40 || memPause % 400 == 0) System.gc();   // refresh the reading / free garbage
            if (memPause < 800) return false;
            memPause = 0; graceTicks = 60;                            // stuck: build a little anyway, then check again
        } else {
            memPause = 0;
        }
        // save to disk regularly: keeps the finished part safe if the game crashes, and frees the memory the chunks use
        if (++workTicks % SAVE_EVERY == 0) Compat.runCommand(server, "save-all flush");
        long t0 = System.nanoTime();
        long deadline = t0 + budgetMs * 1_000_000L;
        boolean done = false;
        // keep a window of chunks requested ahead: the server generates them in parallel in the background
        int want = Math.min(chunkX.length, chunkIdx + LOOKAHEAD);
        while (forcedUpTo < want) { Compat.forceChunk(level, chunkX[forcedUpTo], chunkZ[forcedUpTo], true); forcedUpTo++; }
        while (System.nanoTime() < deadline) {
            if (chunkIdx >= chunkX.length) { done = true; break; }
            int cx = chunkX[chunkIdx], cz = chunkZ[chunkIdx];
            if (!gridReady) {
                if (!Compat.chunkReady(level, cx, cz) && waitTicks < MAX_WAIT_TICKS) {
                    waitTicks++; stalledTicks++;
                    break; // not generated yet: give the tick back to the game and check again next tick
                }
                waitTicks = 0;
                long g0 = System.nanoTime();
                Compat.loadChunk(level, cx, cz);
                genNanos += System.nanoTime() - g0;
                computeGrid(cx, cz);
                nearOwner = ownerCx == Integer.MIN_VALUE
                    || Math.max(Math.abs(cx - ownerCx), Math.abs(cz - ownerCz)) <= NEAR_CHUNKS;
                gridReady = true;
                col = 0;
                continue;
            }
            if (col >= 256) { Compat.forceChunk(level, cx, cz, false); chunkIdx++; gridReady = false; continue; }
            int lx = col & 15, lz = col >> 4;
            col++;
            processColumn(cx * 16 + lx, cz * 16 + lz, lx, lz);
        }
        workNanos += System.nanoTime() - t0;
        if (undo != null) undo.flush();
        if (++sinceCheck >= 10) { sinceCheck = 0; rescueOwner(server); }
        return done;
    }

    private void computeGrid(int cx, int cz) {
        for (int i = 0; i < 18; i++)
            for (int j = 0; j < 18; j++)
                grid[i][j] = shape.height(cx * 16 + i - 1, cz * 16 + j - 1);
    }

    private void processColumn(int x, int z, int lx, int lz) throws IOException {
        int gx = lx + 1, gz = lz + 1;
        int h = grid[gx][gz];
        if (h <= 0) return;
        int topY = baseY + h;
        int ground = Compat.groundTop(level, x, z);
        if (topY <= ground) return;

        int hE = grid[gx + 1][gz], hW = grid[gx - 1][gz], hN = grid[gx][gz - 1], hS = grid[gx][gz + 1];
        int maxDrop = Math.max(0, Math.max(Math.max(h - hE, h - hW), Math.max(h - hN, h - hS)));
        double slope = Math.max(Math.max(Math.abs(h - hE), Math.abs(h - hW)), Math.max(Math.abs(h - hN), Math.abs(h - hS)));
        boolean ridgeTop = h >= hE && h >= hW && h >= hN && h >= hS;

        int minY = Compat.minY(level), maxY = Compat.maxY(level);
        int bottom = ground - 2;
        if (!solid) {
            int shell = SHELL + (int) (shape.plainsWeight(x, z) * 40);
            bottom = Math.max(bottom, topY - Math.max(shell, maxDrop + 2));
            int solidFrom = baseY + (int) Math.ceil(shape.H * SUMMIT_SOLID);
            if (topY >= solidFrom) bottom = Math.max(ground - 2, Math.min(bottom, solidFrom));
        }
        bottom = Math.max(bottom, minY);
        int top = Math.min(topY, maxY);

        int code = shape.material(x, z, h, slope, ridgeTop);
        BlockState topS = TOP[code];
        BlockState fillS = code == TerrainShape.GRASS ? DIRT
            : code == TerrainShape.SNOW ? STONE
            : code == TerrainShape.SAND ? GRAVEL
            : topS;

        if (undo != null) undo.column(level, x, z, bottom, top);

        for (int y = bottom; y <= top; y++) {
            BlockState st;
            if (y == topY) st = topS;
            else if (y >= topY - 3) st = fillS;
            else st = bodyBlock(x, y, z);
            pos.set(x, y, z);
            Compat.set(level, pos, st, nearOwner);
            placed++;
        }

        // pine trees (kept 3 blocks inside the chunk so a tree never touches a neighbouring chunk)
        if (code == TerrainShape.GRASS && lx >= 3 && lx <= 12 && lz >= 3 && lz <= 12 && topY < maxY - 20
            && shape.tree(x, z, h, slope)) {
            int th = PineShape.heightFor(x, z);
            if (undo != null) undo.tree(x, topY + 1, z, th);
            placePine(x, topY + 1, z, th);
            trees++;
        }
    }

    private void placePine(int x, int y, int z, int h) {
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        PineShape.shape(x, y, z, h, (px, py, pz, log) -> {
            p.set(px, py, pz);
            if (Compat.isAir(level, p)) {
                Compat.set(level, p, log ? Compat.SPRUCE_LOG : Compat.SPRUCE_LEAVES, nearOwner);
                placed++;
            }
        });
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
        ownerCx = feet.getX() >> 4;
        ownerCz = feet.getZ() >> 4;
        if (Compat.isSolidish(level, feet) || Compat.isSolidish(level, feet.above())) {
            int y = Compat.surfaceFree(level, feet.getX(), feet.getZ());
            Compat.teleport(player, feet.getX() + 0.5, y, feet.getZ() + 0.5);
        }
    }

    @Override
    void close() {
        // release every chunk we asked the server to keep loaded
        for (int i = chunkIdx; i < forcedUpTo && i < chunkX.length; i++) Compat.forceChunk(level, chunkX[i], chunkZ[i], false);
        forcedUpTo = chunkIdx;
        if (undo != null) undo.close();
    }

    @Override
    String finishMessage() {
        return "Done! " + String.format("%,d", placed) + " blocks, " + trees + " trees. Teleported you to the flat build area. /mountain undo removes it.";
    }

    @Override
    double[] finishSpot() {
        double[] xz = shape.spawnXZ();
        int px = (int) Math.floor(xz[0]), pz = (int) Math.floor(xz[1]);
        return new double[]{px + 0.5, baseY + shape.height(px, pz) + 1, pz + 0.5};
    }
}
