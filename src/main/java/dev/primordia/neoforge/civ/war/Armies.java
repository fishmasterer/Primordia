package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Party.State;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.TownSquad;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.work.Job;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.CreatureRecord;
import dev.primordia.neoforge.entity.Unstick;
import dev.primordia.neoforge.nest.Raids;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.core.tribe.TribeCombatRules;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Squads that are out with a player (docs/squads.md, "On the march"). Those who march are taken out of the world and kept
 * whole in the army's file, and are citizens and squad members all the while: {@link Garrisons} stays the one place a squad
 * lives, and a {@link Party} only names it. In the world there is one banner bearer. A battle makes its fighters with
 * {@link #fighter} and writes down what becomes of them as it happens; none of them is ever the citizen itself.
 */
public final class Armies {
    private Armies() {}

    // ---- what is saved ----------------------------------------------------------------------------------------------

    /**
     * The whole creature, as its chunk would keep it.
     *
     * @param out whether it marches; if not it is due at home, or stands there and its chunk hasn't been saved with it yet
     */
    private record Body(UUID town, CompoundTag creature, boolean out) {}

    public static final class Data extends SavedData {
        public static final String NAME = "primordia_armies";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        private final Map<UUID, Party> parties = new LinkedHashMap<>();
        private final Map<UUID, Body> bodies = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        /** Keeps a party as it is now; one with no squads is no party. */
        void put(Party p) {
            Party was = p.squads().isEmpty() ? parties.remove(p.id()) : parties.put(p.id(), p);
            if (!p.equals(was)) setDirty();
        }

        @Nullable
        Body drop(UUID member) {
            Body b = bodies.remove(member);
            if (b != null) setDirty();
            return b;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag l = new ListTag();
            for (Party p : parties.values()) l.add(write(p));
            tag.put("Parties", l);
            ListTag b = new ListTag();
            bodies.forEach((id, body) -> {
                CompoundTag t = new CompoundTag();
                t.putUUID("Id", id);
                t.putUUID("Town", body.town());
                t.put("Creature", body.creature());
                t.putBoolean("Out", body.out());
                b.add(t);
            });
            tag.put("Bodies", b);
            return Versioned.stamp(tag, SaveFormats.ARMIES);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.ARMIES);
            Data d = new Data();
            for (Tag x : tag.getList("Parties", Tag.TAG_COMPOUND)) read((CompoundTag) x).ifPresent(p -> d.parties.put(p.id(), p));
            for (Tag x : tag.getList("Bodies", Tag.TAG_COMPOUND)) {
                CompoundTag t = (CompoundTag) x;
                if (t.hasUUID("Id") && t.hasUUID("Town") && !t.getCompound("Creature").isEmpty())
                    d.bodies.put(t.getUUID("Id"), new Body(t.getUUID("Town"), t.getCompound("Creature"), t.getBoolean("Out")));
            }
            return d;
        }
    }

    public static CompoundTag write(Party p) {
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", p.id());
        t.putUUID("Town", p.town());
        t.putString("LedBy", p.leader().kind().name());
        t.putUUID("Leader", p.leader().id());
        ListTag squads = new ListTag();
        for (UUID s : p.squads()) squads.add(NbtUtils.createUUID(s));
        t.put("Squads", squads);
        t.putString("State", p.state().name());
        t.putString("Dim", p.dim());
        t.putDouble("X", p.x());
        t.putDouble("Z", p.z());
        return t;
    }

    /** A party as it was saved. One whose town is torn out is none: its squads never left their town's own list, and its people come home. */
    public static Optional<Party> read(CompoundTag t) {
        if (!t.hasUUID("Id") || !t.hasUUID("Town")) return Optional.empty();
        List<UUID> squads = new ArrayList<>();
        for (Tag x : t.getList("Squads", Tag.TAG_INT_ARRAY)) if (((net.minecraft.nbt.IntArrayTag) x).size() == 4) squads.add(NbtUtils.loadUUID(x));
        boolean led = t.hasUUID("Leader");
        return Optional.of(new Party(t.getUUID("Id"), t.getUUID("Town"),
                new Party.Leader(t.getString("LedBy").equals(Party.Leader.Kind.COMPANION.name()) ? Party.Leader.Kind.COMPANION : Party.Leader.Kind.PLAYER, led ? t.getUUID("Leader") : new UUID(0, 0)),
                squads, led ? State.byId(t.getString("State")) : State.HOME, t.getString("Dim"), t.getDouble("X"), t.getDouble("Z")));
    }

    // ---- looking it up ----------------------------------------------------------------------------------------------

    /** Those who are back in the world, until their chunk has been saved with them. */
    private static final ServerScoped<Set<UUID>> LANDED = ServerScoped.of(HashSet::new); // memory-only: after a restart whoever stands in the world was saved there
    /** Since when each party has been without its leader, in game time. */
    private static final ServerScoped<Map<UUID, Long>> ALONE = ServerScoped.of(HashMap::new); // memory-only: a leader gets the whole wait again after a restart
    private static final ServerScoped<Map<UUID, Bearer>> BEARERS = ServerScoped.of(HashMap::new); // memory-only: put back from the party's place
    private static final ServerScoped<Map<UUID, Genome>> GENOMES = ServerScoped.of(HashMap::new); // memory-only: read from the bodies again

    public static List<Party> all(MinecraftServer server) {
        return List.copyOf(Data.get(server).parties.values());
    }

    public static Optional<Party> get(MinecraftServer server, UUID army) {
        return Optional.ofNullable(Data.get(server).parties.get(army));
    }

    /** The army a player leads, but for squads they have sent home. */
    public static Optional<Party> of(ServerPlayer p) {
        return Data.get(p.server).parties.values().stream()
                .filter(x -> x.state() != State.HOME && x.leader().equals(Party.Leader.player(p.getUUID()))).findFirst();
    }

    /** The army a player leads, if it is near enough to fight with them. */
    public static Optional<Party> with(ServerPlayer p) {
        return of(p).filter(x -> x.dim().equals(dim(p.level())) && PartyRules.with(x, p.getX(), p.getZ()));
    }

    /** The party a squad is out with. */
    public static Optional<Party> away(MinecraftServer server, UUID squad) {
        return Data.get(server).parties.values().stream().filter(p -> p.squads().contains(squad)).findFirst();
    }

    /** Whether this citizen is out of the world, on the march. */
    public static boolean marching(MinecraftServer server, UUID town, UUID member) {
        Body b = Data.get(server).bodies.get(member);
        return b != null && b.out() && b.town().equals(town);
    }

    /** The body of one who marches. */
    static Optional<Genome> body(MinecraftServer server, UUID member) {
        Body b = Data.get(server).bodies.get(member);
        if (b == null) return Optional.empty();
        return Optional.ofNullable(GENOMES.get().computeIfAbsent(member, k -> CreatureRecord.summary(b.creature()).genome()
                .flatMap(g -> GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, g).result()).orElse(null)));
    }

    /** The town's squads without those who are out: what is there to defend it. */
    static List<TownSquad> atHome(MinecraftServer server, UUID town) {
        List<TownSquad> squads = Garrisons.of(server, town).squads();
        if (Data.get(server).bodies.isEmpty()) return squads;
        return squads.stream().map(s -> away(server, s.id()).isEmpty() ? s
                : s.without(s.members().keySet().stream().filter(id -> marching(server, town, id)).toList())).toList();
    }

    // ---- setting out and coming home --------------------------------------------------------------------------------

    /** Why a squad can't set out now, a key under {@code civ.army}, or nothing if it went. */
    static Optional<String> march(ServerPlayer p, Town t, TownSquad s) {
        MinecraftServer server = p.server;
        BlockPos hall = hall(t);
        if (!t.hall().dim().equals(dim(p.level())) || Math.hypot(p.getX() - hall.getX(), p.getZ() - hall.getZ()) > PartyRules.GATE) return Optional.of("not_home");
        if (away(server, s.id()).isPresent()) return Optional.of("out");
        Optional<Party> army = of(p);
        if (army.isPresent() && !army.get().town().equals(t.id())) return Optional.of("not_home");
        if (army.isPresent() && (!army.get().dim().equals(t.hall().dim()) || army.get().from(hall.getX(), hall.getZ()) > PartyRules.GATE)) return Optional.of("army_not_home");
        if (army.isPresent() && army.get().squads().size() >= PartyRules.MOST) return Optional.of("most");
        ServerLevel level = p.serverLevel();
        List<CreatureEntity> go = new ArrayList<>();
        for (UUID id : s.fit(Garrisons.day(server, t.id()))) if (level.getEntity(id) instanceof CreatureEntity c && c.isAlive() && !c.isDowned()) go.add(c);
        if (go.isEmpty()) return Optional.of("nobody");
        for (CreatureEntity c : go) take(server, t.id(), c);
        Party now = army.orElseGet(() -> new Party(UUID.randomUUID(), t.id(), Party.Leader.player(p.getUUID()), List.of(), State.MARCH, t.hall().dim(), p.getX(), p.getZ()));
        Data.get(server).put(now.with(s.id()).with(State.MARCH));
        // Their chunks may be saved without them at any moment, so what they are is on its way to the disk before that.
        server.overworld().getDataStorage().save();
        return Optional.empty();
    }

    /** Takes one out of the world and keeps it whole. */
    private static void take(MinecraftServer server, UUID town, CreatureEntity c) {
        c.setTarget(null);
        c.stopRiding();
        c.ejectPassengers();
        if (c.isLeashed()) c.dropLeash(true, true);
        if (c.bagsHoldItems()) c.dropBags(false);
        GuardPosts.disarm(c);
        CompoundTag tag = new CompoundTag();
        c.saveWithoutId(tag);
        Data d = Data.get(server);
        d.bodies.put(c.getUUID(), new Body(town, tag, true));
        d.setDirty();
        LANDED.get().remove(c.getUUID());
        GENOMES.get().remove(c.getUUID());
        c.discard();
    }

    /** Sends one squad of an army home, or all of them. They walk there, and serve again when they arrive. */
    static void sendHome(MinecraftServer server, Party army, Collection<UUID> squads) {
        Data d = Data.get(server);
        Party left = army, home = new Party(UUID.randomUUID(), army.town(), army.leader(), List.of(), State.HOME, army.dim(), army.x(), army.z());
        for (UUID s : squads) {
            if (!army.squads().contains(s)) continue;
            left = left.without(s);
            home = home.with(s);
        }
        d.put(left);
        d.put(home);
        if (left.squads().isEmpty()) putAway(army.id());
        arriveIfNear(server, home, PartyRules.GATE);
    }

    private static boolean arriveIfNear(MinecraftServer server, Party p, int near) {
        Optional<Town> t = TownSavedData.get(server).get(p.town());
        if (p.squads().isEmpty() || t.isEmpty() || p.dim().equals(t.get().hall().dim()) && p.from(t.get().hall().x(), t.get().hall().z()) > near) return false;
        Data d = Data.get(server);
        d.parties.remove(p.id());
        d.setDirty();
        putAway(p.id());
        Notify.eventAll(server, RivalCities.members(server, t.get()), "town", "civ.army.home", t.get().name(), p.squads().size());
        land(server);
        return true;
    }

    /** Puts everyone whose squad is home again back by the Hall, once somebody is there to load it. */
    private static void land(MinecraftServer server) {
        Data d = Data.get(server);
        for (var e : List.copyOf(d.bodies.entrySet())) {
            UUID id = e.getKey(), town = e.getValue().town();
            Tribe tribe = TribeSavedData.get(server).get(town).orElse(null);
            Optional<Town> t = TownSavedData.get(server).get(town);
            if (tribe == null || t.isEmpty()) continue; // whoever ends a town says so (forgetTown)
            if (!tribe.has(id)) { // it left the town, or was lost, while it was out
                forget(server, id);
                continue;
            }
            if (e.getValue().out()) {
                if (Garrisons.squadOf(server, town, id).filter(s -> away(server, s.id()).isPresent()).isPresent()) continue;
                d.bodies.put(id, new Body(town, e.getValue().creature(), false));
                d.setDirty();
            }
            ServerLevel level = Tribes.level(server, town).orElse(null);
            BlockPos hall = hall(t.get());
            if (level == null) continue;
            boolean landed = LANDED.get().contains(id);
            if (level.getEntity(id) != null) {
                if (!landed) forget(server, id); // it came with its chunk
                continue;
            }
            if (landed) { // it walked off with its chunk, which was saved as it went
                forget(server, id);
                continue;
            }
            if (!level.isPositionEntityTicking(hall) || !level.areEntitiesLoaded(ChunkPos.asLong(hall))) continue;
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.load(e.getValue().creature().copy());
            c.setUUID(id);
            set(level, c, hall.offset(level.getRandom().nextInt(9) - 4, 0, level.getRandom().nextInt(9) - 4));
            LANDED.get().add(id);
            if (!level.addFreshEntity(c)) LANDED.get().remove(id);
        }
    }

    /** Stands one on the ground at a spot, or beside it where there is room. */
    public static void set(ServerLevel level, CreatureEntity c, BlockPos at) {
        c.moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        BlockPos to = Unstick.landing(level, c, at, 1, false, Integer.MAX_VALUE);
        if (to != null) c.moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, c.getYRot(), 0);
        c.setDeltaMovement(Vec3.ZERO);
        c.fallDistance = 0;
    }

    /** No longer kept here. */
    private static void forget(MinecraftServer server, UUID member) {
        Data.get(server).drop(member);
        LANDED.get().remove(member);
        GENOMES.get().remove(member);
    }

    /** A town is no more: its armies are none, and nobody is left to come home. */
    static void forgetTown(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        for (Party p : all(server)) if (p.town().equals(town)) {
            d.parties.remove(p.id());
            d.setDirty();
            putAway(p.id());
        }
        for (var e : List.copyOf(d.bodies.entrySet())) if (e.getValue().town().equals(town)) forget(server, e.getKey());
    }

    // ---- orders -----------------------------------------------------------------------------------------------------

    /**
     * An order to a player's whole army, wherever they are: {@link State#MARCH} after them, {@link State#CAMP} where it is, or
     * {@link State#HOME}. False if they have none.
     */
    public static boolean order(ServerPlayer p, State to) {
        Optional<Party> army = of(p);
        if (army.isEmpty()) return false;
        if (to == State.HOME) sendHome(p.server, army.get(), army.get().squads());
        else Data.get(p.server).put(army.get().with(to));
        Notify.bar(p, Notify.Tone.NEWS, "civ.army.order." + to.name().toLowerCase(java.util.Locale.ROOT), number(p.server, army.get()));
        return true;
    }

    /** How many a party has: what its flag shows. */
    public static int number(MinecraftServer server, Party p) {
        return units(server, p).stream().mapToInt(u -> u.fit().size()).sum();
    }

    // ---- while it is out --------------------------------------------------------------------------------------------

    public static void register() {
        WorldClock.every(PartyRules.STEP, Armies::tick);
        WorldClock.every(10, server -> BEARERS.get().values().forEach(Bearer::walk));
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel().isClientSide() || !(e.getEntity() instanceof CreatureEntity c)) return;
            MinecraftServer server = e.getLevel().getServer();
            // A stray saved bearer or fighter, or the old copy of one who marches, from before a crash.
            if (madeHere(c) ? !MADE.get().contains(c.getUUID()) : stale(server, c)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.Save e) -> {
            if (e.getLevel() instanceof ServerLevel level && !LANDED.get().isEmpty()) saved(level);
        });
        // The last save of all writes this file before the chunks, and whoever stands in the world is saved with them.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> e.getServer().getAllLevels().forEach(Armies::saved));
    }

    /** A level has been saved with everyone in it: they need not be kept here as well. */
    private static void saved(ServerLevel level) {
        for (UUID id : List.copyOf(LANDED.get())) if (level.getEntity(id) != null) forget(level.getServer(), id);
    }

    private static boolean stale(MinecraftServer server, CreatureEntity c) {
        Body b = Data.get(server).bodies.get(c.getUUID());
        return b != null && marching(server, b.town(), c.getUUID());
    }

    static void tick(MinecraftServer server) {
        Data d = Data.get(server);
        if (d.parties.isEmpty() && d.bodies.isEmpty()) return;
        for (Party p : all(server)) step(server, p);
        land(server);
    }

    private static void step(MinecraftServer server, Party p) {
        Data d = Data.get(server);
        Optional<Town> t = TownSavedData.get(server).get(p.town());
        if (t.isEmpty()) return; // whoever ends a town says so (forgetTown)
        // A squad that is no more, or that lost everyone who marched, isn't out.
        Party now = p;
        for (UUID s : p.squads()) {
            if (Garrisons.of(server, p.town()).squad(s).filter(x -> x.members().keySet().stream().anyMatch(m -> marching(server, p.town(), m))).isEmpty()) now = now.without(s);
        }
        if (now.squads().isEmpty()) {
            d.put(now);
            putAway(p.id());
            return;
        }
        ServerPlayer leader = server.getPlayerList().getPlayer(p.leader().id());
        if (now.state() != State.HOME && now.leader().kind() == Party.Leader.Kind.PLAYER) {
            long time = server.overworld().getGameTime();
            if (leader != null) {
                ALONE.get().remove(p.id());
                if (RivalCities.townOf(server, leader.getUUID()).filter(x -> x.id().equals(p.town())).isEmpty()) now = now.with(State.HOME);
            } else if (time - ALONE.get().computeIfAbsent(p.id(), k -> time) > PartyRules.PATIENCE) {
                now = now.with(State.HOME);
                ALONE.get().remove(p.id());
            }
        }
        Bearer b = BEARERS.get().get(p.id());
        if (b != null && !b.creature.isRemoved()) now = now.at(b.creature.getX(), b.creature.getZ());
        else {
            Vec3 to = heads(now, t.get(), leader);
            if (to != null) now = PartyRules.step(now, pace(server, now), to.x, to.z, now.state() == State.HOME ? 0 : PartyRules.CLOSE);
        }
        d.put(now);
        if (now.state() == State.HOME && arriveIfNear(server, now, PartyRules.ARRIVED)) return;
        show(server, now, leader);
    }

    private static double pace(MinecraftServer server, Party p) {
        return PartyRules.pace(units(server, p).stream().map(Unit::squad).toList());
    }

    /** Where a party is going, or null while it stays: one in another dimension than its leader waits, and so does one whose leader is in a battle. */
    @Nullable
    private static Vec3 heads(Party p, Town t, @Nullable ServerPlayer leader) {
        return switch (p.state()) {
            case CAMP -> null;
            case HOME -> new Vec3(t.hall().x(), 0, t.hall().z());
            case MARCH -> leader == null || dev.primordia.neoforge.civ.field.Fields.phase(leader).isPresent() || dev.primordia.neoforge.civ.field.Meetings.fightsHere(leader.getUUID()) || !leader.isAlive() || leader.isSpectator() || !p.dim().equals(dim(leader.level())) ? null : leader.position();
        };
    }

    // ---- the banner bearer ------------------------------------------------------------------------------------------

    /** It stands in the world while a player is this near, and until the second. */
    private static final int SHOW = 56, HIDE = 80;
    /** Looks, 10 ticks apart, it may stand still on its way before it is helped along. */
    private static final int STUCK = 12;

    /** One party's bearer in the world, and where it was at the last look. */
    private static final class Bearer {
        final UUID party;
        final CreatureEntity creature;
        Vec3 last;
        int still;

        Bearer(UUID party, CreatureEntity creature) {
            this.party = party;
            this.creature = creature;
            this.last = creature.position();
        }

        void walk() {
            MinecraftServer server = creature.getServer();
            Party p = server == null ? null : get(server, party).orElse(null);
            Town t = p == null ? null : TownSavedData.get(server).get(p.town()).orElse(null);
            if (t == null || creature.isRemoved()) return;
            creature.setTarget(null);
            Vec3 to = heads(p, t, server.getPlayerList().getPlayer(p.leader().id()));
            double far = to == null ? 0 : Math.hypot(to.x - creature.getX(), to.z - creature.getZ());
            creature.restrictTo(to == null || far <= PartyRules.CLOSE ? creature.blockPosition() : BlockPos.containing(to.x, creature.getY(), to.z), 2);
            if (far <= PartyRules.CLOSE) {
                creature.getNavigation().stop();
                still = 0;
                return;
            }
            // A long way is walked a stretch at a time.
            double stretch = Math.min(1, 24 / far);
            double x = creature.getX() + (to.x - creature.getX()) * stretch, z = creature.getZ() + (to.z - creature.getZ()) * stretch;
            double y = stretch == 1 && p.state() == State.MARCH ? to.y : creature.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
            double walk = CompanionRules.catchUp(creature.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED));
            creature.getNavigation().moveTo(x, y, z, far > PartyRules.BEHIND ? walk : Math.max(1, walk * 0.8));
            still = creature.position().distanceToSqr(last) < 0.25 ? still + 1 : 0;
            last = creature.position();
            if (still < STUCK) return;
            still = 0; // water, a wall or a ravine: the army finds its own way round
            Party on = PartyRules.step(p.at(creature.getX(), creature.getZ()), 2, to.x, to.z, 1);
            BlockPos at = BlockPos.containing(on.x(), creature.getY(), on.z());
            if (creature.level() instanceof ServerLevel level && level.isLoaded(at)) set(level, creature, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at).below());
        }
    }

    /** The bearer of a party, if it stands in the world now. */
    public static Optional<CreatureEntity> bearer(UUID army) {
        return Optional.ofNullable(BEARERS.get().get(army)).map(b -> b.creature).filter(c -> !c.isRemoved());
    }

    private static void show(MinecraftServer server, Party p, @Nullable ServerPlayer leader) {
        Bearer b = BEARERS.get().get(p.id());
        ResourceLocation dim = ResourceLocation.tryParse(p.dim());
        ServerLevel level = dim == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        if (level == null) return;
        double near = level.players().stream().filter(x -> !x.isSpectator()).mapToDouble(x -> p.from(x.getX(), x.getZ())).min().orElse(Double.MAX_VALUE);
        if (b != null && (b.creature.isRemoved() || near > HIDE)) {
            putAway(p.id());
            b = null;
        }
        if (b != null) {
            b.creature.setArmyFlag(number(server, p));
            return;
        }
        if (near > SHOW) return;
        BlockPos at = BlockPos.containing(p.x(), 0, p.z());
        if (!level.isPositionEntityTicking(at)) return;
        at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
        // Under a roof or in a cave it comes to where its leader stands, not on top of it.
        if (leader != null && leader.level() == level && p.from(leader.getX(), leader.getZ()) <= PartyRules.BEHIND) at = leader.blockPosition();
        UUID first = units(server, p).stream().flatMap(u -> u.fit().stream()).findFirst().orElse(null);
        CreatureEntity c = first == null ? null : fighter(level, p, first).orElse(null);
        if (c == null) return;
        c.setInvulnerable(true);
        c.setArmyFlag(number(server, p));
        set(level, c, at.below());
        if (level.addFreshEntity(c)) {
            c.addTag(Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
            BEARERS.get().put(p.id(), new Bearer(p.id(), c));
        }
    }

    private static void putAway(UUID army) {
        Bearer b = BEARERS.get().remove(army);
        if (b == null) return;
        MADE.get().remove(b.creature.getUUID());
        GuardPosts.forgetKit(b.creature.getUUID());
        if (!b.creature.isRemoved()) b.creature.discard();
    }

    // ---- what a battle asks for -------------------------------------------------------------------------------------

    private static final String MADE_TAG = "PrimordiaTroop";
    private static final ServerScoped<Set<UUID>> MADE = ServerScoped.of(HashSet::new); // memory-only: creatures made this session, so stray saved copies are dropped

    /** A creature made for a battle is done with. */
    public static void forget(CreatureEntity c) {
        if (MADE.get().remove(c.getUUID())) GuardPosts.forgetKit(c.getUUID());
    }

    /** Whether this creature was made for the march or for a battle: it is nobody's citizen, and is never saved. */
    public static boolean madeHere(Entity e) {
        return e.getPersistentData().getBoolean(MADE_TAG);
    }

    /** One squad of an army, and those of it who can fight now. Its rank and troop are the squad's. */
    public record Unit(Squad squad, List<UUID> fit) {}

    /** An army's squads, in the order they joined it. */
    public static List<Unit> units(MinecraftServer server, Party army) {
        long day = Garrisons.day(server, army.town());
        List<Unit> out = new ArrayList<>();
        for (UUID id : army.squads())
            Garrisons.of(server, army.town()).squad(id).ifPresent(s -> out.add(new Unit(s.squad(), s.fit(day).stream().filter(m -> marching(server, army.town(), m)).toList())));
        return out;
    }

    /** Whether the town an army comes from has a healer, who has the wounded back a day sooner. */
    public static boolean healer(MinecraftServer server, Party army) {
        return TribeSavedData.get(server).get(army.town()).map(t -> !TribeCombatRules.healers(t).isEmpty()).orElse(false);
    }

    /**
     * A creature that fights as this member of an army: a new one each time, whole and unhurt, with the member's body, troop and
     * marks. It isn't in the world yet. It is never saved, drops nothing it wears, and belongs to nobody's town. Empty if
     * the member doesn't march.
     */
    public static Optional<CreatureEntity> fighter(ServerLevel level, Party army, UUID member) {
        MinecraftServer server = level.getServer();
        Body b = Data.get(server).bodies.get(member);
        Optional<TownSquad> s = Garrisons.squadOf(server, army.town(), member);
        Optional<Town> t = TownSavedData.get(server).get(army.town());
        CreatureEntity c = b == null || !b.out() || s.isEmpty() || t.isEmpty() ? null : Primordia.CREATURE.get().create(level);
        if (c == null) return Optional.empty();
        c.load(b.creature().copy());
        return Optional.of(ready(c, army.id(), s.get().squad(), Garrisons.colour(server, t.get())));
    }

    /** The same for the squad of a side that knows none of its soldiers by name, such as a rival city's: one of this body. */
    public static Optional<CreatureEntity> fighter(ServerLevel level, UUID side, Squad squad, Genome body, int colour) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return Optional.empty();
        c.setGenome(body);
        return Optional.of(ready(c, side, squad, colour));
    }

    private static CreatureEntity ready(CreatureEntity c, UUID side, Squad squad, int colour) {
        c.setUUID(UUID.randomUUID());
        c.getPersistentData().putBoolean(MADE_TAG, true);
        MADE.get().add(c.getUUID());
        c.setGroupOwner(Owner.settlement(side));
        c.setPersistenceRequired();
        c.clearRestriction();
        for (EquipmentSlot slot : EquipmentSlot.values()) c.setDropChance(slot, 0);
        if (c.work.job() != Job.NONE) c.work.set(c, Job.NONE, c.blockPosition());
        squad.troop().ifPresent(troop -> {
            GuardPosts.kit(c, troop, 1);
            c.setSquadMarks(dev.primordia.core.anim.SquadMarks.of(colour, false, troop));
        });
        c.setHealth(c.getMaxHealth());
        return c;
    }

    /** One has fallen in a battle: gone for good, or hurt until its wound is healed. Written down at once, so a battle that never ends loses nothing but its ending. */
    public static void fell(MinecraftServer server, Party army, UUID member, boolean killed) {
        if (!marching(server, army.town(), member)) return;
        Garrisons.fellAway(server, army.town(), member, killed, healer(server, army));
        if (!killed) return;
        forget(server, member);
        Tribes.lost(server, member);
    }

    /** What one of its squads has learnt, in {@link SquadRules#lesson}'s measure. */
    public static void learnt(MinecraftServer server, Party army, UUID squad, double xp) {
        Garrisons.learntAway(server, army.town(), squad, xp);
    }

    /** How a battle ended for an army. */
    public enum Outcome { WON, DRAWN, LOST }

    /** A battle is over. Beaten, an army goes home; after a draw each side takes back its own and marches on. */
    public static void fought(MinecraftServer server, Party army, Outcome how) {
        Party p = get(server, army.id()).orElse(null);
        if (p == null) return;
        ServerPlayer leader = server.getPlayerList().getPlayer(p.leader().id());
        int left = number(server, p);
        if (leader != null) Notify.event(leader, "town", switch (how) {
            case WON -> "civ.army.won";
            case DRAWN -> "civ.army.drawn";
            case LOST -> "civ.army.beaten";
        }, left);
        if (how == Outcome.LOST) sendHome(server, p, p.squads());
    }

    // ---- small things -----------------------------------------------------------------------------------------------

    private static String dim(Level level) {
        return level.dimension().location().toString();
    }

    private static BlockPos hall(Town t) {
        return new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }

    public static void forTestsSaved(ServerLevel level) {
        saved(level);
    }

    public static void forTestsPut(MinecraftServer server, Party p) {
        Data.get(server).put(p);
    }

    public static boolean forTestsKept(MinecraftServer server, UUID member) {
        return Data.get(server).bodies.containsKey(member);
    }

    /** An army's file read again as it would be after a restart. */
    public static boolean forTestsReads(MinecraftServer server) {
        Data d = Data.get(server);
        Data back = Data.load(d.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        return back.parties.equals(d.parties) && back.bodies.equals(d.bodies);
    }
}
