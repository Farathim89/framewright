package com.framewright.client;

import java.util.ArrayList;
import java.util.List;

import com.framewright.Bridge;
import com.framewright.Blocks;
import com.framewright.Framewright;
import com.framewright.Railing;
import com.framewright.Panels;
import com.framewright.Pieces;
import com.framewright.Plain;
import com.framewright.Roofs;
import com.framewright.Shaped;
import com.framewright.SlopeShape;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.phys.Vec3;

/** Surfaces of the sloped and adjustable blocks. Points run counter-clockwise when seen from outside. */
final class Shapes3d {
    /**
     * One flat face of 3 or 4 points, and the side of the block it lies on, or null. A part that swung or slid away is
     * drawn at other points, but keeps the picture it has in its closed place.
     */
    record Face(Vec3[] points, Vec3[] at, Direction cull, int tex) {
        Face(Vec3[] points, Direction cull) {
            this(points, points, cull, Shaped.FRAME);
        }
    }

    private final List<Face> faces = new ArrayList<>();
    /** What the sloped surfaces are made of right now. */
    private int tex = Shaped.FRAME;

    private Shapes3d() {
    }

    /** Returns null for blocks whose shape comes from a model file. */
    static List<Face> of(BlockState state, int corners, int place) {
        if (state.getBlock() instanceof Blocks.Slope slope) {
            Direction facing = state.getValue(Blocks.Slope.FACING);
            Blocks.Lie lie = state.getValue(Blocks.Slope.LIE);
            return lie == Blocks.Lie.SIDE ? turn(side(), facing, false) : turn(slope(slope.shape), facing, lie == Blocks.Lie.TOP);
        }
        if (state.getBlock() instanceof Blocks.Ridge) {
            return turn(ridge(state.getValue(PipeBlock.NORTH), state.getValue(PipeBlock.EAST), state.getValue(PipeBlock.SOUTH),
                state.getValue(PipeBlock.WEST)), Direction.NORTH, state.getValue(Blocks.Ridge.TOP));
        }
        if (state.getBlock() instanceof Blocks.Adjustable) {
            return turn(adjustable(corners), Direction.NORTH, state.getValue(Blocks.Adjustable.TOP));
        }
        if (state.getBlock() instanceof Roofs roof) {
            return turn(roof(roof, state), state.getValue(Roofs.FACING), state.getValue(Roofs.TOP));
        }
        if (state.getBlock() instanceof Shaped block) {
            Shapes3d s = new Shapes3d();
            for (Shaped.Box box : block.boxes(state, place)) {
                s.split(box, block, state, place);
            }
            for (Shaped.Band band : block.bands(state)) {
                s.band(band);
            }
            return turn(s.faces, block.front(state), block.upsideDown(state));
        }
        return null;
    }

    /** Adds a face that looks the given way, whichever order its points came in. */
    private void wall(Vec3 out, Vec3... points) {
        List<Vec3> different = new ArrayList<>();
        for (Vec3 p : points) {
            if (different.stream().noneMatch(q -> q.distanceToSqr(p) < 1e-10)) {
                different.add(p);
            }
        }
        if (different.size() < 3) {
            return;
        }
        Vec3[] p = different.toArray(new Vec3[0]);
        Vec3 n = p[1].subtract(p[0]).cross(p[2].subtract(p[0]));
        if (n.dot(out) < 0) {
            java.util.Collections.reverse(different);
            p = different.toArray(new Vec3[0]);
            n = n.scale(-1);
        }
        Direction way = Direction.getNearest(n.x, n.y, n.z);
        boolean flat = true;
        for (Vec3 q : p) {
            double edge = q.get(way.getAxis());
            flat &= Math.abs(edge - (way.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0)) < 1e-6;
        }
        faces.add(new Face(p, p, flat ? way : null, tex));
    }

