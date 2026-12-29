package dev.primordia.neoforge.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** A slot's click, for a finger that drags a stack or taps twice ({@link dev.primordia.neoforge.client.Touch}). */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenInvoker {
    @Invoker("slotClicked")
    void primordia$slotClicked(Slot slot, int index, int button, ClickType type);
}
