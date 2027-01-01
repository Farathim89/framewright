package com.framewright;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A block whose form is described by numbers instead of model files. The server builds its collision from them and the
 * client its picture. Everything is given as seen with the front to the north (z = 0), and turned afterwards.
 */
public interface Shaped {
    /** What a part is made of. */
    int FRAME = 0;
    int GLASS = 1;
    int LATTICE = 2;
    int IRON = 3;
    /** The bulb of a lamp that is on, and of one that is off. */
    int LIGHT = 4;
    int DARK = 5;
    int BOOKS = 6;
    /** Of a candle. */
    int WAX = 7;
    /** Flames, which are bulbs too: thin sheets that each show the whole moving picture. Nobody bumps into them. */
    int FIRE = 8;
    int CANDLE = 9;
    /** The coals below a fire. */
    int EMBERS = 10;
    int NET = 11;
    /** Of sails and flags: white, until dye colours it. */
    int CLOTH = 12;
    /** Cloth that stays white. */
    int CANVAS = 13;
    /** Of bells. */
    int BRASS = 14;
    /** Still and falling water. Nobody bumps into it. */
    int WATER = 15;
    int FLOW = 16;
    /** Leaves that can look like any other block, and two kinds that stay leaves: plain and with roses. */
    int LEAF = 17;
    int IVY = 18;
    int ROSES = 19;
    int SOIL = 20;
    /** Dark iron, for hands and numbers of a clock. */
    int INK = 21;

    static boolean flame(int tex) {
        return tex == FIRE || tex == CANDLE;
    }

    static boolean wet(int tex) {
        return tex == WATER || tex == FLOW;
    }

    /** Whether it has cloth, which then takes the dye instead of the rest. */
    default boolean hasCloth() {
        return false;
    }

    /** True if cover goes onto the cloth, false if it goes onto the wood that holds it. */
    default boolean clothWears() {
        return false;
    }

    /** A box in pixels. Fixed parts stay where they are when the rest of a panel moves. */
    record Box(double x0, double y0, double z0, double x1, double y1, double z1, int tex, boolean fixed) {
        public Box(double x0, double y0, double z0, double x1, double y1, double z1) {
            this(x0, y0, z0, x1, y1, z1, FRAME, false);
        }

        public Box(double x0, double y0, double z0, double x1, double y1, double z1, int tex) {
            this(x0, y0, z0, x1, y1, z1, tex, false);
        }
    }

    /** How the three directions of a band lie in the block. */
    enum Lay {
        /** Along z, as high as y, stretched over x. */
        ROOF,
        /** Along x, as deep as z, stretched over y. */
        WALL,
        /** Along x, as high as y, stretched over z. */
        BEAM;

        public Vec3 place(double along, double high, double over) {
            return switch (this) {
                case ROOF -> new Vec3(over, high, along);
                case WALL -> new Vec3(along, over, high);
                case BEAM -> new Vec3(along, high, over);
            };
        }
    }

    /** A solid between two lines, stretched out: from 0 to 1 along, filled from low to high at every point of it. */
    record Band(Lay lay, double[] along, double[] low, double[] high, double from, double to, int tex) {
        public Band(Lay lay, double[] along, double[] low, double[] high, double from, double to) {
            this(lay, along, low, high, from, to, FRAME);
        }
    }

    default List<Box> boxes(BlockState state, int place) {
        return List.of();
    }

    /** What the form depends on besides the state, for blocks that read it from the blocks around them. Becomes the place. */
    default int around(BlockGetter level, BlockPos pos, BlockState state) {
        return 0;
    }

    default List<Band> bands(BlockState state) {
        return List.of();
    }

    /** Whether it runs on into the next block there, so that it has no end on that side. */
    default boolean open(BlockState state, Direction side) {
        return false;
    }

    /** Where the front points. */
    default Direction front(BlockState state) {
        return Direction.NORTH;
    }

    default boolean upsideDown(BlockState state) {
        return false;
    }

