package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.primordia.neoforge.form.Movement;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Whether you can stand somewhere is asked with your real hitbox. NeoForge's size event sets that, but this check goes by
 * the scale alone, so a body drawn taller than a doorway would drop to a crawl in it.
 */
@Mixin(Player.class)
public abstract class PlayerMixin {
    @ModifyExpressionValue(method = "canPlayerFitWithinBlocksAndEntitiesWhen", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getDimensions(Lnet/minecraft/world/entity/Pose;)Lnet/minecraft/world/entity/EntityDimensions;"))
    private EntityDimensions primordia$hitbox(EntityDimensions vanilla) {
        return Movement.hitbox((Player) (Object) this, vanilla);
    }
}
