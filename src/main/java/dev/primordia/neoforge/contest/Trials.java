package dev.primordia.neoforge.contest;

import dev.primordia.core.contest.Build;
import dev.primordia.core.contest.TrialRules;
import dev.primordia.core.contest.TrialTuning;
import dev.primordia.core.contest.TrialTuning.Key;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.people.Contest;
import dev.primordia.core.people.People;
import dev.primordia.neoforge.civ.rival.CityPeople;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.data.PartDataLoader;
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