    /** A part that reaches out of our block is cut where the next blocks begin, as pictures end there. */
    private void split(Shaped.Box b, Shaped block, BlockState state, int place) {
        boolean out = b.x0() < 0 || b.y0() < 0 || b.z0() < 0 || b.x1() > 16 || b.y1() > 16 || b.z1() > 16;
        if (!out || block instanceof Panels.Panel || Shaped.flame(b.tex())) {
            box(b, block, state, place, b);
            return;
        }
        for (double x = b.x0(); ; x = next(x)) {
            for (double y = b.y0(); ; y = next(y)) {
                for (double z = b.z0(); ; z = next(z)) {
                    box(new Shaped.Box(x, y, z, Math.min(next(x), b.x1()), Math.min(next(y), b.y1()), Math.min(next(z), b.z1()), b.tex(), b.fixed()), block, state, place, b);
                    if (next(z) >= b.z1()) {
                        break;
                    }
                }
                if (next(y) >= b.y1()) {
                    break;
                }
            }
            if (next(x) >= b.x1()) {
                break;
            }
        }
    }

    private static double next(double at) {
        return Math.floor(at / 16 + 1) * 16;
    }

    private void box(Shaped.Box b, Shaped block, BlockState state, int place, Shaped.Box whole) {
        boolean plane = b.z1() - b.z0() < 1e-6;
        boolean across = b.x1() - b.x0() < 1e-6;
        boolean level = b.y1() - b.y0() < 1e-6;
        boolean panel = block instanceof Panels.Panel && b.tex() == Shaped.FRAME;
        for (Direction way : Direction.values()) {
            if (plane && way.getAxis() != Direction.Axis.Z || across && way.getAxis() != Direction.Axis.X || level && way.getAxis() != Direction.Axis.Y) {
                continue;
            }
            if (panel && !(state.getValue(Panels.Panel.OPEN) && b.fixed()) && (way == Direction.WEST && b.x0() <= 0 && Shaped.left(place) > 0 && joined(state, place, true) && meets(b, way, block, state, place)
                    || way == Direction.EAST && b.x1() >= 16 && Shaped.right(place) > 0 && joined(state, place, false) && meets(b, way, block, state, place)
                    || way == Direction.UP && b.y1() >= 16 && Shaped.up(place) > 0 && meets(b, way, block, state, place)
                    || way == Direction.DOWN && b.y0() <= 0 && Shaped.down(place) > 0 && meets(b, way, block, state, place))) {
                continue; // the next piece lies against it
            }
            Vec3 a = p(b.x0(), b.y0(), b.z0());
            Vec3 c = p(b.x1(), b.y1(), b.z1());
            Vec3[] px = switch (way) {
                case DOWN -> new Vec3[] {p(a.x, a.y, a.z), p(c.x, a.y, a.z), p(c.x, a.y, c.z), p(a.x, a.y, c.z)};
                case UP -> new Vec3[] {p(a.x, c.y, a.z), p(a.x, c.y, c.z), p(c.x, c.y, c.z), p(c.x, c.y, a.z)};
                case NORTH -> new Vec3[] {p(c.x, c.y, a.z), p(c.x, a.y, a.z), p(a.x, a.y, a.z), p(a.x, c.y, a.z)};
                case SOUTH -> new Vec3[] {p(a.x, c.y, c.z), p(a.x, a.y, c.z), p(c.x, a.y, c.z), p(c.x, c.y, c.z)};
                case WEST -> new Vec3[] {p(a.x, c.y, a.z), p(a.x, a.y, a.z), p(a.x, a.y, c.z), p(a.x, c.y, c.z)};
                case EAST -> new Vec3[] {p(c.x, c.y, c.z), p(c.x, a.y, c.z), p(c.x, a.y, a.z), p(c.x, c.y, a.z)};
            };
            double edge = switch (way) {
                case DOWN -> b.y0();
                case UP -> 16 - b.y1();
                case NORTH -> b.z0();
                case SOUTH -> 16 - b.z1();
                case WEST -> b.x0();
                case EAST -> 16 - b.x1();
            };
            boolean inner = switch (way) {
                case DOWN -> b.y0() > whole.y0();
                case UP -> b.y1() < whole.y1();
                case NORTH -> b.z0() > whole.z0();
                case SOUTH -> b.z1() < whole.z1();
                case WEST -> b.x0() > whole.x0();
                case EAST -> b.x1() < whole.x1();
            };
            if (inner || edge == 0 && block.open(state, way)) {
                continue;
            }
            Vec3[] points = new Vec3[4];
            Vec3[] at = new Vec3[4];
            boolean moved = false;
            for (int i = 0; i < 4; i++) {
                Vec3 to = b.fixed() ? null : block.moved(state, place, px[i]);
                at[i] = (to == null ? px[i] : to).scale(1 / 16.0);
                // a part in the space next to ours takes its picture from there, as pictures end at the edge of the block
                points[i] = px[i].add(back(b.x0(), b.x1()), back(b.y0(), b.y1()), back(b.z0(), b.z1())).scale(1 / 16.0);
                moved |= to != null;
            }
            faces.add(new Face(points, at, edge == 0 && !moved ? way : null, b.tex()));
        }
    }

