package dev.primordia.neoforge.client.editor;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Piece.Family;
import dev.primordia.core.weapon.Piece.Way;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.ShooterStats;
import dev.primordia.core.weapon.TailStats;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.WeaponStats;
import dev.primordia.neoforge.client.ClientWeapons;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;

/**
 * What a weapon does on a body, in four numbers to show. Claws' and jaws' are damage a blow, blows a second, reach and seconds before a dodge; a
 * tail's damage a slam, seconds between slams, reach and arc; a shooter's damage a shot, shots before it overheats, reach and degrees off.
 */
final class WeaponNumbers {
    private final Entity target;
    private final CreatureProfile profile;

    WeaponNumbers(Entity target, Genome body) {
        this.target = target;
        this.profile = StatCalculator.profile(body, PartDataLoader.INSTANCE);
    }

    boolean forPlayer() { return target instanceof Player; }

    /** Whether all four numbers mean something: a companion bites at its own pace. */
    boolean four(Family f) { return forPlayer() || f == Family.TAIL; }

    double[] of(Weapon w) { return of(w.design(), w.quality()); }

    double[] of(Design d, Quality q) {
        return switch (d.family()) {
            case TAIL -> TailStats.of(d, q).numbers(attack());
            case SHOOTER -> shots(ShooterStats.of(d, q));
            case CLAW, JAW -> blows(WeaponStats.of(d, q));
        };
    }

    /** The body's own, with nothing on where a weapon of this family would be. */
    double[] bare(Family f) {
        return switch (f) {
            case TAIL -> TailStats.plain(attack());
            case SHOOTER -> shots(null);
            case CLAW, JAW -> blows(null);
        };
    }

    private double raw() { return profile.stats().attack() - 1; }

    /** What it shoots with, or would. */
    Shot shot() { return Shot.of(profile.abilities()).filter(s -> !s.fromSpace()).orElse(Shot.QUILLS); }

    /** A shooter's, or the body's own shot's. A creature keeps the pace of the part it shoots from. */
    private double[] shots(ShooterStats s) {
        if (forPlayer()) return s == null ? ShooterStats.plain(shot(), attack()) : s.numbers(attack());
        return s == null ? new double[]{shot().hit(attack()) * shot().count, 0, shot().range, 0} : new double[]{attack() * s.creature(shot()) * s.count(), 0, Math.min(shot().range, s.rule().reach()), 0};
    }

    /** What a move of the body goes by. */
    private double attack() { return forPlayer() ? Math.max(2, 1 + CombatRules.playerBodyAttack(raw())) : raw() + 1; }

    /** Claws' or jaws', or bare hands'. */
    private double[] blows(WeaponStats w) {
        double raw = raw();
        if (!(target instanceof Player p)) return new double[]{(raw + 1) * (w == null ? 1 : w.companionDamage()), 0, w == null ? 0 : w.reach(), 0};
        double worn = ClientWeapons.book().wornBy(p.getUUID(), Way.BLOW).map(x -> x.stats().reach()).orElse(0.0);
        double arm = p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) - (p.getMainHandItem().isEmpty() ? worn : 0);
        return w == null ? new double[]{1 + CombatRules.playerBodyAttack(raw), 2, arm, 0} : new double[]{w.blow(raw), w.rate(), arm + w.reach(), w.dodgeAfter()};
    }

    /** The lang key under {@code shape.} of what number {@code i} is. */
    static String key(Family f, int i) {
        return switch (i) {
            case 0 -> f == Family.SHOOTER ? "damage_shot" : "damage";
            case 1 -> f == Family.TAIL ? "recharge" : f == Family.SHOOTER ? "shots" : "rate";
            case 2 -> "reach";
            default -> f == Family.TAIL ? "arc" : f == Family.SHOOTER ? "stray" : "dodge";
        };
    }

    /** Whether more of number {@code i} is better: less is for the wait between slams, the wait before a dodge and how far off a shot goes. */
    static boolean up(Family f, int i) { return i != (f == Family.TAIL ? 1 : 3); }

    static String text(double v) { return v == 0 ? "0" : v >= 100 ? Integer.toString((int) Math.round(v)) : String.format(Locale.ROOT, v < 1 && v > 0 ? "%.2f" : "%.1f", v); }
}
