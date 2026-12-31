package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.MarchEvent;
import dev.primordia.core.civ.war.MarchEvent.Answer;
import dev.primordia.core.civ.war.MarchEvent.Effect;
import dev.primordia.core.civ.war.MarchEvent.Facts;
import dev.primordia.core.civ.war.MarchEvent.Near;
import dev.primordia.core.civ.war.MarchEvent.What;
import dev.primordia.core.civ.war.MarchLog;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.hero.Captains;
import dev.primordia.neoforge.civ.field.Meetings;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.TownNames;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What comes up in a player's party on the road ({@link MarchEvent}, docs/march-events.md): now and then its troops have something to ask. The
 * player hears that they do, and what it is when they turn to one of them. Unanswered, the troops settle it themselves.
 */
public final class MarchTalk {
    private MarchTalk() {}

    /** Ticks between two looks, and one look in so many brings something up once it may. */
    private static final int LOOK = 600, ONE_IN = 4;
    /** How long a victory is fresh, in ticks. */
    private static final int FRESH = 6000;
    /** How far the bearer may be from its leader, and from how far somebody still speaks. */
    private static final double BY = 48, HEARS = 16;
    /** How near a city must be to have to do with a party. */
    private static final double REACH = 600;
    /** What the buttons' ids begin with. */
    private static final String ACT = "march:";

    private static final ServerScoped<Map<UUID, Long>> WON = ServerScoped.perPlayer(HashMap::new); // memory-only: a victory is old news after a restart

