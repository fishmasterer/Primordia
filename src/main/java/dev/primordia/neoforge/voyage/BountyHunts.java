package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.fight.Bounties;
import dev.primordia.core.voyage.fight.ShipKind;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.SharedTestWorld;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Voids.CorsairEntity;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Bounties on named Corsair flagships ({@link Bounties}): empires' jobs, offered once a town has lit the Kiln, and the party that waits at the star. */
public final class BountyHunts {
    private BountyHunts() {}

    /** Seconds nobody of the town may be near before the party goes. It is there again, whole, for whoever comes back. */
    private static final int GONE = 15;
    private static final double FAR = 220;
    private static final String DONE = "bounty_done";

    private static final class Party {
        final int star;
        final List<CorsairEntity> ships = new ArrayList<>();
        long seen;

        Party(int star) { this.star = star; }
    }

    private static final ServerScoped<Map<UUID, Party>> parties = ServerScoped.of(HashMap::new); // memory-only: a party that is gone comes again, whole

    static void register() {
        Jobs.source(BountyHunts::now);
        WorldClock.every(20, server -> { if (!SharedTestWorld.is(server)) second(server); });
    }

    private static boolean open(MinecraftServer server, UUID town, int star) {
        return EmpireRealms.Data.get(server).boards.entrySet().stream().filter(b -> b.getKey().startsWith(town.toString()))
                .anyMatch(b -> b.getValue().open.stream().anyMatch(j -> j.kind() == EmpireJob.Kind.BOUNTY && j.done() < j.need() && (star < 0 || j.target().equals(String.valueOf(star)))));
    }

    /** What an empire would pay for now: a flagship at a star the town has charted and nobody holds. */
    private static List<EmpireJob> now(MinecraftServer server, UUID town, String empire) {
        if (!Kiln.passes(server, town) || open(server, town, -1)) return List.of();
        long day = WorldClock.day(server);
        if (EmpireRealms.Data.get(server).marks.getOrDefault(Talks.mark(DONE, town, ""), -1L) >= day) return List.of();
        var realm = EmpireRealms.realms(server).get(empire);
        if (realm == null) return List.of();
        Galaxy g = Galaxies.galaxy(server);
        Star home = g.star(realm.home()).orElseThrow();
        List<Star> stars = Galaxies.Data.get(server).charted(town).stream().flatMap(a -> g.star(a).stream())
                .filter(s -> s.role() == Star.Role.NONE && !g.gloam(s) && !EmpireRealms.land(server).containsKey(s.address()))
                .sorted(Comparator.<Star>comparingDouble(home::distance).thenComparingInt(Star::address)).toList();
        if (stars.isEmpty()) return List.of();
        Star at = stars.get(Bounties.pick(stars.size(), day, town.hashCode(), empire.hashCode()));
        return List.of(new EmpireJob(EmpireJob.Kind.BOUNTY, String.valueOf(at.address()), 1, Bounties.PAY, Bounties.STANDING));
    }

    /** Whose flagship waits at a star. */
    static String captain(MinecraftServer server, int star) {
        return Bounties.captain(star, server.overworld().getSeed());
    }

