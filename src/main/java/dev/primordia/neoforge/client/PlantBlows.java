package dev.primordia.neoforge.client;

import dev.primordia.neoforge.util.ThroughPlants;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import javax.annotation.Nullable;

/** Lets the attack button strike through grass and crops ({@link ThroughPlants}). All else, the use button too, still goes to the plant. */
public final class PlantBlows {
    private PlantBlows() {}

    /** What the game last found ahead, and who stands behind it if that is a plant. */
    @Nullable
    private static HitResult ahead;
    @Nullable
    private static EntityHitResult behind;

    /** The game has looked along somebody's eyes, or a finger, and found this. */
    public static void looked(Entity eyes, double reach, float partial, HitResult found) {
        Minecraft mc = Minecraft.getInstance();
        behind = eyes == mc.player ? ThroughPlants.struck(mc.player, eyes.getEyePosition(partial), eyes.getViewVector(partial), reach, found, e -> WorldTouch.friend(e, mc.player)) : null;
        ahead = behind == null ? null : found;
    }

    /** Who is struck when what is ahead is this; null if that is no plant, or nobody is behind it. */
    @Nullable
    static EntityHitResult behind(@Nullable HitResult hit) {
        return hit != null && hit == ahead && behind != null && behind.getEntity().isAlive() ? behind : null;
    }

    /** Before the attack button does its work: sets whom it strikes as what is ahead, and returns what was, to put back after. */
    public static HitResult aim(Minecraft mc) {
        HitResult was = mc.hitResult;
        EntityHitResult to = behind(was);
        if (to != null) mc.hitResult = to;
        return was;
    }
}
