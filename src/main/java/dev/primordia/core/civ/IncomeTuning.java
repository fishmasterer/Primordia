package dev.primordia.core.civ;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The money a town makes by itself, from the {@code income} section of {@code data/primordia/civ_tuning.json}. A day of ours
 * stands in for a minute of Spore's. Spore's: what a town starts with, what a factory earns for each house and city hall
 * beside it, and what a good is worth (its harvests bring 100 to 1,000, ours 2 to 20 goods). A held city pays as if it had one
 * such link a level, which makes 2,000 for a full one. What a crate pays is ours: no source gives Spore's. Sums are before the
 * money scale.
 *
 * @param start       what a new town's fund holds
 * @param worksLink   what a Works earns a day for each House beside it, and for the Hall
 * @param cityLevel   what a held city pays a day for each of its levels
 * @param partner     and a Partner this many times that
 * @param merchant    a Merchant city this many times that
 * @param trade       and one whose governor is told to trade
 * @param crate       what a crate of an ordinary good such as timber is usually worth ({@link dev.primordia.core.civ.rival.CityGoods})
 * @param markUp      a market keeper's cut, as a share: added to the price when it sells, and taken off when it buys
 * @param good        what each good fetched from a wellspring also brings
 * @param payLeast    the least the town's mood makes of a day's money
 * @param payMost     and the most
 * @param raidShare   what a beaten raid brings the town that fought it off, as a share of what a dawn brings it; ours
 * @param raidLeast   and the least it brings
 */
public record IncomeTuning(double start, double worksLink, double cityLevel, double partner, double merchant, double trade, double crate, double markUp, double good, double payLeast, double payMost, double raidShare, double raidLeast) {
    public static final IncomeTuning USUAL = new IncomeTuning(1000, 400, 400, 1.5, 1.25, 1.25, 100, 0.06, 50, 0.5, 2, 0.1, 100);
    private static volatile IncomeTuning now = USUAL;

    public IncomeTuning {
        payMost = Math.max(payLeast, payMost);
    }

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static IncomeTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        IncomeTuning u = USUAL;
        IncomeTuning t = new IncomeTuning(of(left, "start", u.start), of(left, "works_link", u.worksLink), of(left, "city_level", u.cityLevel),
                of(left, "partner", u.partner), of(left, "merchant", u.merchant), of(left, "trade", u.trade),
                of(left, "crate", u.crate), of(left, "mark_up", u.markUp), of(left, "good", u.good),
                of(left, "pay_least", u.payLeast), of(left, "pay_most", u.payMost), of(left, "raid_share", u.raidShare), of(left, "raid_least", u.raidLeast));
        for (String id : left.keySet()) problems.add("unknown income number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(0, Math.min(1e6, n));
    }

    public static IncomeTuning now() {
        return now;
    }

    public static void use(IncomeTuning t) {
        now = t;
    }
}