    /** Once a second for each player: a pilot at the star of their town's bounty meets it. */
    static void second(ServerPlayer p) {
        if (p.isSpectator() || !p.isAlive() || !Deep.is(p.level())) return;
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        Star at = town == null ? null : Deep.systemOf(p.level(), p.position()).orElse(null);
        if (at == null) return;
        Party party = parties.get().get(town);
        long now = p.server.getTickCount() / 20;
        if (party != null) {
            if (party.star == at.address() && !party.ships.isEmpty() && party.ships.get(0).distanceTo(p) <= FAR) party.seen = now;
            return;
        }
        if (p.gameMode.isCreative() || p.server.getWorldData().getDifficulty() == Difficulty.PEACEFUL || !(p.getVehicle() instanceof ShipEntity ship) || ship.getControllingPassenger() != p || ship.crippled()) return;
        if (!open(p.server, town, at.address())) return;
        party = new Party(at.address());
        party.seen = now;
        ServerLevel level = p.serverLevel();
        var r = Voids.random(level);
        double first = r.nextDouble() * Math.PI * 2;
        String captain = captain(p.server, at.address());
        for (int i = 0; i < Bounties.PARTY.size(); i++) {
            ShipKind kind = Bounties.PARTY.get(i);
            CorsairEntity c = Voids.CORSAIR.get().create(level);
            if (c == null) return;
            double a = first + 0.45 * i; // side by side, on one side of the pilot
            c.moveTo(p.getX() + Math.cos(a) * 60, p.getY() + 10, p.getZ() + Math.sin(a) * 60, 0, 0);
            c.prey = p.getUUID();
            c.step = Voids.strength(level, p.position(), null);
            c.fly(false, kind, r);
            if (kind == ShipKind.FLAGSHIP) c.setCustomName(Notify.text("voyage.bounty.ship", captain));
            level.addFreshEntity(c);
            party.ships.add(c);
        }
        parties.get().put(town, party);
        for (ServerPlayer o : level.players()) if (o.distanceTo(p) <= FAR && Voyage.town(o).filter(t -> t.id().equals(town)).isPresent())
            Notify.title(o, Notify.text("voyage.bounty.title", captain), Notify.text("voyage.bounty.sub"));
    }

    /** Once a second for the server: parties that are beaten, and those nobody is near. */
    static void second(MinecraftServer server) {
        long now = server.getTickCount() / 20;
        for (var e : List.copyOf(parties.get().entrySet())) {
            Party party = e.getValue();
            CorsairEntity flagship = party.ships.get(0);
            boolean left = flagship.isRemoved() && flagship.getRemovalReason() != null && !flagship.getRemovalReason().shouldDestroy(); // with its chunk
            if (!left && (flagship.isRemoved() || !flagship.isAlive() || flagship.leaving())) {
                parties.get().remove(e.getKey());
                beaten(server, e.getKey(), party.star);
            } else if (left || now - party.seen > GONE && !flagship.adrift() && !flagship.boarded()) {
                parties.get().remove(e.getKey());
                for (CorsairEntity c : party.ships) if (!c.isRemoved() && !c.adrift() && !c.boarded()) c.discard();
            }
        }
    }

    /** It was shot down, taken, or let go for what it had: whoever asked for it pays when the job is handed in. */
    private static void beaten(MinecraftServer server, UUID town, int star) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.marks.put(Talks.mark(DONE, town, ""), WorldClock.day(server));
        d.boards.forEach((k, b) -> {
            if (k.startsWith(town.toString())) b.open.replaceAll(j -> j.kind() == EmpireJob.Kind.BOUNTY && j.target().equals(String.valueOf(star)) ? j.counted(1) : j);
        });
        d.setDirty();
        Empires.tell(server, town, Notify.Tone.NEWS, "voyage.bounty.beaten", captain(server, star));
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static List<EmpireJob> forTestsNow(MinecraftServer server, UUID town, String empire) { return now(server, town, empire); }

    public static List<CorsairEntity> forTestsParty(UUID town) { return Optional.ofNullable(parties.get().get(town)).map(x -> List.copyOf(x.ships)).orElse(List.of()); }

    public static void forTestsSecond(ServerPlayer p) {
        second(p.server);
        second(p);
    }

    public static void forTestsLit(MinecraftServer server, UUID town, boolean lit) {
        var all = Voyage.Data.get(server).kiln.lit;
        if (lit) all.add(town);
        else all.remove(town);
    }

    public static void forTestsClear(MinecraftServer server, UUID town) {
        Party party = parties.get().remove(town);
        if (party != null) party.ships.forEach(net.minecraft.world.entity.Entity::discard);
        EmpireRealms.Data.get(server).marks.remove(Talks.mark(DONE, town, ""));
    }
}
