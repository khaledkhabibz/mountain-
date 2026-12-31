package dev.mountainrod;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.zip.GZIPInputStream;

/** Restores the blocks saved by UndoLog, a few columns per tick. */
final class UndoJob extends Task {
    private static final class Counting extends FilterInputStream {
        long count = 0;
        Counting(InputStream in) { super(in); }
        @Override public int read() throws IOException { int b = super.read(); if (b >= 0) count++; return b; }
        @Override public int read(byte[] b, int o, int l) throws IOException { int n = super.read(b, o, l); if (n > 0) count += n; return n; }
    }

    final ServerLevel level;
    final Path file;
    final int budgetMs;
    private final Counting counting;
    private final DataInputStream in;
    private final long fileSize;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private int lastCx = Integer.MIN_VALUE, lastCz = Integer.MIN_VALUE;
    private boolean finished = false;

    /** @throws IOException if the file is unreadable or from a different dimension */
    UndoJob(ServerLevel level, UUID owner, Path file, int budgetMs) throws IOException {
        super(owner);
        this.level = level;
        this.file = file;
        this.budgetMs = budgetMs;
        this.fileSize = Math.max(1, Files.size(file));
        this.counting = new Counting(new FileInputStream(file.toFile()));
        this.in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(counting, 1 << 16), 1 << 16));
        String magic = in.readUTF();
        String dim = in.readUTF();
        if (!"MOUNTAIN_UNDO_1".equals(magic)) { in.close(); throw new IOException("not an undo file"); }
        if (!dim.equals(Compat.dimensionName(level))) {
            in.close();
            throw new IOException("This undo belongs to another dimension (" + dim + "). Run /mountain undo there.");
        }
    }

    @Override String name() { return "Undo"; }
    @Override double progress() { return finished ? 1.0 : Math.min(0.999, counting.count / (double) fileSize); }

    @Override
    boolean tick(MinecraftServer server) throws IOException {
        long deadline = System.nanoTime() + budgetMs * 1_000_000L;
        while (System.nanoTime() < deadline) {
            int type;
            try {
                type = in.readByte();
            } catch (EOFException e) {
                finished = true;
                return true;
            }
            try {
                if (type == UndoLog.COLUMN) readColumn();
                else if (type == UndoLog.TREE) readTree();
                else throw new IOException("corrupt undo file (record type " + type + ")");
            } catch (EOFException e) { // file was cut off (crash): restore what we have
                finished = true;
                return true;
            }
        }
        return false;
    }

    private void touchChunk(int x, int z) {
        int cx = x >> 4, cz = z >> 4;
        if (cx != lastCx || cz != lastCz) { Compat.loadChunk(level, cx, cz); lastCx = cx; lastCz = cz; }
    }

    private void readColumn() throws IOException {
        int x = in.readInt(), z = in.readInt(), bottom = in.readInt();
        in.readInt(); // top (implied by the runs)
        int runs = in.readInt();
        touchChunk(x, z);
        int y = bottom;
        for (int r = 0; r < runs; r++) {
            int id = in.readInt(), len = in.readInt();
            var state = Compat.stateById(id);
            for (int i = 0; i < len; i++) {
                pos.set(x, y++, z);
                Compat.set(level, pos, state, true);
                placed++;
            }
        }
    }

    private void readTree() throws IOException {
        int x = in.readInt(), y = in.readInt(), z = in.readInt(), h = in.readInt();
        touchChunk(x, z);
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        PineShape.shape(x, y, z, h, (px, py, pz, log) -> {
            p.set(px, py, pz);
            if (Compat.isPine(level, p)) { Compat.set(level, p, Compat.AIR, true); placed++; }
        });
    }

    @Override
    void close() {
        try { in.close(); } catch (IOException ignored) {}
        if (finished) { try { Files.deleteIfExists(file); } catch (IOException ignored) {} }
    }

    @Override String finishMessage() { return "Undo finished. " + String.format("%,d", placed) + " blocks restored."; }
}
