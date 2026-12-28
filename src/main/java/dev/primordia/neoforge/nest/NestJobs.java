package dev.primordia.neoforge.nest;

import dev.primordia.core.companion.Order;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.job.Needs;
import dev.primordia.core.job.Reason;
import dev.primordia.core.nest.NestService;
import dev.primordia.core.nest.NestWork;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.core.work.Job;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.job.Activities;
import dev.primordia.neoforge.job.Jobs;
import dev.primordia.neoforge.tribe.TribePaint;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The work of a Nest's residents on the server (Nest system design, step 3): who has which role
 * ({@link NestWork#assign}), the dawn meal, the day they keep, and where goods go. What each role does when you are near
 * is in {@link NestGoals}. A camp's residents are its tribe's members, so their jobs are the tribe's, not these.
 */
public final class NestJobs {
    private NestJobs() {}

    /** The reason a resident that got no meal this dawn rests. */
    public static final String UNFED = "unfed";
    /** The Nest's item store is full and there is no chest or barrel near it for the overflow. */
    public static final String NO_CHEST = "no_chest";
    /** The planet is Barren and the resident isn't from there: it rests until the planet is Sheltered. */
    public static final String BARREN = "barren";
    /** It fainted and is getting well. */
    public static final String RECOVERING = "recovering";
    /** A Healer won't get a downed creature up with an enemy this close. */
    public static final String ENEMY_NEAR = "enemy_near";

    /** Lives at a Reef Nest with no way to breathe there. */
    public static final String CANT_BREATHE = "cant_breathe";

    // ---- who is who ----------------------------------------------------------------------------------------------

    /** The Nest {@code c} lives and works at, if it is loaded and the creature is up and not a tribe's. */
    public static Optional<NestBlockEntity> nestOf(CreatureEntity c) {
        if (!lives(c) || c.isDowned() || !(c.level() instanceof ServerLevel level) || !level.isLoaded(c.keptAt())) return Optional.empty();
        return level.getBlockEntity(c.keptAt()) instanceof NestBlockEntity n && n.hasResident(c.getUUID()) ? Optional.of(n) : Optional.empty();
    }

    /** Lives at a Nest that isn't a tribe's camp: its work is the Nest's, never the job a pack creature does at a post. */
    public static boolean lives(CreatureEntity c) {
        return c.order() == Order.NEST && c.keptAt() != null && c.isTame() && c.groupOwner().isEmpty() && !dev.primordia.neoforge.tribe.Pens.penned(c);
    }

    /** Working at {@code role} right now: it has the role, it was fed, and the day says work. */
    public static boolean does(CreatureEntity c, String role) {
        if (!lives(c) || c.isBaby() || c.getTarget() != null && c.getTarget().isAlive() || !c.work.role().equals(role)) return false;
        return nestOf(c).map(n -> doing(c, n) == DayRoutine.Doing.WORK && !n.isUnfed(c.getUUID())).orElse(false);
    }

    /** Whether this resident stands up for the whole Nest: its fed Guards, and residents with no role, as before roles. */
    public static boolean defends(CreatureEntity c) {
        String role = c.work.role();
        if (role.isEmpty()) return true;
        return role.equals(Roles.GUARD) && !nestOf(c).map(n -> n.isUnfed(c.getUUID())).orElse(false);
    }

    /** Whether a Nest's Builder may work on a plan at {@code at} now. */
    public static boolean builds(CreatureEntity c, BlockPos at) {
        return does(c, Roles.BUILDER) && (nestOf(c).map(n -> inGround(n, at, 0)).orElse(false) || dev.primordia.neoforge.voyage.PlanetNests.buildsFor(c, at));
    }

    /** What the day asks of a resident now ({@link DayRoutine}, the tribe's own day). */
    public static DayRoutine.Doing doing(CreatureEntity c, NestBlockEntity nest) {
        String role = c.work.role();
        return DayRoutine.doing(c.level().getDayTime(), new DayRoutine.Who(c.isBaby(), role, index(nest, c.getUUID(), ""), index(nest, c.getUUID(), Roles.GUARD), false, false, false));
    }

    /** A resident's place among those with {@code role} ("" for among everyone), in the order they came. */
    static int index(NestBlockEntity nest, UUID id, String role) {
        int n = 0;
        for (Resident r : nest.residents().values()) {
            if (r.id().equals(id)) return n;
            if (role.isEmpty() || r.working().equals(role)) n++;
        }
        return n;
    }

    /** A body's ratings with what long service adds ({@link NestService}). */
    public static Map<String, dev.primordia.core.nest.NestRoles.Rating> ratings(Optional<dev.primordia.core.genome.Genome> body, Map<String, Integer> days) {
        return body.map(b -> NestService.with(Jobs.rate(b), NestService.seasoned(days))).orElse(Map.of());
    }

    // ---- handing out roles ---------------------------------------------------------------------------------------

    private static NestWork.Worker worker(Resident r) {
        return new NestWork.Worker(r.id(), ratings(r.body(), r.days()), r.pinned() ? r.role() : r.working(), r.pinned());
    }

    /** Works out every resident's role from the Nest's own list and keeps it there. */
    public static void assign(NestBlockEntity nest) {
        if (nest.isCamp()) return;
        List<Resident> all = List.copyOf(nest.residents().values());
        Map<UUID, String> roles = NestWork.assign(all.stream().filter(r -> !barred(nest, r)).map(NestJobs::worker).toList(), nest.nestLevel(), nest.auto());
        for (Resident r : all) {
            // A pin to a role that isn't open yet is kept for when it is; a body not known yet keeps what it had.
            if (r.body().isEmpty()) continue;
            nest.setWorking(r.id(), roles.getOrDefault(r.id(), ""));
        }
        if (nest.getLevel() instanceof ServerLevel level)
            for (Resident r : all) if (level.getEntity(r.id()) instanceof CreatureEntity c && lives(c)) sync(nest, c);
    }

    /** Whether a resident fainted and is getting well. */
    static boolean recovers(NestBlockEntity nest, UUID id) {
        return nest.getLevel() instanceof ServerLevel level && Fainting.recovers(level.getServer(), nest.owner(), id);
    }

    /** Whether a resident can't work: this planet is Barren to it ({@code PlanetNests}), it is recovering, or it can't breathe where its Nest is. Its pin is kept for when it can. */
    static boolean barred(NestBlockEntity nest, Resident r) {
        return nest.getLevel() instanceof ServerLevel level && (dev.primordia.neoforge.voyage.PlanetNests.barred(level, r) || recovers(nest, r.id())
                || NestPlaces.breathless(level, nest, r.id()));
    }

    /** Puts the Nest's word on a loaded resident: its role, and the building or guarding job that runs it. */
    public static void sync(NestBlockEntity nest, CreatureEntity c) {
        if (!lives(c) || nest.isCamp()) return;
        Resident r = nest.residents().get(c.getUUID());
        if (r == null) return;
        if (c.work.role().isEmpty() && c.work.job() != Job.NONE && !r.pinned() && !barred(nest, r)) {
            // Given a job before Nests had roles: that was its owner's pick.
            nest.setPin(r.id(), c.work.job().id());
            if (NestWork.open(nest.nestLevel()).contains(c.work.job().id())) nest.setWorking(r.id(), c.work.job().id());
            r = nest.residents().get(r.id());
        }
        if (!c.work.role().equals(r.working())) {
            c.work.dropCarried(c);
            Activities.clear(c.getUUID());
        }
        c.work.setRole(r.working());
        c.work.setDays(r.days());
        c.work.setPin(r.pinned() ? r.role() : "");
        Job job = Job.forNest(r.working());
        if (c.work.job() != job || (job.hasPost() && !c.work.post().equals(Optional.of(nest.getBlockPos())))) c.work.set(c, job, nest.getBlockPos());
    }

    /** Pins a resident to a role, or with "" hands it back to Auto. False if it can't: not open, or its body can't do it. */
    public static boolean pin(NestBlockEntity nest, UUID id, String role) {
        Resident r = nest.residents().get(id);
        if (r == null || nest.isCamp()) return false;
        if (!role.isEmpty() && (!NestWork.open(nest.nestLevel()).contains(role)
                || r.body().map(b -> Jobs.rate(b).get(role).pips()).orElse(0) == 0)) return false;
        nest.setPin(id, role);
        assign(nest);
        return true;
    }

    // ---- the Nest's own tick -------------------------------------------------------------------------------------

    /** A loaded Nest's land is looked over again this often. */
    private static final int LOOK_TICKS = 2400;

    /**
     * Every two seconds at an owned, loaded Nest: roles for anyone new, a late meal for whoever missed the dawn's
     * ({@link NestDawnPay}), and now and then a look at the land. A camp's item store empties into its
     * town's chests or its Totem's stores.
     */
    public static void tick(ServerLevel level, NestBlockEntity nest) {
        if (nest.owner() == null) return;
        NestYard yard = nest.yard();
        if (nest.isCamp()) {
            if (!yard.store().isEmpty() && level.getBlockEntity(nest.getBlockPos().above()) instanceof Container totem) {
                // What outposts sent: into the nearest Town Chest once the tribe has a town, else the Totem's stores.
                List<Container> into = new ArrayList<>(dev.primordia.neoforge.tribe.TownJobs.chestOf(level, nest.getBlockPos()).stream().toList());
                into.add(totem);
                empty(yard.store(), into);
            }
            if (level.getGameTime() % LOOK_TICKS < 40) NestScouts.lookRound(level, nest);
            return;
        }
        credit(level, nest, yard);
        assign(nest);
        for (UUID id : yard.unfed()) {
            if (!nest.hasResident(id)) yard.unfed.remove(id);
            else if (nest.food() >= NestWork.MEAL) {
                nest.takeFood(NestWork.MEAL);
                yard.unfed.remove(id);
            }
        }
        NestDawnPay.watched(level, yard, 40);
        yard.dim.clear();
        for (Resident r : nest.residents().values())
            if (level.getEntity(r.id()) instanceof CreatureEntity c && NestPlaces.sight(level, nest, c) < 1) yard.dim.add(r.id());
        if (level.getGameTime() % 200 < 40) yard.beds = ground(level, nest).beds().size();
        if (yard.land == dev.primordia.core.nest.NestDawn.Land.UNSEEN || level.getGameTime() % LOOK_TICKS < 40) yard.land = NestLand.look(level, nest);
        if (level.getGameTime() % LOOK_TICKS < 40) NestScouts.lookRound(level, nest);
    }

    /** Hands residents the working days the dawn counted, and tells their owner of one that became Seasoned. */
    static void credit(ServerLevel level, NestBlockEntity nest, NestYard yard) {
        for (var e : List.copyOf(yard.served.entrySet())) {
            Resident r = nest.residents().get(e.getKey());
            if (r == null) continue;
            List<String> before = NestService.seasoned(r.days());
            nest.serve(r.id(), e.getValue());
            for (String role : NestService.seasoned(NestService.plus(r.days(), e.getValue())))
                if (!before.contains(role) && level.getServer().getPlayerList().getPlayer(nest.owner()) instanceof net.minecraft.server.level.ServerPlayer p)
                    dev.primordia.neoforge.util.Notify.event(p, "pack", "nest.work.seasoned", r.name(), net.minecraft.network.chat.Component.translatable("primordia.ui.journal.pack.job." + role));
        }
        yard.served.clear();
    }

    /** Moves what fits from one store into others. */
    private static void empty(Container from, List<Container> into) {
        for (int i = 0; i < from.getContainerSize(); i++) if (!from.getItem(i).isEmpty()) from.setItem(i, put(into, from.getItem(i)));
    }

    /** Puts a stack into the first of these with room; returns what is left. */
    static ItemStack put(List<? extends Container> into, ItemStack s) {
        ItemStack rest = s.copy();
        for (Container c : into) {
            if (rest.isEmpty()) break;
            rest = HopperBlockEntity.addItem(null, c, rest, null);
        }
        return rest;
    }

    /** Every two seconds for a loaded resident: the bubble over one that has been stuck for ten seconds. */
    public static void watch(CreatureEntity c) {
        if (nestOf(c).filter(n -> NestPlaces.breathless((ServerLevel) c.level(), n, c.getUUID())).isPresent()) {
            c.setStatus(dev.primordia.core.companion.StatusBoard.Reason.STUCK, CANT_BREATHE);
            return;
        }
        var a = Activities.of(c.getUUID());
        boolean stuck = Needs.stuck(a, c.level().getGameTime()) && !Reason.code(a.reason()).equals(Reason.NO_MATERIALS)
                && Needs.fixable(a.reason());
        if (stuck) c.setStatus(dev.primordia.core.companion.StatusBoard.Reason.STUCK, a.reason());
        else c.clearStatus(dev.primordia.core.companion.StatusBoard.Reason.STUCK);
    }

    // ---- the ground ----------------------------------------------------------------------------------------------

    /** What stands in a Nest's ground: beds of any kind, eggs and the campfire nearest the Nest, or at a Reef Nest the nearest warm vent. Looked up again every ten seconds. */
    record Ground(long found, List<BlockPos> beds, Optional<BlockPos> fire, List<BlockPos> eggs) {}

    private static final ServerScoped<Map<GlobalPos, Ground>> GROUND = ServerScoped.of(() -> new HashMap<>()); // memory-only: rebuilt from the world

    static Ground ground(ServerLevel level, NestBlockEntity nest) {
        GlobalPos key = GlobalPos.of(level.dimension(), nest.getBlockPos());
        long now = level.getGameTime();
        Ground g = GROUND.get().get(key);
        if (g != null && now >= g.found() && now - g.found() < 200) return g;
        List<BlockPos> found = find(level, nest.getBlockPos(), nest.radius(), 12, s -> s.is(TribePaint.NEST_BEDS) || s.getBlock() instanceof CampfireBlock || s.is(dev.primordia.neoforge.Primordia.CREATURE_EGG.get()), 128);
        boolean reef = nest.place() == dev.primordia.core.dwell.Dwelling.WATER;
        List<BlockPos> vents = reef ? find(level, nest.getBlockPos(), nest.radius(), 12, s -> s.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK), 128) : List.of();
        found.sort(Comparator.comparingDouble(p -> p.distSqr(nest.getBlockPos())));
        g = new Ground(now, found.stream().filter(p -> level.getBlockState(p).is(TribePaint.NEST_BEDS)).toList(),
                reef ? vents.stream().map(BlockPos::above).filter(p -> level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).is(net.minecraft.tags.FluidTags.WATER))
                        .min(Comparator.comparingDouble(p -> p.distSqr(nest.getBlockPos())))
                        : found.stream().filter(p -> level.getBlockState(p).getBlock() instanceof CampfireBlock && level.getFluidState(p).isEmpty()).findFirst(), // none burns under water
                found.stream().filter(p -> level.getBlockState(p).is(dev.primordia.neoforge.Primordia.CREATURE_EGG.get())).toList());
        GROUND.get().put(key, g);
        return g;
    }

    /** Forgets what was found round a Nest, so the next look is fresh. */
    public static void lookAgain(ServerLevel level, BlockPos nest) {
        GROUND.get().remove(GlobalPos.of(level.dimension(), nest));
    }

    /**
     * Blocks within {@code radius} across the ground and {@code height} up and down that match, in loaded chunks only.
     * Chunk sections that hold no such block at all are skipped, so looking over a whole Nest's ground stays cheap.
     */
    public static List<BlockPos> find(ServerLevel level, BlockPos centre, int radius, int height, Predicate<BlockState> which, int limit) {
        List<BlockPos> out = new ArrayList<>();
        int lowY = Math.max(level.getMinBuildHeight(), centre.getY() - height), highY = Math.min(level.getMaxBuildHeight() - 1, centre.getY() + height);
        for (int cx = SectionPos.blockToSectionCoord(centre.getX() - radius); cx <= SectionPos.blockToSectionCoord(centre.getX() + radius); cx++)
            for (int cz = SectionPos.blockToSectionCoord(centre.getZ() - radius); cz <= SectionPos.blockToSectionCoord(centre.getZ() + radius); cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                var chunk = level.getChunk(cx, cz);
                for (int sy = SectionPos.blockToSectionCoord(lowY); sy <= SectionPos.blockToSectionCoord(highY); sy++) {
                    LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                    if (section.hasOnlyAir() || !section.maybeHas(which)) continue;
                    for (int i = 0; i < 4096; i++) {
                        int x = (cx << 4) + (i & 15), y = (sy << 4) + (i >> 8), z = (cz << 4) + (i >> 4 & 15);
                        long dx = x - centre.getX(), dz = z - centre.getZ();
                        if (y < lowY || y > highY || dx * dx + dz * dz > (long) radius * radius) continue;
                        if (!which.test(section.getBlockState(i & 15, i >> 8, i >> 4 & 15))) continue;
                        out.add(new BlockPos(x, y, z));
                        if (out.size() >= limit) return out;
                    }
                }
            }
        return out;
    }

    /** Within a Nest's ground, {@code beyond} blocks more allowed. */
    static boolean inGround(NestBlockEntity nest, BlockPos p, int beyond) {
        double dx = p.getX() - nest.getBlockPos().getX(), dz = p.getZ() - nest.getBlockPos().getZ(), r = nest.radius() + beyond;
        return dx * dx + dz * dz <= r * r;
    }

    // ---- goods ---------------------------------------------------------------------------------------------------

    /**
     * Food points one of this item gives the Nest: its hunger, and a little for wheat, pumpkins, melons, sea plants and
     * mushrooms, which a Gatherer brings as they are. 0 for anything that isn't food, or that does something to whoever eats it.
     */
    static int foodValue(ItemStack s) {
        if (s.is(Items.WHEAT)) return 2;
        if (s.is(Items.PUMPKIN)) return 3;
        if (s.is(Items.MELON)) return 6;
        if (s.is(Items.KELP) || s.is(Items.SEAGRASS) || s.is(Items.SEA_PICKLE) || s.is(Items.BROWN_MUSHROOM) || s.is(Items.RED_MUSHROOM)) return 1;
        FoodProperties f = s.get(DataComponents.FOOD);
        return f == null || !f.effects().isEmpty() && !s.is(Items.CHICKEN) ? 0 : f.nutrition();
    }

    /** The chests and barrels near the Nest, nearest first. */
    static List<Container> chests(ServerLevel level, NestBlockEntity nest) {
        return Building.containers(level, nest.getBlockPos(), NestWork.CHEST_RANGE);
    }

    /** Whether the residents have room for this: as food, in the Nest's item store, or in a chest near it. */
    static boolean takes(NestBlockEntity nest, List<Container> chests, ItemStack s) {
        if (foodValue(s) > 0 && nest.food() < NestBlockEntity.FOOD_CAPACITY) return true;
        return fits(nest.yard().store(), s) || chests.stream().anyMatch(c -> fits(c, s));
    }

    public static boolean fits(Container c, ItemStack s) {
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack in = c.getItem(i);
            if (c.canPlaceItem(i, s) && (in.isEmpty() || ItemStack.isSameItemSameComponents(in, s) && in.getCount() < in.getMaxStackSize())) return true;
        }
        return false;
    }

    /** Everywhere goods are kept: the item store and the chests near the Nest. */
    static List<Container> stores(ServerLevel level, NestBlockEntity nest) {
        List<Container> out = new ArrayList<>();
        out.add(nest.yard().store());
        out.addAll(chests(level, nest));
        return out;
    }

    /** Puts food into the Nest; returns what is left of the stack. */
    static ItemStack feed(NestBlockEntity nest, ItemStack s) {
        int each = foodValue(s);
        ItemStack left = s.copy();
        while (each > 0 && !left.isEmpty() && nest.food() < NestBlockEntity.FOOD_CAPACITY) {
            nest.addFood(each);
            left.shrink(1);
        }
        return left;
    }

    /**
     * Carries a load home a step further: food into the Nest, the rest into its item store or, for a Hauler, the chests
     * near it first; each falls back on the other. True once the load is off; with no room left it is held, and says why.
     */
    static boolean bringHome(CreatureEntity c, NestBlockEntity nest, TribeWorkRules.Progress walk, String task) {
        return bringHome(c, nest, walk, task, c.work.role().equals(dev.primordia.core.job.JobCatalogue.HAULER));
    }

    /**
     * As above; {@code moved} is true for goods that only moved about (a Hauler's, or what a Builder made at a Crafter
     * from the store's own things), which go to the chests first and aren't counted as brought in.
     */
    static boolean bringHome(CreatureEntity c, NestBlockEntity nest, TribeWorkRules.Progress walk, String task, boolean moved) {
        ServerLevel level = (ServerLevel) c.level();
        if (c.work.carriedCount() == 0) return true;
        boolean hauler = moved;
        boolean food = nest.food() < NestBlockEntity.FOOD_CAPACITY && c.work.carries(s -> foodValue(s) > 0);
        Container store = nest.yard().store();
        List<Container> chests = food ? List.of() : chests(level, nest).stream().filter(x -> c.work.carries(s -> fits(x, s))).toList();
        boolean chest = !food && !chests.isEmpty() && (hauler || !c.work.carries(s -> fits(store, s)));
        BlockPos to = chest ? ((BlockEntity) chests.get(0)).getBlockPos() : nest.getBlockPos();
        double left = Math.sqrt(to.distToCenterSqr(c.position()));
        if (left > TribeWorkRules.reach(2.5, c.getBbWidth())) {
            if (walk.stuck(left)) { // no way through for a body this wide: it is home rather than pacing with its load
                walk.reset();
                c.teleportNear(to.above(), 1);
            } else NestGoals.walkTo(c, to, 1.0);
            return false;
        }
        walk.reset();
        c.getNavigation().stop();
        int before = c.work.carriedCount();
        c.work.unload(s -> {
            ItemStack rest = food ? feed(nest, s) : put(chest ? chests : List.of(store), s);
            // A Hauler only moves about what is already here or was dropped; the others bring in something new.
            if (!hauler) {
                if (food) nest.yard().bring(NestYard.FOOD, (s.getCount() - rest.getCount()) * foodValue(s));
                else nest.yard().bring(NestYard.id(s), s.getCount() - rest.getCount());
            }
            return rest;
        });
        if (c.work.carriedCount() < before) {
            c.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            level.playSound(null, to, dev.primordia.neoforge.sound.PrimordiaSounds.GOODS_DROP.get(), net.minecraft.sounds.SoundSource.NEUTRAL, 0.5f, 1.0f);
        } else Activities.blocked(c, c.work.role(), task, chests(level, nest).isEmpty() ? NO_CHEST : Reason.STORE_FULL);
        return c.work.carriedCount() == 0;
    }

    /** The item store and chests of {@code owner}'s Nest whose ground holds {@code at}: its Builders pay for plans there from them. */
    public static List<Container> chestsFor(ServerLevel level, UUID owner, BlockPos at) {
        for (var e : NestLedger.ownedBy(level.getServer(), owner)) {
            if (e.dimension() != level.dimension() || !level.isLoaded(e.pos()) || !(level.getBlockEntity(e.pos()) instanceof NestBlockEntity nest)) continue;
            if (inGround(nest, at, 0)) return stores(level, nest);
        }
        return List.of();
    }
}
