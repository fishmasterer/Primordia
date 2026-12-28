package dev.primordia.neoforge.civ.road;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.road.RoadRules;
import dev.primordia.core.civ.road.RouteLine;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.Robbery;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.horse.Llama;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;

/**
 * Caravans you can see (roads design, step 4). A caravan isn't walked 500 blocks: it keeps a timetable along its
 * road, leaving at dawn, resting at midday at a rest stop and arriving before dusk ({@link RoadRules#caravanAt}). When
 * someone is near where the timetable puts it, it appears there: a trader of the builder's species leading a pack
 * llama, walking the road. A rival city's carries the goods {@code Markets} put on it, and they lie on the road if it is beaten. Robbers holding a crate on the route stop it at their spot and go for the cart.
 */
public final class RoadCaravans {
    private RoadCaravans() {}

    static final String TAG = "PrimordiaCaravan";

    /** A caravan on the road: its leader and pack, and the road it walks. */
    /** @param held one number: how many seconds it has been far behind its place */
    record Shown(String road, CreatureEntity leader, Llama pack, int[] held) {}

    private static final dev.primordia.neoforge.util.ServerScoped<Map<String, Shown>> shown = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: caravans shown now, made again from the timetable

    /** The day each road last lost its caravan: it isn't seen there again until the next, so nobody can hunt one after another. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<String, Long>> beaten = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: at worst a caravan is seen again after a restart

    static void register() {
        // The pack llama is the caravan's: nobody rides it off, opens its chest or leads it away.
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) -> {
            if (e.getTarget() instanceof Llama && isCaravan(e.getTarget())) e.setCanceled(true);
        });
    }

    static void tick(MinecraftServer server) {
        Map<String, Run> runs = new HashMap<>();
        for (Run r : runs(server)) runs.put(r.road().key(), r);
        for (String k : List.copyOf(shown.get().keySet())) {
            Run r = runs.get(k);
            Shown s = shown.get().get(k);
            if (s.leader().isDeadOrDying()) {
                beaten.get().put(k, WorldClock.day(server));
                if (r != null && s.leader().level() instanceof ServerLevel l) dev.primordia.neoforge.civ.rival.Markets.robbed(l, s.leader().blockPosition(), r.road().builder, r.road().target,
                        s.leader().getKillCredit() instanceof ServerPlayer p ? p : null);
            }
            if (r == null || !s.leader().isAlive() || r.where().isEmpty() || !seen(server, r)) dismiss(k);
        }
        for (Run r : runs.values()) {
            if (r.where().isEmpty() || !seen(server, r)) continue;
            Shown s = shown.get().get(r.road().key());
            if (s == null) {
                if (beaten.get().getOrDefault(r.road().key(), -1L) != WorldClock.day(server)) show(server, r);
                continue;
            }
            walk(r, s);
        }
    }

    /** A caravan running today: its road, the level, its trader's body and owner, and where the timetable has it. */
    record Run(Roads.Road road, ServerLevel level, Genome body, Owner owner, String name, Optional<BlockPos> where) {}

