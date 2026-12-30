package dev.primordia.neoforge.tribe;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What standing huts and town buildings do in the world, beyond their numbers: members sleep in the straw beds of
 * Dens and the beds of Houses, eat the dawn meal at the Larder or Granary, rest at the Mender's Hut when hurt, drum
 * at the Drum Circle, and Watch Posts and Watchtowers shoot at raiders and monsters with guards posted at their foot.
 * A wrecked or packed-up building does none of it: only finished ones are found.
 *
 * <p>Everything here reads the work board (where each building stands) and the world's blocks; nothing is saved.
 */
public final class HutLife {
    private HutLife() {}

    /** A Watch Post shoots this far, a Watchtower further: it is taller and built of stone. */
    public static final int POST_RANGE = 16, TOWER_RANGE = dev.primordia.core.civ.TownEffects.TOWER_RANGE;
    public static final double POST_DAMAGE = 3, TOWER_DAMAGE = 5;
    /** One shot per post every this many ticks. */
    static final int SHOT_PERIOD = 40;
    /** A member below this share of its health goes to rest at the Mender's Hut; it stays until it is whole. */
    public static final float HURT_SHARE = 0.5f;
    /** Health a proper meal at the Larder or Granary gives back. */
    public static final float MEAL_HEAL = 2;
    /** Marks a post's arrow, so it never hurts anyone but a foe. */
    static final String POST_ARROW = "primordia_post_arrow";

    public static void register() {
        WorldClock.every(SHOT_PERIOD, HutLife::watch);
        ArmFetch.register();
        NeoForge.EVENT_BUS.addListener(HutLife::arrowHit);
    }

    // ---- where the buildings stand -----------------------------------------------------------------------------

    /**
     * One standing building.
     *
     * @param base  the order's origin (the block its blueprint is anchored on)
     * @param floor an open spot to stand in its middle
     * @param top   the block above its highest block, in the middle
     * @param reach half its width, for stepping clear of it
     * @param beds  its straw beds and bed heads, in a steady order
     * @param level a town building's level, 1 for anything else
     */
    public record Place(BlockPos base, BlockPos floor, BlockPos top, double reach, List<BlockPos> beds, int level) {}

    private record Found(List<Place> places, long at) {}
    private static final ServerScoped<Map<String, Found>> PLACES = ServerScoped.of(() -> new HashMap<>()); // memory-only: where each settlement's buildings stand, rebuilt from the work board every 10 seconds

    /** A tribe's finished huts of a kind that stand in this level. */
    public static List<Place> huts(ServerLevel level, Tribe t, HutKind kind) {
        return cached(level, t.id() + "/hut/" + kind.id(), () -> {
            List<UUID> orders = new ArrayList<>();
            for (HutPlan h : TribeHuts.here(level.getServer(), t)) if (h.done() && h.kind() == kind) orders.add(h.order());
            return orders;
        });
    }

    /** A town's finished buildings of a kind that stand in this level. */
    public static List<Place> buildings(ServerLevel level, UUID town, TownBuilding kind) {
        return cached(level, town + "/town/" + kind.id, () -> {
            List<UUID> orders = new ArrayList<>();
            for (TownBuilding.Placed b : TownSavedData.get(level.getServer()).buildings(town)) if (b.done() && b.kind() == kind) orders.add(b.order());
            return orders;
        });
    }

    private static List<Place> cached(ServerLevel level, String key, java.util.function.Supplier<List<UUID>> orders) {
        String k = key + "@" + level.dimension().location();
        long now = level.getGameTime();
        Found f = PLACES.get().get(k);
        if (f != null && now - f.at() < 200 && now >= f.at()) return f.places();
        List<Place> out = new ArrayList<>();
        var board = WorkData.get(level.getServer()).board();
        for (UUID id : orders.get()) board.get(id).flatMap(o -> place(level, o)).ifPresent(out::add);
        PLACES.get().put(k, new Found(List.copyOf(out), now));
        return out;
    }

    /** Forgets what was found, so the next look reads the world again (a building finished, moved or wrecked; tests). */
    public static void refresh() {
        PLACES.get().clear();
    }

    static Optional<Place> place(ServerLevel level, WorkOrder o) {
        if (!level.dimension().location().toString().equals(o.dimension())) return Optional.empty();
        if (HutRooms.isRoom(o)) return HutRooms.place(level, o);
        List<BlockPos> blocks = TribeHuts.hutBlocks(o);
        if (blocks.isEmpty()) return Optional.empty();
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        List<BlockPos> beds = new ArrayList<>();
        for (BlockPos p : blocks) {
            if (!level.isLoaded(p)) return Optional.empty();
            minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
            minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
            minY = Math.min(minY, p.getY());
            if (!HutBlocks.isRoof(level.getBlockState(p))) maxY = Math.max(maxY, p.getY()); // the lookout stands under the thatch, not on it
            if (isBed(level.getBlockState(p))) beds.add(p);
        }
        beds.sort(Comparator.comparingLong(BlockPos::asLong));
        BlockPos centre = new BlockPos((minX + maxX) / 2, minY, (minZ + maxZ) / 2);
        BlockPos floor = TribeDay.floor(level, blocks).orElse(centre);
        // While it is raised it is still the building it was.
        int standing = dev.primordia.core.civ.BuildingLevels.levelOf(dev.primordia.neoforge.civ.TownRefits.from(level.getServer(), o).orElse(o.blueprint()));
        double reach = Math.max(maxX - minX, maxZ - minZ) / 2.0 + 0.5;
        return Optional.of(new Place(new BlockPos(o.x(), o.y(), o.z()), floor, new BlockPos(centre.getX(), maxY + 1, centre.getZ()), reach, List.copyOf(beds), standing));
    }

