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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * Mountain Rod
 *   /mountain rod            -> gives a renamed Blaze Rod ("Mountain Rod"); right-click a block to start
 *   /mountain start          -> same thing, centred on you
 *   /mountain undo           -> restores the terrain the last mountain replaced
 *   /mountain size small|medium|large|huge
 *   /mountain style classic|rocky|chain|flanked
 *   /mountain turbo on|off
 *   /mountain solid on|off   -> fill the whole inside (very slow) or hollow shell + solid summit (default)
 *   /mountain speed slow|normal|fast|max
 *   /mountain status | cancel
 * Only literal sub-commands are used on purpose (no Brigadier argument types).
 */
public class MountainRodMod implements ModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("mountain_rod");
    static final String ROD_NAME = "Mountain Rod";
    static final String VERSION = "1.7.2";

    static Task job;
    static int height = 1500, radius = 1500;
    static boolean solid = false;
    static int style = TerrainShape.CLASSIC;
    static int budgetMs = 150;
    static boolean turbo = true;           // "build mode": switch off game simulation and use more time per tick
    static boolean turboActive = false;
    static final int TURBO_MS = 400;

    /** Game rules are named differently in different versions, so both spellings are tried (the wrong one is ignored). */
    static void turboOn(MinecraftServer server) {
        if (!turbo || turboActive) return;
        turboActive = true;
        for (String r : new String[]{"doMobSpawning false", "spawn_mobs false", "randomTickSpeed 0", "random_tick_speed 0",
                "doDaylightCycle false", "advance_time false", "doWeatherCycle false", "advance_weather false"})
            Compat.runCommand(server, "gamerule " + r);
    }

    static void turboOff(MinecraftServer server) {
        if (!turboActive) return;
        turboActive = false;
        for (String r : new String[]{"doMobSpawning true", "spawn_mobs true", "randomTickSpeed 3", "random_tick_speed 3",
                "doDaylightCycle true", "advance_time true", "doWeatherCycle true", "advance_weather true"})
            Compat.runCommand(server, "gamerule " + r);
    }

    static int effectiveBudget() { return turbo ? Math.max(budgetMs, TURBO_MS) : budgetMs; }

    private static int tickCount = 0;

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(Commands.literal("mountain")
                .then(Commands.literal("rod").executes(c -> giveRod(c.getSource())))
                .then(Commands.literal("start").executes(c -> startFromCommand(c.getSource())))
                .then(Commands.literal("undo").executes(c -> undo(c.getSource())))
                .then(Commands.literal("cancel").executes(c -> cancel(c.getSource())))
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("size")
                    .then(Commands.literal("small").executes(c -> size(c.getSource(), 300, 330, "small")))
                    .then(Commands.literal("medium").executes(c -> size(c.getSource(), 600, 700, "medium")))
                    .then(Commands.literal("large").executes(c -> size(c.getSource(), 1000, 1100, "large")))
                    .then(Commands.literal("huge").executes(c -> size(c.getSource(), 1500, 1500, "huge"))))
                .then(Commands.literal("style")
                    .then(Commands.literal("classic").executes(c -> style(c.getSource(), TerrainShape.CLASSIC, "one big wide mountain (the original)")))
                    .then(Commands.literal("rocky").executes(c -> style(c.getSource(), TerrainShape.ROCKY, "steep, jagged rocky mountain with little grass")))
                    .then(Commands.literal("chain").executes(c -> style(c.getSource(), TerrainShape.CHAIN, "mountain range: a row of peaks joined by saddles")))
                    .then(Commands.literal("flanked").executes(c -> style(c.getSource(), TerrainShape.FLANKED, "one tall mountain between shorter ones"))))
                .then(Commands.literal("turbo")
                    .then(Commands.literal("on").executes(c -> turbo(c.getSource(), true)))
                    .then(Commands.literal("off").executes(c -> turbo(c.getSource(), false))))
                .then(Commands.literal("solid")
                    .then(Commands.literal("on").executes(c -> solid(c.getSource(), true)))
                    .then(Commands.literal("off").executes(c -> solid(c.getSource(), false))))
                .then(Commands.literal("speed")
                    .then(Commands.literal("slow").executes(c -> speed(c.getSource(), 12, "slow")))
                    .then(Commands.literal("normal").executes(c -> speed(c.getSource(), 30, "normal")))
                    .then(Commands.literal("fast").executes(c -> speed(c.getSource(), 80, "fast")))
                    .then(Commands.literal("max").executes(c -> speed(c.getSource(), 150, "max"))))
            ));

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
            ItemStack stack = player.getItemInHand(hand);
            if (!stack.is(Items.BLAZE_ROD) || !stack.getHoverName().getString().equals(ROD_NAME)) return InteractionResult.PASS;
            BlockPos clicked = hit.getBlockPos();
            String err = startJob(serverLevel, sp, clicked.getX(), clicked.getZ(), clicked.getY());
            if (err != null) Compat.chat(sp, "[Mountain] " + err);
            return InteractionResult.SUCCESS;
        });

        ServerTickEvents.END_SERVER_TICK.register(MountainRodMod::onTick);
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> { if (job != null) job.close(); job = null; });
    }

    // ---------------------------------------------------------------- job control

    private static Path undoDir(MinecraftServer server) throws IOException {
        Path dir = Compat.worldDir(server).resolve("mountain_undo");
        Files.createDirectories(dir);
        return dir;
    }

    /** highest-numbered undo file, or -1 */
    private static int latestUndo(Path dir) throws IOException {
        int best = -1;
        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                String n = p.getFileName().toString();
                if (n.startsWith("undo_") && n.endsWith(".bin.gz")) {
                    try { best = Math.max(best, Integer.parseInt(n.substring(5, n.length() - 7))); } catch (NumberFormatException ignored) {}
                }
            }
        }
        return best;
    }

    private static Path undoFile(Path dir, int n) { return dir.resolve(String.format("undo_%04d.bin.gz", n)); }

    static String startJob(ServerLevel level, ServerPlayer player, int cx, int cz, int baseY) {
        if (job != null) return "Something is already running (" + job.name() + "). /mountain cancel to stop it.";
        int maxY = Compat.maxY(level);
        int H = height;
        if (baseY + H > maxY - 3) H = maxY - 3 - baseY;
        if (H < 80) return "Not enough world height here (max Y " + maxY + ", base Y " + baseY + ").";
        try {
            MinecraftServer server = level.getServer();
            Path dir = undoDir(server);
            Path file = undoFile(dir, latestUndo(dir) + 1);
            UndoLog log = new UndoLog(file, Compat.dimensionName(level));
            MountainJob j = new MountainJob(level, player.getUUID(), cx, cz, baseY, H, radius, style, solid, effectiveBudget(), log);
            turboOn(server);
            job = j;
            LOG.info("Mountain started: centre {},{} base {} H {} R {} chunks {} solid {} undo {}", cx, cz, baseY, H, radius, j.totalChunks(), solid, file);
            Compat.chat(player, "[Mountain " + VERSION + "] Style " + TerrainShape.STYLE_NAMES[style] + ", height " + H + ", radius " + radius + ", " + j.totalChunks() + " chunks. "
                + "Original terrain is being saved so /mountain undo works. Stay in this world; you'll be lifted if buried.");
            return null;
        } catch (IOException e) {
            LOG.error("Could not create undo file", e);
            return "Could not create the undo file (" + e + "). Nothing was started.";
        }
    }

    static void onTick(MinecraftServer server) {
        Task j = job;
        if (j == null) return;
        boolean done;
        try {
            done = j.tick(server);
        } catch (Throwable t) {
            LOG.error(j.name() + " failed", t);
            j.close();
            job = null;
            turboOff(server);
            ServerPlayer p = server.getPlayerList().getPlayer(j.owner);
            if (p != null) Compat.chat(p, "[Mountain] ERROR: " + t + "  (see logs/latest.log, send it to me). Try /mountain undo.");
            return;
        }
        ServerPlayer owner = server.getPlayerList().getPlayer(j.owner);
        if (done) {
            j.close();
            job = null;
            turboOff(server);
            Compat.runCommand(server, "save-all flush");
            LOG.info("{} finished: {} blocks in {}s", j.name(), j.placed, (System.currentTimeMillis() - j.startMillis) / 1000);
            if (owner != null) {
                double[] s = j.finishSpot();
                if (s != null) Compat.teleport(owner, s[0], s[1], s[2]);
                Compat.chat(owner, "[Mountain] " + j.finishMessage());
            }
            return;
        }
        if (owner != null && ++tickCount % 20 == 0) {
            long sec = (System.currentTimeMillis() - j.startMillis) / 1000;
            Compat.actionBar(owner, String.format("%s %.1f%%  |  %,d blocks  |  %d:%02d",
                j.name(), j.progress() * 100, j.placed, sec / 60, sec % 60));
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

    private static int undo(CommandSourceStack src) {
        ServerPlayer p = src.getPlayer();
        if (p == null) { src.sendFailure(Component.literal("Players only.")); return 0; }
        if (job != null) { src.sendFailure(Component.literal("Something is running. /mountain cancel first, then /mountain undo.")); return 0; }
        try {
            Path dir = undoDir(src.getServer());
            int n = latestUndo(dir);
            if (n < 0) { src.sendFailure(Component.literal("Nothing to undo.")); return 0; }
            job = new UndoJob(src.getLevel(), p.getUUID(), undoFile(dir, n), effectiveBudget());
            turboOn(src.getServer());
            src.sendSuccess(() -> Component.literal("Undoing the last mountain... (/mountain status to watch, /mountain cancel to pause)"), true);
            return Command.SINGLE_SUCCESS;
        } catch (IOException e) {
            LOG.error("undo failed to start", e);
            src.sendFailure(Component.literal("Undo failed: " + e.getMessage()));
            return 0;
        }
    }

    private static int cancel(CommandSourceStack src) {
        Task j = job;
        if (j == null) { src.sendFailure(Component.literal("Nothing is running.")); return 0; }
        j.close();
        job = null;
        turboOff(src.getServer());
        src.sendSuccess(() -> Component.literal("Cancelled. Whatever was already done stays. /mountain undo can still restore a cancelled mountain."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int status(CommandSourceStack src) {
        Task j = job;
        String msg = j == null
            ? "Mountain Rod " + VERSION + ". Idle. Settings: style " + TerrainShape.STYLE_NAMES[style] + ", height " + height + ", radius " + radius + ", " + (solid ? "fully solid" : "hollow shell + thick platform") + ", budget " + budgetMs + "ms/tick, turbo " + (turbo ? "on" : "off") + "."
            : String.format("%s: %.1f%%, %,d blocks. %s", j.name(), j.progress() * 100, j.placed, j.details());
        src.sendSuccess(() -> Component.literal(msg), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int size(CommandSourceStack src, int h, int r, String name) {
        height = h; radius = r;
        src.sendSuccess(() -> Component.literal("Size " + name + ": height " + h + ", radius " + r + "."), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int style(CommandSourceStack src, int st, String what) {
        style = st;
        src.sendSuccess(() -> Component.literal("Style " + TerrainShape.STYLE_NAMES[st] + ": " + what + ". Applies to the next mountain you start."), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int turbo(CommandSourceStack src, boolean on) {
        turbo = on;
        if (!on) turboOff(src.getServer());
        src.sendSuccess(() -> Component.literal(on
            ? "Turbo ON (default): while building, mob spawning, random ticks, day and weather are paused and the mod uses " + TURBO_MS + " ms per tick. Everything is switched back when it finishes."
            : "Turbo OFF: normal game, and your speed setting is used."), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int solid(CommandSourceStack src, boolean on) {
        solid = on;
        src.sendSuccess(() -> Component.literal(on ? "Fully solid ON: inside is filled (MUCH slower)." : "Fully solid OFF: hollow shell with a solid summit."), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int speed(CommandSourceStack src, int ms, String name) {
        budgetMs = ms;
        src.sendSuccess(() -> Component.literal("Speed " + name + " (" + ms + " ms of work per tick; higher = faster build but laggier game)."), false);
        return Command.SINGLE_SUCCESS;
    }
}
