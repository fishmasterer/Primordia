package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.WarPayRules;
import dev.primordia.core.civ.rival.WarPayment;
import dev.primordia.core.civ.rival.Wars;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Money a peace carries ({@code docs/wars.md}, {@code docs/town-wars.md}): the side behind in a war pays the one ahead a fixed sum at
 * each dawn, for {@link WarPayRules#DAYS} dawns. Nothing is minted: rival sides pay out of their cities' market purses and are paid
 * into them, a town pays from its fund and only ever what its leader agreed to. A dawn with nobody of a town's side here doesn't count.
 */
public final class WarPayments {
    private WarPayments() {}

    public static final class Data extends WorldStore<List<WarPayment>> {
        public static final String NAME = "primordia_war_payments";
        private static final Codec<WarPayment> ONE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("From").forGetter(WarPayment::from),
                WorldCodecs.UUID.fieldOf("To").forGetter(WarPayment::to),
                Codec.INT.fieldOf("Daily").forGetter(WarPayment::daily),
                WorldCodecs.field(Codec.INT, "Left", 0).forGetter(WarPayment::left),
                WorldCodecs.field(Codec.INT, "Missed", 0).forGetter(WarPayment::missed)
        ).apply(i, WarPayment::new));
        static final Codec<List<WarPayment>> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(ONE, () -> SaveBackups.unreadable(NAME)), "Payments", List.<WarPayment>of()).forGetter(l -> l)
        ).apply(i, List::copyOf));
        public static final Kind<List<WarPayment>, Data> KIND = WorldStore.kind(NAME, SaveFormats.WAR_PAYMENTS, CODEC, List::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(List<WarPayment> l) {
            super(KIND, l);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    public static List<WarPayment> all(MinecraftServer server) {
        return Data.get(server).get();
    }

    /** What is paid between a town and a rival side, either way. */
    public static Optional<WarPayment> between(MinecraftServer server, UUID town, UUID side) {
        return all(server).stream().filter(p -> p.between(town, side)).findFirst();
    }

    private static Optional<Town> town(MinecraftServer server, UUID id) {
        return TownSavedData.get(server).get(id);
    }

    private static List<RivalCity> cities(MinecraftServer server, UUID side) {
        return RealmWars.sides(server).getOrDefault(side, List.of());
    }

    // ---- what it comes to -------------------------------------------------------------------------------------------

    /** What a rival side takes in a day: what its cities' keepers have to spend each morning. */
    static int income(MinecraftServer server, UUID side) {
        long sum = 0;
        for (RivalCity c : cities(server, side)) sum += Markets.full(c);
        return (int) Math.min(Integer.MAX_VALUE, sum);
    }

    /** What a town takes in a day from its trade and its works, before its mood. Never less than the smallest city's keeper has, so that a town with nothing built doesn't have its peace for nothing. */
    static int income(MinecraftServer server, Town t) {
        TownSavedData data = TownSavedData.get(server);
        int rings = dev.primordia.neoforge.civ.Towns.size(server, t).rings;
        int citizens = dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(t.id()).map(dev.primordia.core.tribe.Tribe::population).orElse(0);
        int made = dev.primordia.core.civ.TownIncome.trade(data.buildings(t.id()), rings)
                + dev.primordia.core.civ.TownIncome.works(data.buildings(t.id()), rings, citizens, dev.primordia.neoforge.civ.TownWards.of(server, t.id()));
        return Math.max(made, dev.primordia.core.civ.CivTuning.money(dev.primordia.core.civ.rival.CityGoods.purse(1)));
    }

    /** What a rival side would pay a day to the side it is at war with, were peace made now. 0 if it is not behind. */
    public static int owes(MinecraftServer server, UUID side, UUID other) {
        return RealmWars.tallies(server, side, other).map(t -> WarPayRules.daily(income(server, side), WarPayRules.share(t[0], t[1]))).orElse(0);
    }

    /** What a town would pay a day to a rival side its side is at war with, were peace made now. 0 if it is not behind. */
    public static int owes(MinecraftServer server, Town t, UUID other) {
        return RealmWars.tallies(server, TownSides.id(server, t.id()), other).map(x -> WarPayRules.daily(income(server, t), WarPayRules.share(x[0], x[1]))).orElse(0);
    }

    /** A peace is made with money: from now on one pays the other. Whatever ran between the two before is over. */
    static void begin(MinecraftServer server, UUID from, UUID to, int daily) {
        if (daily <= 0) return;
        WarPayment p = new WarPayment(from, to, daily, WarPayRules.DAYS, 0);
        Data.get(server).update(l -> Stream.concat(l.stream().filter(x -> !x.between(from, to)), Stream.of(p)).toList());
    }

    /** War between two sides again: nothing is paid between them any longer. */
    static void war(MinecraftServer server, UUID a, UUID b) {
        Data.get(server).update(l -> l.stream().filter(p -> {
            UUID from = town(server, p.from()).map(t -> TownSides.id(server, t.id())).orElse(p.from()), to = town(server, p.to()).map(t -> TownSides.id(server, t.id())).orElse(p.to());
            return !(from.equals(a) && to.equals(b) || from.equals(b) && to.equals(a));
        }).toList());
    }

    // ---- the dawn ---------------------------------------------------------------------------------------------------

    /** A dawn: every payment that counts today is made, as far as the money is there. */
    static void dawn(MinecraftServer server) {
        for (WarPayment p : List.copyOf(all(server))) {
            Optional<Town> payer = town(server, p.from()), paid = town(server, p.to());
            boolean gone = payer.isEmpty() && cities(server, p.from()).isEmpty() || paid.isEmpty() && cities(server, p.to()).isEmpty();
            if (gone || p.left() <= 0) {
                drop(server, p);
                continue;
            }
            // Only days played count: with nobody of a town's side here nothing falls due and nothing is missed.
            Optional<Town> ours = payer.isPresent() ? payer : paid;
            if (ours.isPresent() && !TownSides.of(server, TownSides.id(server, ours.get().id())).map(s -> TownSides.on(server, s)).orElse(false)) continue;
            WarPayment next;
            if (payer.isPresent()) {
                Town t = payer.get();
                if (Money.charge(server, t.id(), p.daily(), MoneyRules.TRIBUTE)) {
                    give(server, p.to(), p.daily());
                    next = p.paid();
                } else {
                    next = p.miss();
                    if (WarPayRules.broken(next)) {
                        RealmWars.endTruce(server, TownSides.id(server, t.id()), p.to());
                        RivalActs.tell(server, t, Notify.text("civ.war_pay.broken", RealmWars.name(server, p.to())).withStyle(ChatFormatting.RED));
                        drop(server, p);
                        continue;
                    }
                    RivalActs.tell(server, t, Notify.text("civ.war_pay.missed", Money.text(p.daily()), RealmWars.name(server, p.to())).withStyle(ChatFormatting.RED));
                }
            } else {
                int got = take(server, p.from(), p.daily());
                if (paid.isPresent()) Money.earnFund(server, paid.get().id(), got, MoneyRules.TRIBUTE);
                else give(server, p.to(), got);
                next = p.paid();
            }
            if (next.left() <= 0) {
                drop(server, p);
                ours.ifPresent(t -> RivalActs.tell(server, t, Notify.text("civ.war_pay.over", RealmWars.name(server, payer.isPresent() ? p.to() : p.from()))));
                continue;
            }
            Data.get(server).update(l -> l.stream().map(x -> x.equals(p) ? next : x).toList());
            // The day before: the fund would not cover tomorrow's.
            if (payer.isPresent() && Money.fund(server, payer.get().id()) < p.daily())
                RivalActs.tell(server, payer.get(), Notify.text("civ.war_pay.short", Money.text(p.daily()), RealmWars.name(server, p.to())).withStyle(ChatFormatting.YELLOW));
        }
    }

    private static void drop(MinecraftServer server, WarPayment p) {
        Data.get(server).update(l -> l.stream().filter(x -> !x.equals(p)).toList());
    }

    /** Out of a rival side's market purses, the fullest first. Returns what was there, at most {@code n}. */
    private static int take(MinecraftServer server, UUID side, int n) {
        int got = 0;
        List<RivalCity> cities = cities(server, side).stream().sorted(java.util.Comparator.comparingInt((RivalCity c) -> -Markets.purse(server, c)).thenComparing(RivalCity::id)).toList();
        for (RivalCity c : cities) {
            int part = Math.min(n - got, Markets.purse(server, c));
            if (part <= 0) continue;
            Markets.pay(server, c, -part);
            got += part;
        }
        return got;
    }

    /** Into a rival side's market purses, shared out evenly, so that it can be traded back. */
    private static void give(MinecraftServer server, UUID side, int n) {
        List<RivalCity> cities = cities(server, side);
        if (cities.isEmpty() || n <= 0) return;
        int each = n / cities.size(), odd = n - each * cities.size();
        for (int i = 0; i < cities.size(); i++) Markets.pay(server, cities.get(i), each + (i == 0 ? odd : 0));
    }

    // ---- paying off -------------------------------------------------------------------------------------------------

    /** Why this member can't pay off at once what the town still owes a side, or empty. */
    public static Optional<Component> payOffRefusal(ServerPlayer p, Town t, WarPayment owed) {
        if (!dev.primordia.neoforge.civ.Roles.may(p.server, t, p.getUUID(), dev.primordia.core.civ.TownRoles.Act.FUND))
            return Optional.of(Component.literal("Only " + t.name() + "'s " + dev.primordia.core.civ.TownRoles.who(dev.primordia.core.civ.TownRoles.Act.FUND) + " can do that."));
        if (Money.reach(p, t.id()) < owed.rest()) return Optional.of(Notify.text("civ.war_pay.cant", Money.text(owed.rest())));
        return Optional.empty();
    }

    /** A town pays the rest at once. */
    public static boolean payOff(ServerPlayer p, Town t, UUID side) {
        MinecraftServer server = p.server;
        WarPayment owed = between(server, t.id(), side).filter(x -> x.from().equals(t.id())).orElse(null);
        if (owed == null || payOffRefusal(p, t, owed).isPresent() || !Money.payForTown(p, t.id(), owed.rest(), MoneyRules.TRIBUTE)) return false;
        give(server, side, owed.rest());
        drop(server, owed);
        RivalActs.tell(server, t, Notify.text("civ.war_pay.paid_off", RealmWars.name(server, side), Money.text(owed.rest())).withStyle(ChatFormatting.GREEN));
        return true;
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    public static void forTestsBegin(MinecraftServer server, UUID from, UUID to, int daily) {
        begin(server, from, to, daily);
    }

    public static void forTestsDawn(MinecraftServer server) {
        dawn(server);
    }

    public static void forTestsForget(MinecraftServer server, Set<UUID> ids) {
        Data.get(server).update(l -> l.stream().filter(p -> !ids.contains(p.from()) && !ids.contains(p.to())).toList());
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        List<WarPayment> l = all(server);
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, l).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(l::equals).isPresent();
    }
}
