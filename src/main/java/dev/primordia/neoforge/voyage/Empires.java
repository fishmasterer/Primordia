package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.content.ContentRegistry;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.RelationRules;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.Deals;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.neoforge.content.ContentType;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.faction.RelationsData;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Rival empires and the spice trade (voyage.md, "Empires and spice"). Each planet grows a spice; an empire's envoy
 * keeps a Trade Post near each living planet's landing zone and pays that day's price for spice carried in; towns
 * deal with empires through the relations ledger (gifts, alliance, war, peace), and the empires deal with each other
 * every dawn. The Gloam hold the way to the Kiln. Rules are in {@code core.voyage}
 * ({@link SpiceRules}, {@link EmpireRules}, {@link EmpirePolitics}).
 *
 * <p>Nothing here acts on a town with nobody on the planet: war parties and strikes only ever meet a player who is
 * there, and an outpost can lose the spice in its store but never a building.
 */
public final class Empires {
    private Empires() {}

    public static final ContentRegistry<Empire> REGISTRY = new ContentRegistry<>("empires");

    static final Codec<Empire> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(Empire::name),
            Codec.STRING.optionalFieldOf("trait", "trader").forGetter(Empire::trait),
            Codec.STRING.optionalFieldOf("colour", "FFFFFF").xmap(s -> Integer.parseInt(s, 16), c -> String.format("%06X", c)).forGetter(Empire::colour),
            Codec.STRING.optionalFieldOf("body", "").forGetter(Empire::body),
            Codec.STRING.optionalFieldOf("craves", "").forGetter(Empire::craves),
            Codec.STRING.listOf().optionalFieldOf("posts", List.of()).forGetter(Empire::posts),
            Codec.INT.optionalFieldOf("angle", 0).forGetter(Empire::angle),
            Codec.STRING.optionalFieldOf("blurb", "").forGetter(Empire::blurb),
            Jobs.FAVOUR.listOf().optionalFieldOf("favours", List.of()).forGetter(Empire::favours),
            Codec.STRING.listOf().optionalFieldOf("names", List.of()).forGetter(Empire::names)
    ).apply(i, Empire::new));

    /** One item for each spice, carried in a pocket or a ship's bay. */
    public static final Map<Spice, DeferredItem<Item>> SPICE = spiceItems();

    private static Map<Spice, DeferredItem<Item>> spiceItems() {
        Map<Spice, DeferredItem<Item>> items = new EnumMap<>(Spice.class);
        for (Spice s : Spice.values()) items.put(s, Voyage.ITEMS.registerSimpleItem(s.id));
        return java.util.Collections.unmodifiableMap(items);
    }

    /** An envoy's Trade Post: built near a planet's landing zone, never broken, never held. */
    public static final DeferredBlock<TradePostBlock> TRADE_POST = Voyage.BLOCKS.register("trade_post",
            () -> new TradePostBlock(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(-1f, 3600000f)
                    .sound(SoundType.COPPER).lightLevel(s -> 10).noOcclusion().noLootTable()));

    /** Where a planet's Trade Post stands from its first landing zone. */
    static final int POST_DX = 36, POST_DZ = 28;
    static final String TAG_ENVOY = "PrimordiaEnvoy", TAG_PARTY = "PrimordiaWarParty";

    /** Whether this is an empire's envoy at its Trade Post. */
    public static boolean envoy(net.minecraft.world.entity.Entity e) {
        return e.getPersistentData().contains(TAG_ENVOY);
    }

    /** Whether this fights in an empire's war party. */
    public static boolean warParty(net.minecraft.world.entity.Entity e) {
        return e.getPersistentData().contains(TAG_PARTY);
    }
    /** Seconds a war party waits with no one to fight before it goes, and that a strike needs at the outpost. */
    static final int IDLE = 30, STRIKE = 20;
    /** How far a war party looks for the town's people. */
    static final double SIGHT = 64;
    static final int NEWS_KEPT = 40, NEWS_SHOWN = 8;

    /** War parties in the field. */
    private static final ServerScoped<List<Party>> parties = ServerScoped.of(ArrayList::new); // memory-only: a party goes when the server stops
    private static final ServerScoped<Set<UUID>> ours = ServerScoped.of(HashSet::new); // memory-only: entities spawned this session

    /** A war party in the field. */
    public static final class Party {
        final UUID town;
        final String empire, planet, dim;
        final boolean cordon;
        final BlockPos anchor;
        @javax.annotation.Nullable BlockPos outpost;
        /** The job it was raised for (Defend, Strike: {@link JobDeeds}), or null for a war's own party. */
        @javax.annotation.Nullable String job;
        final List<CreatureEntity> members = new ArrayList<>();
        int idle, strike;

        Party(UUID town, String empire, String planet, String dim, boolean cordon, BlockPos anchor, @javax.annotation.Nullable BlockPos outpost) {
            this.town = town;
            this.empire = empire;
            this.planet = planet;
            this.dim = dim;
            this.cordon = cordon;
            this.anchor = anchor;
            this.outpost = outpost;
        }
    }

    static void register(IEventBus modBus) {
        REGISTRY.validator((id, e, all, problem) -> {
            if (!e.craves().isEmpty() && Spice.byId(e.craves()).isEmpty()) problem.accept("unknown spice " + e.craves());
            if (!e.body().isEmpty() && ResourceLocation.tryParse(e.body()) == null) problem.accept("body isn't a file id");
        });
        EmpireRealms.register();
        ContentPipeline.register(ContentType.of("empires", CODEC, REGISTRY));
        EmpireShips.register(modBus);
        HqFights.register(modBus);
        Jobs.register();
        modBus.addListener(Empires::payloads);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.INGREDIENTS) for (var item : SPICE.values()) e.accept(item.get());
        });
        WorldClock.everyPlayer(20, Empires::second);
        WorldClock.every(20, EmpireFleets::second);
        WorldClock.everyPlayer(20, EmpireHails::second);
        WorldClock.every(20, Empires::step);
        WorldClock.every(100, Empires::tick);
        // A war party left over from a session that ended is nobody's: it goes when its chunk loads.
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity() instanceof CreatureEntity c && c.getPersistentData().contains(TAG_PARTY)
                    && !ours.get().contains(c.getUUID())) e.setCanceled(true);
        });
        // An envoy is spoken to, not befriended.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getTarget() instanceof CreatureEntity c) || !c.getPersistentData().contains(TAG_ENVOY)) return;
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            if (e.getEntity() instanceof ServerPlayer p) open(p, c.getPersistentData().getString(TAG_ENVOY));
        });
        NeoForge.EVENT_BUS.addListener(EmpireCommands::commands);
    }

    private static void payloads(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(VoyagePayloads.Envoy.TYPE, VoyagePayloads.Envoy.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.openEnvoy(msg)));
        r.playToClient(VoyagePayloads.Calls.TYPE, VoyagePayloads.Calls.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.calls(msg)));
        r.playToServer(VoyagePayloads.EnvoyAct.TYPE, VoyagePayloads.EnvoyAct.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) act(p, msg.planet(), msg.act(), msg.arg(), true); }));
    }

    // ---- the catalogue ----------------------------------------------------------------------------------------

    /**
     * The empires as the data has them. Names and bodies vary by world: {@link #get} and {@link EmpireRealms#everyone} have this
     * world's, and those made from the world seed as well.
     */
    public static Map<String, Empire> all() {
        return REGISTRY.all();
    }

    public static Optional<Empire> get(String id) {
        return EmpireRealms.here(id).or(() -> Optional.ofNullable(REGISTRY.all().get(id)));
    }

    /** The hostile power at the centre, if the data has one. */
    public static Optional<Map.Entry<String, Empire>> core() {
        for (var e : new TreeMap<>(all()).entrySet()) if (e.getValue().core()) return Optional.of(e);
        return Optional.empty();
    }

    public static Item item(Spice s) {
        return SPICE.get(s).get();
    }

    public static Optional<Spice> spiceOf(ItemStack stack) {
        for (var e : SPICE.entrySet()) if (stack.is(e.getValue().get())) return Optional.of(e.getKey());
        return Optional.empty();
    }

    public static long seed(MinecraftServer server) {
        return server.overworld().getSeed();
    }

    // ---- who runs which post ----------------------------------------------------------------------------------

    /** Planet id to the empire that runs its Trade Post now. A world starts with each empire's own. */
    public static Map<String, String> owners(MinecraftServer server) {
        Data d = Data.get(server);
        for (var e : new TreeMap<>(all()).entrySet())
            for (String planet : e.getValue().posts())
                if (!d.owners.containsKey(planet) && Planets.get(planet).isPresent()) {
                    d.owners.put(planet, e.getKey());
                    d.setDirty();
                }
        d.owners.entrySet().removeIf(x -> !all().containsKey(x.getValue())); // a datapack took the empire away
        return d.owners;
    }

    /**
     * The empire dealt with at a place: the one that runs a planet's Trade Post, or holds a star ("#" and its address).
     * Everywhere below, {@code planetId} is such a place.
     */
    public static Optional<String> postEmpire(MinecraftServer server, String planetId) {
        if (star(planetId)) return Galaxies.starTarget(planetId).flatMap(a -> EmpireRealms.empireAt(server, a));
        return Optional.ofNullable(owners(server).get(planetId));
    }

    /** The empire a town deals with at a place: {@link #postEmpire(MinecraftServer, String)}, but nobody at the Gloam's stars once it has lit the Kiln. */
    public static Optional<String> postEmpire(MinecraftServer server, String place, @javax.annotation.Nullable UUID town) {
        if (star(place)) return Galaxies.starTarget(place).flatMap(a -> EmpireRealms.empireAt(server, a, town));
        return postEmpire(server, place);
    }

    private static boolean star(String place) {
        return place.startsWith(Galaxies.STAR);
    }

    /** The spice sold at a place: what its planet grows, or for a star one drawn for it. */
    static Optional<Spice> nativeSpice(MinecraftServer server, String place) {
        if (!star(place)) return Spice.ofPlanet(place);
        Spice[] all = Spice.values();
        int n = Math.floorMod((seed(server) ^ place.hashCode() * 0x9E3779B97F4A7C15L) >>> 17, all.length - 1); // Dustroot, the last, is never for sale
        Optional<Spice> craved = postEmpire(server, place).flatMap(Empires::get).flatMap(Empire::craved);
        return Optional.of(craved.filter(c -> c == all[n]).isPresent() ? all[(n + 1) % (all.length - 1)] : all[n]);
    }

    /** Whether the post on a planet trades with a town now. */
    static boolean trades(MinecraftServer server, UUID town, String planetId) {
        // Asked of an empire the town hasn't met, this doesn't make them meet: strangers trade.
        return postEmpire(server, planetId).filter(id -> !Relations.ledger(server).known(Side.town(town), Empire.side(id))
                || EmpireRules.trades(Relations.get(server, Side.town(town), Empire.side(id)).stance())).isPresent();
    }

    // ---- towns and empires ------------------------------------------------------------------------------------

    /**
     * Where a town stands with an empire. They meet here if they hadn't: at the trait's starting meter, and the Gloam
     * at war.
     */
    public static Relation relation(MinecraftServer server, UUID town, String empireId) {
        Side a = Side.town(town), b = Empire.side(empireId);
        if (!Relations.ledger(server).known(a, b)) {
            Empire e = get(empireId).orElse(null);
            if (e != null) Relations.restore(server, a, b, new Relation(e.temperament().start(), e.core() ? Stance.WAR : Stance.NEUTRAL, 0, 0, 0));
        }
        return Relations.get(server, a, b);
    }

    static boolean changedToday(MinecraftServer server, Relation r) {
        return r.stanceSince() > 0 && WorldClock.now(server) - r.stanceSince() < RelationRules.STANCE_COOLDOWN_TICKS;
    }

    static void tell(MinecraftServer server, UUID town, Notify.Tone tone, String key, Object... args) {
        dev.primordia.neoforge.civ.TownSavedData.get(server).get(town).ifPresent(t -> Notify.chatAll(server, RivalCities.members(server, t), tone, key, args));
    }

    /** Every town that has an alliance with this empire. */
    static List<UUID> alliesOf(MinecraftServer server, String empireId) {
        List<UUID> out = new ArrayList<>();
        Relations.ledger(server).relationsOf(Empire.side(empireId)).forEach((side, r) -> {
            if (side.is(Side.TOWN) && r.stance() == Stance.ALLIED) {
                try { out.add(UUID.fromString(side.id())); } catch (IllegalArgumentException ignored) { }
            }
        });
        return out;
    }

    public static Stance between(MinecraftServer server, String a, String b) {
        return Relations.ledger(server).stance(Empire.side(a), Empire.side(b));
    }

    /** The empires that hear what a town does: the written ones, and any other it has met. */
    private static Map<String, Empire> known(MinecraftServer server, UUID town) {
        Map<String, Empire> out = new LinkedHashMap<>(EmpireRealms.everyone(server));
        out.keySet().removeIf(id -> !all().containsKey(id) && !Relations.ledger(server).known(Side.town(town), Empire.side(id)));
        return out;
    }

    /** A town asks something of an empire. Returns the refusal, or empty if it was done. */
    public static Optional<String> ask(MinecraftServer server, UUID town, String empireId, EmpireRules.Ask ask) {
        return ask(server, town, empireId, ask, null);
    }

    /**
     * A town asks something of an empire, by one of its members (or null). What a stance does to standing is
     * remembered: an alliance made or broken, a war declared, and peace, which wipes the slate.
     */
    public static Optional<String> ask(MinecraftServer server, UUID town, String empireId, EmpireRules.Ask ask, @javax.annotation.Nullable ServerPlayer by) {
        return ask(server, town, empireId, ask, by, false);
    }

    /**
     * As above; {@code agreed} means the empire has already said yes (its alliance roll came up, or it took a price
     * for peace, or it offered the alliance itself on a call), so the meter's bands are not asked again.
     */
    static Optional<String> ask(MinecraftServer server, UUID town, String empireId, EmpireRules.Ask ask, @javax.annotation.Nullable ServerPlayer by, boolean agreed) {
        Empire e = get(empireId).orElse(null);
        if (e == null) return Optional.of("not_now");
        Relation r = relation(server, town, empireId);
        // The Gloam make peace and nothing more, and nobody new allies with a town that has it.
        if (ask == EmpireRules.Ask.ALLY && (e.core() || GloamPeace.at(server, town))) return Optional.of(e.core() ? "not_now" : "gloam_peace");
        Optional<String> refusal = EmpireRules.refusal(ask, r.stance(), agreed ? RelationRules.MAX : r.meter(), changedToday(server, r));
        if (refusal.isPresent()) return refusal;
        Side a = Side.town(town);
        Stance to = switch (ask) {
            case ALLY -> Stance.ALLIED;
            case WAR -> Stance.WAR;
            case PEACE, END_ALLIANCE -> Stance.NEUTRAL;
        };
        boolean wasAllied = r.stance() == Stance.ALLIED;
        if (Standing.setStance(server, town, empireId, to, agreed) != RelationLedger.StanceResult.CHANGED) return Optional.of("not_now");
        Data d = Data.get(server);
        switch (ask) {
            case ALLY -> {
                Standing.feel(server, town, empireId, EmpireDeeds.ALLIED, 1, by);
                tell(server, town, Notify.Tone.NEWS, "voyage.empire.allied", e.name());
                EmpireHails.post(EmpireHails.online(server, town), DeedEvent.ALLIANCE, empireId);
                for (var other : known(server, town).entrySet()) {
                    if (other.getKey().equals(empireId)) continue;
                    if (between(server, empireId, other.getKey()) == Stance.WAR && !other.getValue().core()) {
                        relation(server, town, other.getKey());
                        Standing.feel(server, town, other.getKey(), EmpireDeeds.ALLY_OF_ENEMY, 1, by);
                    }
                }
            }
            case WAR -> {
                d.beaten.remove(key(town, empireId));
                d.setDirty();
                if (wasAllied) Standing.feel(server, town, empireId, EmpireDeeds.ALLIANCE_BROKEN, 1, by);
                Standing.feel(server, town, empireId, EmpireDeeds.DECLARED_WAR, 1, by);
                tell(server, town, Notify.Tone.DANGER, "voyage.empire.war_declared", e.name());
                EmpireHails.war(server, town, empireId);
                if (e.core()) GloamPeace.ended(server, town, empireId);
                else for (var other : known(server, town).entrySet()) {
                    if (other.getKey().equals(empireId) || other.getValue().core() || !Relations.ledger(server).known(a, Empire.side(other.getKey()))) continue;
                    boolean friendOfTheirs = between(server, empireId, other.getKey()) == Stance.ALLIED;
                    Standing.feel(server, town, other.getKey(), friendOfTheirs ? EmpireDeeds.ALLY_OF_ENEMY : EmpireDeeds.DECLARE_WAR, 1, by);
                }
            }
            case PEACE -> {
                Standing.peace(server, town, empireId);
                if (e.core()) GloamPeace.made(server, town, empireId);
                else tell(server, town, Notify.Tone.NEWS, "voyage.empire.peace", e.name());
                if (!e.core()) for (String id : EmpireRealms.realms(server).keySet())
                    if (!id.equals(empireId) && Relations.ledger(server).known(a, Empire.side(id))) Standing.feel(server, town, id, EmpireDeeds.MAKE_PEACE, 1, by);
                EmpireHails.post(EmpireHails.online(server, town), DeedEvent.PEACE_MADE, empireId);
            }
            case END_ALLIANCE -> {
                Standing.feel(server, town, empireId, EmpireDeeds.ALLIANCE_BROKEN, 1, by);
                tell(server, town, Notify.Tone.NOTE, "voyage.empire.alliance_ended", e.name());
                // Their own allies hear of it, a little.
                for (String other : EmpireRealms.realms(server).keySet())
                    if (!other.equals(empireId) && between(server, empireId, other) == Stance.ALLIED && Relations.ledger(server).known(a, Empire.side(other)))
                        Standing.feel(server, town, other, EmpireDeeds.DEAL_BROKEN, Deals.HEARD_BROKEN, by);
            }
        }
        return Optional.empty();
    }

    /** Tests: the alliance roll's answer (null rolls again), and a pact's bar set outright (0 to 100). */
    public static void forTestsAllyRoll(Boolean yes) {
        EmpireDeals.forTestsRoll(yes);
    }

    /** Tests: a new day for a town's asks of an empire, and an empire that sues for peace now. */
    public static void forTestsNewDay(MinecraftServer server, UUID town, String empireId) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.offers.keySet().removeIf(k -> k.startsWith(key(town, empireId)));
        d.setDirty();
    }

    /** Tests: a demand for tribute made now, whatever their temperament; a dawn for demands and gifts of money. */
    public static void forTestsDemand(MinecraftServer server, UUID town, String empireId) {
        EmpireDeals.demand(server, town, empireId, get(empireId).orElseThrow(), true);
    }

    public static void forTestsDemandsDawn(MinecraftServer server, Boolean purseRoll) {
        EmpireDeals.forTestsPurseRoll(server, purseRoll);
        try {
            EmpireDeals.demands(server);
            EmpireDeals.purses(server);
        } finally {
            EmpireDeals.forTestsPurseRoll(server, null);
        }
    }

    public static void forTestsPurse(MinecraftServer server, UUID town, String empireId, int sum) {
        EmpireDeals.forTestsPurse(server, town, empireId, sum);
    }

    public static int forTestsPurseOpen(MinecraftServer server, UUID town, String empireId) {
        return EmpireDeals.purseOpen(server, town, empireId);
    }

    public static void forTestsSue(MinecraftServer server, UUID town, String empireId, String planet) {
        EmpireDeals.offerToSue(server, town, empireId, get(empireId).orElseThrow(), planet);
    }

    public static int forTestsPactBar(MinecraftServer server, UUID town, String empireId) {
        return EmpireDeals.bar(server, town, empireId);
    }

    public static void forTestsPactBar(MinecraftServer server, UUID town, String empireId, int percent) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.pacts.put(key(town, empireId), percent * 100);
        d.offers.keySet().removeIf(k -> k.startsWith(key(town, empireId)));
        d.setDirty();
    }

    /** Tests: a mission done for an empire; the Influence bar, read and set (0 to 100); a dawn of being allies; a dawn of trade. */
    public static void forTestsMission(MinecraftServer server, UUID town, String empireId) {
        EmpireDeals.mission(server, town, empireId);
    }

    public static double forTestsInfluence(MinecraftServer server, UUID town, String empireId) {
        return StarInfluence.value(server, town, empireId);
    }

    public static void forTestsInfluence(MinecraftServer server, UUID town, String empireId, double value) {
        StarInfluence.put(server, town, empireId, value);
    }

    public static void forTestsAllyDawn(MinecraftServer server, UUID town, String empireId) {
        StarInfluence.dawn(server, town, EmpireRealms.realms(server).get(empireId));
    }

    public static void forTestsTradeDawn(MinecraftServer server) {
        EmpireDeals.dawn(server);
    }

    // ---- the Trade Post ---------------------------------------------------------------------------------------

    static String key(Object a, Object b) {
        return a + "|" + b;
    }

    static int ring(String planetId) {
        if (star(planetId)) return 3; // as far out as the old chart went
        return Planets.get(planetId).map(Planet::ring).orElse(1);
    }

    /** Lots of a spice sold lately at a planet's post. */
    public static int glut(MinecraftServer server, String planetId, Spice s) {
        long[] g = Data.get(server).glut.get(key(planetId, s.id));
        return g == null ? 0 : SpiceRules.glutAfterDays((int) g[0], WorldClock.day(server) - g[1]);
    }

    /** A freighter's load came in ({@link Errands}): the post counts it as so many lots sold. */
    static void landed(MinecraftServer server, String place, Spice s, int lots) {
        if (lots <= 0) return;
        Data d = Data.get(server);
        d.glut.put(key(place, s.id), new long[]{SpiceRules.glutAfterSale(glut(server, place, s), lots), WorldClock.day(server)});
        d.setDirty();
    }

    /** What a planet's post pays a town for a lot today, or 0 if it doesn't buy that spice. */
    public static int pays(MinecraftServer server, UUID town, String planetId, Spice s) {
        String empireId = postEmpire(server, planetId, town).orElse("");
        // Asking a price meets nobody.
        boolean allied = !empireId.isEmpty() && Relations.ledger(server).known(Side.town(town), Empire.side(empireId)) && relation(server, town, empireId).stance() == Stance.ALLIED;
        return pays(server, town, empireId, planetId, s, glut(server, planetId, s), allied);
    }

    /** The spices a place's post buys today, as {@link SpiceRules#wants} draws them. */
    public static java.util.Set<Spice> wants(MinecraftServer server, String place) {
        return SpiceRules.wants(seed(server), place, nativeSpice(server, place), WorldClock.day(server)).keySet();
    }

    /** The day's price: {@link SpiceRules#pays}, with a pact's share on top. */
    private static int pays(MinecraftServer server, UUID town, String empireId, String place, Spice s, int glut, boolean allied) {
        int base = Errands.price(server, place, s, SpiceRules.pays(s, place, nativeSpice(server, place), seed(server), WorldClock.day(server), glut, allied), allied);
        if (base == 0) return 0;
        double p = base;
        if (EmpireHails.pact(server, town, empireId)) p *= EmpireRules.PACT_PAYS;
        return Math.max(1, (int) Math.round(p));
    }

    /** What a planet's post asks a town for a lot of its own spice today, if the planet grows one. */
    public static Optional<Integer> asks(MinecraftServer server, UUID town, String planetId) {
        String empireId = postEmpire(server, planetId, town).orElse("");
        boolean allied = !empireId.isEmpty() && relation(server, town, empireId).stance() == Stance.ALLIED;
        return nativeSpice(server, planetId).map(s -> SpiceRules.asks(s, allied));
    }

    public static int stockLeft(MinecraftServer server, UUID town, String planetId) {
        long[] s = Data.get(server).stock.get(key(town, planetId));
        return s == null ? SpiceRules.STOCK_PER_DAY : SpiceRules.stockLeft(s[0], (int) s[1], WorldClock.day(server));
    }

    static int count(ServerPlayer p, Item item) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(item)) n += p.getInventory().getItem(i).getCount();
        return n;
    }

    static void take(ServerPlayer p, Item item, int n) {
        for (int i = 0; i < p.getInventory().getContainerSize() && n > 0; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!st.is(item)) continue;
            int k = Math.min(n, st.getCount());
            st.shrink(k);
            n -= k;
        }
    }

    static void give(ServerPlayer p, Item item, int n) {
        while (n > 0) {
            int k = Math.min(n, item.getDefaultMaxStackSize());
            p.getInventory().placeItemBackInInventory(new ItemStack(item, k));
            n -= k;
        }
    }

    /** One lot of a spice from the hold, given to an empire. With the Gloam it also works down the price of peace. */
    static boolean giftSpice(ServerPlayer p, UUID town, String empireId, Empire e, Spice s) {
        MinecraftServer server = p.server;
        Relation r = relation(server, town, empireId);
        if (!EmpireRules.takesGifts(e, r.stance())) { Notify.bar(p, Notify.Tone.DANGER, "voyage.empire.no_gifts", e.name()); return false; }
        ShipEntity hold = Cargo.shipOf(p).orElse(null);
        if (hold == null) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.bring_ship"); return false; }
        if (Cargo.count(hold, item(s)) < SpiceRules.LOT) { Notify.bar(p, Notify.Tone.NOTE, count(p, item(s)) >= SpiceRules.LOT ? "voyage.empire.load_hold" : "voyage.empire.no_lot_hold", SpiceRules.LOT); return false; }
        Cargo.take(hold, item(s), SpiceRules.LOT);
        // A gift is worth its spice; each further one today is worth less, and gifts can only move them so far.
        var felt = Standing.feel(server, town, empireId, EmpireDeeds.GIFT, EmpireRules.giftWorth(s, 1, e), p);
        if (s.base >= EmpireDeeds.RARE_BASE && felt.delta() > 0) Standing.feel(server, town, empireId, EmpireDeeds.RARE_GIFT, 1, p);
        int moved = relation(server, town, empireId).meter() - r.meter();
        Optional<Integer> peace = e.core() && r.stance() == Stance.WAR ? GloamPeace.gave(server, town, empireId) : Optional.empty();
        if (peace.isPresent()) Notify.bar(p, Notify.Tone.NEWS, "voyage.empire.gift_gloam", e.name(), Money.text(peace.get()));
        else if (moved == 0) Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.gift_shrug", e.name());
        else Notify.bar(p, Notify.Tone.NEWS, "voyage.empire.gift", e.name(), moved, relation(server, town, empireId).meter());
        NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.GIFT_GIVEN, empireId));
        return true;
    }

    /**
     * What a player does at an envoy: {@code sell} and {@code gift} take a spice id as {@code arg} ({@code sell} sells
     * one lot, {@code sellall} every whole lot held); {@code buy} buys a lot of the planet's own spice; {@code ally},
     * {@code end}, {@code war} and {@code peace} ask for a stance; {@code open} only shows the screen; the rest are
     * {@link EmpireHails#act}'s. Everything is checked here again.
     *
     * @param planetId a planet with a post, a star in orbit ("#" and its address), or {@link Jobs#TOWN} for the town's own jobs
     * @param reach whether the player must stand by the post (off for tests, which have no planet)
     * @return whether it was done
     */
    public static boolean act(ServerPlayer p, String planetId, String act, String arg, boolean reach) {
        MinecraftServer server = p.server;
        Town town = Voyage.town(p).orElse(null);
        if (planetId.equals(GloamPeace.PLACE)) return GloamPeace.act(p, act);
        if (act.equals("follow")) return StarFollow.follow(p, planetId, arg); // from the star's card, wherever the ship is
        if (Talks.remote(planetId)) return Talks.remoteAct(p, planetId, act, arg);
        if (planetId.equals(Jobs.TOWN)) {
            if (town == null) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_town"); return false; }
            if (reach && Galaxies.at(p).role() != Star.Role.HOME) return false;
            boolean done = act.equals("job") && Jobs.handIn(p, town.id(), Jobs.TOWN, EmpireHails.index(arg));
            if (reach) Net.send(p, new VoyagePayloads.Envoy(screen(p, planetId)));
            return done;
        }
        String empireId = postEmpire(server, planetId, town == null ? null : town.id()).orElse(null);
        Empire e = empireId == null ? null : get(empireId).orElse(null);
        if (act.equals("open") && star(planetId) && e != null) {
            if (hails(p, planetId)) open(p, planetId);
            return true;
        }
        if (town == null || e == null) return false;
        Data d = Data.get(server);
        if (reach && star(planetId)) {
            if (!hails(p, planetId)) return false;
        } else if (reach && !byPost(p, planetId)) return false;
        EmpireHails.meet(p, town.id(), empireId, e, star(planetId) ? EmpireDeeds.SPOKE : EmpireDeeds.VISIT);
        Relation r = relation(server, town.id(), empireId);
        boolean done = false;
        if (Talks.talks(act)) {
            done = !act.equals("answer") && !act.equals("dismiss") && Talks.act(p, town.id(), empireId, e, act, arg);
            if (reach) Net.send(p, new VoyagePayloads.Envoy(screen(p, planetId)));
            return done;
        }
        // What speaks for the whole town needs the right: a stance its leader's, an offer for a star a steward's.
        // Refused here, before anything is marked, rolled, paid or remembered.
        TownRoles.Act needs = switch (act) {
            case "ally", "end", "war", "peace", "strike" -> TownRoles.Act.LEAD;
            case "star" -> TownRoles.Act.FUND;
            default -> null;
        };
        if (needs != null && !dev.primordia.neoforge.civ.Roles.check(p, town, needs)) {
            if (reach) Net.send(p, new VoyagePayloads.Envoy(screen(p, planetId)));
            return false;
        }
        switch (act) {
            case "sell", "sellall" -> {
                Spice s = Spice.byId(arg).orElse(null);
                if (s == null) break;
                if (!EmpireRules.trades(r.stance())) { Notify.bar(p, Notify.Tone.DANGER, "voyage.empire.no_trade", e.name()); break; }
                if (pays(server, town.id(), planetId, s) == 0) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.not_wanted", Component.translatable(item(s).getDescriptionId())); break; }
                // As in Spore, spice is sold out of the ship's hold, never from pockets.
                ShipEntity hold = Cargo.shipOf(p).orElse(null);
                if (hold == null) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.bring_ship"); break; }
                int lots = Math.min(Cargo.count(hold, item(s)) / SpiceRules.LOT, act.equals("sell") ? 1 : 64), paid = 0, sold = 0;
                for (int i = 0; i < lots; i++) {
                    paid += pays(server, town.id(), planetId, s);
                    d.glut.put(key(planetId, s.id), new long[]{SpiceRules.glutAfterSale(glut(server, planetId, s), 1), WorldClock.day(server)});
                    sold++;
                }
                if (sold == 0) { Notify.bar(p, Notify.Tone.NOTE, count(p, item(s)) >= SpiceRules.LOT ? "voyage.empire.load_hold" : "voyage.empire.no_lot_hold", SpiceRules.LOT); break; }
                sold(p, town.id(), empireId, e, planetId, hold, s, sold, paid);
                done = true;
            }
            case "buy" -> {
                Spice s = nativeSpice(server, planetId).orElse(null);
                if (s == null) break;
                if (!EmpireRules.trades(r.stance())) { Notify.bar(p, Notify.Tone.DANGER, "voyage.empire.no_trade", e.name()); break; }
                int left = stockLeft(server, town.id(), planetId), price = asks(server, town.id(), planetId).orElse(0);
                if (left <= 0) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.sold_out"); break; }
                // What is bought goes into the ship's hold; with no room there, nothing is bought and no credits move.
                ShipEntity hold = Cargo.shipOf(p).orElse(null);
                if (hold == null) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.bring_ship"); break; }
                if (!Cargo.fits(hold, item(s), SpiceRules.LOT)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.hold_full"); break; }
                if (!Money.pay(p, price, MoneyRules.SPICE_BOUGHT)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_money", Money.text(price)); break; }
                Cargo.put(hold, item(s), SpiceRules.LOT);
                dev.primordia.neoforge.civ.rival.Markets.spice(p, item(s), 1, price);
                d.stock.put(key(town.id(), planetId), new long[]{WorldClock.day(server), SpiceRules.STOCK_PER_DAY - left + 1});
                d.setDirty();
                Notify.bar(p, Notify.Tone.NEWS, "voyage.empire.bought", SpiceRules.LOT, Component.translatable(item(s).getDescriptionId()), Money.text(price));
                Standing.feel(server, town.id(), empireId, EmpireDeeds.TRADE_DONE, 1, p);
                done = true;
            }
            case "gift" -> {
                Spice s = Spice.byId(arg).orElse(null);
                if (s == null) break;
                done = giftSpice(p, town.id(), empireId, e, s);
            }
            case "relic_sell", "relic_gift" -> done = RelicHunt.trade(p, town.id(), empireId, e, act.equals("relic_gift"));
            case "strike" -> {
                Optional<String> said = EmpireDeals.strike(p, town.id(), empireId, e, EmpireHails.index(arg));
                said.ifPresent(a -> Talks.said(p, a));
                done = said.isPresent();
            }
            case "giftmoney" -> done = EmpireDeals.gift(p, town.id(), empireId, e, EmpireHails.index(arg));
            case "peace" -> {
                if (e.core()) {
                    done = GloamPeace.make(p, town.id(), empireId, e);
                    break;
                }
                Optional<String> said = EmpireDeals.peace(p, town.id(), empireId, e, arg.isEmpty() ? 0 : EmpireHails.index(arg));
                said.ifPresent(a -> Talks.said(p, a));
                done = said.isPresent();
            }
            case "ally" -> {
                Optional<String> said = EmpireDeals.ally(p, town.id(), empireId, e);
                said.ifPresent(a -> Talks.said(p, a));
                done = said.isPresent();
                if (said.filter("ally"::equals).isPresent() && !e.core() && d.allyGifts.add(key(town.id(), empireId))) {
                    Spice s = tributeSpice(server, empireId);
                    give(p, item(s), EmpireRules.ALLY_GIFT_LOTS * SpiceRules.LOT);
                    d.setDirty();
                    Notify.chat(p, Notify.Tone.NEWS, "voyage.empire.ally_gift", e.name(), EmpireRules.ALLY_GIFT_LOTS * SpiceRules.LOT, Component.translatable(item(s).getDescriptionId()));
                }
            }
            case "end", "war" -> {
                EmpireRules.Ask ask = switch (act) {
                    case "ally" -> EmpireRules.Ask.ALLY;
                    case "end" -> EmpireRules.Ask.END_ALLIANCE;
                    default -> EmpireRules.Ask.WAR;
                };
                Optional<String> refusal = ask(server, town.id(), empireId, ask, p);
                if (refusal.isPresent()) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.ask." + refusal.get(), e.name(), r.meter()); break; }
                if (ask == EmpireRules.Ask.ALLY && !e.core() && d.allyGifts.add(key(town.id(), empireId))) {
                    Spice s = tributeSpice(server, empireId);
                    give(p, item(s), EmpireRules.ALLY_GIFT_LOTS * SpiceRules.LOT);
                    d.setDirty();
                    Notify.chat(p, Notify.Tone.NEWS, "voyage.empire.ally_gift", e.name(), EmpireRules.ALLY_GIFT_LOTS * SpiceRules.LOT, Component.translatable(item(s).getDescriptionId()));
                }
                done = true;
            }
            default -> done = EmpireHails.act(p, town.id(), planetId, empireId, e, act, arg);
        }
        if (!act.equals("open")) {
            int delta = relation(server, town.id(), empireId).meter() - r.meter();
            Talks.replied(p, empireId, e, act, arg, done, delta);
        }
        if (reach) Net.send(p, new VoyagePayloads.Envoy(screen(p, planetId)));
        return done;
    }

    /** The spice an empire pays in: its first post's planet's, or its home star's. */
    static Spice tributeSpice(MinecraftServer server, String empireId) {
        for (var o : new TreeMap<>(owners(server)).entrySet())
            if (o.getValue().equals(empireId) && Spice.ofPlanet(o.getKey()).isPresent()) return Spice.ofPlanet(o.getKey()).get();
        return star(empireId, server);
    }

    /** An empire with no posts pays in what its home star sells. */
    private static Spice star(String empireId, MinecraftServer server) {
        var realm = EmpireRealms.realms(server).get(empireId);
        return realm == null ? Spice.MOONSALT : nativeSpice(server, Galaxies.STAR + realm.home()).orElse(Spice.MOONSALT);
    }

    /** Whether a player stands by a Trade Post whose empire trades with their town. */
    public static boolean atPost(ServerPlayer p) {
        Town town = Voyage.town(p).orElse(null);
        var here = Planets.entryAt(p.level());
        if (town == null || here.isEmpty()) return false;
        String planet = here.get().getKey(), empireId = postEmpire(p.server, planet).orElse(null);
        return empireId != null && byPost(p, planet) && EmpireRules.trades(relation(p.server, town.id(), empireId).stance());
    }

    private static boolean byPost(ServerPlayer p, String planetId) {
        Voyage.Site site = Data.get(p.server).sites.get(planetId);
        return site != null && site.dim().equals(Planets.dim(p.level())) && p.distanceToSqr(site.pos().getCenter()) <= (double) EmpireRules.REACH * EmpireRules.REACH;
    }

    /** Lots of spice sold out of a ship's hold, at a post or an Exchange: the goods go, the money comes, and everyone hears of it. */
    static void sold(ServerPlayer p, UUID town, String empireId, Empire e, String place, ShipEntity hold, Spice s, int sold, int paid) {
        Data d = Data.get(p.server);
        Cargo.take(hold, item(s), sold * SpiceRules.LOT);
        // A talent for selling pays its share of the profit on top, never of what was bought to be sold again.
        long cost = dev.primordia.neoforge.civ.rival.Markets.spice(p, item(s), -sold, paid);
        paid += dev.primordia.core.civ.hero.HeroRules.bonus(paid, cost, dev.primordia.core.civ.rival.TradeRank.better(dev.primordia.neoforge.skill.PartySkills.gift(p, dev.primordia.core.skill.Boon.SELL)));
        Money.earn(p, paid, MoneyRules.SPICE_SOLD);
        d.setDirty();
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.8f, 1.1f);
        Notify.bar(p, Notify.Tone.NEWS, "voyage.empire.sold", sold * SpiceRules.LOT, Component.translatable(item(s).getDescriptionId()), Money.text(paid));
        Standing.feel(p.server, town, empireId, EmpireDeeds.TRADE_DONE, 1, p);
        EmpireDeals.sold(p, town, empireId, e, s.id, sold);
        if (!HqMarket.exchange(place) && d.firstSales.containsKey(p.getUUID())) ColonyLessons.soldAgain(p, town, pays(p.server, town, place, s));
        NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.SPICE_SOLD, s.id, sold));
        if (!HqMarket.exchange(place)) NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.TRADE_POST, place));
        if (d.firstSales.computeIfAbsent(p.getUUID(), k -> new LinkedHashSet<>()).add(s.id))
            Progression.giveDna(p, SpiceRules.FIRST_SALE_DNA, "the first sale of a spice");
    }

    /** Whether a player can hail from where they are: at the star, in a ship. */
    private static boolean hails(ServerPlayer p, String place) {
        return Galaxies.starTarget(place).filter(a -> Galaxies.at(p).address() == a).isPresent();
    }

    /** Opens the envoy's screen for the post on a planet. */
    public static void open(ServerPlayer p, String planetId) {
        if (Voyage.town(p).isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_town"); return; }
        if (!PlanetLife.tools(p)) { Notify.bar(p, Notify.Tone.NOTE, "voyage.life.no_tools"); return; }
        String empireId = postEmpire(p.server, planetId, Voyage.town(p).get().id()).orElse(null);
        if (empireId == null) return;
        EmpireHails.meet(p, Voyage.town(p).get().id(), empireId, get(empireId).orElseThrow(), star(planetId) ? EmpireDeeds.SPOKE : EmpireDeeds.VISIT);
        Net.send(p, new VoyagePayloads.Envoy(screen(p, planetId)));
    }

    /** What the envoy's screen shows: who you face, how you stand, today's prices and what can be asked. */
    public static CompoundTag screen(ServerPlayer p, String planetId) {
        MinecraftServer server = p.server;
        CompoundTag t = new CompoundTag();
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        if (town != null && planetId.equals(Jobs.TOWN)) {
            t.putString("Planet", planetId);
            t.putString("Town", Voyage.town(p).map(Town::name).orElse(""));
            t.put("Jobs", Jobs.rows(p, town, Jobs.TOWN));
            return t;
        }
        String empireId = Talks.remote(planetId) ? planetId.substring(Talks.CALL.length()) : postEmpire(server, planetId, town).orElse("");
        if (town == null || empireId.isEmpty() || get(empireId).isEmpty()) return t;
        Relation r = relation(server, town, empireId);
        Empire e = get(empireId).orElseThrow();
        t.putString("Planet", planetId);
        t.putString("Empire", empireId);
        t.putInt("Meter", r.meter());
        t.putString("Stance", r.stance().name());
        t.putBoolean("Trades", EmpireRules.trades(r.stance()) && !Talks.remote(planetId));
        t.putBoolean("Gifts", EmpireRules.takesGifts(e, r.stance()) && !Talks.remote(planetId));
        t.putString("Trait", e.trait());
        t.putInt("Balance", Money.balance(p));
        t.putInt("Fund", Money.fund(server, town));
        t.putBoolean("Spends", Money.spends(p, town));
        t.putString("TownName", Voyage.town(p).map(Town::name).orElse(""));
        t.putInt("Beaten", Data.get(server).beaten.getOrDefault(key(town, empireId), 0));
        ListTag rows = new ListTag();
        ShipEntity hold = Cargo.shipOf(p).orElse(null);
        t.putBoolean("HoldNear", hold != null); // spice trades through the hold: with no ship near, the rows say to bring it
        for (Spice s : Spice.values()) {
            CompoundTag row = new CompoundTag();
            row.putString("Spice", s.id);
            row.putInt("Pays", pays(server, town, planetId, s));
            row.putInt("Held", hold == null ? 0 : Cargo.count(hold, item(s)));
            row.putInt("Glut", glut(server, planetId, s));
            rows.add(row);
        }
        t.put("Rows", rows);
        nativeSpice(server, planetId).ifPresent(s -> {
            t.putString("Native", s.id);
            t.putInt("Asks", asks(server, town, planetId).orElse(0));
            t.putInt("Stock", stockLeft(server, town, planetId));
        });
        CompoundTag asks = new CompoundTag();
        for (EmpireRules.Ask a : EmpireRules.Ask.values())
            asks.putString(a.name(), EmpireRules.refusal(a, r.stance(), r.meter(), changedToday(server, r)).orElse(""));
        if (GloamPeace.at(server, town)) asks.putString("ALLY", "gloam_peace");
        t.put("Asks?", asks);
        if (e.core()) Voyage.town(p).ifPresent(home -> t.put("Gloam", GloamPeace.screen(p, home)));
        t.put("News", news(p));
        EmpireHails.screen(t, p, town, planetId, empireId, e);
        if (!Talks.remote(planetId)) Ledgers.post(p, town, planetId); // being there writes the Ledger; a call from afar doesn't
        return t;
    }

    static void addNews(MinecraftServer server, EmpirePolitics.Event ev) {
        Data d = Data.get(server);
        d.news.add(ev);
        while (d.news.size() > NEWS_KEPT) d.news.remove(0);
        d.setDirty();
    }

    /** The latest news of empires a player's town knows, with the names the client may not have. */
    static ListTag news(ServerPlayer p) {
        Set<String> known = EmpireRealms.knownTo(p);
        List<EmpirePolitics.Event> all = Data.get(p.server).news.stream().filter(ev -> known.contains(ev.a())
                && (ev.b().isEmpty() || known.contains(ev.b()) || ev.b().startsWith(EmpireLand.TOWN))).toList();
        ListTag out = new ListTag();
        for (EmpirePolitics.Event ev : all.subList(Math.max(0, all.size() - NEWS_SHOWN), all.size())) out.add(newsRow(p.server, ev));
        return out;
    }

    /** One piece of news with the names the client may not have. */
    static CompoundTag newsRow(MinecraftServer server, EmpirePolitics.Event ev) {
        CompoundTag t = writeEvent(ev);
        t.putString("NameA", holderName(server, ev.a()));
        t.putString("NameB", holderName(server, ev.b()));
        t.putString("Where", star(ev.planet()) ? EmpireRealms.starOf(server, ev.planet()).map(Star::name).orElse("") : Planets.get(ev.planet()).map(Planet::name).orElse(ev.planet()));
        return t;
    }

    private static String holderName(MinecraftServer server, String id) {
        String town = EmpireLand.TOWN;
        if (id.startsWith(town)) return dev.primordia.neoforge.civ.TownSavedData.get(server).get(UUID.fromString(id.substring(town.length()))).map(Town::name).orElse("");
        return get(id).map(Empire::name).orElse(id);
    }

    /** What the galaxy map shows of the empires: each one's stance and meter with the pilot's town, its posts, and the news. */
    public static CompoundTag chart(ServerPlayer p) {
        MinecraftServer server = p.server;
        CompoundTag t = new CompoundTag();
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        CompoundTag list = new CompoundTag();
        Map<String, Integer> holds = new java.util.HashMap<>();
        EmpireRealms.land(server).values().forEach(h -> holds.merge(h, 1, Integer::sum));
        var known = Galaxies.known(p);
        for (String id : EmpireRealms.knownTo(p)) {
            CompoundTag e = EmpireRealms.describe(get(id).orElseThrow(), holds.getOrDefault(id, 0));
            boolean met = town != null && Relations.ledger(server).known(Side.town(town), Empire.side(id));
            Relation r = met ? Relations.get(server, Side.town(town), Empire.side(id)) : Relation.NEUTRAL;
            e.putBoolean("Met", met || get(id).map(Empire::core).orElse(false));
            e.putInt("Meter", get(id).filter(Empire::core).isPresent() && !met ? RelationRules.MIN : r.meter());
            e.putString("Stance", (get(id).filter(Empire::core).isPresent() && !met ? Stance.WAR : r.stance()).name());
            if (met) e.putString("Quirk", EmpireMinds.means(server, id).quirk().id);
            if (met) StarCards.empire(server, known, town, id, e);
            list.put(id, e);
        }
        t.put("Empires", list);
        StarCards.rest(p, t);
        CompoundTag posts = new CompoundTag();
        owners(server).forEach(posts::putString);
        t.put("Posts", posts);
        t.put("Teams", EmpireRealms.teams(server));
        t.put("News", news(p));
        return t;
    }

    // ---- once a second, for each player on a planet -----------------------------------------------------------

    static void second(ServerPlayer p) {
        var here = Planets.entryAt(p.level());
        if (p.isSpectator() || !p.isAlive()) return;
        if (here.isEmpty()) {
            // On the ground of a made planet (Track A's Galaxies.at says at which star): whoever holds it, and their quarrel.
            Star at = Galaxies.at(p);
            if (at.role() == Star.Role.NONE && p.onGround() && !p.isPassenger() && PlanetLife.tools(p)) landedAtStar(p, at);
            return;
        }
        String id = here.get().getKey();
        Planet planet = here.get().getValue();
        ServerLevel level = p.serverLevel();
        Data d = Data.get(p.server);
        if (postEmpire(p.server, id).isPresent() && !planet.zones().isEmpty()) {
            Voyage.Site built = d.sites.get(id);
            int x = built != null ? built.pos().getX() : planet.zones().get(0).get(0) + POST_DX, z = built != null ? built.pos().getZ() : planet.zones().get(0).get(1) + POST_DZ;
            double dx = x + 0.5 - p.getX(), dz = z + 0.5 - p.getZ();
            if (dx * dx + dz * dz <= (double) EmpireRules.WAKE_RANGE * EmpireRules.WAKE_RANGE)
                wakePost(level, id, built != null ? built.pos() : PlanetLife.waymarkSpot(level, x, z));
        }
        if (p.onGround() && !p.isPassenger() && PlanetLife.tools(p)) landed(p, level, id, planet);
    }

    /**
     * A player with Voyage's tools stands on a planet: the empire whose post is here may declare war, its war party
     * meets a town it is at war with (once a day), and the Gloam come for anyone near the Kiln.
     */
    public static void landed(ServerPlayer p, ServerLevel level, String planetId, Planet planet) {
        MinecraftServer server = p.server;
        Town town = Voyage.town(p).orElse(null);
        if (town == null) return;
        meetHolder(p, level, town, planetId, planet.ring());
        Data d = Data.get(server);
        long today = WorldClock.day(server);
        var gloam = core().orElse(null);
        if (gloam == null) return;
        Relation r = relation(server, town.id(), gloam.getKey());
        if (!EmpireRules.gloamCome(r.stance(), planet.ring(), PlanetLife.kilnLit(server, town.id()), onLivingLand(p, town, planetId))) return;
        if (planet.ring() == 0) {
            // The cordon: it stands at the hearth, and re-forms each day until the town lights the Kiln.
            Voyage.Site hearth = Voyage.Data.get(server).waymark(planetId).orElse(null);
            if (hearth == null || p.distanceToSqr(hearth.pos().getCenter()) > (double) EmpireRules.WAKE_RANGE * EmpireRules.WAKE_RANGE) return;
            if (d.cordonDay.getOrDefault(town.id(), -1L) == today || standing(town.id(), gloam.getKey(), planetId)) return;
            muster(p, level, town, gloam.getKey(), gloam.getValue(), planetId, 0, true, hearth.pos());
        } else if (d.partyDay.getOrDefault(key(p.getUUID(), key(planetId, gloam.getKey())), -1L) != today && !standing(town.id(), gloam.getKey(), planetId)) {
            d.partyDay.put(key(p.getUUID(), key(planetId, gloam.getKey())), today);
            d.setDirty();
            muster(p, level, town, gloam.getKey(), gloam.getValue(), planetId, planet.ring(), false, p.blockPosition());
        }
    }

    /** A player walks on a planet of a star an empire holds: its war party meets a town it is at war with there too. */
    static void landedAtStar(ServerPlayer p, Star at) {
        Town town = Voyage.town(p).orElse(null);
        String place = Galaxies.STAR + at.address();
        if (town != null && core().filter(g -> postEmpire(p.server, place, town.id()).filter(g.getKey()::equals).isPresent()).isEmpty()) meetHolder(p, p.serverLevel(), town, place, ring(place));
    }

    /** The empire at this place may declare war on a town, and its war party meets one it is at war with, once a day. */
    private static void meetHolder(ServerPlayer p, ServerLevel level, Town town, String planetId, int ring) {
        MinecraftServer server = p.server;
        Data d = Data.get(server);
        long today = WorldClock.day(server);
        String here = postEmpire(server, planetId, town.id()).orElse(null);
        Empire e = here == null ? null : get(here).orElse(null);
        if (e == null) return;
        Relation r = relation(server, town.id(), here);
        // No war without a warning: it calls first, and declares no sooner than the day after (Talks.declares).
        if (Talks.declares(server, town.id(), here, e, r) && theyDeclare(server, town.id(), here, e)) r = relation(server, town.id(), here);
        if (r.stance() == Stance.WAR && d.partyDay.getOrDefault(key(p.getUUID(), key(planetId, here)), -1L) != today && !standing(town.id(), here, planetId)) {
            d.partyDay.put(key(p.getUUID(), key(planetId, here)), today);
            d.setDirty();
            muster(p, level, town, here, e, planetId, ring, false, p.blockPosition());
        }
    }

    /** An empire declares war on a town, if their stance did not change today: the town hears of it and is called. */
    static boolean theyDeclare(MinecraftServer server, UUID town, String empireId, Empire e) {
        if (changedToday(server, relation(server, town, empireId)) || Standing.setStance(server, town, empireId, Stance.WAR) != RelationLedger.StanceResult.CHANGED) return false;
        Data.get(server).beaten.remove(key(town, empireId));
        Data.get(server).setDirty();
        tell(server, town, Notify.Tone.DANGER, "voyage.empire.they_declared", e.name());
        EmpireHails.war(server, town, empireId);
        Talks.callTown(server, town, empireId, dev.primordia.core.voyage.talk.Calls.Kind.WAR, "", -1);
        return true;
    }

    /** Whether a player stands on a planet their town has a colony on and that is Living. The Gloam cannot live there. */
    static boolean onLivingLand(ServerPlayer p, Town town, String planetId) {
        Outpost o = Voyage.Data.get(p.server).outposts(town.id()).get(planetId);
        return o != null && Climates.stage(p.server, planetId) == TerraRules.Stage.LIVING;
    }

    static boolean standing(UUID town, String empireId, String planetId) {
        for (Party party : parties.get()) if (party.town.equals(town) && party.empire.equals(empireId) && party.planet.equals(planetId)) return true;
        return false;
    }

    /** Whether the Gloam's cordon bars the Kiln's hearth to this player now ({@link EmpireRules#cordonBars}). */
    public static boolean cordonBars(ServerPlayer p, String planetId) {
        var gloam = core().orElse(null);
        Town town = Voyage.town(p).orElse(null);
        if (gloam == null || town == null) return false;
        int guards = 0;
        for (Party party : parties.get())
            if (party.cordon && party.town.equals(town.id()) && party.planet.equals(planetId))
                for (CreatureEntity c : party.members) if (c.isAlive() && !c.isRemoved()) guards++;
        return EmpireRules.cordonBars(relation(p.server, town.id(), gloam.getKey()).stance(), PlanetLife.kilnLit(p.server, town.id()), guards);
    }

    // ---- war parties ------------------------------------------------------------------------------------------

    /** An empire's war party takes the field round {@code anchor} against a town. */
    static Optional<Party> muster(ServerPlayer p, ServerLevel level, Town town, String empireId, Empire e, String planetId, int ring, boolean cordon, BlockPos anchor) {
        var body = EmpireRealms.body(level, empireId);
        Outpost o = Voyage.Data.get(p.server).outposts(town.id()).get(planetId);
        BlockPos outpost = !cordon && !e.core() && o != null && o.dim().equals(Planets.dim(level))
                && o.distanceSq(anchor.getX(), anchor.getZ()) <= 96.0 * 96.0 ? new BlockPos(o.x(), o.y(), o.z()) : null;
        Party party = new Party(town.id(), empireId, planetId, Planets.dim(level), cordon, anchor, outpost);
        var rng = level.getRandom();
        int n = dev.primordia.core.voyage.StagePower.party(EmpireRules.partySize(e, ring), Deeds.townHolds(p.server, town.id(), dev.primordia.core.voyage.StagePower.PIRATES_B_GONE));
        for (int i = 0; i < n; i++) {
            double angle = Math.PI * 2 * i / n + rng.nextDouble() * 0.4, dist = cordon ? 5 + rng.nextDouble() * 3 : 14 + rng.nextDouble() * 8;
            int x = anchor.getX() + (int) Math.round(Math.cos(angle) * dist), z = anchor.getZ() + (int) Math.round(Math.sin(angle) * dist);
            if (!level.isLoaded(new BlockPos(x, anchor.getY(), z))) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (y <= level.getMinBuildHeight() + 1) y = anchor.getY(); // open sky under it: at the anchor's height
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.setGenome(body);
            c.moveTo(x + 0.5, y, z + 0.5, rng.nextFloat() * 360, 0);
            c.setPersistenceRequired();
            c.getPersistentData().putString(TAG_PARTY, empireId);
            c.setCustomName(Component.literal(e.name()).withStyle(net.minecraft.ChatFormatting.RED));
            ours.get().add(c.getUUID());
            if (!level.addFreshEntity(c)) { ours.get().remove(c.getUUID()); continue; }
            c.setTarget(p);
            party.members.add(c);
        }
        if (party.members.isEmpty()) return Optional.empty();
        parties.get().add(party);
        level.playSound(null, p.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.WAR_HORN.get(), SoundSource.HOSTILE, 3, cordon ? 0.7f : 1.0f);
        Notify.alert(p, Notify.text(cordon ? "voyage.empire.cordon" : outpost != null ? "voyage.empire.strike" : "voyage.empire.party", e.name(), party.members.size()));
        return Optional.of(party);
    }

    /**
     * Raiders for a job round a player: a Defend job's raiders at its post, or a Strike job's garrison. They fight the
     * town's people whatever stands between them, and go after a while with nobody to fight.
     */
    static Optional<Party> raise(ServerPlayer p, ServerLevel level, Town town, String empireId, String planetId, String job) {
        Empire e = get(empireId).orElse(null);
        if (e == null) return Optional.empty();
        Optional<Party> party = muster(p, level, town, empireId, e, planetId, ring(planetId), false, p.blockPosition());
        party.ifPresent(x -> {
            x.job = job;
            x.outpost = null; // it fights the town's people where they stand, and takes nothing
        });
        return party;
    }

    /** The town a job's raider fights, if this is one. */
    static Optional<UUID> jobTown(net.minecraft.world.entity.Entity c) {
        if (!(c instanceof CreatureEntity) || !c.getPersistentData().contains(TAG_PARTY)) return Optional.empty();
        for (Party x : parties.get()) if (x.job != null && x.members.contains(c)) return Optional.of(x.town);
        return Optional.empty();
    }

    /** Whether a job's raiders are in the field. */
    static boolean raising(String job) {
        return parties.get().stream().anyMatch(x -> job.equals(x.job));
    }

    /** A job's raiders go: it failed, or was dropped. */
    static void dismissJob(String job) {
        for (Party x : List.copyOf(parties.get())) if (job.equals(x.job)) dismiss(x);
    }

    static void step(MinecraftServer server) {
        if (parties.get().isEmpty()) return;
        for (Party party : List.copyOf(parties.get())) {
            ServerLevel level = Outposts.level(server, party.dim);
            List<CreatureEntity> alive = new ArrayList<>();
            for (CreatureEntity c : party.members) if (c.isAlive() && !c.isRemoved()) alive.add(c);
            if (alive.isEmpty()) { beaten(server, level, party); continue; }
            if (level == null) { dismiss(party); continue; }
            Town town = dev.primordia.neoforge.civ.TownSavedData.get(server).get(party.town).orElse(null);
            Stance stance = town == null ? Stance.NEUTRAL : relation(server, party.town, party.empire).stance();
            if (stance != Stance.WAR && party.job == null) { dismiss(party); continue; } // peace was made while it stood
            List<UUID> members = RivalCities.members(server, town);
            List<ServerPlayer> foes = level.getEntitiesOfClass(ServerPlayer.class, new AABB(party.anchor).inflate(SIGHT, 96, SIGHT),
                    q -> q.isAlive() && !q.isSpectator() && !q.isCreative() && members.contains(q.getUUID()));
            if (foes.isEmpty()) {
                if (++party.idle >= (party.cordon ? IDLE * 4 : IDLE)) dismiss(party);
                continue;
            }
            party.idle = 0;
            boolean atOutpost = false;
            for (CreatureEntity c : alive) {
                if (party.outpost != null && c.distanceToSqr(party.outpost.getCenter()) <= 36) atOutpost = true;
                LivingEntity target = c.getTarget();
                if (target == null || !target.isAlive() || !(target instanceof ServerPlayer tp) || !foes.contains(tp)) {
                    ServerPlayer nearest = null;
                    for (ServerPlayer f : foes) if (nearest == null || f.distanceToSqr(c) < nearest.distanceToSqr(c)) nearest = f;
                    // A strike makes for the outpost; its people are fought on the way.
                    if (party.outpost != null && nearest != null && nearest.distanceToSqr(c) > 16 * 16) {
                        c.setTarget(null);
                        if (c.getNavigation().isDone()) c.getNavigation().moveTo(party.outpost.getX() + 0.5, party.outpost.getY(), party.outpost.getZ() + 0.5, 1.1);
                    } else c.setTarget(nearest);
                }
            }
            if (atOutpost && ++party.strike >= STRIKE) plunder(server, party);
        }
    }

    /** A strike that reached the outpost: a quarter of the spice in its store is taken. Nothing else is touched, ever. */
    static void plunder(MinecraftServer server, Party party) {
        Data d = Data.get(server);
        int had = stored(server, party.town, party.planet);
        int took = dev.primordia.core.voyage.Threats.loss(had, 0, false, Deeds.topRank(server, party.town, p -> true)); // never more than a quarter, as at any colony
        d.stores.put(key(party.town, party.planet), new long[]{had - took, WorldClock.day(server)});
        d.setDirty();
        tell(server, party.town, Notify.Tone.DANGER, "voyage.empire.plundered", get(party.empire).map(Empire::name).orElse("?"), took);
        dismiss(party);
    }

    static void dismiss(Party party) {
        for (CreatureEntity c : party.members) {
            ours.get().remove(c.getUUID());
            if (!c.isRemoved()) c.discard();
        }
        parties.get().remove(party);
    }

    static void beaten(MinecraftServer server, @javax.annotation.Nullable ServerLevel level, Party party) {
        parties.get().remove(party);
        for (CreatureEntity c : party.members) ours.get().remove(c.getUUID());
        if (party.job != null) { // raised for a job: beating it is the job's, and no war's
            JobDeeds.beaten(server, party.town, party.job);
            return;
        }
        Empire e = get(party.empire).orElse(null);
        Town town = dev.primordia.neoforge.civ.TownSavedData.get(server).get(party.town).orElse(null);
        if (e == null || town == null) return;
        Data d = Data.get(server);
        List<UUID> members = RivalCities.members(server, town);
        List<ServerPlayer> there = level == null ? List.of() : level.getEntitiesOfClass(ServerPlayer.class, new AABB(party.anchor).inflate(SIGHT, 96, SIGHT),
                q -> members.contains(q.getUUID()));
        EmpireHails.post(there, e.core() ? DeedEvent.GLOAM_BEATEN : DeedEvent.WAR_PARTY_BEATEN, party.empire);
        EmpireRealms.Data realms = EmpireRealms.Data.get(server);
        realms.wins.merge(party.town.toString(), 1, Integer::sum);
        realms.setDirty();
        if (party.cordon) {
            d.cordonDay.put(party.town, WorldClock.day(server));
            d.setDirty();
            tell(server, party.town, Notify.Tone.NEWS, "voyage.empire.cordon_broken", e.name());
            for (ServerPlayer q : there) if (d.cordonFirsts.add(q.getUUID())) Progression.giveDna(q, EmpireRules.CORDON_DNA, "breaking the cordon at the Kiln");
            return;
        }
        int n = d.beaten.merge(key(party.town, party.empire), 1, Integer::sum);
        d.setDirty();
        Standing.feel(server, party.town, party.empire, EmpireDeeds.BEAT_THEM);
        // Their enemies are glad of it.
        for (String other : EmpireRealms.realms(server).keySet())
            if (!other.equals(party.empire) && between(server, other, party.empire) == Stance.WAR
                    && Relations.ledger(server).known(Side.town(party.town), Empire.side(other))) Standing.feel(server, party.town, other, EmpireDeeds.SHARED_ENEMY);
        if (!EmpireRules.suesForPeace(e, n) || !EmpireDeals.sues(party.town, party.empire, e, n, server)) {
            tell(server, party.town, Notify.Tone.NEWS, e.core() ? "voyage.empire.party_beaten_gloam" : "voyage.empire.party_beaten", e.name(), n, EmpireRules.PARTIES_TO_PEACE);
            return;
        }
        // It sues for peace with a sum of its own: the town answers on the call.
        EmpireDeals.offerToSue(server, party.town, party.empire, e, party.planet);
    }

    /**
     * A town takes the peace an empire sued for: it pays its sum and a tribute of spice to the pilot who took it, and
     * cedes a star. The star is part of the treaty, so peace wipes that grudge too.
     */
    static void suedPeace(MinecraftServer server, UUID town, String empireId, String planet, ServerPlayer to, int sum) {
        Empire e = get(empireId).orElse(null);
        if (e == null || relation(server, town, empireId).stance() != Stance.WAR) return;
        Data d = Data.get(server);
        record Party(UUID town, String empire, String planet) {}
        Party party = new Party(town, empireId, planet);
        List<ServerPlayer> there = List.of(to);
        EmpireHails.cede(server, party.town, party.empire, party.planet);
        Side a = Side.town(party.town), b = Empire.side(party.empire);
        Standing.bond(server, party.town, party.empire); // anything changed from outside is taken in before the slate is wiped
        Relation r = Relations.get(server, a, b);
        Relations.restore(server, a, b, new Relation(r.meter(), Stance.NEUTRAL, WorldClock.now(server), r.giftDay(), r.giftsToday()));
        Standing.peace(server, party.town, party.empire);
        d.beaten.remove(key(party.town, party.empire));
        Spice s = tributeSpice(server, party.empire);
        if (!there.isEmpty()) give(there.get(0), item(s), EmpireRules.TRIBUTE_LOTS * SpiceRules.LOT);
        tell(server, party.town, Notify.Tone.NEWS, "voyage.empire.sued_for_peace", e.name(), EmpireRules.TRIBUTE_LOTS * SpiceRules.LOT, Component.translatable(item(s).getDescriptionId()));
        EmpireHails.post(EmpireHails.online(server, party.town), DeedEvent.PEACE_MADE, party.empire);
        if (sum > 0) Money.earn(to, sum, dev.primordia.core.money.MoneyRules.PEACE);
        Talks.callTown(server, party.town, party.empire, dev.primordia.core.voyage.talk.Calls.Kind.PEACE, "", 1);
    }

    // ---- an outpost's spice -----------------------------------------------------------------------------------

    /** Spice waiting in a town's outpost, by its key ({@link Outpost#key}: the planet's id for the first there). It gathers every dawn whether or not anyone is there. */
    public static int stored(MinecraftServer server, UUID town, String planetId) {
        Outpost o = Voyage.Data.get(server).outposts(town).get(planetId);
        if (o == null) return 0;
        long today = WorldClock.day(server);
        long[] s = Data.get(server).stores.get(key(town, planetId));
        // A new outpost starts gathering the day it is first looked at.
        if (s == null) {
            Data.get(server).stores.put(key(town, planetId), new long[]{0, today});
            Data.get(server).setDirty();
            return 0;
        }
        return SpiceRules.stored((int) s[0], today - s[1], Outposts.spiceADawn(server, o), ColonyRules.spiceRoom(o));
    }

    /** Sets what waits in a colony's store as of today. */
    public static void forTestsStored(MinecraftServer server, Outpost o, int n) {
        setStored(server, o, n);
    }

    static void setStored(MinecraftServer server, Outpost o, int n) {
        Data.get(server).stores.put(key(o.town(), o.key()), new long[]{Math.max(0, n), WorldClock.day(server)});
        Data.get(server).setDirty();
    }

    /** What a route gets for a lot at a planet's post today: 0 if the post's empire won't trade with the town, or doesn't buy that spice today. */
    static int routePays(MinecraftServer server, UUID town, String postPlanet, Spice s) {
        String empireId = postEmpire(server, postPlanet, town).orElse(null);
        if (empireId == null || !EmpireRules.trades(relation(server, town, empireId).stance())) return 0;
        int pays = pays(server, town, postPlanet, s);
        return pays == 0 ? 0 : SpiceRules.byRoute(pays);
    }

    /** A colony's route sells lots at a planet's post at {@link SpiceRules#BY_ROUTE} of the counter's price. The money, or 0 if it won't trade or doesn't buy that spice. */
    static int sellByRoute(MinecraftServer server, UUID town, String postPlanet, Spice s, int lots) {
        if (routePays(server, town, postPlanet, s) == 0) return 0; // this post doesn't buy it: the spice waits
        Data d = Data.get(server);
        int paid = 0;
        boolean haggler = Deeds.townHolds(server, town, dev.primordia.core.voyage.StagePower.SPICE_SAVANT); // only on what colonies make, so nothing bought can be sold back at a profit
        for (int i = 0; i < lots; i++) {
            paid += dev.primordia.core.voyage.StagePower.haggled(SpiceRules.byRoute(pays(server, town, postPlanet, s)), true, haggler);
            d.glut.put(key(postPlanet, s.id), new long[]{SpiceRules.glutAfterSale(glut(server, postPlanet, s), 1), WorldClock.day(server)});
        }
        d.setDirty();
        return paid;
    }

    /** A teammate at the Outpost block takes the spice it has gathered. */
    static void collect(ServerPlayer p, Outpost o) {
        Optional<Spice> s = Climates.spice(p.server, o.planet());
        int n = stored(p.server, o.town(), o.key());
        if (s.isEmpty() || n <= 0) return;
        setStored(p.server, o, 0);
        // Into the hold of their ship near by, as far as it fits; the rest to their pockets, since carrying is not selling.
        int left = Cargo.shipOf(p).map(ship -> Cargo.put(ship, item(s.get()), n)).orElse(n);
        give(p, item(s.get()), left);
        Notify.bar(p, Notify.Tone.NEWS, "voyage.spice.collected", n, Component.translatable(item(s.get()).getDescriptionId()));
    }

    // ---- dawn: the empires act on each other ------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        if (all().isEmpty()) return;
        Data d = Data.get(server);
        long today = WorldClock.day(server);
        if (d.lastDawn < 0) { d.lastDawn = today; d.setDirty(); return; }
        if (today <= d.lastDawn) return;
        long from = Math.max(d.lastDawn + 1, today - EmpirePolitics.CATCH_UP + 1);
        for (long day = from; day <= today; day++) dawn(server, day, day == today); // income and fading between empires once, not for each missed dawn
        d.lastDawn = today;
        d.setDirty();
    }

    /** One dawn of empire politics, and what it means for the towns that have chosen sides. The awake empires' turns follow, one a tick ({@link EmpireMinds}). */
    public static List<EmpirePolitics.Event> dawn(MinecraftServer server, long day) {
        return dawn(server, day, true);
    }

    static List<EmpirePolitics.Event> dawn(MinecraftServer server, long day, boolean upkeep) {
        Data d = Data.get(server);
        RelationsData rel = Relations.data(server);
        List<EmpirePolitics.Event> events = new ArrayList<>(EmpireMinds.dawn(server, day, upkeep));
        EmpireRealms.Data.get(server).setDirty();
        Standing.dawn(server);
        EmpireDeals.dawn(server);
        EmpireHails.dawn(server, day);
        Talks.dawn(server, events);
        rel.setDirty();
        happened(server, events, false);
        d.setDirty();
        return events;
    }

    /** What the empires did, told: the news, and what it means for towns that have chosen sides. Pleas go out here unless a dawn sends them. */
    static void happened(MinecraftServer server, List<EmpirePolitics.Event> events) {
        happened(server, events, true);
    }

    private static void happened(MinecraftServer server, List<EmpirePolitics.Event> events, boolean pleas) {
        if (events.isEmpty()) return;
        Data d = Data.get(server);
        if (pleas) Talks.pleas(server, events);
        for (EmpirePolitics.Event ev : events) {
            addNews(server, ev);
            if (ev.kind() == EmpirePolitics.Kind.RAID_WON || ev.kind() == EmpirePolitics.Kind.RAID_HELD) EmpireDeals.struck(server, ev.a(), ev.planet(), ev.kind() == EmpirePolitics.Kind.RAID_WON);
            String a = get(ev.a()).map(Empire::name).orElse(ev.a()), b = get(ev.b()).map(Empire::name).orElse(ev.b());
            switch (ev.kind()) {
                case WAR -> {
                    // Your ally's enemy cools toward you, unless nobody of your town is on (nothing hurts a town that is offline).
                    for (UUID town : alliesOf(server, ev.a())) { if (EmpireHails.online(server, town).isEmpty()) continue; Standing.feel(server, town, ev.b(), EmpireDeeds.ALLY_OF_ENEMY); tell(server, town, Notify.Tone.DANGER, "voyage.empire.news.ally_at_war", a, b); }
                    for (UUID town : alliesOf(server, ev.b())) { if (EmpireHails.online(server, town).isEmpty()) continue; Standing.feel(server, town, ev.a(), EmpireDeeds.ALLY_OF_ENEMY); tell(server, town, Notify.Tone.DANGER, "voyage.empire.news.ally_at_war", b, a); }
                }
                case RAID, RAID_WON -> {
                    // Allies take your side: an ally that strikes at your enemy is news, and if one of you saw it won, they are glad of you.
                    int star = EmpireLand.star(ev.planet());
                    String where = Galaxies.galaxy(server).star(star).map(Star::name).orElse("");
                    for (UUID town : alliesOf(server, ev.a())) {
                        List<ServerPlayer> on = EmpireHails.online(server, town);
                        if (on.isEmpty() || relation(server, town, ev.b()).stance() != Stance.WAR) continue;
                        if (ev.kind() == EmpirePolitics.Kind.RAID) tell(server, town, Notify.Tone.NEWS, "voyage.empire.news.ally_strikes", a, b, where);
                        else if (on.stream().anyMatch(p -> !p.isSpectator() && Galaxies.at(p).address() == star)) {
                            Standing.feel(server, town, ev.a(), EmpireDeeds.SHARED_ENEMY);
                            tell(server, town, Notify.Tone.NEWS, "voyage.empire.news.ally_won_seen", a, b, where);
                        }
                    }
                }
                case POST_TAKEN -> {
                    // The post changes hands: its envoy goes, and the new one steps out when someone next comes by.
                    Voyage.Site site = d.sites.get(ev.planet());
                    ServerLevel level = site == null ? null : Outposts.level(server, site.dim());
                    if (level != null && level.isLoaded(site.pos())) wakePost(level, ev.planet(), site.pos());
                }
                default -> { }
            }
        }
        d.setDirty();
    }

    // ---- building a post --------------------------------------------------------------------------------------

    /** Posts levelled by a Gravitation Wave, by planet, with the day they may stand again. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<String, Long>> levelled = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: a restart is a day's work for the empire

    /** The planets whose empire posts stand within this many blocks of a place, nearest first. */
    static List<String> postsNear(ServerLevel level, BlockPos at, int reach) {
        List<Map.Entry<String, Voyage.Site>> near = new ArrayList<>();
        for (var x : Data.get(level.getServer()).sites.entrySet()) {
            Voyage.Site site = x.getValue();
            if (site.dim().equals(Planets.dim(level)) && site.pos().distSqr(at) <= (double) reach * reach && postEmpire(level.getServer(), x.getKey()).isPresent()) near.add(x);
        }
        near.sort(java.util.Comparator.comparingDouble(x -> x.getValue().pos().distSqr(at)));
        return near.stream().map(Map.Entry::getKey).toList();
    }

    /**
     * Spore's Gravitation Wave on a post: its pavilion comes down, block by block as {@link #build} set them and only
     * where the block is still the one it set, with its Trade Post and envoy. The paved floor stays, since the ground
     * under it was the planet's. It stands again the next day. Returns whether anything came down.
     */
    static boolean level(ServerLevel level, String planetId) {
        Voyage.Site site = Data.get(level.getServer()).sites.get(planetId);
        if (site == null || !level.isLoaded(site.pos()) || !level.getBlockState(site.pos()).is(TRADE_POST.get())) return false;
        BlockPos at = site.pos();
        int r = 3;
        java.util.function.Predicate<BlockState> built = s -> s.is(Blocks.STRIPPED_SPRUCE_LOG) || s.is(net.minecraft.tags.BlockTags.WOOL) || s.is(net.minecraft.tags.BlockTags.WOOL_CARPETS)
                || s.is(Blocks.LANTERN) || s.is(TRADE_POST.get());
        List<BlockPos> spots = new ArrayList<>();
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (Math.abs(x) == r && Math.abs(z) == r) for (int up = 0; up < 3; up++) spots.add(at.offset(x, up, z));
            spots.add(at.offset(x, 3, z));
            if (Math.max(Math.abs(x), Math.abs(z)) == 1) spots.add(at.offset(x, 0, z));
        }
        spots.add(at.above(4));
        spots.add(at.above(2));
        spots.add(at);
        for (BlockPos b : spots) if (built.test(level.getBlockState(b))) {
            level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, level.getBlockState(b)), b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.1);
            level.setBlock(b, Blocks.AIR.defaultBlockState(), 3);
        }
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(at).inflate(12, 8, 12), c -> planetId.equals(c.getPersistentData().getString(TAG_ENVOY)))) c.discard();
        levelled.get().put(planetId, WorldClock.day(level.getServer()) + 1);
        return true;
    }

    /** A player is near a post's place: the pavilion is built if it isn't there, and the right envoy stands at it. */
    public static void wakePost(ServerLevel level, String planetId, BlockPos at) {
        MinecraftServer server = level.getServer();
        String empireId = postEmpire(server, planetId).orElse(null);
        Empire e = empireId == null ? null : get(empireId).orElse(null);
        if (e == null) return;
        Data d = Data.get(server);
        if (levelled.get().getOrDefault(planetId, Long.MIN_VALUE) > WorldClock.day(server)) return; // levelled by a Wave: back tomorrow
        if (!level.getBlockState(at).is(TRADE_POST.get())) {
            build(level, at, e.colour());
            d.sites.put(planetId, new Voyage.Site(Planets.dim(level), at));
            d.setDirty();
        }
        boolean present = false;
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(at).inflate(12, 8, 12), c -> c.getPersistentData().contains(TAG_ENVOY))) {
            if (c.getPersistentData().getString("PrimordiaEnvoyOf").equals(empireId) && c.isAlive()) present = true;
            else c.discard();
        }
        if (present) return;
        CreatureEntity envoy = Primordia.CREATURE.get().create(level);
        if (envoy == null) return;
        envoy.setGenome(EmpireRealms.body(level, empireId));
        envoy.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 2.5, 180, 0);
        envoy.setNoAi(true);
        envoy.setInvulnerable(true);
        envoy.setPersistenceRequired();
        envoy.getPersistentData().putString(TAG_ENVOY, planetId);
        envoy.getPersistentData().putString("PrimordiaEnvoyOf", empireId);
        envoy.setCustomName(Notify.text("voyage.empire.envoy_name", e.name()));
        level.addFreshEntity(envoy);
    }

    static DyeColor dye(int rgb) {
        DyeColor best = DyeColor.WHITE;
        long bestD = Long.MAX_VALUE;
        for (DyeColor c : DyeColor.values()) {
            int t = c.getTextureDiffuseColor();
            long dr = ((t >> 16) & 255) - ((rgb >> 16) & 255), dg = ((t >> 8) & 255) - ((rgb >> 8) & 255), db = (t & 255) - (rgb & 255);
            long dist = dr * dr + dg * dg + db * db;
            if (dist < bestD) { bestD = dist; best = c; }
        }
        return best;
    }

    /**
     * The pavilion: a paved floor, four posts, an awning in the empire's colour and the Trade Post under it. Never
     * replaces anything but air and loose cover.
     */
    static void build(ServerLevel level, BlockPos at, int colour) {
        DyeColor dye = dye(colour);
        BlockState floor = Blocks.SMOOTH_STONE.defaultBlockState(), post = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
        BlockState awning = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(dye.getName() + "_wool")).defaultBlockState();
        BlockState rug = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(dye.getName() + "_carpet")).defaultBlockState();
        int r = 3;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            BlockPos ground = at.offset(x, -1, z);
            level.setBlock(ground, floor, 3);
            for (int below = 1; below <= 4 && level.getBlockState(ground.below(below)).canBeReplaced(); below++) level.setBlock(ground.below(below), floor, 3);
            for (int up = 1; up <= 5; up++) if (!level.getBlockState(ground.above(up)).isAir()) level.setBlock(ground.above(up), Blocks.AIR.defaultBlockState(), 3);
            boolean corner = Math.abs(x) == r && Math.abs(z) == r;
            if (corner) for (int up = 0; up < 3; up++) level.setBlock(at.offset(x, up, z), post, 3);
            level.setBlock(at.offset(x, 3, z), awning, 3);
            if (!corner && Math.max(Math.abs(x), Math.abs(z)) == 1) level.setBlock(at.offset(x, 0, z), rug, 3);
        }
        level.setBlock(at.above(4), awning, 3);
        level.setBlock(at.above(2), Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true), 3);
        level.setBlock(at, TRADE_POST.get().defaultBlockState(), 3);
    }

    /** The Trade Post: using it speaks to the envoy who keeps it. */
    public static class TradePostBlock extends Block {
        public static final MapCodec<TradePostBlock> CODEC = simpleCodec(TradePostBlock::new);
        static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 14, 14);

        public TradePostBlock(Properties props) {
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

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && level instanceof ServerLevel sl)
                Data.get(p.server).planetOfPost(Planets.dim(sl), pos).ifPresent(planet -> open(p, planet));
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    // ---- saving -----------------------------------------------------------------------------------------------

    static CompoundTag writeEvent(EmpirePolitics.Event ev) {
        CompoundTag t = new CompoundTag();
        t.putString("Kind", ev.kind().name());
        t.putString("A", ev.a());
        t.putString("B", ev.b());
        t.putString("Planet", ev.planet());
        t.putLong("Day", ev.day());
        return t;
    }

    public static Optional<EmpirePolitics.Event> readEvent(CompoundTag t) {
        try {
            return Optional.of(new EmpirePolitics.Event(EmpirePolitics.Kind.valueOf(t.getString("Kind")), t.getString("A"), t.getString("B"), t.getString("Planet"), t.getLong("Day")));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * World data {@code primordia_empires}: who runs each Trade Post and where it stands, each post's glut, each
     * town's dealings (stock bought today, war parties beaten, spice stores, gifts had), and the news.
     */
    public static final class Data extends SavedData {
        public static final String NAME = "primordia_empires";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<String, String> owners = new LinkedHashMap<>();
        final Map<String, Voyage.Site> sites = new LinkedHashMap<>();
        /** planet|spice to lots sold lately and the day that was counted. */
        final Map<String, long[]> glut = new LinkedHashMap<>();
        /** town|planet to the day and the lots bought that day. */
        final Map<String, long[]> stock = new LinkedHashMap<>();
        /** town|planet to the spice in the outpost's store and the day that was counted. */
        final Map<String, long[]> stores = new LinkedHashMap<>();
        /** town|empire to war parties beaten in this war. */
        final Map<String, Integer> beaten = new LinkedHashMap<>();
        /** player|planet|empire to the day a war party last met them there. */
        final Map<String, Long> partyDay = new LinkedHashMap<>();
        /** town to the day it last broke the cordon. */
        final Map<UUID, Long> cordonDay = new LinkedHashMap<>();
        final Set<UUID> cordonFirsts = new LinkedHashSet<>();
        final Map<UUID, Set<String>> firstSales = new LinkedHashMap<>();
        /** town|empire for each ally's gift already given. */
        final Set<String> allyGifts = new LinkedHashSet<>();
        final List<EmpirePolitics.Event> news = new ArrayList<>();
        long lastDawn = -1;

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        public Optional<Voyage.Site> site(String planet) {
            return Optional.ofNullable(sites.get(planet));
        }

        Optional<String> planetOfPost(String dim, BlockPos pos) {
            for (var e : sites.entrySet()) if (e.getValue().dim().equals(dim) && e.getValue().pos().equals(pos)) return Optional.of(e.getKey());
            return Optional.empty();
        }

        public List<EmpirePolitics.Event> news() {
            return List.copyOf(news);
        }

        public Set<String> firstSales(UUID player) {
            return firstSales.getOrDefault(player, Set.of());
        }

        public int beaten(UUID town, String empire) {
            return beaten.getOrDefault(key(town, empire), 0);
        }

        private static CompoundTag pairs(Map<String, long[]> m) {
            CompoundTag t = new CompoundTag();
            m.forEach((k, v) -> t.putLongArray(k, v));
            return t;
        }

        private static void pairs(CompoundTag t, Map<String, long[]> into) {
            for (String k : t.getAllKeys()) if (t.getLongArray(k).length == 2) into.put(k, t.getLongArray(k));
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            CompoundTag o = new CompoundTag();
            owners.forEach(o::putString);
            tag.put("Owners", o);
            CompoundTag s = new CompoundTag();
            sites.forEach((planet, site) -> {
                CompoundTag e = new CompoundTag();
                e.putString("Dim", site.dim());
                e.putLong("Pos", site.pos().asLong());
                s.put(planet, e);
            });
            tag.put("Sites", s);
            tag.put("Glut", pairs(glut));
            tag.put("Stock", pairs(stock));
            tag.put("Stores", pairs(stores));
            CompoundTag b = new CompoundTag();
            beaten.forEach(b::putInt);
            tag.put("Beaten", b);
            CompoundTag pd = new CompoundTag();
            partyDay.forEach(pd::putLong);
            tag.put("PartyDay", pd);
            CompoundTag cd = new CompoundTag();
            cordonDay.forEach((town, day) -> cd.putLong(town.toString(), day));
            tag.put("CordonDay", cd);
            ListTag cf = new ListTag();
            for (UUID u : cordonFirsts) cf.add(StringTag.valueOf(u.toString()));
            tag.put("CordonFirsts", cf);
            CompoundTag fs = new CompoundTag();
            firstSales.forEach((player, set) -> {
                ListTag l = new ListTag();
                for (String x : set) l.add(StringTag.valueOf(x));
                fs.put(player.toString(), l);
            });
            tag.put("FirstSales", fs);
            ListTag ag = new ListTag();
            for (String x : allyGifts) ag.add(StringTag.valueOf(x));
            tag.put("AllyGifts", ag);
            ListTag n = new ListTag();
            for (EmpirePolitics.Event ev : news) n.add(writeEvent(ev));
            tag.put("News", n);
            tag.putLong("LastDawn", lastDawn);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.EMPIRES);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.EMPIRES);
            Data d = new Data();
            CompoundTag o = tag.getCompound("Owners");
            for (String k : o.getAllKeys()) d.owners.put(k, o.getString(k));
            CompoundTag s = tag.getCompound("Sites");
            for (String k : s.getAllKeys()) d.sites.put(k, new Voyage.Site(s.getCompound(k).getString("Dim"), BlockPos.of(s.getCompound(k).getLong("Pos"))));
            pairs(tag.getCompound("Glut"), d.glut);
            pairs(tag.getCompound("Stock"), d.stock);
            pairs(tag.getCompound("Stores"), d.stores);
            CompoundTag b = tag.getCompound("Beaten");
            for (String k : b.getAllKeys()) d.beaten.put(k, b.getInt(k));
            CompoundTag pd = tag.getCompound("PartyDay");
            for (String k : pd.getAllKeys()) d.partyDay.put(k, pd.getLong(k));
            CompoundTag cd = tag.getCompound("CordonDay");
            for (String k : cd.getAllKeys()) d.cordonDay.put(UUID.fromString(k), cd.getLong(k));
            for (Tag t : tag.getList("CordonFirsts", Tag.TAG_STRING)) d.cordonFirsts.add(UUID.fromString(t.getAsString()));
            CompoundTag fs = tag.getCompound("FirstSales");
            for (String k : fs.getAllKeys()) {
                Set<String> set = d.firstSales.computeIfAbsent(UUID.fromString(k), q -> new LinkedHashSet<>());
                for (Tag t : fs.getList(k, Tag.TAG_STRING)) set.add(t.getAsString());
            }
            for (Tag t : tag.getList("AllyGifts", Tag.TAG_STRING)) d.allyGifts.add(t.getAsString());
            for (Tag t : tag.getList("News", Tag.TAG_COMPOUND)) readEvent((CompoundTag) t).ifPresent(d.news::add);
            d.lastDawn = tag.contains("LastDawn") ? tag.getLong("LastDawn") : -1;
            return d;
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static Optional<Party> forTestsMuster(ServerPlayer p, ServerLevel level, String empireId, String planetId, boolean cordon, BlockPos anchor) {
        Town town = Voyage.town(p).orElseThrow();
        Empire e = get(empireId).orElseThrow();
        return muster(p, level, town, empireId, e, planetId, ring(planetId), cordon, anchor);
    }

    public static Optional<Party> forTestsJobParty(String job) {
        return parties.get().stream().filter(x -> job.equals(x.job)).findFirst();
    }

    public static List<CreatureEntity> forTestsMembers(Party party) {
        return party.members;
    }

    public static void forTestsStep(MinecraftServer server) {
        step(server);
    }

    public static void forTestsCollect(ServerPlayer p, Outpost o) {
        collect(p, o);
    }

    /** Sends every war party home at once, with nothing won or lost (the Test menu's clean up). */
    static int callOff() {
        List<Party> all = List.copyOf(parties.get());
        all.forEach(Empires::dismiss);
        return all.size();
    }

    /** Drops everything a test's town and player did, and any war party still standing. */
    public static void forTestsForget(MinecraftServer server, UUID town, UUID player) {
        for (Party party : List.copyOf(parties.get())) if (party.town.equals(town)) dismiss(party);
        Data d = Data.get(server);
        String t = town.toString(), pl = player.toString();
        d.stock.keySet().removeIf(k -> k.startsWith(t));
        d.stores.keySet().removeIf(k -> k.startsWith(t));
        d.beaten.keySet().removeIf(k -> k.startsWith(t));
        d.allyGifts.removeIf(k -> k.startsWith(t));
        d.partyDay.keySet().removeIf(k -> k.startsWith(pl));
        d.cordonDay.remove(town);
        d.cordonFirsts.remove(player);
        d.firstSales.remove(player);
        Relations.forget(server, Side.town(town));
        d.setDirty();
    }

    /** Makes an outpost's spice store {@code days} dawns older, as if that long had passed. */
    public static void forTestsAgeStore(MinecraftServer server, UUID town, String planetId, int days) {
        long[] st = Data.get(server).stores.get(key(town, planetId));
        if (st != null) st[1] -= days;
    }

    /** A post's place in the data, with no pavilion. */
    public static void forTestsPost(ServerLevel level, String planetId, BlockPos at) {
        Data.get(level.getServer()).sites.put(planetId, new Voyage.Site(Planets.dim(level), at));
    }

    /** Lets a post levelled by a Wave stand again at once. */
    public static void forTestsUnlevel(MinecraftServer server) {
        levelled.get().clear();
    }

    /** Takes a test's Trade Post away again: its block, its envoy and its place in the data. */
    public static void forTestsRemovePost(ServerLevel level, String planetId, BlockPos at) {
        Data d = Data.get(level.getServer());
        Voyage.Site site = d.sites.get(planetId);
        if (site != null && site.pos().equals(at)) d.sites.remove(planetId);
        level.getEntitiesOfClass(CreatureEntity.class, new AABB(at).inflate(12, 8, 12), c -> c.getPersistentData().contains(TAG_ENVOY)).forEach(CreatureEntity::discard);
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(3, 4, 3))) level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState());
    }

    /** Clears the glut at a planet's post, so a test's prices don't depend on another test's sales. */
    public static void forTestsClearGlut(MinecraftServer server, String planetId) {
        Data.get(server).glut.keySet().removeIf(k -> k.startsWith(planetId + "|"));
    }
}
