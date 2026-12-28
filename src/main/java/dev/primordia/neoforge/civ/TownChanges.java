package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.BuildingLevels;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.OwnPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Changing what stands in a town from its planner: moving, turning, raising and taking down a building without walking to it
 * with a Town Blueprint. The prices are the blueprint's own: a move and a turn are free, and what is taken down pays back
 * what the Hall gives for a packed one. Everything is checked before a block is touched, so a building is never lost to a
 * plot that won't take it. Each method returns what to tell the player.
 */
public final class TownChanges {
    private TownChanges() {}

    /** The building on a plot of a town. */
    static Optional<TownBuilding.Placed> on(ServerPlayer p, Town t, CityPlan.Plot plot) {
        return TownSavedData.get(p.server).buildings(t.id()).stream().filter(b -> b.plots().contains(plot)).findFirst();
    }

    /** Where a building on a plot stands: on the ground itself, under any plants and trees, or as high as the citizens will level it. Empty when the land there is too far up or down. */
    static Optional<BlockPos> ground(ServerLevel level, Town t, CityPlan.Plot plot) {
        int x = t.hall().x() + plot.minX() + CityPlan.PLOT / 2, z = t.hall().z() + plot.minZ() + CityPlan.PLOT / 2;
        return TownStreetLayer.survey(level, x, z, t.hall().y()).map(col -> new BlockPos(x, TownGroundLayer.floor(level.getServer(), level, t, plot, col.top() + 1), z));
    }

    /** Moves a finished building to a free plot. It keeps its level, and its own shape if somebody built it by hand. */
    public static Component move(ServerPlayer p, Town t, CityPlan.Plot from, CityPlan.Plot to) {
        Optional<TownBuilding.Placed> at = on(p, t, from);
        Optional<Component> no = mayChange(p, t, at);
        if (no.isPresent()) return no.get();
        TownBuilding.Placed b = at.get();
        ServerLevel level = p.serverLevel();
        int rings = Towns.size(p.server, t).rings;
        if (!to.real() || to.ex() >= rings || to.ez() >= rings) return Component.literal(TownBuildings.describe(TownBuilding.Refusal.OUTSIDE_GRID, b.kind()));
        var built = TownSavedData.get(p.server).buildings(t.id());
        if (built.stream().anyMatch(x -> x.plots().contains(to))) return Component.literal(TownBuildings.describe(TownBuilding.Refusal.TAKEN, b.kind()));
        BlockPos hall = Towns.hallOf(t);
        if (!level.hasChunkAt(new BlockPos(hall.getX() + to.minX() + CityPlan.PLOT / 2, hall.getY(), hall.getZ() + to.minZ() + CityPlan.PLOT / 2))) return Notify.text("civ.planner.far");
        WorkOrder was = WorkData.get(p.server).board().get(b.order()).orElseThrow();
        String base = BuildingLevels.baseOf(was.blueprint());
        Optional<BlockPos> ground = ground(level, t, to);
        if (ground.isEmpty()) return Notify.text("civ.planner.blocked");
        int y = ground.get().getY();
        String palette = TownBuildings.palette(p.server, t, level, hall);
        // Its own plots still count as taken: a building moves to another place, it doesn't grow over itself.
        java.util.function.Predicate<CityPlan.Plot> taken = q -> built.stream().anyMatch(x -> x.plots().contains(q));
        Map<String, String> own = OwnPlans.of(p.server, t.id());
        TownBuildings.Site site = TownBuildings.site(hall, to, b.kind(), palette, rings, taken, y, 0, own);
        if (base.startsWith(OwnPlan.PREFIX) && site.ward() == b.ward())
            site = TownBuildings.site(hall, to, b.kind(), palette, rings, taken, y, 0, Map.of(OwnPlan.slot(b.kind(), b.ward()), base));
        boolean tall = TownForms.parse(base).filter(f -> f.kind() == TownBuilding.HOUSE && !f.mayRise()).isPresent();
        String id = tall ? TownForms.parse(site.blueprint()).map(f -> f.raised().id()).orElse(site.blueprint()) : site.blueprint();
        return rebuild(level, t, b, was, site, id).orElseGet(() -> {
            TownWards.handsOff(p.server, t.id(), from);
            return Notify.text("civ.planner.moved", b.kind().displayName);
        });
    }

