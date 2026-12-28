package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.nest.NestOnPlanet;
import dev.primordia.core.nest.NestScouting.Kind;
import dev.primordia.core.nest.NestScouting.Sight;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.nest.NestDawnPay;
import dev.primordia.neoforge.nest.NestJobs;
import dev.primordia.neoforge.nest.NestLedger;
import dev.primordia.neoforge.nest.Resident;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A Nest on another planet (Nest system design, step 8): who can work there, the spice its Builders gather until a colony
 * stands, its Guards beside a colony, its Scout's word of the Waymark, and the Outpost Kit used on it. The rules are in
 * {@link NestOnPlanet}; colonies, levels and food webs stay as {@link Outposts} and {@link Climates} have them.
 */
public final class PlanetNests {
    private PlanetNests() {}

    private static final ServerScoped<Map<String, Set<String>>> natives = ServerScoped.of(HashMap::new); // memory-only: worked out from the planet's seed

    /** The planet this is, unless it is the End: Nests stood there before planets had levels, and work as they did. */
    private static Optional<Map.Entry<String, Planet>> planet(Level level) {
        return level.dimension() == Level.END ? Optional.empty() : Planets.entryAt(level);
    }

    /** Whether this body can't work here: the planet is Barren and it isn't one of the planet's own. */
    public static boolean barred(ServerLevel level, Resident r) {
        var here = planet(level);
        if (here.isEmpty() || r.body().isEmpty()) return false;
        TerraRules.Stage stage = Climates.stage(level.getServer(), here.get().getKey());
        return stage == TerraRules.Stage.BARREN && !NestOnPlanet.works(stage, natives.get()
                .computeIfAbsent(here.get().getKey(), k -> Set.copyOf(PlanetLife.speciesIds(level, here.get().getValue()))).contains(r.body().get().id().toString()));
    }

    /** What a Nest's fed Builders gather this dawn: the planet's spice and how much. Empty at home, and once its owner's town has a colony there. */
    public static Optional<Map.Entry<String, Integer>> spice(ServerLevel level, UUID owner, int builderPips) {
        var here = planet(level);
        if (here.isEmpty() || builderPips <= 0) return Optional.empty();
        MinecraftServer server = level.getServer();
        String id = here.get().getKey();
        boolean colony = RivalCities.townOf(server, owner).map(t -> Climates.colonies(server, id).stream().anyMatch(o -> o.town().equals(t.id()))).orElse(false);
        var spice = Climates.spice(server, id);
        int n = NestOnPlanet.spice(spice, Climates.stage(server, id), builderPips, colony);
        return n == 0 ? Optional.empty() : Optional.of(Map.entry(BuiltInRegistries.ITEM.getKey(Empires.item(spice.orElseThrow())).toString(), n));
    }

    /** The planet's Waymark, for a Scout to tell of: its owner hasn't taken its mark yet. */
    public static Optional<Sight> waymark(ServerLevel level, ServerPlayer p) {
        var here = planet(level).filter(e -> e.getValue().life().hasWaymark());
        if (here.isEmpty() || PlanetLife.firsts(p, here.get().getKey()).contains(SurveyRules.WAYMARK)) return Optional.empty();
        List<Integer> at = here.get().getValue().life().waymark();
        return Optional.of(Voyage.Data.get(p.server).waymark(here.get().getKey()).map(s -> new Sight(Kind.WAYMARK, "", s.pos().getX(), s.pos().getY(), s.pos().getZ()))
                .orElseGet(() -> new Sight(Kind.WAYMARK, "", at.get(0), level.getSeaLevel(), at.get(1))));
    }

    /** Whether a fed Guard lives at a Nest of the colony's own town, in the colony's land. */
    static boolean guarded(MinecraftServer server, Outpost o) {
        List<UUID> members = Outposts.town(server, o).map(t -> RivalCities.members(server, t)).orElse(List.of());
        for (var e : NestLedger.get(server).nests().entrySet())
            if (near(o, e.getKey()) && members.contains(e.getValue().owner()) && NestDawnPay.workers(NestLedger.yard(server, e.getKey()), e.getValue().living()).stream()
                    .anyMatch(w -> w.role().equals(Roles.GUARD))) return true;
        return false;
    }

    private static boolean near(Outpost o, GlobalPos nest) {
        return nest.dimension().location().toString().equals(o.dim()) && o.distanceSq(nest.pos().getX(), nest.pos().getZ()) <= (double) TerraRules.REACH * TerraRules.REACH;
    }

