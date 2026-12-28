package dev.primordia.neoforge.weapon;

import dev.primordia.neoforge.skill.Learnt;
import dev.primordia.neoforge.skill.Talents;
import dev.primordia.neoforge.skill.BodySkills;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.weapon.Enchant;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.WeaponStats;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Stuns;
import dev.primordia.neoforge.form.ActiveAbilities;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a worn weapon does to a plain blow. The body's own attack stays what it was, so Lunge, Spit and every other move are the body's; only a
 * plain blow, whatever is in hand, or a companion's bite, is the weapon's.
 */
public final class WeaponBlows {
    private WeaponBlows() {}

    private static final double SWEEP_RANGE = 2, SWEEP_SHARE = .5;
    private static final int STUN_TICKS = 20;
    /** When each player's last blow lets them dodge again. */
    private static final ServerScoped<Map<UUID, Long>> READY = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: under a second long
    /** The companion that bites now and its weapon, and whether a sweep is being dealt, which sets off no other. */
    private static CreatureEntity biter;
    private static Weapon biting;
    private static boolean sweeping;
    /** Whoever strikes now, if they waited until their blow was ready. */
    private static UUID full;
    private static final float FULL = .9F;

    /** Whether weapons count as tier II at most against this one: another player, unless the server is at war. */
    public static boolean held(LivingEntity struck) { return struck instanceof Player && !PrimordiaConfig.townWar(); }

    /** How much of a weapon's reach doesn't count against this one. */
    public static double tooFar(Weapon w, LivingEntity struck) { return held(struck) ? Math.max(0, w.stats().reach() - w.heldStats().reach()) : 0; }

    /** What Knockback I does in Minecraft. */
    private static final double PUSH = .5;
    private static final double LATE = 1;

    /**
     * A blow at another player from further off than a tier II weapon reaches misses. The striker's own game goes by just that ({@code ClientWeapons});
     * here it is refused {@link #LATE} blocks later, for a slow connection.
     */
    private static void reaches(AttackEntityEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        full = p.getAttackStrengthScale(.5F) > FULL ? p.getUUID() : null;
        if (!(e.getTarget() instanceof Player hit)) return;
        double less = Weapons.inUse(p).map(w -> tooFar(w, hit)).orElse(0.0);
        if (less > 0 && !p.canInteractWithEntity(hit, LATE - less)) e.setCanceled(true);
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(WeaponBlows::reaches);
        NeoForge.EVENT_BUS.addListener(WeaponBlows::incoming);
        NeoForge.EVENT_BUS.addListener(WeaponBlows::landed);
    }

    /** Runs a companion's plain bite with its weapon on. */
    public static boolean bite(CreatureEntity c, java.util.function.BooleanSupplier blow) {
        biter = c;
        biting = c.claw().orElse(null);
        try {
            return blow.getAsBoolean();
        } finally {
            biting = null;
            biter = null;
        }
    }

    /** Damage a player does by other means than their own arms, such as a chief's power. To all else it is the source it was made from. */
    public static final class ByOtherMeans extends DamageSource {
        public ByOtherMeans(DamageSource s) { super(s.typeHolder(), s.getDirectEntity(), s.getEntity(), s.sourcePositionRaw()); }
    }

    /** Whether a hit is a player's plain blow with the weapon they wear. */
    public static Optional<Weapon> of(DamageSource s) {
        if (!(s.getEntity() instanceof ServerPlayer p) || s.getDirectEntity() != p || !s.is(DamageTypes.PLAYER_ATTACK)
                || s instanceof ByOtherMeans || s instanceof dev.primordia.neoforge.entity.BossWeakness.Ranged || dev.primordia.neoforge.entity.Stuns.isMove(s) || ActiveAbilities.isLunging()) return Optional.empty();
        return Weapons.inUse(p);
    }

    static double raw(ServerPlayer p) {
        return Forms.genome(p).map(g -> StatCalculator.profile(g, PartDataLoader.INSTANCE).stats().attack() - 1).orElse(0.0);
    }

    /** What the plain blows of a player are multiplied by now. */
    public static double might(ServerPlayer p) { return Weapons.inUse(p).map(w -> w.stats().over(raw(p))).orElse(1.0); }

    private static void incoming(LivingIncomingDamageEvent e) {
        if (e.getEntity().level().isClientSide || sweeping) return;
        DamageSource s = e.getSource();
        if (s instanceof dev.primordia.neoforge.entity.Stuns.Slam slam) {
            Learnt.raise(e, books(slam.tail, e.getEntity())); // how hard it hits is in the slam already
            pierce(e, slam.tail.tail().kind());
            return;
        }
        boolean held = held(e.getEntity());
        if (s.getDirectEntity() instanceof dev.primordia.neoforge.form.SpitGlob g) {
            Weapon made = g.made().orElse(null);
            if (made == null) return;
            if (held) e.setAmount((float) (e.getAmount() * made.shooter().playerShare(made.heldShooter())));
            Learnt.raise(e, books(made, e.getEntity()));
            pierce(e, made.shooter().kind());
            return;
        }
        WeaponStats w;
        double by, learnt;
        if (biting != null && s.getEntity() == biter && s.getDirectEntity() == biter) { // not what the bitten one gives back
            w = biting.stats();
            by = w.companionDamage() * (held ? w.companionPlayerShare(biting.heldStats()) : 1);
            learnt = books(biting, e.getEntity());
        } else {
            Weapon worn = of(s).orElse(null);
            if (worn == null) return;
            ServerPlayer p = (ServerPlayer) s.getEntity();
            w = worn.stats();
            by = w.over(raw(p)) * (held ? w.playerShare(raw(p), worn.heldStats()) : 1);
            learnt = books(worn, e.getEntity()) * (BodySkills.player(e.getEntity()).isPresent() ? 1 : 1 + Talents.own(p, Boon.BLADE)); // the skill alone comes to the most there is against another player
            READY.get().put(p.getUUID(), p.level().getGameTime() + Math.round((held ? Math.max(w.dodgeAfter(), worn.heldStats().dodgeAfter()) : w.dodgeAfter()) * 20));
        }
        e.setAmount((float) (e.getAmount() * by));
        Learnt.raise(e, learnt);
        pierce(e, w.kind());
    }

