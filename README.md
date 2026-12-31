# Mountain Rod 1.3 (Fabric, Minecraft 26.4)

Right-click with the **Mountain Rod** and a huge, very wide, ALL-ROCK mountain grows around that spot, a bit every tick.
Stone, andesite, tuff, gravel scree and dark deepslate crags in rock strata bands - no grass, trees or water, so biome
colours can never change how it looks. Near the top is an irregular, flat, solid rock PLATFORM (about 250 blocks across
at the huge size) for you to build on, with a horn peak and crags beside it.
The shape is the same every time (fixed seed, relative to where you click). Check the version with `/mountain status`.

## Commands
- `/mountain size small|medium|large|huge`  (300 / 600 / 1000 / 1500 tall; default huge 1500 x radius 1500)
- `/mountain rod`      gives a Blaze Rod named "Mountain Rod"; right-click a block to start there (that block = base level)
- `/mountain start`    start centred on you instead
- `/mountain undo`     restores the terrain the LAST mountain replaced (original blocks are saved in <world>/mountain_undo/)
- `/mountain status`   progress, blocks/second, how much time is chunk loading, ETA
- `/mountain cancel`   stop (a cancelled mountain can still be undone)
- `/mountain speed slow|normal|fast|max`   work per tick, default max (150 ms: the game will lag while building)
- `/mountain solid on|off`  on = fill the entire inside (extremely slow)

## IMPORTANT for speed
Most of the time is Minecraft GENERATING the chunks under the mountain. Pre-generate the area first
(e.g. the Chunky mod: centre on the spot you will click, radius ~1600 blocks), then the mountain builds much faster.
`/mountain status` shows how much time goes to chunk loading.

## Undo notes
Undo restores blocks only, not chest contents or other stored data on replaced blocks.
Run it in the same dimension. Each new mountain adds a new undo file; `/mountain undo` always undoes the newest one.
Back up your world before the first big build anyway.
