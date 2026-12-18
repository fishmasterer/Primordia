package dev.primordia.neoforge.voyage;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.civ.Town;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.VoyageRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Skyfall;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import dev.primordia.neoforge.save.WorldCodecs;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Voyage, step 1 (space-stage-plan.md section 12): the Launch Pad, entering the stage, the ship record and its body.
 * Rules are in {@code core.voyage}.
 *
 * <p>The way in: the Star Core from Skyfall finishes Civilization; crafted into a Launch Pad and placed on your
 * town's land, it starts Voyage. Using the pad makes your ship (one per player, a Dart for now) or calls the one you
 * have back to it. The star chart and jumps come in the next step; for now ships fly over your own world.
 */
public final class Voyage {
    private Voyage() {}

    static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Primordia.MODID);
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<ShipEntity>> SHIP = ENTITIES.register("ship",
            () -> EntityType.Builder.<ShipEntity>of(ShipEntity::new, MobCategory.MISC)
                    .sized(1.7f, 1.2f).clientTrackingRange(16).updateInterval(1).build("ship"));
    public static final DeferredBlock<LaunchPadBlock> LAUNCH_PAD = BLOCKS.register("launch_pad",
            () -> new LaunchPadBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(5f, 1200f)
                    .sound(SoundType.METAL).lightLevel(s -> 10).noOcclusion()));
    public static final DeferredItem<BlockItem> LAUNCH_PAD_ITEM = ITEMS.register("launch_pad",
            () -> new BlockItem(LAUNCH_PAD.get(), new Item.Properties().stacksTo(1).fireResistant()));

    /** The recipe a player learns when they take the Star Core. */
    static final ResourceLocation PAD_RECIPE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "launch_pad");
    /** The stage moment's advancement. */
    static final String LAUNCHED = "stages/launch";
    /** Players stand this close to a pad to use it. */
    static final double REACH = 6;

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(SHIP.get(), ShipEntity.createAttributes().build()));
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(LAUNCH_PAD_ITEM.get());
        });
        // A ship body from an older generation (remade since) is a stale copy: it leaves its cargo and goes.
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity() instanceof ShipEntity s && e.getLevel() instanceof ServerLevel sl && stale(sl.getServer(), s)) {
                s.spillBay();
                e.setCanceled(true);
            }
        });
        // Players who took the Star Core before Voyage shipped finish Civilization on their next login.
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) finishCivilizationIfStarFell(p);
        });
    }

    // ---- who may do what --------------------------------------------------------------------------------------

    /** The town a player belongs to, if any. */
    static Optional<Town> town(ServerPlayer p) {
        return RivalCities.townOf(p.server, p.getUUID());
    }

    /** Whether this player's town's star has fallen (the Unity Spire's last banner was raised and it landed). */
    static boolean starFell(MinecraftServer server, UUID town) {
        return Skyfall.Data.get(server).core(town).isPresent();
    }

    /** What the player holds, with the Voyage layer: Civilization finished, and a Launch Pad their town owns. */
    public static StageRules.Holdings holdings(ServerPlayer p) {
        StageRules.Holdings h = Stages.holdings(p);
        boolean civDone = Stages.progress(p).completed().contains(Stage.CIVILIZATION)
                || Stage.order(h.furthest()) > Stage.order(Stage.CIVILIZATION);
        boolean pad = town(p).map(t -> Data.get(p.server).pad(t.id()).isPresent()).orElse(false);
        return new StageRules.Holdings(h.furthest(), h.spawnling(), h.leadsTribe(), h.creatureDone(), civDone, pad);
    }

    /** Whether the player may take the helm of their own ship. */
    public static boolean mayPilot(Player p) {
        return p instanceof ServerPlayer sp ? StageRules.allows(holdings(sp), StageRules.Feature.VOYAGE_PILOT)
                // The client steers its own ship; the server has already let it aboard and checks again each second.
                : dev.primordia.core.stage.Stage.VOYAGE.equals(dev.primordia.neoforge.form.Forms.get(p).stage());
    }

    /** Why a player can't board this ship, as a message key, or empty if they can. */
    static Optional<String> boardRefusal(ServerPlayer p, ShipEntity ship) {
        if (Stages.isSpawnling(p)) return Optional.of("voyage.ship.spawnling");
        UUID owner = ship.owner();
        boolean friend = owner == null || owner.equals(p.getUUID()) || Teams.allied(p.server, owner, p.getUUID())
                || town(p).map(t -> RivalCities.members(p.server, t).contains(owner)).orElse(false);
        if (!friend) return Optional.of("voyage.ship.not_yours");
        if (ship.getPassengers().size() >= ship.hull().seats) return Optional.of("voyage.ship.full");
        return Optional.empty();
    }

    // ---- entering the stage -----------------------------------------------------------------------------------

    /** The Star Core is taken: Civilization is done for this player, if they are in it. */
    public static void starCoreTaken(ServerPlayer p) {
        if (Stage.CIVILIZATION.equals(Stages.current(p))) Stages.completeCurrent(p);
        p.awardRecipesByKey(java.util.List.of(PAD_RECIPE));
    }

    /** For players who took the Star Core before this release: their town's star fell, so Civilization is done. */
    static void finishCivilizationIfStarFell(ServerPlayer p) {
        if (!Stage.CIVILIZATION.equals(Stages.current(p))) return;
        if (town(p).map(t -> starFell(p.server, t.id())).orElse(false)) starCoreTaken(p);
    }

    /** Why this player can't place a pad here, as a refusal, or empty. */
    static Optional<VoyageRules.PadRefusal> padRefusal(ServerPlayer p, Level level, BlockPos pos) {
        Optional<Town> t = town(p);
        boolean land = t.map(town -> Claims.ownerAt(p.server, level.dimension(), pos)
                .map(c -> c.id().equals(town.id())).orElse(false)).orElse(false);
        boolean other = t.map(town -> Data.get(p.server).pad(town.id())
                .map(s -> !(s.dim().equals(dim(level)) && s.pos().equals(pos))).orElse(false)).orElse(false);
        return VoyageRules.padRefusal(t.isPresent(), t.map(town -> starFell(p.server, town.id())).orElse(false), land, other);
    }

    static String refusalKey(VoyageRules.PadRefusal r) {
        return switch (r) {
            case NO_TOWN -> "voyage.pad.no_town";
            case NO_STAR -> "voyage.pad.no_star";
            case NOT_TOWN_LAND -> "voyage.pad.not_town_land";
            case HAS_PAD -> "voyage.pad.has_pad";
        };
    }

    /** The pad is down: it is the town's, and placing it is the act that starts Voyage. */
    static void padPlaced(ServerPlayer p, ServerLevel level, BlockPos pos) {
        Town t = town(p).orElseThrow();
        Data.get(p.server).setPad(t.id(), new Site(dim(level), pos));
        finishCivilizationIfStarFell(p);
        boolean entered = Stages.enter(p, Stage.VOYAGE);
        level.playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.BLOCKS, 1.0f, 0.8f);
        level.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 40, 1.5, 0.6, 1.5, 0.05);
        if (!entered) Notify.bar(p, Notify.Tone.NEWS, "voyage.pad.placed", t.name());
    }

    /** The pad was broken: the town has none until one is placed again. Ships stay. */
    static void padRemoved(MinecraftServer server, Level level, BlockPos pos) {
        Data d = Data.get(server);
        d.townOfPad(dim(level), pos).ifPresent(d::clearPad);
    }

    /** Called by {@code Transitions} when a player enters Voyage: the title, the sky, the server hears of it. */
    public static void entered(ServerPlayer p) {
        String town = town(p).map(Town::name).orElse(p.getName().getString());
        Notify.title(p, Notify.text("voyage.moment.title").withStyle(net.minecraft.ChatFormatting.GOLD), Notify.text("voyage.moment.subtitle"));
        p.server.getPlayerList().broadcastSystemMessage(Notify.text("voyage.moment.broadcast", p.getName().getString(), town)
                .withStyle(net.minecraft.ChatFormatting.GOLD), false);
        p.serverLevel().sendParticles(ParticleTypes.FIREWORK, p.getX(), p.getY() + 2, p.getZ(), 60, 1.5, 2, 1.5, 0.1);
        dev.primordia.neoforge.stage.Transitions.award(p, LAUNCHED);
    }

    /** The goal tracker in Voyage, and for a town member who has finished Civilization and not yet placed the pad. */
    public static java.util.List<dev.primordia.core.progress.CreatureGoals.Goal> goals(ServerPlayer p) {
        java.util.List<dev.primordia.core.progress.CreatureGoals.Goal> out = new java.util.ArrayList<>();
        boolean pad = town(p).map(t -> Data.get(p.server).pad(t.id()).isPresent()).orElse(false);
        if (!pad) {
            out.add(new dev.primordia.core.progress.CreatureGoals.Goal("Craft a Launch Pad from your Star Core and place it in your town", 0, 1));
            return out;
        }
        Optional<ShipRecord> ship = Data.get(p.server).ship(p.getUUID());
        if (ship.isEmpty() || ship.get().body() == null)
            out.add(new dev.primordia.core.progress.CreatureGoals.Goal("Make your ship at the Launch Pad", 0, 1));
        else out.add(new dev.primordia.core.progress.CreatureGoals.Goal("Take the helm and fly over the lands you won", 1, 1));
        return out;
    }

    // ---- the ship ---------------------------------------------------------------------------------------------

    /**
     * Using the pad: makes the player's ship if they have none (or it was wrecked), or calls the one they have back.
     * A recall is free; a first ship costs {@link Hull#cost}, a wrecked one {@link Hull#rebuildCost}.
     */
    static void usePad(ServerPlayer p, ServerLevel level, BlockPos pos) {
        Optional<Town> t = town(p);
        Optional<UUID> owner = Data.get(p.server).townOfPad(dim(level), pos);
        if (t.isEmpty() || owner.isEmpty() || !owner.get().equals(t.get().id())) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.pad.not_your_town");
            return;
        }
        if (!StageRules.allows(holdings(p), StageRules.Feature.VOYAGE_PILOT)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.pad.finish_civilization");
            return;
        }
        Data d = Data.get(p.server);
        Optional<ShipRecord> rec = d.ship(p.getUUID());
        Optional<ShipEntity> body = rec.flatMap(r -> findBody(p.server, r));
        if (body.isPresent()) {
            recall(body.get(), level, pos);
            Notify.bar(p, Notify.Tone.NEWS, "voyage.pad.recalled", body.get().hull().title);
            return;
        }
        Hull hull = rec.map(ShipRecord::hull).orElse(Hull.DART);
        Map<String, Integer> cost = rec.map(r -> r.wrecked() ? hull.rebuildCost() : Map.<String, Integer>of()).orElse(hull.cost);
        if (!p.getAbilities().instabuild && !pay(p, cost)) {
            Notify.chat(p, Notify.Tone.NOTE, "voyage.pad.needs", hull.title, describe(cost));
            return;
        }
        ShipRecord r = rec.orElse(ShipRecord.fresh(p.getUUID(), hull));
        ShipEntity ship = SHIP.get().create(level);
        if (ship == null) return;
        r = r.withBody(ship.getUUID());
        ship.setUp(hull, p.getUUID(), r.generation());
        ship.moveTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, p.getYRot(), 0);
        d.putShip(r); // before the body joins, or it would look stale
        level.addFreshEntity(ship);
        level.playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.VEHICLE_BUILT.get(), SoundSource.BLOCKS, 0.9f, 0.8f);
        level.sendParticles(ParticleTypes.END_ROD, ship.getX(), ship.getY() + 0.8, ship.getZ(), 30, 1, 0.5, 1, 0.05);
        Notify.toast(p, "voyage.toast.ship_ready", Notify.text("voyage.pad.ship_ready", hull.title));
    }

    /** The live body of a record, if it is loaded anywhere. */
    static Optional<ShipEntity> findBody(MinecraftServer server, ShipRecord r) {
        if (r.body() == null) return Optional.empty();
        for (ServerLevel l : server.getAllLevels())
            if (l.getEntity(r.body()) instanceof ShipEntity s && s.isAlive()) return Optional.of(s);
        return Optional.empty();
    }

    /** Brings a body to a pad. Riders get off first; a body in another dimension is remade at the pad with its cargo. */
    static void recall(ShipEntity ship, ServerLevel level, BlockPos pos) {
        ship.ejectPassengers();
        if (ship.level() == level) {
            ship.teleportTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
            ship.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            return;
        }
        Data d = Data.get(level.getServer());
        ShipEntity fresh = SHIP.get().create(level);
        if (fresh == null || ship.owner() == null) return;
        ShipRecord r = d.ship(ship.owner()).orElseThrow().withBody(fresh.getUUID());
        fresh.setUp(ship.hull(), ship.owner(), r.generation());
        fresh.setHealth(ship.getHealth());
        for (int i = 0; i < ship.bay().getContainerSize(); i++) fresh.bay().setItem(i, ship.bay().removeItemNoUpdate(i));
        fresh.moveTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, ship.getYRot(), 0);
        ship.discard();
        d.putShip(r);
        level.addFreshEntity(fresh);
    }

    static boolean stale(MinecraftServer server, ShipEntity s) {
        if (s.owner() == null) return false;
        return Data.get(server).ship(s.owner()).map(r -> !r.current(s.generation(), s.getUUID())).orElse(true);
    }

    /** Once a second, server side: a pilot who may no longer fly is set down, and a stale copy goes. */
    static void secondTick(ServerLevel level, ShipEntity ship) {
        if (stale(level.getServer(), ship)) {
            ship.ejectPassengers();
            ship.spillBay();
            ship.discard();
            return;
        }
        if (ship.getHealth() < ship.getMaxHealth() && ship.onGround() && level.getGameTime() % 100 == 0) ship.heal(1);
    }

    /** The ship was destroyed: the cargo falls here, and the record remembers so the pad can remake it. */
    static void wrecked(ServerLevel level, ShipEntity ship) {
        ship.spillBay();
        level.sendParticles(ParticleTypes.EXPLOSION, ship.getX(), ship.getY() + 0.5, ship.getZ(), 4, 0.8, 0.4, 0.8, 0);
        if (ship.owner() == null) return;
        Data d = Data.get(level.getServer());
        d.ship(ship.owner()).filter(r -> r.current(ship.generation(), ship.getUUID())).ifPresent(r -> d.putShip(r.wreck()));
        if (level.getServer().getPlayerList().getPlayer(ship.owner()) instanceof ServerPlayer owner)
            Notify.chat(owner, Notify.Tone.DANGER, "voyage.ship.wrecked", ship.hull().title);
    }

    // ---- paying -----------------------------------------------------------------------------------------------

    /** Takes the cost from the player's inventory, all or nothing. */
    static boolean pay(ServerPlayer p, Map<String, Integer> cost) {
        for (var e : cost.entrySet()) if (count(p, e.getKey()) < e.getValue()) return false;
        for (var e : cost.entrySet()) {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(e.getKey()));
            int left = e.getValue();
            for (ItemStack s : p.getInventory().items) {
                if (left <= 0) break;
                if (!s.is(item)) continue;
                int take = Math.min(left, s.getCount());
                s.shrink(take);
                left -= take;
            }
        }
        return true;
    }

    static int count(ServerPlayer p, String id) {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        int n = 0;
        for (ItemStack s : p.getInventory().items) if (s.is(item)) n += s.getCount();
        return n;
    }

    static String describe(Map<String, Integer> cost) {
        StringBuilder b = new StringBuilder();
        for (var e : cost.entrySet()) {
            if (b.length() > 0) b.append(", ");
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(e.getKey()));
            b.append(e.getValue()).append(' ').append(new ItemStack(item).getHoverName().getString());
        }
        return b.toString();
    }

    static String dim(Level level) {
        return level.dimension().location().toString();
    }

    // ---- the Launch Pad block ---------------------------------------------------------------------------------

    /**
     * The Launch Pad: crafted from the Star Core, placed on your town's land. A low plate; the ship rests on top.
     */
    public static class LaunchPadBlock extends Block {
        public static final MapCodec<LaunchPadBlock> CODEC = simpleCodec(LaunchPadBlock::new);
        static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 6, 16);

        public LaunchPadBlock(Properties props) {
            super(props);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return SHAPE;
        }

        @Nullable
        @Override
        public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
            if (ctx.getPlayer() instanceof ServerPlayer p && ctx.getLevel() instanceof ServerLevel) {
                var no = padRefusal(p, ctx.getLevel(), ctx.getClickedPos());
                if (no.isPresent()) {
                    Notify.bar(p, Notify.Tone.DANGER, refusalKey(no.get()));
                    return null;
                }
            }
            return super.getStateForPlacement(ctx);
        }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
            super.setPlacedBy(level, pos, state, by, stack);
            if (by instanceof ServerPlayer p && level instanceof ServerLevel sl) padPlaced(p, sl, pos);
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
            if (!state.is(next.getBlock()) && level instanceof ServerLevel sl) padRemoved(sl.getServer(), level, pos);
            super.onRemove(state, level, pos, next, moved);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && level instanceof ServerLevel sl && p.distanceToSqr(pos.getCenter()) <= REACH * REACH)
                usePad(p, sl, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Places a Launch Pad as a player would: the refusal if any, else the block and the act. */
    public static Optional<VoyageRules.PadRefusal> forTestsPlacePad(ServerPlayer p, ServerLevel level, BlockPos pos) {
        var no = padRefusal(p, level, pos);
        if (no.isPresent()) return no;
        level.setBlockAndUpdate(pos, LAUNCH_PAD.get().defaultBlockState());
        padPlaced(p, level, pos);
        return Optional.empty();
    }

    public static void forTestsUsePad(ServerPlayer p, ServerLevel level, BlockPos pos) {
        usePad(p, level, pos);
    }

    public static Optional<ShipEntity> forTestsBody(ServerPlayer p) {
        return Data.get(p.server).ship(p.getUUID()).flatMap(r -> findBody(p.server, r));
    }

    public static Optional<String> forTestsBoardRefusal(ServerPlayer p, ShipEntity ship) {
        return boardRefusal(p, ship);
    }

    /** Clears a town's pad and the players' ship records, so tests start clean. */
    public static void forTestsForget(MinecraftServer server, UUID town, java.util.Collection<UUID> players) {
        Data d = Data.get(server);
        d.clearPad(town);
        for (UUID u : players) d.forgetShip(u);
    }

    public static ShipEntity forTestsStaleCopy(ServerLevel level, ShipEntity of) {
        ShipEntity copy = SHIP.get().create(level);
        copy.setUp(of.hull(), of.owner(), of.generation() - 1);
        copy.moveTo(of.getX(), of.getY(), of.getZ());
        return copy;
    }

    // ---- saved state ------------------------------------------------------------------------------------------

    /** Where a pad stands. */
    public record Site(String dim, BlockPos pos) {}

    /** World data {@code primordia_voyage}: each town's Launch Pad, and each player's ship record. */
    public static final class Data extends dev.primordia.neoforge.save.WorldStore<Data.Book> {
        /** Pads by town, ship records by player. */
        public record Book(Map<UUID, Site> pads, Map<UUID, ShipRecord> ships) {
            static final Book EMPTY = new Book(Map.of(), Map.of());
        }

        private static final com.mojang.serialization.Codec<Site> SITE = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
                com.mojang.serialization.Codec.STRING.fieldOf("Dim").forGetter(Site::dim),
                com.mojang.serialization.Codec.LONG.xmap(BlockPos::of, BlockPos::asLong).fieldOf("Pos").forGetter(Site::pos)
        ).apply(i, Site::new));

        private static final com.mojang.serialization.Codec<ShipRecord> SHIP = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Owner").forGetter(ShipRecord::owner),
                WorldCodecs.field(com.mojang.serialization.Codec.STRING.xmap(h -> Hull.byId(h).orElse(Hull.DART), h -> h.id), "Hull", Hull.DART)
                        .forGetter(ShipRecord::hull),
                WorldCodecs.field(com.mojang.serialization.Codec.INT, "Generation", 0).forGetter(ShipRecord::generation),
                WorldCodecs.nullable(WorldCodecs.UUID, "Body").forGetter(ShipRecord::body),
                WorldCodecs.field(com.mojang.serialization.Codec.BOOL, "Wrecked", false).forGetter(ShipRecord::wrecked),
                WorldCodecs.field(com.mojang.serialization.Codec.INT, "Fuel", 0).forGetter(ShipRecord::fuel)
        ).apply(i, ShipRecord::new));

        static final com.mojang.serialization.Codec<Book> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, SITE), "Pads", Map.of()).forGetter(Book::pads),
                WorldCodecs.field(WorldCodecs.list(SHIP), "Ships", java.util.List.of()).forGetter(b -> java.util.List.copyOf(b.ships().values()))
        ).apply(i, (pads, ships) -> {
            Map<UUID, ShipRecord> byOwner = new LinkedHashMap<>();
            for (ShipRecord r : ships) byOwner.put(r.owner(), r);
            return new Book(pads, java.util.Collections.unmodifiableMap(byOwner));
        }));

        public static final Kind<Book, Data> KIND = dev.primordia.neoforge.save.WorldStore.kind("primordia_voyage",
                dev.primordia.neoforge.save.SaveFormats.VOYAGE, CODEC, () -> Book.EMPTY, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book book) {
            super(KIND, book);
        }

        public static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        public Optional<Site> pad(UUID town) {
            return Optional.ofNullable(get().pads().get(town));
        }

        void setPad(UUID town, Site s) {
            update(b -> s.equals(b.pads().get(town)) ? b : new Book(WorldCodecs.with(b.pads(), town, s), b.ships()));
        }

        void clearPad(UUID town) {
            update(b -> b.pads().containsKey(town) ? new Book(WorldCodecs.without(b.pads(), town), b.ships()) : b);
        }

        Optional<UUID> townOfPad(String dim, BlockPos pos) {
            for (var e : get().pads().entrySet()) if (e.getValue().dim().equals(dim) && e.getValue().pos().equals(pos)) return Optional.of(e.getKey());
            return Optional.empty();
        }

        public Optional<ShipRecord> ship(UUID player) {
            return Optional.ofNullable(get().ships().get(player));
        }

        void putShip(ShipRecord r) {
            update(b -> r.equals(b.ships().get(r.owner())) ? b : new Book(b.pads(), WorldCodecs.with(b.ships(), r.owner(), r)));
        }

        void forgetShip(UUID player) {
            update(b -> b.ships().containsKey(player) ? new Book(b.pads(), WorldCodecs.without(b.ships(), player)) : b);
        }
    }
}
