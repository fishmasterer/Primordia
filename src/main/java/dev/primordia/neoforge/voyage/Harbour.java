package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.errand.Captains;
import dev.primordia.core.voyage.errand.Errand;
import dev.primordia.core.voyage.errand.ErrandBook;
import dev.primordia.core.voyage.errand.ErrandRules;
import dev.primordia.core.voyage.fight.FleetRules;
import dev.primordia.core.voyage.fight.ShipKind;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.SharedTestWorld;
import dev.primordia.neoforge.voyage.Voids.CorsairEntity;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import dev.primordia.neoforge.voyage.headquarters.Stations;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * An empire's ships at its headquarters, in a city or a station alike. Each of its captains ({@link Captains}) has a place
 * there: their ship waits at it while they are home, they set out from it and come back to it ({@link Errands}), and it
 * stands empty while they are out, or missing. In the leader's hall a town reads what is out, offers to fly with a ship before it leaves,
 * and is asked to look for a captain who never came home.
 *
 * <p>For many players: the ships are one thing for the whole server, and what is offered is each town's own. Nothing here
 * takes from anyone.
 */
public final class Harbour {
    private Harbour() {}

    /** In blocks: a waiting ship is there while somebody is this near, and goes when nobody is within the second. */
    private static final double SHOWN = 160, GONE = 224;
    /** How far out of a station's doorway a ship lies, and how much further where a doorway has a second one. */
    private static final double OUT = 9, FURTHER = 26;
    /** Ticks of the errands' clock a ship that ran from its place stays away. */
    private static final long RAN = 6000;
    /** In blocks: who reads the board is this near it, and its hall is no wider than the second. */
    private static final double READS = 2.5, HALL = 24;
    /** Lines on the board, and ships one may offer to fly with, at most. */
    private static final int LINES = 8, FLY = 4;

    /** The button on a leader's talk that asks what ships are out. */
    public static final String SEE = "harbour_see";
    private static final String FLY_WITH = "harbour_fly:", FIND = "harbour_find:", BACK = "harbour_back", BYE = "harbour_bye" + CityTalkPayload.CLOSES;

    /** A ship at its place. */
    private record Moored(String empire, int captain, int star, CorsairEntity ship) {}

    private static final ServerScoped<Map<String, Moored>> moored = ServerScoped.of(HashMap::new); // memory-only: ships aren't saved; they are there again when somebody comes
    /** When a ship that ran comes back to its place, on the errands' clock. */
    private static final ServerScoped<Map<String, Long>> ran = ServerScoped.of(HashMap::new); // memory-only: a few minutes long

