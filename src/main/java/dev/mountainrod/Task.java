package dev.mountainrod;

import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.util.UUID;

/** A time-sliced background job (build or undo). */
abstract class Task {
    final UUID owner;
    long placed = 0;
    final long startMillis = System.currentTimeMillis();

    Task(UUID owner) { this.owner = owner; }

    /** @return true when finished */
    abstract boolean tick(MinecraftServer server) throws IOException;
    abstract double progress();
    abstract String name();
    String details() { return ""; }
    /** called on finish, cancel, error and server stop */
    void close() {}
    /** message shown to the owner after finishing */
    String finishMessage() { return name() + " done. " + placed + " blocks."; }
    /** where to teleport the owner when done, or null */
    double[] finishSpot() { return null; }
}