    /**
     * The caravans on the road today: each of a town's routes with a crate carried today (and a line), and each
     * rival road between two cities.
     */
    static List<Run> runs(MinecraftServer server) {
        List<Run> out = new ArrayList<>();
        long dayTime = WorldClock.dayTime(server);
        for (Roads.Road r : Roads.Data.get(server).all()) {
            if (!r.line.usable()) continue;
            Optional<Town> town = TownSavedData.get(server).get(r.builder);
            Optional<RivalCity> cityBuilder = RivalCityData.get(server).get(r.builder);
            String dim;
            Genome body;
            Owner owner;
            String name;
            if (town.isPresent()) {
                Optional<Robbery.Ambush> held = Robbery.Data.get(server).of(town.get().id()).filter(a -> a.city().equals(r.target));
                if (TradeRoutes.doneToday(server, r.target, town.get().id()) == 0 && held.isEmpty()) continue;
                dim = town.get().hall().dim();
                body = TribeSavedData.get(server).get(town.get().id()).map(t -> t.copy().body()).orElse(null);
                owner = Owner.settlement(town.get().id());
                name = town.get().name();
            } else if (cityBuilder.isPresent() && r.finished && r.target != null && RivalCityData.get(server).get(r.target).isPresent()) {
                if (dev.primordia.neoforge.civ.rival.Markets.load(server, r.builder, r.target).isEmpty()) continue; // nothing to carry today
                dim = cityBuilder.get().dim();
                body = SpeciesRegistry.get(server).find(cityBuilder.get().species()).map(s -> s.body()).orElse(null);
                owner = Owner.settlement(cityBuilder.get().id());
                name = cityBuilder.get().name();
            } else continue;
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(dim)));
            if (level == null || body == null) continue;
            out.add(new Run(r, level, body, owner, name, where(server, level, r, town, dayTime)));
        }
        return out;
    }

    /** Where the timetable has the caravan now, or empty off the road. A held crate stops it at the robbers' spot. */
    static Optional<BlockPos> where(MinecraftServer server, ServerLevel level, Roads.Road r, Optional<Town> town, long dayTime) {
        double len = r.line.length();
        OptionalDouble t = RoadRules.caravanAt(dayTime, len, rest(server, r, town));
        if (t.isEmpty()) return Optional.empty();
        double along = t.getAsDouble();
        if (town.isPresent()) {
            Optional<Robbery.Ambush> held = Robbery.Data.get(server).of(town.get().id()).filter(a -> a.city().equals(r.target));
            if (held.isPresent()) along = Math.min(along, r.line.project(held.get().x(), held.get().z()).t());
        }
        RouteLine.Point p = r.line.at(along);
        return Roads.ground(level, p.x(), p.z()).map(g -> new BlockPos(p.x(), g.y() + 1, p.z()));
    }

    /** Where along the road the caravan rests at midday: the rest stop nearest the middle, or the middle. */
    static double rest(MinecraftServer server, Roads.Road r, Optional<Town> town) {
        double len = r.line.length();
        if (town.isEmpty()) return len / 2;
        double best = len / 2, bd = Double.MAX_VALUE;
        for (BlockPos stop : dev.primordia.neoforge.civ.travel.Waystations.restStops(server, town.get().id())) {
            var a = r.line.project(stop.getX() + 0.5, stop.getZ() + 0.5);
            if (a.off() > dev.primordia.core.civ.rival.RobberyRules.LANE) continue;
            double d = Math.abs(a.t() - len / 2);
            if (d < bd) { bd = d; best = a.t(); }
        }
        return best;
    }

    static boolean seen(MinecraftServer server, Run r) {
        if (r.where().isEmpty() || !r.level().isLoaded(r.where().get())) return false;
        BlockPos at = r.where().get();
        for (ServerPlayer p : r.level().players())
            if (!p.isSpectator() && Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ()) <= RoadRules.SEE_CARAVAN) return true;
        return false;
    }

    static void show(MinecraftServer server, Run r) {
        BlockPos at = r.where().get();
        CreatureEntity leader = Primordia.CREATURE.get().create(r.level());
        Llama pack = EntityType.LLAMA.create(r.level());
        if (leader == null || pack == null) return;
        leader.setGenome(r.body());
        leader.setGroupOwner(r.owner());
        leader.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        leader.addTag(TAG);
        leader.addTag(TAG + ":" + r.road().builder);
        leader.setCustomName(Component.translatable("primordia.ui.road.caravan_name", r.name()));
        pack.moveTo(at.getX() + 0.5, at.getY(), at.getZ() - 1.5, 0, 0);
        pack.setChest(true);
        pack.setTamed(true);
        pack.addTag(TAG);
        pack.setInvulnerable(true);
        if (!r.level().addFreshEntity(leader)) return;
        if (!r.level().addFreshEntity(pack)) { leader.discard(); return; }
        leader.addTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
        shown.get().put(r.road().key(), new Shown(r.road().key(), leader, pack, new int[1]));
    }

    /** The trader walks toward where the timetable has it; far behind (it got stuck), it catches up at once. */
    static void walk(Run r, Shown s) {
        BlockPos at = r.where().get();
        CreatureEntity c = s.leader();
        // Not on a lead, which would drop one whenever it snapped: the llama walks after its trader.
        if (s.pack().distanceToSqr(c) > 9) s.pack().getNavigation().moveTo(c, 1.2);
        double d = Math.hypot(c.getX() - at.getX(), c.getZ() - at.getZ());
        s.held()[0] = d > 32 ? s.held()[0] + 1 : 0;
        if (d > 32 && dev.primordia.neoforge.civ.vehicle.RoadDriver.lost(r.level(), c, net.minecraft.world.phys.Vec3.atBottomCenterOf(at), s.held()[0]) && !Grounds.hole(r.level(), at.getX(), at.getZ()) && !Grounds.roof(r.level(), net.minecraft.world.phys.Vec3.atBottomCenterOf(at))) {
            c.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            s.pack().teleportTo(at.getX() + 0.5, at.getY(), at.getZ() - 1.5);
        } else if (d > 2 && c.getTarget() == null) c.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, d > 12 ? 1.1 : 0.7); // it hurries while it is behind
    }

    static void dismiss(String key) {
        Shown s = shown.get().remove(key);
        if (s == null) return;
        if (!s.leader().isRemoved()) s.leader().discard();
        if (!s.pack().isRemoved()) s.pack().discard();
    }

    /** Whether an entity is a caravan shown on a road (never kept: one saved with its chunk is dropped on load). */
    public static boolean isCaravan(Entity e) {
        return e.getTags().contains(TAG);
    }

    /** Whether an entity is a caravan of this town: robbers holding its crate go for it. */
    public static boolean isCaravanOf(Entity e, UUID town) {
        return e.getTags().contains(TAG + ":" + town);
    }

    /** For tests: the caravan shown on a road, if any. */
    public static Optional<CreatureEntity> forTestsShown(UUID builder, UUID target) {
        return Optional.ofNullable(shown.get().get(builder + " " + target)).map(Shown::leader);
    }

    /** For tests: where a town's caravan to {@code city} rests at midday. */
    public static double rest(MinecraftServer server, UUID town, UUID city) {
        return Roads.Data.get(server).get(town, city).map(r -> rest(server, r, TownSavedData.get(server).get(town))).orElse(-1.0);
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }
}
