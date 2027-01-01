package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.remains.RemainsTouch;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

/**
 * A creature's head is out of its hitbox on its neck. What is aimed at the head hits it all the same, with a blow or a shot ({@link CreatureEntity#headBox}).
 * A dead body is met where it is seen to lie ({@link RemainsTouch}).
 */
@Mixin(ProjectileUtil.class)
public abstract class HeadHitMixin {
    private static final String AIMED = "getEntityHitResult(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;";
    private static final String FLOWN = "getEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;F)Lnet/minecraft/world/phys/EntityHitResult;";

    @WrapOperation(method = {AIMED, FLOWN}, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getBoundingBox()Lnet/minecraft/world/phys/AABB;"), require = 2)
    private static AABB primordia$whose(Entity e, Operation<AABB> box, @Share("whose") LocalRef<Entity> whose) {
        whose.set(e);
        return box.call(e);
    }

    @WrapOperation(method = {AIMED, FLOWN}, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/AABB;clip(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)Ljava/util/Optional;"), require = 2)
    private static Optional<Vec3> primordia$head(AABB box, Vec3 from, Vec3 to, Operation<Optional<Vec3>> clip, @Share("whose") LocalRef<Entity> whose) {
        if (whose.get() instanceof RemainsTouch r) return r.clip(from, to);
        Optional<Vec3> body = clip.call(box, from, to);
        AABB head = whose.get() instanceof CreatureEntity c ? c.headBox() : null;
        if (head == null) return body;
        Optional<Vec3> there = head.clip(from, to);
        return there.isPresent() && (body.isEmpty() || from.distanceToSqr(there.get()) < from.distanceToSqr(body.get())) ? there : body;
    }

    /** Eyes inside the box round a dead body are not yet on the body. */
    @WrapOperation(method = AIMED, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/AABB;contains(Lnet/minecraft/world/phys/Vec3;)Z"), require = 1)
    private static boolean primordia$within(AABB box, Vec3 eye, Operation<Boolean> contains, @Share("whose") LocalRef<Entity> whose) {
        return !(whose.get() instanceof RemainsTouch) && contains.call(box, eye);
    }
}
