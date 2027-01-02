package dev.primordia.neoforge.contest;

import dev.primordia.core.contest.BodyClass;
import dev.primordia.core.contest.Build;
import dev.primordia.core.contest.StandIns;
import dev.primordia.core.contest.TrialRules;
import dev.primordia.core.contest.TrialTuning;
import dev.primordia.core.contest.TrialTuning.Key;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.people.Contest;
import dev.primordia.core.people.People;
import dev.primordia.neoforge.civ.rival.CityPeople;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.Comparator;

/** The contest of a city's people ({@link TrialRules}, docs/championships.md): which one it holds, and the words for it. */
public final class Trials {
    private Trials() {}

    /** What a city holds in its colosseum. */
    public static Contest of(MinecraftServer server, RivalCity c) {
        return TrialRules.holds(own(server, c), () -> RivalCityData.get(server).all().stream().filter(o -> !o.id().equals(c.id()) && o.dim().equals(c.dim()))
                .sorted(Comparator.comparingDouble(o -> c.distanceTo(o.x(), o.z()))).map(o -> own(server, o)).toList());
    }

    /** What its own people respect. */
    public static Contest own(MinecraftServer server, RivalCity c) { return CityPeople.of(server, c).map(People::way).map(w -> w.contest).orElse(Contest.FIGHT); }

    public static Build build(Genome g) { return Build.of(g, PartDataLoader.INSTANCE); }

    /** The class of a city's people, which its championship is held for. */
    public static BodyClass bodyClass(MinecraftServer server, RivalCity c) { return SpeciesRegistry.get(server).find(c.species()).map(s -> bodyClass(s.body())).orElse(BodyClass.HEAVY); }

    public static BodyClass bodyClass(Genome g) { return BodyClass.of(StatCalculator.profile(g, PartDataLoader.INSTANCE).complexity()); }

    public static Component name(BodyClass c) { return Component.translatable("primordia.msg.contest.class." + c.id()); }

    /** What it costs a player to enter a championship so many classes below their body's. */
    public static Component above(Contest how, BodyClass held, int above) {
        Component own = name(BodyClass.values()[Math.min(BodyClass.values().length - 1, held.ordinal() + above)]);
        return TrialRules.race(how) ? Component.translatable("primordia.msg.contest.class.above_race", own, String.format(java.util.Locale.ROOT, "%.1f", BodyClass.gate(above) / 20.0))
                : Component.translatable("primordia.msg.contest.class.above", own, Math.round((1 - BodyClass.deals(above)) * 100), Math.round((BodyClass.takes(above) - 1) * 100));
    }

    /** The same for a hero who would stand in for them, or for anybody in a list, in few words. */
    public static Component aboveShort(Contest how, BodyClass held, int above) {
        Component own = name(BodyClass.values()[Math.min(BodyClass.values().length - 1, held.ordinal() + above)]);
        return TrialRules.race(how) ? Component.translatable("primordia.msg.contest.class.short_race", own, String.format(java.util.Locale.ROOT, "%.1f", BodyClass.gate(above) / 20.0))
                : Component.translatable("primordia.msg.contest.class.short", own, Math.round((1 - BodyClass.deals(above)) * 100), Math.round((BodyClass.takes(above) - 1) * 100));
    }

    /** One line on how a body suits a contest. */
    public static Component fit(StandIns.Fit f) {
        return Component.translatable("primordia.msg.contest.fit." + f.what().id(), f.numbers().stream().map(n -> String.format(java.util.Locale.ROOT, "%.1f", n)).toArray());
    }

    public static Component name(Contest c) { return Component.translatable("primordia.msg.contest.trial." + c.id()); }

    /** One line of what it tests, to come after its name. */
    public static Component tests(Contest c) {
        return Component.translatable("primordia.msg.contest.tests." + c.id(), switch (c) {
            case LONG_BOUT -> new Object[] {Math.round(TrialTuning.now().of(Key.BOUT_YIELD) * 100)};
            case AIR_COURSE -> new Object[] {Math.round(TrialTuning.now().of(Key.RACE_UNDER))};
            default -> new Object[0];
        });
    }
}
