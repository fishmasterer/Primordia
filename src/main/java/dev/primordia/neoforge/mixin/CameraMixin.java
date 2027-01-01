package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.BattleView;
import dev.primordia.neoforge.client.HelmClient;
import dev.primordia.neoforge.client.PlannerView;
import dev.primordia.neoforge.client.PoolView;
import dev.primordia.neoforge.client.WonField;
import dev.primordia.neoforge.client.YardView;
import dev.primordia.neoforge.client.moment.MomentPlayer;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Up a step the view rises smoothly ({@code StepView}). From behind a small body the view stands a little over it ({@code SmallView}). Aboard a ship the view stands in its cockpit, or behind the whole ship. Crawling out of the sea, it rises to land height. Fallen in a battle, it follows one of the player's groups. The planner puts it above the town, and a Vehicle Workshop beside its pad. After a won battle it looks over the field. Over a creature that died it rises and looks down ({@code DeathView}). A staged moment puts it where it likes. The camera event comes before the place is set. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(Vec3 at);

    @Inject(method = "setup", at = @At("TAIL"))
    private void primordia$aboard(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partial, CallbackInfo ci) {
        Vec3 step = dev.primordia.neoforge.client.StepView.place((Camera) (Object) this, level, entity, detached, partial);
        if (step != null) setPosition(step);
        Vec3 over = dev.primordia.neoforge.client.SmallView.place((Camera) (Object) this, level, entity, detached, mirrored);
        if (over != null) setPosition(over);
        Vec3 at = HelmClient.view((Camera) (Object) this, level, entity, detached, partial);
        if (at == null) at = PoolView.rising((Camera) (Object) this, entity, detached, partial);
        if (at != null) setPosition(at);
        Vec3 battle = BattleView.place((Camera) (Object) this);
        if (battle != null) setPosition(battle);
        Vec3 camp = dev.primordia.neoforge.client.CampView.place();
        if (camp != null) {
            setPosition(camp);
            this.detached = false; // a page that has the player in it stands a body there itself
        }
        Vec3 above = PlannerView.place();
        if (above != null) {
            setPosition(above);
            this.detached = true; // the player shows, down by the Hall
        }
        Vec3 won = WonField.place();
        if (won != null) {
            setPosition(won);
            this.detached = false; // somebody stands in for the player there
        }
        Vec3 beside = YardView.place();
        if (beside != null) {
            setPosition(beside);
            this.detached = true; // the player shows, by the Workshop
        }
        Vec3 last = dev.primordia.neoforge.client.death.DeathView.place((Camera) (Object) this, level, partial);
        if (last != null) {
            setPosition(last);
            this.detached = dev.primordia.neoforge.client.death.DeathView.outside(); // the body lies there to be seen
        }
        Vec3 staged = MomentPlayer.place((Camera) (Object) this, partial);
        if (staged == null) return;
        setPosition(staged);
        if (MomentPlayer.outside(partial)) this.detached = true;
    }
}
