package dev.mountainrod;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Path;

/**
 * Every Minecraft call that is likely to be renamed between versions lives HERE.
 * If a compile fails, the fix is almost certainly a one-line change in this file.
 */
final class Compat {
    private Compat() {}

    /** 16 = no neighbour shape updates, 32 = no drops, 2 = tell clients. (No neighbour notify = much faster.) */
    static final int FLAGS_QUIET = 16 | 32;
    static final int FLAGS_CLIENTS = 2 | 16 | 32;

    static final BlockState AIR = Blocks.AIR.defaultBlockState();
    static final BlockState SPRUCE_LOG = Blocks.SPRUCE_LOG.defaultBlockState();
    static final BlockState SPRUCE_LEAVES = Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, Boolean.TRUE);

    static void loadChunk(ServerLevel level, int chunkX, int chunkZ) {
        level.getChunk(chunkX, chunkZ); // loads / generates the chunk synchronously
    }

    /** Ask the server to keep (and therefore generate, on its worker threads) this chunk. Must be undone with false. */
    static void forceChunk(ServerLevel level, int chunkX, int chunkZ, boolean forced) {
        level.setChunkForced(chunkX, chunkZ, forced);
    }

    /** True if the chunk is already fully loaded (never blocks). */
    static boolean chunkReady(ServerLevel level, int chunkX, int chunkZ) {
        return level.hasChunk(chunkX, chunkZ);
    }

    /** Y of the highest solid block in the original terrain (ignores water). */
    static int groundTop(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
    }

    /** Y of the first free block above whatever is currently standing there. */
    static int surfaceFree(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
    }

    static int minY(ServerLevel level) { return level.getMinY(); }

    /** Highest placeable Y (inclusive). */
    static int maxY(ServerLevel level) { return level.getMaxY(); }

    static void set(ServerLevel level, BlockPos pos, BlockState state, boolean tellClients) {
        level.setBlock(pos, state, tellClients ? FLAGS_CLIENTS : FLAGS_QUIET);
    }

    static boolean isAir(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).isAir();
    }

    static boolean isPine(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.is(Blocks.SPRUCE_LOG) || s.is(Blocks.SPRUCE_LEAVES);
    }

    static int stateId(ServerLevel level, BlockPos pos) {
        return Block.getId(level.getBlockState(pos));
    }

    static BlockState stateById(int id) {
        return Block.stateById(id);
    }

    static Path worldDir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT);
    }

    static String dimensionName(ServerLevel level) {
        return level.dimension().toString();
    }

    static void actionBar(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text), true);
    }

    /** Run a command as the server console. Unknown commands / rule names only log an error, they never crash. */
    static void runCommand(MinecraftServer server, String cmd) {
        try {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), cmd);
        } catch (Throwable ignored) {}
    }

    static void chat(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text));
    }

    static void teleport(ServerPlayer player, double x, double y, double z) {
        player.teleportTo(x, y, z);
    }

    static boolean inLevel(ServerPlayer player, ServerLevel level) {
        return player.level() == level;
    }

    static boolean isSolidish(ServerLevel level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        return !st.isAir() && st.getFluidState().isEmpty();
    }
}
