package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.HelmClient;
import dev.primordia.neoforge.client.PoolView;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Aboard a ship the view stands in its cockpit, or behind the whole ship. Crawling out of the sea, it rises to land height. The camera event comes before the place is set. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    protected abstract void setPosition(Vec3 at);

    @Inject(method = "setup", at = @At("TAIL"))
    private void primordia$aboard(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partial, CallbackInfo ci) {
        Vec3 at = HelmClient.view((Camera) (Object) this, level, entity, detached, partial);
        if (at == null) at = PoolView.rising((Camera) (Object) this, entity, detached, partial);
        if (at != null) setPosition(at);
    }
}
