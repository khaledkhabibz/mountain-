package dev.mountainrod;

import com.mojang.brigadier.Command;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Mountain Rod
 *   /mountain rod            -> gives a renamed Blaze Rod ("Mountain Rod"); right-click a block to start
 *   /mountain start          -> same thing, centred on you
 *   /mountain size small|medium|large|huge
 *   /mountain solid on|off   -> fill the inside (very slow) or hollow shell (default)
 *   /mountain speed slow|normal|fast
 *   /mountain status | cancel
 * Only literal sub-commands are used on purpose (no Brigadier argument types).
 */
public class MountainRodMod implements ModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("mountain_rod");
    static final String ROD_NAME = "Mountain Rod";

    static MountainJob job;
    static int height = 1000, radius = 1100;
    static boolean solid = false;
    static int budgetMs = 25;
    private static int tickCount = 0;

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(Commands.literal("mountain")
                .then(Commands.literal("rod").executes(c -> giveRod(c.getSource())))
                .then(Commands.literal("start").executes(c -> startFromCommand(c.getSource())))
                .then(Commands.literal("cancel").executes(c -> cancel(c.getSource())))
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("size")
                    .then(Commands.literal("small").executes(c -> size(c.getSource(), 300, 330, "small")))
                    .then(Commands.literal("medium").executes(c -> size(c.getSource(), 600, 700, "medium")))
                    .then(Commands.literal("large").executes(c -> size(c.getSource(), 1000, 1100, "large")))
                    .then(Commands.literal("huge").executes(c -> size(c.getSource(), 1500, 1500, "huge"))))
                .then(Commands.literal("solid")
                    .then(Commands.literal("on").executes(c -> solid(c.getSource(), true)))
                    .then(Commands.literal("off").executes(c -> solid(c.getSource(), false))))
                .then(Commands.literal("speed")
                    .then(Commands.literal("slow").executes(c -> speed(c.getSource(), 12, "slow")))
                    .then(Commands.literal("normal").executes(c -> speed(c.getSource(), 25, "normal")))
                    .then(Commands.literal("fast").executes(c -> speed(c.getSource(), 42, "fast"))))
            ));

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
            ItemStack stack = player.getItemInHand(hand);
            if (!stack.is(Items.BLAZE_ROD) || !stack.getHoverName().getString().equals(ROD_NAME)) return InteractionResult.PASS;
            BlockPos clicked = hit.getBlockPos();
            String err = startJob(serverLevel, sp, clicked.getX(), clicked.getZ(), clicked.getY());
            Compat.chat(sp, err != null ? "[Mountain] " + err : "[Mountain] Started! Use /mountain status or /mountain cancel.");
            return InteractionResult.SUCCESS;
        });

        ServerTickEvents.END_SERVER_TICK.register(MountainRodMod::onTick);
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> job = null);
    }

    // ---------------------------------------------------------------- job control

    static String startJob(ServerLevel level, ServerPlayer player, int cx, int cz, int baseY) {
        if (job != null) return "A mountain is already being built. /mountain cancel to stop it.";
        int maxY = Compat.maxY(level);
        int H = height;
        if (baseY + H > maxY - 3) H = maxY - 3 - baseY;
        if (H < 80) return "Not enough world height here (max Y " + maxY + ", base Y " + baseY + ").";
        job = new MountainJob(level, player.getUUID(), cx, cz, baseY, H, radius, solid, budgetMs);
        LOG.info("Mountain started: centre {},{} base {} H {} R {} chunks {} solid {}", cx, cz, baseY, H, radius, job.totalChunks(), solid);
        Compat.chat(player, "[Mountain] Height " + H + ", radius " + radius + ", " + job.totalChunks()
            + " chunks, " + (solid ? "SOLID" : "hollow shell") + ". Stay in this world; you'll be lifted if buried.");
        return null;
    }

    static void onTick(MinecraftServer server) {
        MountainJob j = job;
        if (j == null) return;
        boolean done;
        try {
            done = j.tick(server);
        } catch (Throwable t) {
            LOG.error("Mountain build failed", t);
            job = null;
            ServerPlayer p = server.getPlayerList().getPlayer(j.owner);
            if (p != null) Compat.chat(p, "[Mountain] ERROR: " + t + "  (see latest.log, send it to me)");
            return;
        }
        ServerPlayer owner = server.getPlayerList().getPlayer(j.owner);
        if (done) {
            job = null;
            LOG.info("Mountain finished: {} blocks in {}s", j.placed, (System.currentTimeMillis() - j.startMillis) / 1000);
            if (owner != null) {
                double[] s = j.summitSpot();
                Compat.teleport(owner, s[0], s[1], s[2]);
                Compat.chat(owner, "[Mountain] Done! " + j.placed + " blocks. Teleported you to the summit lake plateau.");
            }
            return;
        }
        if (owner != null && ++tickCount % 20 == 0) {
            long sec = (System.currentTimeMillis() - j.startMillis) / 1000;
            Compat.actionBar(owner, String.format("Mountain %.1f%%  |  %,d blocks  |  %d:%02d",
                j.progress() * 100, j.placed, sec / 60, sec % 60));
        }
    }

    // ---------------------------------------------------------------- commands

    private static int giveRod(CommandSourceStack src) {
        ServerPlayer p = src.getPlayer();
        if (p == null) { src.sendFailure(Component.literal("Players only.")); return 0; }
        ItemStack rod = new ItemStack(Items.BLAZE_ROD);
        rod.set(DataComponents.CUSTOM_NAME, Component.literal(ROD_NAME));
        p.getInventory().add(rod);
        src.sendSuccess(() -> Component.literal("Gave you the Mountain Rod. Right-click a block to build the mountain there."), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int startFromCommand(CommandSourceStack src) {
        ServerPlayer p = src.getPlayer();
        if (p == null) { src.sendFailure(Component.literal("Players only.")); return 0; }
        BlockPos at = p.blockPosition();
        String err = startJob(src.getLevel(), p, at.getX(), at.getZ(), at.getY() - 1);
        if (err != null) { src.sendFailure(Component.literal(err)); return 0; }
        return Command.SINGLE_SUCCESS;
    }

    private static int cancel(CommandSourceStack src) {
        if (job == null) { src.sendFailure(Component.literal("Nothing is being built.")); return 0; }
        job = null;
        src.sendSuccess(() -> Component.literal("Cancelled. (Whatever was already built stays.)"), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int status(CommandSourceStack src) {
        MountainJob j = job;
        String msg = j == null
            ? "Idle. Settings: height " + height + ", radius " + radius + ", " + (solid ? "solid" : "hollow") + ", budget " + budgetMs + "ms/tick."
            : String.format("Building: %.1f%%, %,d blocks placed, %d chunks total.", j.progress() * 100, j.placed, j.totalChunks());
        src.sendSuccess(() -> Component.literal(msg), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int size(CommandSourceStack src, int h, int r, String name) {
        height = h; radius = r;
        src.sendSuccess(() -> Component.literal("Size " + name + ": height " + h + ", radius " + r + ". Try 'small' first."), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int solid(CommandSourceStack src, boolean on) {
        solid = on;
        src.sendSuccess(() -> Component.literal(on ? "Solid ON: inside is filled (MUCH slower)." : "Solid OFF: hollow shell (fast)."), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int speed(CommandSourceStack src, int ms, String name) {
        budgetMs = ms;
        src.sendSuccess(() -> Component.literal("Speed " + name + " (" + ms + " ms of build work per tick)."), false);
        return Command.SINGLE_SUCCESS;
    }
}
