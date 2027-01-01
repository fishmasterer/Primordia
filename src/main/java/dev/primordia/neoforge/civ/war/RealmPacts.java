package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.rival.Pacts;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.Wars;
import dev.primordia.neoforge.civ.rival.RealmBench;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Who is whose ally among rival civilizations ({@link Pacts}, docs/alliances.md), kept in {@code primordia_realm_pacts}. {@link RealmWars} asks
 * here before it weighs a war, tells of every attack, and ends an ally's war with the peace of the one they came for.
 */
public final class RealmPacts {
    private RealmPacts() {}

    public static final class Data extends WorldStore<Pacts.State> {
        public static final String NAME = "primordia_realm_pacts";
        private static final Codec<Pacts.Alliance> ALLIANCE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("A").forGetter(Pacts.Alliance::a),
                WorldCodecs.UUID.fieldOf("B").forGetter(Pacts.Alliance::b),
                Codec.LONG.fieldOf("Until").forGetter(Pacts.Alliance::until)
        ).apply(i, Pacts.Alliance::new));
        private static final Codec<Pacts.Call> CALL = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("By").forGetter(Pacts.Call::by),
                WorldCodecs.UUID.fieldOf("Ally").forGetter(Pacts.Call::ally),
                WorldCodecs.UUID.fieldOf("On").forGetter(Pacts.Call::on)
        ).apply(i, Pacts.Call::new));
        static final Codec<Pacts.State> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(ALLIANCE, () -> SaveBackups.unreadable(NAME)), "Alliances", List.<Pacts.Alliance>of()).forGetter(Pacts.State::alliances),
                WorldCodecs.field(WorldCodecs.list(CALL, () -> SaveBackups.unreadable(NAME)), "Calls", List.<Pacts.Call>of()).forGetter(Pacts.State::calls)
        ).apply(i, Pacts.State::new));
        public static final Kind<Pacts.State, Data> KIND = WorldStore.kind(NAME, SaveFormats.REALM_PACTS, CODEC, () -> Pacts.State.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Pacts.State s) {
            super(KIND, s);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    public static Pacts.State state(MinecraftServer server) {
        return RealmWars.enabled() ? Data.get(server).get() : Pacts.State.NONE;
    }

    static void update(MinecraftServer server, java.util.function.UnaryOperator<Pacts.State> f) {
        Data.get(server).update(s -> {
            Pacts.State n = f.apply(s);
            return n.equals(s) ? s : n;
        });
    }

    /** The ally of a city's side. */
    public static Optional<UUID> ally(MinecraftServer server, UUID city) {
        return state(server).ally(RealmWars.side(server, city));
    }

    /** The sides of two cities stand together from now on, for as long as any alliance. False if they can't: one has an ally, they are at war, or realm wars are off. */
    public static boolean stand(MinecraftServer server, UUID city, UUID other) {
        UUID a = RealmWars.side(server, city), b = RealmWars.side(server, other);
        if (!RealmWars.enabled() || a.equals(b) || state(server).ally(a).isPresent() || state(server).ally(b).isPresent() || RealmWars.atWar(server, city, other)) return false;
        update(server, s -> s.with(new Pacts.Alliance(a, b, dev.primordia.neoforge.clock.WorldClock.day(server) + Pacts.LASTS)));
        return true;
    }

    /** What declaring war on a city's side brings with it, said to whoever is about to: their ally may come. */
    public static Optional<Component> warns(MinecraftServer server, UUID city) {
        return ally(server, city).map(a -> Notify.text("civ.alliance.warns", RealmWars.name(server, a)));
    }

    // ---- the dawn ---------------------------------------------------------------------------------------------------

    /** The wars allies fight for a side that has none any more, however it ended, are over. */
    static void settle(MinecraftServer server, Set<UUID> cities) {
        Wars.State wars = RealmWars.state(server);
        boolean shared = dev.primordia.neoforge.util.SharedTestWorld.is(server);
        for (Pacts.Call c : state(server).idle((x, y) -> wars.war(x, y).isPresent() && (shared || cities.contains(x)))) {
            update(server, s -> new Pacts.State(s.alliances(), s.calls().stream().filter(o -> !o.equals(c)).toList()));
            if (wars.war(c.by(), c.on()).isPresent()) RealmWars.peace(server, c.by(), c.on());
        }
    }

    /** A dawn, before the wars of the day are weighed: {@code sides} are the rival sides, and those of players for them to fear. */
    static void dawn(MinecraftServer server, Map<UUID, List<RivalCity>> cities, List<Pacts.Side> sides, Pacts.World w, long day, java.util.function.DoubleSupplier luck) {
        Pacts.State was = state(server);
        if (!dev.primordia.neoforge.util.SharedTestWorld.is(server)) {
            Set<UUID> all = new HashSet<>(cities.keySet());
            was = was.only(all);
        }
        Pacts.Dawn d = Pacts.dawn(was, sides, w, day, luck);
        update(server, s -> d.state());
        for (Pacts.Event e : d.events()) {
            told(server, cities, List.of(e.a(), e.b()), Notify.text(e.made() ? "civ.alliance.made" : "civ.alliance.over", RealmWars.name(server, e.a()), RealmWars.name(server, e.b())).withStyle(ChatFormatting.GRAY));
            if (!e.made()) continue;
            RealmBench.note("alliances made", 1);
            Set<UUID> feared = new HashSet<>();
            for (Pacts.Side s : sides) if (s.id().equals(e.a()) || s.id().equals(e.b())) Pacts.feared(s, sides, w::border, w::fear).ifPresent(f -> feared.add(f.by()));
            for (UUID f : feared) TownSides.of(server, f).ifPresent(s -> s.towns().forEach(t ->
                    RivalActs.tell(server, t, Notify.text("civ.alliance.fear", RealmWars.name(server, e.a()), RealmWars.name(server, e.b()), t.name()).withStyle(ChatFormatting.RED))));
        }
    }

    // ---- wars -------------------------------------------------------------------------------------------------------

    /**
     * {@code by} has attacked {@code on}, whose ally is called.
     *
     * @param may   whether that ally may fight the attacker now, as far as the attacker's players are concerned
     * @param first the first day of the ally's war
     */
    static void attacked(MinecraftServer server, UUID by, UUID on, Map<UUID, List<RivalCity>> cities, List<Wars.Realm> realms, java.util.function.Predicate<UUID> may, long first) {
        Pacts.State s = state(server);
        UUID ally = s.ally(on).orElse(null);
        if (ally == null || ally.equals(by)) return;
        Wars.State wars = RealmWars.state(server);
        long day = dev.primordia.neoforge.clock.WorldClock.day(server);
        boolean busy = !wars.of(ally).isEmpty() || wars.truce(ally, by, day) || dev.primordia.neoforge.civ.rival.Conquest.apart(server, ally, by) || !may.test(ally);
        String a = RealmWars.name(server, ally), o = RealmWars.name(server, on), b = RealmWars.name(server, by);
        switch (Pacts.called(strength(realms, on), strength(realms, ally), strength(realms, by), busy)) {
            case EXCUSED -> RealmBench.note("allies excused", 1);
            case AFRAID -> {
                update(server, x -> x.without(ally, on));
                told(server, cities, List.of(ally, on, by), Notify.text("civ.alliance.afraid", a, o, b).withStyle(ChatFormatting.GRAY));
                RealmBench.note("allies afraid", 1);
            }
            case COMES -> {
                if (!RealmWars.begin(server, ally, by, first, Notify.text("civ.alliance.comes", a, b, o))) return;
                update(server, x -> x.with(new Pacts.Call(ally, on, by)));
                RealmBench.note("allies who came", 1);
            }
        }
    }

    private static double strength(List<Wars.Realm> realms, UUID side) {
        return realms.stream().filter(r -> r.id().equals(side)).mapToDouble(Wars.Realm::strength).sum();
    }

    /** Two sides have made peace: whoever fought one of them for the other does so too. */
    static void peace(MinecraftServer server, UUID a, UUID b) {
        List<Pacts.Call> over = state(server).after(a, b);
        update(server, s -> new Pacts.State(s.alliances(), s.calls().stream().filter(c -> !over.contains(c)).toList()));
        for (Pacts.Call c : over) if (RealmWars.state(server).war(c.by(), c.on()).isPresent()) RealmWars.peace(server, c.by(), c.on());
    }

    /** The towns that know a city of any of these sides hear of it, and those of players among them. */
    private static void told(MinecraftServer server, Map<UUID, List<RivalCity>> cities, List<UUID> sides, Component line) {
        Set<UUID> heard = new HashSet<>();
        for (UUID side : sides) {
            TownSides.of(server, side).ifPresent(s -> s.towns().forEach(t -> { if (heard.add(t.id())) RivalActs.tell(server, t, line); }));
            for (RivalCity c : cities.getOrDefault(side, List.of()))
                for (var t : RivalActs.townsKnowing(server, c.id())) if (heard.add(t.id())) RivalActs.tell(server, t, line);
        }
    }

    // ---- for tests and the Test menu --------------------------------------------------------------------------------

    /** The sides of two cities are allies from now. */
    public static boolean forTestsAlly(MinecraftServer server, UUID city, UUID other) {
        UUID a = RealmWars.side(server, city), b = RealmWars.side(server, other);
        if (a.equals(b)) return false;
        update(server, s -> {
            Pacts.State n = s;
            for (UUID x : List.of(a, b)) if (n.ally(x).isPresent()) n = n.without(x, n.ally(x).get());
            return n.with(new Pacts.Alliance(a, b, dev.primordia.neoforge.clock.WorldClock.day(server) + Pacts.LASTS));
        });
        return true;
    }

    public static void forTestsNone(MinecraftServer server) {
        update(server, s -> Pacts.State.NONE);
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        Pacts.State s = state(server);
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, s).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(s::equals).isPresent();
    }
}
