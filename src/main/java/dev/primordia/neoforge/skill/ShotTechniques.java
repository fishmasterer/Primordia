package dev.primordia.neoforge.skill;

import dev.primordia.core.companion.WeaponRules;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.neoforge.civ.field.FieldLessons;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Stuns;
import dev.primordia.neoforge.form.PlayerShots;
import dev.primordia.neoforge.form.SpitGlob;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What the techniques of Shooting do in the world (docs/skills.md, "Techniques"). The numbers are in {@link TechniqueRules}; what changes the shot
 * itself is asked for by {@link PlayerShots}, whom theirs go for after a shot is in {@link ClawTechniques}, and who covers an aiming player in {@link Techniques#watch}.
 */
public final class ShotTechniques {
    private ShotTechniques() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(ShotTechniques::landed);
        NeoForge.EVENT_BUS.addListener(ShotTechniques::covered);
    }

    // ---- the player's own shot --------------------------------------------------------------------------------------

    /** Whether a shot of theirs leaves now without straying though they don't aim: they stand still or sneak, and know how to breathe. */
    public static boolean steady(ServerPlayer p) {
        return (p.isShiftKeyDown() || p.getKnownMovement().horizontalDistance() < TechniqueRules.STILL) && Techniques.has(p, Talent.STEADY_BREATH);
    }

    /** Until when a pull of each player's trigger follows their sidestep, and their Lunge a shot that landed. */
    private static final ServerScoped<Map<UUID, Long>> STEPPED = ServerScoped.perPlayer(HashMap::new), LANDED = ServerScoped.perPlayer(HashMap::new); // memory-only: a second or two long

    /** A sidestep of theirs happened at {@code now}: a shot may follow it. {@link Long#MIN_VALUE} when one has. */
    public static void stepped(ServerPlayer p, long now) {
        if (now == Long.MIN_VALUE) STEPPED.get().remove(p.getUUID());
        else if (Techniques.has(p, Talent.STEP_AND_SHOOT)) STEPPED.get().put(p.getUUID(), now + TechniqueRules.linkTicks(Techniques.own(p)));
    }

    /** Whether a pull of the trigger fires at once now, whatever the wait. */
    public static boolean linked(ServerPlayer p, long now) { return now <= STEPPED.get().getOrDefault(p.getUUID(), Long.MIN_VALUE) && Techniques.has(p, Talent.STEP_AND_SHOOT); }

    /** Whether the Lunge key works now as a link from a shot that landed. */
    public static boolean follows(ServerPlayer p, long now) { return now <= LANDED.get().getOrDefault(p.getUUID(), Long.MIN_VALUE) && Techniques.has(p, Talent.FOLLOW_THE_SHOT); }

    /** The same, and from now on it doesn't until another shot lands. */
    public static boolean followed(ServerPlayer p, long now) {
        boolean does = follows(p, now);
        if (does) LANDED.get().remove(p.getUUID());
        return does;
    }

    // ---- a shot landed ----------------------------------------------------------------------------------------------

    private static void landed(LivingDamageEvent.Post e) {
        LivingEntity hit = e.getEntity();
        DamageSource s = e.getSource();
        if (hit.level().isClientSide || e.getNewDamage() <= 0 || !(s.getDirectEntity() instanceof SpitGlob) || s.getEntity() == hit) return;
        boolean spared = Techniques.spares(hit);
        if (s.getEntity() instanceof ServerPlayer p) {
            if (Techniques.has(p, Talent.FOLLOW_THE_SHOT)) LANDED.get().put(p.getUUID(), p.level().getGameTime() + TechniqueRules.linkTicks(Techniques.own(p)));
            if (!hit.isAlive()) return;
            if (Techniques.has(p, Talent.MARK)) mark(p, hit);
            if (Techniques.has(p, Talent.SPOIL)) spoil(p, hit);
            if (!spared && Techniques.taught(p, Talent.PIN_DOWN)) pinDown(hit);
        } else if (s.getEntity() instanceof CreatureEntity c && hit.isAlive() && !spared) {
            if (Heroes.knows(c, Talent.MARK)) mark(c, hit);
            if (Heroes.knows(c, Talent.SPOIL)) spoil(c, hit);
            if (Techniques.teacher(c, Talent.PIN_DOWN) != null) pinDown(hit);
        }
    }

    private static void mark(LivingEntity by, LivingEntity hit) { hit.addEffect(new MobEffectInstance(MobEffects.GLOWING, TechniqueRules.MARK_TICKS, 0, false, false), by); }

    /** The move that whoever was hit is winding up comes to nothing if they go by their size. A big one's stagger bar fills a little instead, once for the move. */
    private static void spoil(LivingEntity by, LivingEntity hit) {
        if (!(hit instanceof CreatureEntity c) || !c.meetsWindUp()) return;
        switch (Techniques.yields(Techniques.size(by), c)) {
            case FALLS -> c.spoilMove();
            case STAGGERS -> c.addStagger(c.staggerCapacity() * TechniqueRules.SPOIL_STAGGER_SHARE);
            case STANDS -> {}
        }
    }

    /** When each was last kept from shooting. */
    private static final ServerScoped<Map<UUID, Long>> PINNED = ServerScoped.of(HashMap::new); // memory-only: seconds long

    /** One that shoots can't for a moment: as often as somebody can be slowed, and no boss. */
    private static void pinDown(LivingEntity hit) {
        if (FieldLessons.fights(hit)) {
            FieldLessons.holdFire(hit);
            return;
        }
        if (!(hit instanceof CreatureEntity c) || !c.shoots() || c.isBattling() || Stuns.boss(c)) return;
        long now = c.level().getGameTime();
        PINNED.get().values().removeIf(at -> now - at >= WeaponRules.SLOW_EVERY_TICKS);
        if (PINNED.get().putIfAbsent(c.getUUID(), now) == null) c.holdFire(TechniqueRules.PIN_DOWN_TICKS);
    }

    // ---- what their creatures do with it ----------------------------------------------------------------------------

    /** A shot of a player's left: theirs who shoot and have somebody in sight shoot with it. Only one at a time may wind up a shot at the same one, so the others follow as soon as they can. */
    public static void volley(ServerPlayer p) {
        if (!Techniques.taught(p, Talent.VOLLEY)) return;
        if (FieldLessons.fights(p)) {
            FieldLessons.volley(p);
            return;
        }
        Techniques.theirs(p).stream().filter(c -> c.shoots() && !c.isDowned() && !c.isBattling() && !c.midMove() && c.getTarget() != null && c.getTarget().isAlive() && c.canAttack(c.getTarget())
                && c.getSensing().hasLineOfSight(c.getTarget())).limit(TechniqueRules.TAUGHT_MOST).forEach(c -> c.shootNow(c.getTarget()));
    }

    /** Something shot or thrown at one of theirs while their part is warm. */
    private static void covered(LivingIncomingDamageEvent e) {
        DamageSource s = e.getSource();
        if (!(e.getEntity() instanceof CreatureEntity c) || c.level().isClientSide || s.getDirectEntity() == null || s.getDirectEntity() == s.getEntity()) return;
        ServerPlayer p = Techniques.teacher(c, Talent.HEADS_DOWN);
        if (p != null && PlayerShots.shooting(p)) e.setAmount((float) (e.getAmount() * TechniqueRules.HEADS_DOWN_TAKES));
    }
}
