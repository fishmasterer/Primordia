package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.pathfinder.PathType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Server side: whoever fights the Miremother, the Wreckback or the Tidecrown Elder finds their feet in its water. On its bed they go as fast as on land, and swimming half
 * as well as that, as with Depth Strider; it wears off a moment after it has lost them. Not saved.
 */
public final class Wading {
    private Wading() {}

    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("primordia", "wading");
    private static final ResourceLocation STEP = ResourceLocation.fromNamespaceAndPath("primordia", "wading_step");
    /** Who wades, and the tick of the server at which each stops. */
    private static final ServerScoped<Map<LivingEntity, Integer>> UNTIL = ServerScoped.of(IdentityHashMap::new); // memory-only: she says it again every half second

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (UNTIL.get().isEmpty()) return;
            int now = e.getServer().getTickCount();
            UNTIL.get().entrySet().removeIf(w -> {
                if (w.getKey().isAlive() && now < w.getValue()) return false;
                var water = w.getKey().getAttribute(Attributes.WATER_MOVEMENT_EFFICIENCY);
                if (water != null) water.removeModifier(ID);
                return true;
            });
        });
    }

    /**
     * The water is its own, if it has this {@code body}: it swims after whom it fights at {@code swims} blocks a second and never goes
     * round the water (0 for one that swims as it is), and they find their feet in it. Every apex carries every apex's moves, so each asks for its own body.
     */
    static void hers(CreatureEntity boss, ServerLevel level, String body, double swims) {
        if (boss.tickCount % 10 != 0 || !body.equals(boss.apexBody())) return;
        LivingEntity aim = boss.combat().aim();
        if (swims > 0) boss.setSwimPace(aim == null ? 0 : swims);
        var step = boss.getAttribute(Attributes.STEP_HEIGHT);
        // Its shallows are all banks a block high: it walks up them, and doesn't stop at each for a jump (1 Jan playtest: "never reached the player").
        if (swims > 0 && step != null && step.getBaseValue() < 1 && !step.hasModifier(STEP)) step.addTransientModifier(new AttributeModifier(STEP, 1 - step.getBaseValue(), AttributeModifier.Operation.ADD_VALUE));
        if (aim == null) return;
        if (swims > 0) boss.setPathfindingMalus(PathType.WATER, 0);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(ApexMoves.WADE_RANGE, 12, ApexMoves.WADE_RANGE), boss.partMoves()::isFoe)) keep(e);
    }

    /** It wades from now on, and for a little while after this was last said. */
    static void keep(LivingEntity e) {
        if (e.getServer() == null) return;
        var water = e.getAttribute(Attributes.WATER_MOVEMENT_EFFICIENCY);
        if (water == null) return;
        if (UNTIL.get().put(e, e.getServer().getTickCount() + ApexMoves.WADE_TICKS) == null)
            water.addOrUpdateTransientModifier(new AttributeModifier(ID, 1, AttributeModifier.Operation.ADD_VALUE));
    }

    /** Whether it does, for tests. */
    public static boolean wades(LivingEntity e) { return UNTIL.get().containsKey(e); }
}
