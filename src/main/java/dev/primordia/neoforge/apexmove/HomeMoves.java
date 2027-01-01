package dev.primordia.neoforge.apexmove;

import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.civ.vehicle.Works;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.Fetch;
import dev.primordia.neoforge.tribe.Pens;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The moves of the plains', the forest's and the savanna's apexes ({@link ApexPowers}): Mow and Scythe, Fell and Toss, Pride Call and Grass Fire. */
final class HomeMoves {
    private HomeMoves() {}

    static boolean use(ServerPlayer p, ApexMove m) {
        return switch (m) {
            case MOW -> mow(p);
            case FELL -> fell(p);
            case PRIDE_CALL -> call(p);
            case SCYTHE -> {
                ApexPowers.begin(new Scythe(p), 16);
                ApexPowers.cry(p, PrimordiaSounds.APEX_MANTIS_SCYTHE.get(), 1.4f, 1);
                yield true;
            }
            case TOSS -> {
                LivingEntity e = FightingMoves.aimed(p, ApexMove.TOSS_REACH);
                if (e == null) yield ApexPowers.refuse(p, "no_foe", (int) ApexMove.TOSS_REACH);
                ApexPowers.begin(new Toss(p, e), 18);
                ApexPowers.cry(p, PrimordiaSounds.APEX_HART_TOSS.get(), 1.4f, 1);
                yield true;
            }
            case GRASS_FIRE -> {
                ApexPowers.begin(new GrassFire(p), 20);
                ApexPowers.cry(p, PrimordiaSounds.APEX_SUN_FIRE.get(), 1.4f, 1);
                yield true;
            }
            default -> false;
        };
    }

    /** A blade's light in front of them, from one side to the other. */
    private static void slash(ServerPlayer p, Dye dye, double reach, double arc) {
        ApexPowers.show(p.serverLevel(), ApexFx.SLASH, dye, p.position(), p.getYRot(), reach + p.getBbWidth() / 2, -arc / 2, arc / 2, 6, p.getBbHeight() * 0.4, 1.1);
    }

    // ---- Goldenreap: Mow and Scythe ------------------------------------------------------------------------------------

