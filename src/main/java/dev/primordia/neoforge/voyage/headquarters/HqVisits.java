package dev.primordia.neoforge.voyage.headquarters;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.civ.Town;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.voyage.headquarters.HqRules;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Commissions;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.people.Capitals;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Being a guest at an empire's headquarters, in a city or a station alike: which places are open to whose town
 * ({@link HqRules}), and being received by the leader. A place that isn't open can't be walked into: who tries is back
 * where they stood. So nothing hangs on where a model has its doors, and each player meets their own.
 */
public final class HqVisits {
    private HqVisits() {}

    private static final int PERIOD = 4;
    /** In blocks: further than this from where they last stood, someone didn't walk in. */
    private static final double STEP = 12;

    /**
     * A headquarters with its people in it.
     *
     * @param star the address of the star it is at
     * @param at    the middle of its plan
     * @param taken whether a town has taken it by force: it is the town's, and its empire is no more
     */
    public record Here(String empire, HqKind kind, int star, HqPlan plan, BlockPos at, boolean taken) {
        Optional<HqPlace> place(Vec3 p) {
            return plan.placeAt(p.x - at.getX(), p.y - at.getY(), p.z - at.getZ());
        }
    }

    private record Stood(ResourceKey<Level> level, Vec3 at, @Nullable HqPlace place) {}

    private static final ServerScoped<Map<UUID, Stood>> stood = ServerScoped.perPlayer(HashMap::new); // memory-only: where each last stood in a headquarters by right

