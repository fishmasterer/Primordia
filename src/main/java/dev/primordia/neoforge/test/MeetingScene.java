package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.ShipDoor;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.errand.Captains;
import dev.primordia.core.voyage.errand.Errand;
import dev.primordia.core.voyage.errand.ErrandBook;
import dev.primordia.core.voyage.errand.ErrandRules;
import dev.primordia.core.voyage.fight.CrewPlan;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.core.faction.Relation;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.neoforge.voyage.Boarding;
import dev.primordia.neoforge.voyage.Cargo;
import dev.primordia.neoforge.voyage.Doorways;
import dev.primordia.neoforge.voyage.EmpireHails;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Errands;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Harbour;
import dev.primordia.neoforge.voyage.Hulks.HulkEntity;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.PrizeCrew;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipShot;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.SpaceTests;
import dev.primordia.neoforge.voyage.Voids;
import dev.primordia.neoforge.voyage.Voids.CorsairEntity;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import dev.primordia.neoforge.voyage.headquarters.Stations;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

/** The world side of the pictures of meetings in space ({@code -Pshots=meetings}), apart from the client so that a game test can run it first. */
public final class MeetingScene {
    private MeetingScene() {}

    /** What the player's side was before: all of it is put back by {@link #end}. */
    private record Before(ServerLevel level, Vec3 at, float yaw, float pitch, GameType mode, boolean flying, Difficulty difficulty, Optional<ShipRecord> ship, Vec3 shipAt, @Nullable ServerLevel shipIn,
                          ErrandBook book, Relation relation, boolean pact) {}

    /** The empire that is met, its headquarters' star, one by its border, and what its home buys. */
    public record Cast(String empire, String other, Star home, Star border, Spice spice) {}

    /** Where a picture is taken from, and what of. */
    public record View(Vec3 from, Vec3 to) {}

    @Nullable private static Before before;
    @Nullable private static Cast cast;
    @Nullable private static UUID prize, mine;

    // ---- before and after -------------------------------------------------------------------------------------

    /** A town and a ship if there are none, and somebody to meet. What was done. */
    public static String begin(ServerPlayer p) {
        MinecraftServer server = p.server;
        ServerLevel level = p.serverLevel();
        Vec3 at = p.position();
        GameType mode = p.gameMode.getGameModeForPlayer();
        boolean flying = p.getAbilities().flying;
        p.stopRiding();
        if (Voyage.town(p).isEmpty()) SpaceTests.ready(p);
        UUID town = Voyage.town(p).orElseThrow().id();
        cast = cast(server);
        if (cast == null) return "no empire has its headquarters in a station here";
        ShipEntity body = Voyage.forTestsBody(p).orElse(null);
        before = new Before(level, at, p.getYRot(), p.getXRot(), mode, flying, server.getWorldData().getDifficulty(), Voyage.Data.get(server).ship(p.getUUID()),
                body == null ? at : body.position(), body == null ? null : (ServerLevel) body.level(), Errands.forTestsBook(server), Empires.relation(server, town, cast.empire), EmpireHails.forTestsHasPact(server, town, cast.empire));
        if (before.difficulty == Difficulty.PEACEFUL) server.setDifficulty(Difficulty.EASY, true); // no patrol minds anything on Peaceful
        p.setGameMode(GameType.CREATIVE); // nothing hurts them
        Relations.restore(server, Side.town(town), Empire.side(cast.empire), new Relation(20, Stance.NEUTRAL, 0, 0, 0));
        return cast.toString();
    }

    public static Star home() { return cast.home; }

    public static String empire() { return cast.empire; }

