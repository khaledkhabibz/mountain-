package dev.mountainrod;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Every Minecraft call that is likely to be renamed between versions lives HERE.
 * If the 26.4 compile fails, the fix is almost certainly a one-line change in this file.
 */
final class Compat {
    private Compat() {}

    /** 2 = send to clients, 16 = no neighbour shape updates, 32 = no drops. (No neighbour notify = much faster.) */
    static final int SET_FLAGS = 2 | 16 | 32;

    static void loadChunk(ServerLevel level, int chunkX, int chunkZ) {
        level.getChunk(chunkX, chunkZ); // loads / generates the chunk synchronously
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

    static void set(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, SET_FLAGS);
    }

    static void actionBar(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text), true);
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
