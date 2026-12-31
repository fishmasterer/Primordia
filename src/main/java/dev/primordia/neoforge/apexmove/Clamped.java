package dev.primordia.neoforge.apexmove;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.Pens;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.Tags;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What the Dunesting Tyrant's Clamp has hold of ({@link ApexPowers}). A chest is kept with its player and saved with them, with all that is in it, until it stands
 * somewhere again: it stays with them over a death or a visit's end. An animal stays an animal in the world, and is only held where they
 * go, so it is let go whenever its player leaves.
 */
public final class Clamped {
    private Clamped() {}

    /** A chest that was picked up. */
    public record Chest(BlockState state, CompoundTag kept) {
        public static final Chest NONE = new Chest(Blocks.AIR.defaultBlockState(), new CompoundTag());

        public boolean none() { return state.isAir(); }
    }

    public static final Codec<Chest> CODEC = Versioned.codec(RecordCodecBuilder.create(i -> i.group(
            BlockState.CODEC.fieldOf("state").forGetter(Chest::state),
            CompoundTag.CODEC.optionalFieldOf("kept", new CompoundTag()).forGetter(Chest::kept)
    ).apply(i, Chest::new)), SaveFormats.CLAMPED);

    private static final ServerScoped<Map<UUID, Animal>> ANIMALS = ServerScoped.perPlayer(HashMap::new); // memory-only by design: it is let go when they leave
    private static final ServerScoped<Map<UUID, Display.BlockDisplay>> SHOWN = ServerScoped.perPlayer(HashMap::new); // memory-only: what is seen of the chest

    static boolean holds(ServerPlayer p) { return ANIMALS.get().containsKey(p.getUUID()) || !p.getData(Primordia.CLAMPED).none(); }

    // ---- up -----------------------------------------------------------------------------------------------------------------

    static boolean take(ServerPlayer p) {
        BlockHitResult seen = (BlockHitResult) p.pick(ApexMove.CLAMP_REACH, 1, false);
        LivingEntity e = near(p, seen);
        if (e instanceof Animal a) {
            if (!small(p, a)) return ApexPowers.refuse(p, "clamp.too_big");
            ANIMALS.get().put(p.getUUID(), a);
        } else {
            String no = seen.getType() == HitResult.Type.BLOCK ? lift(p, seen.getBlockPos()) : "clamp.nothing";
            if (no != null) return ApexPowers.refuse(p, no, (int) ApexMove.CLAMP_REACH);
        }
        ApexPowers.pose(p, ApexMove.CLAMP, 20);
        ApexPowers.cry(p, PrimordiaSounds.APEX_DUNE_CLAMP.get(), 1.2f, 1.1f);
        Notify.bar(p, Notify.Tone.NEWS, "apex_move.clamp.held");
        ApexPowers.send(p);
        return true;
    }

