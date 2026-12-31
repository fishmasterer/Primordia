package dev.primordia.neoforge.civ.war;

import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.war.LordRaidRules;
import dev.primordia.core.civ.war.TownRaidRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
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
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Rival cities raiding your town (research 9.4 and 9.5): the city that likes the town least sends a messenger, then
 * raiders at dusk on the day it named. They fight your players, companions and posted guards (all of whom go down
 * rather than die) and make for your square. Holding the square with nobody defending it carries off a fifth of the
 * stockpile and food. Killing them all, or lasting till dawn, beats the raid. With nobody home, the guards settle it by
 * numbers. Blocks are never broken. Town raids replace the tribe's rival raids once the Hall stands.
 */
public final class TownRaids {
    private TownRaids() {}

    public static final String TAG = "PrimordiaTownRaid", TAG_CITY = "PrimordiaTownRaidCity";
    static final int SECOND = 20;

    public enum Outcome { DEFENDED, HELD_AWAY, GAVE_UP, LOST, LOST_AWAY, CALLED_OFF }

    // ---- the saved schedule -------------------------------------------------------------------------------------------

    /** One town's raid schedule: the online day of the next raid, who sends it (once announced), and its adaptation. */
    public static final class Plan {
        public final UUID town;
        public long next;
        public UUID raider; // null until announced
        public double adaptation = 1;
        public long beatenDay = -1, lastRaidDay = -1;
        /** The online day until which no rival lord comes to the town, after one took from it. */
        public long lordSafe = -1;
        /** By side: the online day until which that side's lords stay away, after one of them came. */
        public final Map<UUID, Long> lordSame = new LinkedHashMap<>();

        Plan(UUID town) {
            this.town = town;
        }

