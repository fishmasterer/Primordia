package dev.primordia.neoforge.client;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Piece.Family;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.ShooterStats;
import dev.primordia.core.weapon.TailStats;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.WeaponStats;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.Minecraft;

import java.util.List;

/**
 * A weapon next to the one the player wears for the same way of attacking, or next to their body without one.
 *
 * @param than says which of the two it is next to
 */
public record WeaponCompare(String than, List<Line> lines) {
    /** One number, by its key under {@code won.}: what it is now, and with this weapon. */
    public record Line(String key, double was, double is, boolean lessIsBetter) {
        boolean better() { return lessIsBetter ? is < was : is > was; }
    }

    public static WeaponCompare of(Genome body, Design d, Quality q) {
        double raw = body == null ? 0 : StatCalculator.profile(body, PartDataLoader.INSTANCE).stats().attack() - 1, attack = 1 + CombatRules.playerBodyAttack(raw);
        boolean tail = d.family() == Family.TAIL;
        Weapon worn = ClientWeapons.book().wornBy(Minecraft.getInstance().player.getUUID(), d.family().way).orElse(null);
        String than = Tidepool.tr("market.weapon." + (worn != null ? "yours" : tail ? "bare.tail" : d.family() == Family.SHOOTER ? "bare.shooter" : "bare"));
        if (tail) {
            double least = Math.max(2, attack);
            double[] was = worn == null ? TailStats.plain(least) : worn.tail().numbers(least), is = TailStats.of(d, q).numbers(least);
            return new WeaponCompare(than, List.of(new Line("damage", was[0], is[0], false), new Line("reach", was[2], is[2], false), new Line("wait", was[1], is[1], true)));
        }
        if (d.family() == Family.SHOOTER) {
            double least = Math.max(2, attack);
            Shot own = body == null ? null : Shot.of(StatCalculator.profile(body, PartDataLoader.INSTANCE).abilities()).orElse(null);
            double[] was = worn != null ? worn.shooter().numbers(least) : own != null ? ShooterStats.plain(own, least) : new double[4], is = ShooterStats.of(d, q).numbers(least);
            return new WeaponCompare(than, List.of(new Line("damage", was[0], is[0], false), new Line("reach", was[2], is[2], false), new Line("shots", was[1], is[1], false)));
        }
        WeaponStats was = worn == null ? null : worn.stats(), is = WeaponStats.of(d, q);
        return new WeaponCompare(than, List.of(
                new Line("damage", was == null ? attack : was.blow(raw), is.blow(raw), false),
                new Line("reach", was == null ? 0 : was.reach(), is.reach(), false),
                new Line("speed", was == null ? 2 : was.rate(), is.rate(), false)));
    }
}
