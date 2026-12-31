package dev.primordia.neoforge.civ.act;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.civ.act.GrandActRules;
import dev.primordia.core.civ.act.GrandActTuning;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.WayIn;
import dev.primordia.core.lineage.LineageRules.Mark;
import dev.primordia.core.social.Reputation;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.rival.CityLooks;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.war.HeldCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.ActRowPayload;
import dev.primordia.neoforge.network.ActRowPayload.Change;
import dev.primordia.neoforge.network.ActRowPayload.Place;
import dev.primordia.neoforge.network.ActRowPayload.Row;
import dev.primordia.neoforge.network.ActRowPayload.Side;
import dev.primordia.neoforge.network.ActRowPayload.State;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** What the screen for picking a grand act shows (docs/grand-acts.md, "Picking one"): the acts the town was given, how each stands, and what it would change where. */
final class ActRows {
    private ActRows() {}

    private static final UUID NOWHERE = new UUID(0, 0);

    static ActRowPayload of(ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        Set<Mark> marks = GrandActs.marks(server, t);
        GrandActRules.Held held = GrandActs.held(server, t);
        List<Row> rows = new ArrayList<>();
        for (GrandAct act : GrandActRules.given(marks)) rows.add(row(p, t, act, false, held, marks));
        Optional<GrandAct> used = GrandActs.of(server, t.id()).last().map(GrandActs.Used::act);
        List<GrandAct> last = used.map(List::of).orElseGet(() -> GrandActRules.lasts(held));
        for (GrandAct act : last) rows.add(row(p, t, act, false, held, marks));
        if (last.isEmpty()) rows.add(row(p, t, GrandAct.LAST_MARCH, true, held, marks));
        return new ActRowPayload(rows, held.all() + 1, Money.fund(server, t.id()), Roles.may(server, t, p.getUUID(), TownRoles.Act.GRAND_ACT), GrandActs.voting(t.id()), HeldCities.before(p, t, t.id()));
    }

    private static Row row(ServerPlayer p, Town t, GrandAct act, boolean any, GrandActRules.Held held, Set<Mark> marks) {
        MinecraftServer server = p.server;
        Optional<MutableComponent> no = GrandActs.refusal(server, t, act);
        GrandActs.TownActs acts = GrandActs.of(server, t.id());
        long rest = GrandActRules.rest(act, acts.ready(), GrandActs.online(server, t.id()));
        State state = no.isEmpty() ? State.READY : held.all() + 1 < act.cities() && acts.last().filter(u -> u.act() == act).isEmpty() ? State.CITIES
                : acts.waiting().stream().anyMatch(w -> w.act() == act) ? State.WAITS : rest > 0 ? State.RESTS : State.NO;
        int price = GrandActs.price(server, t, act);
        return new Row(act, any, state, state == State.CITIES ? act.cities() : state == State.RESTS ? (int) rest : 0, no.<Component>map(x -> x).orElse(Component.empty()), price,
                Money.payer(p, t.id(), price).isPresent(), act.rest(), act.past.stream().filter(marks::contains).findFirst(),
                about(act), no.isPresent() ? List.of() : places(server, t, act, held));
    }

    private static List<Place> places(MinecraftServer server, Town t, GrandAct act, GrandActRules.Held held) {
        GrandActTuning n = GrandActTuning.now();
        if (act == GrandAct.HARD_HULLS) return List.of(new Place(NOWHERE, "", home(act), List.of(new Change(say("what.vehicles"), side("can_break"), side("cannot_break"), false))));
        List<RivalCity> cities = GrandActs.targets(server, t, act);
        if (act.last()) return List.of(new Place(NOWHERE, "", Notify.text("civ.acts.row.does.last", GrandActs.names(cities)),
                List.of(new Change(say("what.cities"), number(held.all() + 1), number(held.all() + 1 + cities.size()), false))));
        if (act == GrandAct.QUIET_DAY) {
            MoodState m = Moods.of(server, t.id());
            List<Change> out = new ArrayList<>(List.of(new Change(say("what.mood"), pips(TownMood.lit(m.mood())), pips(TownMood.lit(Math.max(m.mood(), n.get("quiet_day_mood")))), false)));
            if (m.unrest().kind() != MoodState.Kind.CALM) out.add(new Change(say("what.protest"), side("goes_on"), side("over"), false));
            return List.of(new Place(NOWHERE, "", home(act), out));
        }
        return cities.stream().sorted(Comparator.comparing(RivalCity::name)).map(c -> GrandActs.inSiege(server, t, act, c)
                ? new Place(c.id(), c.name(), Notify.text("civ.acts.row.does.siege", c.name()), List.of())
                : new Place(c.id(), c.name(), does(act, c.name()), changes(server, t, act, c))).toList();
    }