    /** A straw bed, or the head of a bed. */
    static boolean isBed(BlockState s) {
        return s.is(TribePaint.STRAW_BED.get()) || s.is(TribePaint.KELP_BED.get()) || s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.HEAD;
    }

    // ---- beds --------------------------------------------------------------------------------------------------

    /**
     * Every place to sleep the settlement has, in a steady order: the straw beds of its Dens, then the beds of its
     * town's Houses. A Den or House without beds yet (built before beds, until the builders add them) lends four spots
     * on its floor.
     */
    public static List<Vec3> beds(ServerLevel level, Tribe t) {
        List<Vec3> out = new ArrayList<>();
        List<Place> homes = new ArrayList<>(huts(level, t, HutKind.DEN));
        homes.addAll(buildings(level, t.id(), TownBuilding.HOUSE));
        for (Place p : homes) {
            if (!p.beds().isEmpty()) {
                for (BlockPos b : p.beds()) out.add(new Vec3(b.getX() + 0.5, b.getY(), b.getZ() + 0.5));
                continue;
            }
            for (int slot = 0; slot < 4; slot++)
                out.add(new Vec3(p.floor().getX() + 0.5 + (slot % 2 == 0 ? -0.6 : 0.6), p.floor().getY(), p.floor().getZ() + 0.5 + (slot < 2 ? -0.6 : 0.6)));
        }
        return out;
    }

    // ---- meals, rest and the drums -----------------------------------------------------------------------------

    /** Where the dawn meal is eaten: the town's Granary, else the tribe's Larder; empty means round the Totem. */
    public static Optional<BlockPos> mealSpot(ServerLevel level, Tribe t) {
        List<Place> g = buildings(level, t.id(), TownBuilding.GRANARY);
        if (g.isEmpty()) g = huts(level, t, HutKind.LARDER);
        return g.isEmpty() ? Optional.empty() : Optional.of(g.get(0).floor());
    }

    /** Where a hurt member rests: a bed of the Mender's Hut (its own, by {@code index}), else its floor. */
    public static Optional<Vec3> mendSpot(ServerLevel level, Tribe t, int index) {
        List<Place> m = huts(level, t, HutKind.MENDER);
        if (m.isEmpty()) return Optional.empty();
        Place p = m.get(0);
        BlockPos at = p.beds().isEmpty() ? p.floor() : p.beds().get(Math.floorMod(index, p.beds().size()));
        return Optional.of(Vec3.atBottomCenterOf(at));
    }

    /** The Drum Circle's fire, where the tribe gathers at dusk when it has one. */
    public static Optional<BlockPos> drumCircle(ServerLevel level, Tribe t) {
        List<Place> d = all(level, t, HutKind.DRUM_CIRCLE, HutKind.STAND_DRUM, HutKind.STAND_FLUTE, HutKind.STAND_HORN);
        return d.isEmpty() ? Optional.empty() : Optional.of(d.get(0).base());
    }

    /** Where fighters take their weapons: the Armoury, and the weapon racks from before it. */
    static List<Place> armouries(ServerLevel level, Tribe t) {
        return all(level, t, HutKind.ARMOURY, HutKind.RACK_CLUB, HutKind.RACK_AXE, HutKind.RACK_SPEAR);
    }

    /** For tests: whoever can't go on fetching a weapon has it now. */
    public static void forTestsArms(MinecraftServer server) { ArmFetch.tick(server); }

    private static List<Place> all(ServerLevel level, Tribe t, HutKind... kinds) {
        List<Place> out = new ArrayList<>();
        for (HutKind k : kinds) out.addAll(huts(level, t, k));
        return out;
    }

    // ---- guards ------------------------------------------------------------------------------------------------

    /**
     * Where a tribe guard holds its post: at the foot of a Watch Post, the guards spread over the posts in turn; at
     * the Totem while the tribe has none. In a camp under cover the first guard holds the mouth of its way in.
     */
    public static BlockPos guardPost(ServerLevel level, Tribe t, UUID guard) {
        List<Place> posts = huts(level, t, HutKind.WATCH_POST);
        if (posts.isEmpty()) return Tribes.totemPos(t);
        int i = TribeDay.guardIndex(t, guard);
        Optional<BlockPos> mouth = CampWay.mouth(level, Tribes.totemPos(t));
        if (mouth.isPresent()) {
            if (i % (posts.size() + 1) == 0) return mouth.get();
            i = i % (posts.size() + 1) - 1;
        }
        return posts.get(i % posts.size()).floor();
    }

