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
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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
import net.minecraft.world.level.saveddata.SavedData;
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
import java.util.HashMap;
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
    public static final DeferredBlock<Planets.LandingBeaconBlock> LANDING_BEACON = BLOCKS.register("landing_beacon",
            () -> new Planets.LandingBeaconBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3600000f)
                    .sound(SoundType.METAL).lightLevel(s -> 14).noOcclusion().noLootTable()));
    public static final DeferredItem<BlockItem> LAUNCH_PAD_ITEM = ITEMS.register("launch_pad",
            () -> new BlockItem(LAUNCH_PAD.get(), new Item.Properties().stacksTo(1).fireResistant()));

    /** The Survey Lens: records a planet's life in the journal ({@link PlanetLife}). */
    public static final DeferredItem<PlanetLife.SurveyLensItem> SURVEY_LENS = ITEMS.register("survey_lens",
            () -> new PlanetLife.SurveyLensItem(new Item.Properties().stacksTo(1)));
    /** A planet's Waymark: built where its apex lives, never broken, never held. */
    public static final DeferredBlock<PlanetLife.WaymarkBlock> WAYMARK = BLOCKS.register("waymark",
            () -> new PlanetLife.WaymarkBlock(BlockBehaviour.Properties.of().mapColor(MapColor.QUARTZ).strength(-1f, 3600000f)
                    .sound(SoundType.AMETHYST).lightLevel(s -> 12).noOcclusion().noLootTable()));
    static final ResourceLocation LENS_RECIPE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "survey_lens");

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
        Planets.register();
        modBus.addListener(Voyage::payloads);
        Jumps.register();
        PlanetLife.register();
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(SHIP.get(), ShipEntity.createAttributes().build()));
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(LAUNCH_PAD_ITEM.get());
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(SURVEY_LENS.get());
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

    private static void payloads(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(VoyagePayloads.Chart.TYPE, VoyagePayloads.Chart.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.openChart(msg)));
        r.playToClient(VoyagePayloads.Exposure.TYPE, VoyagePayloads.Exposure.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.exposure(msg)));
        r.playToClient(VoyagePayloads.PlanetPages.TYPE, VoyagePayloads.PlanetPages.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.planetPages(msg)));
        r.playToServer(VoyagePayloads.AskChart.TYPE, VoyagePayloads.AskChart.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) Jumps.openChart(p); }));
        r.playToServer(VoyagePayloads.Jump.TYPE, VoyagePayloads.Jump.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) Jumps.jump(p, msg.target()); }));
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
        p.awardRecipesByKey(java.util.List.of(PAD_RECIPE, LENS_RECIPE));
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
        // On a planet with life, the tracker walks through its firsts: survey, the apex, the Waymark.
        Planets.entryAt(p.level()).filter(e -> !e.getValue().life().isNone()).ifPresent(e -> {
            out.clear();
            var firsts = Data.get(p.server).firsts(p.getUUID(), e.getKey());
            var ids = PlanetLife.speciesIds(p.serverLevel(), e.getValue());
            String name = e.getValue().name();
            out.add(new dev.primordia.core.progress.CreatureGoals.Goal("Survey " + name + "'s species with a Survey Lens",
                    dev.primordia.core.voyage.SurveyRules.surveyed(firsts, ids), ids.size()));
            if (e.getValue().life().hasWaymark()) {
                out.add(new dev.primordia.core.progress.CreatureGoals.Goal("Defeat or calm the apex of " + name,
                        firsts.contains(dev.primordia.core.voyage.SurveyRules.APEX) ? 1 : 0, 1));
                out.add(new dev.primordia.core.progress.CreatureGoals.Goal("Take the mark from " + name + "'s Waymark",
                        firsts.contains(dev.primordia.core.voyage.SurveyRules.WAYMARK) ? 1 : 0, 1));
            }
        });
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
            int filled = refuel(p);
            Notify.bar(p, Notify.Tone.NEWS, "voyage.pad.recalled", body.get().hull().title,
                    Data.get(p.server).ship(p.getUUID()).map(ShipRecord::fuel).orElse(0), body.get().hull().tank);
            if (filled == 0 && Data.get(p.server).ship(p.getUUID()).map(r -> r.fuel() < r.hull().tank).orElse(false))
                Notify.bar(p, Notify.Tone.NOTE, "voyage.pad.fuel_how");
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
        if (rec.isEmpty()) r = r.withFuel(hull.tank); // a new ship comes with a full tank
        ship.setUp(hull, p.getUUID(), r.generation());
        ship.moveTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, p.getYRot(), 0);
        d.putShip(r); // before the body joins, or it would look stale
        level.addFreshEntity(ship);
        level.playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.VEHICLE_BUILT.get(), SoundSource.BLOCKS, 0.9f, 0.8f);
        level.sendParticles(ParticleTypes.END_ROD, ship.getX(), ship.getY() + 0.8, ship.getZ(), 30, 1, 0.5, 1, 0.05);
        Notify.toast(p, "voyage.toast.ship_ready", Notify.text("voyage.pad.ship_ready", hull.title));
    }

    /**
     * Tops up the tank at the pad from fuel the player carries: each unit is a blaze rod, two blaze powder or a coal
     * block. A colony pad will fill it for free (plan section 7). Returns the units added.
     */
    static int refuel(ServerPlayer p) {
        Data d = Data.get(p.server);
        Optional<ShipRecord> rec = d.ship(p.getUUID());
        if (rec.isEmpty()) return 0;
        ShipRecord r = rec.get();
        int added = 0;
        while (r.fuel() + added < r.hull().tank) {
            if (p.getAbilities().instabuild || pay(p, Map.of("minecraft:blaze_rod", 1)) || pay(p, Map.of("minecraft:blaze_powder", 2))
                    || pay(p, Map.of("minecraft:coal_block", 1))) added++;
            else break;
        }
        if (added > 0) d.putShip(r.withFuel(r.fuel() + added));
        return added;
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
        Jumps.shipSecond(ship);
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

    /** The current body, made again in place if a test world dropped it (mock players don't hold chunks loaded). */
    public static ShipEntity forTestsBodyOrRemake(ServerPlayer p, ServerLevel level, BlockPos at) {
        Optional<ShipEntity> found = forTestsBody(p);
        if (found.isPresent()) return found.get();
        ShipRecord r = Data.get(p.server).ship(p.getUUID()).orElseThrow();
        ShipEntity s = SHIP.get().create(level);
        s.setUUID(r.body());
        s.setUp(r.hull(), p.getUUID(), r.generation());
        s.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        level.addFreshEntity(s);
        return s;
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
        for (UUID u : players) if (d.ships.remove(u) != null) d.setDirty();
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
    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<UUID, Site> pads = new LinkedHashMap<>();
        final Map<UUID, ShipRecord> ships = new HashMap<>();
        /** Each player's Landing Beacon on each planet. */
        final Map<UUID, Map<String, BlockPos>> beacons = new HashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_voyage");
        }

        public Optional<Site> pad(UUID town) {
            return Optional.ofNullable(pads.get(town));
        }

        void setPad(UUID town, Site s) {
            pads.put(town, s);
            setDirty();
        }

        void clearPad(UUID town) {
            if (pads.remove(town) != null) setDirty();
        }

        Optional<UUID> townOfPad(String dim, BlockPos pos) {
            for (var e : pads.entrySet()) if (e.getValue().dim().equals(dim) && e.getValue().pos().equals(pos)) return Optional.of(e.getKey());
            return Optional.empty();
        }

        public Optional<ShipRecord> ship(UUID player) {
            return Optional.ofNullable(ships.get(player));
        }

        public void putShip(ShipRecord r) {
            ships.put(r.owner(), r);
            setDirty();
        }

        public Optional<BlockPos> beacon(UUID player, String dim) {
            return Optional.ofNullable(beacons.getOrDefault(player, Map.of()).get(dim));
        }

        void setBeacon(UUID player, String dim, BlockPos pos) {
            beacons.computeIfAbsent(player, k -> new HashMap<>()).put(dim, pos);
            setDirty();
        }

        /** The drive parts a player has found ("ring2", "ring3"). */
        final Map<UUID, java.util.Set<String>> drives = new HashMap<>();

        public java.util.Set<String> drives(UUID player) {
            return java.util.Set.copyOf(drives.getOrDefault(player, java.util.Set.of()));
        }

        public void addDrive(UUID player, String drive) {
            if (drives.computeIfAbsent(player, k -> new java.util.HashSet<>()).add(drive)) setDirty();
        }

        /** Each player's firsts on each planet ({@link dev.primordia.core.voyage.SurveyRules}), by planet id. */
        final Map<UUID, Map<String, java.util.Set<String>>> firsts = new HashMap<>();
        /** Where each planet's Waymark was built, by planet id. */
        final Map<String, Site> waymarks = new LinkedHashMap<>();

        public java.util.Set<String> firsts(UUID player, String planet) {
            return java.util.Set.copyOf(firsts.getOrDefault(player, Map.of()).getOrDefault(planet, java.util.Set.of()));
        }

        /** The planets a player has any first on, in the order they were reached. */
        public java.util.List<String> planetsOf(UUID player) {
            return java.util.List.copyOf(firsts.getOrDefault(player, Map.of()).keySet());
        }

        /** Records a first. True if it is new. */
        boolean addFirst(UUID player, String planet, String first) {
            boolean added = firsts.computeIfAbsent(player, k -> new LinkedHashMap<>()).computeIfAbsent(planet, k -> new java.util.LinkedHashSet<>()).add(first);
            if (added) setDirty();
            return added;
        }

        public Optional<Site> waymark(String planet) {
            return Optional.ofNullable(waymarks.get(planet));
        }

        void setWaymark(String planet, Site s) {
            waymarks.put(planet, s);
            setDirty();
        }

        Optional<String> planetOfWaymark(String dim, BlockPos pos) {
            for (var e : waymarks.entrySet()) if (e.getValue().dim().equals(dim) && e.getValue().pos().equals(pos)) return Optional.of(e.getKey());
            return Optional.empty();
        }

        Optional<UUID> beaconOwner(String dim, BlockPos pos) {
            for (var e : beacons.entrySet()) if (pos.equals(e.getValue().get(dim))) return Optional.of(e.getKey());
            return Optional.empty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag bl = new ListTag();
            beacons.forEach((player, m) -> m.forEach((dim, pos) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("Player", player);
                e.putString("Dim", dim);
                e.putLong("Pos", pos.asLong());
                bl.add(e);
            }));
            tag.put("Beacons", bl);
            ListTag fl = new ListTag();
            firsts.forEach((player, m) -> m.forEach((planet, set) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("Player", player);
                e.putString("Planet", planet);
                ListTag l = new ListTag();
                for (String x : set) l.add(net.minecraft.nbt.StringTag.valueOf(x));
                e.put("Firsts", l);
                fl.add(e);
            }));
            tag.put("Firsts", fl);
            CompoundTag wm = new CompoundTag();
            waymarks.forEach((planet, site) -> {
                CompoundTag e = new CompoundTag();
                e.putString("Dim", site.dim());
                e.putLong("Pos", site.pos().asLong());
                wm.put(planet, e);
            });
            tag.put("Waymarks", wm);
            CompoundTag dr = new CompoundTag();
            drives.forEach((player, set) -> {
                ListTag l = new ListTag();
                for (String x : set) l.add(net.minecraft.nbt.StringTag.valueOf(x));
                dr.put(player.toString(), l);
            });
            tag.put("Drives", dr);
            CompoundTag p = new CompoundTag();
            pads.forEach((town, s) -> {
                CompoundTag e = new CompoundTag();
                e.putString("Dim", s.dim());
                e.putLong("Pos", s.pos().asLong());
                p.put(town.toString(), e);
            });
            tag.put("Pads", p);
            ListTag list = new ListTag();
            for (ShipRecord r : ships.values()) {
                CompoundTag e = new CompoundTag();
                e.putUUID("Owner", r.owner());
                e.putString("Hull", r.hull().id);
                e.putInt("Generation", r.generation());
                if (r.body() != null) e.putUUID("Body", r.body());
                e.putBoolean("Wrecked", r.wrecked());
                e.putInt("Fuel", r.fuel());
                list.add(e);
            }
            tag.put("Ships", list);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.VOYAGE);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.VOYAGE);
            Data d = new Data();
            CompoundTag p = tag.getCompound("Pads");
            for (String k : p.getAllKeys()) {
                CompoundTag e = p.getCompound(k);
                d.pads.put(UUID.fromString(k), new Site(e.getString("Dim"), BlockPos.of(e.getLong("Pos"))));
            }
            for (Tag t : tag.getList("Ships", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                d.ships.put(e.getUUID("Owner"), new ShipRecord(e.getUUID("Owner"), Hull.byId(e.getString("Hull")).orElse(Hull.DART),
                        e.getInt("Generation"), e.hasUUID("Body") ? e.getUUID("Body") : null, e.getBoolean("Wrecked"), e.getInt("Fuel")));
            }
            CompoundTag dr = tag.getCompound("Drives");
            for (String k : dr.getAllKeys())
                for (Tag x : dr.getList(k, Tag.TAG_STRING)) d.drives.computeIfAbsent(UUID.fromString(k), q -> new java.util.HashSet<>()).add(x.getAsString());
            for (Tag t : tag.getList("Firsts", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                var set = d.firsts.computeIfAbsent(e.getUUID("Player"), k -> new LinkedHashMap<>())
                        .computeIfAbsent(e.getString("Planet"), k -> new java.util.LinkedHashSet<>());
                for (Tag x : e.getList("Firsts", Tag.TAG_STRING)) set.add(x.getAsString());
            }
            CompoundTag wm = tag.getCompound("Waymarks");
            for (String k : wm.getAllKeys()) d.waymarks.put(k, new Site(wm.getCompound(k).getString("Dim"), BlockPos.of(wm.getCompound(k).getLong("Pos"))));
            for (Tag t : tag.getList("Beacons", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                d.beacons.computeIfAbsent(e.getUUID("Player"), k -> new HashMap<>()).put(e.getString("Dim"), BlockPos.of(e.getLong("Pos")));
            }
            return d;
        }
    }
}
