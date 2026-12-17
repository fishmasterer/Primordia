package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.MenuSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelSummary;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Each world in Select World also says which stage you reached there ("Survival Mode, Tribe stage"). */
@Mixin(targets = "net.minecraft.client.gui.screens.worldselection.WorldSelectionList$WorldListEntry")
public abstract class WorldListEntryMixin {
    @Shadow
    @Final
    LevelSummary summary;

    @ModifyVariable(method = "render", at = @At("STORE"), ordinal = 0)
    private Component primordia$stage(Component info) {
        return MenuSkin.withStage(info, summary);
    }
}