    /** What it does in any place it can be used. */
    private static Component about(GrandAct act) {
        if (act.last()) return Notify.text("civ.acts.row.does.last_any");
        return act.kind == GrandAct.Kind.HOME ? home(act) : does(act, say("a_city"));
    }

    private static Component home(GrandAct act) { return act == GrandAct.HARD_HULLS ? sentence(act, GrandActTuning.now().whole("hard_hulls_seconds")) : sentence(act, GrandActTuning.now().whole("quiet_day_days")); }

    private static Component does(GrandAct act, Object c) {
        GrandActTuning n = GrandActTuning.now();
        return switch (act) {
            case STONEFALL -> sentence(act, c, n.whole("stonefall_buildings"));
            case GOOD_WORD, DEAD_CALM, FAT_PURSE, DARK_SKY -> sentence(act, c, n.whole(act.id + "_days"));
            default -> sentence(act, c);
        };
    }

    /** What would be different in a city that nobody besieges. */
    private static List<Change> changes(MinecraftServer server, Town t, GrandAct act, RivalCity c) {
        GrandActTuning n = GrandActTuning.now();
        int relation = RivalCities.relation(server, c, t);
        return switch (act) {
            case GOOD_WORD -> {
                int to = Math.max(relation, n.whole("good_word_relation"));
                List<Change> out = new ArrayList<>(List.of(new Change(say("what.standing"), standing(relation), standing(to), false)));
                WayIn was = WayIn.trade(relation), then = WayIn.trade(to);
                if (was != then) out.add(new Change(say("what.trade"), side(was), side(then), false));
                yield out;
            }
            case GOLDEN_WEEK -> {
                int now = RivalCityData.get(server).existing(c.id(), t.id()).map(s -> s.bar(Bar.TRADE)).orElse(0);
                yield List.of(new Change(say("what.trade"), number(now), number(now + GrandActs.goldenGain(server, t, c)), false),
                        new Change(say("what.first_offer"), side("full_price"), side("quarter_off"), false));
            }
            case DARK_SKY -> {
                int mood = TownMood.lit(GrandActs.mood(server, c)), then = Math.min(mood, TownMood.lit(n.get("dark_sky_mood")));
                List<Change> out = new ArrayList<>(List.of(new Change(say("what.mood"), pips(mood), pips(then), false)));
                if (WayIn.influence(mood) != WayIn.influence(then)) out.add(new Change(say("what.influence"), side(WayIn.influence(mood)), side(WayIn.influence(then)), false));
                yield out;
            }
            case STONEFALL -> {
                int guards = c.guards(WorldClock.day(server)), stand = CityLooks.standingCount(server, c);
                List<Change> out = new ArrayList<>();
                if (stand > 0) out.add(new Change(say("what.buildings"), number(stand), number(Math.max(0, stand - n.whole("stonefall_buildings"))), false)); // none is known before it was ever looked at
                out.add(new Change(say("what.guards"), number(guards), number(guards / 2), false));
                yield out;
            }
            case BROKEN_GATES -> List.of(new Change(say("what.city"), side("free"), side("yours"), false),
                    new Change(say("what.others"), side("as_now"), new Side(Notify.text("civ.acts.row.side.worse", n.whole("broken_gates_relation")), -1), true));
            case DEAD_CALM -> List.of(new Change(say("what.work"), side("as_now"), side("stopped"), false), new Change(say("what.road"), side("as_now"), side("stopped"), false));
            case FAT_PURSE -> List.of(new Change(say("what.road"), side("as_now"), side("stopped"), false));
            default -> List.of();
        };
    }

    private static Component sentence(GrandAct act, Object... args) { return Notify.text("civ.acts.row.does." + act.id, args); }

    private static Component say(String key) { return Notify.text("civ.acts.row." + key); }

    private static Side side(String key) { return new Side(say("side." + key), -1); }

    private static Side side(WayIn way) { return side(way.name().toLowerCase(java.util.Locale.ROOT)); }

    /** A Mood, by how many of its five pips are lit. */
    private static Side pips(int lit) { return new Side(Notify.text("civ.acts.row.side.of_five", lit), -1); }

    private static Side number(long n) { return new Side(Component.literal(Long.toString(n)), -1); }

    private static Side standing(int relation) {
        Reputation.Band band = Reputation.band(relation);
        return new Side(Component.translatable("primordia.ui.journal.band." + band.name().toLowerCase(java.util.Locale.ROOT)), band.ordinal());
    }
}