    /** Where a point of a moving part is drawn now, in pixels, or null when nothing moved. */
    default Vec3 moved(BlockState state, int place, Vec3 point) {
        return null;
    }

    // ---- where a piece sits in a big panel: 6 bits each for the pieces to its left, right, above and below, then a flag

    static int place(int left, int right, int up, int down, boolean away) {
        return Math.min(left, 63) | Math.min(right, 63) << 6 | Math.min(up, 63) << 12 | Math.min(down, 63) << 18 | (away ? 1 << 24 : 0);
    }

    static int left(int place) {
        return place & 63;
    }

    static int right(int place) {
        return place >> 6 & 63;
    }

    static int up(int place) {
        return place >> 12 & 63;
    }

    static int down(int place) {
        return place >> 18 & 63;
    }

    static boolean away(int place) {
        return (place >> 24 & 1) == 1;
    }

    // ---- collision

    record Key(BlockState state, int place) {
    }

    Map<Key, VoxelShape> MADE = new ConcurrentHashMap<>();

    /** The collision of all parts that are not moved away. */
    static VoxelShape shape(BlockState state, int place) {
        if (MADE.size() > 30000) {
            MADE.clear();
        }
        return MADE.computeIfAbsent(new Key(state, place), k -> {
            Shaped block = (Shaped) state.getBlock();
            List<Box> boxes = new ArrayList<>(block.boxes(state, place));
            for (Band band : block.bands(state)) {
                boxes.addAll(steps(band));
            }
            return join(boxes, block.front(state), block.upsideDown(state));
        });
    }

    static VoxelShape join(List<Box> boxes, Direction front, boolean flip) {
        VoxelShape out = Shapes.empty();
        for (Box b : boxes) {
            if (!flame(b.tex) && !wet(b.tex) && b.x1 - b.x0 > 0.01 && b.y1 - b.y0 > 0.01 && b.z1 - b.z0 > 0.01) {
                double x0 = Math.max(0, b.x0) / 16;
                double x1 = Math.min(16, b.x1) / 16;
                double z0 = Math.max(0, b.z0) / 16;
                double z1 = Math.min(16, b.z1) / 16;
                double y0 = Math.max(0, flip ? 16 - b.y1 : b.y0) / 16;
                double y1 = (flip ? 16 - b.y0 : b.y1) / 16;
                if (x1 - x0 < 1e-3 || z1 - z0 < 1e-3 || y1 - y0 < 1e-3) {
                    continue;
                }
                out = Shapes.joinUnoptimized(out, switch (front) {
                    case EAST -> Shapes.box(1 - z1, y0, x0, 1 - z0, y1, x1);
                    case SOUTH -> Shapes.box(1 - x1, y0, 1 - z1, 1 - x0, y1, 1 - z0);
                    case WEST -> Shapes.box(z0, y0, 1 - x1, z1, y1, 1 - x0);
                    default -> Shapes.box(x0, y0, z0, x1, y1, z1);
                }, BooleanOp.OR);
            }
        }
        return out.optimize();
    }

    private static List<Box> steps(Band band) {
        List<Box> out = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            double at = (i + 0.5) / 8;
            double low = Math.round(read(band, band.low, at) * 16);
            double high = Math.round(read(band, band.high, at) * 16);
            if (high > low) {
                Vec3 a = band.lay.place(i * 2, low, band.from * 16);
                Vec3 b = band.lay.place(i * 2 + 2, high, band.to * 16);
                out.add(new Box(a.x, a.y, a.z, b.x, b.y, b.z));
            }
        }
        return out;
    }

    private static double read(Band band, double[] line, double at) {
        for (int i = 1; i < band.along.length; i++) {
            if (at <= band.along[i] && at >= band.along[i - 1] && band.along[i] > band.along[i - 1]) {
                double part = (at - band.along[i - 1]) / (band.along[i] - band.along[i - 1]);
                return line[i - 1] + (line[i] - line[i - 1]) * part;
            }
        }
        return 0;
    }
}
