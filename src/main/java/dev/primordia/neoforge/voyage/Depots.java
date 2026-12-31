package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.DepotRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Depots in the world (rules in {@link DepotRules}): what they burn each dawn, and the ships they serve in the Deep over their planet.
 * An allied empire serves ships the same way over any planet of its stars, once the town has its Embassy.
 * Saved in {@code primordia_depots}, by {@link ColonyGovernors#place} and by the ship's owner.
 */
public final class Depots {
    private Depots() {}

    private static Desk desk(MinecraftServer server, Outpost o) {
        return Data.KIND.get(server).get().desks().getOrDefault(ColonyGovernors.place(o), Desk.NEW);
    }

    private static void put(MinecraftServer server, Outpost o, Desk d) {
        UUID place = ColonyGovernors.place(o);
        Data.KIND.get(server).update(b -> new Book(d.equals(Desk.NEW) ? WorldCodecs.without(b.desks, place) : WorldCodecs.with(b.desks, place, d), b.served));
    }

    /** How a colony's Depot stands. */
    public static DepotRules.State state(MinecraftServer server, Outpost o) {
        if (!o.has(TownBuilding.DEPOT)) return DepotRules.State.NONE;
        Desk d = desk(server, o);
        return DepotRules.state(o, Climates.stage(server, o.planet()), Climates.awake(server, o), d.off, d.empty, d.shut, WorldClock.day(server));
    }

    /** Whether a pilot may plan a building here as far as Depots go; says why not. */
    static boolean mayPlan(ServerPlayer p, Outpost o, TownBuilding kind) {
        if (kind != TownBuilding.DEPOT || DepotRules.may(o, Climates.stage(p.server, o.planet()))) return true;
        boolean one = o.buildings().stream().anyMatch(b -> b.kind() == kind);
        Notify.bar(p, Notify.Tone.DANGER, one ? "voyage.depot.one" : "voyage.depot.level", DepotRules.LEAST.title);
        return false;
    }

    /** The town switches it off or on again. */
    static boolean toggle(ServerPlayer p, Outpost o) {
        if (!o.has(TownBuilding.DEPOT)) return false;
        Desk d = desk(p.server, o);
        put(p.server, o, new Desk(!d.off, d.empty, d.shut));
        Notify.bar(p, Notify.Tone.NOTE, d.off ? "voyage.depot.on" : "voyage.depot.off", CargoLinks.name(o));
        return true;
    }

    /** A lost raid closes it until the next dawn. Whether there was one to close. */
    static boolean shut(MinecraftServer server, Outpost o) {
        if (state(server, o) != DepotRules.State.OPEN) return false;
        Desk d = desk(server, o);
        put(server, o, new Desk(d.off, d.empty, WorldClock.day(server)));
        return true;
    }

    /** A dawn: it burns its spice before the route sells any. Nothing is burnt while the whole town is away. */
    static void dawn(MinecraftServer server, Outpost o) {
        if (!DepotRules.burns(state(server, o))) return;
        var members = Outposts.town(server, o).map(t -> RivalCities.members(server, t)).orElse(java.util.List.of());
        if (!Climates.anyOnline(server, members)) return;
        int had = Empires.stored(server, o.town(), o.key());
        boolean pays = had >= DepotRules.SPICE;
        if (pays) Empires.setStored(server, o, had - DepotRules.SPICE);
        Desk d = desk(server, o);
        if (d.empty != pays) return;
        put(server, o, new Desk(d.off, !pays, d.shut));
        Notify.chatAll(server, members, pays ? Notify.Tone.NEWS : Notify.Tone.DANGER, pays ? "voyage.depot.fed" : "voyage.depot.empty", CargoLinks.name(o), DepotRules.SPICE);
    }

    static void forget(MinecraftServer server, Outpost o) {
        put(server, o, Desk.NEW);
    }

    /** What the colony's page shows of it, once there is one. */
    static Optional<CompoundTag> screen(MinecraftServer server, Outpost o) {
        DepotRules.State s = state(server, o);
        if (s == DepotRules.State.NONE) return Optional.empty();
        CompoundTag t = new CompoundTag();
        t.putString("State", s.name());
        t.putInt("Burns", DepotRules.SPICE);
        return Optional.of(t);
    }

    // ---- ships in orbit -------------------------------------------------------------------------------------------

    /** Whether a colony serves this town's ships: its own, or an ally's. */
    private static boolean serves(MinecraftServer server, Outpost o, UUID town) {
        return o.town().equals(town) || Relations.allied(server, Side.town(town), Side.town(o.town()));
    }

    /** A Depot at this star that would serve a town's ships now, its own before an ally's. */
    public static Optional<Outpost> atStar(MinecraftServer server, int star, UUID town) {
        return Voyage.Data.get(server).allOutposts().stream().filter(o -> state(server, o) == DepotRules.State.OPEN && serves(server, o, town))
                .filter(o -> Sicknesses.star(server, o.planet()).filter(s -> s.address() == star).isPresent())
                .min(Comparator.comparing(o -> !o.town().equals(town)));
    }

    /** The allied empire that serves a town's ships at this star as a Depot does: it holds the star, and the town has its Embassy. */
    static Optional<Empire> embassy(MinecraftServer server, int star, UUID town) {
        return EmpireRealms.empireAt(server, star, town)
                .filter(e -> EmpireRealms.Data.get(server).embassies.contains(Empires.key(town, e)) && Relations.allied(server, Side.town(town), Empire.side(e)))
                .flatMap(Empires::get);
    }

    /** Whether a Depot has served this owner's ship since dawn: none does again today. */
    static boolean served(MinecraftServer server, UUID owner) {
        return Data.KIND.get(server).get().served().getOrDefault(owner, -1L) >= WorldClock.day(server);
    }

    /** Who serves ships at a place: a Depot on a named world, or an allied empire. */
    private record Host(boolean empire, String name) {}

    /** Who would serve a town's ship here: the town's own Depot, else an allied town's, else an allied empire with its Embassy. */
    private static Optional<Host> host(ServerLevel level, Vec3 at, UUID town) {
        MinecraftServer server = level.getServer();
        Star star = Deep.systemOf(level, at).orElse(null);
        SystemLayout.Body b = star == null ? null : over(server, star, at).orElse(null);
        if (b == null) return Optional.empty();
        return Voyage.Data.get(server).allOutposts().stream()
                .filter(o -> o.planet().equals(b.id()) && state(server, o) == DepotRules.State.OPEN && serves(server, o, town))
                .min(Comparator.comparing(o -> !o.town().equals(town))).map(o -> new Host(false, CargoLinks.name(o)))
                .or(() -> embassy(server, star.address(), town).map(e -> new Host(true, e.name())));
    }

    /** The planet this place in space hangs over, near enough to be served from. */
    private static Optional<SystemLayout.Body> over(MinecraftServer server, Star star, Vec3 at) {
        return Deep.layout(server, star).bodies().stream().filter(SystemLayout.Body::planet)
                .filter(b -> b.distance(at.x, at.y, at.z) <= b.radius() + DepotRules.REACH).findFirst();
    }

    /** A ship waiting over a planet: where it was a second ago, how long it has kept still, and what its pilot was last told. */
    private static final class Wait {
        Vec3 at;
        int still;
        DepotRules.Service told;
    }

    private static final ServerScoped<Map<UUID, Wait>> waits = ServerScoped.of(HashMap::new); // memory-only: seconds long

    /** Once a second for a ship: over a planet where somebody serves it, and holding still, it is filled and mended. */
    static void second(ServerLevel level, ShipEntity ship) {
        if (!Deep.is(level) || ship.owner() == null || !(ship.getControllingPassenger() instanceof ServerPlayer p)) {
            waits.get().remove(ship.getUUID());
            return;
        }
        MinecraftServer server = level.getServer();
        Optional<Town> town = RivalCities.townOf(server, ship.owner());
        Host host = town.flatMap(t -> host(level, ship.position(), t.id())).orElse(null);
        if (host == null) {
            waits.get().remove(ship.getUUID());
            return;
        }
        Wait w = waits.get().computeIfAbsent(ship.getUUID(), k -> new Wait());
        w.still = w.at != null && w.at.distanceTo(ship.position()) <= DepotRules.STILL ? w.still + 1 : 0;
        w.at = ship.position();
        boolean tank = ShipTools.record(ship).filter(r -> r.hundredths() < r.full()).isPresent();
        long today = WorldClock.day(server);
        DepotRules.Service does = DepotRules.service(tank || ship.crippled() || ship.getHealth() < ship.getMaxHealth(),
                served(server, ship.owner()), enemies(level, ship, p), w.still);
        String name = host.name();
        boolean ally = host.empire();
        if (does == DepotRules.Service.SERVE) {
            serve(server, ship, today);
            level.playSound(null, ship.blockPosition(), PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.PLAYERS, 0.7f, 1.2f);
            Notify.bar(p, Notify.Tone.NEWS, ally ? "voyage.depot.embassy.served" : "voyage.depot.served", name);
            does = DepotRules.Service.SERVED_TODAY; // said already
        } else if (does != w.told) switch (does) {
            case SERVED_TODAY -> Notify.bar(p, Notify.Tone.NOTE, ally ? "voyage.depot.embassy.again" : "voyage.depot.again", name);
            case ENEMIES -> Notify.bar(p, Notify.Tone.DANGER, ally ? "voyage.depot.embassy.enemies" : "voyage.depot.enemies", name);
            case HOLD_STILL -> Notify.bar(p, Notify.Tone.NOTE, ally ? "voyage.depot.embassy.hold" : "voyage.depot.hold", name);
            default -> { }
        }
        w.told = does;
    }

    private static void serve(MinecraftServer server, ShipEntity ship, long today) {
        Voyage.recharge(server, ship.owner());
        ship.setHealth(ship.getMaxHealth());
        if (ship.crippled()) ship.fit();
        ship.paidMending(false);
        Data.KIND.get(server).update(b -> {
            Map<UUID, Long> now = new HashMap<>(b.served);
            now.values().removeIf(d -> d < today);
            now.put(ship.owner(), today);
            return new Book(b.desks, Map.copyOf(now));
        });
    }

    /** Whether a ship that would fight this pilot is near. One that is adrift, gave up or is leaving isn't. */
    private static boolean enemies(ServerLevel level, ShipEntity ship, ServerPlayer p) {
        return !level.getEntitiesOfClass(Voids.CorsairEntity.class, ship.getBoundingBox().inflate(DepotRules.ENEMIES),
                c -> c.isAlive() && c.hostileTo(p) && !c.adrift() && !c.struck() && !c.leaving()).isEmpty();
    }

    // ---- for tests ------------------------------------------------------------------------------------------------

    public static void forTestsSecond(ServerLevel level, ShipEntity ship) { second(level, ship); }

    public static void forTestsDawn(MinecraftServer server, Outpost o) { dawn(server, o); }

    public static boolean forTestsShut(MinecraftServer server, Outpost o) { return shut(server, o); }

    public static boolean forTestsToggle(ServerPlayer p, Outpost o) { return toggle(p, o); }

    public static boolean forTestsMayPlan(ServerPlayer p, Outpost o) { return mayPlan(p, o, TownBuilding.DEPOT); }

    /** As if the last dawn had come since this player's ship was served. */
    public static void forTestsNewDay(MinecraftServer server, UUID owner) {
        Data.KIND.get(server).update(b -> new Book(b.desks, WorldCodecs.without(b.served, owner)));
    }

    // ---- saving ---------------------------------------------------------------------------------------------------

    /** What is kept of one Depot ({@link DepotRules#state}). */
    record Desk(boolean off, boolean empty, long shut) {
        static final Desk NEW = new Desk(false, false, -1);
        static final Codec<Desk> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.flag("Off").forGetter(Desk::off),
                WorldCodecs.flag("Empty").forGetter(Desk::empty),
                WorldCodecs.unless(Codec.LONG, "Shut", -1L).forGetter(Desk::shut)
        ).apply(i, Desk::new));
    }

    /** @param served the day each owner's ship was last served */
    record Book(Map<UUID, Desk> desks, Map<UUID, Long> served) {}

    public static final class Data extends WorldStore<Book> {
        public static final String NAME = "primordia_depots";
        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Desk.CODEC), "Depots", Map.of()).forGetter(Book::desks),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.LONG), "Served", Map.of()).forGetter(Book::served)
        ).apply(i, Book::new));
        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.DEPOTS, CODEC, () -> new Book(Map.of(), Map.of()), Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book b) {
            super(KIND, b);
        }
    }
}
