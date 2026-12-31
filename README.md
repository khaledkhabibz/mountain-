# Mountain Rod (Fabric, Minecraft 26.4)

Right-click with the **Mountain Rod** and a huge mountain grows around that spot a little every tick,
so the game keeps running. Summit = flat grassy plateau (village space) + crater lake with a small island.

## Commands
- `/mountain size small|medium|large|huge`  (small 300 tall, medium 600, large 1000, huge 1500) -- TEST WITH SMALL FIRST
- `/mountain rod`      gives a Blaze Rod named "Mountain Rod"; right-click a block to start there
- `/mountain start`    start centred on you instead
- `/mountain status` / `/mountain cancel`
- `/mountain solid on|off`  off (default) = hollow shell, fast. on = filled inside, MUCH slower
- `/mountain speed slow|normal|fast`  how many ms of building per tick (25 default)

The base level is the block you click (or stand on). Needs your tall-world mod (height is clamped to the world's max Y).
While it builds, if you get buried you're lifted to the surface; at the end you're teleported to the summit.

## Build
Easiest: generate a blank 26.4 Fabric project at https://fabricmc.net/develop , then copy this project's
`src/main/java/dev/mountainrod/*` into it, replace its `fabric.mod.json` with ours, and run `gradlew build`.
Or use this folder directly (needs Gradle 9.8 + JDK 25): `gradle wrapper` then `gradlew build`.
Jar ends up in `build/libs/` (use the one WITHOUT -sources).

If compile fails, send me the errors. Version-sensitive calls are all in `Compat.java`.
