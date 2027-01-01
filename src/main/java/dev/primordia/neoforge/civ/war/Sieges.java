package dev.primordia.neoforge.civ.war;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.AtlasView;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.war.AssaultEnd;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.BlockadeRules;
import dev.primordia.core.civ.war.EngineRules;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.Walls;
import dev.primordia.core.companion.ChampionRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Opinions;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The Force route's siege (docs/sieges.md): a War Banner declares by day. On a city no other town holds the town then
 * sounds the assault itself, and {@link Storm} says how gates and the square are taken. In a war between towns the old
 * rules hold (civilization-win-routes.md section 4), as follows. At dusk the city's gates shut and its garrison takes the
 * wall, the gates and the square. Break a gate (on foot, with a ram, or at the winch), hold the square until the meter fills, beat the chief by the bell and hold the bell rope: the city joins as
 * Occupied. Dawn ends the night; half the meter is kept while the banner stands. City folk go down, and in a siege of a rival city some of its troops are
 * dead when it is over ({@link CityTroops}). {@link Blockade} is what the camp does between assaults, {@link HeldCities} what comes after a win.
 */
public final class Sieges {
    private Sieges() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredBlock<WarBannerBlock> WAR_BANNER = BLOCKS.register("war_banner",
            () -> new WarBannerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(1.5f, 3_600_000f).sound(SoundType.WOOD)
                    .noOcclusion().pushReaction(PushReaction.BLOCK)));
    public static final DeferredItem<BlockItem> WAR_BANNER_ITEM = ITEMS.register("war_banner",
            () -> new BlockItem(WAR_BANNER.get(), new Item.Properties().stacksTo(1)));
    /** The bars a city drops across its gateways while besieged. Walls and gates never break: a gate opens. */
    public static final DeferredBlock<Block> CITY_GATE = BLOCKS.register("city_gate",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3_600_000f).sound(SoundType.CHAIN)
                    .noLootTable().pushReaction(PushReaction.BLOCK)));

    public static final String GUARD = "guard", MILITIA = "militia", HONOUR = "honour";
    static final int SECOND = SiegeRules.SECOND;
    /** Attackers count from this far outside the city's footprint. */
    static final int AREA = 24;

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Night>> nights = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: tonight's guards and bar; its progress is saved in Nights

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
                e.accept(WAR_BANNER_ITEM.get());
            }
        });
        CityEngines.register(modBus);
        SiegeCamp.register(modBus);
        Climbs.register();
        SiegeGround.register();
        Storm.register();
        Stormers.register();
        Machines.register();
        WorldClock.every(SECOND, Sieges::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Sieges::chiefYields);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, CityGuards::softenBlow);
        NeoForge.EVENT_BUS.addListener(Sieges::breakBanner);
        // The vehicles: a crewed ram at a gate in a war between towns, a boat's at a harbour chain, a catapult stone on a wall post.
        NeoForge.EVENT_BUS.addListener((dev.primordia.api.event.VehicleEvent.RamAtGate e) -> {
            if (e.getVehicle().getServer() != null && rams(e.getVehicle(), e.getCity())) ramAtGate(e.getVehicle().getServer(), e.getCity(), e.getGate(), dev.primordia.neoforge.civ.vehicle.Drivers.ramming(e.getVehicle()));
        });
        NeoForge.EVENT_BUS.addListener((dev.primordia.api.event.VehicleEvent.CatapultHit e) -> {
            if (e.getVehicle().level() instanceof ServerLevel l) catapultHit(l, e.getCity(), e.getPost(), e.getVehicle().getFirstPassenger() instanceof LivingEntity crew ? crew : null);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> stopping(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> restore(e.getServer()));
    }

    // ---- the saved sieges --------------------------------------------------------------------------------------------

    /** One siege: who besieges whom, where the banner stands, and how far it has got. */
    public static final class Siege {
        public final UUID city, town;
        public final String dim;
        public final BlockPos banner;
        SiegeRules.Phase phase = SiegeRules.Phase.DECLARED;
        double meter;
        final double[] gates = new double[4];
        final boolean[] open = new boolean[4];
        int nights;
        /** The day the banner went up, and the last day a member of the town that holds the city was online at midday (for a war between towns). */
        long declaredDay, seenDay = -1;
        /** Until when a Dark Sky keeps the guards and engines still ({@link SiegeActs}). */
        long darkUntil;
        /** Its engines and vehicles stand still until then: a Dead Calm. */
        long calmUntil;
        /** Begun in a war between towns, for a city the other one held. */
        boolean war;
        /** The city's engines that have been hit, by place ({@link EngineRules.Place#key}); the rest are whole. */
        final Map<String, EngineRules.State> engines = new LinkedHashMap<>();

        /** The vehicles that came first, up to {@link dev.primordia.core.civ.vehicle.SiegeHooks#WAR_PARTY_VEHICLES}; memory-only, they join again as they work. */
        final java.util.Set<UUID> party = new java.util.LinkedHashSet<>();
        /** What the camp's crews are assembling. */
        final List<SiegeCamp.Build> builds = new ArrayList<>();

        /** Whether the water round the city has been looked at, and the harbour it makes, if any. */
        boolean surveyed;
        dev.primordia.core.civ.war.HarbourRules.Harbour harbour;

        /** Of a siege under {@link dev.primordia.core.civ.war.AssaultRules}: ticks the camp has stood, and ticks until it has gathered again after an assault that failed (memory-only: a world that opens finds it gathered). */
        int camp, gathers;
        /** What the camp's catapults have shot out of the walls, 0 to 1. */
        double walls;
        /** Since the last dawn: ticks the camp stood, and ticks of those somebody was there. */
        int stood, manned;
        /** For how many days the city has food, and for how many it had as the siege began. */
        int food = BlockadeRules.HOLDS, holds = BlockadeRules.HOLDS;
        /** What it lives on, whether its tunnel still brings food in, for how long somebody has dug for that in the camp, and whether the last dawn cost it nothing. */
        dev.primordia.core.civ.war.Larder larder = dev.primordia.core.civ.war.Larder.STORES;
        boolean tunnel, spared;
        int dug;
        /** Dawns in a row that found the city shut in and its store empty. */
        int empty;
        /** Ticks the camp has been at work with its catapults. */
        int bombard;
        /** Where its walls have broken open, or null. */
        @javax.annotation.Nullable
        Breaches.Breach breach;
        /** The second one, on the gate's other side, and how much of what that takes the walls have taken since the first, 0 to 1. */
        @javax.annotation.Nullable
        Breaches.Breach breach2;
        double more;

        /** Where its walls have broken open. */
        List<Breaches.Breach> gaps() {
            return breach == null ? List.of() : breach2 == null ? List.of(breach) : List.of(breach, breach2);
        }
        /** The army that is out on a sally ({@link RivalArmies}). */
        @javax.annotation.Nullable
        UUID sally;
        /** Who leads it: whoever planted the banner, and then whoever sounded the last assault. What becomes of the city is theirs to say. */
        @javax.annotation.Nullable
        UUID led;
        /** What the camp has done to the city so far, in words. */
        public String forTestsState() {
            return "walls " + walls + ", food " + food + " of " + holds + ", empty " + empty + ", bombard " + bombard + (breach == null ? "" : ", a breach by the " + breach.gate() + " gate") + (sally == null ? ", no sally" : ", a sally");
        }

        /** Where its wall is climbed in this assault (memory-only). */
        final List<Climbs.Climb> climbs = new ArrayList<>();
        /** Materials the town still gets back for the ladders it had at the wall, from before creatures climbed by themselves. */
        int owed;

        EngineRules.State engine(String key) {
            return engines.getOrDefault(key, EngineRules.State.FRESH);
        }

        void setEngine(String key, EngineRules.State state) {
            if (state.equals(EngineRules.State.FRESH)) engines.remove(key);
            else engines.put(key, state);
        }

        Siege(UUID city, UUID town, String dim, BlockPos banner) {
            this.city = city;
            this.town = town;
            this.dim = dim;
            this.banner = banner.immutable();
        }

        public SiegeRules.Phase phase() {
            return phase;
        }

        public double meter() {
            return meter;
        }

        public double gate(SiegeRules.Gate g) {
            return gates[g.ordinal()];
        }

        public boolean open(SiegeRules.Gate g) {
            return open[g.ordinal()];
        }

        /** Whether there is a way through the walls: a gate that is open, or a breach. */
        public boolean wayIn() {
            return breach != null || anyOpen(open);
        }

        public int nights() {
            return nights;
        }

        public boolean fighting() {
            return phase != SiegeRules.Phase.DECLARED;
        }
    }

    /** Vehicles a town's siege camps are assembling now. */
    public static int assembling(MinecraftServer server, UUID town) {
        int n = 0;
        for (Siege s : Data.get(server).sieges.values()) if (town.equals(s.town)) for (SiegeCamp.Build b : s.builds) if (b.design() != null) n++;
        return n;
    }

    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<UUID, Siege> sieges = new LinkedHashMap<>();
        /** What a siege that is over has left of a city's walls to mend: the share lost, and the day it ended. */
        record Worn(double lost, long day) {}

        private final Map<UUID, Worn> worn = new LinkedHashMap<>();

        /** What a city's walls lack on a day. */
        double worn(UUID city, long day) {
            Worn w = worn.get(city);
            return w == null ? 0 : BlockadeRules.mended(w.lost, day - w.day);
        }

        void wear(UUID city, double lost, long day) {
            worn.values().removeIf(w -> BlockadeRules.mended(w.lost, day - w.day) <= 0);
            if (lost > 0) worn.put(city, new Worn(lost, day)); else worn.remove(city);
            setDirty();
        }

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_sieges");
        }

        public Optional<Siege> on(UUID city) {
            return Optional.ofNullable(sieges.get(city));
        }

        public List<Siege> all() {
            return List.copyOf(sieges.values());
        }

        void put(Siege s) {
            sieges.put(s.city, s);
            setDirty();
        }

        void remove(UUID city) {
            if (sieges.remove(city) != null) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag l = new ListTag();
            for (Siege s : sieges.values()) {
                CompoundTag t = new CompoundTag();
                t.putUUID("City", s.city);
                t.putUUID("Town", s.town);
                t.putString("Dim", s.dim);
                t.put("Banner", NbtUtils.writeBlockPos(s.banner));
                t.putString("Phase", s.phase.name());
                t.putDouble("Meter", s.meter);
                for (SiegeRules.Gate g : SiegeRules.Gate.values()) {
                    t.putDouble("Gate" + g.name(), s.gates[g.ordinal()]);
                    t.putBoolean("Open" + g.name(), s.open[g.ordinal()]);
                }
                t.putInt("Nights", s.nights);
                t.putLong("Declared", s.declaredDay);
                t.putLong("Seen", s.seenDay);
                if (s.war) t.putBoolean("War", true);
                if (s.darkUntil > 0) t.putLong("DarkUntil", s.darkUntil);
                if (s.calmUntil > 0) t.putLong("CalmUntil", s.calmUntil);
                ListTag engines = new ListTag();
                s.engines.forEach((key, state) -> {
                    CompoundTag e = new CompoundTag();
                    e.putString("At", key);
                    e.putInt("Hits", state.hits());
                    e.putLong("SilentUntil", state.silentUntil());
                    e.putInt("Mended", state.mended());
                    engines.add(e);
                });
                t.put("Engines", engines);
                t.put("Builds", SiegeCamp.save(s.builds));
                if (s.camp > 0) t.putInt("Camp", s.camp);
                if (s.walls > 0) t.putDouble("Walls", s.walls);
                if (s.stood > 0) t.putIntArray("Stood", new int[]{s.stood, s.manned});
                if (s.bombard > 0) t.putInt("Bombard", s.bombard);
                if (s.empty > 0) t.putInt("Empty", s.empty);
                t.putIntArray("Food", new int[]{s.food, s.holds});
                if (s.larder != dev.primordia.core.civ.war.Larder.STORES) t.putString("Larder", s.larder.id());
                if (s.tunnel) t.putIntArray("Tunnel", new int[]{s.dug, s.spared ? 1 : 0});
                if (s.breach != null) t.put("Breach", Breaches.save(s.breach));
                if (s.breach2 != null) t.put("Breach2", Breaches.save(s.breach2));
                if (s.more > 0) t.putDouble("More", s.more);
                if (s.sally != null) t.putUUID("Sally", s.sally);
                if (s.led != null) t.putUUID("Led", s.led);
                if (s.owed > 0) t.putInt("Owed", s.owed);
                if (s.surveyed) t.putIntArray("Harbour", s.harbour == null ? new int[0] : new int[]{s.harbour.gate().ordinal(), s.harbour.docks(), s.harbour.quay()});
                l.add(t);
            }
            tag.put("Sieges", l);
            ListTag walls = new ListTag();
            worn.forEach((city, w) -> {
                CompoundTag t = new CompoundTag();
                t.putUUID("City", city);
                t.putDouble("Lost", w.lost);
                t.putLong("Day", w.day);
                walls.add(t);
            });
            tag.put("Worn", walls);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.SIEGES);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.SIEGES);
            Data d = new Data();
            for (Tag x : tag.getList("Worn", Tag.TAG_COMPOUND)) if (x instanceof CompoundTag t && t.hasUUID("City")) d.worn.put(t.getUUID("City"), new Worn(Math.max(0, Math.min(1, t.getDouble("Lost"))), t.getLong("Day")));
            for (Tag x : tag.getList("Sieges", Tag.TAG_COMPOUND)) {
                CompoundTag t = (CompoundTag) x;
                Optional<BlockPos> banner = NbtUtils.readBlockPos(t, "Banner");
                if (banner.isEmpty()) continue;
                Siege s = new Siege(t.getUUID("City"), t.getUUID("Town"), t.getString("Dim"), banner.get());
                try {
                    s.phase = SiegeRules.Phase.valueOf(t.getString("Phase"));
                } catch (IllegalArgumentException e) {
                    s.phase = SiegeRules.Phase.DECLARED;
                }
                s.meter = t.getDouble("Meter");
                for (SiegeRules.Gate g : SiegeRules.Gate.values()) {
                    s.gates[g.ordinal()] = t.getDouble("Gate" + g.name());
                    s.open[g.ordinal()] = t.getBoolean("Open" + g.name());
                }
                s.nights = t.getInt("Nights");
                s.declaredDay = t.getLong("Declared");
                s.war = t.getBoolean("War");
                s.darkUntil = t.getLong("DarkUntil");
                s.calmUntil = t.getLong("CalmUntil");
                if (t.contains("Seen")) s.seenDay = t.getLong("Seen");
                for (Tag y : t.getList("Engines", Tag.TAG_COMPOUND)) {
                    CompoundTag e = (CompoundTag) y;
                    s.setEngine(e.getString("At"), new EngineRules.State(e.getInt("Hits"), e.getLong("SilentUntil"), e.getInt("Mended")));
                }
                s.builds.addAll(SiegeCamp.load(t.getList("Builds", Tag.TAG_COMPOUND)));
                s.camp = t.getInt("Camp");
                s.walls = Math.max(0, Math.min(1, t.getDouble("Walls")));
                int[] stood = t.getIntArray("Stood");
                if (stood.length == 2) {
                    s.stood = stood[0];
                    s.manned = stood[1];
                }
                s.bombard = t.getInt("Bombard");
                s.empty = t.getInt("Empty");
                s.larder = dev.primordia.core.civ.war.Larder.parse(t.getString("Larder"));
                int[] tunnel = t.getIntArray("Tunnel");
                if (s.tunnel = tunnel.length == 2) {
                    s.dug = tunnel[0];
                    s.spared = tunnel[1] == 1;
                }
                int[] food = t.getIntArray("Food");
                if (food.length == 2) {
                    s.food = food[0];
                    s.holds = food[1];
                }
                if (t.contains("Breach", Tag.TAG_COMPOUND)) s.breach = Breaches.load(t.getCompound("Breach"), registries.lookupOrThrow(Registries.BLOCK)).orElse(null);
                if (t.contains("Breach2", Tag.TAG_COMPOUND)) s.breach2 = Breaches.load(t.getCompound("Breach2"), registries.lookupOrThrow(Registries.BLOCK)).orElse(null);
                s.more = Math.max(0, Math.min(1, t.getDouble("More")));
                if (t.hasUUID("Sally")) s.sally = t.getUUID("Sally");
                if (t.hasUUID("Led")) s.led = t.getUUID("Led");
                s.owed = t.getInt("Owed");
                s.surveyed = t.contains("Harbour", Tag.TAG_INT_ARRAY);
                int[] h = t.getIntArray("Harbour");
                if (h.length == 3) s.harbour = new dev.primordia.core.civ.war.HarbourRules.Harbour(SiegeRules.Gate.values()[Math.floorMod(h[0], 4)], h[1], h[2]);
                d.sieges.put(s.city, s);
            }
            return d;
        }
    }

    /** What a siege's night holds in memory only: its guards, the bell, the bar. Rebuilt after a restart. */
    static final class Night {
        final List<UUID> guards = new ArrayList<>();
        /** The city's own troops who have yet to take a post, one entry for each, and which guard is one of which squad (memory-only: written down as the fight ends or the world closes). */
        final List<dev.primordia.core.civ.war.Squad> pool = new ArrayList<>();
        final Map<UUID, dev.primordia.core.civ.war.Squad> who = new LinkedHashMap<>();
        /** The besiegers' own troops in the city (memory-only: they are a record again when it ends). */
        final Stormers stormers = new Stormers();
        /** Those of a large garrison who wait to step in (memory-only: the garrison is raised afresh after a restart). */
        final Reserves reserves = new Reserves();
        /** Which way in each defender holds (memory-only). */
        final LaneGuards.Mind mind = new LaneGuards.Mind();
        final List<UUID> attackers = new ArrayList<>();
        final List<CityEngines.Engine> engines = new ArrayList<>();
        final int[] winch = new int[4];
        /** A Builder city's inner gates (in memory: after a restart they are shut again): meters, winches, open. */
        final double[] inner = new double[4];
        final int[] innerWinch = new int[4];
        final boolean[] innerOpen = new boolean[4];
        final long[] ramUntil = new long[4];
        /** How much harder than usual each gate is rammed, for who drives the ram. Not saved: the next blow tells it again. */
        final double[] ramHarder = new double[4];
        /** Ticks a charmed giant has been at each gate without a break (memory-only). */
        final int[] ramFor = new int[4];
        /** Those who beat at each gate, and then at each inner one (memory-only). */
        final Charges[] charges = java.util.stream.Stream.generate(Charges::new).limit(8).toArray(Charges[]::new);
        /** The assault, in a siege on a city no other town holds (memory-only: the world closing calls it off), and how many besiegers there are as the garrison takes its lines. */
        @javax.annotation.Nullable
        Assault fight;
        int besiegers;
        long catapultUntil;
        /** The city's war wagon (memory-only: the world closing takes it back in), when it may strike again, and whether it has been out tonight. */
        UUID sortie;
        long strikeAt;
        boolean sortieDone;
        /** The harbour's patrol skiffs (memory-only, as the wagon is) with when each may strike again, whether they have been out tonight, and the chain. */
        final Map<UUID, Long> patrol = new LinkedHashMap<>();
        boolean patrolDone;
        final List<UUID> chain = new ArrayList<>();
        /** This second: a crewed war vehicle stands in the square (memory-only). */
        boolean strongPoint;
        boolean spawned, gatesShut, rallied, yielded;
        int garrison, bellTicks, sallyTicks;
        /** How long the last stand has gone on past dawn (memory-only: after a restart nobody is there, and dawn ends it). */
        int overtime;
        boolean secondBell, reliefDone;
        /** This second: whether the town has someone in the square, and whether a standing defender holds it (memory-only, for the bar). */
        boolean inSquare, guarded;
        long payoff, reliefAt;
        UUID chief;
        final ServerBossEvent bar;

        /** The next troop for a post: one made for it, or else the least trained. Null when the city has no more. */
        @javax.annotation.Nullable
        dev.primordia.core.civ.war.Squad take(GuardRules.Kit kit) {
            if (pool.isEmpty()) return null;
            for (int i = 0; i < pool.size(); i++) if (pool.get(i).troop().filter(t -> t.role().kit() == kit).isPresent()) return pool.remove(i);
            return pool.removeLast();
        }

        Night(String title) {
            bar = new ServerBossEvent(Component.literal(title), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
        }
    }

    // ---- tonight's progress, saved --------------------------------------------------------------------------------------

    /** What a night has done so far, as saved: the inner gates, winches and rams, the bell, the sally, the relief, the payoff. */
    public record NightSave(List<Integer> winch, List<Double> inner, List<Integer> innerWinch, List<Boolean> innerOpen, List<Long> ramUntil,
                            long catapultUntil, boolean rallied, boolean yielded, int garrison, int bellTicks, int sallyTicks,
                            boolean secondBell, boolean reliefDone, long payoff, long reliefAt, int out) {
        static NightSave of(Night n) {
            List<Integer> winch = new ArrayList<>(), innerWinch = new ArrayList<>();
            List<Double> inner = new ArrayList<>();
            List<Boolean> open = new ArrayList<>();
            List<Long> ram = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                winch.add(n.winch[i]);
                inner.add(n.inner[i]);
                innerWinch.add(n.innerWinch[i]);
                open.add(n.innerOpen[i]);
                ram.add(n.ramUntil[i]);
            }
            return new NightSave(List.copyOf(winch), List.copyOf(inner), List.copyOf(innerWinch), List.copyOf(open), List.copyOf(ram),
                    n.catapultUntil, n.rallied, n.yielded, n.garrison, n.bellTicks, n.sallyTicks, n.secondBell, n.reliefDone, n.payoff, n.reliefAt, (n.sortieDone ? 1 : 0) | (n.patrolDone ? 2 : 0));
        }

        void into(Night n) {
            for (int i = 0; i < 4; i++) {
                n.winch[i] = at(winch, i, 0);
                n.inner[i] = at(inner, i, 0.0);
                n.innerWinch[i] = at(innerWinch, i, 0);
                n.innerOpen[i] = at(innerOpen, i, false);
                n.ramUntil[i] = at(ramUntil, i, 0L);
            }
            n.catapultUntil = catapultUntil;
            n.rallied = rallied;
            n.yielded = yielded;
            n.garrison = garrison;
            n.bellTicks = bellTicks;
            n.sallyTicks = sallyTicks;
            n.secondBell = secondBell;
            n.reliefDone = reliefDone;
            n.payoff = payoff;
            n.reliefAt = reliefAt;
            n.sortieDone = (out & 1) != 0;
            n.patrolDone = (out & 2) != 0;
        }

        private static <A> A at(List<A> l, int i, A fallback) {
            return i < l.size() ? l.get(i) : fallback;
        }
    }

    /**
     * Each besieged city's night so far, by city ({@code primordia_siege_nights}). The guards and the bar are not
     * saved: the world closing stands the guards down, and when it opens again the city raises its garrison afresh
     * and the night goes on from where it was.
     */
    public static final class Nights extends dev.primordia.neoforge.save.WorldStore<Map<UUID, NightSave>> {
        public static final String NAME = "primordia_siege_nights";
        static final com.mojang.serialization.Codec<NightSave> NIGHT = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
                f(com.mojang.serialization.Codec.INT.listOf(), "Winch", List.of()).forGetter(NightSave::winch),
                f(com.mojang.serialization.Codec.DOUBLE.listOf(), "Inner", List.of()).forGetter(NightSave::inner),
                f(com.mojang.serialization.Codec.INT.listOf(), "InnerWinch", List.of()).forGetter(NightSave::innerWinch),
                f(com.mojang.serialization.Codec.BOOL.listOf(), "InnerOpen", List.of()).forGetter(NightSave::innerOpen),
                f(com.mojang.serialization.Codec.LONG.listOf(), "RamUntil", List.of()).forGetter(NightSave::ramUntil),
                f(com.mojang.serialization.Codec.LONG, "CatapultUntil", 0L).forGetter(NightSave::catapultUntil),
                f(com.mojang.serialization.Codec.BOOL, "Rallied", false).forGetter(NightSave::rallied),
                f(com.mojang.serialization.Codec.BOOL, "Yielded", false).forGetter(NightSave::yielded),
                f(com.mojang.serialization.Codec.INT, "Garrison", 0).forGetter(NightSave::garrison),
                f(com.mojang.serialization.Codec.INT, "BellTicks", 0).forGetter(NightSave::bellTicks),
                f(com.mojang.serialization.Codec.INT, "SallyTicks", 0).forGetter(NightSave::sallyTicks),
                f(com.mojang.serialization.Codec.BOOL, "SecondBell", false).forGetter(NightSave::secondBell),
                f(com.mojang.serialization.Codec.BOOL, "ReliefDone", false).forGetter(NightSave::reliefDone),
                f(com.mojang.serialization.Codec.LONG, "Payoff", 0L).forGetter(NightSave::payoff),
                f(com.mojang.serialization.Codec.LONG, "ReliefAt", 0L).forGetter(NightSave::reliefAt),
                // Which of the wagon and the skiffs have been out: one field, since a codec group holds no more than 16.
                dev.primordia.neoforge.save.WorldCodecs.optional(com.mojang.serialization.Codec.INT, "Out").xmap(o -> o.orElse(0), v -> v == 0 ? Optional.<Integer>empty() : Optional.of(v)).forGetter(NightSave::out)
        ).apply(i, NightSave::new));
        static final com.mojang.serialization.Codec<Map<UUID, NightSave>> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.<Map<UUID, NightSave>>create(i -> i.group(
                f(dev.primordia.neoforge.save.WorldCodecs.map(dev.primordia.neoforge.save.WorldCodecs.UUID_TEXT, NIGHT), "Nights", Map.of()).forGetter(m -> m)
        ).apply(i, m -> m));
        public static final Kind<Map<UUID, NightSave>, Nights> KIND = dev.primordia.neoforge.save.WorldStore.kind(NAME,
                dev.primordia.neoforge.save.SaveFormats.SIEGE_NIGHTS, CODEC, Map::of, Nights::new);
        public static final Factory<Nights> FACTORY = KIND.factory();

        private static <A> com.mojang.serialization.MapCodec<A> f(com.mojang.serialization.Codec<A> c, String name, A fallback) {
            return dev.primordia.neoforge.save.WorldCodecs.field(c, name, fallback);
        }

        private Nights(Map<UUID, NightSave> nights) {
            super(KIND, nights);
        }

        public static Nights get(MinecraftServer server) {
            return KIND.get(server);
        }

        /** Saves every night as it is now (the store stays clean if nothing changed). */
        void sync(Map<UUID, Night> live) {
            Map<UUID, NightSave> now = new java.util.LinkedHashMap<>();
            live.forEach((city, n) -> now.put(city, NightSave.of(n)));
            update(old -> old.equals(now) ? old : java.util.Collections.unmodifiableMap(now));
        }
    }

    /** The world is closing: save tonight's progress, then stand the guards down and take the bar away. */
    public static void stopping(MinecraftServer server) {
        for (Siege s : Data.get(server).all()) if (s.fighting() && Storm.on(server, s)) callOff(server, s);
        Nights.get(server).sync(nights.get());
        for (Siege s : Data.get(server).all()) {
            Climbs.clear(server, s); // nothing of it is left in the world's save
            CampFrames.clear(s.city);
            Night n = nights.get().get(s.city);
            if (n == null) continue;
            n.bar.removeAllPlayers();
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim)));
            if (level != null) {
                CityGuards.settle(level, s.city, n, WorldClock.day(server) + RivalArmies.HEALED);
                CityGuards.dismiss(level, n);
            }
        }
        nights.get().clear();
        CityGuards.reset();
    }

    /** No assault outlives the world's closing: it is as if the besiegers had pulled back. */
    private static void callOff(MinecraftServer server, Siege s) {
        Assault.toCamp(server, s);
        SiegeAllies.home(server, s.city);
        s.gathers = 0;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim)));
        Night n = nights.get().remove(s.city);
        if (n == null || level == null) return;
        n.bar.removeAllPlayers();
        CityGuards.settle(level, s.city, n, WorldClock.day(server) + RivalArmies.HEALED);
        CityGuards.dismiss(level, n);
    }

    /** The world has opened: each saved night goes on, with a fresh garrison and the gates still open shut again. */
    public static void restore(MinecraftServer server) {
        SiegeAllies.restore(server);
        for (Siege s : Data.get(server).all()) if (s.fighting() && Storm.on(server, s)) callOff(server, s); // it was saved in the middle of an assault
        for (var e : Nights.get(server).get().entrySet()) {
            Optional<Siege> s = Data.get(server).on(e.getKey());
            Optional<RivalCity> c = RivalCityData.get(server).get(e.getKey());
            if (s.isEmpty() || c.isEmpty() || !s.get().fighting() && Storm.on(server, s.get())) continue;
            e.getValue().into(night(s.get(), c.get()));
        }
        Nights.get(server).sync(nights.get());
    }

    static Map<UUID, Night> nights() {
        return nights.get();
    }

    static Night night(Siege s, RivalCity c) {
        return nights.get().computeIfAbsent(s.city, k -> new Night("Siege of " + c.name()));
    }

    // ---- the city's shape ----------------------------------------------------------------------------------------------

    /** Where things are in a place: its centre, how its wall runs (if it has one), and its bell. */
    record Geo(int x, int y, int z, CitySize size, RivalCityLayout.Wall wall, Walls line, AABB area) {
        static Geo of(MinecraftServer server, RivalCity c) {
            RivalCityLayout.Wall wall = dev.primordia.neoforge.civ.rival.RivalCityWorld.wall(server, c);
            var b = c.ground().bounds(c.size());
            return new Geo(c.x(), c.y(), c.z(), c.size(), wall, Walls.of(c.ground(), c.size()),
                    new AABB(c.x() + b.x0() - AREA, c.y() - 24, c.z() + b.z0() - AREA, c.x() + b.x1() + AREA + 1, c.y() + 40, c.z() + b.z1() + AREA + 1));
        }

        /** How far out a gate stands. */
        int ring() {
            return line.ring;
        }

        boolean walled() {
            return wall != RivalCityLayout.Wall.NONE;
        }

        boolean castle() {
            return size == CitySize.CASTLE;
        }

        /** Whether it is stormed on one side only: a castle, or a big city on its plan. */
        boolean oneGate() {
            return line.oneGate();
        }

        /** The gates it is stormed at. */
        List<SiegeRules.Gate> gates() {
            return line.gates();
        }

        /** The gate there is on a side, or the only one. */
        SiegeRules.Gate door(SiegeRules.Gate side) {
            return line.door(side);
        }

        /** How far outside the wall's inner face an offset from the centre is: less than 0 inside. */
        double out(double dx, double dz) {
            return line.out(dx, dz);
        }

        /** Which side of the wall an offset is nearest to. */
        SiegeRules.Gate toward(double dx, double dz) {
            return line.toward(dx, dz);
        }

        /** Where the inner gates stand: in a Builder city's inner wall, or behind the only gate. */
        int innerRing() {
            return line.innerRing();
        }

        /** Whether the square can't be fought for yet, though someone stands in it. A second gate behind the first only bars the way: a breach or a climb goes round it. */
        boolean innerHolds(RivalCity c, Night n) {
            return !oneGate() && SiegeRules.innerHolds(c.trait(), walled(), anyOpen(n.innerOpen));
        }

        private Vec3 at(int[] o, int up) {
            return new Vec3(x + o[0] + 0.5, y + up, z + o[1] + 0.5);
        }

        Vec3 face(SiegeRules.Gate g, int out) {
            return at(line.face(g, out), 1);
        }

        /** The same at an inner gate. */
        Vec3 innerFace(SiegeRules.Gate g, int out) {
            return at(line.innerFace(g, out), 1);
        }

        /** Where a gate's winch stands, on the wall ring {@code r}. */
        Vec3 winch(SiegeRules.Gate g, int r) {
            return at(line.winch(g, r), 1);
        }

        /** Where a gate's portcullis lever is, in the room over the passage, on the wall ring {@code r}. */
        Vec3 lever(SiegeRules.Gate g, int r) {
            int[] o = line.lever(g, r);
            return at(o, o[2]);
        }

        /** The middle of the wall ring that a gate belongs to, for what is reckoned from one. */
        BlockPos middle() {
            int[] s = line.shift();
            return new BlockPos(x + s[0], y, z + s[1]);
        }

        /** Whether someone works a gate's winch or its lever: on foot, not from a vehicle whose front reaches through the bars. */
        boolean atWinch(Entity a, SiegeRules.Gate g, int r) {
            if (a.getVehicle() instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity) return false;
            if (r == ring() && out(a.getX() - x() - 0.5, a.getZ() - z() - 0.5) >= 0) return false; // nobody reaches it through the bars
            Vec3 w = winch(g, r), l = lever(g, r);
            return (Math.abs(a.getY() - w.y) <= 3 && flat(a.position(), w) <= SiegeRules.AT_WINCH)
                    || (Math.abs(a.getY() - l.y) <= 2 && flat(a.position(), l) <= SiegeRules.AT_WINCH);
        }

        /** Whether there are inner gates: in the Builder's inner wall, or a castle's second one. */
        boolean innerWall(RivalCity c) {
            return walled() && (oneGate() || c.trait() == RivalTrait.BUILDER);
        }

        BlockPos bell() {
            return new BlockPos(x, y + 2, z);
        }

        BlockPos hall() {
            return new BlockPos(x, y + 1, z);
        }

        boolean inSquare(Entity e) {
            int p = RivalCityLayout.SQUARE;
            return Math.abs(e.getX() - (x + 0.5)) <= p + 0.5 && Math.abs(e.getZ() - (z + 0.5)) <= p + 0.5 && Math.abs(e.getY() - (y + 1)) <= 6;
        }

        /** Where whoever steps in comes from: up a street, a little way off the square. */
        Vec3 street(SiegeRules.Gate g) {
            SiegeRules.Gate from = castle() ? door(g) : g;
            int far = keep() ? STREET : ring() - (ring() - RivalCityLayout.SQUARE) / 2;
            return new Vec3(x + from.dx * far + 0.5, y + 1, z + from.dz * far + 0.5);
        }

        /** Whether the last stand is made in a keep far from the square. */
        boolean keep() {
            return line.keep();
        }

        /** Where the last stand is made, and the bell rope held after it: the square's bell, or the one before a keep's hall. */
        BlockPos stand() {
            int[] s = line.stand();
            return keep() ? new BlockPos(x + s[0], y + s[2] + 1, z + s[1]) : bell();
        }

        /** How long an assault may last. */
        int way() {
            return keep() ? line.way() : 0;
        }
    }

    private static final int STREET = 24;
    /** Besiegers in their camp may shoot from this much further off than the locked ground reaches. */
    static final int BY_GATE = 24;
    /** The keep's own defenders come out to whoever is this near. */
    private static final double AT_KEEP = 48;

    static double flat(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    // ---- declaring ---------------------------------------------------------------------------------------------------

    /** The nearest placed rival city whose gate is in range of {@code pos}, with the distance to that gate. */
    static Optional<RivalCity> cityNear(MinecraftServer server, String dim, BlockPos pos) {
        RivalCity best = null;
        double bestD = Double.MAX_VALUE;
        for (RivalCity c : RivalCityData.get(server).places()) {
            if (!c.placed() || !c.dim().equals(dim) || RivalCityData.get(server).isCharter(c.id())) continue; // a town's own Charter city is never besieged
            double d = gateDistance(server, c, pos);
            if (d < bestD) { bestD = d; best = c; }
        }
        // Near enough to name it in the refusal; declareRefusal holds the banner to the real range.
        return bestD <= SiegeRules.BANNER_RANGE * 2 ? Optional.of(best) : Optional.empty();
    }

    /** How far {@code pos} is from the city's nearest gate (its plaza edge when it has no wall). */
    static double gateDistance(MinecraftServer server, RivalCity c, BlockPos pos) {
        Geo g = Geo.of(server, c);
        Vec3 at = Vec3.atBottomCenterOf(pos);
        double best = Double.MAX_VALUE;
        for (SiegeRules.Gate gate : g.gates())
            best = Math.min(best, flat(at, g.walled() ? g.face(gate, 0) : g.face(gate, -(g.ring() - RivalCityLayout.SQUARE))));
        return best;
    }

    /** The Test menu: a spot so far out before each gate of a city, or nearer where a banner has to stand nearer, whatever its size and plan. */
    public static List<BlockPos> forTestsBefore(MinecraftServer server, RivalCity c, int out) {
        Geo g = Geo.of(server, c);
        // A city with no wall is measured from its plaza's edge (gateDistance).
        int most = SiegeRules.BANNER_RANGE - 4 - (g.walled() ? 0 : g.ring() - RivalCityLayout.SQUARE);
        return g.gates().stream().map(gate -> BlockPos.containing(g.face(gate, Math.min(out, most)))).toList();
    }

    /** A town member planted a War Banner. Returns whether it declared a siege (otherwise the banner comes back). */
    public static boolean declare(ServerPlayer p, BlockPos pos) {
        // Planted in a town a ruler holds, by its own people or an ally: the call to retake it. The banner comes back either way.
        Optional<Town> held = HeldTowns.all(p.server).stream().map(h -> TownSavedData.get(p.server).get(h.town()).orElse(null))
                .filter(t -> t != null && t.hall().dim().equals(p.level().dimension().location().toString()) && pos.distSqr(new BlockPos(t.hall().x(), t.hall().y(), t.hall().z())) <= 48 * 48).findFirst();
        if (held.isPresent()) {
            Optional<Component> no = HeldTowns.retakeRefusal(p, held.get());
            if (no.isPresent()) Notify.bar(p, no.get().copy().withStyle(ChatFormatting.RED));
            else HeldTowns.retake(p, held.get());
            return false;
        }
        return declare(p, pos, !WorldClock.isNight(p.server), true);
    }

    /** {@link #declare(ServerPlayer, BlockPos)} as if it were day or night (tests don't move the world's clock). */
    public static boolean declare(ServerPlayer p, BlockPos pos, boolean byDay) {
        return declare(p, pos, byDay, false);
    }

    /** The same; {@code ask} if a siege that starts a war is asked about first ({@link TownSides#attack}). */
    private static boolean declare(ServerPlayer p, BlockPos pos, boolean byDay, boolean ask) {
        MinecraftServer server = p.server;
        String dim = p.level().dimension().location().toString();
        Optional<Town> town = RivalCities.townOf(server, p.getUUID());
        Optional<RivalCity> city = cityNear(server, dim, pos);
        if (city.isEmpty()) {
            // A planet's city: an assault of its own (docs/planet-peoples.md, "Dealing with a city").
            Optional<Boolean> planetCity = dev.primordia.neoforge.voyage.people.CityVisits.declare(p, pos);
            if (planetCity.isPresent()) return planetCity.get();
            Notify.bar(p, Notify.Tone.DANGER, "civ.sieges.no_rival_city_near", SiegeRules.BANNER_RANGE);
            return false;
        }
        RivalCity c = city.get();
        if (dev.primordia.neoforge.civ.rival.FreeCities.is(server, c.id())) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.free_cities.no_siege", c.name());
            return false;
        }
        if (dev.primordia.neoforge.civ.rival.BigCityWorld.building(server, c)) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.sieges.being_built", c.name());
            return false;
        }
        boolean holds = town.isPresent() && RivalCityData.get(server).existing(c.id(), town.get().id()).map(CityStanding::holds).orElse(false);
        Optional<TownWars.War> war = town.flatMap(t -> TownWars.cityWar(server, c.id(), t.id()));
        boolean other = town.isPresent() && RivalCities.heldByAnother(server, c.id(), town.get().id()) && war.isEmpty();
        Optional<String> no = SiegeRules.declareRefusal(town.isPresent(), byDay, gateDistance(server, c, pos),
                holds, other, Data.get(server).on(c.id()).isPresent(), c.castle());
        if (no.isPresent()) {
            dev.primordia.neoforge.util.Notify.bar(p, Component.literal(no.get()).withStyle(ChatFormatting.RED));
            return false;
        }
        Town t = town.get();
        Optional<Component> kept = dev.primordia.neoforge.civ.rival.ConquestTowns.refusal(server, t.id(), c.id());
        if (kept.isPresent()) {
            Notify.bar(p, kept.get());
            return false;
        }
        if (!dev.primordia.neoforge.civ.Roles.check(p, t, dev.primordia.core.civ.TownRoles.Act.WAR_BANNER)) return false;
        if (war.isPresent() && !dev.primordia.core.civ.war.PlayerSiegeRules.warned(war.get().since(), WorldClock.day(server))) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.town_war.sieges_tomorrow");
            return false;
        }
        Optional<String> safe = war.flatMap(w -> PlayerSieges.safe(server, w.attacker(), w.defender()));
        if (safe.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.refused", safe.get());
            return false;
        }
        if (war.isEmpty() && dev.primordia.neoforge.civ.rival.Demands.leftBe(server, c.id(), t.id())) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.dealings.paid_you", c.name());
            return false;
        }
        if (dev.primordia.neoforge.civ.rival.Dealings.treaty(server, c.id(), t.id())) { // besieging it breaks the town's word
            if (!dev.primordia.neoforge.civ.Roles.check(p, t, dev.primordia.core.civ.TownRoles.Act.BESIEGE_FRIEND)) return false;
            if (!dev.primordia.neoforge.civ.Roles.sure(p, "siege:" + c.id(), Notify.text("civ.offices.sure_siege", c.name(), t.name()))) return false;
        }
        if (war.isEmpty() && !TownSides.attack(p, c, t, ask)) return false; // besieging a side at peace with the town is a war
        Siege siege = new Siege(c.id(), t.id(), dim, pos);
        siege.declaredDay = WorldClock.day(server);
        siege.war = war.isPresent();
        siege.led = p.getUUID();
        Data.get(server).put(siege);
        siege.larder = dev.primordia.core.civ.war.Larder.of(dev.primordia.neoforge.civ.rival.CityPeople.needs(server, c));
        siege.tunnel = siege.larder == dev.primordia.core.civ.war.Larder.TUNNEL;
        siege.food = siege.holds = siege.larder.days(BlockadeRules.store(c));
        siege.walls = Data.get(server).worn(c.id(), siege.declaredDay);
        war.flatMap(w -> TownSavedData.get(server).get(w.defender())).ifPresent(h -> {
            Notify.alertAll(server, RivalCities.members(server, h), "civ.town_war.city_besieged", t.name(), c.name());
            dev.primordia.neoforge.civ.Diplomacy.callAllies(server, h.id(), "civ.player_sieges.ally_besieged", h.name(), t.name());
        });
        // Declaring: the city to -40 at most, those it trades with -20, as in Spore (4.1).
        int meter = Opinions.of(server, c.id(), t.id());
        if (meter > SiegeRules.DECLARE_CITY) RivalCities.addRelation(server, c.id(), t.id(), SiegeRules.DECLARE_CITY - meter, "declared a siege");
        for (UUID other2 : Opinions.apiece(server, RivalCityData.get(server).atlas(t.id()).stream().filter(o -> dev.primordia.neoforge.civ.rival.RivalActs.Data.get(server).trades(c.id(), o)).toList(), c.id()))
            RivalCities.addRelation(server, other2, t.id(), SiegeRules.DECLARE_PARTNERS, "besieged a city it trades with");
        // A castle is its lord's: the city they rule takes it as done to itself.
        RivalCityData.get(server).lord(c.id()).ifPresent(l -> {
            int with = Opinions.of(server, l, t.id());
            if (with > SiegeRules.DECLARE_CITY) RivalCities.addRelation(server, l, t.id(), SiegeRules.DECLARE_CITY - with, "besieged its lord's castle");
        });
        RivalCities.attacked(server, c.id(), t.id());
        RivalCities.putProgress(server, c.id(), t.id(), AtlasView.FORCE, AtlasView.SIEGE, 1);
        tell(server, t, Notify.text(own(c, "civ.sieges.has_declared_siege_on"), t.name(), c.name(), !Storm.on(server, siege) ? Relief.warning(Relief.senders(server, c, t.id())) : "")
                .withStyle(ChatFormatting.GOLD));
        return true;
    }

    // ---- a war between towns, for the city ---------------------------------------------------------------------------

    /** The war this siege is fought in, if another town holds the city. */
    static Optional<TownWars.War> war(MinecraftServer server, Siege s) {
        return TownWars.cityWar(server, s.city, s.town);
    }

    /** Whether tonight's siege may open: at once on an unheld city, else by {@link PlayerSieges}' rule on absent defenders. */
    static boolean opens(MinecraftServer server, Siege s) {
        // Declared while they were there, and then they left: their conquest waits for them like the rest of what they hold.
        if (s.seenDay != WorldClock.day(server) && dev.primordia.neoforge.civ.rival.ConquestTowns.refusal(server, s.town, s.city).isPresent()) return false;
        return war(server, s).isEmpty() || dev.primordia.core.civ.war.PlayerSiegeRules.atDusk(s.seenDay == WorldClock.day(server), s.declaredDay, WorldClock.day(server))
                != dev.primordia.core.civ.war.PlayerSiegeRules.Tonight.WAIT;
    }

    /** By day: notes a member of the holding town online at midday. */
    static void watch(MinecraftServer server, Siege s) {
        long time = Math.floorMod(WorldClock.dayTime(server), 24000L), today = WorldClock.day(server);
        if (time < 5000 || time >= 7000 || s.seenDay == today) return;
        if (war(server, s).flatMap(w -> TownSavedData.get(server).get(w.defender())).stream().flatMap(h -> RivalCities.members(server, h).stream())
                .noneMatch(m -> server.getPlayerList().getPlayer(m) != null)) return;
        s.seenDay = today;
        Data.get(server).setDirty();
    }

    /** The holders beat this siege off (dawn, or the banner down by night): the besiegers pay, and the war is over. */
    static void beatenOff(MinecraftServer server, TownWars.War w, RivalCity c) {
        String paid = PlayerSieges.repulsed(server, w.attacker(), w.defender(), false);
        PlayerSieges.tellBoth(server, w.attacker(), w.defender(), Notify.Tone.NEWS, "civ.town_war.city_held",
                c.name(), TownSavedData.get(server).get(w.attacker()).map(Town::name).orElse("?"), paid);
        PlayerSieges.settle(server, w.attacker(), w.defender(), false);
    }

    /** A holder's player stands in the square. */
    static boolean holderIn(ServerLevel level, Siege s, Geo g) {
        MinecraftServer server = level.getServer();
        return war(server, s).filter(w -> level.players().stream().anyMatch(p -> PlayerSieges.fighter(server, w.defender(), p, true)
                && !PlayerSieges.benched(server, p.getUUID()) && g.inSquare(p))).isPresent();
    }

    /** Where a fighter of either side of a war fought at a city here gets up instead of dying, or empty for anyone else. */
    static Optional<BlockPos> knockedOutAt(ServerPlayer p) {
        MinecraftServer server = p.server;
        for (Siege s : Data.get(server).all()) {
            if (!s.fighting() || !s.dim.equals(p.level().dimension().location().toString())) continue;
            Optional<TownWars.War> w = war(server, s);
            Optional<RivalCity> c = RivalCityData.get(server).get(s.city);
            if (w.isEmpty() || c.isEmpty()) continue;
            Geo g = Geo.of(server, c.get());
            if (!g.area().inflate(SiegeRules.BANNER_RANGE).contains(p.position())) continue;
            if (PlayerSieges.fighter(server, w.get().attacker(), p, false)) return Optional.of(s.banner);
            if (PlayerSieges.fighter(server, w.get().defender(), p, false)) return Optional.of(g.bell());
        }
        return Optional.empty();
    }

    /** By day only the besiegers can take down the banner of a war for a city: the siege is answered at night. */
    static void breakBanner(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || !e.getState().is(WAR_BANNER.get())) return;
        String dim = p.level().dimension().location().toString();
        for (Siege s : Data.get(p.server).all())
            if (!s.fighting() && s.dim.equals(dim) && s.banner.equals(e.getPos())
                    && war(p.server, s).isPresent()
                    && TownSavedData.get(p.server).get(s.town).filter(t -> RivalCities.members(p.server, t).contains(p.getUUID())).isEmpty()) {
                e.setCanceled(true);
                Notify.bar(p, Notify.Tone.NOTE, "civ.town_war.banner_by_day");
            }
    }

    /** The banner fell: the siege is over and nothing is kept (4.1). */
    public static void bannerDown(MinecraftServer server, Level level, BlockPos pos) {
        String dim = level.dimension().location().toString();
        dev.primordia.neoforge.voyage.people.CityVisits.bannerDown(server, dim, pos);
        for (Siege s : Data.get(server).all()) {
            if (!s.dim.equals(dim) || !s.banner.equals(pos)) continue;
            TownSavedData.get(server).get(s.town).ifPresent(t -> {
                String name = RivalCityData.get(server).get(s.city).map(RivalCity::name).orElse("the city");
                tell(server, t, Notify.text("civ.sieges.war_banner_before_down", name).withStyle(ChatFormatting.RED));
            });
            Optional<TownWars.War> war = s.fighting() ? war(server, s) : Optional.empty();
            // What lies knocked out at the wall is left there with nobody to tow it.
            if (level instanceof ServerLevel l) {
                List<dev.primordia.neoforge.civ.vehicle.VehicleEntity> left = s.party.stream().map(l::getEntity).filter(dev.primordia.neoforge.civ.vehicle.VehicleEntity.class::isInstance)
                        .map(dev.primordia.neoforge.civ.vehicle.VehicleEntity.class::cast).filter(dev.primordia.neoforge.civ.vehicle.VehicleEntity::knockedOut).toList();
                left.forEach(v -> dev.primordia.neoforge.civ.vehicle.KnockOuts.lost(l, v));
            }
            after(server, s);
            end(server, s);
            war.ifPresent(w -> RivalCityData.get(server).get(s.city).ifPresent(c -> beatenOff(server, w, c)));
        }
    }

    // ---- the clock -----------------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        boolean night = WorldClock.isNight(server);
        for (Siege s : Data.get(server).all()) step(server, s, night);
        Nights.get(server).sync(nights.get());
    }

    static void step(MinecraftServer server, Siege s, boolean night) {
        Optional<RivalCity> city = RivalCityData.get(server).get(s.city);
        Optional<Town> town = TownSavedData.get(server).get(s.town);
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim)));
        if (city.isEmpty() || town.isEmpty() || level == null || !city.get().placed()) {
            end(server, s);
            return;
        }
        RivalCity c = city.get();
        // Begun in a war for a city another town holds, and that war is over (peace, the switch off): nothing to fight for.
        if (s.war && RivalCities.heldByAnother(server, s.city, s.town) && war(server, s).isEmpty()) {
            tell(server, town.get(), Notify.text("civ.town_war.siege_over", c.name()).withStyle(ChatFormatting.YELLOW));
            endAndClear(server, level, s);
            return;
        }
        SiegeCamp.tick(level, s);
        Harbours.look(level, s, Geo.of(server, c));
        boolean storm = Storm.on(server, s);
        if (storm && s.phase == SiegeRules.Phase.DECLARED) { // in camp: the town says when
            if (AssaultRules.wait(0, s.camp) > 0) {
                s.camp += SECOND;
                Data.get(server).setDirty();
            }
            s.gathers = Math.max(0, s.gathers - SECOND);
            CityEngines.mend(server, s, c, true);
            CityEngines.day(server, level, s, c, town.get());
            Blockade.tick(server, level, s, c, town.get());
            return;
        }
        if (storm) { // it lasts until one side is beaten
            fight(server, level, s, c, town.get());
            return;
        }
        if (s.phase == SiegeRules.Phase.DECLARED) {
            if (!night) watch(server, s);
            if (night && !opens(server, s)) return;
            if (night) open(server, level, s, c, town.get());
            else {
                CityEngines.mend(server, s, c, true);
                CityEngines.day(server, level, s, c, town.get());
            }
            return;
        }
        if (!night) {
            Night n = nights.get().get(s.city);
            if (n == null || !SiegeRules.dawnWaits(s.phase, !attackers(server, level, Geo.of(server, c), town.get()).isEmpty(), n.overtime)) {
                dawn(server, s, c, town.get());
                return;
            }
            if (n.overtime == 0) tell(server, town.get(), Notify.text("civ.sieges.dawn_held", c.name(), SiegeRules.OVERTIME / SiegeRules.MINUTE).withStyle(ChatFormatting.GOLD));
            if (n.overtime == SiegeRules.OVERTIME - SiegeRules.MINUTE) tell(server, town.get(), Notify.text("civ.sieges.dawn_soon", c.name()).withStyle(ChatFormatting.YELLOW));
            n.overtime += SECOND;
        }
        fight(server, level, s, c, town.get());
    }

    static void open(MinecraftServer server, ServerLevel level, Siege s, RivalCity c, Town t) {
        // The day's crews go in; the garrison takes its places with the first besiegers in sight.
        Night day = nights.get().remove(s.city);
        if (day != null) {
            day.bar.removeAllPlayers();
            CityGuards.settle(level, s.city, day, WorldClock.day(server) + RivalArmies.HEALED);
            CityGuards.dismiss(level, day);
        }
        s.phase = SiegeRules.Phase.OPEN;
        s.nights++;
        Geo g = Geo.of(server, c);
        if (!g.walled()) java.util.Arrays.fill(s.open, true); // a village has no wall: the siege starts at the square
        Data.get(server).setDirty();
        if (level.isLoaded(g.bell())) level.playSound(null, g.bell(), PrimordiaSounds.SIEGE_ALARM.get(), SoundSource.BLOCKS, 3, 0.8f);
        // The besiegers answer the bell with war drums.
        if (level.isLoaded(g.bell())) level.playSound(null, g.bell(), PrimordiaSounds.SIEGE_DRUM.get(), SoundSource.HOSTILE, 4, 1.0f);
        tell(server, t, Notify.text(Storm.on(server, s) ? "civ.storm.sounded" : "civ.sieges.dusk_siege_opens_bell", c.name()).withStyle(ChatFormatting.GOLD));
        long engines = CityEngines.places(s, c, g).stream().filter(p -> !s.engine(p.key()).out()).count();
        if (s.harbour != null) tell(server, t, Notify.text("civ.sieges.harbour_chain", c.name(), s.harbour.gate().name().toLowerCase()).withStyle(ChatFormatting.GOLD));
        if (engines > 0) tell(server, t, Notify.text("civ.sieges.engines_stand", c.name(), engines).withStyle(ChatFormatting.RED));
    }

    static void dawn(MinecraftServer server, Siege s, RivalCity c, Town t) {
        Optional<TownWars.War> war = war(server, s);
        if (war.isPresent()) { // one night settles a war between towns
            after(server, s);
            endAndClear(server, server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim))), s);
            beatenOff(server, war.get(), c);
            return;
        }
        double kept = SiegeRules.kept(s.meter, true);
        Night over = nights.get().get(s.city);
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim)));
        if (over != null && level != null) CityGuards.settle(level, s.city, over, WorldClock.day(server) + RivalArmies.HEALED);
        tell(server, t, Notify.text("civ.sieges.dawn_siege_failed_tonight", c.name(), Math.round(kept * 100)).withStyle(ChatFormatting.YELLOW));
        s.meter = kept;
        s.phase = SiegeRules.Phase.DECLARED;
        RivalCities.putProgress(server, s.city, s.town, AtlasView.FORCE, AtlasView.KEPT, (int) Math.round(kept * 100));
        java.util.Arrays.fill(s.gates, 0);
        s.camp = 0;
        java.util.Arrays.fill(s.open, false);
        Data.get(server).setDirty();
        after(server, s);
        stand(server, s);
        s.party.clear();
    }

    // ---- the night -----------------------------------------------------------------------------------------------------

    static void fight(MinecraftServer server, ServerLevel level, Siege s, RivalCity c, Town t) {
        Geo g = Geo.of(server, c);
        Night n = night(s, c);
        boolean storm = Storm.on(server, s);
        long now = WorldClock.now(server);
        List<LivingEntity> attackers = attackers(server, level, g, t);
        n.attackers.clear();
        for (LivingEntity a : attackers) n.attackers.add(a.getUUID());
        if (storm && n.fight == null) n.fight = new Assault();
        if (storm && n.fight.inHall()) {
            CityGuards.recover(level, n, now);
            n.fight.hallSecond(server, level, s, c, t, g, n, attackers);
            if (nights.get().get(s.city) == n) bar(server, level, s, c, g, n);
            return;
        }
        // A big city's gate may be there while its square isn't: the wall is manned then, and the square as it comes in sight.
        boolean loaded = level.isLoaded(g.keep() ? BlockPos.containing(g.face(g.gates().getFirst(), 0)) : g.hall());
        if (g.walled() && !n.gatesShut && loaded) {
            for (SiegeRules.Gate gate : g.gates()) if (!s.open[gate.ordinal()]) setGate(level, c, g, gate, true);
            if (g.innerWall(c))
                for (SiegeRules.Gate gate : g.gates())
                    if (!n.innerOpen[gate.ordinal()]) setGate(level, g.middle(), gate, true, g.innerRing());
            n.gatesShut = true;
        }
        if (!n.spawned && loaded && !attackers.isEmpty()) {
            if (storm) {
                n.stormers.muster(level, t, attackers);
                SiegeAllies.muster(level, s, t, n.stormers);
                n.besiegers = attackers.size() + n.stormers.waiting(level);
            }
            CityGuards.garrison(server, level, s, c, g, n);
            n.spawned = true;
        }
        CityGuards.recover(level, n, now);
        boolean dark = now < s.darkUntil, still = dark || now < s.calmUntil || storm && n.fight.forming();
        if (!still) CityEngines.tick(level, s, g, n, now);
        Harbours.chain(level, s, g, n);
        if (n.spawned && !still) Sortie.tick(level, s, c, t, g, n, now);
        if (n.spawned && !still) Harbours.patrol(level, s, c, t, g, n, now);
        if (storm) n.fight.second(server, level, s, c, t, g, n, attackers, still);
        if (n.spawned && !still) Machines.second(level, s, t, g, n, attackers, now);
        if (n.spawned && !Storm.on(server, s)) Relief.tick(server, level, s, c, t, g, n, now);
        n.strongPoint = strongPoint(level, g, t);
        if (n.strongPoint || catapultSeesSquare(level, g, t)) n.catapultUntil = now + 2 * SECOND;
        // A Martial city's sally: guards standing by the War Banner knock it down.
        if (!storm && !dark && CityGuards.atBanner(level, n, s.banner)) {
            n.sallyTicks += SECOND;
            if (n.sallyTicks >= SiegeRules.SALLY_TICKS && level.isLoaded(s.banner) && level.getBlockState(s.banner).is(WAR_BANNER.get())) {
                tell(server, t, Notify.text("civ.sieges.sally_has_knocked_down", c.name()).withStyle(ChatFormatting.RED));
                level.removeBlock(s.banner, false); // the banner's removal ends the siege
                return;
            }
        } else n.sallyTicks = 0;
        bar(server, level, s, c, g, n);

        // The gates: on foot, by ram, or at the winch.
        if (g.walled()) for (SiegeRules.Gate gate : g.gates()) {
            int i = gate.ordinal();
            if (s.open[i]) continue;
            Vec3 out = g.face(gate, 2);
            boolean atGate = false, atWinch = false;
            for (LivingEntity a : attackers) {
                if (Math.abs(a.getY() - out.y) <= 6 && flat(a.position(), out) <= SiegeRules.AT_GATE) atGate = true;
                if (g.atWinch(a, gate, g.ring())) atWinch = true;
            }
            if (storm) Storm.work(level, s, c, t, g, n, gate, false, attackers, now);
            else s.gates[i] = SiegeRules.gateTick(s.gates[i], g.wall() == RivalCityLayout.Wall.STONE, atGate, now < n.ramUntil[i], SECOND, n.ramHarder[i]);
            n.winch[i] = atWinch ? n.winch[i] + SECOND : 0;
            if (!s.open[i] && (s.gates[i] >= 1 || n.winch[i] >= SiegeRules.WINCH)) openGate(level, s, c, t, g, gate);
        }
        // A Builder city's inner gates: the same work again, on foot, at the old wall round the square.
        if (g.innerWall(c)) for (SiegeRules.Gate gate : g.gates()) {
            int i = gate.ordinal(), r = g.innerRing();
            if (n.innerOpen[i]) continue;
            Vec3 out = g.innerFace(gate, 2);
            boolean atGate = false, atWinch = false;
            for (LivingEntity a : attackers) {
                if (Math.abs(a.getY() - out.y) <= 6 && flat(a.position(), out) <= SiegeRules.AT_GATE) atGate = true;
                if (g.atWinch(a, gate, r)) atWinch = true;
            }
            if (storm) Storm.work(level, s, c, t, g, n, gate, true, attackers, now);
            else n.inner[i] = SiegeRules.gateTick(n.inner[i], true, atGate, false, SECOND);
            n.innerWinch[i] = atWinch ? n.innerWinch[i] + SECOND : 0;
            if (!n.innerOpen[i] && (n.inner[i] >= 1 || n.innerWinch[i] >= SiegeRules.WINCH)) openInner(level, s, c, t, g, n, gate);
        }
        if (storm) Climbs.tick(level, s, g, n, attackers);
        Data.get(server).setDirty();
        if (storm) {
            n.fight.end(server, level, s, c, t, g, n, attackers.stream().filter(ServerPlayer.class::isInstance).toList());
            return;
        }

        switch (s.phase) {
            case OPEN -> {
                boolean attacker = false, large = false, defender = false;
                boolean held = g.innerHolds(c, n);
                for (LivingEntity a : attackers) if (g.inSquare(a) && !held && !PlayerSieges.benched(server, a.getUUID())) {
                    attacker = true;
                    if (dev.primordia.neoforge.form.Movement.drawnHeight(a) >= SiegeRules.LARGE_HEIGHT) large = true;
                }
                if (!dark) for (CreatureEntity d : CityGuards.standing(level, n)) if (g.inSquare(d)) defender = true;
                if (holderIn(level, s, g)) defender = true;
                n.inSquare = attacker || held && attackers.stream().anyMatch(g::inSquare);
                n.guarded = defender;
                double before = s.meter;
                s.meter = SiegeRules.meterTick(s.meter, g.size(), attacker, defender, large, now < n.catapultUntil, SECOND);
                // An Aggressive tribe's town takes the square faster (its Tribe mark).
                if (s.meter > before && dev.primordia.core.lineage.LineageRules.townMark(t.style()) == dev.primordia.core.lineage.LineageRules.Mark.AGGRESSIVE)
                    s.meter = Math.min(1, before + (s.meter - before) * dev.primordia.core.lineage.LineageRules.TOWN_MARK);
                if (c.trait() == RivalTrait.DEVOUT && !n.secondBell && SiegeRules.secondBell(before, s.meter)) {
                    secondBell(server, level, c, t, g, n);
                }
                switch (SiegeRules.beat(before, s.meter)) {
                    case RALLY -> {
                        if (!n.rallied) {
                            n.rallied = true;
                            CityGuards.rally(server, level, s, c, g, n);
                            tell(server, t, Notify.text("civ.sieges.rallies_guards_militia_charge", c.name()).withStyle(ChatFormatting.RED));
                            offer(server, s, c, t, n);
                        }
                    }
                    case CAPTAIN -> lastStand(server, level, s, c, t, g, n);
                    default -> {}
                }
            }
            case CAPTAIN -> {
                if (n.chief == null && g.keep() && level.isLoaded(g.stand()) && attackers.stream().anyMatch(a -> flat(a.position(), Vec3.atBottomCenterOf(g.stand())) <= AT_KEEP))
                    CityGuards.captain(server, level, s, c, g, n);
                if (n.yielded) {
                    s.phase = SiegeRules.Phase.BELL;
                    tell(server, t, Notify.text(own(c, "civ.sieges.chief_yields_hold_bell"), c.name(), SiegeRules.BELL_HOLD / SECOND).withStyle(ChatFormatting.GOLD));
                }
            }
            case BELL -> {
                Vec3 bell = Vec3.atCenterOf(g.stand());
                boolean holding = false;
                for (LivingEntity a : attackers)
                    if (a instanceof ServerPlayer && a.position().distanceTo(bell) <= SiegeRules.AT_BELL + 1) holding = true;
                n.bellTicks = holding ? n.bellTicks + SECOND : 0;
                if (n.bellTicks >= SiegeRules.BELL_HOLD) win(server, level, s, c, t, g);
            }
            default -> {}
        }
    }

    /** A gate is down, or its winch was worked: its bars lift. */
    static void openGate(ServerLevel level, Siege s, RivalCity c, Town t, Geo g, SiegeRules.Gate gate) {
        s.open[gate.ordinal()] = true;
        setGate(level, c, g, gate, false);
        level.playSound(null, BlockPos.containing(g.face(gate, 0)), PrimordiaSounds.SIEGE_GATE.get(), SoundSource.BLOCKS, 3, 0.6f);
        tell(level.getServer(), t, Notify.text("civ.sieges.gate_open", gate.name().toLowerCase(), c.name()).withStyle(ChatFormatting.GOLD));
    }

    /** The defenders drop the bars of a gate that was opened from inside. */
    static void shutAgain(ServerLevel level, Siege s, Geo g, Night n, SiegeRules.Gate gate) {
        RivalCity c = RivalCityData.get(level.getServer()).get(s.city).orElse(null);
        if (c == null) return;
        s.open[gate.ordinal()] = false;
        n.winch[gate.ordinal()] = 0;
        setGate(level, c, g, gate, true);
        Data.get(level.getServer()).setDirty();
        level.playSound(null, BlockPos.containing(g.face(gate, 0)), PrimordiaSounds.SIEGE_GATE.get(), SoundSource.BLOCKS, 3, 0.9f);
        TownSavedData.get(level.getServer()).get(s.town).ifPresent(t -> tell(level.getServer(), t, Notify.text("civ.sieges.gate_shut", gate.name().toLowerCase(java.util.Locale.ROOT), c.name()).withStyle(ChatFormatting.RED)));
    }

    /** The same for a gate in a Builder city's inner wall. */
    static void openInner(ServerLevel level, Siege s, RivalCity c, Town t, Geo g, Night n, SiegeRules.Gate gate) {
        n.innerOpen[gate.ordinal()] = true;
        setGate(level, g.middle(), gate, false, g.innerRing());
        level.playSound(null, BlockPos.containing(g.innerFace(gate, 0)), PrimordiaSounds.SIEGE_GATE.get(), SoundSource.BLOCKS, 3, 0.8f);
        tell(level.getServer(), t, Notify.text("civ.sieges.inner_gate_open", gate.name().toLowerCase(), c.name()).withStyle(ChatFormatting.GOLD));
    }

    /** A Devout city rings its bell again: every guard that is down gets up. */
    static void secondBell(MinecraftServer server, ServerLevel level, RivalCity c, Town t, Geo g, Night n) {
        n.secondBell = true;
        int up = CityGuards.secondBell(level, n);
        level.playSound(null, g.bell(), PrimordiaSounds.SIEGE_ALARM.get(), SoundSource.BLOCKS, 3, 0.6f);
        tell(server, t, Notify.text("civ.sieges.rings_second_bell_downed", c.name(), up).withStyle(ChatFormatting.RED));
    }

    /** At the rally a Merchant city offers money for the siege to end. */
    static void offer(MinecraftServer server, Siege s, RivalCity c, Town t, Night n) {
        long pay = SiegeRules.payoff(c.amount(Resource.WEALTH));
        if (c.trait() != RivalTrait.MERCHANT || pay <= 0 || s.war) return; // a war between towns is never bought off
        n.payoff = pay;
        tell(server, t, Notify.text("civ.sieges.offers_wealth_leave_sneak", c.name(), amount(Resource.WEALTH, pay)).withStyle(ChatFormatting.YELLOW));
    }

    /** The square is the town's: the chief steps out with its honour guards. */
    static void lastStand(MinecraftServer server, ServerLevel level, Siege s, RivalCity c, Town t, Geo g, Night n) {
        s.phase = SiegeRules.Phase.CAPTAIN;
        if (!g.keep()) CityGuards.captain(server, level, s, c, g, n); // a keep's stand there until somebody comes up to them
        tell(server, t, Notify.text(g.keep() ? "civ.sieges.square_yours_keep" : own(c, "civ.sieges.square_yours_chief_steps"), c.name()).withStyle(ChatFormatting.GOLD));
    }

    /** Whether a crewed war vehicle of the town's stands in the square: while it does, the guards can't win the meter back. */
    static boolean strongPoint(ServerLevel level, Geo g, Town t) {
        return !level.getEntities(dev.primordia.neoforge.civ.vehicle.Vehicles.VEHICLE.get(), g.area(),
                v -> t.id().equals(v.town()) && !v.knockedOut() && !v.getPassengers().isEmpty() && g.inSquare(v)
                        && dev.primordia.core.civ.vehicle.VehicleRules.warVehicle(v.design()) && inParty(level, v)).isEmpty();
    }

    /** Whether one of the town's catapults, crewed, has a clear line to the square (4.4: it stops the drain). */
    static boolean catapultSeesSquare(ServerLevel level, Geo g, Town t) {
        Vec3 square = new Vec3(g.x() + 0.5, g.y() + 2.5, g.z() + 0.5);
        for (var v : level.getEntities(dev.primordia.neoforge.civ.vehicle.Vehicles.VEHICLE.get(), g.area().inflate(32),
                v -> v.stats().catapult() && !v.knockedOut() && !v.getPassengers().isEmpty() && t.id().equals(v.town()) && inParty(level, v))) {
            Vec3 eye = v.position().add(0, v.getBbHeight() + 0.5, 0);
            if (eye.distanceTo(square) > CATAPULT_SIGHT) continue;
            var hit = level.clip(new net.minecraft.world.level.ClipContext(eye, square, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, v));
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS || hit.getLocation().distanceTo(square) <= RivalCityLayout.SQUARE) return true;
        }
        return false;
    }

    /** How far a catapult can watch the square from. */
    static final double CATAPULT_SIGHT = 48;

    /** The town's players in the city's area, and their companions. */
    static List<LivingEntity> attackers(MinecraftServer server, ServerLevel level, Geo g, Town t) {
        List<UUID> members = RivalCities.members(server, t);
        List<LivingEntity> out = new ArrayList<>();
        AABB area = g.area();
        for (ServerPlayer p : level.players())
            if (members.contains(p.getUUID()) && p.isAlive() && !p.isSpectator() && area.contains(p.position())) out.add(p);
        if (out.isEmpty()) return out;
        // The war party: the nearest companions to the square, up to 6 (7 for a Martial town).
        List<TamableAnimal> party = new ArrayList<>(level.getEntitiesOfClass(TamableAnimal.class, area,
                a -> a.isAlive() && a.getOwnerUUID() != null && members.contains(a.getOwnerUUID())
                        && !(a instanceof CreatureEntity ce && ce.isDowned())));
        Vec3 square = new Vec3(g.x() + 0.5, g.y() + 1, g.z() + 0.5);
        party.sort(java.util.Comparator.comparingDouble(a -> a.position().distanceToSqr(square)));
        int cap = SiegeRules.warParty(t.style() == dev.primordia.core.civ.TownStyle.MARTIAL);
        out.addAll(party.subList(0, Math.min(cap, party.size())));
        return out;
    }

    /** Whether {@code who} fights for the town besieging {@code city} tonight. */
    static boolean attacker(Siege s, Entity who) {
        Night n = nights.get().get(s.city);
        if (who == null || n == null) return false;
        if (n.attackers.contains(who.getUUID()) || s.town.equals(dev.primordia.neoforge.civ.vehicle.GiantSongs.town(who))) return true;
        return who instanceof TamableAnimal a && a.getOwnerUUID() != null && n.attackers.contains(a.getOwnerUUID());
    }

    /** Drops or lifts the bars across one gateway: every air block under its lintel. */
    static void setGate(ServerLevel level, RivalCity c, Geo g, SiegeRules.Gate gate, boolean shut) {
        setGate(level, g.middle(), gate, shut, g.ring());
    }

    /**
     * Drops a gate's portcullis across its passage on the wall ring {@code ring}, or lifts it: each column of the
     * passage filled from its floor up to the lintel over it.
     */
    static void setGate(ServerLevel level, RivalCity c, SiegeRules.Gate gate, boolean shut, int ring) {
        setGate(level, new BlockPos(c.x(), c.y(), c.z()), gate, shut, ring);
    }

    /** For tests: drops or lifts a portcullis round a centre at its ground level. */
    public static void forTestsPortcullis(ServerLevel level, BlockPos centre, SiegeRules.Gate gate, boolean shut, int ring) {
        setGate(level, centre, gate, shut, ring);
    }

    /** Drops or lifts a gate's portcullis round a centre at its ground level: a planet city's gate. */
    public static void portcullis(ServerLevel level, BlockPos centre, SiegeRules.Gate gate, boolean shut, int ring) {
        setGate(level, centre, gate, shut, ring);
    }

    static void setGate(ServerLevel level, BlockPos centre, SiegeRules.Gate gate, boolean shut, int ring) {
        int[] mid = gate.face(ring, 0);
        int cy = centre.getY();
        for (int w = -dev.primordia.core.civ.CityGrid.AVENUE; w <= dev.primordia.core.civ.CityGrid.AVENUE; w++) {
            int x = centre.getX() + mid[0] + (gate.dx == 0 ? w : 0), z = centre.getZ() + mid[1] + (gate.dz == 0 ? w : 0);
            if (!level.isLoaded(new BlockPos(x, cy, z))) continue;
            if (shut) {
                int y = cy + 1;
                while (y > cy - 8 && level.getBlockState(new BlockPos(x, y - 1, z)).isAir()) y--;
                for (int top = y + 8; y < top; y++) {
                    BlockPos at = new BlockPos(x, y, z);
                    if (!level.getBlockState(at).isAir()) break;
                    level.setBlockAndUpdate(at, CITY_GATE.get().defaultBlockState());
                }
            } else {
                for (int dy = cy - 8; dy <= cy + 12; dy++) {
                    BlockPos at = new BlockPos(x, dy, z);
                    if (level.getBlockState(at).is(CITY_GATE.get())) level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    static boolean anyOpen(boolean[] open) {
        for (boolean o : open) if (o) return true;
        return false;
    }

    /** Who runs a place, and makes its last stand by the bell. */
    static String head(boolean castle) {
        return castle ? "castellan" : "governor";
    }

    /** A line that a castle has its own words for. */
    private static String own(RivalCity c, String key) {
        return c.castle() ? key + "_castle" : key;
    }

    static void bar(MinecraftServer server, ServerLevel level, Siege s, RivalCity c, Geo g, Night n) {
        String what = switch (s.phase) {
            case CAPTAIN -> "beat the " + head(c.castle()) + (g.keep() ? " in the keep" : "");
            case BELL -> "hold the bell rope";
            default -> {
                StringBuilder b = new StringBuilder("square " + Math.round(s.meter * 100) + "%");
                // Say what the meter waits on (playtest 19 Dec: "doesn't go up when I'm at the square").
                if (s.phase == SiegeRules.Phase.DECLARED) b.append(" (fights at dusk)");
                else if (n.inSquare && n.guarded) b.append(" (guards hold it: knock them down)");
                else if (!n.inSquare && n.strongPoint) b.append(" (your vehicle holds it)");
                else if (!n.inSquare && s.meter < 1) b.append(" (stand in the square)");
                if (g.walled()) {
                    boolean anyOpen = false;
                    double best = 0;
                    for (int i = 0; i < 4; i++) { anyOpen |= s.open[i]; best = Math.max(best, s.gates[i]); }
                    if (!anyOpen) b.append(", gate ").append(Math.round(best * 100)).append('%');
                    else if (g.innerWall(c) && !anyOpen(n.innerOpen)) {
                        double in = 0;
                        for (double v : n.inner) in = Math.max(in, v);
                        b.append(", inner gate ").append(Math.round(in * 100)).append('%');
                    }
                }
                yield b.toString();
            }
        };
        double full = s.phase == SiegeRules.Phase.OPEN ? s.meter : 1;
        if (Storm.on(server, s)) {
            Storm.Bar b = Storm.bar(level, s, c, g, n);
            what = b.text();
            full = b.share();
        }
        n.bar.setName(Notify.text("civ.sieges.siege", c.name(), what));
        n.bar.setProgress((float) Math.max(0, Math.min(1, full)));
        AABB area = g.area().inflate(32);
        for (ServerPlayer p : List.copyOf(n.bar.getPlayers())) if (p.isRemoved() || p.level() != level || !area.contains(p.position())) n.bar.removePlayer(p);
        for (ServerPlayer p : level.players()) if (area.contains(p.position())) n.bar.addPlayer(p);
    }

    // ---- the end -------------------------------------------------------------------------------------------------------

    /** "12 materials", or an amount of money, for what changes hands after a fight. */
    static String amount(Resource r, long n) {
        return r == Resource.WEALTH ? dev.primordia.neoforge.money.Money.text(dev.primordia.core.civ.rival.RivalCityRules.worth(n)).getString() : n + " " + r.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** The bell rope held: the city joins as Occupied, and the town says what becomes of it and of its beaten troops ({@link HeldCities}). */
    static void win(MinecraftServer server, ServerLevel level, Siege s, RivalCity was, Town t, Geo g) {
        if (SiegeAllies.won(server, level, s, was, t)) return; // stormed beside lords: it is their side's
        RealmWars.count(server, was.id(), t.id(), 0, 1, 0); // a city taken counts for the war, if they are at war
        CityGuards.settle(level, s.city, night(s, was), WorldClock.day(server) + 1); // whoever fell here is on their feet tomorrow
        RivalCity c = RivalCityData.get(server).get(s.city).orElse(was);
        level.playSound(null, g.bell(), PrimordiaSounds.SIEGE_ALARM.get(), SoundSource.BLOCKS, 3, 1.2f);
        level.playSound(null, g.bell(), PrimordiaSounds.SIEGE_DRUM.get(), SoundSource.NEUTRAL, 4, 1.2f);
        TownSavedData towns = TownSavedData.get(server);
        dev.primordia.neoforge.civ.rival.RivalActs.Data.get(server).free(c.id()); // a siege frees an absorbed city
        Optional<TownWars.War> war = war(server, s);
        war.ifPresent(w -> RivalCities.leave(server, c.id(), w.defender(), dev.primordia.core.civ.war.PlayerSiegeRules.CITY_LOST, "taken by " + t.name(), t.id(), dev.primordia.core.civ.rival.Bar.FORCE));
        boolean joined = RivalCities.join(server, c.id(), t.id(), HeldKind.OCCUPIED, SiegeRules.OCCUPIED_JOINS_AT);
        if (joined && war.isEmpty()) Clans.takenByTown(server, c.id());
        long online = towns.onlineDays(t.id());
        if (joined) {
            RivalCities.putProgress(server, c.id(), t.id(), "force", "unrestUntil", (int) (online + SiegeRules.UNREST_DAYS));
            dev.primordia.neoforge.civ.rival.CityLooks.wreck(server, c.id());
        }
        RivalCities.beaten(server, c.id());
        dev.primordia.neoforge.progress.PlayerStats.town(server, t, dev.primordia.core.journal.LifeStats.Stat.SIEGES_WON);
        tell(server, t, Notify.text("civ.sieges.falls", c.name(), t.name(), (joined ? " It joins as Occupied, in unrest for " + SiegeRules.UNREST_DAYS + " days. Its people will rebuild what fell, a building a day." : " Another town holds it, so it does not join."), joined ? " Until the next dawn you can say what becomes of it: open your party there." : "")
                .withStyle(ChatFormatting.GOLD));
        dev.primordia.neoforge.civ.rival.TownNames.did(server, t.id(), dev.primordia.core.civ.rival.TownName.Deed.TOOK_CITY);
        after(server, s);
        endAndClear(server, level, s);
        if (joined) RivalCityData.get(server).get(c.id()).ifPresent(x -> HeldCities.taken(server, x, t, s.led));
        war.ifPresent(w -> PlayerSieges.settle(server, w.attacker(), w.defender(), true));
    }

    // ---- a sally ----

    /** Whether an army is a garrison's that came out against the camp besieging it, with where it goes: the War Banner. */
    static Optional<BlockPos> sallied(MinecraftServer server, UUID city, UUID army) {
        return on(server, city).filter(s -> army.equals(s.sally) && !s.fighting()).map(s -> s.banner);
    }

    /** A garrison that came out stands at the War Banner and nobody stopped it: it tears the banner down, which ends the siege. */
    static void sallyWon(MinecraftServer server, UUID city) {
        Siege s = on(server, city).orElse(null);
        ServerLevel level = s == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim)));
        if (level == null) return;
        TownSavedData.get(server).get(s.town).ifPresent(t -> tell(server, t, Notify.text("civ.sieges.sally_has_knocked_down",
                RivalCityData.get(server).get(city).map(RivalCity::name).orElse("?")).withStyle(ChatFormatting.RED)));
        if (level.isLoaded(s.banner) && level.getBlockState(s.banner).is(WAR_BANNER.get())) level.removeBlock(s.banner, false); // the banner's removal ends the siege
        else endAndClear(server, level, s);
    }

    // ---- hunger --------------------------------------------------------------------------------------------------------

    /** Whether a city is besieged, by a town or by rival lords: nothing gets in or out, and it trades with nobody. */
    public static boolean shut(MinecraftServer server, UUID city) {
        return on(server, city).isPresent() || LordSieges.on(server, city).isPresent();
    }

    /** Whether a siege camp, a town's or a lord's, has let nothing into a city since the last dawn. */
    public static boolean shutIn(MinecraftServer server, UUID city) {
        return LordSieges.shutIn(server, city) || on(server, city).filter(s -> Storm.on(server, s) && BlockadeRules.shutIn(s.manned, s.stood)).isPresent();
    }

    /** There is food again: whoever hunger laid low is on their feet in two days. */
    private static void fed(MinecraftServer server, Siege s, long today) {
        if (s.empty == 0) return;
        s.empty = 0;
        fed(server, s.city, today);
    }

    static void fed(MinecraftServer server, UUID city, long today) {
        RivalCityData.get(server).get(city).ifPresent(c -> RivalCityData.get(server).put(c.fed(today + RivalArmies.HEALED)));
    }

    /** A dawn with nothing to eat: a tenth of a city's garrison is too weak to fight, and nobody of it mends. Returns how many more those are. */
    static int starve(MinecraftServer server, RivalCity city, long today) {
        RivalCity c = city.starving(today + BlockadeRules.LAID_LOW, today);
        int weak = Math.min(c.guards(today), BlockadeRules.fallOut(dev.primordia.core.civ.rival.Garrisons.home(c).size()));
        RivalCityData.get(server).put(c.withHurt(weak, today + BlockadeRules.LAID_LOW, today));
        return weak;
    }

    /** A dawn for a city: one that was shut in eats a day of its store, and with nothing left a tenth of its garrison is too weak to fight. Its gates stay shut, as in Bannerlord. */
    public static void dayOver(MinecraftServer server, RivalCity c, boolean shutIn) {
        Siege s = on(server, c.id()).orElse(null);
        if (s == null) {
            if (shutIn) LordSieges.dayOver(server, c);
            return;
        }
        s.stood = s.manned = 0;
        Data.get(server).setDirty();
        Town t = TownSavedData.get(server).get(s.town).orElse(null);
        if (!Storm.on(server, s) || t == null) return;
        if (!shutIn) {
            // Carts got in: a day's food, and nobody is starving any more.
            s.food = Math.min(s.holds, s.food + 1);
            fed(server, s, WorldClock.day(server));
            return;
        }
        if (s.tunnel && (s.spared = !s.spared)) { // every second day's food comes in under the ground
            tell(server, t, Notify.text("civ.siege.tunnel", c.name(), s.food).withStyle(ChatFormatting.GRAY));
            return;
        }
        if (s.food > 0) {
            s.food--;
            tell(server, t, Notify.text("civ.siege.hungry", c.name(), s.food).withStyle(ChatFormatting.GRAY));
            return;
        }
        int weak = starve(server, c, WorldClock.day(server));
        s.empty++;
        tell(server, t, (weak > 0 ? Notify.text("civ.siege.starving", c.name(), weak) : Notify.text("civ.siege.nobody_left", c.name())).withStyle(ChatFormatting.GOLD));
    }

    /** Ends a siege and takes its banner down. */
    static void endAndClear(MinecraftServer server, ServerLevel level, Siege s) {
        end(server, s);
        if (level.isLoaded(s.banner) && level.getBlockState(s.banner).is(WAR_BANNER.get())) level.removeBlock(s.banner, false);
    }

    /** After any siege night ends, for good or for now: no visitors from any city for 3 online days (4.6). */
    static void after(MinecraftServer server, Siege s) {
        long until = TownSavedData.get(server).onlineDays(s.town) + SiegeRules.NO_VISITORS_DAYS;
        for (UUID city : RivalCityData.get(server).atlas(s.town)) RivalCities.noVisitorsUntil(server, city, s.town, until);
    }

    /** Stands the city down: guards home, gates open, the bar gone. The saved siege stays (dawn) or goes (end). */
    static void stand(MinecraftServer server, Siege s) {
        Climbs.clear(server, s);
        SiegeAllies.home(server, s.city);
        Night n = nights.get().remove(s.city);
        Optional<RivalCity> c = RivalCityData.get(server).get(s.city);
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim)));
        if (n != null) {
            n.bar.removeAllPlayers();
            if (level != null) CityGuards.settle(level, s.city, n, WorldClock.day(server) + RivalArmies.HEALED);
            if (level != null) CityGuards.dismiss(level, n);
        }
        if (c.isPresent() && level != null) {
            Geo g = Geo.of(server, c.get());
            if (g.walled()) for (SiegeRules.Gate gate : g.gates()) {
                setGate(level, c.get(), g, gate, false);
                if (g.innerWall(c.get())) setGate(level, g.middle(), gate, false, g.innerRing());
            }
            for (Entity e : RivalCityWorld.folk(server, s.city)) if (e instanceof CreatureEntity ce && ce.isDowned()) ce.getUp(1);
        }
    }

    static void end(MinecraftServer server, Siege s) {
        stand(server, s);
        SiegeCamp.abandon(server, s);
        Breaches.mend(server, s);
        long today = WorldClock.day(server);
        if (Storm.on(server, s)) Data.get(server).wear(s.city, s.walls, today);
        fed(server, s, today);
        if (RivalCityData.get(server).get(s.city).isPresent() && TownSavedData.get(server).get(s.town).isPresent()) {
            RivalCities.putProgress(server, s.city, s.town, AtlasView.FORCE, AtlasView.SIEGE, 0);
            RivalCities.putProgress(server, s.city, s.town, AtlasView.FORCE, AtlasView.KEPT, 0);
        }
        Data.get(server).remove(s.city);
    }

    // ---- who fights whom -------------------------------------------------------------------------------------------------

    /** Whether a city folk is on tonight's siege duty (its city's day-and-night routine leaves it be). */
    public static boolean onDuty(net.minecraft.world.entity.Entity e) {
        return CityGuards.onDuty(e);
    }

    /** Whether a besieged city's defender may hit {@code e} with a blow that sweeps wide: only the besiegers. */
    public static boolean defendsAgainst(CreatureEntity guard, LivingEntity e) {
        return CityGuards.fights(guard, e);
    }

    /** Whether a defender holds a post now, and so makes no move that carries it off. */
    public static boolean keepsPost(CreatureEntity guard) {
        return CityGuards.holds(guard);
    }

    /** Whether it is a defender on its feet on the ground, who can dodge or brace: not one up on the wall or at an engine. */
    public static boolean watchesMoves(CreatureEntity e) {
        return CityGuards.watches(e);
    }

    /** Whether it is one of the troops a party brought into tonight's assault on some city. */
    public static boolean storms(CreatureEntity e) {
        for (Night n : nights.get().values()) if (n.stormers.has(e)) return true;
        return false;
    }

    /** Two defenders of one city, or two of the troops who attack it. */
    public static boolean together(CreatureEntity a, CreatureEntity b) {
        if (CityGuards.together(a, b)) return true;
        for (Night n : nights.get().values()) if (n.stormers.has(a) && n.stormers.has(b)) return true;
        return false;
    }

    /** Whether a city's folk may be hurt by {@code by}: only its fighters, only by the besiegers, only at night. */
    public static boolean fightable(MinecraftServer server, Entity victim, Entity by) {
        Optional<UUID> city = RivalCityWorld.cityOf(victim);
        if (city.isEmpty() || by == null) return false;
        Optional<Siege> s = Data.get(server).on(city.get());
        if (s.isEmpty() || !s.get().fighting() || !attacker(s.get(), by)) return false;
        String role = victim.getPersistentData().getString("PrimordiaCityRole");
        if (role.equals(GUARD) || role.equals(MILITIA) || role.equals(HONOUR)) return true;
        Night n = nights.get().get(city.get());
        return n != null && victim.getUUID().equals(n.chief) && s.get().phase == SiegeRules.Phase.CAPTAIN;
    }

    /** City folk go down instead of dying while their city is besieged; who of the garrison is dead is said afterwards. */
    public static boolean goesDown(CreatureEntity c) {
        if (c.getServer() == null) return false;
        Optional<UUID> city = RivalCityWorld.cityOf(c);
        return city.isPresent() && Data.get(c.getServer()).on(city.get()).map(Siege::fighting).orElse(false);
    }

    /** The bell of the city whose chief this is, while it makes its last stand there: it fights as a champion. */
    public static Optional<BlockPos> captain(CreatureEntity c) {
        if (c.getServer() == null) return Optional.empty();
        return RivalCityWorld.cityOf(c).filter(city -> nights.get().containsKey(city)).flatMap(city -> {
            Night n = nights.get().get(city);
            boolean stands = c.getUUID().equals(n.chief) && !n.yielded
                    && n.fight == null && Data.get(c.getServer()).on(city).filter(s -> s.fighting() && s.phase == SiegeRules.Phase.CAPTAIN).isPresent();
            return stands ? RivalCityData.get(c.getServer()).get(city).map(r -> Geo.of(c.getServer(), r).bell()) : Optional.empty();
        });
    }

    /** The chief of this city while it makes its last stand by the bell. */
    private static Optional<CreatureEntity> captain(ServerLevel level, UUID city) {
        Night n = nights.get().get(city);
        return n != null && n.chief != null && level.getEntity(n.chief) instanceof CreatureEntity c && captain(c).isPresent() ? Optional.of(c) : Optional.empty();
    }

    /** The chief a town's crewed vehicle here may come to blows with, if this is its siege. */
    public static Optional<CreatureEntity> captainFor(ServerLevel level, UUID town, UUID city) {
        return Data.get(level.getServer()).on(city).filter(s -> s.town.equals(town)).flatMap(s -> captain(level, city));
    }

    /** The chief yields at a quarter of its health (4.5 step 6). */
    static void chiefYields(LivingIncomingDamageEvent e) {
        if (e.getEntity().level().isClientSide || e.getEntity().getServer() == null) return;
        Optional<UUID> city = RivalCityWorld.cityOf(e.getEntity());
        if (city.isEmpty()) return;
        Night n = nights.get().get(city.get());
        if (n == null || !e.getEntity().getUUID().equals(n.chief)) return;
        LivingEntity chief = e.getEntity();
        if (n.yielded || n.fight != null && n.fight.governorDown) { e.setCanceled(true); return; }
        float floor = (float) (chief.getMaxHealth() * SiegeRules.CHIEF_YIELDS);
        if (chief.getHealth() - e.getAmount() <= floor && fightable(chief.getServer(), chief, e.getSource().getEntity())) {
            e.setCanceled(true);
            chief.setHealth(floor);
            if (n.fight != null) {
                n.fight.governorDown = true;
                TownSavedData.get(chief.getServer()).get(Data.get(chief.getServer()).on(city.get()).orElseThrow().town).ifPresent(t -> tell(chief.getServer(), t,
                        Notify.text("civ.storm.governor_yields", chief.getName()).withStyle(ChatFormatting.GOLD)));
                return;
            }
            n.yielded = true;
            if (chief instanceof CreatureEntity c) c.champion().over();
        }
    }

    // ---- the vehicles' hooks ----------------------------------------------------------------------------------------------

    /** Whether a vehicle's ram does anything there. A city no town holds is stormed by creatures, whose gates no cart breaks: its driver is told so. A boat still breaks a harbour's chain. */
    private static boolean rams(Entity vehicle, UUID city) {
        Siege s = Data.get(vehicle.getServer()).on(city).orElse(null);
        if (s == null || !Storm.on(vehicle.getServer(), s) || !(vehicle instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v) || v.design().chassis().domain != dev.primordia.core.civ.vehicle.VehiclePart.Domain.LAND) return true;
        if (v.getFirstPassenger() instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.DANGER, "civ.storm.cart_ram");
        return false;
    }

    /** A ram is working a city's gate: the gate it touches fills at the ram's rate for the next 2 seconds. */
    public static void ramAtGate(MinecraftServer server, UUID city, BlockPos at) {
        ramAtGate(server, city, at, 0);
    }

    /** As above, so much harder: a share of what a ram does. */
    private static void ramAtGate(MinecraftServer server, UUID city, BlockPos at, double harder) {
        Optional<Siege> s = Data.get(server).on(city);
        Optional<RivalCity> c = RivalCityData.get(server).get(city);
        if (s.isEmpty() || !s.get().fighting() || c.isEmpty()) return;
        Geo g = Geo.of(server, c.get());
        Night n = night(s.get(), c.get());
        for (SiegeRules.Gate gate : g.gates())
            if (flat(Vec3.atBottomCenterOf(at), g.face(gate, 1)) <= SiegeRules.AT_GATE + 2) {
                n.ramUntil[gate.ordinal()] = WorldClock.now(server) + 2 * SECOND;
                n.ramHarder[gate.ordinal()] = harder;
            }
    }

    /** A giant charmed by a town is at a gate its town fights for: it breaks it as a ram does. */
    public static void giantAtGate(ServerLevel level, UUID town, LivingEntity giant) {
        String dim = level.dimension().location().toString();
        for (Siege s : List.copyOf(Data.get(level.getServer()).all()))
            if (s.town.equals(town) && s.dim.equals(dim) && s.fighting()) ramAtGate(level.getServer(), s.city, giant.blockPosition());
    }

    /** A crewed catapult sees the square: the meter doesn't drain for the next 2 seconds. */
    public static void catapultWatching(MinecraftServer server, UUID city) {
        Optional<Siege> s = Data.get(server).on(city);
        Optional<RivalCity> c = RivalCityData.get(server).get(city);
        if (s.isEmpty() || !s.get().fighting() || c.isEmpty()) return;
        night(s.get(), c.get()).catapultUntil = WorldClock.now(server) + 2 * SECOND;
    }

    public static void catapultHit(ServerLevel level, UUID city, BlockPos at) { catapultHit(level, city, at, null); }

    /** A catapult stone landed: watchers and honour guards within 3 blocks duck for 8 seconds (4.3), and a champion staggers. */
    public static void catapultHit(ServerLevel level, UUID city, BlockPos at, @javax.annotation.Nullable LivingEntity crew) {
        MinecraftServer server = level.getServer();
        Night n = nights.get().get(city);
        long now = WorldClock.now(server);
        if (n != null) CityGuards.duck(level, n, at, now + GuardRules.DUCK_TICKS);
        if (crew != null) captain(level, city).filter(c -> flat(c.position(), Vec3.atBottomCenterOf(at)) <= ChampionRules.LOB_RANGE).ifPresent(c -> c.champion().lobbed(crew));
        Optional<Siege> s = Data.get(server).on(city);
        Optional<RivalCity> c = RivalCityData.get(server).get(city);
        if (n == null || s.isEmpty() || c.isEmpty()) return;
        Geo g = Geo.of(server, c.get());
        // An engine over a gate takes the stone; with none standing there the gate does.
        if (Storm.on(server, s.get()) && !CityEngines.standsAt(s.get(), c.get(), g, at))
            TownSavedData.get(server).get(s.get().town).ifPresent(t -> Storm.stone(level, s.get(), c.get(), t, g, n, at));
        for (EngineRules.Place p : CityEngines.hit(s.get(), c.get(), g, at, now))
            TownSavedData.get(server).get(s.get().town).ifPresent(t -> tell(server, t, Notify.text("civ.sieges.engine_out",
                    Component.translatable("primordia.engine." + p.kind().id), p.gate().name().toLowerCase(), c.get().name()).withStyle(ChatFormatting.GOLD)));
        Data.get(server).setDirty();
    }

    /** The engine a besieger's catapult at an offset from the city's centre should throw at, if one stands in range. */
    public static Optional<int[]> catapultAim(MinecraftServer server, UUID city, double dx, double dz) {
        Optional<Siege> s = Data.get(server).on(city);
        Optional<RivalCity> c = RivalCityData.get(server).get(city);
        if (s.isEmpty() || c.isEmpty()) return Optional.empty();
        // The chief by the bell comes before anything on the wall.
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.get().dim)));
        if (level != null) {
            var at = captain(level, city).map(e -> new int[]{e.getBlockX() - c.get().x(), e.getBlockZ() - c.get().z()})
                    .filter(o -> Math.hypot(o[0] - dx, o[1] - dz) <= dev.primordia.core.civ.vehicle.SiegeHooks.CATAPULT_RANGE);
            if (at.isPresent()) return at;
        }
        Geo g = Geo.of(server, c.get());
        double range = dev.primordia.core.civ.vehicle.SiegeHooks.CATAPULT_RANGE;
        Optional<int[]> engine = CityEngines.nearest(s.get(), c.get(), g, dx, dz, range).map(p -> new int[]{p.dx(), p.dz()});
        return engine.isPresent() || !Storm.on(server, s.get()) ? engine : Storm.gateAim(s.get(), g, dx, dz, range);
    }

    /** Whether a town's vehicle here is in a siege of its town's, by day or by night, and whether it is being fought now. */
    public static boolean around(MinecraftServer server, UUID town, Level level, Vec3 at, boolean fighting) {
        String dim = level.dimension().location().toString();
        for (Siege s : Data.get(server).all()) {
            if (!s.town.equals(town) || !s.dim.equals(dim) || fighting && !s.fighting()) continue;
            Optional<RivalCity> c = RivalCityData.get(server).get(s.city);
            // The banner stands up to 64 blocks from a gate, and the vehicles gather there.
            if (c.isPresent() && Geo.of(server, c.get()).area().inflate(SiegeRules.BANNER_RANGE, 64, SiegeRules.BANNER_RANGE).contains(at)) return true;
        }
        return false;
    }

    /** Whether anybody's siege is on over this ground, by day or by night. */
    public static boolean over(ServerLevel level, Vec3 at) {
        String dim = level.dimension().location().toString();
        for (Siege s : Data.get(level.getServer()).all())
            if (s.dim.equals(dim) && RivalCityData.get(level.getServer()).get(s.city)
                    .filter(c -> Geo.of(level.getServer(), c).area().inflate(SiegeRules.BANNER_RANGE, 64, SiegeRules.BANNER_RANGE).contains(at)).isPresent()) return true;
        return false;
    }

    /** Whether a point is on the ground a siege is fought over: the city, and as far out as a banner may stand. */
    static boolean ground(MinecraftServer server, Siege s, Entity e) {
        return s.dim.equals(e.level().dimension().location().toString()) && RivalCityData.get(server).get(s.city)
                .map(c -> Geo.of(server, c).area().inflate(SiegeRules.BANNER_RANGE, 64, SiegeRules.BANNER_RANGE).contains(e.position())).orElse(false);
    }

    /** The places of the war party that are taken: vehicles that left are out of it, knocked-out ones keep theirs until dawn. */
    static int party(ServerLevel level, Siege s) {
        s.party.removeIf(id -> !(level.getEntity(id) instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v) || v.isRemoved()
                || !v.knockedOut() && !ground(level.getServer(), s, v));
        return s.party.size() + s.builds.size();
    }

    /** How many places the camp has: four, or three in a war between towns. */
    static int places(MinecraftServer server, Siege s) {
        return Storm.on(server, s) ? AssaultRules.PLOTS : dev.primordia.core.civ.vehicle.SiegeHooks.WAR_PARTY_VEHICLES;
    }

    /**
     * Whether a town's war vehicle counts in the siege it stands in: as many do as the camp has places, and one more does
     * nothing until one of them leaves. Outside a siege of its town's, always.
     */
    public static boolean inParty(ServerLevel level, dev.primordia.neoforge.civ.vehicle.VehicleEntity v) {
        for (Siege s : Data.get(level.getServer()).all()) {
            if (!s.town.equals(v.town()) || !ground(level.getServer(), s, v)) continue;
            if (s.party.contains(v.getUUID())) return true;
            int places = places(level.getServer(), s);
            if (party(level, s) < places) return s.party.add(v.getUUID());
            for (Entity p : v.getPassengers()) if (p instanceof ServerPlayer sp)
                Notify.bar(sp, Notify.Tone.HINT, "civ.sieges.party_full", places);
            return false;
        }
        return true;
    }

    /** Whether a town's own siege of a city is being fought now. */
    public static boolean besieges(MinecraftServer server, UUID town, UUID city) {
        return Data.get(server).on(city).filter(s -> s.town.equals(town) && s.fighting()).isPresent();
    }

    /** Whether a war wagon or a patrol skiff belongs to a night of siege going on now. */
    public static boolean isSortie(dev.primordia.neoforge.civ.vehicle.VehicleEntity v) {
        Night n = v.sortie() == null ? null : nights.get().get(v.sortie());
        return n != null && (v.getUUID().equals(n.sortie) || n.patrol.containsKey(v.getUUID()));
    }

    /** Whether a town's bolt thrower, worked by {@code by}, may shoot at {@code e}: who it fights here and now. */
    public static boolean boltFoe(ServerLevel level, UUID town, LivingEntity by, LivingEntity e) {
        MinecraftServer server = level.getServer();
        if (town == null || !e.isAlive()) return false;
        if (e instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v)
            return !v.knockedOut() && (v.sortie() != null ? isSortie(v) && Data.get(server).on(v.sortie()).filter(s -> s.town.equals(town)).isPresent()
                    : v.town() != null && PlayerSieges.opposed(server, town, v.town()));
        if (e instanceof CreatureEntity c && c.isDowned() || e.getVehicle() instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity) return false;
        if (TownRaids.isRaider(e) || dev.primordia.neoforge.tribe.RivalRaids.isRaider(e))
            return TownSavedData.get(server).get(town).filter(t -> TownRaids.near(t, level, e.position())).isPresent();
        return RivalCityWorld.cityOf(e).flatMap(c -> Data.get(server).on(c)).filter(s -> s.town.equals(town)).isPresent() && fightable(server, e, by);
    }

    /**
     * Someone uses a siege tower. Docked at a gate's side of the wall, while that gate is shut, it takes them and their
     * companions beside them over to the gate's winch. Returns false when it is only a wagon to climb aboard.
     */
    public static boolean climb(ServerPlayer p, dev.primordia.neoforge.civ.vehicle.VehicleEntity v) {
        ServerLevel level = p.serverLevel();
        for (Siege s : Data.get(p.server).all()) {
            if (!s.town.equals(v.town()) || !s.fighting() || !ground(p.server, s, v)) continue;
            RivalCity c = RivalCityData.get(p.server).get(s.city).orElseThrow();
            Geo g = Geo.of(p.server, c);
            var gate = g.walled() ? g.line().towerDocks(v.getX() - g.x() - 0.5, v.getZ() - g.z() - 0.5) : Optional.<SiegeRules.Gate>empty();
            if (gate.isEmpty() || s.open(gate.get()) || !inParty(level, v)) return false;
            Vec3 at = overTheWall(level, p, g, gate.get());
            List<TamableAnimal> with = level.getEntitiesOfClass(TamableAnimal.class, v.getBoundingBox().inflate(8),
                    a -> a.isAlive() && p.getUUID().equals(a.getOwnerUUID()) && !a.isPassenger() && !(a instanceof CreatureEntity x && x.isDowned()));
            p.teleportTo(at.x, at.y, at.z);
            for (TamableAnimal a : with) {
                a.getNavigation().stop();
                a.teleportTo(at.x, at.y, at.z);
            }
            level.playSound(null, v.blockPosition(), PrimordiaSounds.VEHICLE_CREAK.get(), SoundSource.NEUTRAL, 1.2f, 0.7f);
            Notify.bar(p, Notify.Tone.NEWS, "civ.sieges.over_the_wall", gate.get().name().toLowerCase(), SiegeRules.WINCH / SECOND);
            return true;
        }
        return false;
    }

    /** A free spot inside a gate, in reach of its winch. */
    static Vec3 overTheWall(ServerLevel level, LivingEntity p, Geo g, SiegeRules.Gate gate) {
        Vec3 w = g.winch(gate, g.ring());
        for (int in = 1; in <= 3; in++) for (int side = 0; side <= 2; side++) {
            Vec3 mid = g.face(gate, 0);
            double sx = Math.signum(mid.x - w.x) * side, sz = Math.signum(mid.z - w.z) * side;
            Vec3 at = gate.dx == 0 ? new Vec3(w.x + sx, w.y, w.z - gate.dz * in) : new Vec3(w.x - gate.dx * in, w.y, w.z + sz);
            if (flat(at, w) <= SiegeRules.AT_WINCH && level.noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(at))) return at;
        }
        return g.face(gate, -1);
    }

    // ---- telling ---------------------------------------------------------------------------------------------------------

    /** Whether a player is where an assault on a city goes on now: in its camp or by the city. */
    public static boolean assaults(ServerPlayer p) {
        for (Siege s : Data.get(p.server).sieges.values())
            if (s.fighting() && s.dim.equals(p.level().dimension().location().toString()) && (SiegeCamp.inCamp(s, p)
                    || RivalCityData.get(p.server).get(s.city).filter(c -> Math.hypot(c.x() - p.getX(), c.z() - p.getZ()) <= c.reach() + dev.primordia.core.civ.war.SiegeTuning.now().campRange()).isPresent())) return true;
        return false;
    }

    public static Optional<Siege> on(MinecraftServer server, UUID city) {
        return Data.get(server).on(city);
    }

    /** One line on how a siege stands, for the banner and the Atlas. */
    public static String line(MinecraftServer server, Siege s) {
        String name = RivalCityData.get(server).get(s.city).map(RivalCity::name).orElse("the city");
        return switch (s.phase) {
            case DECLARED -> "Siege of " + name + (Storm.on(server, s) ? ": in camp" : ": opens at dusk") + (s.meter > 0 ? ", " + Math.round(s.meter * 100) + "% kept" : "") + ".";
            case OPEN -> "Siege of " + name + (Storm.on(server, s) ? ": the assault is on, " + Math.round(s.meter * 100) + "% of its defenders beaten." : ": square " + Math.round(s.meter * 100) + "%.");
            case CAPTAIN -> Storm.on(server, s) ? "Siege of " + name + ": the fight for its hall." : "Siege of " + name + ": the " + head(RivalCityData.get(server).get(s.city).map(RivalCity::castle).orElse(false)) + " stands by the bell.";
            case BELL -> "Siege of " + name + ": hold the bell rope.";
        };
    }

    /** Sneak-using the banner takes a Merchant city's offer: its money, and the siege ends (4.5). */
    static boolean takePayoff(ServerPlayer p, BlockPos pos) {
        String dim = p.level().dimension().location().toString();
        for (Siege s : Data.get(p.server).all()) {
            if (!s.dim.equals(dim) || !s.banner.equals(pos)) continue;
            Night n = nights.get().get(s.city);
            Optional<Town> t = TownSavedData.get(p.server).get(s.town);
            if (n == null || n.payoff <= 0 || s.phase != SiegeRules.Phase.OPEN || t.isEmpty()
                    || !RivalCities.members(p.server, t.get()).contains(p.getUUID())) return false;
            long take = RivalCities.takeStock(p.server, s.city, Resource.WEALTH, n.payoff);
            dev.primordia.neoforge.civ.TownStores.add(p.server, s.town, Resource.WEALTH, take, dev.primordia.core.money.MoneyRules.LOOT);
            String name = RivalCityData.get(p.server).get(s.city).map(RivalCity::name).orElse("The city");
            tell(p.server, t.get(), Notify.text("civ.sieges.pays_wealth_leaves_siege", name, amount(Resource.WEALTH, take), t.get().name())
                    .withStyle(ChatFormatting.GOLD));
            after(p.server, s);
            end(p.server, s);
            p.level().removeBlock(pos, false);
            return true;
        }
        return false;
    }

    static void describe(ServerPlayer p, BlockPos pos) {
        String dim = p.level().dimension().location().toString();
        for (Siege s : Data.get(p.server).all())
            if (s.dim.equals(dim) && s.banner.equals(pos)) {
                p.displayClientMessage(Component.literal(line(p.server, s)).withStyle(ChatFormatting.GOLD), true);
                return;
            }
        Notify.bar(p, Notify.Tone.NOTE, "civ.sieges.this_banner_declares_nothing");
    }

    static void tell(MinecraftServer server, Town t, Component msg) {
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            dev.primordia.neoforge.util.Notify.event(p, "town", msg);
        }
    }

    // ---- for tests -------------------------------------------------------------------------------------------------------

    /** A siege of a city by a town, as if its banner had been planted by day. */
    public static void forTestsDeclared(MinecraftServer server, UUID city, UUID town, String dim, BlockPos banner) {
        Siege s = new Siege(city, town, dim, banner);
        s.declaredDay = WorldClock.day(server); // else the siege is as old as the world, which earlier tests have aged
        Data.get(server).put(s);
    }

    /** The siege as it comes back from the save. */
    public static void forTestsReload(MinecraftServer server, UUID city) {
        Data d = Data.get(server);
        d.on(city).ifPresent(s -> d.put(Data.load(d.save(new CompoundTag(), server.registryAccess()), server.registryAccess()).sieges.get(city)));
    }

    /** The siege as it comes back from a save of an older version, in which {@code change} was made to it. */
    public static void forTestsReload(MinecraftServer server, UUID city, int version, java.util.function.Consumer<CompoundTag> change) {
        Data d = Data.get(server);
        CompoundTag saved = d.save(new CompoundTag(), server.registryAccess());
        saved.putInt(dev.primordia.neoforge.save.Versioned.TAG, version);
        for (Tag x : saved.getList("Sieges", Tag.TAG_COMPOUND)) if (((CompoundTag) x).getUUID("City").equals(city)) change.accept((CompoundTag) x);
        d.put(Data.load(saved, server.registryAccess()).sieges.get(city));
    }

    /** One siege out of a saved file. */
    public static Siege forTestsLoad(CompoundTag saved, HolderLookup.Provider registries, UUID city) {
        return Data.load(saved, registries).on(city).orElseThrow();
    }

    /** A defender of a war's city was online at midday today. */
    public static void forTestsSeen(MinecraftServer server, UUID city) {
        Data.get(server).on(city).ifPresent(s -> s.seenDay = WorldClock.day(server));
    }

    /** A siege begun in a war between towns. */
    public static void forTestsInWar(MinecraftServer server, UUID city) {
        Data.get(server).on(city).ifPresent(s -> s.war = true);
    }

    /** Runs one second of a siege, as if it were night or day. */
    public static void forTestsStep(MinecraftServer server, UUID city, boolean night) {
        Data.get(server).on(city).ifPresent(s -> step(server, s, night));
    }

    /** One second of the camp with somebody in it or not, by day. */
    public static void forTestsCamp(ServerLevel level, UUID city, int seconds) {
        for (int i = 0; i < seconds; i++) step(level.getServer(), Data.get(level.getServer()).on(city).orElseThrow(), false);
    }

    /** For how many days a besieged city still has food. */
    public static int forTestsFood(MinecraftServer server, UUID city) {
        return on(server, city).orElseThrow().food;
    }

    /** What a besieged city lives on from now on, with as many days of food as its stores were good for. */
    public static void forTestsLarder(MinecraftServer server, UUID city, dev.primordia.core.civ.war.Larder l) {
        Siege s = on(server, city).orElseThrow();
        s.larder = l;
        s.tunnel = l == dev.primordia.core.civ.war.Larder.TUNNEL;
    }

    /** Whether food still comes in under the ground. */
    public static boolean forTestsTunnel(MinecraftServer server, UUID city) {
        return on(server, city).orElseThrow().tunnel;
    }

    /** What the walls have lost from now on. */
    public static void forTestsWear(MinecraftServer server, UUID city, double lost) {
        Data.get(server).on(city).ifPresent(s -> s.walls = lost);
    }

    /** What a city's walls would lack if a siege of it began on a day. */
    public static double forTestsWorn(MinecraftServer server, UUID city, long day) {
        return Data.get(server).worn(city, day);
    }

    /** The middle of the breach in a city's wall on the ring, at the city's ground, if there is one. */
    public static Optional<BlockPos> forTestsBreach(MinecraftServer server, UUID city) {
        return on(server, city).map(s -> s.breach).map(Breaches.Breach::middle);
    }

    /** The same of the second one, and how far the walls are towards it from now on. */
    public static Optional<BlockPos> forTestsSecondBreach(MinecraftServer server, UUID city) {
        return on(server, city).map(s -> s.breach2).map(Breaches.Breach::middle);
    }

    public static void forTestsWearMore(MinecraftServer server, UUID city, double lost) {
        Data.get(server).on(city).ifPresent(s -> s.more = lost);
    }

    /** What the walls have lost, 0 to 1. */
    public static double forTestsWalls(MinecraftServer server, UUID city) {
        return Data.get(server).on(city).map(s -> s.walls).orElse(0.0);
    }

    /** The garrison comes out against the camp now. Returns the army it is, if it did. */
    public static Optional<UUID> forTestsSally(ServerLevel level, UUID city) {
        Siege s = Data.get(level.getServer()).on(city).orElseThrow();
        Blockade.sally(level, s, RivalCityData.get(level.getServer()).get(city).orElseThrow(), TownSavedData.get(level.getServer()).get(s.town).orElseThrow());
        return Optional.ofNullable(s.sally);
    }

    /** Whether the garrison would come out against the camp as it stands. */
    public static boolean forTestsWouldSally(ServerLevel level, UUID city) {
        return Blockade.comesOut(level, Data.get(level.getServer()).on(city).orElseThrow(), RivalCityData.get(level.getServer()).get(city).orElseThrow());
    }

    /** The besiegers' own troops who are in the city. */
    public static List<CreatureEntity> forTestsStormers(UUID city) {
        return nights.get().containsKey(city) ? nights.get().get(city).stormers.all() : List.of();
    }

    /** The ways in that a hero leads. */
    public static java.util.Set<String> forTestsLed(ServerLevel level, UUID city) {
        return nights.get().get(city).stormers.led(level, Data.get(level.getServer()).on(city).orElseThrow(), Geo.of(level.getServer(), RivalCityData.get(level.getServer()).get(city).orElseThrow()));
    }

    /** Troops who work an engine get off it for a player who wants it. */
    public static void makeRoom(dev.primordia.neoforge.civ.vehicle.VehicleEntity v) {
        for (Entity e : List.copyOf(v.getPassengers())) for (Night n : nights.get().values()) if (n.stormers.has(e)) e.stopRiding();
    }

    /** Where a city's wall runs. */
    public static Walls forTestsLine(MinecraftServer server, UUID city) {
        return Geo.of(server, RivalCityData.get(server).get(city).orElseThrow()).line();
    }

    /** How much of a gate's health is gone, 0 to 1. */
    public static double forTestsGate(MinecraftServer server, UUID city, SiegeRules.Gate gate) {
        return on(server, city).orElseThrow().gates[gate.ordinal()];
    }

    /** Those of them who fight, and don't run. */
    public static List<CreatureEntity> forTestsSteady(UUID city) {
        return nights.get().containsKey(city) ? nights.get().get(city).stormers.fighting() : List.of();
    }

    /** Sends a defender after whoever is at a place. */
    public static void forTestsHunt(CreatureEntity guard, BlockPos at) {
        CityGuards.hunts(guard, at);
    }

    /** Whether the besiegers' troops have been sent in. */
    public static boolean forTestsSentIn(UUID city) {
        return nights.get().get(city).stormers.sentIn();
    }

    /** The way in that a defender holds: "gate/NORTH", "breach", "climb/..", "tower/..", or nothing. */
    public static BlockPos forTestsPost(CreatureEntity guard) {
        return CityGuards.postOf(guard);
    }

    public static String forTestsHolds(UUID city, CreatureEntity guard) {
        return LaneGuards.holds(nights.get().get(city), guard.getUUID());
    }

    /** The chief has yielded and the bell rope is held. */
    public static void forTestsWin(ServerLevel level, UUID city) {
        Siege s = Data.get(level.getServer()).on(city).orElseThrow();
        RivalCity c = RivalCityData.get(level.getServer()).get(city).orElseThrow();
        win(level.getServer(), level, s, c, TownSavedData.get(level.getServer()).get(s.town).orElseThrow(), Geo.of(level.getServer(), c));
    }

    public static void forTestsSetMeter(MinecraftServer server, UUID city, double meter) {
        Data.get(server).on(city).ifPresent(s -> { s.meter = meter; Data.get(server).setDirty(); });
    }

    /** The gates of a city stay shut: on the open test field troops walk round to the winches, which walls would keep them from. */
    public static void forTestsShut(MinecraftServer server, UUID city) {
        Data.get(server).on(city).ifPresent(s -> java.util.Arrays.fill(s.open, false));
        Night n = nights.get().get(city);
        if (n != null) java.util.Arrays.fill(n.winch, 0);
    }

    /** A gate goes down now. */
    public static void forTestsOpenGate(ServerLevel level, UUID city, SiegeRules.Gate gate) {
        Siege s = on(level.getServer(), city).orElseThrow();
        RivalCity c = RivalCityData.get(level.getServer()).get(city).orElseThrow();
        s.gates[gate.ordinal()] = 1;
        openGate(level, s, c, TownSavedData.get(level.getServer()).get(s.town).orElseThrow(), Geo.of(level.getServer(), c), gate);
    }

    public static boolean forTestsOpen(MinecraftServer server, UUID city, SiegeRules.Gate gate) {
        return Data.get(server).on(city).filter(s -> s.open(gate)).isPresent();
    }

    /** The city's war wagon, while it is out. */
    public static Optional<dev.primordia.neoforge.civ.vehicle.VehicleEntity> forTestsSortie(ServerLevel level, UUID city) {
        Night n = nights.get().get(city);
        return n == null || n.sortie == null ? Optional.empty()
                : Optional.ofNullable(level.getEntity(n.sortie) instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v ? v : null);
    }

    public static List<CreatureEntity> forTestsDefenders(ServerLevel level, UUID city) {
        Night n = nights.get().get(city);
        return n == null ? List.of() : CityGuards.all(level, n);
    }

    public static boolean forTestsDucks(CreatureEntity c) { return CityGuards.ducks(c); }

    /** Test hook. */
    public static Optional<CreatureEntity> forTestsChief(ServerLevel level, UUID city) {
        Night n = nights.get().get(city);
        return n == null || n.chief == null ? Optional.empty()
                : Optional.ofNullable(level.getEntity(n.chief) instanceof CreatureEntity c ? c : null);
    }

    public static void forTestsExpireCatapult(UUID city) {
        Night n = nights.get().get(city);
        if (n != null) n.catapultUntil = 0;
    }

    public static boolean forTestsTakePayoff(ServerPlayer p, BlockPos banner) {
        return takePayoff(p, banner);
    }

    /** For tests: whether tonight's rally at a city has happened. */
    public static boolean forTestsRallied(UUID city) {
        Night n = nights.get().get(city);
        return n != null && n.rallied;
    }

    public static int forTestsGarrison(UUID city) {
        Night n = nights.get().get(city);
        return n == null ? 0 : n.garrison;
    }

    public static void forTestsForget(MinecraftServer server, UUID city) {
        Data.get(server).on(city).ifPresent(s -> end(server, s));
    }
}
