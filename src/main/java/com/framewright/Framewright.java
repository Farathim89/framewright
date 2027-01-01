package com.framewright;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BedItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Building blocks that take the look of any other block. Inspired by the Carpenter's Blocks mod of old. */
@Mod(Framewright.ID)
public class Framewright {
    public static final String ID = "framewright";

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ID);
    private static final DeferredRegister<EntityType<?>> MOBS = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, ID);
    private static final DeferredRegister<RecipeType<?>> RECIPE_TYPES = DeferredRegister.create(ForgeRegistries.RECIPE_TYPES, ID);
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);

    public static final Map<String, RegistryObject<Block>> ALL = new LinkedHashMap<>();
    private static final List<Supplier<? extends Item>> TAB_ITEMS = new ArrayList<>();

    public static final RegistryObject<Item> HAMMER = tool("hammer");
    public static final RegistryObject<Item> CHISEL = tool("chisel");
    public static final RegistryObject<Item> STENCIL = tool("stencil");
    public static final RegistryObject<Item> GUIDE = ITEMS.register("guide", () -> new GuideItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Block> BLOCK = add("block", Blocks.Cube::new);
    public static final RegistryObject<Block> SLOPE = add("slope", p -> new Blocks.Slope(p, SlopeShape.SLOPE));
    public static final RegistryObject<Block> INNER = add("inner_corner_slope", p -> new Blocks.Slope(p, SlopeShape.INNER));
    public static final RegistryObject<Block> OUTER = add("outer_corner_slope", p -> new Blocks.Slope(p, SlopeShape.OUTER));
    public static final RegistryObject<Block> RIDGE = add("ridge", Blocks.Ridge::new);
    public static final RegistryObject<Block> JUNCTION = add("ridge_junction", p -> new Blocks.Slope(p, SlopeShape.JUNCTION));
    public static final RegistryObject<Block> STAIRS = add("stairs", Blocks.Stairs::new);
    public static final RegistryObject<Block> SLAB = add("slab", Plain.Slab::new);
    public static final RegistryObject<Block> ADJUSTABLE = add("adjustable_block", p -> new Blocks.Adjustable(p.dynamicShape()));
    public static final RegistryObject<Block> WALL = add("wall", Blocks.Wall::new);
    public static final RegistryObject<Block> FENCE = add("fence", Blocks.Fence::new);
    public static final RegistryObject<Block> FENCE_GATE = add("fence_gate", Blocks.Gate::new);
    public static final RegistryObject<Block> PANE = add("pane", Plain.Pane::new);
    public static final RegistryObject<Block> CHAIN = add("chain", Plain.Chain::new);
    public static final RegistryObject<Block> DOOR = add("door", p -> new Blocks.Door(p.pushReaction(PushReaction.DESTROY)));
    public static final RegistryObject<Block> TRAPDOOR = add("trapdoor", Blocks.Trapdoor::new);
    public static final RegistryObject<Block> GARAGE_DOOR = add("garage_door", Panels.Garage::new);
    public static final RegistryObject<Block> CASTLE_GATE = add("castle_gate", Panels.CastleGate::new);
    public static final RegistryObject<Block> PORTCULLIS = add("portcullis", Panels.Portcullis::new);
    public static final RegistryObject<Block> SLIDING_GATE = add("sliding_gate", Panels.SlidingGate::new);
    public static final RegistryObject<Block> WINDOW = add("window", Panels.Window::new);
    public static final RegistryObject<Block> FLAT_SLOPE = add("flat_slope", p -> new Roofs(p, Roofs.Pitch.FLAT));
    public static final RegistryObject<Block> STEEP_SLOPE = add("steep_slope", p -> new Roofs(p, Roofs.Pitch.STEEP));
    public static final RegistryObject<Block> HALF_SLOPE = add("half_slope", p -> new Roofs(p, Roofs.Pitch.HALF));
    public static final RegistryObject<Block> GUTTER = add("gutter", Pieces.Gutter::new);
    public static final RegistryObject<Block> TRIM = add("trim", Pieces.Trim::new);
    public static final RegistryObject<Block> PILLAR = add("pillar", Pieces.Pillar::new);
    public static final RegistryObject<Block> ARCH = add("arch", Pieces.Arch::new);
    public static final RegistryObject<Block> ROUND_WALL = add("round_wall", Pieces.RoundWall::new);
    // solid, or colonists would take one that lies in water for water
    public static final RegistryObject<Block> BRIDGE = add("bridge", p -> new Bridge(p.strength(1.5F, 3.0F).dynamicShape().forceSolidOn()));
    public static final RegistryObject<Block> BRIDGE_STEPS = add("bridge_steps", p -> new BridgeParts.Steps(p.strength(1.5F, 3.0F).dynamicShape().forceSolidOn()));
    public static final RegistryObject<Block> BRIDGE_ROOF = add("bridge_roof", p -> new BridgeParts.Roof(p.strength(1.5F, 3.0F).dynamicShape().forceSolidOn()));
    public static final RegistryObject<Block> BRIDGE_SUPPORT = add("bridge_support", p -> new BridgeParts.Support(p.strength(1.5F, 3.0F).dynamicShape()));
    public static final RegistryObject<Block> DRAWBRIDGE = add("drawbridge", p -> new Drawbridge(p.strength(1.5F, 3.0F).dynamicShape().forceSolidOn()));
    public static final RegistryObject<Block> RAILING = add("railing", p -> new Railing(p.strength(1.5F, 3.0F).dynamicShape()));
    public static final RegistryObject<Block> BOAT_LANDING = add("boat_landing", p -> new Docks.Landing(p.strength(1.5F, 3.0F).dynamicShape().forceSolidOn()));
    public static final RegistryObject<Block> DOCK_LADDER = add("dock_ladder", p -> new Docks.DockLadder(p.strength(1.5F, 3.0F).dynamicShape()));
    public static final RegistryObject<Block> MOORING_POST = add("mooring_post", p -> new Docks.MooringPost(p.strength(1.5F, 3.0F).dynamicShape()));
    public static final RegistryObject<Block> BRIDGE_CHAIN = add("bridge_chain", p -> new Hoists.BridgeChain(p.noCollission().strength(1.5F, 3.0F)));
    public static final RegistryObject<Block> WINCH = add("winch", p -> new Hoists.Winch(p.strength(1.5F, 3.0F)));
    public static final RegistryObject<Block> CRANE = add("crane", p -> new Hoists.Crane(p.strength(1.5F, 3.0F).dynamicShape()));
    public static final RegistryObject<Block> CRATE = add("crate", p -> new Harbour.Crate(p.strength(1.5F, 3.0F)));
    public static final RegistryObject<Block> FISHING_NET = add("fishing_net", p -> new Harbour.Net(p.noCollission().strength(0.5F).dynamicShape()));
    public static final RegistryObject<Block> BUOY = add("buoy", p -> new Harbour.Buoy(p.strength(1.0F, 3.0F)));
    public static final RegistryObject<Block> WATER_WHEEL = add("water_wheel", p -> new Mills.Wheel(p.strength(1.5F, 3.0F)));
    public static final RegistryObject<Block> WINDMILL_SAILS = add("windmill_sails", p -> new Mills.Sails(p.strength(1.5F, 3.0F)));
    public static final RegistryObject<Block> FLAG_POLE = add("flag_pole", p -> new Flags.Pole(p.dynamicShape()));
    public static final RegistryObject<Block> FLAG = add("flag", p -> new Flags.Flag(p.noCollission().dynamicShape()));
    public static final RegistryObject<Block> BANNER = add("banner", p -> new Flags.Banner(p.noCollission()));
    public static final RegistryObject<Block> FOUNTAIN = add("fountain", p -> new Park.Fountain(p.strength(1.5F, 3.0F).dynamicShape()));
    public static final RegistryObject<Block> PARK_BENCH = add("park_bench", p -> new Park.ParkBench(p.dynamicShape()));
    public static final RegistryObject<Block> PLANTER = add("planter", p -> new Park.Planter(p.dynamicShape()));
    public static final RegistryObject<Block> HEDGE = add("hedge", p -> new Park.Hedge(p.strength(0.6F).sound(SoundType.GRASS).dynamicShape()));
    public static final RegistryObject<Block> GARDEN_ARCH = add("garden_arch", p -> new Park.GardenArch(p.dynamicShape()));
    public static final RegistryObject<Block> AWNING = add("awning", p -> new Market.Awning(p.strength(0.6F).sound(SoundType.WOOL).dynamicShape()));
    public static final RegistryObject<Block> MARKET_COUNTER = add("market_counter", p -> new Market.Counter(p.strength(1.5F, 3.0F).dynamicShape()));
    public static final RegistryObject<Block> DISPLAY_STAND = add("display_stand", p -> new Market.Stand(p.strength(1.5F, 3.0F)));
    public static final RegistryObject<Block> GOODS_BARREL = add("goods_barrel", p -> new Market.Barrel(p.strength(1.5F, 3.0F)));
    public static final RegistryObject<Block> CLOCK = add("clock", p -> new Clocks.Clock(p.noCollission().strength(1.5F, 3.0F)));
    public static final RegistryObject<Block> BELL = add("bell", p -> new Clocks.Bell(p.strength(1.5F, 3.0F)));
    public static final RegistryObject<Block> SCAFFOLD = add("scaffold", p -> new Scaffold(p.noCollission().strength(0.4F).sound(SoundType.SCAFFOLDING).dynamicShape().pushReaction(PushReaction.DESTROY)));
    public static final RegistryObject<Block> CHAIR = add("chair", Furniture.Chair::new);
    public static final RegistryObject<Block> TABLE = add("table", Furniture.Table::new);
    public static final RegistryObject<Block> SHELF = add("shelf", Furniture.Shelf::new);
    public static final RegistryObject<Block> BOOKSHELF = add("bookshelf", p -> new Plain.Books(p.strength(1.5F)));
    public static final RegistryObject<Block> CARPET = add("carpet", p -> new Plain.Carpet(p.strength(0.1F)));
    public static final RegistryObject<Block> CABINET = add("cabinet", p -> new Furniture.Cabinet(p.strength(1.5F, 3)));
    public static final RegistryObject<Block> SIGN = add("sign", p -> new Signs(p.noCollission(), false));
    public static final RegistryObject<Block> HANGING_SIGN = add("hanging_sign", p -> new Signs(p.noCollission(), true));
    public static final RegistryObject<Block> LADDER = add("ladder", Blocks.Ladder::new);
    public static final RegistryObject<Block> BUTTON = add("button", p -> new Blocks.Button(p.noCollission().strength(0.5F)));
    public static final RegistryObject<Block> LEVER = add("lever", p -> new Blocks.Lever(p.noCollission().strength(0.5F)));
    public static final RegistryObject<Block> PRESSURE_PLATE = add("pressure_plate", p -> new Blocks.Plate(p.noCollission().strength(0.5F)));
    public static final RegistryObject<Block> DAYLIGHT_SENSOR = add("daylight_sensor", Blocks.Daylight::new);
    public static final RegistryObject<Block> TORCH = add("torch", p -> new Blocks.Torch(p.noCollission().instabreak()));
    public static final RegistryObject<Block> LANTERN = add("lantern", Lights.Lantern::new);
    public static final RegistryObject<Block> HANGING_LIGHT = add("hanging_light", Lights.Hanging::new);
    public static final RegistryObject<Block> CORNER_LIGHT = add("corner_light", Lights.Corner::new);
    public static final RegistryObject<Block> LIGHT_PANEL = add("light_panel", Lights.Panel::new);
    public static final RegistryObject<Block> LIGHT_BLOCK = add("light_block", Lights.Whole::new);
    public static final RegistryObject<Block> STREET_LIGHT = add("street_light", p -> new Lights.Post(p, 0));
    public static final RegistryObject<Block> BRIGHT_STREET_LIGHT = add("bright_street_light", p -> new Lights.Post(p, 2));
    public static final RegistryObject<Block> BRIGHTEST_STREET_LIGHT = add("brightest_street_light", p -> new Lights.Post(p, Lights.Glow.FAR));
    public static final RegistryObject<Block> STREET_LIGHT_ARM = add("street_light_arm", Lights.Arm::new);
    public static final RegistryObject<Block> FLOWER_POT = add("flower_pot", p -> new Blocks.Pot(p.instabreak()));
    public static final RegistryObject<Block> BED = add("bed", p -> new Blocks.Bed(p.strength(0.2F).pushReaction(PushReaction.DESTROY)));
    public static final RegistryObject<Block> SAFE = add("safe", p -> new Blocks.Safe(p.strength(2.5F, 1200F)));
    public static final RegistryObject<Block> TILE = add("tile", p -> new Blocks.Tile(p.strength(0.5F)));

    public static final RegistryObject<Block> BENCH = BLOCKS.register("bench", () -> new Bench(
        BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.0F, 3.0F).sound(SoundType.WOOD).noOcclusion()));
    public static final RegistryObject<Item> BENCH_ITEM = ITEMS.register("bench", () -> new BlockItem(BENCH.get(), new Item.Properties()));
    public static final RegistryObject<MenuType<BenchMenu>> BENCH_MENU = MENUS.register("bench", () -> IForgeMenuType.create((id, inventory, data) -> new BenchMenu(id, inventory)));
    public static final RegistryObject<RecipeType<BenchRecipe>> BENCH_RECIPES = RECIPE_TYPES.register("bench", () -> RecipeType.simple(new ResourceLocation(ID, "bench")));
    public static final RegistryObject<RecipeSerializer<BenchRecipe>> BENCH_SERIALIZER = SERIALIZERS.register("bench", BenchRecipe.Serializer::new);

    /** Has no item and nothing to cover. */
    public static final RegistryObject<Block> LIGHT_SOURCE = BLOCKS.register("light_source", () -> new Lights.Glow(
        BlockBehaviour.Properties.of().replaceable().noCollission().noLootTable().noOcclusion().pushReaction(PushReaction.DESTROY).lightLevel(s -> 15)));

    public static final RegistryObject<BlockEntityType<CoverEntity>> COVER_ENTITY = ENTITIES.register("cover", () -> type(CoverEntity::new,
        ALL.values().stream().map(RegistryObject::get).filter(b -> !(b instanceof Blocks.Safe) && !(b instanceof Blocks.Daylight)
            && !(b instanceof Signs) && !(b instanceof Hoists.BridgeChain) && !(b instanceof Moving) && !(b instanceof Furniture.Shelf) && !(b instanceof Furniture.Cabinet)).toArray(Block[]::new)));
    public static final RegistryObject<BlockEntityType<SafeEntity>> SAFE_ENTITY = ENTITIES.register("safe", () -> type(SafeEntity::new, SAFE.get()));
    public static final RegistryObject<BlockEntityType<StoreEntity>> STORE_ENTITY = ENTITIES.register("store", () -> type(StoreEntity::new, SHELF.get(), CABINET.get(), CRATE.get(),
        MARKET_COUNTER.get(), DISPLAY_STAND.get(), GOODS_BARREL.get()));
    public static final RegistryObject<BlockEntityType<SignEntity>> SIGN_ENTITY = ENTITIES.register("sign", () -> type(SignEntity::new, SIGN.get(), HANGING_SIGN.get()));
    public static final RegistryObject<BlockEntityType<Hoists.ChainEntity>> CHAIN_ENTITY = ENTITIES.register("bridge_chain", () -> type(Hoists.ChainEntity::new, BRIDGE_CHAIN.get()));
    public static final RegistryObject<BlockEntityType<Moving.Entity>> MOVING_ENTITY = ENTITIES.register("moving", () -> type(Moving.Entity::new,
        WATER_WHEEL.get(), WINDMILL_SAILS.get(), FLAG.get(), BANNER.get(), CLOCK.get()));
    public static final RegistryObject<BlockEntityType<Clocks.BellEntity>> BELL_ENTITY = ENTITIES.register("bell", () -> type(Clocks.BellEntity::new, BELL.get()));
    public static final RegistryObject<EntityType<SeatEntity>> SEAT = MOBS.register("seat", () -> EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC)
        .sized(0.1F, 0.1F).noSave().noSummon().fireImmune().clientTrackingRange(6).build("seat"));
    public static final RegistryObject<BlockEntityType<CoverEntity.Daylight>> DAYLIGHT_ENTITY =
        ENTITIES.register("daylight_sensor", () -> type(CoverEntity.Daylight::new, DAYLIGHT_SENSOR.get()));

    @SuppressWarnings("unused")
    private static final RegistryObject<CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
        .title(Component.translatable("itemGroup.framewright")).icon(() -> HAMMER.get().getDefaultInstance())
        .displayItems((params, out) -> {
            out.accept(GUIDE.get());
            out.accept(BENCH_ITEM.get());
            TAB_ITEMS.forEach(i -> out.accept(i.get()));
        }).build());

    public Framewright() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MOBS.register(bus);
        MENUS.register(bus);
        RECIPE_TYPES.register(bus);
        SERIALIZERS.register(bus);
        TABS.register(bus);
        Net.register();
        bus.addListener(this::setup);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, Framewright::leftClick);
    }

    /** A left click with the hammer raises a adjustable block's corner instead of breaking it. */
    private static void leftClick(PlayerInteractEvent.LeftClickBlock event) {
        Level level = event.getLevel();
        BlockState state = level.getBlockState(event.getPos());
        if (!(state.getBlock() instanceof Blocks.Adjustable) || !event.getItemStack().is(HAMMER.get()) || !event.getEntity().mayBuild()) {
            return;
        }
        event.setCanceled(true);
        CoverEntity entity = Cover.at(level, event.getPos());
        if (!level.isClientSide && entity != null && event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START) {
            HitResult hit = event.getEntity().pick(event.getEntity().getBlockReach() + 1, 1, false);
            if (hit instanceof BlockHitResult at && at.getBlockPos().equals(event.getPos())) {
                Blocks.Adjustable.move(event.getPos(), hit, entity, state.getValue(Blocks.Adjustable.TOP), 1);
                Cover.wear(event.getItemStack(), event.getEntity(), event.getHand());
                Cover.sound(level, event.getPos(), SoundType.WOOD);
            }
        }
    }

    private void setup(FMLCommonSetupEvent event) {
        if (ModList.get().isLoaded("structurize")) {
            event.enqueueWork(com.framewright.compat.StructurizeCompat::register);
        }
    }

    private static <T extends net.minecraft.world.level.block.entity.BlockEntity> BlockEntityType<T> type(
            BlockEntityType.BlockEntitySupplier<T> maker, Block... blocks) {
        return BlockEntityType.Builder.of(maker, blocks).build(null);
    }

    private static RegistryObject<Item> tool(String name) {
        RegistryObject<Item> item = ITEMS.register(name, () -> {
            Item.Properties p = new Item.Properties().durability(400);
            return name.equals("stencil") ? new StencilItem(p) : new ToolItem(p);
        });
        TAB_ITEMS.add(item);
        return item;
    }

    private static RegistryObject<Block> add(String name, Function<BlockBehaviour.Properties, Block> maker) {
        RegistryObject<Block> block = BLOCKS.register(name, () -> maker.apply(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD).strength(1.0F, 3.0F).sound(SoundType.WOOD).noOcclusion()
            .isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false)
            .lightLevel(Cover::light)));
        ALL.put(name, block);
        RegistryObject<Item> item = ITEMS.register(name, () -> item(block.get()));
        TAB_ITEMS.add(item);
        return block;
    }

    private static Item item(Block block) {
        Item.Properties p = new Item.Properties();
        if (block instanceof Blocks.Door) {
            return new DoubleHighBlockItem(block, p);
        }
        if (block instanceof Blocks.Bed) {
            return new BedItem(block, p.stacksTo(1));
        }
        if (block instanceof Drawbridge) {
            return new Drawbridge.Item(block, p);
        }
        if (block instanceof Railing) {
            return new Railing.Item(block, p);
        }
        if (block instanceof Docks.MooringPost) {
            return new Bridge.PartItem(block, p, 2) {
            };
        }
        if (block instanceof Hoists.BridgeChain || block instanceof Hoists.Winch || block instanceof Harbour.Crate) {
            return new Bridge.PartItem(block, p, block instanceof Harbour.Crate ? 2 : 3) {
            };
        }
        if (block instanceof Flags.Pole || block instanceof Flags.Flag) {
            return new Flags.Item(block, p);
        }
        if (block instanceof Park.GardenArch) {
            return new Park.GardenArch.Item(block, p);
        }
        if (block instanceof Market.Awning) {
            return new Market.Awning.Item(block, p);
        }
        if (block instanceof Park.Fountain || block instanceof Park.Planter || block instanceof Park.Hedge || block instanceof Park.ParkBench || block instanceof Market.Counter
                || block instanceof Market.Stand || block instanceof Market.Barrel) {
            return new Bridge.PartItem(block, p, 2) {
            };
        }
        if (block instanceof Mills.Turner || block instanceof Flags.Banner || block instanceof Clocks.Clock || block instanceof Clocks.Bell) {
            return new Bridge.PartItem(block, p, 3) {
            };
        }
        if (block instanceof Hoists.Crane) {
            return new Hoists.Crane.Item(block, p);
        }
        if (block instanceof Harbour.Net) {
            return new Harbour.Net.Item(block, p);
        }
        if (block instanceof Harbour.Buoy) {
            return new Harbour.Buoy.Item(block, p);
        }
        if (block instanceof Docks.DockLadder) {
            return new Docks.DockLadder.Item(block, p);
        }
        if (block instanceof Bridge) {
            return block instanceof BridgeParts.Steps ? new BridgeParts.Steps.Item(block, p) : block instanceof BridgeParts.Roof ? new BridgeParts.Roof.Item(block, p)
                : block instanceof BridgeParts.Support ? new BridgeParts.Support.Item(block, p) : new Bridge.Item(block, p, block instanceof Docks.Landing ? 3 : 4);
        }
        if (block instanceof Scaffold) {
            return new Scaffold.Item(block, p);
        }
        if (block instanceof Lights.Lamp) {
            return new Lights.Item(block, p);
        }
        if (block instanceof Signs) {
            return new BlockItem(block, p) {
                @Override
                public void appendHoverText(net.minecraft.world.item.ItemStack stack, Level level, List<Component> lines, net.minecraft.world.item.TooltipFlag flag) {
                    super.appendHoverText(stack, level, lines, flag);
                    lines.add(Component.translatable("item.framewright.sign.tip").withStyle(net.minecraft.ChatFormatting.GRAY));
                }
            };
        }
        return block instanceof Panels.Panel ? new PanelItem(block, p) : new BlockItem(block, p);
    }
}
