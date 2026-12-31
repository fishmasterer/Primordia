package dev.primordia.neoforge.voyage;

import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.GrowBeds;
import dev.primordia.core.voyage.ship.Inside;
import dev.primordia.core.voyage.ship.Moves;
import dev.primordia.core.voyage.ship.Lamps;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.Zone;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownHallBlock;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundInitializeBorderPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerSetSpawnEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The insides of ships ({@code docs/ship-interiors.md}). They are rooms in a world of their own ({@link Rooms}), so whoever
 * is inside travels with the ship without being moved. The rule above all: nobody is ever stuck or lost inside, and nothing
 * left inside goes without the wreck saying so.
 */
public final class Interiors {
    private Interiors() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private static final ResourceLocation NAME = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "aboard");
    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION, NAME);

    /** Whose rooms a block of the shell is fitted out as, and what is behind it: a wall's other side, or a deck's underside. */
    public static final Word<Inside> STYLE = new Word<>("style", Inside.class, Inside.values()), OTHER = new Word<>("other", Inside.class, Inside.values());

    /** The shell. Nobody breaks, moves or blows up any of it, and it has no items. */
    public static final DeferredBlock<Block> WALL = Voyage.BLOCKS.register("ship_wall", () -> new WallBlock(shell().lightLevel(s -> s.getValue(WallBlock.DETAIL) == Inside.Detail.BURST ? 9 : 0)));
    public static final DeferredBlock<Block> WALL_LOW = Voyage.BLOCKS.register("ship_wall_low", () -> new WallBlock(shell()));
    public static final DeferredBlock<Block> WALL_HIGH = Voyage.BLOCKS.register("ship_wall_high", () -> new WallBlock(shell()));
    public static final DeferredBlock<Block> DECK = Voyage.BLOCKS.register("ship_deck", () -> new DeckBlock(shell()));
    public static final DeferredBlock<Block> DECK_COCKPIT = Voyage.BLOCKS.register("ship_deck_cockpit", () -> new DeckBlock(shell()));
    public static final DeferredBlock<Block> DECK_CABIN = Voyage.BLOCKS.register("ship_deck_cabin", () -> new DeckBlock(shell()));
    public static final DeferredBlock<Block> DECK_HOLD = Voyage.BLOCKS.register("ship_deck_hold", () -> new DeckBlock(shell()));
    public static final DeferredBlock<Block> DECK_ENGINE = Voyage.BLOCKS.register("ship_deck_engine", () -> new DeckBlock(shell()));
    public static final DeferredBlock<Block> LAMP = Voyage.BLOCKS.register("ship_lamp", () -> new LampBlock(shell().lightLevel(s -> s.getValue(LampBlock.LAMPS).light)));
    public static final DeferredBlock<Block> WINDOW = Voyage.BLOCKS.register("ship_window", () -> new WindowBlock(shell()
            .sound(SoundType.GLASS).noOcclusion().isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false).isRedstoneConductor((s, l, p) -> false)));
    public static final DeferredBlock<Block> LADDER = Voyage.BLOCKS.register("ship_ladder", () -> new Rungs(shell().noCollission().noOcclusion()));
    public static final DeferredBlock<Block> CORE = Voyage.BLOCKS.register("ship_core", () -> new Block(shell().lightLevel(s -> 12)));
    public static final DeferredBlock<PieceBlock> DOOR = Voyage.BLOCKS.register("ship_door", () -> new DoorBlock(Rooms.Piece.DOOR, shell().noOcclusion().isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false)));
    public static final DeferredBlock<PieceBlock> DISPLAY = Voyage.BLOCKS.register("ship_display", () -> new DisplayBlock(shell().lightLevel(s -> 5)));
    public static final DeferredBlock<PieceBlock> HELM = Voyage.BLOCKS.register("ship_helm", () -> new PanelBlock(Rooms.Piece.HELM, shell().noOcclusion().lightLevel(s -> 5)));
    public static final DeferredBlock<PieceBlock> DASH = Voyage.BLOCKS.register("ship_dash", () -> new PanelBlock(Rooms.Piece.DASH, shell().noOcclusion().lightLevel(s -> 5)));
    public static final DeferredBlock<PieceBlock> SEAT = Voyage.BLOCKS.register("ship_seat", () -> new SeatBlock(shell().sound(SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<PieceBlock> CONSOLE = Voyage.BLOCKS.register("ship_console", () -> new PanelBlock(Rooms.Piece.CONSOLE, shell().noOcclusion().lightLevel(s -> 5)));
    public static final DeferredBlock<PieceBlock> BAY = Voyage.BLOCKS.register("ship_bay", () -> new PieceBlock(Rooms.Piece.BAY, shell()));

    public static final DeferredBlock<PieceBlock> HATCH = Voyage.BLOCKS.register("ship_hatch", () -> new DoorBlock(Rooms.Piece.HATCH, shell().lightLevel(s -> 5).noOcclusion().isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false)));
    /** The rooms' pieces ({@link dev.primordia.core.voyage.ship.RoomKind}): each looks into its room from the back wall. */
    public static final DeferredBlock<PieceBlock> NEST = Voyage.BLOCKS.register("ship_nest", () -> new FurnitureBlock(Rooms.Piece.NEST, shell().noOcclusion().lightLevel(s -> 7), 1, 0, 2, 15, 14, 14));
    public static final DeferredBlock<PieceBlock> BUNK = Voyage.BLOCKS.register("ship_bunk", () -> new FurnitureBlock(Rooms.Piece.BUNK, shell().sound(SoundType.WOOL).noOcclusion(), 0, 0, 0, 16, 9, 16));
    public static final DeferredBlock<PieceBlock> LARDER = Voyage.BLOCKS.register("ship_larder", () -> new ScreenBlock(Rooms.Piece.LARDER, shell().noOcclusion(), 1, 0, 1, 15, 16, 15));
    public static final DeferredBlock<PieceBlock> STOVE = Voyage.BLOCKS.register("ship_stove", () -> new FurnitureBlock(Rooms.Piece.STOVE, shell().noOcclusion().lightLevel(s -> 6), 1, 0, 1, 15, 14, 15));
    public static final DeferredBlock<PieceBlock> BENCH = Voyage.BLOCKS.register("ship_bench", () -> new FurnitureBlock(Rooms.Piece.BENCH, shell().noOcclusion(), 0, 0, 1, 16, 14, 15));
    public static final DeferredBlock<PieceBlock> GUN_DESK = Voyage.BLOCKS.register("ship_gun_desk", () -> new PanelBlock(Rooms.Piece.GUN_DESK, shell().noOcclusion().lightLevel(s -> 5)));
    public static final DeferredBlock<PieceBlock> MEDIC = Voyage.BLOCKS.register("ship_medic", () -> new PanelBlock(Rooms.Piece.MEDIC, shell().noOcclusion().lightLevel(s -> 5)));
    public static final DeferredBlock<PieceBlock> ENGINE_BOARD = Voyage.BLOCKS.register("ship_engine_board", () -> new PanelBlock(Rooms.Piece.ENGINE_BOARD, shell().noOcclusion().lightLevel(s -> 5)));
    public static final DeferredBlock<PieceBlock> STUDY_BENCH = Voyage.BLOCKS.register("ship_study_bench", () -> new PanelBlock(Rooms.Piece.STUDY_BENCH, shell().noOcclusion().lightLevel(s -> 5)));
    public static final DeferredBlock<PieceBlock> CHART_TABLE = Voyage.BLOCKS.register("ship_chart_table", () -> new TableBlock(Rooms.Piece.CHART_TABLE, shell().noOcclusion().lightLevel(s -> 5)));

    public static final DeferredBlock<PieceBlock> PLANTER = Voyage.BLOCKS.register("ship_planter", () -> new Beds.BedBlock(shell().sound(SoundType.WOOD).noOcclusion().lightLevel(s -> 14)));

    /** What single parts are fitted out with besides ({@link dev.primordia.core.voyage.ship.Fit}). For looks, but for the steps. */
    public static final DeferredBlock<Block> STEP = Voyage.BLOCKS.register("ship_step", () -> new StepBlock(shell().noOcclusion()));
    public static final DeferredBlock<PieceBlock> SCREENS = Voyage.BLOCKS.register("ship_screens", () -> new FurnitureBlock(Rooms.Piece.SCREENS, shell().noCollission().noOcclusion().lightLevel(s -> 5), 0, 1, 0, 16, 15, 4));
    public static final DeferredBlock<PieceBlock> OVERHEAD = Voyage.BLOCKS.register("ship_overhead", () -> new FurnitureBlock(Rooms.Piece.OVERHEAD, shell().noCollission().noOcclusion().lightLevel(s -> 5), 0, 4, 5, 16, 16, 10));
    public static final DeferredBlock<PieceBlock> PILLAR = Voyage.BLOCKS.register("ship_pillar", () -> new FurnitureBlock(Rooms.Piece.PILLAR, shell().noOcclusion(), 3, 0, 3, 13, 16, 13));
    public static final DeferredBlock<PieceBlock> RAIL = Voyage.BLOCKS.register("ship_rail", () -> new FurnitureBlock(Rooms.Piece.RAIL, shell().noOcclusion(), 0, 0, 0, 16, 15, 2));
    public static final DeferredBlock<PieceBlock> COUNTER = Voyage.BLOCKS.register("ship_counter", () -> new Tops.TopBlock(Rooms.Piece.COUNTER, shell().noOcclusion(), 0, 0, 0, 16, 13, 14));
    public static final DeferredBlock<PieceBlock> CABINET = Voyage.BLOCKS.register("ship_cabinet", () -> new FurnitureBlock(Rooms.Piece.CABINET, shell().noOcclusion(), 0, 0, 0, 16, 16, 12));
    public static final DeferredBlock<PieceBlock> TABLE = Voyage.BLOCKS.register("ship_table", () -> new Tops.TopBlock(Rooms.Piece.TABLE, shell().noOcclusion().lightLevel(s -> 8), 0, 0, 0, 16, 14, 16));
    public static final DeferredBlock<PieceBlock> COUCH = Voyage.BLOCKS.register("ship_couch", () -> new CouchBlock( shell().sound(SoundType.WOOL).noOcclusion(), 0, 0, 0, 16, 7, 13));

    /** A dashboard's screen, which each client draws for itself. It holds nothing. */
    public static final class PanelBlockEntity extends BlockEntity {
        public PanelBlockEntity(BlockPos at, BlockState s) {
            super(PANEL.get(), at, s);
        }

        /** On a Larder: until when a meal's things stand on it and on the stove, in ticks of the world's day, or 0. */
        private long laid;

        /** Whether the last meal's things still stand there. */
        public boolean laid() {
            return laid != 0 && level != null && dev.primordia.core.voyage.ship.CrewWork.laid(laid, level.getDayTime());
        }

        /** Somebody has eaten: a pot, a plate and a mug stay out till morning. */
        void lay() {
            laid = dev.primordia.core.voyage.ship.CrewWork.morning(level.getDayTime());
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }

        @Override
        protected void saveAdditional(CompoundTag t, net.minecraft.core.HolderLookup.Provider reg) {
            super.saveAdditional(t, reg);
            if (laid != 0) t.putLong("Laid", laid);
        }

        @Override
        protected void loadAdditional(CompoundTag t, net.minecraft.core.HolderLookup.Provider reg) {
            super.loadAdditional(t, reg);
            laid = t.getLong("Laid");
        }

        @Override
        public CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider reg) {
            return saveWithoutMetadata(reg);
        }

        @Override
        public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
            return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
        }

        /** The stove right beside a Larder, if one is. */
        public Optional<BlockPos> stove() {
            return level == null ? Optional.empty() : net.minecraft.core.Direction.Plane.HORIZONTAL.stream().map(worldPosition::relative).filter(b -> level.getBlockState(b).is(STOVE.get())).findFirst();
        }

        /** Where on a Larder or its stove something of a meal stands: so far to the front, and so far towards the other one. */
        public Vec3 on(BlockPos at, double front, double toward) {
            Vec3 out = Vec3.atLowerCornerOf(getBlockState().getValue(PanelBlock.FACING).getNormal());
            BlockPos other = stove().map(s -> at.equals(s) ? worldPosition : s).orElse(at);
            Vec3 way = Vec3.atLowerCornerOf(other.subtract(at));
            return Vec3.atBottomCenterOf(at).add(out.scale(front)).add(way.scale(toward)).add(0, at.equals(worldPosition) ? 1 : 14 / 16.0, 0);
        }

        /** The pot and the mug steam (client). */
        private static void steam(Level level, BlockPos at, BlockState s, PanelBlockEntity be) {
            long now = level.getGameTime() + at.hashCode();
            boolean pot = Math.floorMod(now, 5) == 0, mug = Math.floorMod(now, 14) == 0;
            if (!pot && !mug || !be.laid()) return;
            var r = level.random;
            if (pot) be.stove().map(b -> be.on(b, POT[0], POT[1])).ifPresent(v ->
                    level.addParticle(net.minecraft.core.particles.ParticleTypes.WHITE_SMOKE, v.x + (r.nextDouble() - 0.5) * 0.2, v.y + 0.3, v.z + (r.nextDouble() - 0.5) * 0.2, 0, 0.03, 0));
            Vec3 v = be.on(at, MUG[0], MUG[1]);
            if (mug) level.addParticle(net.minecraft.core.particles.ParticleTypes.WHITE_SMOKE, v.x, v.y + 0.18, v.z, 0, 0.01, 0);
        }

        /** Where the pot, the plate and the mug stand, for {@link #on}. */
        public static final double[] POT = {0.08, 0.16}, PLATE = {0.2, 0.12}, MUG = {0, -0.3};
    }

    public static final net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<PanelBlockEntity>> PANEL =
            Voyage.BLOCK_ENTITIES.register("ship_panel", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(PanelBlockEntity::new, HELM.get(), DASH.get(), CONSOLE.get(), GUN_DESK.get(), LARDER.get(), MEDIC.get(), ENGINE_BOARD.get(), STUDY_BENCH.get(), CHART_TABLE.get(), WALL.get(), DISPLAY.get()).build(null));

    private static final java.util.function.Supplier<Map<Rooms.Piece, Block>> PIECES = com.google.common.base.Suppliers.memoize(() -> new EnumMap<>(Map.ofEntries(
            Map.entry(Rooms.Piece.WALL, WALL.get()), Map.entry(Rooms.Piece.LIGHT, LAMP.get()), Map.entry(Rooms.Piece.WINDOW, WINDOW.get()),
            Map.entry(Rooms.Piece.WALL_LOW, WALL_LOW.get()), Map.entry(Rooms.Piece.WALL_HIGH, WALL_HIGH.get()), Map.entry(Rooms.Piece.DECK, DECK.get()),
            Map.entry(Rooms.Piece.DECK_COCKPIT, DECK_COCKPIT.get()), Map.entry(Rooms.Piece.DECK_CABIN, DECK_CABIN.get()), Map.entry(Rooms.Piece.DECK_HOLD, DECK_HOLD.get()),
            Map.entry(Rooms.Piece.DECK_ENGINE, DECK_ENGINE.get()), Map.entry(Rooms.Piece.DASH, DASH.get()), Map.entry(Rooms.Piece.SEAT, SEAT.get()),
            Map.entry(Rooms.Piece.LADDER, LADDER.get()), Map.entry(Rooms.Piece.DOOR, DOOR.get()), Map.entry(Rooms.Piece.DISPLAY, DISPLAY.get()),
            Map.entry(Rooms.Piece.HELM, HELM.get()), Map.entry(Rooms.Piece.CONSOLE, CONSOLE.get()), Map.entry(Rooms.Piece.BAY, BAY.get()),
            Map.entry(Rooms.Piece.CORE, CORE.get()), Map.entry(Rooms.Piece.HATCH, HATCH.get()), Map.entry(Rooms.Piece.NEST, NEST.get()),
            Map.entry(Rooms.Piece.BUNK, BUNK.get()), Map.entry(Rooms.Piece.LARDER, LARDER.get()), Map.entry(Rooms.Piece.STOVE, STOVE.get()),
            Map.entry(Rooms.Piece.BENCH, BENCH.get()), Map.entry(Rooms.Piece.GUN_DESK, GUN_DESK.get()),
            Map.entry(Rooms.Piece.MEDIC, MEDIC.get()), Map.entry(Rooms.Piece.ENGINE_BOARD, ENGINE_BOARD.get()),
            Map.entry(Rooms.Piece.STUDY_BENCH, STUDY_BENCH.get()), Map.entry(Rooms.Piece.CHART_TABLE, CHART_TABLE.get()), Map.entry(Rooms.Piece.PLANTER, PLANTER.get()),
            Map.entry(Rooms.Piece.STEP, STEP.get()), Map.entry(Rooms.Piece.SCREENS, SCREENS.get()), Map.entry(Rooms.Piece.OVERHEAD, OVERHEAD.get()),
            Map.entry(Rooms.Piece.PILLAR, PILLAR.get()), Map.entry(Rooms.Piece.RAIL, RAIL.get()), Map.entry(Rooms.Piece.COUNTER, COUNTER.get()),
            Map.entry(Rooms.Piece.CABINET, CABINET.get()), Map.entry(Rooms.Piece.TABLE, TABLE.get()), Map.entry(Rooms.Piece.COUCH, COUCH.get()))));

    /** How long a ship that isn't loaded is waited for at the door, in ticks. */
    private static final int WAIT = 100;
    private static final int FLOAT = 20 * 240;
    /** The time of day beds can be used from. */
    private static final int NIGHT = 12541;

    /**
     * What is known of a plot apart from the ship's record.
     *
     * @param owner whose ship it is
     * @param dim   where the ship was last seen
     * @param shape the design its rooms were last drawn from, as a share code
     */
    record Plot(UUID owner, String dim, BlockPos pos, String shape) {
        CompoundTag write(int n) {
            CompoundTag t = new CompoundTag();
            t.putInt("Plot", n);
            t.putUUID("Owner", owner);
            t.putString("Dim", dim);
            t.putLong("Pos", pos.asLong());
            t.putString("Shape", shape);
            return t;
        }

        static Plot read(CompoundTag t) {
            return new Plot(t.getUUID("Owner"), t.getString("Dim"), BlockPos.of(t.getLong("Pos")), t.getString("Shape"));
        }
    }

    /** Players at the door of a ship that is still loading, and the tick they are taken home instead. */
    private static final ServerScoped<Map<UUID, Integer>> waiting = ServerScoped.perPlayer(HashMap::new); // memory-only: a few seconds; use the door again

    /** What each player inside was last told of where the ship is. */
    private static final ServerScoped<Map<UUID, Where>> told = ServerScoped.perPlayer(HashMap::new); // memory-only: said again on joining

    /** The plots drawn since the server started. */
    private static final ServerScoped<java.util.Set<Integer>> drawn = ServerScoped.of(java.util.HashSet::new); // memory-only: drawn once more

    private static BlockBehaviour.Properties shell() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3600000f).sound(SoundType.METAL).noLootTable()
                .pushReaction(PushReaction.BLOCK).isValidSpawn((s, l, p, t) -> false);
    }

    static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener((ServerStartingEvent e) -> open(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> clearLeftBoardings(e.getServer()));
        Lockers.register();
        AddOns.register();
        Crates.register();
        Docking.register();
        Boarding.register();
        Rides.register();
        Doorways.register();
        Outlook.register();
        Charted.register();
        LarderShown.register();
        Shelves.register();
        Boards.register();
        BurstPanels.register();
        Perch.register();
        Tops.register();
        Beds.register();
        WorldClock.everyPlayer(20, Interiors::second);
        WorldClock.everyPlayer(5, p -> {
            if (waiting.get().containsKey(p.getUUID())) leave(p, false);
        });
        // The game sends every player the overworld's border, wherever they are.
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> border(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> border(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) Lockers.welcome(p);
        });
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (is(e.getEntity().level()) && e.getEntity() instanceof Player && e.getSource().getEntity() instanceof Player by && by != e.getEntity()) e.setCanceled(true);
        });
        // A Galley aboard: food eaten inside fills a little more.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent.Finish e) -> {
            if (e.getEntity() instanceof ServerPlayer p && is(p.level()) && galley(p)) {
                var food = e.getItem().getFoodProperties(p);
                if (food != null) {
                    var f = p.getFoodData();
                    f.setSaturation(Math.min(f.getFoodLevel(), f.getSaturationLevel() + food.saturation() * (float) (dev.primordia.core.voyage.ship.RoomKind.GALLEY_FILLS
                            + body(p.server, plotOf(p)).map(s -> dev.primordia.core.voyage.ship.CrewWork.fills(Berths.pips(s, dev.primordia.core.voyage.ship.CrewWork.Job.COOK))).orElse(0.0))));
                }
            }
        });
        // Ship goods (spice, job freight, relics) go in the hold or in pockets only: a chest aboard hands them back.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close e) -> {
            if (e.getEntity() instanceof ServerPlayer p && is(p.level())) handBack(p, e.getContainer());
        });
        NeoForge.EVENT_BUS.addListener((PlayerSetSpawnEvent e) -> {
            if (e.getSpawnLevel() == KEY) e.setCanceled(true);
        });
        // Sleeping inside passes the night outside too, unless someone is up and about there.
        NeoForge.EVENT_BUS.addListener((SleepFinishedTimeEvent e) -> {
            if (!(e.getLevel() instanceof ServerLevel l) || !is(l)) return;
            ServerLevel home = l.getServer().overworld();
            long day = home.getDayTime() % 24000;
            if (day > NIGHT && home.players().stream().allMatch(p -> p.isSleeping() || p.isSpectator())) home.setDayTime(home.getDayTime() - day + 24000);
        });
        NeoForge.EVENT_BUS.addListener((BlockEvent.PortalSpawnEvent e) -> {
            if (e.getLevel() instanceof Level l && is(l)) e.setCanceled(true);
        });
        // The shell stays whole even for a player in creative.
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> {
            if (!(e.getLevel() instanceof Level l) || !is(l)) return;
            if (isShell(e.getState()) || Boarding.hostile(Rooms.plotAt(e.getPos().getX(), e.getPos().getZ()))) e.setCanceled(true); // nothing is broken aboard a prize
            // Only whoever may furnish the ship breaks what is in its rooms (interiors brief R1).
            else if (e.getPlayer() instanceof ServerPlayer p && !furnishes(p, e.getPos())) e.setCanceled(true);
            else if (e.getPlayer() instanceof ServerPlayer p) note(p, e.getPos(), e.getState(), false);
        });
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (!(e.getLevel() instanceof Level l) || !is(l)) return;
            BlockPos at = e.getPos();
            if (Boarding.hostile(Rooms.plotAt(at.getX(), at.getZ()))) { // nothing is placed aboard a prize
                e.setCanceled(true);
                if (e.getEntity() instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.not_here");
                return;
            }
            if (l.getServer() != null && pieceAt(l.getServer(), at) == Rooms.Piece.FREE && !(e.getPlacedBlock().getBlock() instanceof TownHallBlock)) {
                if (!(e.getEntity() instanceof ServerPlayer p)) return;
                if (furnishes(p, at)) {
                    note(p, at, e.getPlacedBlock(), true);
                    return;
                }
                e.setCanceled(true);
                return;
            }
            e.setCanceled(true);
            if (e.getEntity() instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.not_here");
        });
        // What is placed in a ship's rooms opens only for whoever may furnish it: a guest opens no container.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !is(p.level())) return;
            BlockState st = p.level().getBlockState(e.getPos());
            if (Boarding.hostile(plotOf(p))) { // aboard a prize no item is used on anything: no eggs, frames, stands or blocks
                e.setUseItem(net.neoforged.neoforge.common.util.TriState.FALSE);
                if (e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) PrizeCrew.force(p, e.getPos());
                if (!isShell(st)) e.setCanceled(true);
                return;
            }
            if (isShell(st)) return; // the helm, seats and room pieces ask for themselves
            boolean store = p.level().getBlockEntity(e.getPos()) != null, holding = !e.getItemStack().isEmpty();
            if (!store && !holding) return; // a guest may still use a door or a button
            if (furnishes(p, e.getPos())) return;
            if (store) e.setCanceled(true);
            else e.setUseItem(net.neoforged.neoforge.common.util.TriState.FALSE); // places, pours and spawns nothing
        });
        // Nor buckets, frames, stands or carts: what isn't a block is guarded too.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem e) -> {
            var it = e.getItemStack().getItem();
            boolean pours = it instanceof net.minecraft.world.item.BucketItem || it instanceof net.minecraft.world.item.BoatItem || it instanceof net.minecraft.world.item.SpawnEggItem;
            if (!(e.getEntity() instanceof ServerPlayer p) || !is(p.level())) return;
            if (Boarding.hostile(plotOf(p)) && !(it.components().has(net.minecraft.core.component.DataComponents.FOOD))) e.setCanceled(true); // aboard a prize: eat, nothing else
            else if (pours && !furnishes(p, p.blockPosition())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) -> {
            if (e.getEntity() instanceof ServerPlayer p && guarded(p, e.getTarget())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific e) -> {
            if (e.getEntity() instanceof ServerPlayer p && guarded(p, e.getTarget())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.AttackEntityEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && guarded(p, e.getTarget())) e.setCanceled(true);
        });
    }

    /** Whether a thing aboard (a frame, a stand, a cart, not a creature) is kept from someone who may not furnish. */
    private static boolean guarded(ServerPlayer p, net.minecraft.world.entity.Entity target) {
        if (!is(p.level())) return false;
        if (target instanceof net.minecraft.world.entity.LivingEntity && !(target instanceof net.minecraft.world.entity.decoration.ArmorStand)) return false;
        return !furnishes(p, target.blockPosition());
    }

    static boolean isShell(BlockState s) {
        return PIECES.get().containsValue(s.getBlock());
    }

    /** The last few insides worked out, by the modules loaded and the design. The same design always has the same one while the modules are. */
    private static final ServerScoped<Map<String, Rooms.Shell>> shells = ServerScoped.of(() -> new java.util.LinkedHashMap<>(64, 0.75f, true) { // memory-only: worked out again
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Rooms.Shell> e) {
            return size() > 64;
        }
    });

    static Rooms.Shell shellOf(String design) {
        return shells.get().computeIfAbsent(dev.primordia.core.voyage.ship.Modules.version() + " " + design, k -> Rooms.of(ShipLayout.decode(design).orElseGet(() -> ShipLayout.empty("?"))));
    }

    /** The rooms of a plot as they stand. */
    static Rooms.Shell shellOf(MinecraftServer server, int plot) {
        String prize = Boarding.design(plot);
        if (prize != null) return shellOf(prize); // a boarding's: never in the saved plots
        Plot x = Voyage.Data.get(server).plots.get(plot);
        return shellOf(x == null ? "" : x.shape());
    }

    /** What a place in the world of rooms is, or null outside every room. */
    public static Rooms.Piece pieceAt(MinecraftServer server, BlockPos at) {
        int plot = Rooms.plotAt(at.getX(), at.getZ());
        if (plot == 0) return null;
        Rooms.Corner c = Rooms.corner(plot);
        return shellOf(server, plot).at(at.getX() - c.x(), at.getY() - c.y(), at.getZ() - c.z());
    }

    static BlockPos place(int plot, Rooms.Spot s) {
        Rooms.Corner c = Rooms.corner(plot);
        return new BlockPos(c.x() + s.x(), c.y() + s.y(), c.z() + s.z());
    }

    /** Opens the world of rooms as the server starts, before anyone can log in to it. */
    private static void open(MinecraftServer server) {
        if (server.getLevel(KEY) != null) return;
        var reg = server.registryAccess();
        var type = reg.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(ResourceKey.<DimensionType>create(Registries.DIMENSION_TYPE, NAME));
        var biome = reg.lookupOrThrow(Registries.BIOME).getOrThrow(ResourceKey.create(Registries.BIOME, NAME));
        Deep.openLevel(server, KEY, new LevelStem(type, new FlatLevelSource(new FlatLevelGeneratorSettings(Optional.empty(), biome, List.of()))));
    }

    public static boolean is(Level level) {
        return level != null && level.dimension() == KEY;
    }

    static ServerLevel level(MinecraftServer server) {
        return java.util.Objects.requireNonNull(server.getLevel(KEY), "The ships' insides aren't open");
    }

    private static void border(Player player) {
        if (player instanceof ServerPlayer p && is(p.level())) p.connection.send(new ClientboundInitializeBorderPacket(p.serverLevel().getWorldBorder()));
    }

    // ---- who is where -----------------------------------------------------------------------------------------

    /** The plot someone stands in, or 0 if they are not inside a ship. */
    public static int plotOf(Entity e) {
        return is(e.level()) ? Rooms.plotAt(e.getBlockX(), e.getBlockZ()) : 0;
    }

    /** Whether someone is inside this very ship. */
    static boolean within(Player p, ShipEntity ship) {
        int plot = plotOf(p);
        return plot > 0 && ShipTools.record(ship).map(ShipRecord::plot).orElse(0) == plot;
    }

    /** Whether anyone is inside the ship with this plot. */
    static boolean anyone(MinecraftServer server, int plot) {
        return plot > 0 && server.getPlayerList().getPlayers().stream().anyMatch(p -> plotOf(p) == plot);
    }

    /** Whether the ship round someone inside is in this world: then it has to stay open. */
    public static boolean shipIn(ServerLevel level) {
        if (Boarding.prizeIn(level)) return true; // a prize with its party inside it
        Voyage.Data d = null;
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            int n = plotOf(p);
            if (n == 0) continue;
            if (d == null) d = Voyage.Data.get(level.getServer());
            Plot x = d.plots.get(n);
            if (x != null && x.dim().equals(Voyage.dim(level)) && ship(d, n).isPresent()) return true;
        }
        return false;
    }

    /** The body of the ship round a plot, if it is out in the world and loaded. */
    static Optional<ShipEntity> shipAt(MinecraftServer server, int plot) {
        return ship(Voyage.Data.get(server), plot).flatMap(r -> Voyage.findBody(server, r));
    }

    /** The ship round a plot, if it is out in the world and whole. */
    static Optional<ShipRecord> record(MinecraftServer server, int plot) {
        return ship(Voyage.Data.get(server), plot);
    }

    private static Optional<ShipRecord> ship(Voyage.Data d, int plot) {
        return Optional.ofNullable(d.plots.get(plot)).flatMap(x -> d.ship(x.owner())).filter(r -> r.plot() == plot);
    }

    private static void seen(Voyage.Data d, int plot, UUID owner, ShipEntity ship) {
        Plot was = d.plots.get(plot), now = new Plot(owner, Voyage.dim(ship.level()), ship.blockPosition(), was == null ? "" : was.shape());
        if (now.equals(was)) return;
        d.plots.put(plot, now);
        d.setDirty();
    }

    // ---- in and out -------------------------------------------------------------------------------------------

    /** Someone uses a ship's door from outside, or the key in their seat: the picture goes dark and they are inside. */
    static void door(ServerPlayer p, ShipEntity ship) {
        Rides.through(p, refusal(p, ship), () -> {
            if (ship.isAlive()) enter(p, ship);
        });
    }

    /**
     * Whether a ship's bay door stands open as a doorway to walk through, or why it is shut ({@link dev.primordia.core.voyage.ShipDoor}).
     * Worked out from the ship as it is this tick and never saved: rooms that were not loaded when it took off can't keep a door open.
     */
    public static dev.primordia.core.voyage.ShipDoor.State doorState(ShipEntity ship) {
        boolean door = ship.isAlive() && ship.getClass() == ShipEntity.class && ship.owner() != null
                && ShipTools.record(ship).map(r -> !r.design().of(dev.primordia.core.voyage.ship.ModuleKind.BAY_DOOR).isEmpty()).orElse(false);
        return dev.primordia.core.voyage.ShipDoor.state(door, Deep.is(ship.level()), ship.docked() != 0, ship.work() != null, ship.crippled(),
                ship.onGround() && ship.landed(), ship.atRest(), ship.ramp(1));
    }

    /** The same for the ship whose rooms are in a plot; shut as in flight while that ship is nowhere to be found. */
    public static dev.primordia.core.voyage.ShipDoor.State doorState(MinecraftServer server, int plot) {
        return body(server, plot).map(Interiors::doorState).orElse(dev.primordia.core.voyage.ShipDoor.State.FLYING);
    }

    /** Why someone can't go inside a ship, as a message. */
    static Optional<String> refusal(ServerPlayer p, ShipEntity ship) {
        Optional<ShipRecord> rec = ShipTools.record(ship);
        return Voyage.strangerRefusal(p, ship).or(() -> rec.isEmpty() || rec.get().design().of(dev.primordia.core.voyage.ship.ModuleKind.BAY_DOOR).isEmpty()
                ? Optional.of("voyage.inside.no_door") : Optional.empty());
    }

    /** Takes a player inside a ship they may board, from the ground or from their seat. Whether they went. */
    public static boolean enter(ServerPlayer p, ShipEntity ship) {
        Optional<String> no = refusal(p, ship);
        Optional<ShipRecord> rec = ShipTools.record(ship);
        if (no.isPresent() || !p.isAlive() || p.isSleeping()) {
            no.ifPresent(key -> Notify.bar(p, Notify.Tone.DANGER, key));
            return false;
        }
        int plot = prepare(p.server, ship, rec.get());
        Lockers.handBack(p.server, rec.get().owner(), plot); // whoever left the team since gets their locker back
        Docking.forget(p);
        // On foot they go on looking the way they did. From a seat they stand up behind it, or come in by the door if it has no room.
        boolean seated = p.isPassenger();
        int seat = seated ? ship.seatOf(p) : 0;
        float yaw = p.getYRot() - ship.getYRot(), pitch = p.getXRot();
        Docking.stays(ship); // with nobody left out there its chunk goes, and a docked ship would be taken for gone
        if (seated) {
            ShipTools.release(p);
            p.stopRiding();
        }
        Jumps.forget(p);
        Rooms.Entry in = shellOf(p.server, plot).entry();
        if (in != null && !seated) to(p, plot, new Rooms.Entry(in.x(), in.y(), in.z(), yaw), pitch);
        else to(p, plot, risen(p, ship, plot, seat).orElse(in), 0);
        Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.in", rec.get().design().name());
        return true;
    }

    /** Where someone who gets up from a seat stands: a step behind it, turned to the rest of the ship. Empty where there is no room. */
    private static Optional<Rooms.Entry> risen(ServerPlayer p, ShipEntity ship, int plot, int seat) {
        Rooms.Posts posts = shellOf(p.server, plot).posts();
        Rooms.Entry at = seat == ship.stationSeat() ? posts.console() : seat == 0 || posts.beside().isEmpty() ? posts.helm() : posts.beside().get(Math.min(seat, posts.beside().size()) - 1);
        if (at == null) return Optional.empty();
        double yaw = Math.toRadians(at.yaw());
        Rooms.Entry e = new Rooms.Entry(at.x() + Math.sin(yaw), Math.floor(at.y()), at.z() - Math.cos(yaw), at.yaw() + 180);
        Rooms.Corner c = Rooms.corner(plot);
        net.minecraft.world.phys.AABB body = p.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(c.x() + e.x(), c.y() + e.y(), c.z() + e.z());
        return level(p.server).noCollision(p, body) ? Optional.of(e) : Optional.empty();
    }

    /** Gives a ship its plot if it has none yet, with nothing drawn in it. Returns the ship's record as it is now. */
    static ShipRecord plotted(MinecraftServer server, ShipRecord r) {
        Voyage.Data d = Voyage.Data.get(server);
        if (r.plot() == 0) d.putShip(r = r.withPlot(d.lastPlot = dev.primordia.core.voyage.fight.BoardRules.nextShipPlot(d.lastPlot))); // never a boarding's plot
        return r;
    }

    /** Every chunk the rooms of a design lie in, in this plot. */
    static List<ChunkPos> chunksOf(int plot, ShipLayout design) {
        return shellOf(design.encode()).pieces().keySet().stream().map(s -> new ChunkPos(place(plot, s))).distinct().toList();
    }

    /**
     * Takes someone who walked in through the open doorway ({@link Doorways}) to where that put them in the rooms, which are
     * drawn already. All that going in by the door does is done, but they are not stopped and not told.
     */
    static void stepIn(ServerPlayer p, ShipEntity ship, int plot, double[] to, float yaw) {
        ShipTools.record(ship).ifPresent(r -> Lockers.handBack(p.server, r.owner(), plot));
        Docking.forget(p);
        Jumps.forget(p);
        p.teleportTo(level(p.server), to[0], to[1], to[2], net.minecraft.util.Mth.wrapDegrees(yaw), p.getXRot());
        p.resetFallDistance();
        Rides.tell(p, ship);
    }

    /** Takes someone who walked through an open hatch to where that put them. */
    static void walkTo(ServerPlayer p, ServerLevel level, double[] to, float yaw) {
        p.teleportTo(level, to[0], to[1], to[2], net.minecraft.util.Mth.wrapDegrees(yaw), p.getXRot());
        p.resetFallDistance();
    }

    /** The doorway of a plot's hatch, or null if its rooms have none. */
    static dev.primordia.core.voyage.ShipDoor.Frame hatchFrame(MinecraftServer server, int plot) {
        return frame(plot, shellOf(server, plot).hatch());
    }

    /** The doorway of a plot's bay door, or null if its rooms have none. */
    static dev.primordia.core.voyage.ShipDoor.Frame doorFrame(MinecraftServer server, int plot) {
        return frame(plot, shellOf(server, plot).entry());
    }

    private static dev.primordia.core.voyage.ShipDoor.Frame frame(int plot, Rooms.Entry in) {
        if (in == null) return null;
        Rooms.Corner c = Rooms.corner(plot);
        return dev.primordia.core.voyage.ShipDoor.inWall(c.x() + in.x(), c.y() + in.y(), c.z() + in.z(), in.yaw());
    }

    /** Every chunk the rooms of a plot lie in. */
    static List<ChunkPos> chunksOf(MinecraftServer server, int plot) {
        return shellOf(server, plot).pieces().keySet().stream().map(s -> new ChunkPos(place(plot, s))).distinct().toList();
    }

    /** Takes someone who walked out through the open doorway to where that put them by the ship. */
    static void stepOut(ServerPlayer p, ShipEntity ship, double[] to, float yaw) {
        waiting.get().remove(p.getUUID());
        p.teleportTo((ServerLevel) ship.level(), to[0], to[1], to[2], net.minecraft.util.Mth.wrapDegrees(yaw), p.getXRot());
        p.resetFallDistance();
    }

    /** Gives a ship its plot if it has none yet and draws its rooms as they should be. Returns the plot. */
    static int prepare(MinecraftServer server, ShipEntity ship, ShipRecord r) {
        Voyage.Data d = Voyage.Data.get(server);
        r = plotted(server, r);
        seen(d, r.plot(), r.owner(), ship);
        draw(server, r.plot(), r.design());
        return r.plot();
    }

    private static void toDoor(ServerPlayer p, int plot) {
        to(p, plot, shellOf(p.server, plot).entry(), 0);
    }

    public static void toHatchForTests(ServerPlayer p, int plot) {
        toHatch(p, plot);
    }

    /** Puts someone in the collar room of a ship, inside its hatch, or by its door if it has none (any more). */
    static void toHatch(ServerPlayer p, int plot) {
        Rooms.Shell shell = shellOf(p.server, plot);
        to(p, plot, shell.hatch() == null ? shell.entry() : shell.hatch(), 0);
    }

    /** Where the crew of the ship with this plot is seen in its rooms, and the corner those are counted from. */
    static Rooms.Posts posts(MinecraftServer server, int plot) {
        return shellOf(server, plot).posts();
    }

    /** The body of the ship with this plot, if it is out in the world, whole and loaded. */
    static Optional<ShipEntity> body(MinecraftServer server, int plot) {
        return ship(Voyage.Data.get(server), plot).flatMap(r -> Voyage.findBody(server, r));
    }

    /** Whether the ship with this plot is out in the world and whole. */
    static boolean whole(MinecraftServer server, int plot) {
        return ship(Voyage.Data.get(server), plot).isPresent();
    }

    /** Whether a design has a docking collar that can be walked to. */
    static boolean hasHatch(ShipLayout design) {
        return shellOf(design.encode()).hatch() != null;
    }

    private static void to(ServerPlayer p, int plot, Rooms.Entry e, float pitch) {
        if (e == null) return;
        Rooms.Corner c = Rooms.corner(plot);
        p.teleportTo(level(p.server), c.x() + e.x(), c.y() + e.y(), c.z() + e.z(), net.minecraft.util.Mth.wrapDegrees(e.yaw()), pitch);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    // ---- the rooms --------------------------------------------------------------------------------------------

    /** Setting a block of the shell tells no neighbour: nothing of a player's falls off a wall that is only being mended. */
    static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    /** A block of the shell as it looks at its place: which way it faces, and as the room's maker fits it out. */
    private static BlockState dressed(BlockState as, Rooms.Shell now, Rooms.Spot s) {
        Inside.Look look = now.looks().get(s);
        if (look != null) {
            as = as.trySetValue(STYLE, look.style()).trySetValue(OTHER, look.other()).trySetValue(WindowBlock.PANE, look.pane());
            as = as.trySetValue(WallBlock.DETAIL, look.detail()).trySetValue(PanelBlock.FACING, side(look.facing()));
            if (as.getBlock() instanceof DeckBlock && DeckBlock.DETAIL.getPossibleValues().contains(look.detail())) as = as.setValue(DeckBlock.DETAIL, look.detail());
            as = as.trySetValue(DeckBlock.ZONE, look.zone());
        }
        if (GrowBeds.half(now, s).orElse(null) instanceof GrowBeds.Half half) as = as.trySetValue(Beds.HALF, half);
        // A hold's bay looks the same from every side, whatever a module's file says of it: that must never keep anyone out.
        return now.facing().get(s) instanceof dev.primordia.core.voyage.ship.Side side ? as.trySetValue(PanelBlock.FACING, side(side)) : as;
    }

    private static net.minecraft.core.Direction side(dev.primordia.core.voyage.ship.Side s) {
        return net.minecraft.core.Direction.getNearest(s.x, 0, s.z);
    }

    /**
     * Draws a plot's rooms as the design has them, mending what is missing. Blocks of players are left alone where there is
     * still room for them. A refit takes those along ({@link Furniture}); what an update of the game left without a
     * room ends up by the door, with what it held.
     */
    private static void draw(MinecraftServer server, int plot, ShipLayout design) {
        ServerLevel level = level(server);
        Voyage.Data d = Voyage.Data.get(server);
        Plot x = d.plots.get(plot);
        String code = design.encode();
        boolean first = drawn.get().add(plot);
        Rooms.Shell was = shellOf(x.shape()), now = shellOf(code);
        if (now.none()) return;
        List<ItemStack> loose = new ArrayList<>();
        // A refit: what the players put in the rooms goes along with them, or in a crate.
        Furniture.Taken taken = null;
        if (!x.shape().isEmpty() && !x.shape().equals(code) && !was.none()) {
            for (int i = 0; i < 5 && !look(level, chunks(server, plot)); i++) LOG.warn("Waiting for what stands in the rooms of ship {}", plot);
            taken = Furniture.take(level, plot, ShipLayout.decode(x.shape()).orElse(design), design, was, now, d.rooms(plot));
        }
        // New, from when every ship had the same one room, or drawn by an older version, whose parts may have had larger rooms:
        // whatever is there is taken up, for nobody could reach it.
        if (x.shape().isEmpty() || first) {
            Rooms.Corner c = Rooms.corner(plot), low = Rooms.low(plot);
            for (BlockPos at : BlockPos.betweenClosed(low.x(), low.y(), low.z(), low.x() + Rooms.WIDE - 1, low.y() + Rooms.HIGH - 1, low.z() + Rooms.LONG - 1))
                if (!level.getBlockState(at).isAir() && now.at(at.getX() - c.x(), at.getY() - c.y(), at.getZ() - c.z()) == null) clear(level, at, loose);
        }
        for (Rooms.Spot s : was.pieces().keySet()) if (now.at(s.x(), s.y(), s.z()) == null) clear(level, place(plot, s), loose);
        Furniture.Taken refit = taken;
        if (taken == null) Beds.rehouse(level, plot, now);
        now.pieces().forEach((s, piece) -> {
            BlockPos at = place(plot, s);
            BlockState there = level.getBlockState(at);
            Block want = PIECES.get().get(piece);
            if (want == null) {
                if (isShell(there)) clear(level, at, loose);
            } else {
                BlockState as = want.defaultBlockState();
                as = dressed(as, now, s);
                if (refit == null && there.is(want)) as = as.trySetValue(LampBlock.LAMPS, there.getOptionalValue(LampBlock.LAMPS).orElse(Lamps.ROOM)); // mending leaves the lamps as they were set
                if (there != as) {
                    if (!there.is(want)) pack(level, at, loose); // a table that is only turned keeps what lies on it
                    level.setBlock(at, as, QUIET);
                }
                if (as.hasBlockEntity()) level.getBlockEntity(at); // one from before it had a screen gets it now
            }
        });
        if (taken != null) loose.addAll(Furniture.put(level, plot, design, now, taken, d.rooms(plot)));
        if (taken != null) taken.lamps.forEach((s, set) -> {
            Rooms.Spot lamp = Lamps.over(s.x(), Math.floorDiv(s.y(), Rooms.UP) * Rooms.UP, s.z());
            BlockPos at = place(plot, lamp);
            if (now.at(lamp.x(), lamp.y(), lamp.z()) == Rooms.Piece.LIGHT) level.setBlock(at, level.getBlockState(at).trySetValue(LampBlock.LAMPS, set), QUIET);
        });
        Rooms.Corner c = Rooms.corner(plot);
        for (ItemStack i : loose) level.addFreshEntity(new ItemEntity(level, c.x() + now.entry().x(), c.y() + now.entry().y() + 0.3, c.z() + now.entry().z(), i, 0, 0, 0));
        if (!x.shape().equals(code)) {
            d.plots.put(plot, new Plot(x.owner(), x.dim(), x.pos(), code));
            d.setDirty();
        }
        // Rooms lie across chunks that are saved apart, some of them only every ten seconds. After a move all go to disk at once and
        // are waited for, so that a crash can't leave a thing in two places or in none. The design goes first: things left where the
        // old one had them are then brought to the door.
        if (taken != null && taken.anything()) {
            server.overworld().getDataStorage().save();
            level.save(null, true, false);
        }
    }

    /** The design a plot's rooms stand as. */
    static ShipLayout design(MinecraftServer server, int plot) {
        Plot x = Voyage.Data.get(server).plots.get(plot);
        return (x == null ? Optional.<ShipLayout>empty() : ShipLayout.decode(x.shape())).orElseGet(() -> ShipLayout.empty("?"));
    }

    private static void clear(ServerLevel level, BlockPos at, List<ItemStack> loose) {
        pack(level, at, loose);
        level.setBlock(at, Blocks.AIR.defaultBlockState(), QUIET);
    }

    /** Takes up a player's block as items, with what it holds. */
    static void pack(ServerLevel level, BlockPos at, List<ItemStack> into) {
        BlockState there = level.getBlockState(at);
        BlockEntity be = level.getBlockEntity(at);
        if (be instanceof Tops.TopEntity top) add(into, top.take()); // a table is the ship's, what lies on it is not
        if (there.isAir() || isShell(there)) return;
        if (be instanceof Crates.CrateEntity crate) {
            Furniture.Pack k = crate.pack();
            crate.take();
            if (k != null) into.addAll(Furniture.spill(level, at, k));
            return;
        }
        if (be != null) empty(be, into);
        // Nobody broke it, so it is not in pieces: glass is glass, and an ender chest is one.
        ItemStack gently = new ItemStack(net.minecraft.world.item.Items.NETHERITE_PICKAXE);
        gently.enchant(level.registryAccess().holderOrThrow(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH), 1);
        into.addAll(Block.getDrops(there, level, at, be, null, gently));
    }

    /** Takes everything out of a block that holds things. */
    private static void empty(BlockEntity be, List<ItemStack> into) {
        if (be instanceof net.minecraft.world.level.block.entity.LecternBlockEntity l) {
            add(into, l.getBook());
            l.setBook(ItemStack.EMPTY);
        } else if (be instanceof net.minecraft.world.level.block.entity.CampfireBlockEntity f) {
            for (ItemStack i : f.getItems()) add(into, i.copy());
            f.clearContent();
        } else if (be instanceof Container c) for (int i = 0; i < c.getContainerSize(); i++) add(into, c.removeItemNoUpdate(i));
        else {
            var items = be.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, be.getBlockPos(), null);
            if (items != null) for (int i = 0; i < items.getSlots(); i++) add(into, items.extractItem(i, Integer.MAX_VALUE, false));
        }
        be.setChanged();
    }

    private static void add(List<ItemStack> into, ItemStack s) {
        if (!s.isEmpty()) into.add(s);
    }

    /** Every chunk a plot's rooms lie in, loaded. */
    private static List<LevelChunk> chunks(MinecraftServer server, int plot) {
        return shellOf(server, plot).pieces().keySet().stream().map(s -> new ChunkPos(place(plot, s))).distinct().map(c -> level(server).getChunk(c.x, c.z)).toList();
    }

    /** Why a ship can't be scrapped yet for what is inside it, as a message key, if it can't: a block, a creature or a thing. */
    static Optional<String> leftInside(MinecraftServer server, int plot) {
        if (plot == 0) return Optional.empty();
        if (anyone(server, plot)) return Optional.of("voyage.inside.someone");
        if (Voyage.Data.get(server).rooms(plot).lockersHoldAnything()) return Optional.of("voyage.inside.lockers_full");
        if (laid(server, plot)) return Optional.of("voyage.inside.not_empty");
        if (!drawn.get().contains(plot) && beyond(server, plot)) return Optional.of("voyage.inside.not_empty"); // going in brings it to the door
        return left(server, plot, free(server, plot), "voyage.inside.not_empty");
    }

    /** Whether something lies on a table or a counter, or grows in a bed, one from before an update too. */
    private static boolean laid(MinecraftServer server, int plot) {
        return shellOf(server, plot).pieces().entrySet().stream().filter(e -> e.getValue() == Rooms.Piece.FREE || e.getValue() == Rooms.Piece.TABLE || e.getValue() == Rooms.Piece.COUNTER || e.getValue() == Rooms.Piece.PLANTER)
                .anyMatch(e -> level(server).getBlockEntity(place(plot, e.getKey())) instanceof Tops.TopEntity top && !top.item().isEmpty());
    }

    /** Whether a player's block stands where a ship's rooms no longer are, as after an update that gave its parts smaller ones. */
    private static boolean beyond(MinecraftServer server, int plot) {
        ServerLevel level = level(server);
        Rooms.Shell now = shellOf(server, plot);
        Rooms.Corner c = Rooms.corner(plot), low = Rooms.low(plot);
        for (BlockPos at : BlockPos.betweenClosed(low.x(), low.y(), low.z(), low.x() + Rooms.WIDE - 1, low.y() + Rooms.HIGH - 1, low.z() + Rooms.LONG - 1)) {
            BlockState there = level.getBlockState(at);
            if (!there.isAir() && !isShell(there) && now.at(at.getX() - c.x(), at.getY() - c.y(), at.getZ() - c.z()) == null) return true;
        }
        return false;
    }

    /** Whether someone with their feet here is in a room: in the open, on a stair, or on or beside a bench, a table or a desk in it, but not in a wall. */
    static boolean inRoom(MinecraftServer server, Vec3 feet) {
        BlockPos on = BlockPos.containing(feet.x, feet.y + 0.1, feet.z);
        Rooms.Piece at = pieceAt(server, on);
        if (at == null || at.open() || at == Rooms.Piece.STEP) return at != null;
        Vec3 in = feet.subtract(on.getX(), on.getY() - 0.02, on.getZ());
        return level(server).getBlockState(on).getCollisionShape(level(server), on).toAabbs().stream().noneMatch(b -> b.contains(in));
    }

    public static AABB forTestsBounds(int plot) {
        return bounds(plot);
    }

    public static boolean forTestsCrated(MinecraftServer server, int plot, ShipLayout to) {
        return crated(server, plot, to);
    }

    public static Optional<String> forTestsLeftInside(MinecraftServer server, int plot) {
        return leftInside(server, plot);
    }

    /** Whether a refit would pack something of a player's in a crate: its room goes, or something else takes its place there. */
    static boolean crated(MinecraftServer server, int plot, ShipLayout to) {
        if (plot == 0) return false;
        ShipLayout from = design(server, plot);
        Rooms.Shell was = shellOf(server, plot), now = shellOf(to.encode());
        RoomStore kept = Voyage.Data.get(server).rooms.get(plot);
        if (kept != null && kept.larder().stream().anyMatch(st -> !st.isEmpty()) && !now.pieces().containsValue(Rooms.Piece.LARDER)) return true;
        Map<ShipLayout.Placed, ShipLayout.Placed> moves = Moves.of(from, to);
        var owners = Moves.owners(from, was, moves);
        ServerLevel level = level(server);
        for (Rooms.Spot s : free(server, plot)) {
            ShipLayout.Placed p = owners.get(s), at = p == null ? null : moves.get(p);
            Rooms.Spot next = at == null ? null : at.equals(p) || Moves.stays(p, at) ? s : Moves.placed(at, Moves.local(p, s));
            if (next != null && now.at(next.x(), next.y(), next.z()) == Rooms.Piece.FREE) continue;
            BlockState there = level.getBlockState(place(plot, s));
            if (!there.isAir() && !isShell(there)) return true;
        }
        return false;
    }

    public static List<BlockPos> forTestsFree(MinecraftServer server, int plot) {
        return free(server, plot).stream().map(s -> place(plot, s)).toList();
    }

    /** Where players may have put something in a plot. */
    static List<Rooms.Spot> free(MinecraftServer server, int plot) {
        return shellOf(server, plot).pieces().entrySet().stream().filter(e -> e.getValue() == Rooms.Piece.FREE).map(Map.Entry::getKey).toList();
    }

    /** Loads a ship's inside for a moment, so that the Shipyard needn't ask its builder to wait. */
    static void ready(MinecraftServer server, int plot) {
        if (plot > 0) for (LevelChunk c : chunks(server, plot)) Jumps.hold(level(server), c.getPos().getMiddleBlockPosition(Rooms.FLOOR));
    }

    /** The longest the server waits for the things in a ship's rooms to come back from disk. It takes a few milliseconds. */
    private static final long LOOK_NANOS = 1_000_000_000L;

    /**
     * Brings back the things in these chunks now, the way the game does as it saves. Rooms nobody is in are unloaded soon
     * after the Shipyard opens, so asking its builder to try again only had them back at the same refusal.
     *
     * @return whether everything is there
     */
    private static boolean look(ServerLevel level, List<LevelChunk> chunks) {
        java.util.function.BooleanSupplier there = () -> chunks.stream().allMatch(c -> level.areEntitiesLoaded(c.getPos().toLong()));
        if (there.getAsBoolean()) return true;
        for (LevelChunk c : chunks) Jumps.hold(level, c.getPos().getMiddleBlockPosition(Rooms.FLOOR));
        long until = System.nanoTime() + LOOK_NANOS;
        do {
            while (level.getChunkSource().pollTask()) if (System.nanoTime() > until) break;
            level.entityManager.permanentStorage.flush(false);
            level.entityManager.tick();
        } while (!there.getAsBoolean() && System.nanoTime() < until);
        return there.getAsBoolean();
    }

    /** Whether anything of a player's is in these places of a plot, as the message that says so. */
    private static Optional<String> left(MinecraftServer server, int plot, List<Rooms.Spot> places, String found) {
        if (places.isEmpty()) return Optional.empty();
        ServerLevel level = level(server);
        Set<BlockPos> set = new HashSet<>();
        for (Rooms.Spot s : places) set.add(place(plot, s));
        List<LevelChunk> chunks = chunks(server, plot);
        for (BlockPos at : set) if (!level.getBlockState(at).isAir() && !isShell(level.getBlockState(at))) return Optional.of(found);
        // Things that aren't blocks come back from disk a moment after the ground does.
        if (!look(level, chunks)) {
            LOG.warn("What is in the rooms of plot {} can't be read from disk yet", plot);
            return Optional.of("voyage.inside.looking");
        }
        return level.getEntities((Entity) null, bounds(plot), e -> !(e instanceof Player) && !(e instanceof Perch) && !mate(e) && set.contains(e.blockPosition())).isEmpty() ? Optional.empty() : Optional.of(found);
    }

    // ---- out --------------------------------------------------------------------------------------------------

    /**
     * Takes someone out by the door ({@link ShipEntity#out}). High in the air the door stays shut and says so. A ship that isn't loaded is
     * waited for a few seconds, and if it can't be found they come out at its owner's pad.
     *
     * @param home whether they asked to go to the pad whatever the ship does
     */
    public static boolean leave(ServerPlayer p, boolean home) {
        int plot = plotOf(p);
        if (plot == 0) {
            waiting.get().remove(p.getUUID());
            return false;
        }
        Voyage.Data d = Voyage.Data.get(p.server);
        Optional<ShipRecord> r = ship(d, plot);
        if (home || r.isEmpty()) return toPad(p, d.plots.get(plot), home ? "voyage.inside.to_pad" : "voyage.inside.ship_gone");
        Optional<ShipEntity> body = Voyage.findBody(p.server, r.get());
        if (body.isEmpty()) {
            int now = p.server.getTickCount();
            Integer until = waiting.get().putIfAbsent(p.getUUID(), now + WAIT);
            if (until == null) Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.waiting");
            else if (now >= until) return toPad(p, d.plots.get(plot), "voyage.inside.not_found");
            keep(p.server, d.plots.get(plot));
            return false;
        }
        waiting.get().remove(p.getUUID());
        ShipEntity ship = body.get();
        ServerLevel out = (ServerLevel) ship.level();
        Optional<Vec3> at = ship.out(p);
        if (at.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.in_air");
            return false;
        }
        p.teleportTo(out, at.get().x, at.get().y, at.get().z, net.minecraft.util.Mth.wrapDegrees(p.getYRot() + ship.getYRot()), p.getXRot());
        p.resetFallDistance();
        return true;
    }

    /** Why nobody can sit down in a seat of the ship from inside, as a message: this seat, or any free one with -1. */
    private static Optional<String> noSeat(ShipEntity ship, int seat) {
        boolean taken = ship.getPassengers().size() + Jumps.expected(ship) + ship.guests() >= ship.stats().seats()
                || seat >= 0 && ship.getPassengers().stream().anyMatch(e -> ship.seatOf(e) == seat);
        return taken || ship.work() != null ? Optional.of(seat < 0 ? "voyage.inside.no_seat" : "voyage.inside.seat_taken") : Optional.empty();
    }

    /** Takes someone from inside to a seat of the ship: this one, or any free one with -1. */
    private static boolean toSeat(ServerPlayer p, ShipEntity ship, int seat) {
        Optional<String> no = noSeat(ship, seat);
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, no.get());
            return false;
        }
        ServerLevel out = (ServerLevel) ship.level();
        Jumps.hold(out, ship.blockPosition());
        p.teleportTo(out, ship.getX(), ship.getY() + 0.5, ship.getZ(), ship.getYRot(), 0);
        p.resetFallDistance();
        // Should the ship go in the moment before they sit down, they float.
        if (!Deep.is(out) && !ship.onGround()) p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, false, false));
        Jumps.seatSoon(p, ship.getUUID(), out, seat);
        return true;
    }

    /** Puts someone at the pad of the ship's owner, or home if there is none. */
    private static boolean toPad(ServerPlayer p, Plot plot, String why) {
        waiting.get().remove(p.getUUID());
        Optional<Voyage.Site> pad = plot == null ? Optional.empty()
                : RivalCities.townOf(p.server, plot.owner()).flatMap(t -> Voyage.Data.get(p.server).pad(t.id()));
        ServerLevel to = pad.map(s -> Jumps.level(p.server, s.dim())).orElse(null);
        if (to == null) Planets.sendHome(p);
        else p.teleportTo(to, pad.get().pos().getX() + 1.5, pad.get().pos().getY() + 1, pad.get().pos().getZ() + 0.5, p.getYRot(), 0);
        p.resetFallDistance();
        Notify.bar(p, Notify.Tone.NOTE, why);
        return true;
    }

    /** Keeps the place a ship was last seen loaded for a while, so that it goes on being there. */
    private static void keep(MinecraftServer server, Plot plot) {
        ServerLevel at = plot == null ? null : Jumps.level(server, plot.dim());
        if (at != null) Jumps.hold(at, plot.pos());
    }

    /** Once a second for each player inside a ship: the ship stays loaded, and nobody is left without one or outside the walls. */
    private static void second(ServerPlayer p) {
        int plot = plotOf(p);
        if (!is(p.level()) || !p.isAlive()) return;
        if (dev.primordia.core.voyage.fight.BoardRules.hostilePlot(plot)) {
            Boarding.inside(p, plot); // a prize's rooms: none of a player's ship's rules
            return;
        }
        Voyage.Data d = Voyage.Data.get(p.server);
        Optional<ShipRecord> r = ship(d, plot);
        if (r.isEmpty()) {
            if (!p.isSpectator()) toPad(p, d.plots.get(plot), "voyage.inside.ship_gone");
            return;
        }
        UUID owner = r.get().owner();
        Voyage.findBody(p.server, r.get()).ifPresent(s -> {
            seen(d, plot, owner, s);
            Where now = where(s);
            if (!now.equals(told.get().put(p.getUUID(), now))) Notify.bar(p, Notify.Tone.NOTE, now.key(), now.place());
        });
        keep(p.server, d.plots.get(plot));
        // The ship was refitted round them, or they were inside as the server last stopped and an update has new pieces.
        if (!d.plots.get(plot).shape().equals(r.get().design().encode()) || !drawn.get().contains(plot)) draw(p.server, plot, r.get().design());
        if (!p.isSpectator() && !(p.getVehicle() instanceof Perch) && !inRoom(p.server, p.position()) && !Doorways.inDoorway(p)) toDoor(p, plot);
        if (!p.isSpectator() && r.get().stats().has(dev.primordia.core.voyage.ship.RoomKind.WORKSHOP) && atBench(p, plot))
            Voyage.findBody(p.server, r.get()).ifPresent(Interiors::workshop);
        Labs.second(p, plot, r.get().stats().has(dev.primordia.core.voyage.ship.RoomKind.LAB));
        if (r.get().stats().has(dev.primordia.core.voyage.ship.RoomKind.SICK_BAY))
            Voyage.findBody(p.server, r.get()).ifPresent(s -> {
                SickBays.tend(s, p);
                // Creatures in the rooms mend too: once a second for the plot, whoever of its players comes first.
                if (SickBays.firstThisSecond(p.server, plot))
                    for (net.minecraft.world.entity.LivingEntity c : p.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, bounds(plot),
                            c -> !(c instanceof Player) && !mate(c) && !(c instanceof net.minecraft.world.entity.monster.Enemy) && !(c instanceof net.minecraft.world.entity.decoration.ArmorStand)))
                        SickBays.tend(s, c);
            });
        sweep(p.serverLevel(), plot);
    }

    /** Brings things that a refit left in a wall, or outside every room, to the door. Blocks were moved as the rooms were drawn. */
    private static void sweep(ServerLevel level, int plot) {
        Rooms.Entry e = shellOf(level.getServer(), plot).entry();
        if (e == null) return;
        Rooms.Corner c = Rooms.corner(plot);
        for (int pass = 0; pass < 2; pass++) // what hangs on a wall comes off it first, and is then brought along
            for (Entity x : level.getEntities((Entity) null, bounds(plot), x -> !(x instanceof Player) && !(x instanceof Perch) && !mate(x) && !x.isPassenger())) {
                Rooms.Piece at = pieceAt(level.getServer(), x.blockPosition());
                if (at != null && at.open() || at == Rooms.Piece.STEP) continue;
                if (x instanceof net.minecraft.world.entity.decoration.HangingEntity h) {
                    h.dropItem(null);
                    h.discard();
                } else x.teleportTo(c.x() + e.x(), c.y() + e.y(), c.z() + e.z());
            }
    }

    /** Whether this is the likeness of a creature that crews the ship: nothing that is left or kept in the rooms. */
    static boolean mate(Entity e) {
        return e instanceof dev.primordia.neoforge.entity.CreatureEntity c && c.aboard() != null;
    }

    /** Everywhere a plot's rooms can be. */
    static AABB bounds(int plot) {
        Rooms.Corner c = Rooms.low(plot);
        return new AABB(c.x(), c.y(), c.z(), c.x() + Rooms.WIDE, c.y() + Rooms.HIGH, c.z() + Rooms.LONG);
    }

    // ---- boarding (B2) ----------------------------------------------------------------------------------------

    /** Draws a boarding's rooms in its hostile plot from the prize's design. Nothing of it goes in the saved plots. */
    static void drawHostile(MinecraftServer server, int plot, ShipLayout design) {
        ServerLevel level = level(server);
        clearPlot(server, plot);
        Rooms.Shell now = shellOf(design.encode());
        now.pieces().forEach((s, piece) -> {
            Block want = PIECES.get().get(piece);
            if (want == null) return;
            BlockState as = want.defaultBlockState();
            as = dressed(as, now, s);
            level.setBlock(place(plot, s), as, QUIET);
        });
    }

    /** Clears a plot to nothing, and takes away all but players in it. Only ever a boarding's. */
    static void clearPlot(MinecraftServer server, int plot) {
        if (!dev.primordia.core.voyage.fight.BoardRules.hostilePlot(plot) || Voyage.Data.get(server).plots.containsKey(plot))
            throw new IllegalArgumentException("Only a boarding's plot is cleared, never a ship's: " + plot);
        ServerLevel level = level(server);
        Rooms.Corner c = Rooms.low(plot);
        for (int cx = c.x() >> 4; cx <= (c.x() + Rooms.WIDE - 1) >> 4; cx++)
            for (int cz = c.z() >> 4; cz <= (c.z() + Rooms.LONG - 1) >> 4; cz++) {
                LevelChunk chunk = level.getChunk(cx, cz);
                boolean empty = true;
                for (int y = c.y(); y < c.y() + Rooms.HIGH && empty; y += 16) empty = chunk.getSection(chunk.getSectionIndex(y)).hasOnlyAir();
                if (empty) continue; // nothing drawn here: skip it
                int x0 = Math.max(c.x(), cx << 4), x1 = Math.min(c.x() + Rooms.WIDE - 1, (cx << 4) + 15);
                int z0 = Math.max(c.z(), cz << 4), z1 = Math.min(c.z() + Rooms.LONG - 1, (cz << 4) + 15);
                for (BlockPos at : BlockPos.betweenClosed(x0, c.y(), z0, x1, c.y() + Rooms.HIGH - 1, z1))
                    if (!level.getBlockState(at).isAir()) level.setBlock(at, Blocks.AIR.defaultBlockState(), QUIET);
            }
        for (Entity e : level.getEntities((Entity) null, bounds(plot), e -> !(e instanceof Player)
                && !(e instanceof dev.primordia.neoforge.entity.CreatureEntity owned && owned.getOwnerUUID() != null))) e.discard(); // a companion is never cleared away
    }

    /**
     * As the server starts: clears every boarding plot that a stop it didn't live through left drawn, so no walkable
     * prize outlasts its boarding. Only plots whose region file is on disk are looked at.
     */
    static void clearLeftBoardings(MinecraftServer server) {
        clearLeftBoardings(server, false);
    }

    /** As above; with {@code always}, every boarding plot not in use, whether a region file is there or not (tests). */
    public static void clearLeftBoardings(MinecraftServer server, boolean always) {
        java.nio.file.Path root = net.minecraft.world.level.dimension.DimensionType.getStorageFolder(KEY, server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT));
        for (int slot = 0; slot < 64; slot++) {
            int plot = dev.primordia.core.voyage.fight.BoardRules.plot(slot);
            Rooms.Corner c = Rooms.low(plot);
            boolean there = false;
            for (int rx = c.x() >> 9; rx <= (c.x() + Rooms.WIDE - 1) >> 9 && !there; rx++)
                for (int rz = c.z() >> 9; rz <= (c.z() + Rooms.LONG - 1) >> 9 && !there; rz++)
                    there = java.nio.file.Files.exists(root.resolve("region").resolve("r." + rx + "." + rz + ".mca"));
            if ((there || always) && !Boarding.hostile(plot) && !Voyage.Data.get(server).plots.containsKey(plot)) clearPlot(server, plot);
        }
    }

    /** Puts a boarder in a prize's rooms, by its way in. */
    static void toHostile(ServerPlayer p, int plot) {
        toDoor(p, plot);
    }

    /** Draws a design's rooms in a boarding plot with no boarding, as a stop the server didn't live through leaves them. */
    public static void forTestsDrawLeft(MinecraftServer server, int plot, ShipLayout design) {
        drawHostile(server, plot, design);
    }

    /** Whether any block stands in a plot, for tests. */
    public static boolean forTestsAnyBlock(MinecraftServer server, int plot) {
        ServerLevel level = level(server);
        Rooms.Corner c = Rooms.low(plot);
        for (BlockPos at : BlockPos.betweenClosed(c.x(), c.y(), c.z(), c.x() + Rooms.WIDE - 1, c.y() + Rooms.HIGH - 1, c.z() + Rooms.LONG - 1))
            if (!level.getBlockState(at).isAir()) return true;
        return false;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** A plot's room round a player who need not have a ship. Spectators may stay. */
    public static void forTestsRoom(ServerPlayer p, int plot, ShipLayout design) {
        Voyage.Data.get(p.server).plots.put(plot, new Plot(p.getUUID(), "minecraft:overworld", BlockPos.ZERO, ""));
        draw(p.server, plot, design);
        p.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
        toDoor(p, plot);
    }

    /** Draws a plot as another design has it, as a refit does. */
    public static void forTestsRedraw(MinecraftServer server, int plot, ShipLayout design) {
        draw(server, plot, design);
    }

    /** Whether someone standing here is left alone, and not brought to the door. */
    public static boolean forTestsInRoom(MinecraftServer server, Vec3 feet) {
        return inRoom(server, feet);
    }

    /** As the server starts again: no plot has been drawn yet. */
    public static void forTestsRestarted(int plot) {
        drawn.get().remove(plot);
    }

    public static boolean forTestsSaved(MinecraftServer server) {
        Voyage.Data d = Voyage.Data.get(server), back = Voyage.Data.load(d.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        return !d.plots.isEmpty() && back.plots.equals(d.plots) && back.lastPlot == d.lastPlot;
    }

    public static void forTestsSecond(ServerPlayer p) {
        second(p);
    }

    /** Gives up waiting for a ship at the door now. */
    public static void forTestsWaited(ServerPlayer p) {
        waiting.get().replaceAll((id, t) -> id.equals(p.getUUID()) ? 0 : t);
        leave(p, false);
    }

    /** Goes through the bay door from outside, with the time that takes. */
    public static void forTestsGoIn(ServerPlayer p, ShipEntity ship) {
        door(p, ship);
    }

    public static boolean forTestsDoor(ServerPlayer p, ShipEntity ship, Vec3 clicked) {
        return ship.onDoor(p, clicked);
    }

    /** Clicks a piece of the shell, with the time a door takes. */
    public static void forTestsClick(ServerPlayer p, Rooms.Piece piece) {
        click(p, piece);
    }

    /** Uses a piece of the shell at once. */
    public static void forTestsUse(ServerPlayer p, Rooms.Piece piece) {
        use(p, piece);
    }

    // ---- the pieces you can use -------------------------------------------------------------------------------

    /** Someone clicked a piece. What takes them somewhere is a door, and the picture goes dark first; the rest happens at once. */
    private static void click(ServerPlayer p, Rooms.Piece piece) {
        int plot = plotOf(p);
        if (Boarding.hostile(plot)) { // a prize's door leads back out; the rest of its pieces aren't ours (yet)
            if (piece == Rooms.Piece.DOOR || piece == Rooms.Piece.HATCH) Boarding.leave(p, plot);
            else Notify.bar(p, Notify.Tone.NOTE, switch (piece) {
                case HELM, DASH -> "voyage.crew.use_helm";
                case CONSOLE -> "voyage.crew.use_engines";
                default -> "voyage.board.not_ours";
            });
            return;
        }
        if (piece == Rooms.Piece.HATCH && Boarding.throughHatch(p, plot)) return; // its collar is joined to a prize
        if (piece != Rooms.Piece.DOOR && piece != Rooms.Piece.HATCH && piece != Rooms.Piece.HELM && piece != Rooms.Piece.DASH && piece != Rooms.Piece.CONSOLE) {
            use(p, piece);
            return;
        }
        ShipEntity ship = ship(Voyage.Data.get(p.server), plot).flatMap(r -> Voyage.findBody(p.server, r)).orElse(null);
        boolean home = p.isSecondaryUseActive();
        Optional<String> no = switch (piece) {
            case DOOR -> home || ship == null || ship.out(p).isPresent() ? Optional.empty() : Optional.of("voyage.inside.in_air");
            case HATCH -> Docking.shut(p, plot);
            default -> ship == null ? Optional.of("voyage.inside.no_answer")
                    : seatFor(p, ship, piece).isEmpty() ? Optional.of("") : Optional.empty();
        };
        // A ship that isn't loaded is waited for at the door, with the lights on.
        if (piece == Rooms.Piece.DOOR && ship == null && !home) leave(p, false);
        else if (no.filter(String::isEmpty).isPresent()) use(p, piece); // it says who has the seat
        else Rides.through(p, no, () -> {
            if (plotOf(p) != plot) return;
            if (piece == Rooms.Piece.DOOR) leave(p, home);
            else use(p, piece);
        });
    }

    /**
     * The seat of the ship that a place in its rooms leads to, if there is one to be had: the engineer's at the console. At
     * the helm it is the pilot's for whoever may fly, and with that taken, or not theirs, the next free one, to look out.
     * Beside the helm it is the other way round.
     */
    private static Optional<Integer> seatFor(ServerPlayer p, ShipEntity ship, Rooms.Piece piece) {
        if (piece == Rooms.Piece.CONSOLE) return Optional.of(ship.stationSeat()).filter(s -> s > 0 && noSeat(ship, s).isEmpty());
        if (piece == Rooms.Piece.GUN_DESK) return Optional.of(dev.primordia.core.voyage.BeltRules.GUNNER)
                .filter(s -> s < ship.stats().seats() && s != ship.stationSeat() && noSeat(ship, s).isEmpty());
        boolean flies = Voyage.mayPilot(p) && Hangars.mayFly(p, ship) && noSeat(ship, 0).isEmpty();
        if (flies && piece == Rooms.Piece.HELM) return Optional.of(0);
        for (int seat = 1; seat < ship.stats().seats(); seat++) if (seat != ship.stationSeat() && noSeat(ship, seat).isEmpty()) return Optional.of(seat);
        return flies ? Optional.of(0) : Optional.empty();
    }

    private static void use(ServerPlayer p, Rooms.Piece piece) {
        int plot = plotOf(p);
        if (piece == Rooms.Piece.DOOR) {
            leave(p, p.isSecondaryUseActive());
            return;
        }
        if (piece == Rooms.Piece.HATCH) {
            Docking.through(p, plot);
            return;
        }
        ShipEntity ship = ship(Voyage.Data.get(p.server), plot).flatMap(r -> Voyage.findBody(p.server, r)).orElse(null);
        if (ship == null) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.no_answer");
            return;
        }
        switch (piece) {
            case DISPLAY -> {
                // Its full view: where the ship is and where it is going, and of a shut door, why, for the door itself says nothing.
                CompoundTag t = new CompoundTag();
                t.putString("Design", ship.design().encode());
                t.putString("Door", doorState(ship).name());
                Boards.now(p, ship, plot);
                dev.primordia.neoforge.network.Net.send(p, new VoyagePayloads.ShipStatus(t));
            }
            case NEST -> Berths.open(p);
            case BUNK -> Rested.tell(p);
            case LARDER -> {
                if (furnishes(p, p.blockPosition())) Lockers.openLarder(p, plot);
            }
            case STOVE -> Galleys.open(p);
            case BENCH -> BenchMenu.open(p, ship, plot);
            case MEDIC -> Notify.bar(p, Notify.Tone.NOTE, ship.stats().has(dev.primordia.core.voyage.ship.RoomKind.SICK_BAY) ? "voyage.inside.sick_bay" : "voyage.inside.room_cut",
                    dev.primordia.core.voyage.ship.SickBay.UNHURT_SECONDS, dev.primordia.core.voyage.ship.SickBay.QUIET_SECONDS);
            case ENGINE_BOARD -> Notify.bar(p, Notify.Tone.NOTE, ship.stats().has(dev.primordia.core.voyage.ship.RoomKind.ENGINE_ROOM) ? "voyage.inside.engine_room" : "voyage.inside.room_cut",
                    dev.primordia.core.voyage.ship.RoomKind.ENGINE_ROOM_MENDS);
            case CHART_TABLE -> {
                if (ship.stats().has(dev.primordia.core.voyage.ship.RoomKind.CHART_ROOM)) chartTable(p, ship);
                else Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.room_cut");
            }
            case STUDY_BENCH -> {
                if (ship.stats().has(dev.primordia.core.voyage.ship.RoomKind.LAB)) Labs.open(p, ship);
                else Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.room_cut");
            }
            case PLANTER -> Beds.open(p);
            case BAY -> Holds.open(p, ship, null);
            case HELM, DASH, CONSOLE, GUN_DESK -> {
                Optional<Integer> seat = seatFor(p, ship, piece);
                if (seat.isPresent()) {
                    // Whoever wanted the helm hears who has it.
                    if (piece == Rooms.Piece.HELM && seat.get() != 0) ship.getPassengers().stream().filter(e -> ship.seatOf(e) == 0).findFirst()
                            .ifPresent(e -> Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.beside", e.getName().getString()));
                    toSeat(p, ship, seat.get());
                    return;
                }
                int wanted = piece == Rooms.Piece.CONSOLE ? ship.stationSeat() : piece == Rooms.Piece.GUN_DESK ? dev.primordia.core.voyage.BeltRules.GUNNER : 0;
                String who = ship.getPassengers().stream().filter(e -> ship.seatOf(e) == wanted).findFirst().map(e -> e.getName().getString()).orElse(null);
                if (who != null) Notify.bar(p, Notify.Tone.NOTE, piece == Rooms.Piece.CONSOLE ? "voyage.inside.has_station" : piece == Rooms.Piece.GUN_DESK ? "voyage.inside.has_guns" : "voyage.inside.has_helm", who);
                else if (piece == Rooms.Piece.GUN_DESK) Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.no_gun_seat");
                else Notify.bar(p, Notify.Tone.NOTE, wanted == 0 && !(Voyage.mayPilot(p) && Hangars.mayFly(p, ship)) ? "voyage.inside.may_not_fly" : "voyage.inside.no_seat");
            }
            default -> {}
        }
    }

    /** Whether a player may use a thing of a ship's rooms that belongs to whoever furnishes it. Nothing aboard a prize is. */
    static boolean mayTouch(ServerPlayer p, BlockPos at) {
        if (Boarding.hostile(plotOf(p))) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.board.not_ours");
            return false;
        }
        return furnishes(p, at);
    }

    /** Someone used a locker or a cabinet: the hold opens, as the room {@code before} it sees it. */
    static void locker(ServerPlayer p, BlockPos before) {
        int plot = plotOf(p);
        if (Boarding.hostile(plot)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.board.not_ours");
            return;
        }
        ShipEntity ship = body(p.server, plot).orElse(null);
        if (ship == null) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.no_answer");
            return;
        }
        Rooms.Corner c = Rooms.corner(plot);
        Holds.open(p, ship, shellOf(p.server, plot).kind(before.getX() - c.x(), before.getY() - c.y(), before.getZ() - c.z()).orElse(null));
    }

    // ---- who may furnish --------------------------------------------------------------------------------------

    /** Players told this session that a ship's rooms aren't theirs to furnish, by plot: they hear it once. */
    private static final ServerScoped<Map<UUID, java.util.Set<Integer>> > toldFurnish = ServerScoped.perPlayer(HashMap::new); // memory-only: told again after a restart

    /** Whether a player may furnish the rooms a place is in: the owner, or whoever the owner lets, unless furnishing is locked. */
    static boolean furnishes(ServerPlayer p, BlockPos at) {
        int plot = Rooms.plotAt(at.getX(), at.getZ());
        Plot x = plot == 0 ? null : Voyage.Data.get(p.server).plots.get(plot);
        if (x == null || Hangars.mayFurnish(p.server, p.getUUID(), x.owner())) return true;
        if (toldFurnish.get().computeIfAbsent(p.getUUID(), k -> new HashSet<>()).add(plot)) Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.not_yours");
        return false;
    }

    /** Writes a placed or broken block in the plot's log, for the owner. */
    private static void note(ServerPlayer p, BlockPos at, BlockState block, boolean placed) {
        int plot = Rooms.plotAt(at.getX(), at.getZ());
        if (plot == 0) return;
        Voyage.Data d = Voyage.Data.get(p.server);
        d.rooms(plot).note(new RoomStore.Change(p.getUUID(), p.getGameProfile().getName(),
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block.getBlock()).toString(), placed, p.level().getGameTime()));
        d.setDirty();
    }

    /** What counts as ship goods: carried in the hold or in pockets, never stored in a chest aboard. */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> SHIP_GOODS = net.minecraft.tags.TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_goods"));

    /**
     * A player inside closed a container: any ship goods in it, but for the ship's own hold, go to their pockets, then to the
     * hold, and what is left lies by the door. So no room of chests stands in for holds.
     */
    private static void handBack(ServerPlayer p, net.minecraft.world.inventory.AbstractContainerMenu menu) {
        int plot = plotOf(p);
        if (plot == 0) return;
        ShipEntity ship = shipAt(p.server, plot).orElse(null);
        java.util.Set<net.minecraft.world.Container> seen = new HashSet<>();
        for (net.minecraft.world.inventory.Slot slot : menu.slots) {
            net.minecraft.world.Container c = slot.container;
            if (c == p.getInventory() || ship != null && c == ship.bay() || c instanceof net.minecraft.world.inventory.ResultContainer || !seen.add(c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack st = c.getItem(i);
                if (st.isEmpty() || !st.is(SHIP_GOODS)) continue;
                ItemStack moved = c.removeItemNoUpdate(i);
                if (!p.getInventory().add(moved) && ship != null) moved.setCount(Cargo.put(ship, moved.getItem(), moved.getCount()));
                if (!moved.isEmpty()) {
                    Rooms.Corner k = Rooms.corner(plot);
                    Rooms.Entry door = shellOf(p.server, plot).entry();
                    p.serverLevel().addFreshEntity(new ItemEntity(p.serverLevel(), k.x() + door.x(), k.y() + door.y() + 0.3, k.z() + door.z(), moved, 0, 0, 0));
                }
                c.setChanged();
                Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.goods_back");
            }
        }
    }

    /** Whether the ship round a player inside has a Galley that can be walked to. */
    private static boolean galley(ServerPlayer p) {
        return ship(Voyage.Data.get(p.server), plotOf(p)).map(r -> r.stats().has(dev.primordia.core.voyage.ship.RoomKind.GALLEY)).orElse(false);
    }

    /** Whether a player stands within so many blocks of one of a plot's pieces. */
    static boolean near(ServerPlayer p, int plot, Rooms.Piece piece, double reach) {
        Rooms.Corner c = Rooms.corner(plot);
        for (Rooms.Spot s : shellOf(p.server, plot).all(piece))
            if (p.distanceToSqr(c.x() + s.x() + 0.5, c.y() + s.y() + 0.5, c.z() + s.z() + 0.5) <= reach * reach + 1) return true;
        return false;
    }

    /** Whether a player inside is at the Workshop's bench: working it, or within a few blocks. */
    private static boolean atBench(ServerPlayer p, int plot) {
        if (p.containerMenu instanceof BenchMenu b && b.plot == plot) return true;
        Rooms.Corner c = Rooms.corner(plot);
        for (Rooms.Spot s : shellOf(p.server, plot).all(Rooms.Piece.BENCH))
            if (p.distanceToSqr(c.x() + s.x() + 0.5, c.y() + s.y() + 0.5, c.z() + s.z() + 0.5) <= dev.primordia.core.voyage.ship.Workshop.NEAR * dev.primordia.core.voyage.ship.Workshop.NEAR + 1)
                return true;
        return false;
    }

    /**
     * Someone at the bench, or a Mender aboard: every few seconds the hull mends a little, for an iron ingot from the hold.
     * However many there are, it is one mend at a time.
     */
    static void workshop(ShipEntity ship) {
        if (ship.tickCount - ship.benchAt < dev.primordia.core.voyage.ship.Workshop.EVERY_SECONDS * 20) return;
        net.minecraft.world.SimpleContainer hold = ship.bay();
        int iron = -1;
        for (int i = 0; i < hold.getContainerSize(); i++) if (hold.getItem(i).is(net.minecraft.world.item.Items.IRON_INGOT)) {
            iron = i;
            break;
        }
        var mended = dev.primordia.core.voyage.ship.Workshop.mend(ship.getHealth(), ship.getMaxHealth(), ship.crippled(), (ship.tickCount - ship.lastHit) / 20, iron >= 0, AddOns.has(ship, dev.primordia.core.voyage.ship.AddOn.PARTS_BIN), AddOns.has(ship, dev.primordia.core.voyage.ship.AddOn.WELDING_ARM));
        if (mended.isEmpty()) return;
        ship.benchAt = ship.tickCount;
        hold.removeItem(iron, 1);
        ship.setHealth((float) mended.getAsDouble());
        int plot = ShipTools.record(ship).map(ShipRecord::plot).orElse(0);
        if (plot == 0) return;
        Rooms.Corner c = Rooms.corner(plot);
        for (Rooms.Spot s : shellOf(ship.getServer(), plot).all(Rooms.Piece.BENCH))
            level(ship.getServer()).playSound(null, new BlockPos(c.x() + s.x(), c.y() + s.y(), c.z() + s.z()), net.minecraft.sounds.SoundEvents.ANVIL_USE, net.minecraft.sounds.SoundSource.BLOCKS, 0.3f, 1.4f);
    }

    public static void forTestsWorkshop(ShipEntity ship) {
        ship.benchAt = ship.tickCount - 1000;
        workshop(ship);
    }

    /** The chart table: the galaxy map, to read. Choosing a star there asks the server, which only a pilot at the helm is answered for. */
    private static void chartTable(ServerPlayer p, ShipEntity ship) {
        net.minecraft.nbt.CompoundTag chart = Jumps.chart(p, ship);
        chart.putBoolean("ReadOnly", true);
        table(p, dev.primordia.core.voyage.ship.Rooms.Piece.CHART_TABLE).ifPresent(at -> chart.put("Table", Ledgers.table(p, ship, at)));
        dev.primordia.neoforge.network.Net.send(p, new VoyagePayloads.Chart(chart));
    }

    /** The piece of a kind nearest to a player inside a ship, and the floor before it, for a screen that looks at it: "At" and "Floor". */
    static Optional<net.minecraft.nbt.CompoundTag> table(ServerPlayer p, Rooms.Piece piece) {
        int plot = plotOf(p);
        if (plot == 0) return Optional.empty();
        Rooms.Shell shell = shellOf(p.server, plot);
        return shell.all(piece).stream().min(java.util.Comparator.comparingDouble(s -> p.distanceToSqr(place(plot, s).getCenter()))).map(s -> {
            net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
            t.putLong("At", place(plot, s).asLong());
            t.putLongArray("Floor", AboardBodies.floor(p.serverLevel(), plot, shell).stream().filter(f -> f.y() == s.y() && Math.abs(f.x() - s.x()) <= 5 && Math.abs(f.z() - s.z()) <= 5)
                    .mapToLong(f -> place(plot, f).asLong()).toArray());
            return t;
        });
    }

    public static Optional<net.minecraft.nbt.CompoundTag> forTestsTable(ServerPlayer p, Rooms.Piece piece) {
        return table(p, piece);
    }

    /** The name of the star or planet a ship is at, or nothing between stars and at the home world. */
    static String placeOf(ShipEntity ship) {
        return (Deep.is(ship.level()) ? Deep.systemOf(ship.level(), ship.position()).map(Star::name) : Planets.at(ship.level()).map(Planet::name)).orElse("");
    }

    /** What the display by the door says: a message and the name of the place. */
    record Where(String key, String place) {}

    private static Where where(ShipEntity ship) {
        boolean deep = Deep.is(ship.level());
        String name = placeOf(ship), place = name.isEmpty() ? Notify.text(deep ? "voyage.inside.space" : "voyage.inside.home").getString() : name;
        return new Where(deep ? "voyage.inside.in_space" : ship.onGround() ? "voyage.inside.landed" : "voyage.inside.flying", place);
    }

    /** A rung of the way up to the room above. */
    public static class Rungs extends Block {
        private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 16, 13);

        Rungs(Properties props) {
            super(props);
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
            return SHAPE;
        }
    }

    /** A block state's property that is one of the words of a plain enum of the rules' side. */
    public static final class Word<T extends Enum<T>> extends net.minecraft.world.level.block.state.properties.Property<T> {
        private final Map<String, T> words = new java.util.LinkedHashMap<>();

        @SafeVarargs
        Word(String name, Class<T> of, T... values) {
            super(name, of);
            for (T v : values) words.put(getName(v), v);
        }

        @Override
        public java.util.Collection<T> getPossibleValues() {
            return words.values();
        }

        @Override
        public String getName(T value) {
            return value.name().toLowerCase(java.util.Locale.ROOT);
        }

        @Override
        public Optional<T> getValue(String word) {
            return Optional.ofNullable(words.get(word));
        }

        @Override
        public boolean equals(Object o) {
            return this == o || o instanceof Word<?> w && super.equals(o) && words.equals(w.words);
        }

        @Override
        public int generateHashCode() {
            return 31 * super.generateHashCode() + words.hashCode();
        }
    }

    /** A wall: fitted out by the maker of the room on each of its sides, with something fixed to the first. */
    public static class WallBlock extends Block implements net.minecraft.world.level.block.EntityBlock {
        public static final Word<Inside.Detail> DETAIL = new Word<>("detail", Inside.Detail.class, Inside.Detail.values());

        WallBlock(Properties props) {
            super(props);
            registerDefaultState(defaultBlockState().setValue(PanelBlock.FACING, net.minecraft.core.Direction.NORTH).setValue(STYLE, Inside.PLAIN).setValue(OTHER, Inside.PLAIN).setValue(DETAIL, Inside.Detail.NONE));
        }

        @Override
        protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            b.add(PanelBlock.FACING, STYLE, OTHER, DETAIL);
        }

        /** Only a wall with a screen has one. */
        @Override
        public BlockEntity newBlockEntity(BlockPos at, BlockState s) {
            return s.is(WALL.get()) && s.getValue(DETAIL).live() ? new PanelBlockEntity(at, s) : null;
        }

        /** What is fixed to a wall as one sees it. In plain rooms a locker is two blocks high, and stands where the block at eye height has one. */
        public static Inside.Detail fixed(BlockGetter level, BlockPos at, BlockState s) {
            Inside.Detail d = s.getValue(DETAIL);
            if (s.getValue(STYLE) != Inside.PLAIN || s.is(WALL.get()) || d.live() || d == Inside.Detail.BURST) return d;
            BlockState over = level.getBlockState(at.above());
            return s.is(WALL_LOW.get()) && over.is(WALL.get()) && over.getValue(STYLE) == Inside.PLAIN && over.getValue(PanelBlock.FACING) == s.getValue(PanelBlock.FACING)
                    && over.getValue(DETAIL) == Inside.Detail.LOCKER ? Inside.Detail.LOCKER : Inside.Detail.NONE;
        }

        /** A locker opens the hold and a screen what it is about, from the room they look into. A bare wall does nothing. */
        @Override
        protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos at, Player player, BlockHitResult hit) {
            Inside.Detail d = fixed(level, at, s);
            if (player instanceof ServerPlayer sp ? Shelves.used(sp, hit) : dev.primordia.neoforge.client.ShelfClient.use(hit)) return InteractionResult.sidedSuccess(level.isClientSide); // a globe on the shelf of finds
            if (!is(level) || hit.getDirection() != s.getValue(PanelBlock.FACING) || dev.primordia.core.voyage.ship.PieceHints.use(d).isEmpty()) return InteractionResult.PASS;
            if (player instanceof ServerPlayer p) {
                if (d == Inside.Detail.OUTSIDE) click(p, Rooms.Piece.DISPLAY);
                else if (d == Inside.Detail.CARGO) click(p, Rooms.Piece.BAY);
                else if (d == Inside.Detail.BURST) BurstPanels.use(p, at);
                else locker(p, at.relative(hit.getDirection()));
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /** A deck, which is the ceiling of the room below it: each side is fitted out by its own room's maker. */
    public static class DeckBlock extends Block {
        static final Word<Inside.Detail> DETAIL = new Word<>("detail", Inside.Detail.class, Inside.Detail.NONE, Inside.Detail.PIPES, Inside.Detail.LOCKER);
        /** What the room over it is for: the walls round it are dressed by that ({@link dev.primordia.core.voyage.ship.RoomTrim}). */
        public static final Word<Zone> ZONE = new Word<>("zone", Zone.class, Zone.values());

        DeckBlock(Properties props) {
            super(props);
            registerDefaultState(defaultBlockState().setValue(STYLE, Inside.PLAIN).setValue(OTHER, Inside.PLAIN).setValue(DETAIL, Inside.Detail.NONE).setValue(ZONE, Zone.NONE));
        }

        @Override
        protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            b.add(STYLE, OTHER, DETAIL, ZONE);
        }

        /** The ceiling round a lamp is a part of it. */
        @Override
        protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos at, Player player, BlockHitResult hit) {
            if (!is(level) || !LampBlock.used(player, hit) || !(LampBlock.at(level, at) instanceof BlockPos lamp)) return InteractionResult.PASS;
            if (level instanceof ServerLevel l) {
                LampBlock.set(l, lamp, l.getBlockState(lamp).getValue(LampBlock.LAMPS).next());
                l.playSound(null, at, net.minecraft.sounds.SoundEvents.LEVER_CLICK, net.minecraft.sounds.SoundSource.BLOCKS, 0.4f, 1.3f);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /** A deck with a lamp in it, over the middle of a room. Using it sets all the lamps of that room ({@link Lamps}). */
    public static class LampBlock extends DeckBlock {
        public static final Word<Lamps> LAMPS = new Word<>("lamps", Lamps.class, Lamps.values());

        LampBlock(Properties props) {
            super(props);
            registerDefaultState(defaultBlockState().setValue(LAMPS, Lamps.ROOM));
        }

        @Override
        protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(LAMPS);
        }

        /**
         * Its light is for the room. To whoever draws the block it is a plate like those round it: else its own underside would be drawn
         * brighter than they are, as a second lamp beside the one that hangs over the middle of the room.
         */
        @Override
        public int getLightEmission(BlockState s, BlockGetter level, BlockPos at) {
            return level instanceof net.minecraft.world.level.BlockAndTintGetter && !(level instanceof net.minecraft.world.level.LevelReader) ? 0 : super.getLightEmission(s, level, at);
        }

        /** Whether this is a use of the lamp: from below, with nothing in hand to put there. */
        public static boolean used(Player player, BlockHitResult hit) {
            return hit.getDirection() == net.minecraft.core.Direction.DOWN && player.getMainHandItem().isEmpty() && !player.isSpectator();
        }

        /** The lamp that is drawn over a place in a ceiling, or null: it is over the middle of the room, on four blocks. */
        public static BlockPos at(BlockGetter level, BlockPos on) {
            int plot = Rooms.plotAt(on.getX(), on.getZ());
            if (plot == 0) return null;
            Rooms.Corner c = Rooms.corner(plot);
            int x = on.getX() - c.x(), z = on.getZ() - c.z();
            if (!Lamps.lit(x, z)) return null;
            Rooms.Spot s = Lamps.over(x, on.getY() - c.y() - Rooms.UP, z);
            BlockPos lamp = place(plot, s);
            return level.getBlockState(lamp).getBlock() instanceof LampBlock && (lamp.equals(on) || dev.primordia.core.voyage.ship.RoomTrim.middled(new RoomView(level, c), s.x(), s.y(), s.z())) ? lamp : null;
        }

        /** Sets a lamp and all others over the same sort of room that it goes on to, from cell to cell. */
        static void set(ServerLevel level, BlockPos from, Lamps to) {
            Zone room = under(level, from);
            java.util.Set<BlockPos> seen = new java.util.HashSet<>(java.util.Set.of(from));
            java.util.ArrayDeque<BlockPos> next = new java.util.ArrayDeque<>(seen);
            while (!next.isEmpty()) {
                BlockPos at = next.poll();
                level.setBlock(at, level.getBlockState(at).setValue(LAMPS, to), QUIET);
                for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                    BlockPos n = at.relative(d, Rooms.ACROSS);
                    if (level.getBlockState(n).getBlock() instanceof LampBlock && under(level, n) == room && seen.add(n)) next.add(n);
                }
            }
        }

        private static Zone under(ServerLevel level, BlockPos lamp) {
            return level.getBlockState(lamp.below(Rooms.UP)).getOptionalValue(ZONE).orElse(Zone.NONE);
        }

        /** The walls take on the light of the room's lamps as they are drawn, so they are drawn again. */
        @Override
        public void onBlockStateChange(net.minecraft.world.level.LevelReader level, BlockPos at, BlockState was, BlockState now) {
            if (level.isClientSide() && was.is(this) && now.is(this) && was.getValue(LAMPS) != now.getValue(LAMPS)) dev.primordia.neoforge.client.RoomDress.relit(at);
        }
    }

    /** A window, with its maker's frame round the whole of it: each block knows which part it is. */
    public static class WindowBlock extends net.minecraft.world.level.block.TransparentBlock {
        public static final net.minecraft.world.level.block.state.properties.IntegerProperty PANE = net.minecraft.world.level.block.state.properties.IntegerProperty.create("pane", 0, 8);

        WindowBlock(Properties props) {
            super(props);
            registerDefaultState(defaultBlockState().setValue(PanelBlock.FACING, net.minecraft.core.Direction.NORTH).setValue(STYLE, Inside.PLAIN).setValue(PANE, 0));
        }

        @Override
        protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            b.add(PanelBlock.FACING, STYLE, PANE);
        }
    }

    /** A piece of the shell that does something when it is used. */
    public static class PieceBlock extends Block {
        private final Rooms.Piece piece;

        PieceBlock(Rooms.Piece piece, Properties props) {
            super(props);
            this.piece = piece;
        }

        public Rooms.Piece piece() {
            return piece;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && is(level)) {
                if (piece == Rooms.Piece.CABINET) locker(p, pos);
                else click(p, piece(state, level, pos));
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        /** What using this one does. */
        Rooms.Piece piece(BlockState state, Level level, BlockPos pos) {
            return piece;
        }
    }

    /**
     * The door in the wall, and the hatch in the collar's. While its ship's doorway stands open ({@link Doorways}) it is no wall to the players who see
     * through it, and only its lintel is drawn for them ({@code client.DoorLintel}): nothing of that is a state of the block, so
     * nothing of it is saved.
     */
    public static class DoorBlock extends PieceBlock {
        DoorBlock(Rooms.Piece piece, Properties props) {
            super(piece, props);
        }

        @Override
        protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos pos, CollisionContext c) {
            return c instanceof net.minecraft.world.phys.shapes.EntityCollisionContext e && e.getEntity() instanceof Player p && Doorways.passable(p, pos)
                    ? net.minecraft.world.phys.shapes.Shapes.empty() : super.getCollisionShape(s, l, pos, c);
        }
    }

    /** The chart table: a panel whose screen lies flat on a waist-high top, so it stands as the table does. */
    public static class TableBlock extends PanelBlock {
        private static final VoxelShape TOP = net.minecraft.world.level.block.Block.box(0, 0, 0, 16, 15, 16);

        TableBlock(Rooms.Piece piece, Properties props) {
            super(piece, props);
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
            return TOP;
        }
    }

    /** The Ship Display: a wall by the bay door with a screen on the side of the room. */
    public static class DisplayBlock extends PanelBlock {
        DisplayBlock(Properties props) {
            super(Rooms.Piece.DISPLAY, props);
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
            return net.minecraft.world.phys.shapes.Shapes.block();
        }
    }

    /** A dashboard, which looks one way and has a screen. */
    public static class PanelBlock extends PieceBlock implements net.minecraft.world.level.block.EntityBlock {
        public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
        private static final Map<net.minecraft.core.Direction, VoxelShape> SHAPE = turned(0, 0, 0, 16, 11, 13);

        PanelBlock(Rooms.Piece piece, Properties props) {
            super(piece, props);
            registerDefaultState(defaultBlockState().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(STYLE, Inside.PLAIN));
        }

        @Override
        protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING, STYLE);
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
            return SHAPE.get(s.getValue(FACING));
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos at, BlockState s) {
            return new PanelBlockEntity(at, s);
        }
    }

    /** A low cradle for any body, before a dashboard. */
    public static class SeatBlock extends PieceBlock {
        private static final Map<net.minecraft.core.Direction, VoxelShape> PAD = turned(1, 0, 1, 15, 5, 14), BACK = turned(1, 5, 12.5, 15, 12, 15),
                SHAPE = PAD.keySet().stream().collect(java.util.stream.Collectors.toMap(d -> d, d -> net.minecraft.world.phys.shapes.Shapes.or(PAD.get(d), BACK.get(d))));

        SeatBlock(Properties props) {
            super(Rooms.Piece.SEAT, props);
            registerDefaultState(defaultBlockState().setValue(PanelBlock.FACING, net.minecraft.core.Direction.NORTH).setValue(STYLE, Inside.PLAIN));
        }

        @Override
        protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            b.add(PanelBlock.FACING, STYLE);
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
            return SHAPE.get(s.getValue(PanelBlock.FACING));
        }

        @Override
        Rooms.Piece piece(BlockState state, Level level, BlockPos pos) {
            return level.getBlockState(pos.relative(state.getValue(PanelBlock.FACING))).getBlock() instanceof PanelBlock before ? ((PieceBlock) before).piece : Rooms.Piece.DASH; // a chair on its own is a crew's too
        }
    }

    /** A step of a stair between two decks. It goes up the way it faces. */
    public static class StepBlock extends Block {
        private static final Map<net.minecraft.core.Direction, VoxelShape> HIGH = turned(0, 8, 0, 16, 16, 8);

        StepBlock(Properties props) {
            super(props);
            registerDefaultState(defaultBlockState().setValue(PanelBlock.FACING, net.minecraft.core.Direction.NORTH).setValue(STYLE, Inside.PLAIN));
        }

        @Override
        protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            b.add(PanelBlock.FACING, STYLE);
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
            return net.minecraft.world.phys.shapes.Shapes.or(Block.box(0, 0, 0, 16, 8, 16), HIGH.get(s.getValue(PanelBlock.FACING)));
        }
    }

    /** A room's piece: a block that looks into its room, with a shape smaller than a whole block. */
    public static class FurnitureBlock extends PieceBlock {
        private final Map<net.minecraft.core.Direction, VoxelShape> shape;

        FurnitureBlock(Rooms.Piece piece, Properties props, double x0, double y0, double z0, double x1, double y1, double z1) {
            super(piece, props);
            shape = turned(x0, y0, z0, x1, y1, z1);
            registerDefaultState(defaultBlockState().setValue(PanelBlock.FACING, net.minecraft.core.Direction.NORTH).trySetValue(STYLE, Inside.PLAIN));
        }

        @Override
        protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            b.add(PanelBlock.FACING, STYLE);
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
            return shape.get(s.getValue(PanelBlock.FACING));
        }
    }

    /** A bench along a wall, to sit on. Anyone aboard may, a guest too. */
    public static class CouchBlock extends FurnitureBlock {
        CouchBlock(Properties props, double x0, double y0, double z0, double x1, double y1, double z1) {
            super(Rooms.Piece.COUCH, props, x0, y0, z0, x1, y1, z1);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos at, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && is(level) && !Perch.sit(p, at, s.getValue(PanelBlock.FACING).getOpposite())) Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.seat_taken");
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /** A room's piece with a display on it, which {@code PanelRenderer} draws. */
    public static class ScreenBlock extends FurnitureBlock implements net.minecraft.world.level.block.EntityBlock {
        ScreenBlock(Rooms.Piece piece, Properties props, double x0, double y0, double z0, double x1, double y1, double z1) {
            super(piece, props, x0, y0, z0, x1, y1, z1);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos at, BlockState s) {
            return new PanelBlockEntity(at, s);
        }

        @org.jetbrains.annotations.Nullable
        @Override
        public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(Level level, BlockState s, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
            return level.isClientSide && s.is(LARDER.get()) && type == PANEL.get() ? (l, at, st, be) -> PanelBlockEntity.steam(l, at, st, (PanelBlockEntity) be) : null;
        }
    }

    /** A box in the sixteenths of a block that faces north, turned each way. */
    private static Map<net.minecraft.core.Direction, VoxelShape> turned(double x0, double y0, double z0, double x1, double y1, double z1) {
        return Map.of(net.minecraft.core.Direction.NORTH, Block.box(x0, y0, z0, x1, y1, z1), net.minecraft.core.Direction.SOUTH, Block.box(16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0),
                net.minecraft.core.Direction.EAST, Block.box(16 - z1, y0, x0, 16 - z0, y1, x1), net.minecraft.core.Direction.WEST, Block.box(z0, y0, 16 - x1, z1, y1, 16 - x0));
    }
}