    private static Animal near(ServerPlayer p, HitResult seen) {
        Vec3 eye = p.getEyePosition(), end = seen.getLocation();
        var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(p.level(), p, eye, end, p.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1), e -> e instanceof Animal a && a.isAlive(), 0.3f);
        return hit != null && hit.getEntity() instanceof Animal a ? a : null;
    }

    /** One no bigger than a cow, that is theirs or nobody's, on land where they may. */
    private static boolean small(ServerPlayer p, Animal a) {
        return a.getBbWidth() <= 1 && a.getBbHeight() <= 1.5 && Pens.kind(a).isPresent() && !Pens.penned(a) && !a.isLeashed() && !a.isVehicle() && !a.isPassenger()
                && !(a instanceof TamableAnimal t && t.isTame() && !t.isOwnedBy(p)) && Claims.may(p, p.level().dimension(), a.blockPosition(), ClaimAction.HURT_ANIMALS)
                && !ANIMALS.get().containsValue(a);
    }

    /** Takes the chest there up with all that is in it; why not, if not. */
    private static String lift(ServerPlayer p, BlockPos b) {
        ServerLevel level = p.serverLevel();
        BlockState s = level.getBlockState(b);
        if (!(level.getBlockEntity(b) instanceof BaseContainerBlockEntity box) || !(s.is(Tags.Blocks.CHESTS_WOODEN) || s.is(Tags.Blocks.BARRELS_WOODEN))) return "clamp.nothing";
        if (!HelpfulMoves.may(p, b) || !Claims.may(p, level.dimension(), b, ClaimAction.OPEN_CONTAINERS) || !box.canOpen(p)) return "no_land";
        if (box instanceof RandomizableContainerBlockEntity r && r.getLootTable() != null) return "clamp.unopened"; // what is in it is only settled then
        if (CommonHooks.fireBlockBreak(level, p.gameMode.getGameModeForPlayer(), p, b, s).isCanceled()) return "no_land";
        for (ServerPlayer q : level.players()) if (q.containerMenu != q.inventoryMenu && q.blockPosition().closerThan(b, 12)) q.closeContainer(); // nobody goes on taking from it
        if (s.hasProperty(ChestBlock.TYPE)) s = s.setValue(ChestBlock.TYPE, ChestType.SINGLE);
        if (s.hasProperty(BlockStateProperties.WATERLOGGED)) s = s.setValue(BlockStateProperties.WATERLOGGED, false);
        p.setData(Primordia.CLAMPED, new Chest(s, box.saveWithoutMetadata(level.registryAccess())));
        Clearable.tryClear(box); // all of it is with them now
        level.removeBlock(b, false);
        return null;
    }

    // ---- down ---------------------------------------------------------------------------------------------------------------

    /** Sets down what they hold where they look, or before them. */
    static boolean drop(ServerPlayer p) {
        Animal a = ANIMALS.get().remove(p.getUUID());
        if (a == null) {
            if (!stand(p)) return ApexPowers.refuse(p, "clamp.no_room");
        } else let(p, a);
        ApexPowers.cry(p, PrimordiaSounds.CRUNCH.get(), 0.8f, 0.8f);
        ApexPowers.rest(p, ApexMove.CLAMP);
        return true;
    }

    private static void let(ServerPlayer p, Animal a) {
        if (!a.isAlive() || a.level() != p.level()) return;
        Vec3 to = p.position().add(Vec3.directionFromRotation(0, p.getYRot()).scale(p.getBbWidth() / 2 + a.getBbWidth() / 2 + 0.3));
        if (!p.level().noCollision(a, a.getDimensions(a.getPose()).makeBoundingBox(to))) to = p.position();
        a.moveTo(to.x, to.y, to.z);
        a.setDeltaMovement(Vec3.ZERO);
        a.fallDistance = 0;
    }

    private static boolean stand(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Chest c = p.getData(Primordia.CLAMPED);
        BlockState s = c.state;
        Direction face = p.getDirection().getOpposite();
        if (s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) s = s.setValue(BlockStateProperties.HORIZONTAL_FACING, face);
        else if (s.hasProperty(BlockStateProperties.FACING)) s = s.setValue(BlockStateProperties.FACING, face);
        BlockPos at = null;
        if (p.pick(ApexMove.CLAMP_REACH, 1, false) instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) at = fits(p, s, level.getBlockState(h.getBlockPos()).canBeReplaced() ? h.getBlockPos() : h.getBlockPos().relative(h.getDirection()));
        for (BlockPos b : BlockPos.withinManhattan(p.blockPosition(), 2, 1, 2)) if (at == null) at = fits(p, s, b.immutable());
        if (at == null) return false;
        level.setBlock(at, s, Block.UPDATE_ALL);
        var box = level.getBlockEntity(at);
        if (box == null) { // it can't keep anything there
            level.removeBlock(at, false);
            return false;
        }
        box.loadWithComponents(c.kept, level.registryAccess());
        box.setChanged();
        level.sendBlockUpdated(at, s, s, Block.UPDATE_ALL);
        p.setData(Primordia.CLAMPED, Chest.NONE);
        hide(p);
        return true;
    }

    private static BlockPos fits(ServerPlayer p, BlockState s, BlockPos b) {
        ServerLevel level = p.serverLevel();
        return level.isInWorldBounds(b) && level.getBlockState(b).canBeReplaced() && level.getFluidState(b).isEmpty() && HelpfulMoves.may(p, b)
                && Claims.may(p, level.dimension(), b, ClaimAction.PLACE) && level.isUnobstructed(s, b, CollisionContext.empty()) ? b : null;
    }

    // ---- meanwhile ------------------------------------------------------------------------------------------------------------

    /** Once a tick: it goes where they go. */
    static void tick(ServerPlayer p) {
        Animal a = ANIMALS.get().get(p.getUUID());
        if (a != null) {
            if (!a.isAlive() || a.level() != p.level() || !p.isAlive() || a.distanceTo(p) > 16) {
                ANIMALS.get().remove(p.getUUID());
                ApexPowers.rest(p, ApexMove.CLAMP);
                return;
            }
            a.getNavigation().stop();
            a.setDeltaMovement(p.getDeltaMovement());
            a.fallDistance = 0;
            a.setPos(p.getX(), p.getY() + p.getBbHeight() + 0.05, p.getZ());
            a.setYRot(p.getYRot());
            a.setYBodyRot(p.getYRot());
            return;
        }
        Chest c = p.getData(Primordia.CLAMPED);
        Display.BlockDisplay d = SHOWN.get().get(p.getUUID());
        if (c.none() || !p.isAlive() || p.isSpectator()) {
            if (d != null) hide(p);
            return;
        }
        if (d != null && !d.isRemoved() && d.getVehicle() == p) return;
        hide(p);
        d = seen(p.serverLevel(), c.state);
        if (d == null) return;
        d.moveTo(p.getX(), p.getY() + p.getBbHeight(), p.getZ());
        if (!d.startRiding(p, true)) return; // it is never in the world by itself, so none is left behind in a save
        p.serverLevel().addFreshEntity(d);
        SHOWN.get().put(p.getUUID(), d);
        p.connection.send(new ClientboundSetPassengersPacket(p));
    }

    private static void hide(ServerPlayer p) {
        Display.BlockDisplay d = SHOWN.get().remove(p.getUUID());
        if (d != null) d.discard();
    }

    /** They leave: the animal is let go, and a chest waits with them. */
    static void leave(ServerPlayer p) {
        Animal a = ANIMALS.get().remove(p.getUUID());
        if (a != null) let(p, a);
        hide(p);
    }

    private static Display.BlockDisplay seen(ServerLevel level, BlockState s) {
        Display.BlockDisplay d = EntityType.BLOCK_DISPLAY.create(level);
        if (d == null) return null;
        CompoundTag tag = d.saveWithoutId(new CompoundTag()), to = new CompoundTag();
        tag.put("block_state", NbtUtils.writeBlockState(s));
        to.put("translation", floats(-0.45f, 0.1f, -0.45f));
        to.put("scale", floats(0.9f, 0.9f, 0.9f));
        to.put("left_rotation", floats(0, 0, 0, 1));
        to.put("right_rotation", floats(0, 0, 0, 1));
        tag.put("transformation", to);
        d.load(tag);
        return d;
    }

    private static ListTag floats(float... v) {
        ListTag l = new ListTag();
        for (float f : v) l.add(FloatTag.valueOf(f));
        return l;
    }
}
