package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.road.Grounds;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.Raids;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * A caravan as a party one can see (docs/roaming-parties.md, "Caravans"): whoever leads it rides its cart under a flag with the count of all
 * its guards, as a lord's bearer has, and a few of the guards walk beside the cart as a lord's soldiers walk behind him ({@link ArmyWalk}).
 * They are the caravan's own roster ({@link Roamers}), which is what robbers and lords weigh; these bodies only show it.
 */
public final class CartGuards {
    /** How many walk at most; the rest are the count on the flag. */
    public static final int WALK = 4;
    /** How far apart they follow, and how far to the side of the cart's way. */
    private static final double BEHIND_EACH = 2.5, ASIDE = 2;

    private static final ServerScoped<List<CartGuards>> OUT = ServerScoped.of(ArrayList::new); // memory-only: bodies, made again from each caravan when a player comes near

    private final java.util.UUID caravan;
    private final Entity cart;
    private final CreatureEntity leader;
    private final List<CreatureEntity> guards = new ArrayList<>();
    private final List<ArmyWalk> walks = new ArrayList<>();
    private final ArrayDeque<Vec3> trail = new ArrayDeque<>();

    private CartGuards(java.util.UUID caravan, Entity cart, CreatureEntity leader) {
        this.caravan = caravan;
        this.cart = cart;
        this.leader = leader;
    }

    public static void register() {
        WorldClock.every(10, CartGuards::tick);
    }

    /**
     * The guards of a caravan come to walk with its cart, whose leader rides it. Those who ride count among the guards: {@code aboard} of them.
     */
    public static CartGuards make(ServerLevel level, Roamer r, Entity cart, CreatureEntity leader, int aboard, int colour) {
        MinecraftServer server = level.getServer();
        CartGuards made = new CartGuards(r.id(), cart, leader);
        made.count(server, r);
        List<Squad> stacks = r.roster().stacks().stream().sorted(Comparator.comparing(Squad::rank).reversed()).toList();
        Optional<Genome> own = dev.primordia.neoforge.civ.rival.Caravans.workers(server, r.id()); // a player's caravan looks like their people
        int walk = Math.min(WALK, Roamers.number(server, r) - aboard);
        for (int i = 0; i < walk && !stacks.isEmpty(); i++) {
            Squad stack = stacks.get(i % stacks.size());
            Genome body = own.or(() -> SpeciesRegistry.get(server).find(stack.species()).map(x -> x.body())).orElse(null);
            CreatureEntity e = body == null ? null : Armies.fighter(level, r.id(), stack, body, colour).orElse(null);
            if (e == null) break;
            e.setInvulnerable(true);
            double side = i % 2 == 0 ? ASIDE : -ASIDE, back = 2 + i / 2 * BEHIND_EACH, yaw = Math.toRadians(cart.getYRot());
            BlockPos at = Grounds.top(level, new dev.primordia.core.civ.road.Footing.Spot((int) Math.floor(cart.getX() + Math.cos(yaw) * side + Math.sin(yaw) * back),
                    (int) Math.floor(cart.getZ() + Math.sin(yaw) * side - Math.cos(yaw) * back)));
            Armies.set(level, e, Math.abs(at.getY() - cart.getY()) > 4 ? cart.blockPosition().below() : at.below());
            if (!level.addFreshEntity(e)) {
                Armies.unmake(e);
                break;
            }
            e.addTag(Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
            made.guards.add(e);
            made.walks.add(new ArmyWalk(e, false, leader));
        }
        OUT.get().add(made);
        return made;
    }

    /** The flag over its leader says how many they are, all told. */
    public void count(MinecraftServer server, Roamer r) {
        leader.setArmyFlag(Roamers.number(server, r));
    }

    /** The caravan they are. */
    public java.util.UUID caravan() {
        return caravan;
    }

    /** Who leads a caravan, if it is there to be seen. */
    public static Optional<CreatureEntity> leader(java.util.UUID caravan) {
        return OUT.get().stream().filter(g -> g.caravan.equals(caravan) && !g.leader.isRemoved()).map(g -> g.leader).findFirst();
    }

    public List<CreatureEntity> walking() {
        return List.copyOf(guards);
    }

    /** They are gone from the road, with their cart. */
    public void leave() {
        OUT.get().remove(this);
        guards.forEach(Armies::unmake);
        guards.clear();
        walks.clear();
    }

    /** The caravan a creature walks beside, if it is one of these. */
    public static Optional<CartGuards> of(Entity e) {
        return OUT.get().stream().filter(g -> g.leader == e || g.guards.contains(e)).findFirst();
    }

    private static void tick(MinecraftServer server) {
        for (CartGuards g : List.copyOf(OUT.get())) {
            if (g.cart.isRemoved() || g.leader.isRemoved()) g.leave();
            else g.follow();
        }
    }

    /** Each walks where the cart has been, two abreast on either side of its way. */
    private void follow() {
        Vec3 at = cart.position();
        if (trail.isEmpty() || trail.peekFirst().distanceToSqr(at) >= BEHIND_EACH * BEHIND_EACH) trail.addFirst(at);
        while (trail.size() > WALK / 2 + 2) trail.removeLast();
        List<Vec3> way = List.copyOf(trail);
        for (int i = 0; i < guards.size(); i++) {
            CreatureEntity c = guards.get(i);
            if (c.isRemoved()) continue;
            int n = Math.min(way.size() - 1, 1 + i / 2);
            Vec3 spot = way.get(n), on = way.get(Math.max(0, n - 1)).subtract(spot);
            double far = Math.hypot(on.x, on.z), side = i % 2 == 0 ? ASIDE : -ASIDE;
            Vec3 to = far < 0.1 ? spot : spot.add(-on.z / far * side, 0, on.x / far * side);
            double speed = CompanionRules.catchUp(c.getAttributeValue(Attributes.MOVEMENT_SPEED));
            walks.get(i).to(to, false, c.position().distanceTo(to) > 4 ? speed * 1.15 : Math.max(1, speed * 0.8), 1);
        }
    }
}
