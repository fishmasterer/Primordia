package dev.thumbwise.client.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface MinecraftAccess {
    @Invoker("startAttack") boolean thumbwise$attack();
    @Accessor("rightClickDelay") void thumbwise$useDelay(int ticks);
}