    private static double back(double from, double to) {
        if (from >= 0 && to <= 16) {
            return 0;
        }
        double start = Math.floor((from + to) / 32) * 16; // of the block it is in
        return from >= start && to <= start + 16 ? -start : 0;
    }

    /** Whether the next piece of the same panel has a part that hides this side completely. */
    private static boolean meets(Shaped.Box b, Direction way, Shaped block, BlockState state, int place) {
        int x = way.getStepX();
        int y = way.getStepY();
        int next = Shaped.place(Shaped.left(place) + x, Shaped.right(place) - x, Shaped.up(place) - y, Shaped.down(place) + y, Shaped.away(place));
        for (Shaped.Box o : block.boxes(state, next)) {
            boolean deep = o.tex() == Shaped.FRAME && o.z0() <= b.z0() && o.z1() >= b.z1();
            if (deep && (x != 0 ? (x > 0 ? o.x0() <= 0 : o.x1() >= 16) && o.y0() <= b.y0() && o.y1() >= b.y1()
                    : (y > 0 ? o.y0() <= 0 : o.y1() >= 16) && o.x0() <= b.x0() && o.x1() >= b.x1())) {
                return true;
            }
        }
        return false;
    }

    /** False where the two leaves of an open gate have parted. */
    private static boolean joined(BlockState state, int place, boolean left) {
        if (!state.getValue(Panels.Panel.OPEN)) {
            return true;
        }
        if (state.getBlock() instanceof Panels.Garage || state.getBlock() instanceof Panels.Portcullis) {
            return true;
        }
        int wide = Shaped.left(place) + Shaped.right(place) + 1;
        int middle = (wide + 1) / 2;
        return left ? Shaped.left(place) != middle : Shaped.left(place) != middle - 1;
    }

    /** The surface of a band: its two lines, its ends, and a cap on each side. */
    private void band(Shaped.Band b) {
        int n = b.along().length;
        tex = b.tex();
        for (int i = 1; i < n; i++) {
            double a0 = b.along()[i - 1], a1 = b.along()[i], l0 = b.low()[i - 1], l1 = b.low()[i], h0 = b.high()[i - 1], h1 = b.high()[i];
            if (h0 - l0 < 1e-6 && h1 - l1 < 1e-6) {
                continue;
            }
            Vec3 up = b.lay().place(h0 - h1, a1 - a0, 0);
            wall(up, b.lay().place(a0, h0, b.from()), b.lay().place(a1, h1, b.from()), b.lay().place(a1, h1, b.to()), b.lay().place(a0, h0, b.to()));
            Vec3 down = b.lay().place(l1 - l0, a0 - a1, 0);
            wall(down, b.lay().place(a0, l0, b.from()), b.lay().place(a1, l1, b.from()), b.lay().place(a1, l1, b.to()), b.lay().place(a0, l0, b.to()));
            for (double over : new double[] {b.from(), b.to()}) {
                wall(b.lay().place(0, 0, over == b.from() ? -1 : 1), b.lay().place(a0, l0, over), b.lay().place(a1, l1, over), b.lay().place(a1, h1, over), b.lay().place(a0, h0, over));
            }
        }
        for (int i : new int[] {0, n - 1}) {
            if (b.high()[i] - b.low()[i] > 1e-6) {
                wall(b.lay().place(i == 0 ? -1 : 1, 0, 0), b.lay().place(b.along()[i], b.low()[i], b.from()), b.lay().place(b.along()[i], b.high()[i], b.from()),
                    b.lay().place(b.along()[i], b.high()[i], b.to()), b.lay().place(b.along()[i], b.low()[i], b.to()));
            }
        }
    }