    private static boolean mow(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        BlockPos at = p.blockPosition();
        int far = (int) ApexMove.MOW_REACH + 1;
        List<BlockPos> ripe = new ArrayList<>();
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-far, -2, -far), at.offset(far, 2, far)))
            if (ripe.size() < ApexMove.MOW_MOST && ApexMove.swept(p.getYRot(), b.getX() + 0.5 - p.getX(), b.getZ() + 0.5 - p.getZ(), 0.5, 0, ApexMove.MOW_REACH, ApexMove.MOW_ARC)
                    && Mow.ripe(p, level, b)) ripe.add(b.immutable());
        if (ripe.isEmpty()) return ApexPowers.refuse(p, "no_crop", (int) ApexMove.MOW_REACH);
        ApexPowers.begin(new Mow(p, ripe), 18);
        ApexPowers.cry(p, PrimordiaSounds.APEX_MANTIS_MOW.get(), 1.2f, 1);
        return true;
    }

    /** The crops fall as the blade gets to them, from left to right. */
    private static final class Mow extends ApexPowers.Run {
        private final List<BlockPos> ripe;
        private final float yaw;
        private final Vec3 from;

        Mow(ServerPlayer p, List<BlockPos> ripe) {
            super(p, ApexMove.MOW);
            this.ripe = ripe;
            yaw = p.getYRot();
            from = p.position();
            slash(p, Dye.GOLD, ApexMove.MOW_REACH, ApexMove.MOW_ARC);
        }

        static boolean ripe(ServerPlayer p, ServerLevel level, BlockPos b) {
            BlockState s = level.getBlockState(b);
            return !s.isAir() && HelpfulMoves.ripe(level, b, s) && HelpfulMoves.may(p, b);
        }

        @Override
        boolean tick(ServerLevel level) {
            double to = ApexMove.MOW_ARC * ((double) age / ApexMove.MOW_TICKS - 0.5);
            boolean last = age >= ApexMove.MOW_TICKS;
            ripe.removeIf(b -> {
                if (!last && ApexMove.bearing(yaw, b.getX() + 0.5 - from.x, b.getZ() + 0.5 - from.z) > to) return false;
                List<ItemStack> got = ripe(p, level, b) ? HelpfulMoves.pick(p, level, b, level.getBlockState(b)) : null;
                if (got != null) for (ItemStack i : got) Block.popResource(level, b, i);
                return true;
            });
            return !last;
        }
    }

    private static final class Scythe extends ApexPowers.Run {
        Scythe(ServerPlayer p) { super(p, ApexMove.SCYTHE); }

        @Override
        boolean tick(ServerLevel level) {
            if (age < 4) return true;
            slash(p, Dye.GOLD, ApexMove.SCYTHE_REACH, ApexMove.SCYTHE_ARC);
            double far = ApexMove.SCYTHE_REACH, half = p.getBbWidth() / 2;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(far, 1.5, far), e -> ApexPowers.foe(p, e, true))) {
                Vec3 way = e.position().subtract(p.position()).multiply(1, 0, 1);
                if (!ApexMove.swept(p.getYRot(), way.x, way.z, e.getBbWidth() / 2, half, far, ApexMove.SCYTHE_ARC) || !p.hasLineOfSight(e) || !FightingMoves.strikes(p, e, ApexMove.SCYTHE_DAMAGE, ApexMove.SCYTHE_TIMES)) continue;
                ApexPowers.down(e, ApexMove.SCYTHE_DOWN);
                if (way.lengthSqr() > 1e-4) ApexPowers.carry(e, way.normalize().scale(ApexMove.SCYTHE_THROW), 5);
            }
            return false;
        }
    }

    // ---- Rootcrown Hart: Fell and Toss -----------------------------------------------------------------------------------

    private static boolean fell(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Vec3 eye = p.getEyePosition();
        var seen = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(ApexMove.FELL_REACH)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        BlockPos log = seen.getBlockPos();
        if (seen.getType() != HitResult.Type.BLOCK || !level.getBlockState(log).is(BlockTags.LOGS)) return ApexPowers.refuse(p, "no_tree", (int) ApexMove.FELL_REACH);
        Works.Tree tree = new Works.Tree(new ArrayList<>(), new ArrayList<>());
        Works.Stand is = Works.tree(level, log, tree);
        if (is != Works.Stand.TREE) return ApexPowers.refuse(p, is == Works.Stand.BIG ? "big_tree" : "no_tree", (int) ApexMove.FELL_REACH);
        for (BlockPos b : tree.logs()) if (!HelpfulMoves.may(p, b)) return ApexPowers.refuse(p, "no_land");
        ApexPowers.begin(new Fell(p, log, tree), 18);
        ApexPowers.cry(p, PrimordiaSounds.APEX_HART_HEAVY.get(), 1.2f, 1);
        return true;
    }

    private static final class Fell extends ApexPowers.Run {
        private static final int BLOW = 6;
        private final BlockPos log;
        private final Works.Tree tree;

        Fell(ServerPlayer p, BlockPos log, Works.Tree tree) {
            super(p, ApexMove.FELL);
            this.log = log;
            this.tree = tree;
        }

        @Override
        boolean tick(ServerLevel level) {
            if (age < BLOW) return true;
            for (BlockPos b : tree.logs()) // somebody may have been at it meanwhile
                if (!level.getBlockState(b).is(BlockTags.LOGS) || CommonHooks.fireBlockBreak(level, p.gameMode.getGameModeForPlayer(), p, b, level.getBlockState(b)).isCanceled()) {
                    ApexPowers.refuse(p, "no_land");
                    return false;
                }
            int foot = tree.logs().stream().mapToInt(BlockPos::getY).min().orElse(0);
            List<BlockPos> stumps = tree.logs().stream().filter(b -> b.getY() == foot && level.getBlockState(b.below()).is(BlockTags.DIRT)).limit(4).toList();
            String wood = BuiltInRegistries.BLOCK.getKey(level.getBlockState(log).getBlock()).toString();
            ItemStack axe = new ItemStack(Items.IRON_AXE);
            for (BlockPos b : tree.leaves()) if (HelpfulMoves.may(p, b)) take(level, b, ItemStack.EMPTY, b.getY() % 2 == 0);
            for (BlockPos b : tree.logs()) take(level, b, axe, true);
            for (BlockPos b : stumps) Fetch.replant(level, b, wood);
            level.playSound(null, log, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.4f, 0.6f);
            level.playSound(null, log.above(4), SoundEvents.AZALEA_LEAVES_BREAK, SoundSource.BLOCKS, 1.6f, 0.7f);
            ApexPowers.show(level, ApexFx.LEAF_BURST, Dye.LEAF, Vec3.atBottomCenterOf(log), 1.6);
            Notify.bar(p, Notify.Tone.NEWS, "apex_move.felled", tree.logs().size());
            return false;
        }

        /** What comes off it lies at the foot of the tree, where it can be got at. */
        private void take(ServerLevel level, BlockPos b, ItemStack with, boolean seen) {
            BlockState s = level.getBlockState(b);
            if (!p.hasInfiniteMaterials()) for (ItemStack i : Block.getDrops(s, level, b, null, p, with)) Block.popResource(level, log, i);
            if (seen) level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, b, Block.getId(s));
            level.setBlock(b, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private static final class Toss extends ApexPowers.Run {
        private static final int BLOW = 5;
        private final LivingEntity e;

        Toss(ServerPlayer p, LivingEntity e) {
            super(p, ApexMove.TOSS);
            this.e = e;
        }

        @Override
        boolean tick(ServerLevel level) {
            if (!e.isAlive() || e.level() != level) return false;
            if (age < BLOW) return true;
            if (e.distanceTo(p) > ApexMove.TOSS_REACH + 3 + (e.getBbWidth() + p.getBbWidth()) / 2) return false; // it got away
            ApexPowers.show(level, ApexFx.LEAF_BURST, Dye.LEAF, e.position(), 1.2);
            if (!ApexPowers.land(p, e, ApexPowers.blow(p, e, ApexMove.TOSS_DAMAGE, ApexMove.TOSS_TIMES)) || !e.isAlive()) return false;
            if (ApexPowers.great(e)) ApexPowers.shake(e);
            else if (ApexPowers.control(e)) {
                ApexPowers.down(e, ApexMove.TOSS_DOWN); // it is in the air for half of it
                ApexPowers.carry(e, new Vec3(0, ApexMove.TOSS_HIGH, 0), ApexMove.TOSS_TICKS);
            }
            return false;
        }
    }

    // ---- Sunmane Sovereign: Pride Call and Grass Fire ----------------------------------------------------------------------

    private static boolean call(ServerPlayer p) {
        List<Animal> pride = new ArrayList<>(p.level().getEntitiesOfClass(Animal.class, p.getBoundingBox().inflate(ApexMove.PRIDE_REACH, 8, ApexMove.PRIDE_REACH), a -> follows(p, a)));
        if (pride.isEmpty()) return ApexPowers.refuse(p, "no_animal", (int) ApexMove.PRIDE_REACH);
        pride.sort(Comparator.comparingDouble(p::distanceToSqr));
        if (pride.size() > ApexMove.PRIDE_MOST) pride = new ArrayList<>(pride.subList(0, ApexMove.PRIDE_MOST));
        ApexPowers.begin(new Pride(p, pride), 30);
        ApexPowers.cry(p, PrimordiaSounds.APEX_SUN_ROAR.get(), 1.4f, 1.1f);
        ApexPowers.show(p.serverLevel(), ApexFx.SUNBURST, p.position(), 3);
        Notify.bar(p, Notify.Tone.NEWS, "apex_move.pride", pride.size(), ApexMove.PRIDE_LASTS / 20);
        return true;
    }

    /** An animal a Pen could keep, that is nobody's and stands on nobody else's land. */
    private static boolean follows(ServerPlayer p, Animal a) {
        return Pens.kind(a).isPresent() && !Pens.penned(a) && !a.isLeashed() && !a.isVehicle() && !(a instanceof TamableAnimal t && t.isTame()) && a.getTarget() == null
                && Claims.may(p, p.level().dimension(), a.blockPosition(), ClaimAction.HURT_ANIMALS);
    }

    private static final class Pride extends ApexPowers.Run {
        private final List<Animal> pride;

        Pride(ServerPlayer p, List<Animal> pride) {
            super(p, ApexMove.PRIDE_CALL);
            this.pride = pride;
        }

        @Override
        boolean tick(ServerLevel level) {
            pride.removeIf(a -> !a.isAlive() || a.level() != level || Pens.penned(a) || a.distanceTo(p) > ApexMove.PRIDE_REACH * 2);
            for (Animal a : pride) {
                if ((age + a.getId()) % 5 != 0) continue;
                if (a.distanceTo(p) > ApexMove.PRIDE_NEAR + a.getBbWidth()) a.getNavigation().moveTo(p, 1.25);
                else a.getNavigation().stop();
            }
            return !pride.isEmpty() && age < ApexMove.PRIDE_LASTS;
        }

        @Override
        void end() { for (Animal a : pride) a.getNavigation().stop(); }
    }

    /** A line of fire that is only drawn: it burns foes, and no block. */
    private static final class GrassFire extends ApexPowers.Run {
        private final Vec3 from;
        private final float yaw;
        private final double near = p.getBbWidth() / 2;
        private final Set<UUID> hit = new HashSet<>();

        GrassFire(ServerPlayer p) {
            super(p, ApexMove.GRASS_FIRE);
            from = p.position();
            yaw = p.getYRot();
            slash(p, Dye.FIRE, 3, 120);
            ApexPowers.show(p.serverLevel(), ApexFx.FIRE_LINE, Dye.FIRE, from, yaw, near, near + ApexMove.GRASS_FIRE_FAR, ApexMove.GRASS_FIRE_SPEED);
        }

        @Override
        boolean tick(ServerLevel level) {
            double to = near + age * ApexMove.GRASS_FIRE_SPEED, far = ApexMove.GRASS_FIRE_FAR + 3;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().move(from.subtract(p.position())).inflate(far, 3, far), e -> !hit.contains(e.getUUID()) && ApexPowers.foe(p, e, true))) {
                if (!ApexMove.ripped(yaw, e.getX() - from.x, e.getZ() - from.z, e.getBbWidth() / 2, 0, to) || !sees(level, e)) continue;
                hit.add(e.getUUID());
                boolean great = ApexPowers.great(e);
                float burn = ApexPowers.blow(p, e, ApexMove.GRASS_FIRE_DAMAGE, ApexMove.GRASS_FIRE_TIMES);
                if (!ApexPowers.land(p, e, great ? burn * ApexMove.GREAT_TAKES : burn) || !e.isAlive()) continue;
                if (great) ApexPowers.shake(e);
                else e.igniteForTicks(ApexMove.GRASS_FIRE_BURNS);
            }
            return to < near + ApexMove.GRASS_FIRE_FAR;
        }

        /** A wall stops it. */
        private boolean sees(ServerLevel level, LivingEntity e) {
            return level.clip(new ClipContext(from.add(0, 0.8, 0), e.position().add(0, 0.8, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
        }
    }
}