    static void register() {
        WorldClock.every(20, server -> { if (!SharedTestWorld.is(server)) second(server, server.getPlayerList().getPlayers()); });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != InteractionHand.MAIN_HAND || !read(p)) return;
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
        });
    }

    // ---- where they lie ---------------------------------------------------------------------------------------

    /** The star an empire has its headquarters at, if it has one. */
    static Optional<Integer> home(MinecraftServer server, String empire) {
        EmpireGen.Realm realm = EmpireRealms.realms(server).get(empire);
        return realm == null || !empire.equals(EmpireRealms.land(server).get(realm.home())) || !HqVisits.has(server, realm.home(), empire) ? Optional.empty() : Optional.of(realm.home());
    }

    /** Whether an empire that had a headquarters has lost the star it was at. */
    static boolean fallen(MinecraftServer server, String empire) {
        EmpireGen.Realm realm = EmpireRealms.realms(server).get(empire);
        return realm != null && !empire.equals(EmpireRealms.land(server).get(realm.home()));
    }

    /** Where in a headquarters' own level a captain's ship lies. */
    static Optional<Vec3> place(HqVisits.Here h, int captain) {
        List<HqPlan.Spot> all = h.plan().all(HqPlan.Use.WAITING).toList();
        if (all.isEmpty()) return Optional.empty();
        HqPlan.Spot s = all.get(captain % all.size());
        boolean deep = h.kind().form == HqKind.Form.STATION;
        double a = Math.toRadians(s.yaw()), out = (deep ? OUT : 0) + FURTHER * (captain / all.size());
        return Optional.of(new Vec3(h.at().getX() + s.x() - Math.sin(a) * out, h.at().getY() + s.y() + (deep ? 0 : 1), h.at().getZ() + s.z() + Math.cos(a) * out));
    }

    /**
     * Where in the Deep a trip starts or ends at a star, if its empire's headquarters is there: at its captain's place
     * beside a station, or over the world the city is on. Empty at any other star.
     */
    static Optional<Vec3> dock(MinecraftServer server, Errand e, Star star) {
        if (home(server, e.empire()).filter(h -> h == star.address()).isEmpty()) return Optional.empty();
        var s = Stations.of(server, star.address());
        if (s.isPresent()) return Stations.standing(server, star.address()).flatMap(h -> place(h, Captains.of(e))).or(() -> s.map(x -> Vec3.atCenterOf(x.at()).add(0, 96, 0)));
        int world = EmpireLand.raisedPlanet(star);
        return Deep.bodies(server, star).stream().filter(b -> b.kind() == SystemLayout.Kind.GENERATED && b.index() == world).findFirst().map(b -> new Vec3(b.x(), b.y() + b.radius(), b.z()));
    }

    /** The headquarters whose ships a player can see: the one they are in, or the station at the star they fly at. */
    private static Optional<HqVisits.Here> near(ServerPlayer p) {
        return HqVisits.here(p).filter(h -> !h.taken()).or(() -> Deep.systemOf(p).flatMap(s -> Stations.standing(p.server, s.address()).filter(h -> home(p.server, h.empire()).filter(a -> a == s.address()).isPresent())));
    }

    // ---- the ships that wait ----------------------------------------------------------------------------------

    /** A trip of this captain's that is to leave from here and hasn't yet. */
    private static Optional<Errand> next(ErrandBook b, String empire, int captain, int star) {
        return b.out().stream().filter(e -> e.empire().equals(empire) && Captains.of(e) == captain && e.from() == star && b.clock() < e.leaves()).findFirst();
    }

    /** Whether a captain's ship is at its place: they are home, and out on nothing yet. */
    private static boolean lies(ErrandBook b, String empire, int captain, int star) {
        return b.missing(empire, captain).isEmpty() && b.out().stream().filter(e -> e.empire().equals(empire) && Captains.of(e) == captain).allMatch(e -> e.from() == star && b.clock() < e.leaves());
    }

    static void second(MinecraftServer server, List<ServerPlayer> players) {
        ErrandBook b = Errands.book(server);
        for (var it = moored.get().entrySet().iterator(); it.hasNext(); ) {
            var x = it.next();
            Moored m = x.getValue();
            CorsairEntity c = m.ship;
            if (c.isRemoved()) {
                it.remove();
                if (c.isDeadOrDying() || c.boarded()) lost(server, m);
                else if (c.getRemovalReason() == Entity.RemovalReason.DISCARDED) ran.get().put(x.getKey(), b.clock() + RAN);
            } else if (!c.adrift() && !c.boarded() && !c.isDeadOrDying() && (!lies(b, m.empire, m.captain, m.star) || home(server, m.empire).filter(h -> h == m.star).isEmpty() || players.stream().noneMatch(p -> p.level() == c.level() && p.distanceTo(c) <= GONE))) {
                it.remove();
                c.discard();
            }
        }
        ran.get().values().removeIf(t -> t <= b.clock());
        for (ServerPlayer p : players) {
            if (p.isSpectator() || !p.isAlive()) continue;
            HqVisits.Here h = near(p).orElse(null);
            for (int i = 0; h != null && i < Captains.EACH; i++) moor(p, h, i, b);
        }
    }

    private static void moor(ServerPlayer p, HqVisits.Here h, int captain, ErrandBook b) {
        String key = h.empire() + "|" + captain;
        if (moored.get().containsKey(key) || ran.get().containsKey(key) || !lies(b, h.empire(), captain, h.star())) return;
        Vec3 at = place(h, captain).filter(v -> v.distanceTo(p.position()) <= SHOWN).orElse(null);
        Empire e = Empires.get(h.empire()).orElse(null);
        ServerLevel level = p.serverLevel();
        if (at == null || e == null || !level.isLoaded(net.minecraft.core.BlockPos.containing(at))
                || FleetRules.room(1, level.getEntitiesOfClass(CorsairEntity.class, new AABB(at, at).inflate(EmpireFleets.FAR), Entity::isAlive).size()) == 0) return;
        CorsairEntity c = Voids.EMPIRE_SHIP.get().create(level);
        if (c == null) return;
        c.step = Voids.strength(level, at, h.empire());
        boolean armed = next(b, h.empire(), captain, h.star()).filter(x -> x.kind().armed()).isPresent();
        c.flyFor(h.empire(), e, armed ? ShipKind.INTERCEPTOR : ShipKind.MERCHANT, CorsairEntity.Duty.TRADE, Voids.random(level));
        c.setCustomName(Notify.text("voyage.ship_hail.captain", name(p.server, h.empire(), captain)));
        c.moveTo(at.x, at.y, at.z, 0, 0);
        c.goal = at;
        if (level.addFreshEntity(c)) moored.get().put(key, new Moored(h.empire(), captain, h.star(), c));
    }

    /** A waiting ship was brought down or taken where it lay: whatever it was to do is not done, and its place is empty for a while. Nobody need look for its captain. */
    private static void lost(MinecraftServer server, Moored m) {
        next(Errands.book(server), m.empire, m.captain, m.star).ifPresent(e -> Errands.sunk(server, e.id()));
        Errands.update(server, b -> b.missing(new ErrandBook.Missing(m.empire, m.captain, Errand.Kind.HOME, m.star, m.star, -1, b.clock())));
    }

    static String name(MinecraftServer server, String empire, int captain) {
        return Captains.name(Empires.seed(server), empire, captain);
    }

    /** What the captain of a ship that waits at its headquarters is to do next; one with nothing to do is home from the star they are at. */
    static Optional<Errand> waiting(CorsairEntity c) {
        MinecraftServer server = c.level().getServer();
        return server == null ? Optional.empty() : moored.get().values().stream().filter(m -> m.ship == c).findFirst()
                .map(m -> next(Errands.book(server), m.empire, m.captain, m.star).orElseGet(() -> new Errand(m.captain, m.empire, m.star, m.star, "", 0, 0, false, 0, Errand.Kind.HOME, "")));
    }

    // ---- the board in the leader's hall -----------------------------------------------------------------------

    /** The button on a leader's talk that shows what lies on the board. */
    static CityTalkPayload.Action see() {
        return new CityTalkPayload.Action(SEE, Notify.text("voyage.harbour.see").getString(), Notify.text("voyage.harbour.see_hint").getString(), true);
    }

    /** Somebody used what is by the board. Whether they read it. */
    private static boolean read(ServerPlayer p) {
        HqVisits.Here h = HqVisits.here(p).orElse(null);
        if (h == null || h.taken() || h.plan().all(HqPlan.Use.BOARD).noneMatch(s -> new Vec3(h.at().getX() + s.x(), h.at().getY() + s.y(), h.at().getZ() + s.z()).distanceTo(p.position()) <= READS)) return false;
        Town town = Voyage.town(p).orElse(null);
        Entity leader = p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(HALL), e -> e != p && HqVisits.leads(p, e).isPresent()).stream().findFirst().orElse(null);
        if (town == null || leader == null) return false;
        talk(p, town, h, leader, null);
        return true;
    }

    private static void talk(ServerPlayer p, Town town, HqVisits.Here h, Entity leader, @Nullable Component said) {
        MinecraftServer server = p.server;
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        for (ErrandBook.Missing m : Errands.book(server).missing())
            if (m.empire().equals(h.empire()) && findable(server, town.id(), m)) {
                String who = name(server, m.empire(), m.captain());
                acts.add(new CityTalkPayload.Action(FIND + m.captain(), Notify.text("voyage.harbour.find", who).getString(), Notify.text("voyage.harbour.find_hint", who).getString(), true));
            }
        int ships = 0;
        for (Errand e : Errands.book(server).out())
            if (e.from() == h.star() && ships < FLY && Errands.offers(server, town.id(), h.empire(), e)) {
                ships++;
                acts.add(new CityTalkPayload.Action(FLY_WITH + e.id(), Notify.text("voyage.harbour.fly", Errands.captain(server, e)).getString(),
                        Notify.text("voyage.harbour.fly_hint", Errands.what(e), Errands.star(server, e.to()), dev.primordia.neoforge.money.Money.text(ErrandRules.ESCORT_PAY)).getString(), true));
            }
        acts.add(new CityTalkPayload.Action(BACK, Notify.text("voyage.table.back").getString(), "", true));
        acts.add(new CityTalkPayload.Action(BYE, Notify.text("voyage.commission.bye").getString(), "", true));
        Component title = leader.getCustomName() == null ? Component.literal(Empires.get(h.empire()).map(Empire::name).orElse("")) : leader.getCustomName();
        if (said == null) said = Notify.text("voyage.harbour.said");
        if (!Net.send(p, new CityTalkPayload(leader.getId(), "headquarters:" + h.star(), title, said, lines(server, town.id(), h.empire()), acts))) p.sendSystemMessage(said);
    }

    /** What each captain is doing, one line for each trip: those who are missing first. */
    private static List<Component> lines(MinecraftServer server, UUID town, String empire) {
        ErrandBook b = Errands.book(server);
        List<Component> out = new ArrayList<>();
        for (ErrandBook.Missing m : b.missing())
            if (m.empire().equals(empire)) out.add(Notify.text(m.star() < 0 ? "voyage.harbour.shot" : sought(server, town, m).isPresent() ? "voyage.harbour.sought" : "voyage.harbour.missing",
                    name(server, empire, m.captain()), Errands.star(server, m.from()), Errands.star(server, m.to())));
        for (Errand e : b.out()) {
            if (!e.empire().equals(empire) || out.size() >= LINES) continue;
            Component who = Notify.text("voyage.harbour.who", Errands.captain(server, e), Errands.what(e));
            String from = Errands.star(server, e.from()), to = Errands.star(server, e.to());
            var leg = ErrandRules.leg(e, b.clock()).orElse(null);
            if (Errands.troubled(e)) out.add(Notify.text("voyage.harbour.raiders", who, Galaxies.galaxy(server).star(leg == null ? e.to() : leg.star()).map(Star::name).orElse("?")));
            else if (b.clock() < e.leaves()) out.add(Notify.text("voyage.harbour.leaves", who, from, to, 1 + (e.leaves() - b.clock()) / 1200));
            else out.add(Notify.text(leg == null ? "voyage.harbour.between" : leg.leaving() ? "voyage.harbour.out" : "voyage.harbour.in", who, from, to));
        }
        for (int i = 0; i < Captains.EACH && out.size() < LINES; i++) if (b.home(empire, i)) out.add(Notify.text("voyage.harbour.home", name(server, empire, i)));
        return out;
    }

    /** A button on the board's screen was pressed: checked again here. Whether it was one. */
    public static boolean act(ServerPlayer p, int entity, String action) {
        if (!action.startsWith("harbour_")) return false;
        Entity e = p.serverLevel().getEntity(entity);
        HqVisits.Here h = e == null || e.distanceTo(p) > HALL ? null : HqVisits.leads(p, e).orElse(null);
        Town town = Voyage.town(p).orElse(null);
        if (h == null || h.taken() || town == null || action.equals(BYE)) return true;
        if (action.equals(BACK)) {
            Commissions.talk(p, town, h, e);
            return true;
        }
        Component said = null;
        if (action.startsWith(FLY_WITH)) {
            Errand x = number(action, FLY_WITH).flatMap(id -> Errands.book(p.server).errand(id)).filter(q -> q.from() == h.star() && Errands.offers(p.server, town.id(), h.empire(), q)).orElse(null);
            said = Notify.text(x != null && Errands.escort(p, town.id(), x) ? "voyage.harbour.fly_yes" : "voyage.harbour.no");
        } else if (action.startsWith(FIND)) {
            ErrandBook.Missing m = number(action, FIND).flatMap(i -> Errands.book(p.server).missing(h.empire(), i.intValue())).orElse(null);
            said = Notify.text(m != null && find(p.server, town.id(), m) ? "voyage.harbour.find_yes" : "voyage.harbour.no");
        }
        talk(p, town, h, e, said);
        return true;
    }

    private static Optional<Long> number(String action, String start) {
        try {
            return Optional.of(Long.parseLong(action.substring(start.length())));
        } catch (NumberFormatException no) {
            return Optional.empty();
        }
    }

    // ---- a captain who never came home ------------------------------------------------------------------------

    /** A town's open job to look for a missing captain. */
    private static Optional<EmpireJob> sought(MinecraftServer server, UUID town, ErrandBook.Missing m) {
        EmpireRealms.Board b = EmpireRealms.Data.get(server).boards.get(Empires.key(town, m.empire()));
        return b == null ? Optional.empty() : b.open.stream().filter(j -> j.kind() == EmpireJob.Kind.SEEK && j.target().equals(String.valueOf(m.star()))).findFirst();
    }

    /** Whether a town may be asked to look for one: not whoever shot them down, nor an enemy, nor twice. */
    private static boolean findable(MinecraftServer server, UUID town, ErrandBook.Missing m) {
        return m.star() >= 0 && Hunts.on() && Deep.on() && sought(server, town, m).isEmpty() && Relations.get(server, Side.town(town), Empire.side(m.empire())).stance() != Stance.WAR
                && Errands.book(server).remembered(town.toString(), new Errand(m.captain(), m.empire(), m.from(), m.to(), "", 0, 0, false)).filter(d -> d == Captains.Deed.DOWNED).isEmpty();
    }

    private static boolean find(MinecraftServer server, UUID town, ErrandBook.Missing m) {
        Galaxy g = Galaxies.galaxy(server);
        Star at = g.star(m.star()).orElse(null), from = g.star(m.from() == m.star() ? m.to() : m.from()).orElse(null);
        if (at == null || from == null || !findable(server, town, m)) return false;
        return Hunts.seek(server, town, at, from, m.since() * 31 + m.captain()).filter(clues -> Jobs.offer(server, town, m.empire(),
                new EmpireJob(EmpireJob.Kind.SEEK, String.valueOf(m.star()), 1, ErrandRules.FIND_PAY, ErrandRules.FIND_STANDING).withClues(clues),
                Notify.text("voyage.harbour.why_find", name(server, m.empire(), m.captain()), g.star(m.from()).map(Star::name).orElse("?"), g.star(m.to()).map(Star::name).orElse("?")).getString())).isPresent();
    }

    /** A town brought back the log of a ship that was lost at a star: its captain is home again, and knows whom to thank. */
    static void found(MinecraftServer server, Town town, String empire, String target) {
        for (ErrandBook.Missing m : Errands.book(server).missing()) {
            if (!m.empire().equals(empire) || !String.valueOf(m.star()).equals(target)) continue;
            Errands.update(server, b -> b.found(empire, m.captain()));
            Errands.remember(server, town.id(), new Errand(m.captain(), empire, m.from(), m.to(), "", 0, 0, false), Captains.Deed.HELPED);
            Notify.newsAll(server, dev.primordia.neoforge.civ.rival.RivalCities.members(server, town), Notify.Tone.NEWS, "voyage.harbour.found", name(server, empire, m.captain()));
            return; // one log, one captain
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsSecond(MinecraftServer server, ServerPlayer... players) {
        second(server, List.of(players));
    }

    /** The ship at a captain's place now. */
    @Nullable
    public static CorsairEntity forTestsShip(String empire, int captain) {
        Moored m = moored.get().get(empire + "|" + captain);
        return m == null ? null : m.ship;
    }

    public static Optional<Vec3> forTestsPlace(HqVisits.Here h, int captain) {
        return place(h, captain);
    }

    public static List<Component> forTestsLines(MinecraftServer server, UUID town, String empire) {
        return lines(server, town, empire);
    }

    public static boolean forTestsFind(MinecraftServer server, UUID town, ErrandBook.Missing m) {
        return find(server, town, m);
    }

    public static boolean forTestsRead(ServerPlayer p) {
        return read(p);
    }
}