    /** Cuts the block in quarters and each of those along the line where a corner folds, so that every part is flat. */
    private static List<Face> roof(Roofs roof, BlockState state) {
        Shapes3d s = new Shapes3d();
        StairsShape shape = state.getValue(Roofs.SHAPE);
        boolean right = shape == StairsShape.OUTER_RIGHT || shape == StairsShape.INNER_RIGHT;
        boolean straight = shape == StairsShape.STRAIGHT;
        Vec3 up = p(0, 1, 0);
        for (int j = 0; j < 2; j++) {
            for (int i = 0; i < (straight ? 1 : 2); i++) {
                double x0 = i * 0.5, x1 = straight ? 1 : x0 + 0.5, z0 = j * 0.5, z1 = z0 + 0.5;
                Vec3[] q = {spot(roof, state, x0, z0), spot(roof, state, x0, z1), spot(roof, state, x1, z1), spot(roof, state, x1, z0)};
                if (straight) {
                    s.top(up, q[0], q[1], q[2], q[3]);
                } else if (right) { // folds from north-east to south-west
                    s.top(up, q[3], q[0], q[1]);
                    s.top(up, q[3], q[1], q[2]);
                } else {
                    s.top(up, q[0], q[1], q[2]);
                    s.top(up, q[0], q[2], q[3]);
                }
            }
        }
        for (int i = 0; i < 2; i++) {
            double a = i * 0.5;
            double b = a + 0.5;
            s.fence(p(0, 0, -1), spot(roof, state, a, 0), spot(roof, state, b, 0));
            s.fence(p(0, 0, 1), spot(roof, state, a, 1), spot(roof, state, b, 1));
            s.fence(p(-1, 0, 0), spot(roof, state, 0, a), spot(roof, state, 0, b));
            s.fence(p(1, 0, 0), spot(roof, state, 1, a), spot(roof, state, 1, b));
        }
        return s.faces;
    }

    private static Vec3 spot(Roofs roof, BlockState state, double x, double z) {
        return p(x, roof.height(state, x, z), z);
    }

    private static Vec3 ground(Vec3 v) {
        return p(v.x, 0, v.z);
    }

    /** A piece of the surface and the floor under it. */
    private void top(Vec3 up, Vec3... points) {
        double high = 0;
        for (Vec3 v : points) {
            high = Math.max(high, v.y);
        }
        if (high < 1e-6) {
            return;
        }
        wall(up, points);
        Vec3[] floor = new Vec3[points.length];
        for (int i = 0; i < floor.length; i++) {
            floor[i] = ground(points[i]);
        }
        wall(up.scale(-1), floor);
    }

    private void fence(Vec3 out, Vec3 a, Vec3 b) {
        wall(out, a, b, ground(b), ground(a));
    }

