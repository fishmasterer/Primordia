package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.OathRules;
import dev.primordia.core.civ.rival.OathRules.Oath;
import dev.primordia.core.civ.rival.OathRules.Sworn;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.Wars;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.Diplomacy;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Towns of players in the service of a ruler ({@code docs/serving-a-ruler.md}, rules in {@link OathRules}), kept in
 * {@code primordia_oaths}. The town's leader swears at the ruler's chief or to the ruler on the road. From then the town is at war with
 * whomever its ruler is and with nobody else, is paid at dawn, and decides neither war nor peace for itself until it leaves.
 * Needs the server's {@code townWars}: with that off nobody is offered an oath, and those sworn sleep.
 */
public final class Oaths {
    private Oaths() {}

    public static final class Data extends WorldStore<Sworn> {
        public static final String NAME = "primordia_oaths";
        private static final Codec<Oath> OATH = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Town").forGetter(Oath::town),
                WorldCodecs.UUID.fieldOf("Ruler").forGetter(Oath::ruler),
                WorldCodecs.field(Codec.LONG, "Since", 0L).forGetter(Oath::since),
                WorldCodecs.field(Codec.LONG, "PayDay", -1L).forGetter(Oath::payDay),
                WorldCodecs.field(Codec.INT, "Heads", 0).forGetter(Oath::heads)
        ).apply(i, Oath::new));
        private static final Codec<OathRules.Left> LEFT = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Town").forGetter(OathRules.Left::town),
                WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(OathRules.Left::day)
        ).apply(i, OathRules.Left::new));
        static final Codec<Sworn> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(OATH, () -> SaveBackups.unreadable(NAME)), "Oaths", List.<Oath>of()).forGetter(Sworn::oaths),
                WorldCodecs.field(WorldCodecs.list(LEFT, () -> SaveBackups.unreadable(NAME)), "Left", List.<OathRules.Left>of()).forGetter(Sworn::left)
        ).apply(i, Sworn::new));
        public static final Kind<Sworn, Data> KIND = WorldStore.kind(NAME, SaveFormats.OATHS, CODEC, () -> Sworn.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Sworn sworn) {
            super(KIND, sworn);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    private static final ServerScoped<boolean[]> FOLLOWING = ServerScoped.of(() -> new boolean[1]); // memory-only: whether wars are being brought in line right now, so that a war begun for an oath does not ask again

    public static boolean enabled() {
        return TownSides.enabled();
    }

    // ---- asking -----------------------------------------------------------------------------------------------------

    /** The oath of a town, or of the side it belongs to. Empty while oaths sleep. */
    public static Optional<Oath> of(MinecraftServer server, UUID town) {
        if (!enabled()) return Optional.empty();
        Sworn s = Data.get(server).get();
        return s.oaths().isEmpty() ? Optional.empty() : s.of(TownSides.id(server, town));
    }

    /** Whether a town serves the side of this city. */
    public static boolean serves(MinecraftServer server, UUID town, UUID city) {
        return of(server, town).filter(o -> o.ruler().equals(RealmWars.side(server, city))).isPresent();
    }

    /** Whether the side that goes by this id is one of players in somebody's service. */
    static boolean sworn(MinecraftServer server, UUID side) {
        return enabled() && Data.get(server).get().of(side).isPresent();
    }

    /** The city a side is ruled from. */
    private static Optional<RivalCity> seat(MinecraftServer server, UUID side) {
        return RealmWars.sides(server).getOrDefault(side, List.of()).stream().filter(c -> Civilizations.isSeat(server, c.id())).findFirst();
    }

    /** The name of the ruler's side a town serves. */
    public static Optional<String> ruler(MinecraftServer server, UUID town) {
        return of(server, town).map(o -> RealmWars.name(server, o.ruler()));
    }

    /** What a town in service would be paid at the next dawn. */
    public static int pay(MinecraftServer server, Town t) {
        return OathRules.pay(Payroll.tomorrow(server, t));
    }

    // ---- swearing and leaving ---------------------------------------------------------------------------------------

    /** Whether a city's chief or ruler has anything to say about an oath to this town: it rules a side of its own that acts for itself. */
    public static boolean offers(MinecraftServer server, RivalCity c, Town t) {
        return enabled() && c.placed() && RivalActs.free(server, c.id()) && Civilizations.isSeat(server, c.id()) && !TownSides.is(server, RealmWars.side(server, c.id()));
    }

    /** Why this player's town can't swear to the ruler of a city now, or empty. */
    public static Optional<Component> swearRefusal(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        if (!t.leader().equals(p.getUUID())) return Optional.of(Notify.text("civ.town_war.leader", t.name()));
        UUID us = TownSides.id(server, t.id()), them = RealmWars.side(server, c.id());
        long day = WorldClock.day(server);
        boolean atWar = !RealmWars.state(server).of(us).isEmpty() || TownWars.wars(server).stream().anyMatch(w -> w.attacker().equals(t.id()) || w.defender().equals(t.id()));
        if (RealmWars.state(server).truce(us, them, day)) return Optional.of(Notify.text("civ.town_war.truce", RealmWars.name(server, them)));
        Sworn s = Data.get(server).get();
        return OathRules.refusal(offers(server, c, t), s.of(us).isPresent(), atWar, !Diplomacy.allies(server, t.id()).isEmpty(), s.wait(us, day), RivalCities.relation(server, c, t))
                .map(no -> Notify.text("civ.oath.no." + no.name().toLowerCase(Locale.ROOT), RealmWars.name(server, them), s.wait(us, day), OathRules.STANDING));
    }

    /** The town's leader swears to the ruler of a city. The town joins his wars at once. */
    public static boolean swear(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        if (!offers(server, c, t) || swearRefusal(p, c, t).isPresent()) return false;
        UUID us = TownSides.id(server, t.id()), them = RealmWars.side(server, c.id());
        long day = WorldClock.day(server);
        Data.get(server).update(s -> s.with(new Oath(us, them, day, day, 0)));
        RivalActs.tell(server, t, Notify.text("civ.oath.sworn", t.name(), RealmWars.name(server, them), Money.number(pay(server, t))).withStyle(ChatFormatting.GOLD));
        follow(server);
        return true;
    }

    /** Why the leader can't take the town out of its ruler's service now, or empty. */
    public static Optional<Component> leaveRefusal(ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        if (!t.leader().equals(p.getUUID())) return Optional.of(Notify.text("civ.town_war.leader", t.name()));
        // Nobody slips out from under a siege by breaking their word: the peace that follows would lift it.
        boolean besieged = TownSides.of(server, TownSides.id(server, t.id())).map(s -> s.held().stream().anyMatch(c -> LordSieges.on(server, c.id()).isPresent())).orElse(false);
        return besieged ? Optional.of(Notify.text("civ.oath.besieged")) : Optional.empty();
    }

    /**
     * The leader breaks the oath. The ruler thinks less of the town, there is a truce between them, the town is at peace with his
     * enemies, and nobody takes its oath for a while.
     */
    public static boolean leave(ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        Oath o = of(server, t.id()).orElse(null);
        if (o == null || leaveRefusal(p, t).isPresent()) return false;
        long day = WorldClock.day(server);
        Data.get(server).update(s -> s.without(o.town(), day));
        for (Wars.War w : RealmWars.state(server).of(o.town())) if (!TownSides.is(server, w.other(o.town()))) RealmWars.peace(server, w.a(), w.b());
        RealmWars.truce(server, o.town(), o.ruler(), day + OathRules.TRUCE);
        seat(server, o.ruler()).ifPresent(c -> RivalCities.addRelation(server, c.id(), t.id(), -OathRules.BROKEN, "you broke your oath to it"));
        RivalActs.tell(server, t, Notify.text("civ.oath.left", t.name(), RealmWars.name(server, o.ruler()), OathRules.TRUCE, OathRules.WAIT).withStyle(ChatFormatting.RED));
        return true;
    }

    // ---- his wars are the town's ------------------------------------------------------------------------------------

    /** Brings the wars of every town in service in line with its ruler's. Called whenever a war begins or ends, and at dawn. */
    static void follow(MinecraftServer server) {
        if (!enabled() || FOLLOWING.get()[0]) return;
        Sworn sworn = Data.get(server).get();
        if (sworn.oaths().isEmpty()) return;
        FOLLOWING.get()[0] = true;
        try {
            long day = WorldClock.day(server);
            for (Oath o : sworn.oaths()) {
                Town t = TownSides.of(server, o.town()).map(s -> s.towns().get(0)).orElse(null);
                if (t == null) continue;
                OathRules.Follow f = OathRules.follow(RealmWars.state(server), o, x -> TownSides.is(server, x), day);
                for (Wars.War w : f.join()) {
                    UUID foe = w.other(o.town());
                    RealmWars.endTruce(server, o.town(), foe); // his war comes before a truce of the town's own
                    if (RealmWars.begin(server, w.a(), w.b(), w.began()))
                        RivalActs.tell(server, t, Notify.text("civ.oath.war", RealmWars.name(server, o.ruler()), RealmWars.name(server, foe), t.name()).withStyle(ChatFormatting.RED));
                }
                for (UUID foe : f.leave()) {
                    RealmWars.peace(server, o.town(), foe);
                    RivalActs.tell(server, t, Notify.text("civ.oath.peace", RealmWars.name(server, o.ruler()), RealmWars.name(server, foe), t.name()).withStyle(ChatFormatting.GREEN));
                }
            }
        } finally {
            FOLLOWING.get()[0] = false;
        }
    }

    /** A dawn: an oath to a side that is no more is over, with no loss to anybody; the others are paid, if somebody of the town is there. */
    static void newDay(MinecraftServer server) {
        if (!enabled()) return;
        Sworn sworn = Data.get(server).get();
        long day = WorldClock.day(server);
        if (!sworn.left().isEmpty()) Data.get(server).update(s -> s.tidy(day).equals(s) ? s : s.tidy(day));
        if (sworn.oaths().isEmpty()) return;
        var sides = RealmWars.sides(server);
        for (Oath o : sworn.oaths()) {
            TownSides.Side side = TownSides.of(server, o.town()).orElse(null);
            if (side == null) {
                Data.get(server).update(s -> s.without(o.town(), -1));
                continue;
            }
            Town t = side.towns().get(0);
            if (!sides.containsKey(o.ruler())) {
                Data.get(server).update(s -> s.without(o.town(), -1));
                RivalActs.tell(server, t, Notify.text("civ.oath.ended", t.name()).withStyle(ChatFormatting.YELLOW));
                continue;
            }
            int pay = pay(server, t);
            if (pay > 0 && day > o.since() && TownSides.on(server, side)) {
                Money.earnFund(server, t.id(), pay, MoneyRules.SERVICE);
                RivalActs.tell(server, t, Notify.text("civ.oath.pay", RealmWars.name(server, o.ruler()), Money.number(pay)).withStyle(ChatFormatting.GOLD));
            }
        }
        follow(server);
    }

    /** So many of one side fell to another. A town in service is paid for those of its ruler's enemies, up to a sum a day. */
    static void fell(MinecraftServer server, UUID loser, UUID winner, int fell) {
        if (fell <= 0 || !sworn(server, winner)) return;
        Oath o = Data.get(server).get().of(winner).orElseThrow();
        if (RealmWars.state(server).war(o.ruler(), loser).isEmpty()) return;
        long day = WorldClock.day(server);
        int pay = OathRules.heads(fell, o.payDay() == day ? o.heads() : 0);
        if (pay <= 0) return;
        Data.get(server).update(s -> s.with(o.paid(day, pay)));
        Money.earnFund(server, o.town(), pay, MoneyRules.SERVICE);
    }

    /** A side goes by another id from now on. */
    static void renamed(MinecraftServer server, UUID was, UUID now) {
        Data.get(server).update(s -> s.renamed(was, now).equals(s) ? s : s.renamed(was, now));
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    public static void forTestsForget(MinecraftServer server, UUID town) {
        Data.get(server).update(s -> new Sworn(s.oaths().stream().filter(o -> !o.town().equals(town)).toList(), s.left().stream().filter(l -> !l.town().equals(town)).toList()));
    }

    public static void forTestsDawn(MinecraftServer server) {
        newDay(server);
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        Sworn s = Data.get(server).get();
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, s).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(s::equals).isPresent();
    }
}
