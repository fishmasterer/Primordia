package dev.primordia.neoforge.client;

import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.StarBars;
import dev.primordia.neoforge.client.ui.Glass;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * How a star is won, on the galaxy map: a bar for each way with whether it is open and what would open or fill it, from
 * what {@code voyage.StarCards} sent. A star of a planet's own people has one bar, their friendship.
 */
final class StarCard {
    private StarCard() {}

    /** The bars of an empire's star. {@code empires} is the map's part about empires. */
    static void empire(Glass.Column c, CompoundTag empires, String holder, int star) {
        CompoundTag e = empires.getCompound("Empires").getCompound(holder);
        if (!e.getBoolean("Met") || e.getBoolean("Core") || !e.contains("Trade", Tag.TAG_INT)) return;
        Stance stance = stance(e.getString("Stance"));
        int meter = e.getInt("Meter"), trade = e.getInt("Trade"), ships = empires.getInt("Ships");
        c.gap(3);
        c.words(Tidepool.tr("voyage.win.title"), Glass.GOLD);
        if (e.getInt("Home") == star) {
            c.words(Tidepool.tr("voyage.win.home"), Glass.TEXT);
        } else {
            StarBars.Door t = StarBars.trade(stance, meter, trade >= 0);
            way(c, Bar.TRADE, Math.max(0, trade), t, switch (t) {
                case OPEN -> trade >= StarBars.FULL ? "trade.full" : "trade.open";
                case HALF -> meter >= dev.primordia.core.voyage.EmpireRules.PACT_MIN ? "trade.pact" : "trade.half";
                case SHUT -> "trade.shut";
            });
            StarBars.Door i = StarBars.influence(stance, meter);
            if (e.getBoolean("Gave")) c.words(Tidepool.tr("voyage.win.influence.gave"), Glass.TEXT);
            else way(c, Bar.SWAY, e.getInt("Influence"), i, "influence." + word(i));
        }
        way(c, Bar.FORCE, empires.getCompound("Force").getInt("" + star), StarBars.force(ships), stance == Stance.WAR ? "force.war" : "force.peace", ships, StarBars.SHIPS_OPEN);
    }

    /** The one bar of a star that only its own people live at. */
    static void people(Glass.Column c, CompoundTag empires, int star) {
        c.gap(3);
        c.words(Tidepool.tr("voyage.win.people"), Glass.GOLD);
        c.bar(empires.getCompound("People").getInt("" + star), Bar.SWAY.colour());
        c.words(Tidepool.tr("voyage.win.people.how"), Glass.TEXT);
    }

    private static void way(Glass.Column c, Bar bar, int full, StarBars.Door door, String line, Object... args) {
        c.row(bar.displayName + " " + full, Tidepool.tr("voyage.win.door." + word(door)), door == StarBars.Door.OPEN ? 0xFF8FE08A : door == StarBars.Door.HALF ? Glass.GOLD : Glass.LABEL);
        c.bar(full, bar.colour());
        c.words(Tidepool.tr("voyage.win." + line, args), Glass.TEXT);
        c.gap(2);
    }

    private static String word(StarBars.Door d) {
        return d.name().toLowerCase(java.util.Locale.ROOT);
    }

    private static Stance stance(String name) {
        for (Stance s : Stance.values()) if (s.name().equals(name)) return s;
        return Stance.NEUTRAL;
    }
}