    public static final class Data extends WorldStore<Map<UUID, MarchLog>> {
        public static final String NAME = "primordia_march_events";
        private static final Codec<MarchEvent> EVENT = Codec.STRING.comapFlatMap(s -> MarchEvent.byId(s).map(DataResult::success)
                .orElseGet(() -> DataResult.error(() -> "unknown: " + s)), MarchEvent::id);
        private static final Codec<MarchLog> LOG = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.LONG, "Next", 0L).forGetter(MarchLog::next),
                WorldCodecs.field(WorldCodecs.map(EVENT, Codec.LONG), "Last", Map.<MarchEvent, Long>of()).forGetter(MarchLog::last),
                EVENT.optionalFieldOf("Asks").forGetter(MarchLog::asks),
                WorldCodecs.field(Codec.LONG, "Since", 0L).forGetter(MarchLog::since),
                WorldCodecs.UUID_TEXT.optionalFieldOf("City").forGetter(MarchLog::city)
        ).apply(i, MarchLog::new));
        static final Codec<Map<UUID, MarchLog>> CODEC = WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, LOG, () -> SaveBackups.unreadable(NAME)), "Players", Map.<UUID, MarchLog>of()).codec();
        public static final Kind<Map<UUID, MarchLog>, Data> KIND = WorldStore.kind(NAME, SaveFormats.MARCH_EVENTS, CODEC, Map::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Map<UUID, MarchLog> all) {
            super(KIND, all);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    public static MarchLog log(MinecraftServer server, UUID player) {
        return Data.get(server).get().getOrDefault(player, MarchLog.NONE);
    }

    private static void put(MinecraftServer server, UUID player, MarchLog l) {
        Data.get(server).update(all -> {
            Map<UUID, MarchLog> next = new HashMap<>(all);
            next.put(player, l);
            return Map.copyOf(next);
        });
    }

    static void register() {
        WorldClock.every(LOOK, server -> {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) look(p, false);
        });
    }

    /** A player's party beat somebody. */
    static void won(ServerPlayer p) {
        WON.get().put(p.getUUID(), p.server.overworld().getGameTime());
    }

    // ---- what comes up ----------------------------------------------------------------------------------------------

    /** Whether something comes up in a player's party now; {@code surely} leaves nothing to luck. */
    private static void look(ServerPlayer p, boolean surely) {
        MinecraftServer server = p.server;
        MarchLog log = log(server, p.getUUID());
        Party x = Armies.of(p).orElse(null);
        if (x == null) {
            if (log.asks().isPresent()) put(server, p.getUUID(), log.answered()); // whoever asked is home
            return;
        }
        long day = Garrisons.day(server, x.town());
        if (log.asks().isPresent()) {
            if (log.late(day)) settled(p, x, log);
            return;
        }
        if (!out(p, x)) return;
        Optional<RivalCity> city = near(p, x);
        Facts f = facts(p, x, city);
        List<MarchEvent> all = MarchEvent.of(f, log, day);
        RandomSource luck = p.getRandom();
        if (all.isEmpty() || !surely && !all.getFirst().afterBattle && luck.nextInt(ONE_IN) != 0) return;
        ask(p, x, all.get(luck.nextInt(all.size())), city);
    }

    /** Whether a party is on the road with its leader, who has a moment for it. */
    private static boolean out(ServerPlayer p, Party x) {
        Town t = TownSavedData.get(p.server).get(x.town()).orElse(null);
        return t != null && x.state() != Party.State.HOME && !Meetings.busy(p.getUUID()) && !Captains.athome(x, t)
                && Armies.bearer(x.id()).filter(b -> b.level() == p.level() && b.distanceTo(p) <= BY).isPresent();
    }

    private static void ask(ServerPlayer p, Party x, MarchEvent e, Optional<RivalCity> city) {
        long day = Garrisons.day(p.server, x.town());
        put(p.server, p.getUUID(), log(p.server, p.getUUID()).asked(e, day, p.getRandom().nextInt(MarchEvent.MORE),
                e == MarchEvent.DEBT || e == MarchEvent.REFUGEES ? city.map(RivalCity::id) : Optional.empty()));
        if (e.afterBattle) WON.get().remove(p.getUUID());
        Notify.news(p, Notify.Tone.NEWS, "civ.march.asks", Notify.text("civ.march." + e.id() + ".title"));
    }

    /** The nearest city that a party has to do with: in reach, and not at war with its town. */
    private static Optional<RivalCity> near(ServerPlayer p, Party x) {
        Town t = TownSavedData.get(p.server).get(x.town()).orElse(null);
        RivalCityData data = RivalCityData.get(p.server);
        return t == null ? Optional.empty() : data.all().stream().filter(c -> c.dim().equals(x.dim()) && data.onMap(c) && x.from(c.x(), c.z()) <= REACH)
                .min(Comparator.comparingDouble(c -> x.from(c.x(), c.z()))).filter(c -> TownSides.war(p.server, c, t).isEmpty());
    }

    private static Facts facts(ServerPlayer p, Party x, Optional<RivalCity> city) {
        long day = Garrisons.day(p.server, x.town()), now = p.server.overworld().getGameTime();
        Roster r = x.roster();
        return new Facts(r.size(), r.size() - r.fit(day), r.stacks().size(), r.stacks().stream().anyMatch(s -> s.rank().tier() > dev.primordia.core.civ.war.Squad.Rank.GUARD.tier()),
                RosterRules.morale(Armies.morale(p.server, x)), 100 * x.food() / Math.max(1, Armies.eats(p.server, x)), p.serverLevel().isNight(),
                city.map(c -> RealmWars.atWar(p.server, c.id()) ? Near.WAR : Near.PEACE).orElse(Near.NONE), now - WON.get().getOrDefault(p.getUUID(), -2L * FRESH) <= FRESH);
    }

    // ---- the talk ---------------------------------------------------------------------------------------------------

    /** A player turns to one of their troops, who says what there is to ask. False if there is nothing. */
    static boolean open(ServerPlayer p, Party x, Entity speaker) {
        MarchLog log = log(p.server, p.getUUID());
        MarchEvent e = log.asks().orElse(null);
        if (e == null || Meetings.busy(p.getUUID())) return false;
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        for (int i = 0; i < e.answers.size(); i++) {
            Answer a = e.answers.get(i);
            Optional<String> no = stops(p, x, a);
            acts.add(new CityTalkPayload.Action(ACT + e.id() + ":" + i + CityTalkPayload.CLOSES, Notify.text("civ.march." + e.id() + "." + a.id()).getString(),
                    no.map(k -> Notify.text("civ.march.short." + k).getString() + " ").orElse("") + does(x, a, city(p, log)), no.isEmpty()));
        }
        int days = Armies.days(p.server, x, x.food());
        Net.send(p, new CityTalkPayload(speaker.getId(), "", Notify.text("civ.march." + e.id() + ".title"), Notify.text("civ.march." + e.id() + ".said", city(p, log)),
                List.of(Notify.text("civ.march.have", Money.number(Money.balance(p)), days), Notify.text("civ.march.waits")), acts));
        return true;
    }

    private static String city(ServerPlayer p, MarchLog log) {
        return log.city().flatMap(id -> RivalCityData.get(p.server).get(id)).map(RivalCity::name).orElse("");
    }

    /** What keeps a player from an answer: money or food. */
    private static Optional<String> stops(ServerPlayer p, Party x, Answer a) {
        if (Money.balance(p) < -money(x, a.sure(What.MONEY))) return Optional.of("money");
        return x.food() < -food(x, a.sure(What.FOOD)) ? Optional.of("food") : Optional.empty();
    }

    /** What so many hundredths of a day's pay of a party come to. */
    private static int money(Party x, int n) {
        double all = x.roster().stacks().stream().mapToDouble(SquadRules::wage).sum();
        return n == 0 ? 0 : Integer.signum(n) * Math.max(1, CivTuning.money(all * Math.abs(n) / 100));
    }

    /** What so many hundredths of what they all eat a day come to, the free guard too. */
    private static int food(Party x, int n) {
        return Integer.signum(n) * Math.ceilDiv(RosterRules.eats(x.mouths()) * Math.abs(n), 100);
    }

    /** What an answer does, in words. */
    private static String does(Party x, Answer a, String city) {
        List<String> out = new ArrayList<>();
        a.sure().forEach(e -> out.add(line(x, e, city)));
        a.deed().ifPresent(d -> out.add(Notify.text("civ.march.does." + (d.by > 0 ? "liked" : "minded")).getString()));
        if (!a.luck().isEmpty()) out.add(Notify.text("civ.march.does.maybe", a.chance(), String.join(" ", a.luck().stream().map(e -> line(x, e, city)).toList())).getString());
        return out.isEmpty() ? Notify.text("civ.march.does.nothing").getString() : String.join(" ", out);
    }

    private static String line(Party x, Effect e, String city) {
        int n = switch (e.what()) {
            case MONEY -> money(x, e.n());
            case FOOD -> food(x, e.n());
            case HURT -> MarchEvent.share(e.n(), x.roster().size());
            default -> e.n();
        };
        String key = "civ.march.does." + e.what().name().toLowerCase(java.util.Locale.ROOT) + (n < 0 ? ".less" : "");
        return Notify.text(key, e.what() == What.MONEY ? Money.number(Math.abs(n)) : Math.abs(n), city).getString();
    }

    /** An answer. False when it is another talk. */
    public static boolean act(ServerPlayer p, int entity, String action) {
        if (!action.startsWith(ACT)) return false;
        Party x = Armies.of(p).orElse(null);
        MarchLog log = log(p.server, p.getUUID());
        MarchEvent e = log.asks().orElse(null);
        Entity who = p.serverLevel().getEntity(entity);
        String head = e == null ? "" : ACT + e.id() + ":";
        if (x == null || e == null || Meetings.busy(p.getUUID()) || !action.startsWith(head) || !(who instanceof CreatureEntity c) || c.distanceTo(p) > HEARS
                || Armies.walksFor(c).filter(x.id()::equals).isEmpty()) return true;
        for (int i = 0; i < e.answers.size(); i++) if (action.equals(head + i + CityTalkPayload.CLOSES)) {
            Answer a = e.answers.get(i);
            if (stops(p, x, a).isEmpty()) does(p, x, log, a, false, p.getRandom().nextInt(100) < a.chance());
            return true;
        }
        return true;
    }

    /** They had no answer, and did as they thought best. */
    private static void settled(ServerPlayer p, Party x, MarchLog log) {
        Answer a = log.asks().orElseThrow().settled();
        does(p, x, log, a, true, p.getRandom().nextInt(100) < a.chance());
    }

    /** An answer does what it does. {@code alone}: the troops settled it by themselves. */
    private static void does(ServerPlayer p, Party x, MarchLog log, Answer a, boolean alone, boolean luck) {
        MinecraftServer server = p.server;
        MarchEvent e = log.asks().orElseThrow();
        String city = city(p, log);
        put(server, p.getUUID(), log.answered());
        List<Effect> all = new ArrayList<>(a.sure());
        if (luck) all.addAll(a.luck());
        List<String> told = all.stream().map(f -> line(x, f, city)).toList();
        for (Effect f : all) apply(p, x, log, f);
        a.deed().ifPresent(d -> TownNames.did(server, x.town(), d));
        String after = "civ.march." + e.id() + "." + a.id() + ".after" + (a.luck().isEmpty() ? "" : luck ? ".luck" : ".plain");
        Component said = Notify.text(alone && e == MarchEvent.DEBT ? "civ.march.debt.ignored" : after, city);
        if (!told.isEmpty()) said = Component.empty().append(said).append(" " + String.join(" ", told));
        Notify.event(p, "town", alone ? Notify.text("civ.march.settled", said) : said);
    }

    private static void apply(ServerPlayer p, Party x, MarchLog log, Effect e) {
        MinecraftServer server = p.server;
        long day = Garrisons.day(server, x.town());
        int from = p.getRandom().nextInt(64), n = e.n();
        switch (e.what()) {
            case MORALE -> Armies.change(server, x, o -> o.withSpirit(RosterRules.spirit(o.spirit(), n)));
            case MONEY -> {
                int m = money(x, n);
                if (m > 0) Money.earn(p, m, MoneyRules.MARCH);
                else Money.pay(p, -m, MoneyRules.MARCH);
            }
            case FOOD -> Armies.feed(server, x.id(), food(x, n));
            case HURT -> Armies.change(server, x, o -> o.with(MarchEvent.hurt(o.roster(), day, MarchEvent.share(n, o.roster().size()), from)));
            case MEND -> Armies.change(server, x, o -> o.with(RosterRules.mended(o.roster(), day, MarchEvent.share(n, o.roster().size() - o.roster().fit(day)), new java.util.Random(from))));
            case BEST_GOES, ONE_GOES -> Armies.change(server, x, o -> o.with(MarchEvent.goes(o.roster(), day, e.what() == What.BEST_GOES)));
            case DRILL -> Armies.change(server, x, o -> o.with(MarchEvent.drilled(o.roster(), day, n)));
            case STANDING -> log.city().filter(id -> RivalCityData.get(server).get(id).isPresent()).ifPresent(id -> RivalCities.addRelation(server, id, x.town(), n, "your troops on the road"));
        }
    }

    // ---- for test menus and tests -----------------------------------------------------------------------------------

    /** Something comes up now, whatever the day and wherever they are: the one named, or any there is cause for. */
    public static boolean forTestsAsk(ServerPlayer p, Optional<MarchEvent> which) {
        Party x = Armies.of(p).orElse(null);
        if (x == null) return false;
        Optional<RivalCity> city = near(p, x);
        MarchLog fresh = new MarchLog(0, Map.of(), Optional.empty(), 0, Optional.empty());
        List<MarchEvent> all = which.map(List::of).orElseGet(() -> MarchEvent.of(facts(p, x, city), fresh, 0));
        if (all.isEmpty()) return false;
        put(p.server, p.getUUID(), fresh);
        ask(p, x, all.get(p.getRandom().nextInt(all.size())), city);
        return true;
    }

    public static void forTestsLook(ServerPlayer p) {
        look(p, true);
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        Map<UUID, MarchLog> all = Data.get(server).get();
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, all).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(all::equals).isPresent();
    }
}
