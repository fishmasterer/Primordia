package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Server side: whoever fights the Miremother finds their feet in her water. On its bed they go as fast as on land, and swimming half
 * as well as that, as with Depth Strider; it wears off a moment after she has lost sight of them. Not saved.
 */
public final class Wading {
    private Wading() {}

    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("primordia", "wading");
    /** Who wades, and the tick of the server at which each stops. */
    private static final Map<LivingEntity, Integer> UNTIL = new IdentityHashMap<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (UNTIL.isEmpty()) return;
            int now = e.getServer().getTickCount();
            UNTIL.entrySet().removeIf(w -> {
                if (w.getKey().isAlive() && now < w.getValue()) return false;
                var water = w.getKey().getAttribute(Attributes.WATER_MOVEMENT_EFFICIENCY);
                if (water != null) water.removeModifier(ID);
                return true;
            });
        });
    }

    /** It wades from now on, and for a little while after this was last said. */
    static void keep(LivingEntity e) {
        if (e.getServer() == null) return;
        var water = e.getAttribute(Attributes.WATER_MOVEMENT_EFFICIENCY);
        if (water == null) return;
        if (UNTIL.put(e, e.getServer().getTickCount() + ApexMoves.WADE_TICKS) == null)
            water.addOrUpdateTransientModifier(new AttributeModifier(ID, 1, AttributeModifier.Operation.ADD_VALUE));
    }

    /** Whether it does, for tests. */
    public static boolean wades(LivingEntity e) { return UNTIL.containsKey(e); }
}
