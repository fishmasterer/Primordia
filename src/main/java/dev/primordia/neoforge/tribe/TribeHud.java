package dev.primordia.neoforge.tribe;

import dev.primordia.core.claim.Claimant;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.TribeHudPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server side of the tribe HUD strip: every second, the tribe the player leads (or, failing that, the nearest tribe they
 * live in) and its nearest members within {@link #RANGE} blocks. Sent only when it changes.
 */
public final class TribeHud {
    private TribeHud() {}

    /** The strip shows while the player is this close to a member or the Totem. */
    static final int RANGE = 48;
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, TribeHudPayload>> last = dev.primordia.neoforge.util.ServerScoped.of(() -> new ConcurrentHashMap<>()); // memory-only: the last HUD sent

    public static void register() {
        WorldClock.everyPlayer(20, TribeHud::sync);
    }

    static void sync(ServerPlayer p) {
        TribeHudPayload now = build(p);
        if (now.equals(last.get().get(p.getUUID()))) return;
        last.get().put(p.getUUID(), now);
        if (p.connection.hasChannel(now)) PacketDistributor.sendToPlayer(p, now);
    }

    public static TribeHudPayload build(ServerPlayer p) {
        return strip(p).with(ChiefPowers.view(p));
    }

    private static TribeHudPayload strip(ServerPlayer p) {
        Optional<Tribe> tribe = Tribes.ledBy(p);
        if (tribe.isEmpty()) tribe = nearestLivedIn(p);
        if (tribe.isEmpty() || !(p.level() instanceof ServerLevel level) || !level.dimension().location().toString().equals(tribe.get().totem().dim()))
            return TribeHudPayload.NONE;
        Tribe t = tribe.get();
        List<CreatureEntity> near = new ArrayList<>();
        for (TribeMember m : t.members())
            if (level.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive() && c.distanceToSqr(p) <= (double) RANGE * RANGE) near.add(c);
        boolean atTotem = p.blockPosition().distSqr(Tribes.totemPos(t)) <= (double) RANGE * RANGE;
        boolean town = dev.primordia.neoforge.civ.TownSavedData.get(p.server).get(t.id()).isPresent();
        boolean onTownLand = town && dev.primordia.neoforge.claim.Claims.ownerAt(p.server, level.dimension(), p.blockPosition())
                .filter(new Claimant(Claimant.SETTLEMENT, t.id())::equals).isPresent();
        if (near.isEmpty() && !atTotem && !onTownLand) return TribeHudPayload.NONE;
        near.sort(Comparator.comparingDouble(c -> c.distanceToSqr(p)));
        List<TribeHudPayload.Member> strip = new ArrayList<>();
        for (CreatureEntity c : near.subList(0, Math.min(TribeHudPayload.STRIP, near.size())))
            strip.add(new TribeHudPayload.Member(c.getId(), t.find(c.getUUID()).map(TribeMember::kin).orElse(true),
                    Math.round(c.getHealth()), Math.round(c.getMaxHealth()), c.isDowned()));
        var raid = RivalRaids.view(p.server, t.id());
        String raidLine = !raid.incoming() ? "" : "Raid! The " + raid.rival() + " come from the " + compass(raid.bearing())
                + (raid.secondsLeft() > 0 ? " in " + raid.secondsLeft() + "s" : "");
        return new TribeHudPayload(true, t.name(), t.population(), t.cap(Tribes.maxMembers(p.server, t.id())), t.food(), Tribes.foodCap(p.server, t), t.starving(), strip,
                TribeRoles.order(p.server, t.id()).id(), raidLine, town ? goods(p, t) : List.of(), TribeHudPayload.Powers.NONE);
    }

    /** A town's materials and money with today's Town Chest intake (food is already in the header). */
    static List<TribeHudPayload.Good> goods(ServerPlayer p, Tribe t) {
        List<TribeHudPayload.Good> out = new ArrayList<>();
        for (var g : dev.primordia.neoforge.civ.Towns.goods(p.server, t.id()))
            if (!g.id().equals(dev.primordia.core.sim.Resource.FOOD.id())) out.add(new TribeHudPayload.Good(g.id(), g.amount(), g.today(), g.cap()));
        return out;
    }

    /** The nearest tribe whose Totem is within range and that the player may live in (a teammate's). */
    static Optional<Tribe> nearestLivedIn(ServerPlayer p) {
        Tribe best = null;
        double bestD = (double) RANGE * RANGE;
        for (Tribe t : TribeSavedData.get(p.server).all()) {
            if (!t.totem().dim().equals(p.level().dimension().location().toString())) continue;
            double d = p.blockPosition().distSqr(Tribes.totemPos(t));
            if (d <= bestD && Tribes.friendly(p.server, p.getUUID(), new Claimant(Claimant.SETTLEMENT, t.id()))) {
                best = t;
                bestD = d;
            }
        }
        return Optional.ofNullable(best);
    }

    /** "north", "south-east" and so on from a bearing in degrees clockwise from north. */
    static String compass(float bearing) {
        String[] dirs = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
        return dirs[Math.round(((bearing % 360) + 360) % 360 / 45f) % 8];
    }
}
