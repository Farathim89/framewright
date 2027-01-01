package com.framewright.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.framewright.Blocks;
import com.framewright.Cover;
import com.framewright.CoverEntity;
import com.framewright.CoverEntity.Look;
import com.framewright.Framewright;
import com.framewright.Panels;
import com.framewright.Shaped;
import com.framewright.client.Shapes3d.Face;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;

/**
 * Draws a framewright block. Faces that carry the plain frame texture are redrawn with the textures of the covering
 * block, placed as they would lie on a whole block. Other faces, such as glass, stay as they are.
 */
final class CoverModel extends BakedModelWrapper<BakedModel> {
    /** Our tint numbers start here: TINT + ((own + 1) * 2 + (dyed ? 1 : 0)) * 8 + source. */
    static final int TINT = 1000;
    static final int GRASS = 400;
    static final int SEA = 402;
    /** A bulb that is on shows its dye much brighter than a surface does. */
    static final int BULB = 401;
    /** Sources of a tint: 0 the main cover, 1 to 6 a side with its own, 7 the plant or glass put in. */
    static final int INSERT = 7;
    /** Model files mark the blanket of a bed, which takes the dye alone, with this tint number. */
    private static final int BLANKET = 7;
    private static final int STRIDE = 8;
    /** Sides hidden by a neighbour with the same see-through cover. */
    private static final ModelProperty<Integer> HIDDEN = new ModelProperty<>();
    /** What the covering blocks' own models found out about the surroundings, such as where their textures connect. */
    private static final ModelProperty<Map<BlockState, ModelData>> AROUND = new ModelProperty<>();
    private static final RenderType OWN = RenderType.cutout();
    private static final RenderType OVER = RenderType.cutoutMipped();
    /** Chisel designs only darken or lighten what is below them. */
    private static final RenderType SHADE = RenderType.translucent();
    private static final String[] OVERLAY_SIDES = {null, "overlay/grass_side", "overlay/snow_side", "overlay/hay_side", "overlay/mycelium_side"};
    private static final String[] OVERLAY_TOPS = {null, "minecraft:block/grass_block_top", "minecraft:block/snow", "minecraft:block/hay_block_top", "minecraft:block/mycelium_top"};
    static final String[] CHISEL = {null, "bricks", "small_bricks", "planks", "boards", "panel", "tiles", "herringbone", "fluted", "diamond", "studs", "cracked", "knot"};
    static final String[] TILES = {null, "checker", "star", "cross", "fish_scale", "waves", "stripes", "dots", "grid", "leaves", "weave", "quilt", "flower", "greek"};
    private static final String[] PARTS = {null, "part/glass", "part/lattice", "minecraft:block/iron_block", "part/lamp_on", "part/lamp_off", "part/books", "part/wax", "minecraft:block/campfire_fire", "part/candle", "part/embers", "part/net", "part/cloth",
        "part/cloth", "part/brass", "minecraft:block/water_still", "minecraft:block/water_flow", "part/leaf", "part/leaf", "part/roses", "minecraft:block/dirt", "part/ink"};
    /** Bulbs without a colour of their own, for dye. */
    private static final String[] DYED_BULBS = {"part/lamp_dyed_on", "part/lamp_dyed_off"};

    private record Key(CoverModel model, BlockState state, Direction side, Look look, RenderType layer) {
    }

    private static final Map<Key, List<BakedQuad>> CACHE = new ConcurrentHashMap<>();
    private final String itemShape;

    CoverModel(BakedModel original, String itemShape) {
        super(original);
        this.itemShape = itemShape;
    }

    static void forget() {
        CACHE.clear();
    }

    static TextureAtlasSprite sprite(String name) {
        ResourceLocation id = name.contains(":") ? new ResourceLocation(name) : new ResourceLocation(Framewright.ID, "block/" + name);
        return Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(id);
    }

    private static boolean isFrame(TextureAtlasSprite sprite) {
        ResourceLocation id = sprite.contents().name();
        return id.getNamespace().equals(Framewright.ID) && id.getPath().startsWith("block/frame");
    }

    private static BakedModel modelOf(BlockState state) {
        return Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
    }

    private static Look look(ModelData data) {
        Look look = data.get(CoverEntity.LOOK);
        return look == null ? Look.NONE : look;
    }

