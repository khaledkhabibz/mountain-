package dev.mountainrod;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.io.*;
import java.nio.file.Path;
import java.util.zip.GZIPOutputStream;

/** Streams the ORIGINAL blocks of everything the build touches into a gzip file in the world folder. */
final class UndoLog {
    static final byte COLUMN = 0, TREE = 2;
    private final DataOutputStream out;
    final Path file;
    private int[] ids = new int[4096];
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    UndoLog(Path file, String dimension) throws IOException {
        this.file = file;
        out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(file.toFile()), 1 << 16, true), 1 << 16));
        out.writeUTF("MOUNTAIN_UNDO_1");
        out.writeUTF(dimension);
    }

    void column(ServerLevel level, int x, int z, int bottom, int top) throws IOException {
        int len = top - bottom + 1;
        if (len <= 0) return;
        if (ids.length < len) ids = new int[len];
        for (int i = 0; i < len; i++) {
            pos.set(x, bottom + i, z);
            ids[i] = Compat.stateId(level, pos);
        }
        out.writeByte(COLUMN);
        out.writeInt(x); out.writeInt(z); out.writeInt(bottom); out.writeInt(top);
        int runs = 0;
        for (int i = 0; i < len; ) { int j = i; while (j < len && ids[j] == ids[i]) j++; runs++; i = j; }
        out.writeInt(runs);
        for (int i = 0; i < len; ) {
            int j = i; while (j < len && ids[j] == ids[i]) j++;
            out.writeInt(ids[i]); out.writeInt(j - i);
            i = j;
        }
    }

    void tree(int x, int y, int z, int h) throws IOException {
        out.writeByte(TREE);
        out.writeInt(x); out.writeInt(y); out.writeInt(z); out.writeInt(h);
    }

    void flush() throws IOException { out.flush(); }
    void close() { try { out.close(); } catch (IOException ignored) {} }
}
