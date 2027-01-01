package dev.primordia.core;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.MobParts;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.neoforge.entity.Presets;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToDoubleFunction;

import static dev.primordia.core.CoreTests.check;

/**
 * The parts that Minecraft's mobs teach beside all the others (Sky, 31 Dec 2026: "it must be balanced with the rest of the parts"): none is the
 * plain best buy for its job, alone or many to a body, and none is a plain worse one. Compared at the first tier, by price, complexity, stats and powers.
 */
final class MobBalanceTests {
    private MobBalanceTests() {}

    /** Another way to the very same organ, at the same price. */
    private static final Set<String> SAME_ORGAN = Set.of("primordia:axolotl_gills");

    private static final List<ToDoubleFunction<Stats>> STATS = List.of(Stats::health, Stats::speed, Stats::attack, Stats::defence, Stats::perception, Stats::jump);

    static void run() {
        List<PartDefinition> first = RealParts.ALL.values().stream().filter(d -> PartTiers.tierOf(d.id()) == 1 && d.cost() > 0).toList();
        List<PartDefinition> mobs = first.stream().filter(d -> d.unlock().type() == UnlockRule.Type.MOB).toList();
        List<PartDefinition> others = first.stream().filter(d -> d.unlock().type() != UnlockRule.Type.MOB && !d.id().contains(":kit_")).toList();
        String worse = "", better = "", pairs = "", stacks = "";
        for (PartDefinition m : mobs) {
            if (SAME_ORGAN.contains(m.id())) continue;
            for (PartDefinition o : first) if (o != m && rivals(o, m) && beats(o, m)) worse += " " + m.id() + " by " + o.id();
            for (PartDefinition o : others) if (rivals(o, m) && beats(m, o) && others.stream().noneMatch(a -> a != o && rivals(a, o) && beats(a, o))) better += " " + m.id() + " over " + o.id();
            for (PartDefinition a : others) if (rivals(a, m)) for (PartDefinition b : others) if (rivals(b, m) || loose(b)) if (beats(both(a, b), m)) pairs += " " + m.id() + " by " + a.id() + "+" + b.id();
        }
        check("no mob's part is a plain worse buy than another part:" + worse, mobs.size() >= 12 && worse.isEmpty());
        check("no mob's part is a plain better buy than one that was worth having:" + better, better.isEmpty());
        check("no mob's part is matched by two others for the same price:" + pairs, pairs.isEmpty());
        // Many of one part to a body: a stat adds up with each, so what counts is how much of it a point of complexity buys.
        for (var stat : STATS) {
            double best = others.stream().filter(MobBalanceTests::loose).mapToDouble(d -> stat.applyAsDouble(d.stats()) / d.complexity()).max().orElse(0);
            for (PartDefinition m : mobs) if (loose(m) && stat != STATS.get(5) && stat.applyAsDouble(m.stats()) / m.complexity() > best + 1e-9) stacks += " " + m.id();
        }
        check("no mob's part is the best to stack for any stat:" + stacks, stacks.isEmpty());

        // The in-game check of every part, here too, where it takes no server: a mob's part put on the starter body keeps it inside the size a body may be.
        String big = "";
        Genome body = Presets.ALL.get("starter").apply(new java.util.UUID(1, 2));
        var all = new GenomeValidator.PlayerContext(RealParts.ALL.keySet(), 100_000);
        for (PartDefinition m : RealParts.ALL.values()) if (m.unlock().type() == UnlockRule.Type.MOB) {
            var wrong = GenomeValidator.validate(body, GenomeEdits.addPart(body, m), RealParts.PARTS, all);
            if (!wrong.isEmpty()) big += " " + m.id() + " " + wrong;
        }
        check("every mob's part fits on the starter body:" + big, big.isEmpty());

        boolean own = true, gentle = true;
        for (PartDefinition m : mobs) {
            String mob = m.unlock().where();
            if (m.id().equals(MobParts.bred(mob))) gentle &= MobParts.hint(m).startsWith("Breed two ") && MobParts.hint(m).contains("Hunt a");
            else if (m.id().equals(MobParts.mended(mob))) gentle &= MobParts.hint(m).startsWith("Mend a hurt ") && MobParts.hint(m).contains("Hunt a");
            else gentle &= MobParts.hint(m).startsWith("Hunt a");
            List<String> list = MobParts.of(mob);
            own &= MobParts.ownFirst(list, m.id()::equals).equals(List.of(m.id()));
        }
        check("a gentle mob's part can be learnt by breeding two, and its hint says so", gentle && "primordia:fox_brush".equals(MobParts.bred("minecraft:fox")) && MobParts.bred("minecraft:blaze") == null);
        check("a mob's own part comes before the ones it shares, until it is known", own && MobParts.ownFirst(MobParts.of("minecraft:fox"), id -> false).equals(MobParts.of("minecraft:fox")));
    }

    /** Detail and body parts go on a body in any number, so all of them are rivals for the same room; the rest only within their slot. */
    private static boolean rivals(PartDefinition a, PartDefinition b) { return a.slot() == b.slot() || loose(a) && loose(b); }

    private static boolean loose(PartDefinition d) { return d.slot() == PartSlot.DETAIL || d.slot() == PartSlot.BODY; }

    /** Whether {@code a} costs no more than {@code b} and is at least as good in every way. */
    private static boolean beats(PartDefinition a, PartDefinition b) {
        return a.cost() <= b.cost() && a.complexity() <= b.complexity() && powers(a).containsAll(powers(b))
                && STATS.stream().allMatch(s -> s.applyAsDouble(a.stats()) >= s.applyAsDouble(b.stats()) - 1e-9);
    }

    private static Set<String> powers(PartDefinition d) {
        Set<String> out = new HashSet<>(d.abilities());
        out.addAll(d.moves());
        return out;
    }

    private static PartDefinition both(PartDefinition a, PartDefinition b) {
        Set<String> all = powers(a);
        all.addAll(powers(b));
        return new PartDefinition(a.id(), a.slot(), a.complexity() + b.complexity(), a.cost() + b.cost(), a.stats().plus(b.stats()), all, 0.5);
    }
}
