package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.voyage.ColonyAdvice;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.neoforge.civ.OwnPlans;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import dev.primordia.neoforge.work.Blueprints;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** What a colony could build next (the page client/ColonyBuildScreen): each kind on the plot where it does the most, and what changes once it stands. */
public final class ColonyBuilds {
    private ColonyBuilds() {}

    public static final List<TownBuilding> KINDS = List.of(TownBuilding.HOUSE, TownBuilding.WORKSHOP, TownBuilding.TEMPLE, TownBuilding.MARKET, TownBuilding.WATCHTOWER, TownBuilding.GRANARY, TownBuilding.DEPOT);
    /** How many of the best plots are tried for level ground without somebody's chest in the way. */
    private static final int TRIES = 12;

    /** Where a kind would go. */
    record Spot(CityPlan.Plot plot, BlockPos ground, TownBuildings.Site site) {}

    static Optional<Spot> spot(ServerLevel level, Outpost o, TownBuilding kind) {
        BlockPos core = Outposts.pos(o);
        List<CityPlan.Plot> all = ColonyAdvice.spots(o, kind, Climates.vents(level.getServer(), o.planet()));
        String wood = Outposts.palette(level.getServer(), o, level);
        var own = OwnPlans.of(level.getServer(), o.town());
        for (CityPlan.Plot p : all.subList(0, Math.min(TRIES, all.size()))) {
            int x = core.getX() + p.minX() + CityPlan.PLOT / 2, z = core.getZ() + p.minZ() + CityPlan.PLOT / 2;
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            BlockPos ground = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (!level.getFluidState(ground.below()).isEmpty() || Math.abs(ground.getY() - core.getY()) > 24) continue;
            TownBuildings.Site site = TownBuildings.site(core, p, kind, wood, ColonyRules.RINGS, q -> true, ground.getY(), 0, own);
            var bp = Blueprints.get(site.blueprint());
            if (bp.isEmpty() || TribeHuts.footprint(bp.get(), site.origin(), site.turns()).stream()
                    .anyMatch(c -> !level.isLoaded(c) || level.getBlockEntity(c) != null || level.getBlockState(c).is(Outposts.OUTPOST.get()))) continue;
            return Optional.of(new Spot(p, ground, site));
        }
        return Optional.empty();
    }

    /** The page: what the town has to spend, and each kind with its price, its spot and the numbers with it. */
    static void screen(ServerPlayer p, Outpost o, CompoundTag t) {
        var server = p.server;
        t.putInt("Fund", Money.fund(server, o.town()));
        t.putLong("Materials", TownSavedData.get(server).ledger(o.town()).amount(Resource.MATERIALS));
        t.putInt("Heads", (int) Math.round(TownMood.target(ColonyMoods.rows(server, o))));
        t.putInt("ADawn", Outposts.spiceADawn(server, o)); // an old colony's, which falls to its own
        t.putInt("Holds", ColonyRules.colonists(o, PlanetPeoples.friends(server, o.dim(), o.town())));
        ListTag all = new ListTag();
        for (TownBuilding kind : KINDS) {
            CompoundTag c = new CompoundTag();
            c.putString("Kind", kind.id);
            c.putInt("Materials", kind.materials);
            c.putInt("Money", kind.money());
            c.putBoolean("Affords", dev.primordia.neoforge.civ.TownStores.affords(p, o.town(), kind.materials, kind.money()));
            spot(p.serverLevel(), o, kind).ifPresent(s -> {
                Outpost then = o.add(new TownBuilding.Placed(kind, s.plot(), new UUID(0, 0), true));
                c.putString("Blueprint", s.site().blueprint());
                c.putLong("Origin", s.site().origin().asLong());
                c.putInt("Turns", s.site().turns());
                c.putInt("ADawn", Outposts.spiceADawn(server, then));
                c.putInt("Heads", (int) Math.round(TownMood.target(ColonyMoods.rows(server, then))));
                c.putInt("Defence", ColonyThreats.turrets(server, then));
                c.putInt("Room", ColonyRules.colonists(then, PlanetPeoples.friends(server, o.dim(), o.town())));
                c.putInt("Carries", ColonyRules.carries(then, Outposts.shipLots(server, o)));
                c.putInt("Store", ColonyRules.store(then));
            });
            all.add(c);
        }
        t.put("Choices", all);
    }

    public static CompoundTag forTests(ServerPlayer p, Outpost o) {
        CompoundTag t = ColonyDesk.screen(p, o);
        screen(p, o, t);
        return t;
    }

    /** Has the colonists raise one of a kind on its best plot, for the price and by the rules of the Town Blueprint. */
    static boolean build(ServerPlayer p, Outpost o, String id) {
        Optional<TownBuilding> kind = TownBuilding.byId(id).filter(KINDS::contains);
        if (kind.isEmpty()) return false;
        Optional<Spot> s = spot(p.serverLevel(), o, kind.get());
        if (s.isEmpty()) {
            dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.DANGER, "voyage.outpost.build.no_room", kind.get().displayName);
            return false;
        }
        return Outposts.place(p, p.serverLevel(), o, kind.get(), s.get().ground()).isPresent();
    }
}
