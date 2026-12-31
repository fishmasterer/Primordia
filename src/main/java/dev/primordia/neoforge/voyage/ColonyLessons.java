package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.voyage.ColonyIncome;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.core.voyage.Threats;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * What a colony asks of its founders, each brought in once, at the moment it first matters, as {@link FightLessons} does for fights.
 * Where the game already says what came of it (a route's sale, a world that rose, goods that arrived), nothing is added here.
 */
public final class ColonyLessons {
    private ColonyLessons() {}

    public enum Lesson {
        /** The first Workshop planned that a vent feeds: Houses go beside it. */
        HOUSES,
        /** Spice sold by hand a second time, with no route yet. */
        ROUTE,
        /** The first climate device, or row of life, on a world below Settled. */
        WORLD,
        /** The first raid is over, at a colony that can't look after itself. */
        QUIET,
        /** A second colony: they can send each other goods. */
        GOODS;

        private String key(boolean done) {
            return "colony:" + name().toLowerCase(Locale.ROOT) + (done ? ":done" : "");
        }

        private String text(boolean done) {
            return "voyage.colony_lesson." + name().toLowerCase(Locale.ROOT) + (done ? ".done" : "");
        }
    }

    /** Defence with which a raid nobody meets takes nothing ({@link Threats#loss}). */
    private static final int QUIET_AT = 2;

    private static boolean knows(ServerPlayer p, Lesson l, boolean done) {
        return Voyage.Data.get(p.server).learnt(p.getUUID()).contains(l.key(done));
    }

    private static void learn(ServerPlayer p, String key) {
        Voyage.Data d = Voyage.Data.get(p.server);
        Set<String> all = new HashSet<>(d.learnt(p.getUUID()));
        all.add(key);
        d.learnt(p.getUUID(), all);
    }

    /** Says what to do, the first time only. */
    static void show(ServerPlayer p, Lesson l, Object... args) {
        if (knows(p, l, false)) return;
        learn(p, l.key(false));
        Notify.chat(p, Notify.Tone.NOTE, l.text(false), args);
    }

    /** They did it: says what came of it, once, if they were ever told. */
    private static void done(ServerPlayer p, Lesson l, Object... args) {
        if (!knows(p, l, false) || knows(p, l, true)) return;
        learn(p, l.key(true));
        Notify.chat(p, Notify.Tone.NEWS, l.text(true), args);
    }

    /** The colony's townspeople who are on. */
    private static List<ServerPlayer> on(MinecraftServer server, Outpost o) {
        return Outposts.town(server, o).map(t -> RivalCities.members(server, t)).orElse(List.of()).stream()
                .map(server.getPlayerList()::getPlayer).filter(Objects::nonNull).toList();
    }

    /** A building was planned by hand. */
    static void planned(ServerPlayer p, Outpost o, TownBuilding kind) {
        if (kind != TownBuilding.WORKSHOP) return;
        var vents = Climates.vents(p.server, o.planet());
        Outpost built = o.withBuildings(o.buildings().stream().map(TownBuilding.Placed::finished).toList());
        if (ColonyIncome.fedWorks(built, vents) > 0 && ColonyIncome.housesBeside(built, vents) == 0) show(p, Lesson.HOUSES, kind.displayName);
    }

    /** A building was finished, or a plan called off. */
    static void built(MinecraftServer server, Outpost o) {
        if (ColonyIncome.housesBeside(o, Climates.vents(server, o.planet())) > 0) for (ServerPlayer p : on(server, o))
            done(p, Lesson.HOUSES, TownBuilding.WORKSHOP.displayName, CargoLinks.name(o), Outposts.spiceADawn(server, o));
        guarded(server, o);
    }

    /** Spice was sold by hand, and not for the first time. {@code price} is what a lot of it pays there now. */
    static void soldAgain(ServerPlayer p, UUID town, int price) {
        var colonies = Voyage.Data.get(p.server).outposts(town).values();
        if (price > 0 && colonies.stream().allMatch(o -> o.sells().isEmpty()) && colonies.stream().anyMatch(o -> Outposts.spiceADawn(p.server, o) > 0))
            show(p, Lesson.ROUTE, Money.text(SpiceRules.byRoute(price)), Money.text(price));
    }

    /** A device was stood, or a row filled, on the colony's world. */
    static void raising(MinecraftServer server, Outpost o) {
        TerraRules.Stage now = Climates.stage(server, o.planet()), next = TerraRules.Stage.SETTLED;
        if (now.compareTo(next) < 0) for (ServerPlayer p : on(server, o)) show(p, Lesson.WORLD, Climates.name(o.planet()), next.buildings, now.buildings);
    }

    /** A threat there is over, whoever won it. */
    static void over(MinecraftServer server, Outpost seen, Threats.Kind kind) {
        if (kind != Threats.Kind.RAID) return;
        Outpost o = Outposts.current(server, seen);
        if (ColonyThreats.turrets(server, o) < QUIET_AT && UberTurrets.of(server, o).isEmpty())
            for (ServerPlayer p : on(server, o)) show(p, Lesson.QUIET, CargoLinks.name(o));
    }

    /** Whether the colony looks after itself by now. */
    static void guarded(MinecraftServer server, Outpost o) {
        if (ColonyThreats.turrets(server, o) >= QUIET_AT) for (ServerPlayer p : on(server, o)) done(p, Lesson.QUIET, CargoLinks.name(o));
    }

    public static void forTestsPlanned(ServerPlayer p, Outpost o, TownBuilding kind) { planned(p, o, kind); }

    public static void forTestsBuilt(MinecraftServer server, Outpost o) { built(server, o); }

    public static void forTestsSoldAgain(ServerPlayer p, UUID town, int price) { soldAgain(p, town, price); }

    public static boolean forTestsKnows(ServerPlayer p, Lesson l, boolean done) {
        return knows(p, l, done);
    }
}