    static void register() {
        WorldClock.every(PERIOD, server -> List.copyOf(server.getPlayerList().getPlayers()).forEach(HqVisits::walk));
        HqPeople.register();
        Commissions.register();
        // The day headquarters came to this world: who had met an empire before it is not a stranger to its leader.
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> HeadquartersData.get(e.getServer()).begun(WorldClock.day(e.getServer())));
    }

    /** The headquarters a player is in, while the empire holds it. */
    public static Optional<Here> here(ServerPlayer p) {
        return Stations.here(p).or(() -> Capitals.here(p));
    }

    /** Whether somebody's spot still has them once a town has taken the place: who keeps the Dock, the Exchange and the Yard, and who only lives there. */
    public static boolean stays(HqPlan.Spot s, HqPlan plan) {
        if (s.use() != HqPlan.Use.KEEPER) return s.use() == HqPlan.Use.PERSON;
        HqPlace at = plan.placeAt(s.x(), s.y(), s.z()).orElse(HqPlace.DOCK);
        return at == HqPlace.DOCK || at == HqPlace.EXCHANGE || at == HqPlace.YARD;
    }

    // ---- its doors --------------------------------------------------------------------------------------------

    /** Whether a place is open to a player. To someone of no town, what is open to anybody. */
    public static boolean open(ServerPlayer p, String empire, HqPlace place) {
        if (dev.primordia.neoforge.voyage.Homes.conqueror(p.server, empire).isPresent()) return place != HqPlace.OWN; // whoever has it shuts nobody out, and its own place is dark
        if (RivalCities.townOf(p.server, p.getUUID()).filter(t -> dev.primordia.neoforge.voyage.HqFights.flagged(empire, t.id())).isPresent()) return true; // it has given up to them
        Relation r = RivalCities.townOf(p.server, p.getUUID()).map(t -> Empires.relation(p.server, t.id(), empire)).orElse(null);
        if (r == null) return HqRules.open(place, -1, Stance.NEUTRAL);
        return HqRules.open(place, r.meter(), r.stance()) || r.stance() != Stance.WAR && RivalCities.townOf(p.server, p.getUUID()).filter(t -> dev.primordia.neoforge.voyage.Homes.bond(p.server, t.id(), empire).isPresent()).isPresent();
    }

    private static void walk(ServerPlayer p) {
        if (p.isSpectator() || p.getVehicle() instanceof dev.primordia.neoforge.voyage.ShipEntity || !p.isAlive()) return;
        Here h = here(p).orElse(null);
        if (h == null) {
            stood.get().remove(p.getUUID());
            return;
        }
        Stood last = stood.get().get(p.getUUID());
        HqPlace in = h.place(p.position()).orElse(null);
        if (in == null || p.gameMode.isCreative() || open(p, h.empire(), in)) {
            if (in != null && (last == null || last.place() != in)) Notify.bar(p, Notify.Tone.NOTE, "voyage.headquarters.enter", name(h.kind(), in));
            stood.get().put(p.getUUID(), new Stood(p.level().dimension(), p.position(), in));
            return;
        }
        Vec3 from = last != null && last.level() == p.level().dimension() && h.place(last.at()).filter(x -> !open(p, h.empire(), x)).isEmpty() ? last.at() : null;
        Vec3 back = from != null && from.distanceTo(p.position()) <= STEP ? from : way(p, h);
        if (back == null) back = from; // no way in is open to them either
        if (back == null) return; // they were inside when it shut, or logged in there: they may walk out
        if (p.isPassenger()) p.stopRiding();
        p.teleportTo(back.x, back.y, back.z);
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked = true;
        boolean war = RivalCities.townOf(p.server, p.getUUID()).filter(t -> Empires.relation(p.server, t.id(), h.empire()).stance() == Stance.WAR).isPresent();
        if (war) Notify.bar(p, Notify.Tone.DANGER, "voyage.headquarters.war", empire(h.empire()));
        else Notify.bar(p, Notify.Tone.NOTE, h.taken() ? "voyage.headquarters.dark" : "voyage.headquarters.shut", name(h.kind(), in), HqRules.opens(in), empire(h.empire()));
    }

    /** Where someone who is found in a shut place is set down: where ships come in. */
    @Nullable
    private static Vec3 way(ServerPlayer p, Here h) {
        for (HqPlan.Spot s : h.plan().spots()) {
            if (s.use() != HqPlan.Use.BERTH && s.use() != HqPlan.Use.PAD) continue;
            double a = Math.toRadians(s.yaw()), in = s.use() == HqPlan.Use.BERTH ? 1.5 : 0;
            Vec3 to = new Vec3(h.at().getX() + s.x() + Math.sin(a) * in, h.at().getY() + s.y(), h.at().getZ() + s.z() - Math.cos(a) * in);
            if (h.place(to).filter(x -> !open(p, h.empire(), x)).isEmpty()) return to;
        }
        return null;
    }

    /** What a place is called: five are the same everywhere, the sixth is its kind's own. */
    public static Component name(HqKind kind, HqPlace place) {
        return Notify.text("voyage.headquarters.place." + (place == HqPlace.OWN ? kind.trait : place.name().toLowerCase(java.util.Locale.ROOT)));
    }

    static String empire(String id) {
        return Empires.get(id).map(Empire::name).orElse("?");
    }

    // ---- being received ---------------------------------------------------------------------------------------

    /**
     * Whether an empire's leader has received a town. A town that had met the empire before there were headquarters
     * counts as received while it is in good Standing.
     */
    public static boolean received(MinecraftServer server, UUID town, String empire) {
        HeadquartersData d = HeadquartersData.get(server);
        return d.received(town, empire).isPresent()
                || EmpireRealms.Data.get(server).contact(town, empire).filter(c -> c.day() < d.since()).isPresent() && Empires.relation(server, town, empire).meter() >= HqRules.RECEIVED;
    }

    /** A player speaks to the leader: the first of their town to do so is received, for all of it. Then the leader has a commission for them ({@link Commissions}), or deals as an envoy does. */
    public static void leader(ServerPlayer p, Here h, net.minecraft.world.entity.Entity leader) {
        Town town = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        if (town == null) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_town");
            return;
        }
        if (!open(p, h.empire(), HqPlace.SEAT)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.headquarters.not_received", empire(h.empire()));
            return;
        }
        HeadquartersData d = HeadquartersData.get(p.server);
        boolean known = received(p.server, town.id(), h.empire());
        if (d.received(town.id(), h.empire()).isEmpty()) d.receive(town.id(), h.empire(), WorldClock.day(p.server));
        if (!known) {
            Notify.title(p, Notify.text("voyage.headquarters.received_title"), Notify.text("voyage.headquarters.received_sub", town.name(), empire(h.empire())));
            Notify.chatAll(p.server, RivalCities.members(p.server, town), Notify.Tone.NEWS, "voyage.headquarters.received", p.getGameProfile().getName(), empire(h.empire()));
        }
        Commissions.talk(p, town, h, leader);
    }

    /** The headquarters somebody leads, if this player is in it and its leader receives them. */
    public static Optional<Here> leads(ServerPlayer p, net.minecraft.world.entity.Entity e) {
        return here(p).filter(h -> (HqPeople.leads(h, e) || dev.primordia.neoforge.voyage.people.CityVisits.leads(e)) && open(p, h.empire(), HqPlace.SEAT));
    }

    /** A player speaks to whoever keeps the Exchange, the Yard, the Row or the place only this kind has. Whether that was all there is to say. */
    public static boolean keeper(ServerPlayer p, Here h, HqPlace place, net.minecraft.world.entity.Entity keeper) {
        if (!open(p, h.empire(), place)) return true;
        if (dev.primordia.neoforge.voyage.HqMarket.buys(h, place)) dev.primordia.neoforge.voyage.HqMarket.talk(p, h, place, keeper);
        else if (place == HqPlace.OWN) dev.primordia.neoforge.voyage.OwnPlaces.talk(p, h, keeper);
        else if (place == HqPlace.YARD) dev.primordia.neoforge.voyage.YardTalk.talk(p, h, keeper);
        else if (place == HqPlace.ROW) dev.primordia.neoforge.voyage.EnvoysRow.talk(p, h, keeper);
        else return false;
        return true;
    }

    /** Whose envoy has this door on the Row, counted from the first, or null for nobody's. */
    @Nullable
    public static String envoyAt(MinecraftServer server, String host, int door) {
        return HqPeople.envoys(server, host, door);
    }

    /** The place somebody keeps in a headquarters. */
    public static Optional<HqPlace> keeps(Here h, net.minecraft.world.entity.Entity e) {
        return HqPeople.keeps(h, e).or(() -> dev.primordia.neoforge.voyage.people.CityVisits.keeps(e));
    }

    /** Whose envoy somebody at a headquarters is. */
    public static Optional<String> speaksFor(Here h, net.minecraft.world.entity.Entity e) {
        return HqPeople.speaksFor(h, e).or(() -> dev.primordia.neoforge.voyage.people.CityVisits.speaksFor(e));
    }

    /** Whether somebody guards a headquarters, a station's or a city's. */
    public static boolean guard(net.minecraft.world.entity.Entity e) {
        return HqPeople.guard(e) || dev.primordia.neoforge.voyage.people.CityVisits.guard(e);
    }

    /** The empire at whose headquarters a ship lies, at a berth or landed before a city, while it holds it. */
    public static Optional<String> port(net.minecraft.server.level.ServerLevel level, dev.primordia.neoforge.voyage.ShipEntity ship) {
        return Stations.port(level, ship).or(() -> Capitals.port(level, ship));
    }

    /** Where the keeper of the Yard stands, in the headquarters a player is in, if its Yard is open to them. */
    public static Optional<BlockPos> yard(ServerPlayer p) {
        return here(p).filter(h -> open(p, h.empire(), HqPlace.YARD)).flatMap(h -> h.plan().all(HqPlan.Use.KEEPER).filter(s -> h.plan().placeAt(s.x(), s.y(), s.z()).filter(HqPlace.YARD::equals).isPresent()).findFirst()
                .map(s -> BlockPos.containing(h.at().getX() + s.x(), h.at().getY() + s.y(), h.at().getZ() + s.z())));
    }

    /** Whether a ship lies at the headquarters a player is in, whoever holds that now. */
    public static boolean lies(ServerPlayer p, dev.primordia.neoforge.voyage.ShipEntity ship) {
        return ship.level() == p.level() && here(p).filter(h -> Stations.lies(p.serverLevel(), ship).or(() -> Capitals.lies(p.serverLevel(), ship)).filter(h.empire()::equals).isPresent()).isPresent();
    }

    /** Whether somebody belongs to a station. A city's people are their city's anyway. */
    public static boolean staff(net.minecraft.world.entity.Entity e) {
        return HqPeople.is(e);
    }

    /** Whether an empire has a headquarters at its home star that can be walked into, or will have when somebody comes. */
    public static boolean has(MinecraftServer server, int star, String empire) {
        return Stations.comes(server, star, empire) || Capitals.comes(server, star, empire);
    }

    /** What there is of an empire's headquarters at its home star for a guest to find: a station or a city, also one a town has taken. */
    public static Optional<HqKind.Form> form(MinecraftServer server, int star, String empire) {
        if (Stations.comes(server, star, empire)) return Optional.of(HqKind.Form.STATION);
        if (Capitals.comes(server, star, empire)) return Optional.of(HqKind.Form.CITY);
        if (dev.primordia.neoforge.voyage.Homes.conqueror(server, empire).isEmpty()) return Optional.empty();
        return HeadquartersData.get(server).capital(world(server, star)).filter(c -> c.grown() && c.empire().equals(empire)).map(c -> HqKind.Form.CITY);
    }

    /** The id of the world an empire's headquarters is on, or beside; empty at a star that has none. */
    public static String world(MinecraftServer server, int star) {
        return dev.primordia.neoforge.voyage.Galaxies.galaxy(server).star(star).filter(s -> dev.primordia.core.galaxy.EmpireLand.raisedPlanet(s) >= 0)
                .map(s -> dev.primordia.core.galaxy.StarPlanets.id(star, dev.primordia.core.galaxy.EmpireLand.raisedPlanet(s)).dimension()).orElse("");
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsWalk(ServerPlayer p) {
        walk(p);
    }

    /** One second of a station's people; then whoever is at the first spot of a use there. */
    @Nullable
    public static net.minecraft.world.entity.Entity forTestsShown(ServerPlayer p, HqPlan.Use use) {
        HqPeople.second(p.server);
        return here(p).map(h -> HqPeople.shown(p.serverLevel(), h, use)).orElse(null);
    }

    /** Everybody shown at the spots of a use in the station a player is at. */
    public static List<net.minecraft.world.entity.Entity> forTestsAll(ServerPlayer p, HqPlan.Use use) {
        HqPeople.second(p.server);
        return here(p).map(h -> HqPeople.all(p.serverLevel(), h, use)).orElse(List.of());
    }

    public static boolean forTestsReceivedNow(MinecraftServer server, UUID town, String empire) {
        return HeadquartersData.get(server).received(town, empire).isPresent();
    }
}