    // ---- the Outpost Kit on a Nest ---------------------------------------------------------------------------------

    /** Whether the kit may go on this Nest: it is the player's own or a townmate's. */
    static boolean mayFound(ServerPlayer p, NestBlockEntity nest) {
        if (nest.isOwner(p)) return true;
        Optional<Town> town = Voyage.town(p);
        return nest.owner() != null && town.isPresent() && RivalCities.members(p.server, town.get()).contains(nest.owner());
    }

    /**
     * The Nest's Builders are the first colonists of a colony founded on it, before any kin step out of the kit. They
     * stay residents, and yours: they raise the colony's buildings as well as the Nest's.
     */
    static Outpost firstColonists(ServerLevel level, Outpost o) {
        if (!(level.getBlockEntity(Outposts.pos(o).below()) instanceof NestBlockEntity nest)) return o;
        List<UUID> list = new ArrayList<>(o.colonists());
        for (Resident r : nest.residents().values()) {
            if (list.size() >= ColonyRules.colonists(o, dev.primordia.neoforge.voyage.people.PlanetPeoples.friends(level.getServer(), o.dim(), o.town()))) break;
            if (!r.working().equals(Roles.BUILDER) || !(level.getEntity(r.id()) instanceof CreatureEntity c) || !NestJobs.lives(c)) continue;
            c.getPersistentData().putString(Outposts.TAG, o.town() + "|" + o.key());
            dev.primordia.neoforge.tribe.TribeUpgradeData.applyColonist(c, dev.primordia.neoforge.tribe.TribeUpgradeData.of(level.getServer(), o.town()));
            list.add(r.id());
        }
        Outpost now = o.withColonists(list);
        Voyage.Data.get(level.getServer()).putOutpost(now);
        return now;
    }

    /** Whether a Nest's Builder is also a colonist, and {@code at} is in its colony's plan. */
    public static boolean buildsFor(CreatureEntity c, BlockPos at) {
        String[] key = c.getPersistentData().getString(Outposts.TAG).split("\\|", 2);
        if (key.length != 2 || c.getServer() == null) return false;
        return Voyage.Data.get(c.getServer()).allOutposts().stream().anyMatch(o -> o.colonists().contains(c.getUUID()) && o.town().toString().equals(key[0])
                && o.dim().equals(Voyage.dim(c.level())) && o.distanceSq(at.getX(), at.getZ()) <= (double) TerraRules.REACH * TerraRules.REACH);
    }

    /** A resident left its Nest: it is no colonist any more, and another steps out in its place. */
    public static void left(ServerLevel level, UUID resident) {
        Voyage.Data d = Voyage.Data.get(level.getServer());
        String dim = Voyage.dim(level);
        for (Outpost o : List.copyOf(d.allOutposts())) if (o.dim().equals(dim) && o.colonists().contains(resident)) {
            d.putOutpost(o.withColonists(o.colonists().stream().filter(u -> !u.equals(resident)).toList()));
            if (level.getEntity(resident) == null) continue;
            level.getEntity(resident).getPersistentData().remove(Outposts.TAG);
            if (level.getEntity(resident) instanceof CreatureEntity c)
                dev.primordia.neoforge.tribe.TribeUpgradeData.applyColonist(c, dev.primordia.core.tribe.TribeUpgrades.State.NONE);
        }
    }

    /** Colonists whose Nest gave them other work make room for others. Called for a loaded colony. */
    static void prune(ServerLevel level, Outpost o) {
        for (UUID u : o.colonists())
            if (level.getEntity(u) instanceof CreatureEntity c && c.groupOwner().isEmpty() && !(NestJobs.lives(c) && c.work.role().equals(Roles.BUILDER))) left(level, u);
    }

    /** What a resident stands in for in a colony's food web: "gatherer" or "hunter" while it is fed and has that role, else "". */
    static String stands(CreatureEntity c) {
        String role = NestJobs.nestOf(c).filter(n -> !n.isUnfed(c.getUUID())).map(n -> c.work.role()).orElse("");
        return role.equals(Roles.GATHERER) || role.equals(Roles.HUNTER) ? role : "";
    }

    /** Builder pips of the workers a Nest fed. */
    public static int builderPips(List<dev.primordia.core.nest.NestDawn.Worker> workers) {
        return workers.stream().filter(w -> w.role().equals(Roles.BUILDER)).mapToInt(dev.primordia.core.nest.NestDawn.Worker::pips).sum();
    }
}
