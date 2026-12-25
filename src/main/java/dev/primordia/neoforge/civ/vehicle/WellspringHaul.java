package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.money.Money;
import dev.primordia.core.civ.ClaimNodes;
import dev.primordia.core.civ.SpiceRoot;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.WellspringRules;
import dev.primordia.core.civ.WellspringTuning;
import dev.primordia.core.civ.Wellsprings.Site;
import dev.primordia.core.civ.Wellsprings.State;
import dev.primordia.core.civ.vehicle.CrewOrders;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.WellspringWorld;
import dev.primordia.neoforge.civ.rival.WellspringWorld.Data.Load;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

import java.util.Optional;

/**
 * Vehicles fetching what a town's wellsprings give ({@link WellspringRules}). One that stands by the wellspring's Claim Post with
 * a member or a crew aboard loads from the store; back in town it unloads by itself, less what was lost on the way. A tap rig
 * carries a full load and its crew goes back and forth alone ({@link Errands}); any other vehicle carries a little.
 */
final class WellspringHaul {
    private WellspringHaul() {}

    /** A vehicle this near its town's Hall, or the Workshop it was built at, is home. */
    static final double HOME = 40;

    static boolean harvester(VehicleEntity v) {
        return Errands.purpose(v) == FrameStats.Purpose.HARVESTER;
    }

    static int most(VehicleEntity v) {
        return WellspringRules.most(harvester(v));
    }

    /** Where a vehicle loads: at a wellspring's post, or in the cave under it, which has a store of its own. */
    record Spot(Site site, boolean cave) {
        int store() {
            return cave ? site.root().store() : site.store();
        }

        /** What there is at the other of the two, where crews can get to it. */
        int elsewhere() {
            return cave ? site.store() : site.root().parked() ? site.root().store() : 0;
        }

        Site less() {
            return cave ? site.withRoot(site.root().withStore(store() - 1)) : site.withStore(store() - 1);
        }
    }

    /** Whether a crew at a wellspring takes what it has home: as much as it can get, or something else that has to be unloaded first. */
    static boolean leaves(MinecraftServer server, VehicleEntity v, Spot s) {
        Load has = WellspringWorld.Data.get(server).load(v.getUUID()).orElse(null);
        return has != null && (has.good() != s.site().kind().good || WellspringRules.leaves(has.n(), most(v), s.store()));
    }

    /** Whether a crew with nothing aboard would find more at the wellspring's other store than here. */
    static boolean swaps(MinecraftServer server, VehicleEntity v, Spot s) {
        return s.store() <= 0 && s.elsewhere() >= WellspringTuning.now().loadLeast() && WellspringWorld.Data.get(server).load(v.getUUID()).isEmpty();
    }

    /** Whether a crew sent to work this wellspring goes down to its cave: somebody has shown the way, and there is more there. */
    static boolean deep(Site s) {
        return s.root().open() && s.root().parked() && s.root().store() > s.store();
    }

    /** The town's wellspring that a vehicle stands by, near enough its post to load, or in its cave. */
    static Optional<Spot> at(ServerLevel level, VehicleEntity v) {
        if (v.town() == null || !WellspringWorld.stores()) return Optional.empty();
        MinecraftServer server = level.getServer();
        String dim = level.dimension().location().toString();
        for (Site s : WellspringWorld.Data.get(server).all()) {
            if (s.state() != State.TOWN || !v.town().equals(s.who()) || !s.dim().equals(dim) || s.distanceTo(v.getBlockX(), v.getBlockZ()) > 48) continue;
            for (ClaimNodes.Post p : TownSavedData.get(server).posts(v.town()))
                if (p.id().equals(s.post()) && (near(v, p) || inCave(v, s))) return Optional.of(new Spot(s, !near(v, p)));
        }
        return Optional.empty();
    }

    static boolean near(VehicleEntity v, ClaimNodes.Post p) {
        return v.distanceToSqr(p.x() + 0.5, p.y(), p.z() + 0.5) <= ClaimNodes.RIG_RANGE * ClaimNodes.RIG_RANGE;
    }

    static boolean inCave(VehicleEntity v, Site s) {
        SpiceRoot r = s.root();
        return r.open() && s.distanceTo(v.getBlockX(), v.getBlockZ()) <= SpiceRoot.LOAD_RANGE && v.getY() >= r.y() - 1 && v.getY() <= r.y() + SpiceRoot.TALL;
    }

