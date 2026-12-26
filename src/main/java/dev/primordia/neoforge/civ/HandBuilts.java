package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.HandBuilt;
import dev.primordia.core.civ.OwnPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.Optional;
import java.util.UUID;

/**
 * Buildings a player builds by hand count as town buildings ({@link HandBuilt}), beside the blueprints citizens raise.
 * Build on a free plot of the town, then set the kind's work block down inside (a bed for a House, a composter for a
 * Granary: block tags {@code primordia:town_work/<kind>}), or use the Town Blueprint on it. If it passes, it is copied
 * as it stands into a plan of its own, and the town gets a finished building of that kind with a work order that is
 * already done, so the damage check, repairs, moving and levels work on it as on any other.
 *
 * <p>The same goes for a free plot of the town's colony on another planet, under the colony's own rules
 * ({@link Outposts#mayAdd}); buildings out there have no damage check, whoever put them up.
 */
public final class HandBuilts {
    private HandBuilts() {}

    /** How high a plot is looked at: as high as a copied plan may be. */
    static final int HEIGHT = OwnPlan.HEIGHT;

    /** The block tag of a kind's work block. */
    public static TagKey<Block> work(TownBuilding kind) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "town_work/" + kind.id));
    }

    /** The kind a work block stands for, the first in the list whose tag has it. */
    public static Optional<TownBuilding> kindOf(BlockState s) {
        for (TownBuilding k : TownBuilding.values()) if (HandBuilt.may(k) && s.is(work(k))) return Optional.of(k);
        return Optional.empty();
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel level)) return;
            kindOf(e.getPlacedBlock()).ifPresent(k -> {
                BlockPos at = e.getPos();
                // After the block is in the world: the event comes just before it counts as placed for a bed's other half.
                p.server.execute(() -> count(p, level, k, at));
            });
        });
    }

    /** How a try went. */
    public enum Result {
        /** Not a free plot of the player's town or colony with the kind's work block on it: nothing to do here. */
        NOT_HERE,
        /** It counts now. */
        COUNTED,
        /** It doesn't count yet, and the player was told why. */
        REFUSED
    }

    /** The town the player may build for, if {@code at} is on one of its free plots, or of its colony's: then {@code hall} is the Outpost block. */
    private record Spot(Town town, BlockPos hall, CityPlan.Plot plot, int rings, Optional<Outpost> colony) {}

    private static Optional<Spot> spot(ServerPlayer p, ServerLevel level, TownBuilding kind, BlockPos at) {
        Optional<Town> led = Roles.townFor(p, TownRoles.Act.BUILD);
        if (led.isEmpty()) return Optional.empty();
        Optional<Outpost> colony = Outposts.here(p, level).filter(o -> o.town().equals(led.get().id()));
        if (colony.isPresent()) {
            // A kind with no use out there is only furniture; the blueprint says so when it is tried.
            if (ColonyRules.effect(kind).isEmpty()) return Optional.empty();
            BlockPos core = Outposts.pos(colony.get());
            return TownBuildings.plotAt(core, at, ColonyRules.RINGS)
                    .filter(q -> colony.get().buildings().stream().noneMatch(b -> b.plots().contains(q)))
                    .map(q -> new Spot(led.get(), core, q, ColonyRules.RINGS, colony));
        }
        if (!level.dimension().location().toString().equals(led.get().hall().dim())) return Optional.empty();
        Town town = led.get();
        BlockPos hall = Towns.hallOf(town);
        int rings = Towns.size(p.server, town).rings;
        Optional<CityPlan.Plot> plot = TownBuildings.plotAt(hall, at, CitySize.GREAT_CITY.rings);
        if (plot.isEmpty()) return Optional.empty();
        for (TownBuilding.Placed b : TownSavedData.get(p.server).buildings(town.id())) if (b.plots().contains(plot.get())) return Optional.empty();
        return Optional.of(new Spot(town, hall, plot.get(), rings, Optional.empty()));
    }

    /**
     * Counts what stands on the plot at {@code at} as a building of this kind, if it passes. Returns {@link Result#NOT_HERE}
     * when the spot isn't a free plot of the player's town or holds no work block of the kind, so a blueprint can go on as usual.
     */
    public static Result count(ServerPlayer p, ServerLevel level, TownBuilding kind, BlockPos at) {
        if (!HandBuilt.may(kind)) return Result.NOT_HERE;
        Optional<Spot> found = spot(p, level, kind, at);
        if (found.isEmpty()) return Result.NOT_HERE;
        Spot s = found.get();
        Optional<OwnPlans.Read> read = OwnPlans.standing(level, s.hall(), s.plot(), kind);
        if (read.isEmpty()) return Result.NOT_HERE;
        OwnPlans.Read r = read.get();
        TagKey<Block> work = work(kind);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        HandBuilt.Look look = (x, y, z) -> {
            m.set(r.x0() + x, r.base() + y, r.z0() + z);
            if (level.isOutsideBuildHeight(m)) return HandBuilt.Cell.OPEN;
            BlockState b = level.getBlockState(m);
            if (b.is(work)) return HandBuilt.Cell.WORK;
            if (b.is(BlockTags.DOORS)) return HandBuilt.Cell.DOOR;
            return b.blocksMotion() ? HandBuilt.Cell.SOLID : HandBuilt.Cell.OPEN;
        };
        boolean hasWork = false;
        for (int x = 0; x < CityPlan.PLOT && !hasWork; x++) for (int z = 0; z < CityPlan.PLOT && !hasWork; z++) for (int y = 0; y < HEIGHT && !hasWork; y++)
            hasWork = look.at(x, y, z) == HandBuilt.Cell.WORK;
        if (!hasWork) return Result.NOT_HERE;

        int built = r.plan() == null ? 0 : OwnPlan.least(kind);
        Optional<HandBuilt.Missing> missing = HandBuilt.missing(kind, CityPlan.PLOT, HEIGHT, built, look);
        if (missing.isPresent()) return no(p, "civ.hand_built.missing." + missing.get().name().toLowerCase(java.util.Locale.ROOT), kind.displayName, OwnPlan.least(kind));

        if (s.colony().isPresent()) {
            if (!Outposts.mayAdd(p, s.colony().get(), kind, 0)) return Result.REFUSED;
            Optional<WorkOrder> order = standing(p, level, s, kind, r);
            if (order.isEmpty()) return Result.NOT_HERE;
            pay(p, s.town(), kind);
            Outposts.add(p.server, s.colony().get(), new TownBuilding.Placed(kind, s.plot(), order.get().id(), false));
            level.playSound(null, at, PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
            return Result.COUNTED; // the colony's next check marks it finished and tells the town what it does
        }

        // The town's own rules for the kind: inside its grid, one Spire and one Shaper's Hall, Town size first, the money. The blocks are its materials.
        TownSavedData data = TownSavedData.get(p.server);
        Optional<TownBuilding.Refusal> refusal = TownBuilding.refusal(kind, Optional.of(s.plot()), false, s.rings(), data.buildings(s.town().id()),
                Long.MAX_VALUE, Money.reach(p, s.town().id()));
        if (refusal.isEmpty()) {
            Claimant land = new Claimant(Claimant.SETTLEMENT, s.town().id());
            for (int[] c : new int[][]{{0, 0}, {CityPlan.PLOT - 1, 0}, {0, CityPlan.PLOT - 1}, {CityPlan.PLOT - 1, CityPlan.PLOT - 1}})
                if (Claims.ownerAt(p.server, level.dimension(), new BlockPos(r.x0() + c[0], r.base(), r.z0() + c[1])).filter(land::equals).isEmpty()) {
                    refusal = Optional.of(TownBuilding.Refusal.OUTSIDE_GRID);
                    break;
                }
        }
        if (refusal.isPresent()) {
            Notify.bar(p, net.minecraft.network.chat.Component.literal(TownBuildings.describe(refusal.get(), kind)).withStyle(net.minecraft.ChatFormatting.RED));
            return Result.REFUSED;
        }

        Optional<WorkOrder> order = standing(p, level, s, kind, r);
        if (order.isEmpty()) return Result.NOT_HERE;
        pay(p, s.town(), kind);
        // Not yet done: the next check finds the order finished and gives it its welcome (the clearing round it, the cheer).
        data.addBuilding(s.town().id(), new TownBuilding.Placed(kind, s.plot(), order.get().id(), false));
        level.playSound(null, at, PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        Notify.news(p, Notify.Tone.NEWS, "civ.hand_built.counted", kind.displayName);
        if (!r.left().isEmpty()) Notify.bar(p, Notify.Tone.NOTE, "civ.hand_built.not_mended", kind.displayName);
        return Result.COUNTED;
    }

    /** Copies the building as it stands and records a work order for it that is already done. */
    private static Optional<WorkOrder> standing(ServerPlayer p, ServerLevel level, Spot s, TownBuilding kind, OwnPlans.Read r) {
        OwnPlan plan = new OwnPlan(s.town().name() + " " + kind.displayName, r.plan().size(), r.plan().palette(), r.plan().layers());
        OwnPlans.keep(p.server, plan);
        int turns = TownBuildings.facing(s.plot(), false);
        int[] mid = OwnPlan.middle(CityPlan.PLOT, turns);
        var bp = Blueprints.get(plan.id());
        if (bp.isEmpty()) return Optional.empty();
        int steps = Building.steps(bp.get(), turns).size();
        // Already standing: an order that is done, so builders only come back to mend it.
        WorkOrder o = new WorkOrder(UUID.randomUUID(), Owner.settlement(s.town().id()), plan.id(), level.dimension().location().toString(),
                r.x0() + mid[0], r.base(), r.z0() + mid[1], turns, false, steps, WorkOrder.Status.DONE, "", steps);
        WorkData.get(p.server).board().restore(o); // done already: it takes none of the builders' open orders
        WorkData.get(p.server).setDirty();
        return Optional.of(o);
    }

    /** The kind's money; its materials are its own blocks. */
    private static void pay(ServerPlayer p, Town town, TownBuilding kind) {
        if (kind.money() > 0) TownStores.spend(p, town.id(), 0, kind.money(), MoneyRules.BUILDING);
    }

    private static Result no(ServerPlayer p, String key, Object... args) {
        Notify.bar(p, Notify.Tone.NOTE, key, args);
        return Result.REFUSED;
    }
}
