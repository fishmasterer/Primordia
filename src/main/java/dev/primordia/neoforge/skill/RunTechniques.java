package dev.primordia.neoforge.skill;

import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.core.skill.TechniqueRules.Yields;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerHeavy;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the techniques of Running do in the world (docs/skills.md, "Techniques"). The numbers are in {@link TechniqueRules}. How a slide, a pounce and a jump go is
 * for the player's own game to say ({@code client/PounceFeel}, {@code client/LeapFeel}), and what a run costs in food is in {@link BodySkills#ran}.
 */
public final class RunTechniques {
    private RunTechniques() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(RunTechniques::fell);
    }

    /** How a fall ends: a player who lands running rolls out of it, and theirs near them land on soft feet. */
    private static void fell(LivingFallEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            if (Techniques.has(p, Talent.ROLL)) e.setDistance((float) TechniqueRules.rolled(e.getDistance(), p.isSprinting() || p.getKnownMovement().horizontalDistance() > TechniqueRules.WALK));
        } else if (e.getEntity() instanceof CreatureEntity c && !c.level().isClientSide && e.getDistance() <= TechniqueRules.SOFT_FALL && Techniques.teacher(c, Talent.SOFT_FEET) != null) e.setDamageMultiplier(0);
    }

    // ---- through the middle -----------------------------------------------------------------------------------------

    /** A sprint under way: how long, and when it put each aside. */
    private static final class Run {
        int ticks;
        final Map<UUID, Long> aside = new HashMap<>();
    }

    private static final ServerScoped<Map<UUID, Run>> RUNS = ServerScoped.perPlayer(HashMap::new); // memory-only: as long as they sprint

    /** Once a tick, through {@link Techniques#tick}: who has run long enough puts aside whoever is small enough and in their way. */
    static void tick(ServerPlayer p) {
        if (!p.isSprinting() || p.isSwimming() || p.isPassenger() || p.getAbilities().flying || p.isFallFlying() || p.isSpectator() || Forms.isDowned(p)) {
            RUNS.get().remove(p.getUUID());
            return;
        }
        Run r = RUNS.get().computeIfAbsent(p.getUUID(), id -> new Run());
        Vec3 v = p.getKnownMovement().multiply(1, 0, 1);
        if (++r.ticks <= TechniqueRules.SHOULDER_AFTER_TICKS || v.lengthSqr() < 1e-4 || !Techniques.has(p, Talent.SHOULDER)) return;
        Vec3 way = v.normalize();
        long now = p.level().getGameTime();
        r.aside.values().removeIf(at -> now - at >= TechniqueRules.SHOULDER_EVERY_TICKS);
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(0.1, 0, 0.1).expandTowards(way.scale(0.6)), e -> moves(p, e))) {
            if (r.aside.putIfAbsent(e.getUUID(), now) != null) continue;
            double side = (e.getX() - p.getX()) * -way.z + (e.getZ() - p.getZ()) * way.x >= 0 ? TechniqueRules.SHOULDERED : -TechniqueRules.SHOULDERED;
            e.setDeltaMovement(-way.z * side, e.getDeltaMovement().y, way.x * side);
            e.hurtMarked = true;
        }
    }

    /** Whether a running player puts this one aside: no friend of theirs, nobody else's own, and no bigger than they are. */
    private static boolean moves(ServerPlayer p, LivingEntity e) {
        return PlayerHeavy.foe(p, e) && (e instanceof Player || !Techniques.spares(e)) && e.isPushable() && !e.isPassenger() && !Evade.steady(e) && Techniques.yields(Techniques.size(p), e) == Yields.FALLS;
    }

    // ---- with them --------------------------------------------------------------------------------------------------

    private static final Techniques.Lent KEEP_UP = new Techniques.Lent("keep_up", Attributes.MOVEMENT_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_BASE, TechniqueRules.KEEP_UP),
            OVER_THE_LEDGE = new Techniques.Lent("over_the_ledge", Attributes.STEP_HEIGHT, AttributeModifier.Operation.ADD_VALUE, TechniqueRules.STEP_UP),
            SWIM_WITH_ME = new Techniques.Lent("swim_with_me", Attributes.WATER_MOVEMENT_EFFICIENCY, AttributeModifier.Operation.ADD_VALUE, 1);

    /** Whose creatures make way for each other now: each creature, and its player. */
    private static final ServerScoped<Map<UUID, UUID>> WAYS = ServerScoped.of(HashMap::new); // memory-only: half a second long

    /** Twice a second, through {@link Techniques#watch}: what theirs near them have of their running. */
    static void near(ServerPlayer p) {
        boolean keep = p.isSprinting() && Techniques.taught(p, Talent.KEEP_UP), ledge = Techniques.taught(p, Talent.OVER_THE_LEDGE), swim = Techniques.taught(p, Talent.SWIM_WITH_ME), way = Techniques.taught(p, Talent.MAKE_WAY);
        List<CreatureEntity> own = keep || ledge || swim || way ? Techniques.theirs(p) : List.of();
        KEEP_UP.to(p, keep ? own.stream().filter(c -> Techniques.follows(p, c)).toList() : List.of());
        OVER_THE_LEDGE.to(p, ledge ? own : List.of());
        SWIM_WITH_ME.to(p, swim ? own.stream().filter(Entity::isInWater).toList() : List.of());
        WAYS.get().values().removeIf(p.getUUID()::equals);
        if (way) for (CreatureEntity c : own) WAYS.get().put(c.getUUID(), p.getUUID());
    }

    /** Whether two of one player's, or one of them and the player, walk through each other (server). Two that both stand still push apart as ever, or they would stand in one place. */
    public static boolean makesWay(CreatureEntity c, Entity e) {
        var ways = WAYS.get();
        if (ways.isEmpty()) return false;
        UUID of = ways.get(c.getUUID());
        if (of == null) return false;
        if (e instanceof Player) return of.equals(e.getUUID());
        return e instanceof CreatureEntity o && of.equals(ways.get(o.getUUID())) && !(c.getNavigation().isDone() && o.getNavigation().isDone());
    }

    /** They left: theirs give back what they were lent, and none makes way any more. */
    static void left(ServerPlayer p) {
        for (var lent : List.of(KEEP_UP, OVER_THE_LEDGE, SWIM_WITH_ME)) lent.to(p, List.of());
        WAYS.get().values().removeIf(p.getUUID()::equals);
    }
}
