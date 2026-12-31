package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.money.Money;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.civ.ClaimNodes;
import dev.primordia.core.civ.SpiceRoot;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.WellspringRules;
import dev.primordia.core.civ.WellspringTuning;
import dev.primordia.core.civ.Wellsprings.Site;
import dev.primordia.core.civ.Wellsprings.State;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.civ.vehicle.CrewOrders;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.WellspringWorld;
import dev.primordia.neoforge.civ.rival.WellspringWorld.Data.Load;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

import java.util.Optional;
import java.util.UUID;

/**
 * Vehicles fetching what a town's wellsprings give ({@link WellspringRules}). One that stands by the wellspring's Claim Post with
 * a member or a crew aboard loads from the store; back in town it unloads by itself, less what was lost on the way. A tap rig
 * carries a full load and its crew goes back and forth alone ({@link Errands}); any other vehicle carries a little.
 */
public final class WellspringHaul {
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

    /** Whether a crew with nothing worth taking home would find more at the wellspring's other store than here. */
    static boolean swaps(MinecraftServer server, VehicleEntity v, Spot s) {
        return s.store() <= 0 && s.elsewhere() >= WellspringTuning.now().loadLeast() && !leaves(server, v, s);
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
        if (has != null) ride(level, v, t);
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
            d.putLoad(v.getUUID(), new Load(s.kind().good, ++n, has == null || s.id().equals(has.from()) ? s.id() : null));
            level.playSound(null, v.blockPosition(), PrimordiaSounds.CREW_ORDER.get(), SoundSource.NEUTRAL, 0.3f, 0.7f);
        }
        String good = s.kind().good.name().toLowerCase();
        for (var e : v.getPassengers())
            if (e instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NEWS, n >= most ? "civ.wellsprings.loaded" : spot.store() <= 0 ? spot.cave() ? "civ.wellsprings.cave_dry" : "civ.wellsprings.dry" : "civ.wellsprings.loading", n, most, good);
    }

    /** A loaded vehicle's way home so far, in seconds on the move with a member aboard, and how many of them were on rails. */
    record Ride(UUID from, int samples, int rail) {}

    private static boolean member(VehicleEntity v) {
        return v.crew().anyMatch(e -> e instanceof ServerPlayer p && !p.isSpectator() && Vehicles.mayUse(p, v));
    }

    /** Counts a second of the ride of a load from its wellspring: one starts there, and only a member's counts. */
    private static void ride(ServerLevel level, VehicleEntity v, Town t) {
        Load has = WellspringWorld.Data.get(level.getServer()).load(v.getUUID()).orElse(null);
        if (has == null || has.from() == null || !member(v)) {
            if (v.wentLately() >= 0.5) v.ride = null; // part of the way with no member aboard is no ride
            return;
        }
        if (at(level, v).filter(s -> s.site().id().equals(has.from())).isPresent()) {
            v.ride = new Ride(has.from(), 0, 0);
            return;
        }
        if (v.ride == null || !v.ride.from().equals(has.from()) || v.wentLately() < 0.5) return;
        v.ride = new Ride(has.from(), v.ride.samples() + 1, v.ride.rail() + (v.railed() ? 1 : 0));
    }

    /** For tests: a second of a vehicle that went this far in it. */
    public static void forTestsStep(ServerLevel level, VehicleEntity v, double went) {
        v.wentLately = went;
        step(level, v);
    }

    /** For tests: unloads it at home. */
    public static int forTestsUnload(ServerLevel level, VehicleEntity v, Town t) {
        return unload(level, v, t);
    }

    /** Whether loads from this wellspring come home by rail: a member has shown the way, not long ago. */
    static boolean railway(MinecraftServer server, @javax.annotation.Nullable Town t, @javax.annotation.Nullable Site s) {
        return s != null && t != null && s.state() == State.TOWN && t.id().equals(s.who()) && WellspringRules.railway(s.ridden(), TownSavedData.get(server).onlineDays(t.id()));
    }

    /** A load is home: if nearly all of the way was on rails, its wellspring has a railway from now on. */
    private static void rode(ServerLevel level, VehicleEntity v, Town t) {
        MinecraftServer server = level.getServer();
        Ride r = v.ride;
        v.ride = null;
        if (r == null || !member(v) || TradeRoute.graded(r.samples(), 0, r.rail()).filter(g -> g == TradeRoute.Grade.RAIL).isEmpty()) return;
        WellspringWorld.Data d = WellspringWorld.Data.get(server);
        Site s = d.get(r.from()).orElse(null);
        if (s == null || s.state() != State.TOWN || !t.id().equals(s.who())) return;
        boolean fresh = !railway(server, t, s);
        d.put(s.withRidden((int) TownSavedData.get(server).onlineDays(t.id()) + 1));
        if (!fresh) return;
        WellspringTuning w = WellspringTuning.now();
        for (var id : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) Notify.news(p, Notify.Tone.NEWS, "civ.wellsprings.railway", s.kind().displayName.toLowerCase(), Math.round(Math.min(w.railLoss(), w.loss()) * 100), Math.round(w.loss() * 100), w.railDays());
        }
    }

    private static boolean home(ServerLevel level, VehicleEntity v, Town t) {
        String dim = level.dimension().location().toString();
        // A rail car unloads at the end of its line, in any city the town holds.
        if (v.railCar() && at(level, v).isEmpty()) for (UUID id : RivalCityData.get(level.getServer()).atlas(t.id())) {
            var c = RivalCityData.get(level.getServer()).get(id).orElse(null);
            if (c != null && c.dim().equals(dim) && Math.hypot(v.getX() - c.x(), v.getZ() - c.z()) <= HOME
                    && RivalCities.holder(level.getServer(), id).filter(t.id()::equals).isPresent()) return true;
        }
        if (!t.hall().dim().equals(dim)) return false;
        if (Math.hypot(v.getX() - t.hall().x(), v.getZ() - t.hall().z()) <= HOME + TownWall.beyond(Towns.size(level.getServer(), t))) return true;
        return KnockOuts.home(level.getServer(), v).filter(h -> h.dimension().equals(level.dimension()) && Math.hypot(v.getX() - h.pos().getX(), v.getZ() - h.pos().getZ()) <= HOME).isPresent();
    }

    /** What is aboard goes into the town's stores, less what was lost on the way. Returns what came in. */
    static int unload(ServerLevel level, VehicleEntity v, Town t) {
        MinecraftServer server = level.getServer();
        WellspringWorld.Data d = WellspringWorld.Data.get(server);
        Load l = d.load(v.getUUID()).orElse(null);
        if (l == null) return 0;
        d.putLoad(v.getUUID(), null);
        rode(level, v, t);
        int n = WellspringRules.delivered(l.n(), l.from() != null && railway(server, t, d.get(l.from()).orElse(null)));
        WellspringWorld.pay(server, t, l.good(), n);
        int money = dev.primordia.core.civ.TownIncome.goods(n);
        Money.earnFund(server, t.id(), money, MoneyRules.WELLSPRING);
        for (var id : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null && p.level() == level && p.distanceToSqr(v) <= 48 * 48) {
                Notify.bar(p, Notify.Tone.NEWS, "civ.wellsprings.unloaded", v.design().name(), n, l.good().name().toLowerCase(), l.n() - n, Money.text(money));
                dev.primordia.neoforge.civ.CivLessons.brought(p, money);
            }
        }
        return n;
    }

    // ---- by hand ----------------------------------------------------------------------------------------------------

    /**
     * What a member carries home on foot, before they have a vehicle. Ours, not Spore's (ruling 23 of the civilization rules): one armful,
     * the least a harvester sets out with, out of the same store and paid by the same sums as a vehicle's load.
     *
     * @param still where they stood a second ago, and {@code seconds} for how long
     */
    record Armful(@javax.annotation.Nullable Load load, net.minecraft.world.phys.Vec3 still, int seconds) {}

    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<UUID, Armful>> armfuls = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new java.util.HashMap<>()); // memory-only: an armful of goods, lost with a restart

    /** Whether a player has some of a wellspring's goods in their arms. */
    public static boolean carries(ServerPlayer p) {
        Armful a = armfuls.get().get(p.getUUID());
        return a != null && a.load() != null;
    }

    /** A member's second on foot: they load where they stand still by the town's wellspring, and unload at the Hall. Public for tests. */
    public static void onFoot(ServerPlayer p) {
        Armful was = armfuls.get().get(p.getUUID());
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        if (!p.isAlive() || p.isSpectator() || t == null || !WellspringWorld.stores()) {
            if (was != null) armfuls.get().remove(p.getUUID());
            return;
        }
        ServerLevel level = p.serverLevel();
        Load has = was == null ? null : was.load();
        if (has != null && t.hall().dim().equals(level.dimension().location().toString())
                && Math.hypot(p.getX() - t.hall().x(), p.getZ() - t.hall().z()) <= HOME + TownWall.beyond(Towns.size(p.server, t))) {
            armfuls.get().remove(p.getUUID());
            home(p, t, has);
            return;
        }
        Spot spot = p.getVehicle() == null ? by(level, t, p.position()).orElse(null) : null;
        if (spot == null || has != null && (has.good() != spot.site().kind().good || !spot.site().id().equals(has.from()))) {
            if (has == null) armfuls.get().remove(p.getUUID());
            else armfuls.get().put(p.getUUID(), new Armful(has, p.position(), 0));
            return;
        }
        int seconds = was != null && was.still().distanceToSqr(p.position()) < 0.04 ? was.seconds() + 1 : 0, n = has == null ? 0 : has.n(), most = WellspringTuning.now().loadLeast();
        if (n < most && spot.store() > 0 && seconds >= WellspringTuning.now().loadSeconds()) {
            WellspringWorld.Data.get(p.server).put(spot.less());
            has = new Load(spot.site().kind().good, ++n, spot.site().id());
            seconds = 0;
            level.playSound(null, p.blockPosition(), PrimordiaSounds.CREW_ORDER.get(), SoundSource.NEUTRAL, 0.3f, 0.7f);
        }
        armfuls.get().put(p.getUUID(), new Armful(has, p.position(), seconds));
        String good = spot.site().kind().good.name().toLowerCase();
        var prompt = dev.primordia.core.journal.InstinctPrompts.Prompt.ARMFUL;
        if (n > 0) dev.primordia.neoforge.progress.Prompts.done(p, prompt);
        else if (spot.store() > 0) dev.primordia.neoforge.progress.Prompts.show(p, prompt);
        if (n >= most) Notify.bar(p, Notify.Tone.NEWS, "civ.wellsprings.armful", n, good);
        else if (seconds > 0 || n > 0) Notify.bar(p, Notify.Tone.NEWS, spot.store() <= 0 ? "civ.wellsprings.dry" : "civ.wellsprings.loading", n, most, good);
    }

    /** The town's wellspring that somebody on foot stands by: in its cave where all of it lies there, else by its Claim Post. */
    private static Optional<Spot> by(ServerLevel level, Town t, net.minecraft.world.phys.Vec3 at) {
        String dim = level.dimension().location().toString();
        for (Site s : WellspringWorld.Data.get(level.getServer()).all()) {
            if (s.state() != State.TOWN || !t.id().equals(s.who()) || !s.dim().equals(dim) || Math.hypot(s.x() - at.x, s.z() - at.z) > 48) continue;
            SpiceRoot r = s.root();
            if (r.open() && Math.hypot(s.x() + 0.5 - at.x, s.z() + 0.5 - at.z) <= SpiceRoot.LOAD_RANGE && at.y >= r.y() - 1 && at.y <= r.y() + SpiceRoot.TALL) return Optional.of(new Spot(s, true));
            if (s.fromCave()) continue;
            for (ClaimNodes.Post p : TownSavedData.get(level.getServer()).posts(t.id()))
                if (p.id().equals(s.post()) && at.distanceToSqr(p.x() + 0.5, p.y(), p.z() + 0.5) <= ClaimNodes.RIG_RANGE * ClaimNodes.RIG_RANGE) return Optional.of(new Spot(s, false));
        }
        return Optional.empty();
    }

    private static void home(ServerPlayer p, Town t, Load l) {
        WellspringWorld.Data d = WellspringWorld.Data.get(p.server);
        int n = WellspringRules.delivered(l.n(), railway(p.server, t, d.get(l.from()).orElse(null))), money = dev.primordia.core.civ.TownIncome.goods(n);
        WellspringWorld.pay(p.server, t, l.good(), n);
        Money.earnFund(p.server, t.id(), money, MoneyRules.WELLSPRING);
        Notify.bar(p, Notify.Tone.NEWS, "civ.wellsprings.unloaded", p.getGameProfile().getName(), n, l.good().name().toLowerCase(), l.n() - n, Money.text(money));
        dev.primordia.neoforge.civ.CivLessons.brought(p, money);
    }
}
