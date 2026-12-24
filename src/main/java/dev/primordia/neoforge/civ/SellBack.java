package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.BuildingLevels;
import dev.primordia.core.civ.CivDifficulty;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Selling what a town has built, and how hard the stage is on its purse ({@link CivDifficulty}): a packed-up building is
 * sold at the Town Hall for a share of its materials and wealth, and a parked vehicle at a Vehicle Workshop for a share of
 * its parts. The share is the difficulty's, the same one that other cities' pay goes by.
 */
public final class SellBack {
    private SellBack() {}

    /** A second click within this many ticks sells. */
    private static final int CONFIRM = 100;

    private static final ServerScoped<Map<UUID, Long>> asked = ServerScoped.perPlayer(HashMap::new); // memory-only: who was just asked whether to sell

    public static CivDifficulty difficulty(MinecraftServer server) {
        return PrimordiaConfig.get(PrimordiaConfig.CIV_DIFFICULTY).in(server.getWorldData().getDifficulty().getId());
    }

    // ---- buildings ----------------------------------------------------------------------------------------------

    /** What a building of a kind and level sells for: materials, then wealth. What it was raised with counts, but for the iron and diamonds. */
    static int[] worth(TownBuilding kind, int level, CivDifficulty d) {
        int materials = kind.materials, wealth = kind.wealth;
        for (int l = 1; l < level; l++) {
            var c = BuildingLevels.next(kind, l);
            if (c.isEmpty()) break;
            materials += c.get().materials();
            wealth += c.get().wealth();
        }
        return new int[]{d.back(materials), d.back(wealth)};
    }

    /** Sneak-use of a Town Blueprint that carries a packed-up building on its town's Hall: asks, then sells it. Whether that is what it was. */
    public static boolean building(ServerPlayer p, BlockPos pos, ItemStack blueprint) {
        if (!(p.level().getBlockEntity(pos) instanceof TownHallBlockEntity hall)) return false;
        Optional<TownBuilding> kind = Optional.ofNullable(blueprint.get(TownBuildings.PACKED.get())).flatMap(TownBuilding::byId);
        if (kind.isEmpty()) return false;
        Optional<Town> town = hall.town().flatMap(TownSavedData.get(p.server)::get);
        if (town.isEmpty() || !Roles.check(p, town.get(), TownRoles.Act.BUILD)) return true;
        int[] back = worth(kind.get(), TownBuildings.packedLevel(blueprint), difficulty(p.server));
        String wealth = back[1] > 0 ? " and " + back[1] + " wealth" : "";
        long now = p.level().getGameTime();
        Long before = asked.get().remove(p.getUUID());
        if (before == null || now - before > CONFIRM) {
            asked.get().put(p.getUUID(), now);
            Notify.bar(p, Notify.Tone.NEWS, "civ.sell.ask_building", kind.get().displayName, back[0], wealth);
            return true;
        }
        TownSavedData data = TownSavedData.get(p.server);
        data.putLedger(town.get().id(), data.ledger(town.get().id()).receive(Resource.MATERIALS, back[0]).receive(Resource.WEALTH, back[1]));
        blueprint.remove(TownBuildings.PACKED.get());
        blueprint.remove(TownBuildings.PACKED_LEVEL.get());
        p.level().playSound(null, pos, PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 0.7f);
        Notify.newsAll(p.server, dev.primordia.neoforge.civ.rival.RivalCities.members(p.server, town.get()), Notify.Tone.NEWS, "civ.sell.sold_building",
                p.getGameProfile().getName(), kind.get().displayName, back[0], wealth);
        return true;
    }

    // ---- vehicles -----------------------------------------------------------------------------------------------

    /**
     * The parts a vehicle gives back. It is reckoned from the least it can have cost, with the discount a town may have for
     * its kind, so building and selling never makes anything.
     */
    public static Map<String, Integer> parts(VehicleDesign design, CivDifficulty d) {
        Map<String, Integer> out = new LinkedHashMap<>();
        FleetRules.cost(design, EnumSet.allOf(FrameStats.Purpose.class)).forEach((item, n) -> {
            if (d.back(n) > 0) out.put(item, d.back(n));
        });
        return out;
    }
}
