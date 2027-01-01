# Framewright

Build the shape first, then give it any look. Framewright is a Minecraft 1.20.1 Forge mod with more than 80 kinds of wooden frame blocks. Use a full block on a frame and the frame takes over its look: stone, planks, bricks, or blocks from other mods.

- Slopes, roofs, stairs, arches, pillars, walls, fences and windows
- Garage doors, castle gates, portcullises and sliding gates that join into one big piece
- Lanterns, light panels and street lights in 8 looks, from medieval to modern
- Bridges, drawbridges with chains and a winch, railings, docks and cranes
- Flags and banners with pictures, windmill sails and water wheels
- Fountains, hedges, market counters, clocks and bells
- Signs, furniture, redstone parts and scaffolding
- Hammer, chisel and stencil to change shapes, cut designs and copy looks
- Made to work with Structurize, MineColonies, JEI and Jade. None of them are required

Framewright is needed on both the server and the client. It adds only blocks and tools, no ready-made buildings.

## Build it yourself

You need Java 17 or newer and an internet connection. The first build downloads Minecraft and Forge.

```
./gradlew build
```

On Windows use `gradlew.bat build`. The mod is then in `build/libs`, as the jar without `unobfuscated` in its name.

## Where things are

| Folder | What is in it |
|---|---|
| `src/main/java` | The code |
| `src/main/resources` | The mod's details |
| `src/generated/resources` | Models, blockstates, recipes, tags, names and textures, written by `tools/assets.py` |
| `tools` | Python scripts that write those files and draw the textures |

You only need the scripts if you want to change models or textures. They need Python 3 with NumPy and Pillow:

```
python tools/assets.py src/generated/resources <folder with Minecraft's own assets/minecraft>
```

The second folder is `assets/minecraft` from the Minecraft 1.20.1 client jar. It is not part of this repository.

## Licence

[MIT](LICENSE). You may use it, change it, clone it, put it in a modpack or make your own version. Just keep the licence text with it.

## Credits

Made by Farathim. Inspired by the old Carpenter's Blocks by Mineshopper. Framewright is a new mod with its own code, name and art. It is not a port and has no ties to the original or its makers.
