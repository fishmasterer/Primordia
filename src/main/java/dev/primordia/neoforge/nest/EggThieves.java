package dev.primordia.neoforge.nest;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.nest.EggThiefRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.breeding.EggBlockEntity;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.CampWay;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.Where;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * The one of a Nest raid that wants an egg ({@link EggThiefRules}). It goes for the nearest egg to it: one of the
 * owner's, or a turtle or sniffer egg put out as a decoy. It carries the egg in its own saved data, so an egg is
 * never lost with its chunk or with the world closing.
 */
public final class EggThieves {
    private EggThieves() {}

    private static final TagKey<Block> DECOYS = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "thief_decoys"));
    /** On a thief: what it carries. */
    private static final String CARRIES = "PrimordiaStolenEgg", EGG = "Egg", DECOY = "Decoy", OWNER = "Owner";

    /** One that runs with an egg. */
    private static final class Run {
        final CreatureEntity thief;
        final BlockPos nest;
        final Vec3 from;
        final Dwelling place;
        final long since;

        Run(CreatureEntity thief, BlockPos nest, Vec3 from, Dwelling place, long since) {
            this.thief = thief;
            this.nest = nest;
            this.from = from;
            this.place = place;
            this.since = since;
        }
    }

    private static final ServerScoped<List<Run>> RUNS = ServerScoped.of(ArrayList::new); // memory-only: what a thief carries is saved on it, and set down when it is next loaded
    private static final ServerScoped<List<CreatureEntity>> LEFT = ServerScoped.of(ArrayList::new); // memory-only: thieves of a run that is over, whose egg is set down this tick

    /** The raiders are here: whether one of them is after an egg, and which. */
    static void arrive(ServerLevel level, Raids.Raid r) {
        if (!EggThiefRules.comes(r.wantsEggs, r.raiders.size()) || !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;
        CreatureEntity thief = r.raiders.getLast();
        BlockPos egg = nearest(level, r.nest, r.owner, thief.position());
        if (egg == null) return;
        r.thief = thief;
        r.egg = egg;
        r.thiefFrom = thief.position();
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(r.owner);
        if (owner != null) Notify.event(owner, "pack", "nest.thief.comes", r.name);
    }

    @Nullable
    private static BlockPos nearest(ServerLevel level, BlockPos nest, UUID owner, Vec3 to) {
        BlockPos best = null;
        for (BlockPos p : BlockPos.betweenClosed(nest.offset(-EggThiefRules.NEAR, -EggThiefRules.UP, -EggThiefRules.NEAR), nest.offset(EggThiefRules.NEAR, EggThiefRules.UP, EggThiefRules.NEAR)))
            if (wants(level, p, owner) && (best == null || p.distToCenterSqr(to) < best.distToCenterSqr(to))) best = p.immutable();
        return best;
    }

    private static boolean wants(ServerLevel level, BlockPos p, UUID owner) {
        BlockState s = level.getBlockState(p);
        return s.is(DECOYS) || s.is(Primordia.CREATURE_EGG.get()) && level.getBlockEntity(p) instanceof EggBlockEntity egg && egg.data() != null && owner.equals(egg.keeper());
    }

    /** The thief's turn in its raid. True while it is after an egg or has just taken it, and so not after the food. */
    static boolean seeks(ServerLevel level, Raids.Raid r, CreatureEntity c, long now) {
        if (c != r.thief || r.egg == null) return false;
        if (now > r.arriveAt + EggThiefRules.SEEKS_TICKS || !wants(level, r.egg, r.owner)) {
            r.egg = null;
            return false;
        }
        c.setTarget(null);
        if (!reaches(level, c, r.egg)) {
            if (c.getNavigation().isDone() || now % 20 < 10) {
                if (r.place == Dwelling.UNDERGROUND) CampWay.approach(level, c, r.egg, 1.15);
                else c.getNavigation().moveTo(r.egg.getX() + 0.5, r.egg.getY(), r.egg.getZ() + 0.5, 1.15);
            }
            return true;
        }
        take(level, r, c, now);
        return true;
    }

    /** Close to it, with nothing solid between. */
    private static boolean reaches(ServerLevel level, CreatureEntity c, BlockPos egg) {
        Vec3 at = Vec3.atBottomCenterOf(egg).add(0, 0.3, 0);
        if (c.getBoundingBox().distanceToSqr(at) > EggThiefRules.REACH * EggThiefRules.REACH) return false;
        var hit = level.clip(new ClipContext(c.getEyePosition(), at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(egg);
    }

    private static void take(ServerLevel level, Raids.Raid r, CreatureEntity c, long now) {
        BlockPos at = r.egg;
        r.egg = null;
        r.raiders.remove(c); // the raid goes on without it
        BlockState state = level.getBlockState(at);
        CompoundTag carries = new CompoundTag();
        carries.putUUID(OWNER, r.owner);
        if (level.getBlockEntity(at) instanceof EggBlockEntity egg) {
            egg.takenBy(Social.species(c));
            carries.put(EGG, egg.saveWithoutMetadata(level.registryAccess()));
        }
        else carries.putString(DECOY, BuiltInRegistries.ITEM.getKey(state.getBlock().asItem()).toString());
        level.removeBlock(at, false); // whatever reads it, such as a comparator, is told
        level.playSound(null, at, PrimordiaSounds.EGG_LAY.get(), SoundSource.HOSTILE, 1.0f, 0.7f);
        c.getPersistentData().put(CARRIES, carries);
        c.showLoad(carries.contains(EGG) ? BuiltInRegistries.ITEM.getKey(Primordia.CREATURE_EGG_ITEM.get()).toString() : carries.getString(DECOY));
        c.addEffect(new MobEffectInstance(MobEffects.GLOWING, EggThiefRules.RUNS_TICKS + 200, 0, false, false));
        RUNS.get().add(new Run(c, r.nest, r.thiefFrom, r.place, now));
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(r.owner);
        if (owner == null) return;
        if (carries.contains(EGG)) Notify.event(owner, "pack", "nest.thief.took", r.name);
        else Notify.event(owner, "pack", "nest.thief.decoy", r.name, state.getBlock().getName());
    }

    static void tick(MinecraftServer server) {
        for (CreatureEntity c : List.copyOf(LEFT.get())) if (c.level() instanceof ServerLevel level) setDown(level, c);
        LEFT.get().clear();
        long now = WorldClock.now(server);
        for (Run run : List.copyOf(RUNS.get())) {
            CreatureEntity c = run.thief;
            if (!(c.level() instanceof ServerLevel level)) continue;
            if (c.getRemovalReason() != null && !c.getRemovalReason().shouldDestroy()) { // unloaded with its chunk, and the egg with it
                RUNS.get().remove(run);
                ServerPlayer owner = owner(server, c);
                if (owner != null && carried(c).contains(EGG)) Notify.event(owner, "pack", "nest.thief.lost", where(owner, level, c.blockPosition()));
            } else if (!c.isAlive() || c.isRemoved() || c.isTame()) {
                RUNS.get().remove(run);
                drop(level, c, run.nest);
            } else if (EggThiefRules.stops(Math.sqrt(c.position().subtract(Vec3.atBottomCenterOf(run.nest)).multiply(1, 0, 1).lengthSqr()), now - run.since)
                    || run.place == Dwelling.UNDERGROUND && c.position().distanceToSqr(run.from) < 9) {
                RUNS.get().remove(run);
                setDown(level, c);
            } else run(level, run, now);
        }
    }

    private static void run(ServerLevel level, Run run, long now) {
        CreatureEntity c = run.thief;
        c.setTarget(null);
        if (!c.getNavigation().isDone() && now % 40 >= 10) return;
        if (run.place == Dwelling.UNDERGROUND) { // out by the way it came
            CampWay.approach(level, c, BlockPos.containing(run.from), EggThiefRules.RUN_SPEED);
            return;
        }
        Vec3 away = c.position().subtract(Vec3.atBottomCenterOf(run.nest)).multiply(1, 0, 1);
        if (away.lengthSqr() < 1) away = run.from.subtract(Vec3.atBottomCenterOf(run.nest)).multiply(1, 0, 1);
        away = away.normalize().scale(12);
        Path best = null;
        double far = 0;
        for (float turn : new float[] {0, 0.8f, -0.8f, 1.6f, -1.6f}) { // round what stands in its way, or as far off as it can get
            Vec3 to = c.position().add(away.yRot(turn));
            int x = (int) Math.floor(to.x), z = (int) Math.floor(to.z);
            int y = run.place == Dwelling.WATER ? c.getBlockY() : level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            Path path = c.getNavigation().createPath(new BlockPos(x, y, z), 1);
            if (path == null || path.getEndNode() == null) continue;
            double end = path.getEndNode().asBlockPos().distSqr(run.nest);
            if (best == null || path.canReach() || end > far) {
                best = path;
                far = end;
            }
            if (path.canReach()) break;
        }
        if (best != null) c.getNavigation().moveTo(best, EggThiefRules.RUN_SPEED);
    }

    /** Beaten or won over: the egg lies where it was, as far along as it was. */
    private static void drop(ServerLevel level, CreatureEntity c, BlockPos nest) {
        CompoundTag carries = letGo(c);
        EggBlockEntity egg = read(level, c.blockPosition(), carries);
        Vec3 at = c.getY() < level.getMinBuildHeight() ? Vec3.atBottomCenterOf(nest.above()) : c.position().add(0, 0.3, 0);
        if (egg == null) {
            if (carries.contains(DECOY)) level.addFreshEntity(new ItemEntity(level, at.x, at.y, at.z, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(carries.getString(DECOY))))));
            return;
        }
        spill(level, at, egg);
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(carries.getUUID(OWNER));
        if (owner != null) Notify.event(owner, "pack", "nest.thief.dropped");
    }

    private static void spill(ServerLevel level, Vec3 at, EggBlockEntity egg) {
        ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, egg.stackAsItIs(level.registryAccess()));
        item.setUnlimitedLifetime();
        item.setInvulnerable(true);
        level.addFreshEntity(item);
    }

    /** It got away, or was shut in: it sets the egg down and stays about as one of the wild. */
    private static void setDown(ServerLevel level, CreatureEntity c) {
        CompoundTag carries = letGo(c);
        EggBlockEntity had = read(level, c.blockPosition(), carries);
        if (had == null) {
            if (carries.contains(DECOY)) c.discard(); // off with the decoy
            return;
        }
        BlockPos at = BlockPos.findClosestMatch(c.blockPosition(), 3, 3, p -> open(level, p)).orElse(null);
        if (at == null) spill(level, c.position(), had);
        else {
            level.setBlock(at, Primordia.CREATURE_EGG.get().defaultBlockState(), 3);
            if (level.getBlockEntity(at) instanceof EggBlockEntity egg) egg.resume(carries.getCompound(EGG), level.registryAccess());
        }
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(carries.getUUID(OWNER));
        if (owner != null) Notify.event(owner, "pack", at == null ? "nest.thief.lost" : "nest.thief.set_down", where(owner, level, at == null ? c.blockPosition() : at));
    }

    private static boolean open(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.canBeReplaced() && !level.getFluidState(p).is(FluidTags.LAVA) && Primordia.CREATURE_EGG.get().defaultBlockState().canSurvive(level, p);
    }

    /** The egg as it was, not in the world. */
    @Nullable
    private static EggBlockEntity read(ServerLevel level, BlockPos at, CompoundTag carries) {
        if (!carries.contains(EGG)) return null;
        EggBlockEntity egg = new EggBlockEntity(at, Primordia.CREATURE_EGG.get().defaultBlockState());
        egg.resume(carries.getCompound(EGG), level.registryAccess());
        return egg;
    }

    private static CompoundTag carried(CreatureEntity c) { return c.getPersistentData().getCompound(CARRIES); }

    private static CompoundTag letGo(CreatureEntity c) {
        CompoundTag had = carried(c);
        c.getPersistentData().remove(CARRIES);
        c.showLoad("");
        c.removeEffect(MobEffects.GLOWING);
        c.getNavigation().stop();
        Raids.leaves(c);
        return had;
    }

    /** One with an egg from before its chunk or the world was closed: it stays, and sets the egg down. True if {@code c} is one. */
    static boolean returns(CreatureEntity c) {
        if (!c.getPersistentData().contains(CARRIES)) return false;
        for (Run run : RUNS.get()) if (run.thief == c) return true;
        LEFT.get().add(c);
        return true;
    }

    @Nullable
    private static ServerPlayer owner(MinecraftServer server, CreatureEntity c) {
        return carried(c).hasUUID(OWNER) ? server.getPlayerList().getPlayer(carried(c).getUUID(OWNER)) : null;
    }

    private static String where(ServerPlayer p, ServerLevel level, BlockPos at) {
        return Where.describe(p, level.dimension().location().toString(), at.getX(), at.getY(), at.getZ());
    }

    /** Whether the kind that took an egg is still by it, and so raises what hatches. */
    public static boolean keep(ServerLevel level, BlockPos egg, String species) {
        return !level.getEntitiesOfClass(CreatureEntity.class, new AABB(egg).inflate(EggThiefRules.KEEPS),
                c -> c.isAlive() && !c.isTame() && !c.isBaby() && Social.species(c).equals(species)).isEmpty();
    }

    /** The world closes, or a test command calls raids off: eggs are set down where they are. */
    static void stopping() {
        for (Run run : List.copyOf(RUNS.get())) if (!run.thief.isRemoved() && run.thief.level() instanceof ServerLevel level) setDown(level, run.thief);
    }

    /** Cleared between game tests. */
    static void reset() {
        RUNS.get().clear();
        LEFT.get().clear();
    }

    /** Holds a thief's legs for {@link #seeks} and {@link #run}: it neither grazes, flees nor comes to look at a player on the way. */
    public static final class ThiefGoal extends Goal {
        private final CreatureEntity c;

        public ThiefGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() { return Raids.raiding(c) && (carries(c) || Raids.wantsEgg(c)); }
    }

    /** Whether {@code c} runs with an egg or a decoy. */
    public static boolean carries(CreatureEntity c) { return c.getPersistentData().contains(CARRIES); }
}
