package dev.primordia.neoforge.civ.act;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.civ.act.GrandActRules;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityPrice;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.WayIn;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Races;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalPlans;
import dev.primordia.neoforge.civ.rival.WaysIn;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.war.SiegeActs;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Which grand act would help a town right now, for one line on the tracker (docs/grand-acts.md, "When one would help"). */
public final class ActCalls {
    private ActCalls() {}

    /** A vehicle counts as in a fight for this long after a blow, and is looked for this far from the player. */
    private static final int FIGHT_TICKS = 200, NEAR = 64;

    private record Spot(UUID town, UUID city, Bar bar) {}

    private record Led(UUID by, long since) {}

    private static final ServerScoped<Map<Spot, Led>> led = ServerScoped.of(HashMap::new); // memory-only: after a restart the days are counted again

    /**
     * The act to call, if the town has one whose moment this is, that nothing stands in the way of and that its fund can pay.
     * {@code goal} is the city the town works on now, and {@code way} how this player picked to win it.
     */
    public static Optional<GrandAct> now(ServerPlayer p, Town t, Optional<RivalCity> goal, Optional<Bar> way) {
        MinecraftServer server = p.server;
        if (!GrandActs.enabled()) return Optional.empty();
        Optional<UUID> rival = leader(server, t);
        long fund = Money.fund(server, t.id());
        for (GrandAct act : GrandActRules.PRESSING)
            if (fund >= act.price() && GrandActs.ready(server, t, act) && helps(p, t, act, goal.orElse(null), way.orElse(null), rival, fund)) return Optional.of(act);
        return Optional.empty();
    }

    private static boolean helps(ServerPlayer p, Town t, GrandAct act, RivalCity goal, Bar way, Optional<UUID> rival, long fund) {
        MinecraftServer server = p.server;
        return switch (act) {
            case HARD_HULLS -> !p.serverLevel().getEntitiesOfClass(VehicleEntity.class, p.getBoundingBox().inflate(NEAR), v -> t.id().equals(v.town()) && !v.knockedOut()
                    && v.getHealth() < v.getMaxHealth() / 2 && v.level().getGameTime() - v.struckAt() < FIGHT_TICKS).isEmpty();
            case STONEFALL -> SiegeActs.beforeWholeGates(server, t.id());
            case QUIET_DAY -> {
                MoodState m = Moods.of(server, t.id());
                yield Moods.enabled() && !GrandActs.quiet(server, t.id()) && (m.mood() < 50 || m.unrest().kind() != MoodState.Kind.CALM);
            }
            case FAT_PURSE -> rival.isPresent() && GrandActs.targets(server, t, act).stream().anyMatch(c -> Races.nation(server, c.id()).equals(rival.get()));
            case GOOD_WORD -> way == Bar.TRADE && shut(server, t, goal, act, way);
            case BROKEN_GATES -> way == Bar.FORCE && shut(server, t, goal, act, way);
            case DARK_SKY -> way == Bar.SWAY && shut(server, t, goal, act, way);
            case GOLDEN_WEEK -> way == Bar.TRADE && on(server, t, goal, act) && fund >= act.price() + CityPrice.offers().stream().mapToInt(x -> x).min().orElse(0);
            case DEAD_CALM -> {
                List<UUID> from = RivalPlans.announced(server, t.id());
                yield !from.isEmpty() && GrandActs.targets(server, t, act).stream().anyMatch(c -> from.contains(c.id()));
            }
            default -> false;
        };
    }

    /** Whether the way the player picked is shut at the city, and the act can be used on it. */
    private static boolean shut(MinecraftServer server, Town t, RivalCity goal, GrandAct act, Bar way) {
        return on(server, t, goal, act) && WaysIn.of(server, goal.id(), t.id()).get(way) == WayIn.SHUT;
    }

    private static boolean on(MinecraftServer server, Town t, RivalCity goal, GrandAct act) {
        return goal != null && GrandActs.targets(server, t, act).stream().anyMatch(c -> c.id().equals(goal.id()));
    }

    /** A rival nation that has led a bar at one of the town's own cities for long enough. */
    private static Optional<UUID> leader(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        long today = TownSavedData.get(server).onlineDays(t.id());
        Optional<UUID> out = Optional.empty();
        for (UUID city : data.atlas(t.id())) for (Bar b : Bar.values()) {
            Spot at = new Spot(t.id(), city, b);
            UUID by = RivalCities.holder(server, city).filter(t.id()::equals).isEmpty() ? null
                    : data.race(city).lead(b).map(l -> l.who()).filter(w -> !w.equals(t.id()) && TownSavedData.get(server).get(w).isEmpty()).orElse(null);
            if (by == null) {
                led.get().remove(at);
                continue;
            }
            Led was = led.get().get(at);
            if (was == null || !was.by().equals(by)) led.get().put(at, was = new Led(by, today));
            if (out.isEmpty() && today - was.since() >= GrandActRules.LED_DAYS) out = Optional.of(by);
        }
        return out;
    }

    /** As if every rival that leads somewhere now had led for so many days more. */
    public static void forTestsLed(int days) { led.get().replaceAll((k, v) -> new Led(v.by(), v.since() - days)); }
}