    @Nullable
    private static Cast cast(MinecraftServer server) {
        var galaxy = Galaxies.galaxy(server);
        for (var r : EmpireRealms.realms(server).values().stream().sorted(Comparator.comparing(x -> x.id())).toList()) {
            Star home = galaxy.star(r.home()).orElse(null);
            if (home == null || r.empire().core() || r.empire().temperament().fights() || !Stations.forTestsDue(server, home)) continue;
            Star border = galaxy.star(EmpireRealms.forTestsBorderStar(server, r.id())).orElse(null);
            var wants = Empires.wants(server, EmpireLand.STAR + home.address());
            String other = EmpireRealms.realms(server).keySet().stream().filter(x -> !x.equals(r.id())).sorted().findFirst().orElse("");
            if (border != null && border.address() != home.address() && !wants.isEmpty()) return new Cast(r.id(), other, home, border, wants.iterator().next());
        }
        return null;
    }

    /** Everything as it was before {@link #begin}. */
    public static void end(ServerPlayer p) {
        Before b = before;
        MinecraftServer server = p.server;
        p.stopRiding();
        Boarding.forTestsEndAll(server);
        if (b == null) return;
        // First, so that what was made for the pictures isn't taken along.
        UUID town = Voyage.town(p).orElseThrow().id();
        for (UUID id : new UUID[]{prize, mine}) if (id != null && Deep.level(server).getEntity(id) instanceof Entity e) e.discard();
        hulk(p).ifPresent(Entity::discard);
        prize = mine = null;
        Errands.forTestsSet(server, b.book);
        Relations.restore(server, Side.town(town), Empire.side(cast.empire), b.relation);
        EmpireHails.forTestsPact(server, town, cast.empire, b.pact);
        server.setDifficulty(b.difficulty, true);
        p.setGameMode(b.mode);
        p.teleportTo(b.level, b.at.x, b.at.y, b.at.z, b.yaw, b.pitch);
        p.getAbilities().flying = b.flying && p.getAbilities().mayfly;
        p.onUpdateAbilities();
        b.ship.ifPresent(r -> {
            Voyage.Data.get(server).putShip(r);
            if (b.shipIn != null) Voyage.forTestsBodyOrRemake(p, b.shipIn, BlockPos.containing(b.shipAt));
        });
        before = null;
    }

    // ---- ships met on their way -------------------------------------------------------------------------------

    /** A ship of the empire's is half its way out of the border star, and the player beside it: on foot, or in the ship they are in already. */
    public static void meet(ServerPlayer p, Errand.Kind kind) {
        Cast c = cast;
        MinecraftServer server = p.server;
        String town = Voyage.town(p).orElseThrow().id().toString();
        Errand e = kind == Errand.Kind.FREIGHT ? new Errand(0, c.empire, c.border.address(), c.home.address(), c.spice.id, ErrandRules.LOTS, 0, false)
                : Errand.of(kind, c.empire, c.border.address(), c.home.address(), kind == Errand.Kind.FLEET ? c.other : "", 0, false);
        ErrandBook b = ErrandBook.EMPTY.pass(ErrandRules.LEG / 2, java.util.Set.of()).start(e);
        if (kind == Errand.Kind.PATROL) b = b.took(town, c.empire, c.spice.id, 2 * SpiceRules.LOT);
        Errands.forTestsSet(server, b);
        if (p.getVehicle() == null) fly(p, way(server).add(24, 0, 0), way(server));
        else if (kind == Errand.Kind.PATROL && p.getVehicle() instanceof ShipEntity s) Cargo.put(s, Empires.item(c.spice), 2 * SpiceRules.LOT);
    }

    /** Where the ship that is met is on its way. */
    public static Vec3 way(MinecraftServer server) {
        return Errands.forTestsAt(server, 1).orElseThrow();
    }

    /** The player in the Deep, hanging in the air at a place and looking at another. */
    public static void fly(ServerPlayer p, Vec3 from, Vec3 to) {
        p.stopRiding();
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        look(p, Deep.level(p.server), from, to);
    }

