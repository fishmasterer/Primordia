package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownIncome;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.FiefRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.HeroPickPayload;
import dev.primordia.neoforge.network.HeroPickPayload.Row;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * A city or castle that a town holds, given by its leader to one of its members (docs/castles.md, "Giving a place to a member"; numbers in
 * {@link FiefRules}). The town holds it as before; the member has a share of what it pays. A grant ends by itself when the town loses the
 * place or the member leaves.
 */
public final class Fiefs {
    private Fiefs() {}

    /** @param day the world's day it was given */
    public record Fief(UUID place, UUID town, UUID member, long day) {}

    public static final class Data extends WorldStore<List<Fief>> {
        public static final String NAME = "primordia_fiefs";
        private static final Codec<Fief> FIEF = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Place").forGetter(Fief::place),
                WorldCodecs.UUID.fieldOf("Town").forGetter(Fief::town),
                WorldCodecs.UUID.fieldOf("Member").forGetter(Fief::member),
                WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(Fief::day)
        ).apply(i, Fief::new));
        static final Codec<List<Fief>> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(FIEF, () -> SaveBackups.unreadable(NAME)), "Fiefs", List.<Fief>of()).forGetter(l -> l)
        ).apply(i, List::copyOf));
        public static final Kind<List<Fief>, Data> KIND = WorldStore.kind(NAME, SaveFormats.FIEFS, CODEC, List::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(List<Fief> l) {
            super(KIND, l);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    // ---- asking -----------------------------------------------------------------------------------------------------

    /** Who a place that a town holds was given to, while both still belong to it. */
    public static Optional<Fief> of(MinecraftServer server, Town t, UUID place) {
        for (Fief f : Data.get(server).get())
            if (f.place().equals(place)) return Optional.of(f).filter(x -> x.town().equals(t.id()) && holds(server, t, place) && RivalCities.members(server, t).contains(x.member()));
        return Optional.empty();
    }

    /** The name of who it was given to, or "". */
    static String holder(MinecraftServer server, Town t, UUID place) {
        return of(server, t, place).map(f -> Roles.name(server, f.member())).orElse("");
    }

    private static boolean holds(MinecraftServer server, Town t, UUID place) {
        return RivalCityData.get(server).existing(place, t.id()).filter(CityStanding::holds).isPresent();
    }

    /** What is left for the town's fund of what a place pays, once its member has their share. */
    static int left(MinecraftServer server, Town t, UUID place, int pays) {
        return of(server, t, place).isPresent() ? pays - FiefRules.share(pays) : pays;
    }

    /** A dawn: the member who holds a place gets their share, under the town's {@code mood} as its own income is. What is left for the fund. */
    static int dawn(MinecraftServer server, Town t, UUID place, int pays, double mood) {
        Optional<Fief> f = of(server, t, place);
        if (f.isEmpty()) return pays;
        int share = FiefRules.share(pays), paid = TownIncome.paid(share, mood);
        if (paid > 0) Money.earn(server, f.get().member(), paid, MoneyRules.HELD_CITIES);
        return pays - share;
    }

    /** Forgets what was given by a town that lost it, or to somebody who left. */
    static void tidy(MinecraftServer server) {
        dev.primordia.neoforge.civ.TownSavedData towns = dev.primordia.neoforge.civ.TownSavedData.get(server);
        Data.get(server).update(l -> {
            List<Fief> on = l.stream().filter(f -> towns.get(f.town()).flatMap(t -> of(server, t, f.place())).isPresent()).toList();
            return on.size() == l.size() ? l : on;
        });
    }

    // ---- giving -----------------------------------------------------------------------------------------------------

    /** What a row of the list asks for: this and the place's id. The row's hero is the member, or {@link #NOBODY}. */
    public static final String PICK = "fief:";
    private static final UUID NOBODY = new UUID(0, 0);

    /** Shows a town's leader whom they could give a place to. */
    public static void show(ServerPlayer p, UUID place) {
        MinecraftServer server = p.server;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        RivalCity c = RivalCityData.get(server).get(place).orElse(null);
        if (t == null || c == null || !holds(server, t, place) || !Roles.check(p, t, TownRoles.Act.LEAD)) return;
        Optional<Fief> now = of(server, t, place);
        int kept = now.map(f -> FiefRules.left(f.day(), WorldClock.day(server))).orElse(0);
        List<Row> rows = new ArrayList<>();
        List<HeroPickPayload.Who> who = new ArrayList<>();
        String asks = PICK + place;
        if (now.isPresent()) rows.add(new Row(NOBODY, asks, "back", Notify.text("civ.fiefs.back"), Component.empty(), kept > 0 ? Notify.text("civ.fiefs.kept", kept) : Notify.text("civ.fiefs.back.more"), kept == 0, false));
        int share = FiefRules.share(RivalCityData.get(server).existing(place, t.id()).map(s -> RivalCities.pays(server, c, t, s, dev.primordia.neoforge.civ.TownSavedData.get(server).onlineDays(t.id()))).orElse(0));
        for (UUID m : RivalCities.members(server, t)) {
            if (m.equals(t.leader())) continue;
            boolean has = now.filter(f -> f.member().equals(m)).isPresent();
            String name = Roles.name(server, m);
            Component gets = Notify.text("civ.fiefs.would", Money.text(share)), more = has ? Notify.text("civ.fiefs.has") : kept > 0 ? Notify.text("civ.fiefs.kept", kept) : gets;
            rows.add(new Row(m, asks, "fief", Component.literal(name), has ? more : gets, more, !has && kept == 0, has));
            ServerPlayer on = server.getPlayerList().getPlayer(m);
            who.add(new HeroPickPayload.Who(m, name, on == null ? Optional.empty() : dev.primordia.neoforge.form.Forms.get(on).genome(), false));
        }
        if (rows.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.fiefs.alone");
            return;
        }
        Net.send(p, new HeroPickPayload(false, Notify.text("civ.fiefs.title", c.name()), Notify.text("civ.fiefs.how"), rows, who, dev.primordia.neoforge.civ.war.HeldCities.before(server, t, place),
                dev.primordia.neoforge.civ.war.Garrisons.colour(server, t)));
    }

    /** A leader gives a place to a member, or takes it back into the town's own hands. */
    public static boolean give(ServerPlayer p, UUID member, String asked) {
        MinecraftServer server = p.server;
        UUID place;
        try {
            place = UUID.fromString(asked.substring(PICK.length()));
        } catch (IllegalArgumentException e) {
            return false;
        }
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        RivalCity c = RivalCityData.get(server).get(place).orElse(null);
        if (t == null || c == null || !holds(server, t, place) || !Roles.check(p, t, TownRoles.Act.LEAD)) return false;
        boolean back = member.equals(NOBODY);
        long today = WorldClock.day(server);
        Optional<Fief> now = of(server, t, place);
        if (back ? now.isEmpty() : member.equals(t.leader()) || !RivalCities.members(server, t).contains(member) || now.filter(f -> f.member().equals(member)).isPresent()) return false;
        int kept = now.map(f -> FiefRules.left(f.day(), today)).orElse(0);
        if (kept > 0) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.fiefs.kept", kept);
            return false;
        }
        Data.get(server).update(l -> {
            Stream<Fief> rest = l.stream().filter(f -> !f.place().equals(place));
            return (back ? rest : Stream.concat(rest, Stream.of(new Fief(place, t.id(), member, today)))).toList();
        });
        if (back) Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.fiefs.taken_back", c.name(), t.name());
        else Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.fiefs.given", Roles.name(server, member), c.name());
        return true;
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    /** What is left for the fund at a dawn when a place pays so much, everybody content. */
    public static int forTestsDawn(MinecraftServer server, Town t, UUID place, int pays) {
        return dawn(server, t, place, pays, 1);
    }

    /** As if everything had been given so many days sooner. */
    public static void forTestsLater(MinecraftServer server, UUID place, int days) {
        Data.get(server).update(l -> l.stream().map(f -> f.place().equals(place) ? new Fief(f.place(), f.town(), f.member(), f.day() - days) : f).toList());
    }

    public static void forTestsTidy(MinecraftServer server) {
        tidy(server);
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        List<Fief> l = Data.get(server).get();
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, l).result().flatMap(n -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, n).result()).filter(l::equals).isPresent();
    }
}
