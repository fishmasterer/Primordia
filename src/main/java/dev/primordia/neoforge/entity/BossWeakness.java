package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.BossHide;
import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.HitKind;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.neoforge.form.SpitGlob;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;

/** One wild giant's or apex's hide and its weak moments (rules in {@link BossHide}). Server side, not saved. */
public final class BossWeakness {
    /** The bosses with a hide of their own, by the species their design makes. */
    private static final Map<UUID, BossHide.Body> BODIES = Map.of(
            ApexDesigns.idOf(ApexDesigns.BADLANDS), BossHide.Body.RAVAGER,
            ApexDesigns.idOf(ApexDesigns.SNOWY), BossHide.Body.COLOSSUS,
            ApexDesigns.idOf(ApexDesigns.SOUL_SAND), BossHide.Body.RIBWALKER);

    /**
     * Damage done from a distance by something that isn't a projectile: a ship's beam, seeker or bomb. A hide treats it as
     * a shot; to everything else it is the source it was made from.
     */
    public static class Ranged extends DamageSource {
        public Ranged(DamageSource s) {
            super(s.typeHolder(), s.getDirectEntity(), s.getEntity(), s.sourcePositionRaw());
        }
    }

    private final CreatureEntity boss;
    /** Game time of its last opening, or when it last had nobody to fight. */
    private long lastOpen;
    /** The rest it is having is long enough to punish. */
    private boolean longRest;

    BossWeakness(CreatureEntity boss) { this.boss = boss; }

    /** Whether it has the hide: a giant or apex on its own. An alpha or champion has none. */
    public boolean applies() { return (boss.isGiant() || boss.isApex()) && boss.recovery().applies(); }

    private BossHide.Body body() {
        if (boss.isGiant()) return BossHide.Body.GIANT;
        return boss.genome().map(g -> BODIES.get(g.id())).orElse(BossHide.Body.PARTS);
    }

    /** What the world does to it that it takes no harm from: a boss is beaten, not dropped down a hole. */
    static boolean shrugsOff(DamageSource s) {
        return s.is(DamageTypeTags.IS_FALL) || s.is(DamageTypes.CACTUS) || s.is(DamageTypes.SWEET_BERRY_BUSH)
                || s.is(DamageTypes.DROWN) || s.is(DamageTypes.IN_WALL);
    }

    static boolean isShot(DamageSource s) { return s.is(DamageTypeTags.IS_PROJECTILE) || s instanceof Ranged; }

    /** An arrow, or whatever else Minecraft shoots or throws: neither a body's own shot nor a ship's weapon. */
    static boolean isArrow(DamageSource s) { return s.is(DamageTypeTags.IS_PROJECTILE) && !(s instanceof Ranged) && !(s.getDirectEntity() instanceof SpitGlob); }

    /** How a hit on this side of it lands. */
    HitKind hit(MoveRules.Zone zone) {
        if (boss.rush().airborne() && !boss.isOpen()) return HitKind.PLAIN; // from below every side is the same
        if (!boss.isOpen() && boss.brain().kit().soft(zone)) return HitKind.SOFT;
        return BossHide.hit(body(), boss.fight().sides(), zone, boss.isOpen(), boss.rearExposed(),
                boss.combat().phase() == Phase.TELL && (boss.combat().kind() == Kind.STOMP || boss.combat().kind() == Kind.AVALANCHE));
    }

    /** Times the damage of a hit that landed like this. */
    double takes(HitKind hit, DamageSource source) {
        if (boss.brain().kit().shut(source.getSourcePosition())) return 0;
        if (!isShot(source)) return BossHide.blow(hit);
        if (shrouded()) return 0;
        // One of our own shots was already cut to its share as it landed (shotShare); only an opening adds to that.
        if (source.getDirectEntity() instanceof SpitGlob) return hit == HitKind.OPEN ? hit.multiplier : 1;
        return isArrow(source) ? BossHide.arrow(body(), hit, boss.isGliding()) : BossHide.shot(body(), hit, boss.isGliding());
    }

    /** The share of a shot from {@code from} that gets through, with all it carries. */
    double shotShare(Vec3 from) {
        if (shrouded() || boss.brain().kit().shut(from)) return 0;
        return Math.min(1, BossHide.shot(body(), HitSides.of(boss, from), boss.isGliding()));
    }

    /** Wrapped up so that shots slide off, unless it is spent. */
    private boolean shrouded() { return boss.brain().kit().shrouded() && !boss.isOpen(); }

    /** A shot bounced off its armour. A giant that has taken to answering them minds even those. */
    void bounce(DamageSource source) {
        if (boss.brain().mindsShots() && BossRecovery.fighter(source.getEntity()) instanceof LivingEntity by) boss.brain().struck(source, by);
        if (boss.level() instanceof ServerLevel level) HitSides.clang(level, boss);
    }

    double stagger(double damage, HitKind hit, DamageSource source) { return isArrow(source) ? 0 : BossHide.stagger(damage, hit, isShot(source)); }

    /** A hit landed: a light one falls out of the air. */
    void struck() {
        if (!BossHide.dropsFrom(body(), boss.isGliding())) return;
        boss.moves().stopGlide();
        boss.collapse();
    }

    int rest(Kind k) { return applies() ? BossHide.rest(body(), k) : k.weight.recovery; }

    /** It is spent, for this long. A long rest starts with a breath out, so an opening is heard as well as seen. */
    void spent(int ticks) {
        if (longRest || ticks < BossPhases.SHORTEST_OPENING_TICKS) return;
        longRest = true;
        if (applies()) boss.level().playSound(null, boss.getX(), boss.getY(0.8), boss.getZ(), PrimordiaSounds.BOSS_SPENT.get(), SoundSource.HOSTILE, 1.4f, 0.7f);
    }

    /** Whether its next move should be one with a long rest: it has given no opening for a while. */
    boolean owesOpening() { return BossHide.owesOpening(boss.level().getGameTime() - lastOpen); }

    /** Every server tick. */
    void tick() {
        longRest &= boss.combat().phase() == Phase.RECOVERY;
        // The short rest after a light move is over too soon to count as an opening.
        if (longRest || boss.combat().phase() == Phase.STUNNED || !boss.recovery().fighting()) lastOpen = boss.level().getGameTime();
    }
}