    private static void look(ServerPlayer p, ServerLevel level, Vec3 from, Vec3 to) {
        double dx = to.x - from.x, dy = to.y - from.y - p.getEyeHeight(), dz = to.z - from.z;
        p.teleportTo(level, from.x, from.y, from.z, (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
    }

    /** Puts the player at the helm of a ship with a docking collar, where they are. */
    public static void seat(ServerPlayer p) {
        if (p.getVehicle() != null) return;
        leaveShip(p);
        ShipEntity s = ShipTools.forTestsShip(p, p.serverLevel(), p.blockPosition(), ShipLayout.starter(Hull.DART).place(new ShipLayout.Placed("docking_collar", 3, 2, 3)).withName("Heron"));
        s.setNoGravity(true);
        s.setYRot(p.getYRot());
        mine = s.getUUID();
        p.startRiding(s, true);
    }

    public static boolean seated(ServerPlayer p) {
        return p.getVehicle() instanceof ShipEntity s && s.getUUID().equals(mine);
    }

    /** Out of the ship made for the pictures, which goes. */
    public static void leaveShip(ServerPlayer p) {
        p.stopRiding();
        if (mine != null && Deep.level(p.server).getEntity(mine) instanceof Entity e) e.discard();
        mine = null;
    }

    /** From off its bow, all the ships of the trip that is out, once they are there. */
    public static Optional<View> formation(MinecraftServer server) {
        CorsairEntity lead = Errands.forTestsShip(1);
        List<CorsairEntity> wings = Errands.forTestsWings(1);
        if (lead == null || wings.isEmpty()) return Optional.empty();
        Vec3 mid = lead.position();
        for (CorsairEntity w : wings) mid = mid.add(w.position());
        mid = mid.scale(1.0 / (wings.size() + 1));
        return Optional.of(new View(mid.add(30, 14, -30), mid));
    }

    // ---- at a headquarters ------------------------------------------------------------------------------------

    /** Over the empire's station, with a load that leaves it later. */
    public static void toStation(ServerPlayer p) {
        Cast c = cast;
        leaveShip(p);
        Errands.forTestsSet(p.server, ErrandBook.EMPTY.start(new Errand(0, c.empire, c.home.address(), c.border.address(), c.spice.id, ErrandRules.LOTS, ErrandRules.TRIP, false)));
        BlockPos at = Stations.forTestsSites(p.server, c.home).getFirst();
        fly(p, at.getCenter().add(0, 110, 0), at.getCenter()); // above its room: a place with somebody in it is never taken
    }

    /** Whether the station stands, floor and all, and its ships lie there. */
    public static boolean lying(ServerPlayer p) {
        HqVisits.Here h = Stations.standing(p.server, cast.home.address()).orElse(null);
        if (h != null && p.position().distanceTo(h.at().getCenter()) > 100) fly(p, h.at().getCenter().add(0, 80, 0), h.at().getCenter()); // it may stand elsewhere
        HqPlan.Spot s = h == null ? null : h.plan().all(HqPlan.Use.LEADER).findFirst().orElse(null);
        return s != null && !p.level().getBlockState(BlockPos.containing(h.at().getX() + s.x(), h.at().getY() + s.y() - 0.5, h.at().getZ() + s.z())).isAir()
                && IntStream.range(0, Captains.EACH).filter(i -> Harbour.forTestsShip(h.empire(), i) != null).count() >= 2;
    }

    /** Off the station, the ship that is to leave with the station behind it. */
    public static Optional<View> berths(MinecraftServer server) {
        return Stations.standing(server, cast.home.address()).flatMap(h -> Harbour.forTestsPlace(h, 1).map(v -> {
            Vec3 out = v.subtract(h.at().getCenter()).multiply(1, 0, 1).normalize();
            return new View(v.add(out.scale(34)).add(out.z * 22, 12, -out.x * 22), v);
        }));
    }

    /** It is time for it: it leaves. */
    public static void depart(MinecraftServer server) {
        Errands.forTestsSet(server, Errands.forTestsBook(server).pass(ErrandRules.TRIP + 40, java.util.Set.of()));
    }

    public static boolean departed(MinecraftServer server) {
        return Errands.forTestsShip(1) != null && Harbour.forTestsShip(cast.empire, 1) == null;
    }

    // ---- what a route sold ------------------------------------------------------------------------------------

    /** A colony's load goes aboard the freighter of an empire the town has a pact with. Whether it could. */
    public static boolean load(ServerPlayer p) {
        Cast c = cast;
        UUID town = Voyage.town(p).orElseThrow().id();
        Errands.forTestsSet(p.server, ErrandBook.EMPTY);
        EmpireHails.forTestsPact(p.server, town, c.empire, true);
        String post = EmpireLand.STAR + c.home.address();
        return Errands.forTestsShips(p.server, Outpost.found(town, StarPlanets.id(c.border.address(), 0).dimension(), c.spice.planet, 0, 100, 0, 0).withSells(post), post, c.spice, 2, 240);
    }

    /** It is in: the town is paid within a second. */
    public static void land(MinecraftServer server) {
        Errands.forTestsSet(server, Errands.forTestsBook(server).pass(ErrandRules.TRIP + ErrandRules.LOOK, java.util.Set.of()));
    }

    public static boolean paid(MinecraftServer server) {
        return Errands.forTestsBook(server).loads().isEmpty();
    }

    // ---- boarding ---------------------------------------------------------------------------------------------

    /** Clear of everything over the border star's way in. */
    public static Vec3 open(MinecraftServer server) {
        Errands.forTestsSet(server, ErrandBook.EMPTY.pass(ErrandRules.LEG / 2, java.util.Set.of()).start(Errand.of(Errand.Kind.ENVOY, cast.empire, cast.border.address(), cast.home.address(), "", 0, false)));
        Vec3 at = way(server).add(0, 40, 0);
        Errands.forTestsSet(server, ErrandBook.EMPTY);
        return at;
    }

    /** A Corsair the player has shot adrift, beside them. Whether it is. */
    public static boolean adrift(ServerPlayer p) {
        CorsairEntity c = Voids.forTestsCorsair(p.serverLevel(), p.blockPosition().offset(9, 0, 0));
        prize = c.getUUID();
        Voids.forTestsEmptyShield(c);
        var lance = new ShipShot(p.damageSources().playerAttack(p), ShipPart.STATIC_LANCE);
        for (int i = 0; i < 400 && !c.adrift(); i++) c.hurt(lance, 1);
        return c.adrift();
    }

    private static Optional<CorsairEntity> prize(MinecraftServer server) {
        return prize != null && Deep.level(server).getEntity(prize) instanceof CorsairEntity c ? Optional.of(c) : Optional.empty();
    }

    private static Optional<ShipEntity> mine(MinecraftServer server) {
        return mine != null && Deep.level(server).getEntity(mine) instanceof ShipEntity s ? Optional.of(s) : Optional.empty();
    }

    /** Whether the player's collar is joined to the prize. */
    public static boolean joined(MinecraftServer server) {
        return prize(server).isPresent() && mine(server).filter(s -> s.docked() == prize(server).get().getId()).isPresent();
    }

    public static void join(ServerPlayer p) {
        if (!joined(p.server)) mine(p.server).ifPresent(s -> prize(p.server).ifPresent(c -> Boarding.forTestsCollar(p, s, c)));
    }

    /** Both ships from the side. */
    public static Optional<View> collar(MinecraftServer server) {
        return mine(server).flatMap(s -> prize(server).map(c -> {
            Vec3 mid = s.position().add(c.position()).scale(0.5), along = c.position().subtract(s.position()).multiply(1, 0, 1).normalize();
            return new View(mid.add(-along.z * 16, 5, along.x * 16), mid.add(0, 1, 0));
        }));
    }

    /** Into the player's own ship, before its hatch with the prize behind it. Whether the way is open. */
    public static boolean hatch(ServerPlayer p) {
        ShipEntity s = mine(p.server).orElse(null);
        if (s == null || Interiors.plotOf(p) == 0 && !Interiors.enter(p, s)) return false;
        p.getAbilities().flying = false;
        p.onUpdateAbilities();
        Interiors.toHatchForTests(p, Interiors.plotOf(p));
        Doorways.forTestsRested(p);
        Doorways.forTestsTick(p.server);
        ShipDoor.Frame door = Doorways.forTestsDoor(p).orElse(null);
        if (door == null) return false;
        double[] in = door.at(-1.6, 0, 0), out = door.at(2, 0, 0);
        look(p, p.serverLevel(), new Vec3(in[0], in[1], in[2]), new Vec3(out[0], out[1] + p.getEyeHeight(), out[2]));
        return true;
    }

    /** Whether the player is in the prize's rooms. */
    public static boolean across(ServerPlayer p) {
        return Interiors.plotOf(p) != 0 && prize(p.server).map(Boarding::forTestsPlot).filter(n -> n == Interiors.plotOf(p)).isPresent();
    }

    public static void cross(ServerPlayer p) {
        if (Interiors.plotOf(p) == 0) mine(p.server).ifPresent(s -> Interiors.enter(p, s));
        if (!across(p)) Boarding.forTestsThroughHatch(p, Interiors.plotOf(p));
    }

    /** Stands the player where they see one of the crew best: some blocks off with nothing between. Whether there is such a place. */
    public static boolean crew(ServerPlayer p) {
        int plot = Interiors.plotOf(p);
        ServerLevel level = p.serverLevel();
        List<BlockPos> free = Interiors.forTestsFree(p.server, plot).stream().filter(at -> level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir() && !level.getBlockState(at.below()).isAir()).toList();
        View best = null;
        double far = 0;
        for (CreatureEntity c : PrizeCrew.forTestsCrew(plot, null)) for (BlockPos at : free) {
            Vec3 feet = Vec3.atBottomCenterOf(at), eye = feet.add(0, p.getEyeHeight(), 0), to = c.getBoundingBox().getCenter();
            double d = feet.distanceTo(c.position());
            if (Math.abs(feet.y - c.getY()) > 1 || d < 2 || d > 6 || d <= far
                    || level.clip(new ClipContext(eye, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) continue;
            best = new View(feet, to);
            far = d;
        }
        if (best != null) look(p, level, best.from, best.to);
        return best != null;
    }

    /** The captain is beaten on its bridge: the ship is won some seconds later. */
    public static void win(ServerPlayer p) {
        int plot = Interiors.plotOf(p);
        if (!across(p)) return;
        CreatureEntity captain = PrizeCrew.forTestsCrew(plot, CrewPlan.Job.CAPTAIN).getFirst();
        BlockPos helm = PrizeCrew.forTestsPlace(plot, PrizeCrew.forTestsPlan(plot).helm());
        p.teleportTo(helm.getX() + 1.5, helm.getY(), helm.getZ() - 0.5);
        for (float blow : new float[]{40, 5000}) {
            captain.invulnerableTime = 0;
            captain.hurt(p.damageSources().playerAttack(p), blow);
        }
    }

    /** What the prize has become, once it is won. */
    public static Optional<HulkEntity> hulk(ServerPlayer p) {
        if (cast == null || prize == null) return Optional.empty();
        List<HulkEntity> all = Deep.level(p.server).getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(HulkEntity.class), h -> true).stream().map(h -> (HulkEntity) h).toList();
        return all.stream().filter(h -> hulkAt == null || h.position().distanceTo(hulkAt) < 32).findFirst();
    }

    @Nullable private static Vec3 hulkAt;

    /** Remembers where the prize lies, for when it is a hulk. */
    public static void mark(MinecraftServer server) {
        hulkAt = prize(server).map(Entity::position).orElse(hulkAt);
    }

    /** On foot beside the hulk, near enough to use it. */
    public static void beside(ServerPlayer p) {
        hulk(p).ifPresent(h -> {
            AABB b = h.getBoundingBox();
            fly(p, new Vec3(h.getX(), h.getY(), b.maxZ + 1.5), b.getCenter());
        });
    }

    /** Uses the hulk for the player. */
    public static void ask(ServerPlayer p) {
        hulk(p).ifPresent(h -> h.interact(p, net.minecraft.world.InteractionHand.MAIN_HAND));
    }
}