        public Optional<UUID> announced() {
            return Optional.ofNullable(raider);
        }
    }

    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<UUID, Plan> plans = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_town_raids");
        }

        public Plan of(UUID town) {
            return plans.computeIfAbsent(town, k -> { setDirty(); Plan p = new Plan(k); p.next = TownRaidRules.FIRST_DAY; return p; });
        }

        public void forgetTown(UUID town) {
            if (plans.remove(town) != null) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag l = new ListTag();
            for (Plan p : plans.values()) {
                CompoundTag t = new CompoundTag();
                t.putUUID("Town", p.town);
                t.putLong("Next", p.next);
                if (p.raider != null) t.putUUID("Raider", p.raider);
                t.putDouble("Adaptation", p.adaptation);
                t.putLong("Beaten", p.beatenDay);
                t.putLong("Last", p.lastRaidDay);
                if (p.lordSafe >= 0) t.putLong("LordSafe", p.lordSafe);
                if (!p.lordSame.isEmpty()) {
                    ListTag same = new ListTag();
                    p.lordSame.forEach((side, until) -> {
                        CompoundTag x = new CompoundTag();
                        x.putUUID("Side", side);
                        x.putLong("Until", until);
                        same.add(x);
                    });
                    t.put("LordSame", same);
                }
                l.add(t);
            }
            tag.put("Plans", l);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.TOWN_RAIDS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.TOWN_RAIDS);
            Data d = new Data();
            for (Tag x : tag.getList("Plans", Tag.TAG_COMPOUND)) {
                CompoundTag t = (CompoundTag) x;
                Plan p = new Plan(t.getUUID("Town"));
                p.next = t.getLong("Next");
                if (t.hasUUID("Raider")) p.raider = t.getUUID("Raider");
                p.adaptation = t.getDouble("Adaptation");
                p.beatenDay = t.getLong("Beaten");
                p.lastRaidDay = t.getLong("Last");
                p.lordSafe = t.contains("LordSafe") ? t.getLong("LordSafe") : -1;
                for (Tag y : t.getList("LordSame", Tag.TAG_COMPOUND)) if (((CompoundTag) y).hasUUID("Side")) p.lordSame.put(((CompoundTag) y).getUUID("Side"), ((CompoundTag) y).getLong("Until"));
                d.plans.put(p.town, p);
            }
            return d;
        }
    }

    // ---- the raid in progress (memory only; a restart calls it off) ---------------------------------------------------

    public static final class Raid {
        public final UUID town, city;
        final String name;
        final int count;
        /** Whether it is fought by an army the city sent, which is then missing its losses. */
        final boolean army;
        /** The rival lord who leads it in a war, or null for a city's own raid. */
        UUID lord;
        /** Troops of that lord who have not come yet: they come as those before them fall. */
        int reserve;
        /** A ruler's siege: a square held to the full takes the town (HeldTowns). */
        boolean siege;
        /** The town's people fight the troops that hold it, to have it back. */
        boolean retake;
        final List<CreatureEntity> raiders = new ArrayList<>();
        public double meter;
        /** Whether a member of the town struck a raider with their own hands. */
        boolean fought;
        final ServerBossEvent bar;

        Raid(UUID town, UUID city, String name, int count, boolean army) {
            this.town = town;
            this.city = city;
            this.name = name;
            this.count = count;
            this.army = army;
            bar = new ServerBossEvent(Notify.text("civ.town_raids.raid_by", name), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
        }
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Raid>> active = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: the world closing settles a raid (see stopping)
    /** Lets a game test call a raid on a world where hostile events are off. */
    public static boolean forTestsSummon;
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> ours = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashSet<>()); // memory-only: entities spawned this session

    public static void register() {
        WorldClock.every(SECOND, TownRaids::tick);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            // A raider saved with its chunk outlives its raid: it never comes back.
            if (!e.getLevel().isClientSide() && isRaider(e.getEntity()) && !ours.get().contains(e.getEntity().getUUID())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post e) -> {
            if (!(e.getSource().getEntity() instanceof ServerPlayer p) || e.getNewDamage() <= 0 || !isRaider(e.getEntity())) return;
            for (Raid r : active.get().values()) if (!r.fought && r.raiders.contains(e.getEntity()))
                r.fought = TownSavedData.get(p.server).get(r.town).filter(t -> RivalCities.members(p.server, t).contains(p.getUUID())).isPresent();
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> stopping(e.getServer()));
    }

    public static boolean isRaider(Entity e) {
        return e.getPersistentData().getBoolean(TAG);
    }

    public static Optional<Raid> raidOn(UUID town) {
        return Optional.ofNullable(active.get().get(town));
    }

    /** Whether a raid on this town is being fought round here. */
    public static boolean around(MinecraftServer server, UUID town, net.minecraft.world.level.Level level, Vec3 at) {
        if (raidOn(town).isEmpty()) return false;
        return TownSavedData.get(server).get(town).filter(t -> near(t, level, at)).isPresent();
    }

    /** Within a town's defended ground: as near the Hall as its members must be to be home. */
    static boolean near(Town t, net.minecraft.world.level.Level level, Vec3 at) {
        return t.hall().dim().equals(level.dimension().location().toString()) && at.distanceTo(Vec3.atCenterOf(hall(t))) <= TownRaidRules.PRESENT;
    }

    public static boolean enabled(MinecraftServer server) {
        return PrimordiaConfig.get(PrimordiaConfig.RAIDS) && PrimordiaConfig.get(PrimordiaConfig.RIVALS) && PrimordiaConfig.hostileAllowed(server);
    }

    // ---- the clock -----------------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        if (!enabled(server)) return;
        boolean night = WorldClock.isNight(server);
        for (Raid r : List.copyOf(active.get().values())) step(server, r, night);
        for (Town t : TownSavedData.get(server).all()) plan(server, t, night);
    }

    /** Announces the next raid when its warning comes due, and starts it at dusk on its day. */
    static void plan(MinecraftServer server, Town t, boolean night) {
        if (active.get().containsKey(t.id()) || HeldTowns.is(server, t.id())) return; // nobody raids a town a ruler holds
        Data data = Data.get(server);
        Plan p = data.of(t.id());
        long online = TownSavedData.get(server).onlineDays(t.id());
        int earlier = TownEffects.raidWarningDusks(TownSavedData.get(server).buildings(t.id()));
        if (p.raider == null) {
            if (online < p.next - TownRaidRules.warning(earlier)) return;
            Optional<RivalCity> city = raider(server, t);
            if (city.isEmpty()) {
                // Nobody dislikes the town enough: no raid this time.
                p.next = Math.max(p.next, online) + TownRaidRules.MIN_GAP;
                data.setDirty();
                return;
            }
            p.raider = city.get().id();
            p.next = Math.max(p.next, online + 1);
            data.setDirty();
            long days = p.next - online;
            Sieges.tell(server, t, Notify.text("civ.town_raids.messenger_from_they_will", city.get().name(), t.name(), (days <= 1 ? "tomorrow" : "in " + days + " days")).withStyle(ChatFormatting.RED));
            dev.primordia.neoforge.civ.Diplomacy.callAllies(server, t.id(), "civ.diplomacy.ally_raided", t.name());
            return;
        }
        if (online < p.next || p.lastRaidDay == online) return;
        if (!dev.primordia.neoforge.civ.rival.RivalMinds.on(server, t)) return; // it waits for a dusk when someone from the town is on
        Optional<RivalCity> city = RivalCityData.get(server).get(p.raider);
        if (city.isEmpty() || !city.get().placed() || barred(server, city.get(), t)) {
            turnedBack(server, t.id(), city.orElse(null), "raid_on_called_off");
            return;
        }
        if (RivalArmies.walks(city.get(), t)) {
            // Its army walks here (RivalArmies), and the raid begins at the first dusk or in the night it is there.
            boolean coming = city.get().roster().army().filter(a -> !a.home() && a.town().equals(t.id())).isPresent();
            if (!coming) {
                if (!night && !RivalArmies.due(server, city.get(), t)) return;
                int count = count(server, t);
                switch (RivalArmies.send(server, city.get(), t, count)) {
                    case BUSY -> { }
                    case NOBODY -> turnedBack(server, t.id(), city.get(), "raid_on_called_off");
                    case GONE -> Sieges.tell(server, t, Notify.text("civ.town_raids.army_set_out", city.get().name(),
                            RivalCityData.get(server).get(city.get().id()).map(c -> c.roster().away(WorldClock.day(server))).orElse(0), t.name(),
                            side(t, city.get().x(), city.get().z())).withStyle(ChatFormatting.RED));
                }
                return;
            }
            if (!night || !RivalArmies.arrived(server, city.get(), t)) return;
        } else if (!night) return;
        start(server, t, city.get());
    }

    /** The side of a town a place lies on, as people say it. */
    private static String side(Town t, double x, double z) {
        return dev.primordia.neoforge.util.Where.compass(x - t.hall().x(), z - t.hall().z());
    }

    /** The raid a city announced to a town comes to nothing; {@code why} is a line under {@code civ.town_raids}. */
    static void turnedBack(MinecraftServer server, UUID town, RivalCity city, String why) {
        Plan p = Data.get(server).plans.get(town);
        if (p == null || p.raider == null || city != null && !p.raider.equals(city.id())) return;
        TownSavedData.get(server).get(town).ifPresent(t -> Sieges.tell(server, t, Notify.text("civ.town_raids." + why, t.name(), city == null ? "" : city.name()).withStyle(ChatFormatting.GRAY)));
        if (city != null) RivalArmies.recall(server, city.id());
        scheduleNext(server, p, TownSavedData.get(server).onlineDays(town));
    }

    /** How many raiders come to a town now. */
    // ---- a rival lord at the town, in a war (docs/town-wars.md) ----------------------------------------------------------

    /** How a lord's raid went, for whoever sent the lord. */
    public record LordResult(UUID town, Outcome outcome, int killed) {
        public boolean beaten() {
            return outcome == Outcome.DEFENDED || outcome == Outcome.HELD_AWAY;
        }
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, LordResult>> lordResults = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a raid does not outlast the world closing, and its lord then goes home

    /** Whether this lord's raid on the town is going on. */
    public static boolean lordAt(UUID town, UUID lord) {
        Raid r = active.get().get(town);
        return r != null && lord.equals(r.lord);
    }

    /** Whether a raid this lord led has ended and nobody has asked how. */
    public static boolean lordEnded(UUID lord) {
        return lordResults.get().containsKey(lord);
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> lordCamps = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: the day each lord set camp; told again, and camped anew, after a restart

    /** Whether a ruler has camped before the town long enough to assault it. */
    public static boolean lordCamped(MinecraftServer server, UUID lord) {
        Long since = lordCamps.get().get(lord);
        return since != null && WorldClock.day(server) >= since + dev.primordia.core.civ.war.HeldTownRules.CAMPS;
    }

    /** The troops that hold a town come out to meet those who would have it back. Killed to the last before dawn, the town is free. */
    static Optional<Raid> retake(MinecraftServer server, Town t, dev.primordia.core.civ.war.HeldTown h) {
        Optional<ServerLevel> level = level(server, t);
        RivalCity city = RivalCityData.get(server).get(h.city()).orElse(null);
        if (city == null || level.isEmpty() || active.get().containsKey(t.id()) || home(server, level.get(), t).isEmpty()) return Optional.empty();
        int first = Math.min(h.troops(), LordRaidRules.WAVE);
        Raid r = new Raid(t.id(), city.id(), city.name(), first, false);
        r.retake = true;
        r.reserve = h.troops() - first;
        spawn(level.get(), t, city, r);
        if (r.raiders.isEmpty()) return Optional.empty();
        active.get().put(t.id(), r);
        level.get().playSound(null, hall(t), PrimordiaSounds.WAR_HORN.get(), SoundSource.HOSTILE, 4, 1.0f);
        Sieges.tell(server, t, Notify.text("civ.held_town.retaking", t.name(), h.troops()).withStyle(ChatFormatting.GOLD));
        dev.primordia.neoforge.civ.Diplomacy.callAllies(server, t.id(), "civ.diplomacy.ally_raided", t.name());
        return Optional.of(r);
    }

    /** A lord stands outside the town and waits for the night: its people are told, once. */
    public static void lordCamps(MinecraftServer server, Town t, RivalCity home, UUID lord, String name, int troops) {
        if (lordCamps.get().putIfAbsent(lord, WorldClock.day(server)) != null) return;
        Sieges.tell(server, t, Notify.text("civ.town_raids.lord_camps", name.isEmpty() ? home.name() : name + " of " + home.name(), troops, t.name(), side(t, home.x(), home.z())).withStyle(ChatFormatting.RED));
    }

    /** How the raid a lord led ended, once: whoever asks takes it away. */
    public static Optional<LordResult> lordResult(UUID lord) {
        return Optional.ofNullable(lordResults.get().remove(lord));
    }

    /**
     * Whether a lord of this city may come to the town itself now: their sides are in a war that goes, a member is on, the town is past
     * its first days, nobody raids it, and it is not in the safe days after a lord came.
     */
    public static boolean lordMay(MinecraftServer server, Town t, RivalCity home) {
        if (!TownSides.enabled() || !(enabled(server) || forTestsSummon) || active.get().containsKey(t.id()) || HeldTowns.is(server, t.id())) return false;
        if (!RealmWars.atWar(server, home.id(), t.id()) || !dev.primordia.neoforge.civ.rival.RivalMinds.on(server, t)) return false;
        long online = TownSavedData.get(server).onlineDays(t.id());
        Plan p = Data.get(server).of(t.id());
        return LordRaidRules.may(online, p.lordSafe, p.lordSame.getOrDefault(RealmWars.side(server, home.id()), -1L), p.lastRaidDay);
    }

    /**
     * A lord and so many troops fall on the town at night, with a member home. They come in waves of {@link LordRaidRules#WAVE}.
     * What a lost raid takes is what any raid takes. Empty if it can't be now.
     */
    public static Optional<Raid> lord(MinecraftServer server, Town t, RivalCity home, UUID lord, String name, int troops) {
        return lord(server, t, home, lord, name, troops, false);
    }

    /** The same. {@code siege}: led by the ruler, who takes the town if his troops hold its square to the full with its people there. */
    public static Optional<Raid> lord(MinecraftServer server, Town t, RivalCity home, UUID lord, String name, int troops, boolean siege) {
        Optional<ServerLevel> level = level(server, t);
        if (troops <= 0 || !lordMay(server, t, home) || !WorldClock.isNight(server) && !forTestsSummon || level.isEmpty() || home(server, level.get(), t).isEmpty()) return Optional.empty();
        int first = Math.min(troops, LordRaidRules.WAVE);
        Raid r = new Raid(t.id(), home.id(), name.isEmpty() ? home.name() : name + " of " + home.name(), first, false);
        r.lord = lord;
        r.siege = siege && HeldTowns.enabled();
        r.reserve = troops - first;
        spawn(level.get(), t, home, r);
        if (r.raiders.isEmpty()) return Optional.empty();
        active.get().put(t.id(), r);
        level.get().playSound(null, hall(t), PrimordiaSounds.WAR_HORN.get(), SoundSource.HOSTILE, 4, 1.0f);
        Sieges.tell(server, t, Notify.text(r.siege ? "civ.held_town.assault" : "civ.town_raids.lord_comes", r.name, t.name(), troops, TownRaidRules.HOLD / 20 / 60).withStyle(ChatFormatting.RED));
        dev.primordia.neoforge.civ.Diplomacy.callAllies(server, t.id(), "civ.diplomacy.ally_raided", t.name());
        return Optional.of(r);
    }

    static int count(MinecraftServer server, Town t) {
        Plan p = Data.get(server).of(t.id());
        long online = TownSavedData.get(server).onlineDays(t.id());
        int citizens = TribeSavedData.get(server).get(t.id()).map(Tribe::population).orElse(0);
        int buildings = TownSavedData.get(server).buildings(t.id()).size();
        double adaptation = p.beatenDay < 0 ? 1 : TownRaidRules.recover(p.adaptation, online - p.beatenDay);
        return TownRaidRules.raiders(TownRaidRules.strength(citizens, buildings, online, adaptation));
    }

    /**
     * A Martial city calls a raid on a weaker town it dislikes (rivals-act-design.md): announced now for tomorrow's
     * dusk, if no raid is announced already, the town is past its first days and its last raid was long enough ago.
     */
    public static boolean summon(MinecraftServer server, Town t, RivalCity c) {
        if (!(enabled(server) || forTestsSummon) || active.get().containsKey(t.id()) || barred(server, c, t)) return false;
        Plan p = Data.get(server).of(t.id());
        long online = TownSavedData.get(server).onlineDays(t.id());
        if (p.raider != null || online + 1 < TownRaidRules.FIRST_DAY) return false;
        if (p.lastRaidDay >= 0 && online + 1 - p.lastRaidDay < TownRaidRules.MIN_GAP) return false;
        p.raider = c.id();
        p.next = online + 1;
        Data.get(server).setDirty();
        Sieges.tell(server, t, Notify.text("civ.town_raids.messenger_from_martial_city", c.name(), t.name()).withStyle(ChatFormatting.RED));
        return true;
    }

    /** The city that likes the town least, if it dislikes it at all. Held cities and treaty-level friends never raid. */
    public static Optional<RivalCity> raider(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<TownRaidRules.Candidate<RivalCity>> list = new ArrayList<>();
        for (UUID id : data.atlas(t.id())) {
            Optional<RivalCity> c = data.get(id);
            if (c.isEmpty() || !c.get().placed()) continue;
            list.add(new TownRaidRules.Candidate<>(c.get(), dev.primordia.neoforge.civ.rival.RivalMinds.grievance(server, c.get(), t),
                    c.get().distanceTo(t.hall().x(), t.hall().z()), barred(server, c.get(), t)));
        }
        return TownRaidRules.raider(list);
    }

    static boolean barred(MinecraftServer server, RivalCity c, Town t) {
        boolean ours = RivalCityData.get(server).existing(c.id(), t.id()).map(CityStanding::holds).orElse(false);
        return ours || dev.primordia.neoforge.civ.rival.LowCities.is(c) || RivalCities.heldByAnother(server, c.id(), t.id())
                || RivalCities.relation(server, c, t) >= RivalCityRules.TREATY
                || dev.primordia.neoforge.civ.rival.Dealings.truce(server, c.id(), t.id())
                || Sieges.on(server, c.id()).isPresent(); // a besieged city keeps its people home
    }

    static void scheduleNext(MinecraftServer server, Plan p, long online) {
        p.raider = null;
        p.lastRaidDay = online;
        p.next = TownRaidRules.next(online, server.overworld().getRandom().nextDouble());
        Data.get(server).setDirty();
    }

    // ---- the raid ------------------------------------------------------------------------------------------------------

    /** Dusk on the raid day: in person if a member is home, otherwise settled by the guards' numbers. */
    public static Optional<Raid> start(MinecraftServer server, Town t, RivalCity c) {
        int count = count(server, t);
        // An army that was bled on its way brings no more than it has left.
        boolean army = c.roster().army().filter(a -> !a.home() && a.town().equals(t.id())).isPresent();
        if (army) count = Math.max(1, Math.min(count, c.roster().away(WorldClock.day(server))));
        // Soldiers a Martial chief lent the town meet the raiders on the road (ChiefFavours).
        count = dev.primordia.core.civ.rival.ChiefFavours.raidersLeft(count, dev.primordia.neoforge.civ.rival.Favours.meetRaid(server, t, c.name()));
        Raid r = new Raid(t.id(), c.id(), c.name(), count, army);
        Optional<ServerLevel> level = level(server, t);
        if (level.isPresent() && !home(server, level.get(), t).isEmpty()) spawn(level.get(), t, c, r);
        if (r.raiders.isEmpty()) {
            settleAway(server, t, r);
            return Optional.empty();
        }
        active.get().put(t.id(), r);
        level.get().playSound(null, hall(t), PrimordiaSounds.WAR_HORN.get(), SoundSource.HOSTILE, 4, 1.0f);
        Sieges.tell(server, t, Notify.text("civ.town_raids.raiders_from_come_for", count, c.name()).withStyle(ChatFormatting.RED));
        dev.primordia.neoforge.civ.Diplomacy.callAllies(server, t.id(), "civ.diplomacy.ally_raided", t.name());
        return Optional.of(r);
    }

    static void spawn(ServerLevel level, Town t, RivalCity c, Raid r) {
        spawn(level, t, c, r, r.count);
    }

    static void spawn(ServerLevel level, Town t, RivalCity c, Raid r, int n) {
        Optional<Genome> body = SpeciesRegistry.get(level.getServer()).find(c.species()).map(s -> s.body());
        if (body.isEmpty()) return;
        var rng = level.getRandom();
        double toward = r.retake ? rng.nextDouble() * Math.PI * 2 : Math.atan2(c.z() - t.hall().z(), c.x() - t.hall().x());
        boolean first = r.raiders.isEmpty();
        for (int i = 0; i < n; i++) {
            double angle = toward + (rng.nextDouble() - 0.5) * (r.retake ? Math.PI * 2 : 0.8);
            double dist = TownRaidRules.SPAWN_MIN + rng.nextDouble() * (TownRaidRules.SPAWN_MAX - TownRaidRules.SPAWN_MIN);
            if (r.retake) dist = 8 + rng.nextDouble() * 10; // those who hold the town stand about its square
            else dist += TownWall.beyond(Towns.size(level.getServer(), t));
            // From as far out as is loaded around the Hall, never nearer than the town's edge.
            int x = 0, z = 0;
            boolean loaded = false;
            for (double d = dist; d >= (r.retake ? 4 : TownRaidRules.SPAWN_NEAREST) && !loaded; d -= 8) {
                x = t.hall().x() + (int) Math.round(Math.cos(angle) * d);
                z = t.hall().z() + (int) Math.round(Math.sin(angle) * d);
                loaded = level.isLoaded(new BlockPos(x, 0, z));
            }
            if (!loaded) continue;
            BlockPos at = dev.primordia.neoforge.civ.road.Grounds.ground(level, x, z);
            CreatureEntity e = Primordia.CREATURE.get().create(level);
            if (e == null) continue;
            e.setGenome(body.get());
            e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, rng.nextFloat() * 360, 0);
            e.setGroupOwner(Owner.settlement(c.id()));
            e.setPersistenceRequired();
            e.getPersistentData().putBoolean(TAG, true);
            e.getPersistentData().putUUID(TAG_CITY, c.id());
            if (i == 0 && first) e.setCustomName(net.minecraft.network.chat.Component.literal(String.valueOf(c.name()) + " raid leader").withStyle(ChatFormatting.GOLD));
            else e.setCustomName(net.minecraft.network.chat.Component.literal(String.valueOf(c.name()) + " raider").withStyle(ChatFormatting.RED));
            ours.get().add(e.getUUID());
            if (!level.addFreshEntity(e)) { ours.get().remove(e.getUUID()); continue; }
            e.addTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG);
            e.goalSelector.addGoal(OnFootGoal.FIRST, new OnFootGoal(e));
            r.raiders.add(e);
        }
    }

    static void step(MinecraftServer server, Raid r, boolean night) {
        Optional<Town> t = TownSavedData.get(server).get(r.town);
        Optional<ServerLevel> level = t.flatMap(x -> level(server, x));
        if (t.isEmpty() || level.isEmpty()) { end(server, r, Outcome.CALLED_OFF); return; }
        if (!night) { end(server, r, Outcome.GAVE_UP); return; }
        List<CreatureEntity> alive = new ArrayList<>();
        for (CreatureEntity c : r.raiders) if (c.isAlive() && !c.isRemoved()) alive.add(c);
        // A lord's troops come on as those before them fall.
        if (r.reserve > 0 && alive.size() <= LordRaidRules.WAVE / 2) {
            int n = Math.min(r.reserve, LordRaidRules.WAVE - alive.size()), before = r.raiders.size();
            RivalCity from = RivalCityData.get(server).get(r.city).orElse(null);
            if (from != null) spawn(level.get(), t.get(), from, r, n);
            r.reserve -= n;
            for (CreatureEntity c : r.raiders.subList(before, r.raiders.size())) alive.add(c);
        }
        if (alive.isEmpty()) { end(server, r, Outcome.DEFENDED); return; }
        if (home(server, level.get(), t.get()).isEmpty() && (r.siege || r.retake)) {
            // Everyone left: a siege is lost as a raid is and takes no town, and a town is not retaken by nobody.
            end(server, r, r.retake ? Outcome.GAVE_UP : Outcome.LOST_AWAY);
            return;
        }
        if (home(server, level.get(), t.get()).isEmpty()) {
            // Everyone left: the guards settle it.
            end(server, r, Garrisons.unseen(server, t.get(), alive.size() + r.reserve) ? Outcome.HELD_AWAY : Outcome.LOST_AWAY);
            return;
        }
        Town town = t.get();
        Vec3 square = Vec3.atBottomCenterOf(hall(town));
        boolean raiderIn = false;
        AABB about = squareBox(town).inflate(48, 16, 48);
        Machines.raid(level.get(), town, alive, defenders(server, level.get(), town, about), about, dev.primordia.neoforge.clock.WorldClock.now(server));
        for (CreatureEntity c : alive) {
            raiderIn |= inSquare(town, c);
            if (Machines.busy(c)) continue;
            if (c.getTarget() == null || !c.getTarget().isAlive() || !foe(server, town, c.getTarget())) {
                Optional<LivingEntity> target = nearestDefender(server, level.get(), town, c);
                c.setTarget(target.orElse(null));
                if (target.isEmpty() && c.getNavigation().isDone() && !inSquare(town, c))
                    c.getNavigation().moveTo(square.x, square.y, square.z, 1.15);
            }
        }
        boolean defenderIn = !level.get().getEntitiesOfClass(LivingEntity.class, squareBox(town),
                e -> foe(server, town, e) || e instanceof ServerPlayer sp && sp.isAlive() && !sp.isSpectator() && RivalCities.members(server, town).contains(sp.getUUID())).isEmpty();
        r.meter = TownRaidRules.meterTick(r.meter, raiderIn, defenderIn, SECOND);
        if (r.siege && defenderIn) r.meter = 0; // a town is not lost to one death: whoever steps back into the square starts the hold again
        if (r.meter >= 1) { end(server, r, Outcome.LOST); return; }
        bar(level.get(), town, r);
    }

    /** Who a raider may fight: a member player (never a Spawnling), a member's companion, or one of the town's guards or militia. */
    public static boolean foe(MinecraftServer server, Town t, LivingEntity e) {
        if (!e.isAlive()) return false;
        List<UUID> members = RivalCities.members(server, t);
        if (e instanceof ServerPlayer p) return members.contains(p.getUUID()) && !p.isCreative() && !p.isSpectator() && !Stages.isSpawnling(p);
        if (e instanceof CreatureEntity c && c.isDowned()) return false;
        if (e instanceof TamableAnimal a && a.getOwnerUUID() != null && members.contains(a.getOwnerUUID())) return true;
        return e instanceof CreatureEntity c && GuardPosts.townOf(c).filter(t.id()::equals).isPresent();
    }

    static List<LivingEntity> defenders(MinecraftServer server, ServerLevel level, Town t, AABB box) {
        return level.getEntitiesOfClass(LivingEntity.class, box, e -> foe(server, t, e));
    }

    static Optional<LivingEntity> nearestDefender(MinecraftServer server, ServerLevel level, Town t, CreatureEntity raider) {
        LivingEntity best = null;
        for (LivingEntity e : defenders(server, level, t, raider.getBoundingBox().inflate(TownRaidRules.AGGRO)))
            if (best == null || e.distanceToSqr(raider) < best.distanceToSqr(raider)) best = e;
        return Optional.ofNullable(best);
    }

    /** Members within reach of the Hall. */
    static List<ServerPlayer> home(MinecraftServer server, ServerLevel level, Town t) {
        List<UUID> members = RivalCities.members(server, t);
        Vec3 h = Vec3.atBottomCenterOf(hall(t));
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players())
            if (members.contains(p.getUUID()) && p.isAlive() && !p.isSpectator() && p.position().distanceTo(h) <= TownRaidRules.PRESENT) out.add(p);
        return out;
    }

    static boolean inSquare(Town t, Entity e) {
        return squareBox(t).contains(e.position());
    }

    static AABB squareBox(Town t) {
        int p = CityPlan.PLAZA;
        return new AABB(t.hall().x() - p, t.hall().y() - 3, t.hall().z() - p, t.hall().x() + p + 1, t.hall().y() + 6, t.hall().z() + p + 1);
    }

    static BlockPos hall(Town t) {
        return new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
    }

    static Optional<ServerLevel> level(MinecraftServer server, Town t) {
        return Optional.ofNullable(server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.hall().dim()))));
    }

    static void bar(ServerLevel level, Town t, Raid r) {
        r.bar.setName(Notify.text("civ.town_raids.raid_by_square", r.name, Math.round(r.meter * 100)));
        r.bar.setProgress((float) Math.max(0, Math.min(1, r.meter)));
        List<UUID> members = RivalCities.members(level.getServer(), t);
        for (ServerPlayer p : List.copyOf(r.bar.getPlayers())) if (p.isRemoved() || p.level() != level) r.bar.removePlayer(p);
        for (ServerPlayer p : home(level.getServer(), level, t)) if (members.contains(p.getUUID())) r.bar.addPlayer(p);
    }

    /** Nobody home at dusk: the town's guards meet the raid. */
    static void settleAway(MinecraftServer server, Town t, Raid r) {
        Outcome o = Garrisons.unseen(server, t, r.count) ? Outcome.HELD_AWAY : Outcome.LOST_AWAY;
        finish(server, t, r, o);
    }

    static void end(MinecraftServer server, Raid r, Outcome outcome) {
        active.get().remove(r.town);
        r.bar.removeAllPlayers();
        TownSavedData.get(server).get(r.town).flatMap(t -> level(server, t)).ifPresent(l -> Machines.raidOver(l, r.town));
        TownSavedData.get(server).get(r.town).ifPresent(t -> finish(server, t, r, outcome));
        for (CreatureEntity c : r.raiders) {
            ours.get().remove(c.getUUID());
            if (c.isAlive() && !c.isRemoved()) {
                if (c.level() instanceof ServerLevel sl) sl.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.5, c.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
                c.discard();
            }
        }
    }

    static void finish(MinecraftServer server, Town t, Raid r, Outcome outcome) {
        long online = TownSavedData.get(server).onlineDays(t.id());
        Plan p = Data.get(server).of(t.id());
        int killed = 0;
        for (CreatureEntity c : r.raiders) if (!c.isAlive()) killed++;
        if (r.retake) {
            RealmWars.count(server, r.city, t.id(), killed, 0, 0);
            HeldTowns.held(server, t.id()).ifPresent(h -> {
                if (outcome == Outcome.DEFENDED) HeldTowns.free(server, h, "retaken");
                else {
                    Sieges.tell(server, t, Notify.text("civ.held_town.still", t.name(), r.name).withStyle(ChatFormatting.RED));
                }
            });
            if (outcome != Outcome.DEFENDED) HeldTowns.fell(server, t.id(), killed);
            return;
        }
        if (outcome == Outcome.DEFENDED || outcome == Outcome.HELD_AWAY) dev.primordia.neoforge.progress.PlayerStats.town(server, t, dev.primordia.core.journal.LifeStats.Stat.RAIDS_BEATEN);
        if (outcome == Outcome.LOST || outcome == Outcome.LOST_AWAY) dev.primordia.neoforge.progress.PlayerStats.town(server, t, dev.primordia.core.journal.LifeStats.Stat.RAIDS_LOST);
        if (r.siege && outcome == Outcome.LOST) {
            // The ruler's troops hold the square with the town's people there: the town is theirs to hold. Nothing is carried off.
            RealmWars.count(server, t.id(), r.city, 0, 1, 0);
            int left = Math.max(1, r.reserve + r.raiders.size() - killed);
            int stay = RivalCityData.get(server).get(r.city).map(c -> HeldTowns.take(server, t, c, r.name, left)).orElse(0);
            dev.primordia.neoforge.civ.Moods.raid(server, t, false);
            p.lordSafe = online + LordRaidRules.SAFE;
            p.lordSame.put(RealmWars.side(server, r.city), online + LordRaidRules.SAME);
            p.lastRaidDay = online;
            Data.get(server).setDirty();
            lordResults.get().put(r.lord, new LordResult(t.id(), outcome, killed + stay));
            lordCamps.get().remove(r.lord);
            return;
        }
        // In a war between the two, what happened here counts for it.
        if (r.city != null) {
            RealmWars.count(server, r.city, t.id(), killed, 0, 0);
            if (outcome == Outcome.LOST || outcome == Outcome.LOST_AWAY) RealmWars.count(server, t.id(), r.city, 0, 0, 1);
        }
        switch (outcome) {
            case DEFENDED, HELD_AWAY -> { dev.primordia.neoforge.civ.Moods.raid(server, t, true); Garrisons.fought(server, t, true, r.count, outcome == Outcome.DEFENDED); }
            case LOST, LOST_AWAY -> { dev.primordia.neoforge.civ.Moods.raid(server, t, false); Garrisons.fought(server, t, false, r.count, outcome == Outcome.LOST); }
            default -> {}
        }
        switch (outcome) {
            case DEFENDED -> {
                if (r.army) RivalCityData.get(server).get(r.city).ifPresent(c -> RivalCityData.get(server).put(c.beaten(WorldClock.day(server))));
                else if (r.lord == null) RivalCities.defeated(server, r.city, killed, WorldClock.day(server) + 1);
                // The citizens come to the Hall to thank whoever stood in the defence.
                ServerLevel home = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                        ResourceLocation.parse(t.hall().dim())));
                if (home != null) dev.primordia.neoforge.civ.Cheer.thankMembers(home, t, new BlockPos(t.hall().x(), t.hall().y(), t.hall().z()), 8, TownRaidRules.PRESENT);
                Sieges.tell(server, t, Notify.text("civ.town_raids.beat_off_raid_from", t.name(), r.name).withStyle(ChatFormatting.GREEN));
                if (r.fought) { // raiders carry nothing, so this is all a beaten raid brings
                    int money = dev.primordia.core.civ.TownIncome.raidBeaten(dev.primordia.neoforge.civ.TownSheets.beforeWages(server, t));
                    Money.earnFund(server, t.id(), money, MoneyRules.LOOT);
                    Sieges.tell(server, t, Notify.text("civ.town_raids.beaten_pays", Money.text(money)).withStyle(ChatFormatting.GREEN));
                }
                // Players from other towns who stood in the defence: their towns and yours grow closer (rival-multiplayer step 2).
                java.util.Set<UUID> helpers = new java.util.LinkedHashSet<>();
                BlockPos hallPos = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
                for (ServerPlayer pl : server.getPlayerList().getPlayers())
                    if (pl.level().dimension().location().toString().equals(t.hall().dim())
                            && pl.blockPosition().distSqr(hallPos) <= (double) TownRaidRules.PRESENT * TownRaidRules.PRESENT)
                        RivalCities.townOf(server, pl.getUUID()).filter(o -> !o.id().equals(t.id())).ifPresent(o -> helpers.add(o.id()));
                for (UUID o : helpers) dev.primordia.neoforge.civ.Diplomacy.change(server, t.id(), o, dev.primordia.core.civ.TownDiplomacy.RAID_HELP);
            }
            case HELD_AWAY -> Sieges.tell(server, t, Notify.text("civ.town_raids.while_were_away_guards", t.name(), r.name).withStyle(ChatFormatting.GREEN));
            case GAVE_UP -> Sieges.tell(server, t, Notify.text("civ.town_raids.dawn_raiders_give_up", r.name).withStyle(ChatFormatting.YELLOW));
            case LOST, LOST_AWAY -> {
                String taken = plunder(server, t, r.city);
                p.adaptation = TownRaidRules.BEATEN;
                p.beatenDay = online;
                Sieges.tell(server, t, Component.literal((outcome == Outcome.LOST_AWAY ? "While you were away, raiders from " : "Raiders from ")
                        + r.name + " held " + t.name() + "'s square" + (taken.isEmpty() ? ", found nothing worth taking and left." : " and carried off " + taken + "."))
                        .withStyle(ChatFormatting.RED));
            }
            case CALLED_OFF -> {
            }
        }
        if (r.army) RivalArmies.raided(server, r.city, killed, outcome == Outcome.DEFENDED || outcome == Outcome.HELD_AWAY ? t : null, outcome != Outcome.HELD_AWAY && outcome != Outcome.LOST_AWAY);
        if (r.lord == null && !r.army && r.city != null && outcome != Outcome.CALLED_OFF)
            dev.primordia.neoforge.civ.rival.RivalMoves.raidOver(server, t, r.city, outcome == Outcome.LOST || outcome == Outcome.LOST_AWAY);
        if (r.lord != null) {
            // A lord's raid leaves the city's own raids as they were planned, but not on the same day.
            boolean took = outcome == Outcome.LOST || outcome == Outcome.LOST_AWAY;
            if (took) p.lordSafe = online + LordRaidRules.SAFE;
            if (outcome != Outcome.CALLED_OFF) p.lordSame.put(RealmWars.side(server, r.city), online + LordRaidRules.SAME);
            p.lastRaidDay = online;
            Data.get(server).setDirty();
            lordResults.get().put(r.lord, new LordResult(t.id(), outcome, killed));
            lordCamps.get().remove(r.lord);
            return;
        }
        scheduleNext(server, p, online);
    }

    /** A fifth of each good in the ledger, of the fund up to a most, and of the tribe's food goes to the raiding city; down to half of that from a safe town. */
    static String plunder(MinecraftServer server, Town t, UUID city) {
        TownSavedData towns = TownSavedData.get(server);
        var ledger = towns.ledger(t.id());
        double security = dev.primordia.neoforge.civ.TownSheets.security(server, t);
        List<String> parts = new ArrayList<>();
        for (Resource res : Resource.values()) {
            long take = TownRaidRules.kept(TownRaidRules.taken(ledger.amount(res)), security);
            if (take <= 0) continue;
            ledger = ledger.receive(res, -take);
            RivalCities.payStock(server, city, res, take);
            parts.add(take + " " + res.name().toLowerCase());
        }
        towns.putLedger(t.id(), ledger);
        int money = (int) TownRaidRules.kept(TownRaidRules.takenMoney(Money.fund(server, t.id())), security);
        if (money > 0 && Money.charge(server, t.id(), money, MoneyRules.LOOT)) {
            RivalCities.payStock(server, city, Resource.WEALTH, dev.primordia.core.civ.rival.RivalCityRules.goods(money));
            parts.add(Money.text(money).getString());
        }
        int food = TribeSavedData.get(server).get(t.id()).map(Tribe::food).orElse(0);
        int took = (int) TownRaidRules.kept(TownRaidRules.taken(food), security);
        if (took > 0) {
            took = Tribes.takeFood(server, t.id(), took);
            if (took > 0) parts.add(took + " food");
        }
        return String.join(", ", parts);
    }

    public static void forTestsPlunder(MinecraftServer server, Town t, UUID city) {
        plunder(server, t, city);
    }

    /** The same line, if a raid is announced or under way. */
    public static Optional<String> due(MinecraftServer server, Town t) {
        Plan p = Data.get(server).plans.get(t.id());
        return active.get().containsKey(t.id()) || p != null && p.raider != null ? Optional.of(line(server, t) + ".") : Optional.empty();
    }

    /** The raid on a town as one line, for the Hall and the Atlas. */
    public static String line(MinecraftServer server, Town t) {
        Raid r = active.get().get(t.id());
        if (r != null) return "Raid: " + r.name + " is raiding now (square " + Math.round(r.meter * 100) + "%)";
        Plan p = Data.get(server).of(t.id());
        if (p.raider == null) return "Raid: none announced";
        long days = Math.max(0, p.next - TownSavedData.get(server).onlineDays(t.id()));
        Optional<RivalCity> from = RivalCityData.get(server).get(p.raider);
        String who = from.map(RivalCity::name).orElse("a rival");
        var army = from.flatMap(c -> c.roster().army()).filter(a -> !a.home() && a.town().equals(t.id()));
        if (army.isPresent()) return "Raid: " + who + "'s army of " + from.get().roster().away(WorldClock.day(server)) + " is " + Math.round(army.get().from(t.hall().x(), t.hall().z()))
                + " blocks " + side(t, army.get().x(), army.get().z());
        return "Raid: " + who + " at dusk " + (days == 0 ? "today" : days == 1 ? "tomorrow" : "in " + days + " days");
    }

    /**
     * The world is closing. When every member leaves a raided town its guards settle the raid, and closing the world
     * takes everyone away, so each raid is settled that way now (the same result it would get from the first second
     * after the world opened again, before anyone could log in). Members are told when they next log in.
     */
    public static void stopping(MinecraftServer server) {
        for (Raid r : List.copyOf(active.get().values())) {
            Optional<Town> t = TownSavedData.get(server).get(r.town);
            if (t.isEmpty()) { end(server, r, Outcome.CALLED_OFF); continue; }
            int alive = (int) r.raiders.stream().filter(c -> c.isAlive() && !c.isRemoved()).count();
            boolean held = alive == 0 || Garrisons.unseen(server, t.get(), alive);
            end(server, r, held ? Outcome.HELD_AWAY : Outcome.LOST_AWAY);
            dev.primordia.neoforge.util.Notices.later(server, RivalCities.members(server, t.get()),
                    Notify.text(held ? Notify.Tone.NEWS : Notify.Tone.DANGER, held ? "civ.town_raids.closed_world_held" : "civ.town_raids.closed_world_lost",
                            t.get().name(), r.name));
        }
        reset();
    }

    public static void reset() {
        for (Raid r : active.get().values()) r.bar.removeAllPlayers();
        active.get().clear();
        ours.get().clear();
    }

    // ---- for tests -------------------------------------------------------------------------------------------------------

    /** As if a lord had set camp so many days ago. */
    public static void forTestsCamped(MinecraftServer server, UUID lord, int days) {
        lordCamps.get().put(lord, WorldClock.day(server) - days);
    }

    public static void forTestsPlan(MinecraftServer server, Town t, boolean night) {
        plan(server, t, night);
    }

    public static void forTestsStep(MinecraftServer server, UUID town, boolean night) {
        Raid r = active.get().get(town);
        if (r != null) step(server, r, night);
    }

    public static List<CreatureEntity> forTestsRaiders(UUID town) {
        Raid r = active.get().get(town);
        return r == null ? List.of() : List.copyOf(r.raiders);
    }

    public static void forTestsForget(MinecraftServer server, UUID town) {
        Raid r = active.get().get(town);
        if (r != null) end(server, r, Outcome.CALLED_OFF);
        Data.get(server).forgetTown(town);
    }
}