    /** Turns a finished building a quarter on its own plot. */
    public static Component turn(ServerPlayer p, Town t, CityPlan.Plot plot) {
        Optional<TownBuilding.Placed> at = on(p, t, plot);
        Optional<Component> no = mayChange(p, t, at);
        if (no.isPresent()) return no.get();
        TownBuilding.Placed b = at.get();
        ServerLevel level = p.serverLevel();
        BlockPos hall = Towns.hallOf(t);
        WorkOrder was = WorkData.get(p.server).board().get(b.order()).orElseThrow();
        String base = BuildingLevels.baseOf(was.blueprint());
        Map<String, String> own = base.startsWith(OwnPlan.PREFIX) ? Map.of(OwnPlan.slot(b.kind(), b.ward()), base) : Map.of();
        TownBuildings.Site site = TownBuildings.site(hall, b.plot(), b.kind(), TownBuildings.palette(p.server, t, level, hall), CityPlan.MAX_RINGS,
                q -> !b.plots().contains(q), was.y(), was.turns() - TownBuildings.facing(b.plot(), b.ward()) + 1, own);
        String id = TownForms.parse(base).isPresent() ? base : site.blueprint();
        return rebuild(level, t, b, was, site, id).orElseGet(() -> Notify.text("civ.planner.turned", b.kind().displayName));
    }

    /** Has the citizens raise a finished building again on its own plot at height {@code y}, for nothing, as they level the town. False if it can't be. */
    static boolean relevel(MinecraftServer server, ServerLevel level, Town t, TownBuilding.Placed b, int y) {
        Optional<WorkOrder> o = WorkData.get(server).board().get(b.order());
        if (o.isEmpty()) return false;
        WorkOrder was = o.get();
        // What is kept in its barrels stays where it was put.
        if (Blueprints.get(was.blueprint()).filter(bp -> Building.steps(bp, was.turns()).stream().map(x -> Building.posOf(was, x))
                .anyMatch(at -> !level.isLoaded(at) || level.getBlockEntity(at) instanceof net.minecraft.world.Container c && !c.isEmpty())).isPresent()) return false;
        int[] low = b.ward() ? b.plot().wardMin() : new int[]{b.plot().minX(), b.plot().minZ()};
        TownBuildings.Site site = new TownBuildings.Site(b.plot(), b.ward(), was.blueprint(), new BlockPos(was.x(), y, was.z()), was.turns(),
                t.hall().x() + low[0], t.hall().z() + low[1], b.ward() ? dev.primordia.core.civ.CityGrid.WARD : CityPlan.PLOT);
        return rebuild(level, t, b, was, site, BuildingLevels.baseOf(was.blueprint())).isEmpty();
    }

    /** Takes a building down for what the Hall pays for a packed one, or calls off one still going up and pays its whole price back. */
    public static Component takeDown(ServerPlayer p, Town t, CityPlan.Plot plot) {
        Optional<TownBuilding.Placed> at = on(p, t, plot);
        if (!Roles.may(p.server, t, p.getUUID(), TownRoles.Act.BUILD)) return Notify.text("civ.planner.no.not_you");
        if (at.isEmpty()) return Notify.text("civ.planner.nothing");
        TownBuilding.Placed b = at.get();
        if (b.kind() == TownBuilding.SPIRE && b.done()) return Notify.text("civ.town_buildings.spire_stays");
        if (b.refitting()) return Notify.text("civ.town_refits.busy", b.kind().displayName);
        ServerLevel level = p.serverLevel();
        Optional<WorkOrder> o = WorkData.get(p.server).board().get(b.order());
        if (o.isPresent()) {
            if (!loaded(level, o.get())) return Notify.text("civ.planner.far");
            Building.takeDown(level, o.get());
            o.get().retire();
            WorkData.get(p.server).setDirty();
        }
        int[] back = back(p, b);
        TownWards.handsOff(p.server, t.id(), b.plot());
        TownSavedData.get(p.server).removeBuilding(t.id(), b.order());
        TownStores.refund(p.server, t.id(), back[0], back[1]);
        p.playNotifySound(PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 0.7f);
        return Notify.text(b.done() || b.repairing() ? "civ.planner.taken_down" : "civ.town_buildings.cancelled", b.kind().displayName, back[0], TownBuildings.andMoney(back[1]));
    }

    /** What taking a building down pays back: materials, then money. */
    static int[] back(ServerPlayer p, TownBuilding.Placed b) {
        return b.done() || b.repairing() ? SellBack.worth(b.kind(), b.level(), SellBack.difficulty(p.server)) : new int[]{b.kind().materials, b.kind().money()};
    }

    /** Raises a building: its next level, or a House's third storey, at the blueprint's price. */
    public static Component raise(ServerPlayer p, Town t, CityPlan.Plot plot) {
        Optional<TownBuilding.Placed> at = on(p, t, plot);
        Optional<Component> no = mayChange(p, t, at);
        if (no.isPresent()) return no.get();
        return TownRefits.raiseNow(p, t, at.get());
    }

