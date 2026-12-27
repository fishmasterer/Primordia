package dev.primordia.neoforge.nest;

import dev.primordia.core.nest.NestNeeds;
import dev.primordia.core.nest.RaidRules;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.network.OpenNestPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * How a Nest is doing (Nest system design, step 5): its needs, whether it is Thriving, and what it has done towards its
 * next level. The rules are in {@link NestNeeds} and {@code core.nest.NestGrowth}; what is counted lives in {@link NestYard}.
 */
public final class NestCare {
    private NestCare() {}

    /** Whether raids come to the Nest at {@code at}: only to its owner's home, and only while the owner is online to meet them. */
    static boolean raidable(MinecraftServer server, GlobalPos at, UUID owner) {
        ServerPlayer p = server.getPlayerList().getPlayer(owner);
        if (p == null || !NestConfig.get(NestConfig.RAIDS) || !PrimordiaConfig.get(PrimordiaConfig.RAIDS) || !PrimordiaConfig.hostileAllowed(server)) return false;
        List<GlobalPos> home = p.getData(Primordia.HOME);
        return !home.isEmpty() && home.get(0).equals(at) && Evolution.get(p).level() >= RaidRules.MIN_LEVEL;
    }

    /** A Nest's needs from what the ledger holds, loaded or not. */
    static NestNeeds.Look look(MinecraftServer server, NestYard yard, List<Resident> living, int food, UUID owner, boolean raidable) {
        int working = (int) living.stream().filter(r -> !r.working().isEmpty()).count();
        int guards = NestDawnPay.workers(yard, living).stream().filter(w -> w.role().equals(Roles.GUARD)).mapToInt(w -> w.pips()).sum();
        ServerPlayer p = raidable ? server.getPlayerList().getPlayer(owner) : null;
        return new NestNeeds.Look(living.size(), working, food, yard.beds, guards, p == null ? 0 : RaidRules.raiders(Evolution.get(p).level()));
    }

    /** How many days of meals this food is for those who live there. */
    static int days(int food, java.util.Collection<Resident> living) {
        return new NestNeeds.Look(living.size(), (int) living.stream().filter(r -> !r.working().isEmpty()).count(), food, 0, 0, 0).days();
    }

    /** A loaded Nest's needs now, its beds counted afresh. */
    public static NestNeeds.Look look(NestBlockEntity nest) {
        ServerLevel level = (ServerLevel) nest.getLevel();
        if (nest.owner() == null) return new NestNeeds.Look(nest.residentCount(), 0, nest.food(), 0, 0, 0);
        NestJobs.lookAgain(level, nest.getBlockPos());
        NestYard yard = nest.yard();
        yard.beds = NestJobs.ground(level, nest).beds().size();
        return look(level.getServer(), yard, List.copyOf(nest.residents().values()), nest.food(), nest.owner(),
                raidable(level.getServer(), GlobalPos.of(level.dimension(), nest.getBlockPos()), nest.owner()));
    }

    /** For the Nest tab. Only its owner is told more than the food. */
    public static OpenNestPayload.Home home(ServerPlayer p, NestBlockEntity nest) {
        if (!nest.isOwner(p)) return new OpenNestPayload.Home(new NestNeeds.Look(nest.residentCount(), 0, nest.food(), 0, 0, 0), false, List.of(), "", "");
        return new OpenNestPayload.Home(look(nest), nest.yard().thriving, NestUpgrades.goals(p, nest).stream().map(g -> g.key() + " " + g.have() + " " + g.need()).toList(),
                nest.yard().raidMorning,
                nest.yard().lead.map(dev.primordia.core.nest.NestScouting.Sight::line).orElse(""));
    }

    /** How fast a creature works: a Nest's resident is quicker on a day its Nest is Thriving, and slow in a Den it can't see in. */
    public static double speed(CreatureEntity c) {
        return NestJobs.nestOf(c).map(n -> NestNeeds.speed(n.owner() != null && !n.isCamp() && n.yard().thriving) * NestPlaces.sight((ServerLevel) c.level(), n, c)).orElse(1.0);
    }

    /** A fed Scout lives at this Nest: raids are seen coming. */
    static boolean scouted(NestBlockEntity nest) {
        return nest.owner() != null && !nest.isCamp() && NestScouts.pips(nest.yard(), List.copyOf(nest.residents().values())) > 0;
    }

    /** A fed Healer at the egg's keeper's Nest keeps every egg in its ground warm. */
    public static boolean healerWarms(ServerLevel level, BlockPos egg, @Nullable UUID keeper) {
        return keeper != null && nestAt(level, egg, keeper).filter(n -> n.isCamp() ? dev.primordia.neoforge.tribe.Tribes.campAt(level.getServer(), GlobalPos.of(level.dimension(), n.getBlockPos()))
                .filter(t -> !t.starving() && t.members().stream().anyMatch(m -> m.role().equals(dev.primordia.core.job.JobCatalogue.HEALER))).isPresent() : NestDawnPay.workers(n.yard(), List.copyOf(n.residents().values())).stream()
                .anyMatch(w -> w.role().equals(dev.primordia.core.job.JobCatalogue.HEALER))).isPresent();
    }

    /** The loaded Nest of {@code owner} whose ground holds {@code at}. */
    private static java.util.Optional<NestBlockEntity> nestAt(ServerLevel level, BlockPos at, UUID owner) {
        for (GlobalPos e : NestLedger.ownedBy(level.getServer(), owner))
            if (e.dimension() == level.dimension() && level.isLoaded(e.pos()) && level.getBlockEntity(e.pos()) instanceof NestBlockEntity nest && NestJobs.inGround(nest, at, 0))
                return java.util.Optional.of(nest);
        return java.util.Optional.empty();
    }

    // ---- what counts towards the next level ----------------------------------------------------------------------

    /** A Nest's Builder set the last block of a plan. */
    public static void built(CreatureEntity c) {
        NestJobs.nestOf(c).filter(n -> n.owner() != null).ifPresent(n -> n.yard().built++);
    }

    static void raidHeld(NestBlockEntity nest) {
        if (nest.owner() == null) return;
        nest.yard().raidsHeld++;
        nest.yard().raid = NestYard.HELD;
    }

    static void raidTook(NestBlockEntity nest, int food) {
        if (nest.owner() != null) nest.yard().raid = String.valueOf(food);
    }

    /** An egg hatched: it counts for the Nest of whoever set it down, if it lay in that Nest's ground. */
    public static void hatched(ServerLevel level, BlockPos at, @Nullable UUID keeper) {
        if (keeper != null) nestAt(level, at, keeper).ifPresent(n -> n.yard().hatched++);
    }
}