    private static boolean staffed(VehicleEntity v) {
        return v.crew().anyMatch(e -> e instanceof ServerPlayer p && !p.isSpectator() && Vehicles.mayUse(p, v))
                || (v.crewMode() == CrewOrders.Mode.WORK || v.trip() != null && v.trip().there) && v.crew().findAny().isPresent();
    }

    /** A vehicle's second: it loads, or unloads at home. */
    static void step(ServerLevel level, VehicleEntity v) {
        if (v.town() == null || v.refitting() || v.aloft() || !WellspringWorld.stores()) return;
        MinecraftServer server = level.getServer();
        WellspringWorld.Data d = WellspringWorld.Data.get(server);
        Load has = d.load(v.getUUID()).orElse(null);
        Town t = TownSavedData.get(server).get(v.town()).orElse(null);
        if (t == null) return;
        if (has != null && home(level, v, t)) {
            unload(level, v, t);
            return;
        }
        if (v.getDeltaMovement().horizontalDistanceSqr() > 0.0025 || !staffed(v)) return;
        Spot spot = at(level, v).orElse(null);
        if (spot == null || !Preaching.anyoneOn(server, t)) return;
        Site s = spot.site();
        // Where a member stops in the cave is where the town's crews go from then on.
        if (spot.cave() && v.crew().anyMatch(e -> e instanceof ServerPlayer) && !(s.root().parked() && v.position().distanceToSqr(s.root().parkX(), s.root().parkY(), s.root().parkZ()) < 1)) {
            s = s.withRoot(s.root().found().parkedAt(v.getX(), v.getY(), v.getZ()));
            d.put(s);
            spot = new Spot(s, true);
        }
        int n = has == null ? 0 : has.n(), most = most(v);
        if (has != null && has.good() != s.kind().good) return;
        if (n < most && spot.store() > 0 && (level.getGameTime() / 20 + v.getId()) % WellspringTuning.now().loadSeconds() == 0) {
            d.put(spot.less());
            d.putLoad(v.getUUID(), new Load(s.kind().good, ++n));
            level.playSound(null, v.blockPosition(), PrimordiaSounds.CREW_ORDER.get(), SoundSource.NEUTRAL, 0.3f, 0.7f);
        }
        String good = s.kind().good.name().toLowerCase();
        for (var e : v.getPassengers())
            if (e instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NEWS, n >= most ? "civ.wellsprings.loaded" : spot.store() <= 0 ? spot.cave() ? "civ.wellsprings.cave_dry" : "civ.wellsprings.dry" : "civ.wellsprings.loading", n, most, good);
    }

    private static boolean home(ServerLevel level, VehicleEntity v, Town t) {
        if (!t.hall().dim().equals(level.dimension().location().toString())) return false;
        if (Math.hypot(v.getX() - t.hall().x(), v.getZ() - t.hall().z()) <= HOME) return true;
        return KnockOuts.home(level.getServer(), v).filter(h -> h.dimension().equals(level.dimension()) && Math.hypot(v.getX() - h.pos().getX(), v.getZ() - h.pos().getZ()) <= HOME).isPresent();
    }

    /** What is aboard goes into the town's stores, less what was lost on the way. Returns what came in. */
    static int unload(ServerLevel level, VehicleEntity v, Town t) {
        MinecraftServer server = level.getServer();
        WellspringWorld.Data d = WellspringWorld.Data.get(server);
        Load l = d.load(v.getUUID()).orElse(null);
        if (l == null) return 0;
        d.putLoad(v.getUUID(), null);
        int n = WellspringRules.delivered(l.n());
        WellspringWorld.pay(server, t, l.good(), n);
        int money = dev.primordia.core.civ.TownIncome.goods(n);
        Money.earnFund(server, t.id(), money, MoneyRules.WELLSPRING);
        for (var id : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null && p.level() == level && p.distanceToSqr(v) <= 48 * 48) Notify.bar(p, Notify.Tone.NEWS, "civ.wellsprings.unloaded", v.design().name(), n, l.good().name().toLowerCase(), l.n() - n, Money.text(money));
        }
        return n;
    }
}
