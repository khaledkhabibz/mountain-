# Mountain Rod 1.2 (Fabric, Minecraft 26.4)

Right-click with the **Mountain Rod** and a huge, Alps-style mountain grows around that spot, a bit every tick.
A rocky, pointed main peak with side peaks and ridges. Just below it, a high grassy basin (about 200 x 200 blocks,
gently rolling) is your village plain, with an irregular natural lake and a sandy/gravel shore in its lowest spot.
Slopes: pine forests, gullies, rocky tarns on benches, bare rock peaks with dark deepslate crags and only thin snow.
Hollow shell on the slopes (thicker under the plains), solid in the top ~6%. When finished you are teleported to the plains.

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