    /** Whether the books on a weapon count against this one: not a player nor anything of theirs, unless the server is at war. */
    private static boolean booksCount(LivingEntity struck) { return PrimordiaConfig.townWar() || BodySkills.player(struck).isEmpty(); }

    /** What the damage books on a weapon multiply a blow at this one by. */
    private static double books(Weapon w, LivingEntity struck) {
        if (w.enchants().isEmpty() || !booksCount(struck)) return 1;
        double more = 0;
        for (var has : w.enchants().entrySet()) if (switch (has.getKey()) {
            case SMITE -> struck.getType().is(EntityTypeTags.SENSITIVE_TO_SMITE);
            case BANE_OF_ARTHROPODS -> struck.getType().is(EntityTypeTags.SENSITIVE_TO_BANE_OF_ARTHROPODS);
            default -> true;
        }) more += has.getKey().damage(has.getValue());
        return 1 + more;
    }

    /** What the other books do once it has hit. Neither moves nor burns a boss. */
    private static void booksLanded(Weapon w, LivingEntity by, LivingEntity hit) {
        if (w.enchants().isEmpty() || Stuns.boss(hit) || !booksCount(hit)) return;
        if (w.enchants().containsKey(Enchant.KNOCKBACK)) hit.knockback(PUSH, by.getX() - hit.getX(), by.getZ() - hit.getZ());
        if (w.enchants().containsKey(Enchant.FIRE_ASPECT) || w.enchants().containsKey(Enchant.FLAME)) hit.igniteForSeconds(Enchant.BURNS);
    }

    private static void pierce(LivingIncomingDamageEvent e, Piece.Kind kind) {
        double through = kind.ignoresArmour;
        if (through > 0) e.addReductionModifier(DamageContainer.Reduction.ARMOR, (c, less) -> (float) (less * (1 - through)));
    }

    /** What jaws and the three great blades do besides. */
    private static void landed(LivingDamageEvent.Post e) {
        if (e.getEntity().level().isClientSide || sweeping || e.getNewDamage() <= 0) return;
        LivingEntity hit = e.getEntity();
        if (e.getSource() instanceof Stuns.Slam slam && slam.getEntity() instanceof LivingEntity by) booksLanded(slam.tail, by, hit);
        else if (e.getSource().getDirectEntity() instanceof dev.primordia.neoforge.form.SpitGlob g && g.getOwner() instanceof LivingEntity by) g.made().ifPresent(m -> booksLanded(m, by, hit));
        if (biting != null && e.getSource().getEntity() == biter && e.getSource().getDirectEntity() == biter) {
            if (biting.family() == Piece.Family.JAW) hold(hit);
            booksLanded(biting, biter, hit);
            return;
        }
        Weapon w = of(e.getSource()).orElse(null);
        if (w == null) return;
        ServerPlayer p = (ServerPlayer) e.getSource().getEntity();
        if (w.family() == Piece.Family.JAW && p.getUUID().equals(full)) hold(hit);
        booksLanded(w, p, hit);
        Piece blade = w.design().blade();
        if (blade == Piece.RAM_FIST) hit.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, STUN_TICKS, 2), p);
        else if (blade == Piece.CRUSHER && !held(hit)) hit.knockback(CombatRules.attackKnockback(1.6) + .4, p.getX() - hit.getX(), p.getZ() - hit.getZ());
        else if (blade == Piece.CLEAVER) {
            sweeping = true;
            try {
                for (LivingEntity o : p.level().getEntitiesOfClass(LivingEntity.class, hit.getBoundingBox().inflate(SWEEP_RANGE, .5, SWEEP_RANGE),
                        o -> o != p && o != hit && o.isAlive() && p.canAttack(o) && foe(p, o, hit)))
                    o.hurt(p.damageSources().playerAttack(p), (float) (e.getNewDamage() * SWEEP_SHARE));
            } finally {
                sweeping = false;
            }
        }
    }

    /** A full bite holds on for a moment: another player only in a war, and then half as long. */
    private static void hold(LivingEntity hit) {
        if (!held(hit)) Stuns.hold(hit, hit instanceof Player ? WeaponStats.HOLD_PLAYER_TICKS : WeaponStats.HOLD_TICKS);
    }

    /** Only what already fights this side, or is the same kind of thing as what was struck: a sweep never turns on a bystander. */
    private static boolean foe(ServerPlayer p, LivingEntity o, LivingEntity hit) {
        if (o instanceof Player || Teams.allied(p, o) || p.isAlliedTo(o)) return false;
        return o instanceof net.minecraft.world.entity.Mob m && (m.getTarget() == p || m.getTarget() instanceof LivingEntity t && Teams.allied(p, t) || m.isAlliedTo(hit) && !m.isAlliedTo(p));
    }

    /** Ticks until the wearer's last blow lets them dodge; 0 when they may. */
    public static int recovering(ServerPlayer p) {
        long left = READY.get().getOrDefault(p.getUUID(), 0L) - p.level().getGameTime();
        return left > 0 && left < 40 ? (int) left : 0;
    }
}