    /** Why a building can't be moved, turned or raised now. */
    private static Optional<Component> mayChange(ServerPlayer p, Town t, Optional<TownBuilding.Placed> at) {
        if (!Roles.may(p.server, t, p.getUUID(), TownRoles.Act.BUILD)) return Optional.of(Notify.text("civ.planner.no.not_you"));
        if (at.isEmpty()) return Optional.of(Notify.text("civ.planner.nothing"));
        TownBuilding.Placed b = at.get();
        if (b.kind() == TownBuilding.SPIRE) return Optional.of(Notify.text("civ.town_buildings.spire_stays"));
        if (b.refitting()) return Optional.of(Notify.text("civ.town_refits.busy", b.kind().displayName));
        if (!b.done() || WorkData.get(p.server).board().get(b.order()).isEmpty()) return Optional.of(Notify.text("civ.planner.unfinished", b.kind().displayName));
        return Optional.empty();
    }

    private static boolean loaded(ServerLevel level, WorkOrder o) {
        Optional<Blueprint> bp = Blueprints.get(o.blueprint());
        if (bp.isEmpty()) return true;
        for (Blueprint.Placement x : Building.steps(bp.get(), o.turns())) if (!level.isLoaded(Building.posOf(o, x))) return false;
        return true;
    }

    /**
     * Takes a finished building down and orders the same one anew at {@code site}. Empty when that is done; otherwise why not, and
     * nothing has changed.
     */
    private static Optional<Component> rebuild(ServerLevel level, Town t, TownBuilding.Placed b, WorkOrder was, TownBuildings.Site site, String id) {
        MinecraftServer server = level.getServer();
        WorkOrder o = new WorkOrder(UUID.randomUUID(), was.owner(), BuildingLevels.id(id, b.level(), site.plot()), was.dimension(), site.origin().getX(), site.origin().getY(), site.origin().getZ(), site.turns(), true);
        Optional<Blueprint> next = Blueprints.get(o.blueprint()), old = Blueprints.get(was.blueprint());
        if (next.isEmpty() || old.isEmpty()) return Optional.of(Notify.text("civ.planner.blocked"));
        if (!loaded(level, was) || !loaded(level, o)) return Optional.of(Notify.text("civ.planner.far"));
        Set<BlockPos> mine = new HashSet<>();
        for (Blueprint.Placement x : Building.steps(old.get(), was.turns())) {
            BlockPos at = Building.posOf(was, x);
            if (!x.isAir() && Building.stateOf(x.block()).filter(s -> level.getBlockState(at).is(s.getBlock())).isPresent()) {
                mine.add(at);
                Building.otherHalf(level.getBlockState(at), at).ifPresent(mine::add); // a plan may name one half of a bed or a door
            }
        }
        Claimant land = new Claimant(Claimant.SETTLEMENT, t.id());
        List<BlockPos> footprint = TribeHuts.footprint(next.get(), site.origin(), site.turns());
        var built = TownSavedData.get(server).buildings(t.id());
        Set<BlockPos> trees = TownClearing.standing(level, t, footprint, site.origin().getY(), built);
        for (BlockPos c : footprint) {
            if (Claims.ownerAt(server, level.dimension(), c).filter(land::equals).isEmpty()) return Optional.of(Component.literal(TownBuildings.describe(TownBuilding.Refusal.OUTSIDE_GRID, b.kind())));
            if (!mine.contains(c) && !trees.contains(c) && !TribeHuts.clearable(level.getBlockState(c)) && !TownGroundLayer.cuts(server, level, t, c)) return Optional.of(Notify.text("civ.planner.blocked"));
        }
        if (WorkData.get(server).board().add(o, 3).isPresent()) return Optional.of(Notify.text("civ.planner.builders_full", dev.primordia.core.work.JobRules.ORDERS_PER_OWNER));
        if (!trees.isEmpty()) TownClearing.fell(level, t, trees, built);
        Building.takeDown(level, was);
        was.retire();
        WorkData.get(server).setDirty();
        BlockPos hall = Towns.hallOf(t);
        TownBuilding.Placed anew = new TownBuilding.Placed(b.kind(), site.plot(), o.id(), false, site.ward(), true).atLevel(b.level());
        TownSavedData.get(server).replaceBuilding(t.id(), b.order(), anew);
        if (b.kind() == TownBuilding.HOUSE) Townsfolk.moved(server, t.id(), b.plot().key(), site.plot().key()); // its people move along
        TownGroundLayer.stake(server, level, t, site.x0() - hall.getX(), site.z0() - hall.getZ(), site.size(), anew.plots());
        level.playSound(null, site.origin(), PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 0.8f);
        return Optional.empty();
    }
}