    // ---- the watch ---------------------------------------------------------------------------------------------

    /** What a post shoots at: raiders, robbers and hostile mobs, never creepers (they would blow up the camp). */
    public static boolean foe(net.minecraft.world.entity.Entity e) {
        if (!(e instanceof LivingEntity l) || !l.isAlive()) return false;
        if (RivalRaids.isRaider(l) || dev.primordia.neoforge.civ.war.TownRaids.isRaider(l) || dev.primordia.neoforge.civ.rival.Robbery.isRobber(l)) return true;
        return l instanceof Enemy && !(l instanceof Creeper);
    }

    static void watch(MinecraftServer server) {
        for (Tribe t : TribeSavedData.get(server).all()) {
            ServerLevel level = Tribes.levelOf(server, t);
            if (level == null) continue;
            for (Place p : huts(level, t, HutKind.WATCH_POST)) shootFrom(level, p, POST_RANGE, POST_DAMAGE);
        }
        for (Town t : TownSavedData.get(server).all()) {
            for (ServerLevel level : server.getAllLevels()) {
                if (!level.dimension().location().toString().equals(t.hall().dim())) continue;
                for (Place p : buildings(level, t.id(), TownBuilding.WATCHTOWER)) shootFrom(level, p, dev.primordia.core.civ.TownEffects.towerRange(p.level()), TOWER_DAMAGE);
            }
        }
    }

    /**
     * The lookout on top looses one arrow at the nearest foe in range it can see. The arrow leaves from the edge of the
     * top on the foe's side, so the post's own roof is never in the way. Returns the foe shot at.
     */
    public static Optional<LivingEntity> shootFrom(ServerLevel level, Place p, int range, double damage) {
        if (!level.isLoaded(p.top())) return Optional.empty();
        Vec3 top = Vec3.atBottomCenterOf(p.top());
        List<LivingEntity> foes = level.getEntitiesOfClass(LivingEntity.class, new AABB(p.top()).inflate(range, range + p.top().getY() - p.base().getY(), range), HutLife::foe);
        foes.sort(Comparator.comparingDouble(e -> e.distanceToSqr(top)));
        for (LivingEntity foe : foes) {
            double dx = foe.getX() - top.x, dz = foe.getZ() - top.z;
            double flat = Math.sqrt(dx * dx + dz * dz);
            if (flat > range || flat < p.reach() + 1) continue; // under the post: the guards' business
            Vec3 from = new Vec3(top.x + dx / flat * (p.reach() + 0.6), top.y, top.z + dz / flat * (p.reach() + 0.6));
            Vec3 aim = new Vec3(foe.getX(), foe.getY(0.5), foe.getZ());
            if (level.clip(new ClipContext(from, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty())).getType() != HitResult.Type.MISS) continue;
            Arrow a = new Arrow(level, from.x, from.y, from.z, new ItemStack(Items.ARROW), null);
            double ax = foe.getX() - from.x, az = foe.getZ() - from.z, ay = foe.getY(0.33) - from.y, d = Math.sqrt(ax * ax + az * az);
            // A tower that sees further shoots harder, or its arrows would fall short and stray.
            float pull = Math.max(1, range / (float) TOWER_RANGE);
            a.shoot(ax, ay + d * 0.12 / pull, az, 2.0f * pull, 1.5f / pull);
            a.setBaseDamage(damage / (2.0 * pull)); // an arrow's damage is its base times its speed
            a.pickup = AbstractArrow.Pickup.DISALLOWED;
            a.getPersistentData().putBoolean(POST_ARROW, true);
            level.addFreshEntity(a);
            level.playSound(null, p.top(), PrimordiaSounds.GUARD_SHOOT.get(), SoundSource.NEUTRAL, 1, 1);
            return Optional.of(foe);
        }
        return Optional.empty();
    }

    /** A post's arrow passes anyone who is not a foe: members, players, animals. */
    static void arrowHit(ProjectileImpactEvent e) {
        if (!(e.getRayTraceResult() instanceof EntityHitResult hit) || !e.getProjectile().getPersistentData().getBoolean(POST_ARROW)) return;
        if (!foe(hit.getEntity())) e.setCanceled(true);
    }

    /** For game tests: is this one of a post's arrows? */
    public static boolean isPostArrow(net.minecraft.world.entity.Entity e) {
        return e instanceof Arrow && e.getPersistentData().getBoolean(POST_ARROW);
    }

    /** A member heals a little: at rest in a bed, at the Mender's Hut, after a proper meal. */
    static void mend(CreatureEntity c, float amount) {
        if (c.getHealth() < c.getMaxHealth()) c.heal(amount);
    }
}
