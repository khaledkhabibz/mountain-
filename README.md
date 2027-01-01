# Mountain Rod 1.6 (Fabric, Minecraft 26.4)

Right-click with the **Mountain Rod** and a huge, very wide mountain grows around that spot, a bit every tick:
pine forests and grass on the lower slopes, rock and dark crags higher up, a snowy pointed peak, side peaks, gullies.
High up, right below the peak, is a big flat grassy BUILD AREA (about 200 x 200 blocks, gently rolling) for your village.
No lakes. The shape is the same every time (fixed seed, relative to where you click). Check the version with `/mountain status`.
(Grass colour follows the biome it is built in - that is vanilla Minecraft.)

## Commands
- `/mountain size small|medium|large|huge`  (300 / 600 / 1000 / 1500 tall; default huge 1500 x radius 1500)
- `/mountain rod`      gives a Blaze Rod named "Mountain Rod"; right-click a block to start there (that block = base level)
- `/mountain start`    start centred on you instead
- `/mountain undo`     restores the terrain the LAST mountain replaced (original blocks are saved in <world>/mountain_undo/)
- `/mountain status`   progress, blocks/second, how much time is chunk loading, ETA
- `/mountain cancel`   stop (a cancelled mountain can still be undone)
- `/mountain speed slow|normal|fast|max`   work per tick, default max (150 ms: the game will lag while building)
- `/mountain solid on|off`  on = fill the entire inside (extremely slow)

## Speed (1.5)
The mod now requests the next 64 chunks ahead of time, so the server generates them on its background threads while the main thread builds.
It temporarily force-loads those chunks and releases them as it goes. If the game ever crashes mid-build, run `/forceload remove all`.
`/mountain status` shows how often it had to wait for chunk generation. Pre-generating with Chunky still helps.

## IMPORTANT for speed (older note)
Most of the time is Minecraft GENERATING the chunks under the mountain. Pre-generate the area first
(e.g. the Chunky mod: centre on the spot you will click, radius ~1600 blocks), then the mountain builds much faster.
`/mountain status` shows how much time goes to chunk loading.

## Undo notes
Undo restores blocks only, not chest contents or other stored data on replaced blocks.
Run it in the same dimension. Each new mountain adds a new undo file; `/mountain undo` always undoes the newest one.
Back up your world before the first big build anyway.


## Styles (new in 1.6)

`/mountain style <name>` picks the shape of the NEXT mountain (default `classic`, the original):

- `classic`  one big, very wide mountain with a pointed snowy peak (unchanged from before)
- `rocky`    steeper, more jagged and almost all rock, snow starts lower, few trees
- `chain`    a mountain range: about six peaks along one line with saddles between them. The radius is the half-length of the range
- `flanked`  one tall mountain between two shorter ones, with small foothills

Every style has the same flat grassy build area, looks the same every time and works with `/mountain undo`.

## Turbo / build mode (new in 1.7)

On by default. While a mountain is built (or undone) the mod pauses mob spawning, random ticks, the day cycle and the weather,
and uses up to 400 ms of every tick, then switches everything back when it finishes or is cancelled.
`/mountain turbo off` goes back to the normal game (and restores the rules if they were left off after a crash).
Close other programs, turn Distant Horizons off, and pre-generate with Chunky for the best speed.