    /** Every different block whose textures are needed. */
    private static Set<BlockState> covers(Look look) {
        Set<BlockState> out = new LinkedHashSet<>();
        out.add(look.cover());
        look.sides().forEach(s -> out.add(s.cover()));
        out.remove(null);
        return out;
    }

    private static ModelData around(Map<BlockState, ModelData> all, BlockState cover) {
        return all.getOrDefault(cover, ModelData.EMPTY);
    }

    private static Map<BlockState, ModelData> around(ModelData data) {
        Map<BlockState, ModelData> all = data.get(AROUND);
        return all == null ? Map.of() : all;
    }

    // ---- what Minecraft asks for

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        Look look = look(data);
        int place = state.getBlock() instanceof Shaped shaped ? shaped.around(level, pos, state) : 0;
        if (place != 0) {
            look = look.at(place);
            data = data.derive().with(CoverEntity.LOOK, look).build();
        }
        Map<BlockState, ModelData> around = null;
        for (BlockState cover : covers(look)) {
            ModelData own;
            try {
                own = modelOf(cover).getModelData(level, pos, cover, ModelData.EMPTY);
            } catch (RuntimeException e) { // a model that only works in its own place is drawn without its surroundings
                own = ModelData.EMPTY;
            }
            if (own != null && own != ModelData.EMPTY && !own.getProperties().isEmpty()) {
                around = around == null ? new HashMap<>() : around;
                around.put(cover, own);
            }
        }
        int hidden = 0;
        if (look.cover() != null && !look.cover().canOcclude()) {
            for (Direction side : Direction.values()) {
                if (look.side(side).cover() != null) {
                    continue;
                }
                BlockState other = level.getBlockState(pos.relative(side));
                CoverEntity near = other.getBlock() == state.getBlock() ? Cover.at(level, pos.relative(side)) : null;
                if (other == look.cover() || near != null && other == state && look.cover().equals(near.look().coverOn(side.getOpposite()))
                        && state.getBlock() instanceof Blocks.Cube && state.getValue(Blocks.Cube.SHAPE) == 0) {
                    hidden |= 1 << side.ordinal();
                }
            }
        }
        if (around == null && hidden == 0) {
            return data;
        }
        ModelData.Builder out = data.derive();
        if (around != null) {
            out.with(AROUND, around);
        }
        return out.with(HIDDEN, hidden).build();
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        Look look = look(data);
        List<ChunkRenderTypeSet> sets = new ArrayList<>();
        sets.add(ChunkRenderTypeSet.of(OWN));
        for (BlockState cover : covers(look)) {
            sets.add(modelOf(cover).getRenderTypes(cover, random, around(around(data), cover)));
        }
        if (look.insert() != null) {
            sets.add(modelOf(look.insert()).getRenderTypes(look.insert(), random, ModelData.EMPTY));
        }
        if (look.overlay() > 0) {
            sets.add(ChunkRenderTypeSet.of(OVER));
        }
        if (look.design() > 0 || state.getBlock() instanceof com.framewright.Park.Fountain) {
            sets.add(ChunkRenderTypeSet.of(SHADE));
        }
        return ChunkRenderTypeSet.union(sets);
    }

    @Override
    public TextureAtlasSprite getParticleIcon(ModelData data) {
        Look look = look(data);
        return look.cover() == null ? super.getParticleIcon(data) : modelOf(look.cover()).getParticleIcon(around(around(data), look.cover()));
    }

    /** Parts that hang outside their own block cannot be shaded by its corners. */
    @Override
    public boolean useAmbientOcclusion(BlockState state, RenderType layer) {
        return !(state.getBlock() instanceof Panels.Panel && state.getValue(Panels.Panel.OPEN)) && super.useAmbientOcclusion(state, layer);
    }

    @Override
    public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext context, com.mojang.blaze3d.vertex.PoseStack pose, boolean left) {
        super.applyTransform(context, pose, left);
        return this; // the wrapped model would hand back itself and lose the slope shapes
    }

    @Override
    public List<BakedModel> getRenderPasses(net.minecraft.world.item.ItemStack stack, boolean fabulous) {
        return List.of(this);
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data, RenderType layer) {
        if (state == null) {
            List<Face> faces = itemShape == null ? null : Shapes3d.itemShape(itemShape);
            if (faces == null) {
                return super.getQuads(null, side, random, data, layer);
            }
            List<BakedQuad> out = new ArrayList<>();
            for (Face face : faces) {
                if (side == null) { // items have no neighbours to hide behind
                    out.add(textured(face, facing(face.points()), sprite(face.tex() == Shaped.FRAME ? "frame" : Shaped.wet(face.tex()) ? "part/water" : PARTS[face.tex()]), null, -1, true));
                }
            }
            return out;
        }
        Integer hidden = data.get(HIDDEN);
        if (hidden != null && side != null && (hidden >> side.ordinal() & 1) == 1) {
            return List.of();
        }
        Map<BlockState, ModelData> around = around(data);
        if (!around.isEmpty()) { // looks different in every place, so there is no use in keeping it
            return make(state, side, look(data), layer, around);
        }
        if (CACHE.size() > 40000) {
            CACHE.clear();
        }
        Key key = new Key(this, state, side, look(data), layer);
        List<BakedQuad> made = CACHE.get(key);
        if (made == null) {
            made = List.copyOf(make(state, side, look(data), layer, around));
            CACHE.put(key, made);
        }
        return made;
    }

    // ---- drawing

    private List<BakedQuad> make(BlockState state, Direction side, Look look, RenderType layer, Map<BlockState, ModelData> around) {
        List<BakedQuad> out = new ArrayList<>();
        boolean bed = state.getBlock() instanceof Blocks.Bed;
        boolean tile = state.getBlock() instanceof Blocks.Tile;
        List<Face> shape = Shapes3d.of(state, look.corners(), look.place());
        if (shape != null) {
            // dye goes to the bulb of a lamp; its frame is only dyed where one side was done by itself
            boolean lamp = shape.stream().anyMatch(CoverModel::bulb);
            // and to the cloth of flags and sails. A flag keeps its own pole, whatever its cloth looks like
            boolean cloth = state.getBlock() instanceof Shaped shaped && shaped.hasCloth();
            boolean wears = cloth && ((Shaped) state.getBlock()).clothWears();
            for (Face face : shape) {
                if (face.cull() == side) {
                    if (cloth && (face.tex() == Shaped.FRAME && wears || face.tex() == Shaped.CLOTH && !wears)) {
                        if (layer == null || layer == OWN) {
                            out.add(textured(face, facing(face.points()), sprite(face.tex() == Shaped.FRAME ? "frame" : "part/cloth"), null, tint(-1, face.tex() == Shaped.CLOTH, 0), true));
                        }
                    } else if (Shaped.wet(face.tex())) {
                        if (layer == null || layer == SHADE) {
                            out.add(textured(face, facing(face.points()), sprite(PARTS[face.tex()]), null, tint(SEA, false, 0), false));
                        }
                    } else if (face.tex() == Shaped.CLOTH || face.tex() == Shaped.LEAF) {
                        surface(out, face, look, layer, true, true, null, around);
                    } else if (cloth && face.tex() == Shaped.FRAME) {
                        surface(out, face, look, layer, true, look.side(facing(face.points())).dye() >= 0, null, around);
                    } else if (face.tex() == Shaped.FRAME) {
                        surface(out, face, look, layer, true, !lamp || look.side(facing(face.points())).dye() >= 0, null, around);
                    } else if ((face.tex() == Shaped.GLASS || face.tex() == Shaped.LATTICE) && look.insert() != null) {
                        covered(out, face, facing(face.points()), look.insert(), INSERT, false, layer, true, ModelData.EMPTY);
                    } else if (bulb(face) && look.dye() >= 0) {
                        if (layer == null || layer == OWN) {
                            boolean on = face.tex() != Shaped.DARK;
                            out.add(textured(face, facing(face.points()), sprite(face.tex() == Shaped.FIRE ? "part/fire_dyed" : face.tex() == Shaped.CANDLE ? "part/candle_dyed" : DYED_BULBS[on ? 0 : 1]), null, tint(on ? BULB : -1, true, 0), !on));
                        }
                    } else if (layer == null || layer == OWN) {
                        out.add(textured(face, facing(face.points()), sprite(PARTS[face.tex()]), null, -1, face.tex() != Shaped.LIGHT && (face.tex() < Shaped.FIRE || face.tex() >= Shaped.NET)));
                    }
                }
            }
            if (look.insert() != null && side == null && state.getBlock() instanceof com.framewright.Park.Planter) {
                plant(out, look.insert(), layer, 0.9F, com.framewright.Park.Planter.soil(state) / 16F);
            }
            return out;
        }
        for (BakedQuad quad : originalModel.getQuads(state, side, RandomSource.create(42), ModelData.EMPTY, null)) {
            if (tile && look.design() > 0 && quad.getSprite().contents().name().getPath().startsWith("block/tile/")) {
                if (layer == null || layer == OWN) {
                    out.add(textured(face(quad), quad.getDirection(), sprite("tile/" + TILES[Math.min(look.design(), TILES.length - 1)]), null, tint(-1, true, 0), true));
                }
            } else if (isFrame(quad.getSprite())) {
                surface(out, face(quad), look, layer, quad.isShade(), !bed, quad, around);
            } else if (layer == null || layer == OWN) {
                int own = quad.getTintIndex() == BLANKET || tile ? tint(-1, true, 0) : -1;
                out.add(new BakedQuad(quad.getVertices(), own, quad.getDirection(), quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion()));
            }
        }
        if (look.insert() != null && side == null && state.getBlock() instanceof Blocks.Pot) {
            plant(out, look.insert(), layer, 0.75F, 0.25F);
        }
        return out;
    }

    private static boolean bulb(Face face) {
        return face.tex() == Shaped.LIGHT || face.tex() == Shaped.DARK || Shaped.flame(face.tex());
    }

    private static Face face(BakedQuad quad) {
        return new Face(points(quad), null);
    }

    private static int tint(int own, boolean dyed, int source) {
        return TINT + ((own + 1) * 2 + (dyed ? 1 : 0)) * 8 + source;
    }

    /** One face of the frame: bare wood, or the covering block's textures for that direction, then design and overlay. */
    private static void surface(List<BakedQuad> out, Face face, Look look, RenderType layer, boolean shade, boolean dyed, BakedQuad bare,
            Map<BlockState, ModelData> around) {
        Direction way = bare == null ? facing(face.points()) : bare.getDirection();
        BlockState cover = look.coverOn(way);
        int source = look.sides().isEmpty() ? 0 : way.ordinal() + 1;
        if (cover == null) {
            if (layer == null || layer == OWN) {
                if (bare != null && look.dyeOn(way) < 0) {
                    out.add(bare);
                } else {
                    out.add(textured(face, way, sprite(face.tex() == Shaped.CLOTH ? "part/cloth" : face.tex() == Shaped.LEAF ? "part/leaf" : "frame"), null, tint(-1, dyed, source), shade));
                }
            }
        } else {
            covered(out, face, way, cover, source, dyed, layer, shade, around(around, cover));
        }
        if (look.design() > 0 && (layer == null || layer == SHADE)) {
            out.add(textured(face, way, sprite("chisel/" + CHISEL[Math.min(look.design(), CHISEL.length - 1)]), null, tint(-1, false, 0), shade));
        }
        if (look.overlay() > 0 && way != Direction.DOWN && (layer == null || layer == OVER)) {
            int i = Math.min(look.overlay(), OVERLAY_TOPS.length - 1);
            boolean top = way == Direction.UP;
            // our side picture of grass is green already, the top is grey and needs the biome's colour
            out.add(textured(face, way, sprite(top ? OVERLAY_TOPS[i] : OVERLAY_SIDES[i]), null, tint(top && i == 1 ? GRASS : -1, false, 0), shade));
        }
    }

    /** Lays the picture one side of a block has onto a face. */
    private static void covered(List<BakedQuad> out, Face face, Direction way, BlockState cover, int source, boolean dyed, RenderType layer, boolean shade, ModelData data) {
        BakedModel model = modelOf(cover);
        ChunkRenderTypeSet types = model.getRenderTypes(cover, RandomSource.create(42), data);
        boolean first = layer == null || types.isEmpty() || types.iterator().next() == layer;
        List<BakedQuad> all = sideOf(model, cover, way, null, data);
        if (all.isEmpty()) {
            if (first) { // some models show nothing at all there, so their particle picture steps in
                out.add(textured(face, way, model.getParticleIcon(data), null, tint(-1, dyed, source), shade));
            }
            return;
        }
        if (layer != null && !types.contains(layer)) {
            return;
        }
        List<BakedQuad> here = layer == null ? all : sideOf(model, cover, way, layer, data);
        if (all.stream().anyMatch(q -> fills(q, way))) {
            for (BakedQuad quad : here) {
                if (fills(quad, way)) { // leaves out small decorations
                    out.add(textured(face, way, quad.getSprite(), quad, tint(quad, dyed, source), shade && quad.isShade()));
                }
            }
            return;
        }
        List<BakedQuad> pieces = outermost(all, way);
        double sum = 0;
        for (BakedQuad quad : pieces) {
            double[] b = bounds(quad, way);
            sum += (b[1] - b[0]) * (b[3] - b[2]);
        }
        if (sum > 0.9 && Math.abs(sum - Math.round(sum)) < 0.02) { // a side put together from pieces, in one or more layers: cut our face along them
            for (BakedQuad quad : outermost(here, way)) {
                for (Face part : cut(face, way, bounds(quad, way))) {
                    out.add(textured(part, way, quad.getSprite(), quad, tint(quad, dyed, source), shade && quad.isShade()));
                }
            }
        } else if (first) { // the biggest one stands for all
            BakedQuad quad = java.util.Collections.max(all, java.util.Comparator.comparingDouble(CoverModel::area));
            out.add(textured(face, way, quad.getSprite(), quad, tint(quad, dyed, source), shade && quad.isShade()));
        }
    }

    private static int tint(BakedQuad quad, boolean dyed, int source) {
        return tint(quad.isTinted() ? quad.getTintIndex() : -1, dyed, source);
    }

    /** The covering block's faces in one direction. */
    private static List<BakedQuad> sideOf(BakedModel model, BlockState cover, Direction way, RenderType layer, ModelData data) {
        List<BakedQuad> found = new ArrayList<>(model.getQuads(cover, way, RandomSource.create(42), data, layer));
        if (found.isEmpty()) {
            for (BakedQuad quad : model.getQuads(cover, null, RandomSource.create(42), data, layer)) {
                if (quad.getDirection() == way) {
                    found.add(quad);
                }
            }
        }
        return found;
    }

    /** Those that lie on the very outside. */
    private static List<BakedQuad> outermost(List<BakedQuad> quads, Direction way) {
        List<BakedQuad> out = new ArrayList<>();
        for (BakedQuad quad : quads) {
            boolean edge = true;
            for (Vec3 p : points(quad)) {
                double at = p.get(way.getAxis());
                edge &= Math.abs(at - (way.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0)) < 0.01;
            }
            if (edge) {
                out.add(quad);
            }
        }
        return out;
    }

    private static double area(BakedQuad quad) {
        Vec3[] p = points(quad);
        return p[2].subtract(p[0]).cross(p[3].subtract(p[1])).length();
    }

    private static double[] bounds(BakedQuad quad, Direction way) {
        double[] b = {2, -1, 2, -1};
        for (Vec3 point : points(quad)) {
            double[] st = flat(way, point);
            b[0] = Math.min(b[0], st[0]);
            b[1] = Math.max(b[1], st[0]);
            b[2] = Math.min(b[2], st[1]);
            b[3] = Math.max(b[3], st[1]);
        }
        return b;
    }

    private static boolean fills(BakedQuad quad, Direction way) {
        double[] b = bounds(quad, way);
        return b[1] - b[0] > 0.98 && b[3] - b[2] > 0.98;
    }

    /** The part of a face within a rectangle of its side, as pieces of 3 or 4 points. */
    private static List<Face> cut(Face face, Direction way, double[] b) {
        List<Vec3[]> shape = new ArrayList<>(); // each point with the place it is drawn at
        for (int i = 0; i < face.points().length; i++) {
            shape.add(new Vec3[] {face.points()[i], face.at()[i]});
        }
        for (int line = 0; line < 4 && !shape.isEmpty(); line++) {
            List<Vec3[]> next = new ArrayList<>();
            for (int i = 0; i < shape.size(); i++) {
                Vec3[] p = shape.get(i);
                Vec3[] q = shape.get((i + 1) % shape.size());
                double in = within(way, p[0], b, line);
                double to = within(way, q[0], b, line);
                if (in >= -1e-9) {
                    next.add(p);
                }
                if (in > 1e-9 && to < -1e-9 || in < -1e-9 && to > 1e-9) {
                    double part = in / (in - to);
                    next.add(new Vec3[] {p[0].lerp(q[0], part), p[1].lerp(q[1], part)});
                }
            }
            shape = next;
        }
        List<Face> out = new ArrayList<>();
        for (int i = 1; i + 1 < shape.size(); i += 2) {
            int n = Math.min(4, shape.size() - i + 1);
            Vec3[] points = new Vec3[n];
            Vec3[] at = new Vec3[n];
            for (int k = 0; k < n; k++) {
                Vec3[] from = shape.get(k == 0 ? 0 : i + k - 1);
                points[k] = from[0];
                at[k] = from[1];
            }
            if (points[1].subtract(points[0]).cross(points[2].subtract(points[0])).lengthSqr() > 1e-12 || n == 4) {
                out.add(new Face(points, at, face.cull(), face.tex()));
            }
        }
        return out;
    }

    /** How far a point lies inside one of the four lines of a rectangle. */
    private static double within(Direction way, Vec3 p, double[] b, int line) {
        double at = flat(way, p)[line / 2];
        return line % 2 == 0 ? at - b[line] : b[line] - at;
    }

    private static Vec3[] points(BakedQuad quad) {
        int[] data = quad.getVertices();
        int step = data.length / 4;
        Vec3[] out = new Vec3[4];
        for (int i = 0; i < 4; i++) {
            out[i] = new Vec3(Float.intBitsToFloat(data[i * step]), Float.intBitsToFloat(data[i * step + 1]), Float.intBitsToFloat(data[i * step + 2]));
        }
        return out;
    }

    private static Vec3 normal(Vec3[] p) {
        Vec3 n = p[1].subtract(p[0]).cross(p[2].subtract(p[0]));
        if (n.lengthSqr() < 1e-12 && p.length > 3) {
            n = p[2].subtract(p[0]).cross(p[3].subtract(p[0]));
        }
        return n.normalize();
    }

    /** Which side's texture a face wears. Slopes of 45 degrees count as tops, or undersides. */
    private static Direction facing(Vec3[] points) {
        Vec3 n = normal(points);
        if (Math.abs(n.y) > 0.3) {
            return n.y > 0 ? Direction.UP : Direction.DOWN;
        }
        return Direction.getNearest(n.x, 0, n.z);
    }

    /** Where a point lies on a side, from the left and from the top, as block textures are laid. */
    private static double[] flat(Direction way, Vec3 v) {
        return switch (way) {
            case UP -> new double[] {v.x, v.z};
            case DOWN -> new double[] {v.x, 1 - v.z};
            case NORTH -> new double[] {1 - v.x, 1 - v.y};
            case SOUTH -> new double[] {v.x, 1 - v.y};
            case WEST -> new double[] {v.z, 1 - v.y};
            case EAST -> new double[] {1 - v.z, 1 - v.y};
        };
    }

    /** Lays a texture on a face. With a pattern quad, its texture is laid the way that quad lays it, turned or mirrored. */
    private static BakedQuad textured(Face face, Direction way, TextureAtlasSprite sprite, BakedQuad pattern, int tint, boolean shade) {
        double[] u = null;
        double[] v = null;
        if (pattern != null) {
            int[] data = pattern.getVertices();
            int step = data.length / 4;
            Vec3[] at = points(pattern);
            u = plane(way, at, data, step, 4);
            v = plane(way, at, data, step, 5);
            // a quad for part of the side is only good for that part. Connected textures may use another sprite than they say
            double[] b = bounds(pattern, way);
            for (Vec3 p : face.points()) {
                double[] st = flat(way, p);
                if (st[0] < b[0] - 0.02 || st[0] > b[1] + 0.02 || st[1] < b[2] - 0.02 || st[1] > b[3] + 0.02) {
                    u = null;
                }
            }
            if (u == null || v == null) {
                u = null;
                v = null;
            }
        }
        double[] all = Shaped.flame(face.tex()) ? around(face, way) : null;
        boolean moved = face.at() != face.points();
        Vec3[] points = face.at();
        int[] out = new int[STRIDE * 4];
        Vec3 n = normal(points);
        for (int i = 0; i < 4; i++) {
            Vec3 p = points[Math.min(i, points.length - 1)];
            double[] st = flat(way, face.points()[Math.min(i, points.length - 1)]);
            double s = Mth.clamp(all == null ? st[0] : (st[0] - all[0]) / all[1], 0, 1);
            double t = Mth.clamp(all == null ? st[1] : (st[1] - all[2]) / all[3], 0, 1);
            int o = i * STRIDE;
            out[o] = Float.floatToRawIntBits((float) p.x);
            out[o + 1] = Float.floatToRawIntBits((float) p.y);
            out[o + 2] = Float.floatToRawIntBits((float) p.z);
            out[o + 3] = -1;
            out[o + 4] = Float.floatToRawIntBits(u == null ? sprite.getU(s * 16) : (float) (u[0] + u[1] * s + u[2] * t));
            out[o + 5] = Float.floatToRawIntBits(v == null ? sprite.getV(t * 16) : (float) (v[0] + v[1] * s + v[2] * t));
            out[o + 7] = (int) Math.round(n.x * 127) & 255 | ((int) Math.round(n.y * 127) & 255) << 8 | ((int) Math.round(n.z * 127) & 255) << 16;
        }
        return new BakedQuad(out, tint, moved ? Direction.getNearest(n.x, n.y, n.z) : way, sprite, shade);
    }

    /** Where a face starts and how long it is, across and down. */
    private static double[] around(Face face, Direction way) {
        double[] out = {9, -9, 9, -9};
        for (Vec3 p : face.points()) {
            double[] st = flat(way, p);
            out[0] = Math.min(out[0], st[0]);
            out[1] = Math.max(out[1], st[0]);
            out[2] = Math.min(out[2], st[1]);
            out[3] = Math.max(out[3], st[1]);
        }
        out[1] = Math.max(out[1] - out[0], 1e-6);
        out[3] = Math.max(out[3] - out[2], 1e-6);
        return out;
    }

    /** Solves value = a + b * s + c * t from three corners of a quad, or null if they lie on one line. */
    private static double[] plane(Direction way, Vec3[] at, int[] data, int step, int slot) {
        double[] p = flat(way, at[0]);
        double[] q = flat(way, at[1]);
        double[] r = flat(way, at[2]);
        double f = Float.intBitsToFloat(data[slot]);
        double g = Float.intBitsToFloat(data[step + slot]);
        double h = Float.intBitsToFloat(data[2 * step + slot]);
        double det = (q[0] - p[0]) * (r[1] - p[1]) - (r[0] - p[0]) * (q[1] - p[1]);
        if (Math.abs(det) < 1e-9) {
            return null;
        }
        double b = ((g - f) * (r[1] - p[1]) - (h - f) * (q[1] - p[1])) / det;
        double c = ((h - f) * (q[0] - p[0]) - (g - f) * (r[0] - p[0])) / det;
        return new double[] {f - b * p[0] - c * p[1], b, c};
    }

    /** The plant's own model, a little smaller and standing in the pot. */
    static void plant(List<BakedQuad> out, BlockState plant, RenderType layer, float size, float up) {
        BakedModel model = modelOf(plant);
        if (layer != null && !model.getRenderTypes(plant, RandomSource.create(42), ModelData.EMPTY).contains(layer)) {
            return;
        }
        for (int i = 0; i <= 6; i++) {
            Direction side = i == 6 ? null : Direction.values()[i];
            for (BakedQuad quad : model.getQuads(plant, side, RandomSource.create(42), ModelData.EMPTY, layer)) {
                int[] data = quad.getVertices().clone();
                int step = data.length / 4;
                for (int v = 0; v < 4; v++) {
                    data[v * step] = move(data[v * step], size, (1 - size) / 2);
                    data[v * step + 1] = move(data[v * step + 1], size, up);
                    data[v * step + 2] = move(data[v * step + 2], size, (1 - size) / 2);
                }
                out.add(new BakedQuad(data, quad.isTinted() ? tint(quad.getTintIndex(), false, INSERT) : -1, quad.getDirection(), quad.getSprite(), quad.isShade(), false));
            }
        }
    }

    private static int move(int bits, float size, float by) {
        return Float.floatToRawIntBits(Float.intBitsToFloat(bits) * size + by);
    }
}