    /** In the inventory the high side is turned to the back. */
    static List<Face> itemShape(String name) {
        return switch (name) {
            case "slope" -> turn(slope(SlopeShape.SLOPE), Direction.EAST, false);
            case "inner_corner_slope" -> turn(slope(SlopeShape.INNER), Direction.EAST, false);
            case "outer_corner_slope" -> turn(slope(SlopeShape.OUTER), Direction.EAST, false);
            case "ridge_junction" -> turn(slope(SlopeShape.JUNCTION), Direction.EAST, false);
            case "ridge" -> ridge(false, false, false, false);
            default -> {
                Block block = Framewright.ALL.containsKey(name) ? Framewright.ALL.get(name).get() : null;
                if (!(block instanceof Shaped)) {
                    yield null;
                }
                BlockState state = block.defaultBlockState();
                if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                    boolean high = block instanceof Roofs || block instanceof Pieces.Arch || block instanceof Pieces.RoundWall;
                    state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, high ? Direction.EAST : Direction.NORTH);
                }
                if (block instanceof Plain.Pane) {
                    state = state.setValue(BlockStateProperties.EAST, true).setValue(BlockStateProperties.WEST, true);
                }
                if (block instanceof Railing) { // from its edge to the middle
                    List<Face> middle = new ArrayList<>();
                    for (Face face : of(state, 0xFFFF, 0)) {
                        Vec3[] at = new Vec3[face.at().length];
                        for (int i = 0; i < at.length; i++) {
                            at[i] = face.at()[i].add(0, 0, 0.42);
                        }
                        middle.add(new Face(face.points(), at, null, face.tex()));
                    }
                    yield middle;
                }
                if (block instanceof Bridge part && part.inHand() != Bridge.IN_HAND) {
                    yield of(state, 0xFFFF, part.inHand());
                }
                if (block instanceof Bridge) { // twice as high as others, so it is made smaller
                    List<Face> small = new ArrayList<>();
                    for (Face face : of(state, 0xFFFF, Bridge.IN_HAND)) {
                        Vec3[] at = new Vec3[face.at().length];
                        for (int i = 0; i < at.length; i++) {
                            at[i] = face.at()[i].scale(0.8).add(0.1, -0.5, 0.1);
                        }
                        small.add(new Face(face.points(), at, face.cull(), face.tex()));
                    }
                    yield small;
                }
                yield of(state, 0xFFFF, 0);
            }
        };
    }

    private static Vec3 p(double x, double y, double z) {
        return new Vec3(x, y, z);
    }

    private Shapes3d add(Direction cull, Vec3... points) {
        faces.add(new Face(points, cull));
        return this;
    }

    private Shapes3d floor() {
        return add(Direction.DOWN, p(0, 0, 0), p(1, 0, 0), p(1, 0, 1), p(0, 0, 1));
    }

    private Shapes3d north() {
        return add(Direction.NORTH, p(1, 1, 0), p(1, 0, 0), p(0, 0, 0), p(0, 1, 0));
    }

    private Shapes3d west() {
        return add(Direction.WEST, p(0, 1, 0), p(0, 0, 0), p(0, 0, 1), p(0, 1, 1));
    }

    private static List<Face> slope(SlopeShape shape) {
        Shapes3d s = new Shapes3d().floor();
        Vec3 nw = p(0, 1, 0);
        Vec3 ne = p(1, 1, 0);
        Vec3 sw = p(0, 0, 1);
        Vec3 se = p(1, 0, 1);
        switch (shape) {
            case SLOPE -> s.north().add(null, nw, sw, se, ne).add(Direction.WEST, nw, p(0, 0, 0), sw).add(Direction.EAST, ne, se, p(1, 0, 0));
            case OUTER -> s.add(Direction.NORTH, nw, p(1, 0, 0), p(0, 0, 0)).add(Direction.WEST, nw, p(0, 0, 0), sw)
                .add(null, nw, sw, se).add(null, nw, se, p(1, 0, 0));
            case INNER -> s.north().west().add(null, nw, se, ne).add(null, nw, p(0, 1, 1), se)
                .add(Direction.EAST, ne, se, p(1, 0, 0)).add(Direction.SOUTH, p(0, 1, 1), sw, se);
            case JUNCTION -> {
                Vec3 mid = p(0.5, 0.5, 0.5);
                Vec3 end = p(0.5, 0.5, 1);
                s.north().add(Direction.WEST, nw, p(0, 0, 0), sw).add(Direction.EAST, ne, se, p(1, 0, 0))
                    .add(null, nw, sw, mid).add(null, nw, mid, ne).add(null, ne, mid, se)
                    .add(null, mid, sw, end).add(null, mid, end, se).add(Direction.SOUTH, end, sw, se);
            }
        }
        return s.faces;
    }

    /** A wall cut from corner to corner, filling the north-west. */
    private static List<Face> side() {
        return new Shapes3d().north().west().add(Direction.DOWN, p(0, 0, 0), p(1, 0, 0), p(0, 0, 1))
            .add(Direction.UP, p(0, 1, 0), p(0, 1, 1), p(1, 1, 0)).add(null, p(0, 1, 1), p(0, 0, 1), p(1, 0, 0), p(1, 1, 0)).faces;
    }

    private static List<Face> ridge(boolean north, boolean east, boolean south, boolean west) {
        Shapes3d s = new Shapes3d().floor();
        Vec3 mid = p(0.5, 0.5, 0.5);
        arm(s, mid, p(0, 0, 0), p(1, 0, 0), p(0.5, 0.5, 0), north, Direction.NORTH);
        arm(s, mid, p(1, 0, 0), p(1, 0, 1), p(1, 0.5, 0.5), east, Direction.EAST);
        arm(s, mid, p(1, 0, 1), p(0, 0, 1), p(0.5, 0.5, 1), south, Direction.SOUTH);
        arm(s, mid, p(0, 0, 1), p(0, 0, 0), p(0, 0.5, 0.5), west, Direction.WEST);
        return s.faces;
    }

    /** One side of the ridge: a slope down to the edge, or a ridge that runs out to the neighbour. */
    private static void arm(Shapes3d s, Vec3 mid, Vec3 a, Vec3 b, Vec3 end, boolean joined, Direction side) {
        if (joined) {
            s.add(null, mid, end, a).add(null, mid, b, end).add(side, end, b, a);
        } else {
            s.add(null, mid, b, a);
        }
    }

    private static List<Face> adjustable(int corners) {
        double nw = ((corners & 15) + 1) / 16.0;
        double ne = ((corners >> 4 & 15) + 1) / 16.0;
        double sw = ((corners >> 8 & 15) + 1) / 16.0;
        double se = ((corners >> 12 & 15) + 1) / 16.0;
        Direction top = corners == 0xFFFF ? Direction.UP : null;
        Shapes3d s = new Shapes3d().floor().add(Direction.NORTH, p(1, ne, 0), p(1, 0, 0), p(0, 0, 0), p(0, nw, 0))
            .add(Direction.SOUTH, p(0, sw, 1), p(0, 0, 1), p(1, 0, 1), p(1, se, 1))
            .add(Direction.WEST, p(0, nw, 0), p(0, 0, 0), p(0, 0, 1), p(0, sw, 1))
            .add(Direction.EAST, p(1, se, 1), p(1, 0, 1), p(1, 0, 0), p(1, ne, 0));
        if (Math.abs(nw + se - ne - sw) < 1e-6) {
            s.add(top, p(0, nw, 0), p(0, sw, 1), p(1, se, 1), p(1, ne, 0));
        } else { // four triangles around the middle, which is where the shape's collision puts it too
            Vec3 mid = p(0.5, (nw + ne + sw + se) / 4, 0.5);
            s.add(null, mid, p(1, ne, 0), p(0, nw, 0)).add(null, mid, p(0, nw, 0), p(0, sw, 1))
                .add(null, mid, p(0, sw, 1), p(1, se, 1)).add(null, mid, p(1, se, 1), p(1, ne, 0));
        }
        return s.faces;
    }

    private static List<Face> turn(List<Face> in, Direction facing, boolean flip) {
        List<Face> out = new ArrayList<>();
        for (Face face : in) {
            Vec3[] points = turn(face.points, facing, flip);
            Direction cull = face.cull;
            if (cull != null) {
                cull = cull.getAxis().isVertical() ? flip ? cull.getOpposite() : cull : switch (facing) {
                    case EAST -> cull.getClockWise();
                    case SOUTH -> cull.getOpposite();
                    case WEST -> cull.getCounterClockWise();
                    default -> cull;
                };
            }
            out.add(new Face(points, face.at == face.points ? points : turn(face.at, facing, flip), cull, face.tex));
        }
        return out;
    }

    static Vec3[] turn(Vec3[] in, Direction facing, boolean flip) {
        Vec3[] points = new Vec3[in.length];
        for (int i = 0; i < points.length; i++) {
            Vec3 v = in[flip ? points.length - 1 - i : i];
            double y = flip ? 1 - v.y : v.y;
            points[i] = switch (facing) {
                case EAST -> p(1 - v.z, y, v.x);
                case SOUTH -> p(1 - v.x, y, 1 - v.z);
                case WEST -> p(v.z, y, 1 - v.x);
                default -> p(v.x, y, v.z);
            };
        }
        return points;
    }
}
