package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.CityCaptive;
import dev.primordia.core.civ.war.CityCaptiveRules;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A town's troops whom a rival city holds since the city they stood in fell to its lord ({@code docs/town-wars.md}). Their town buys
 * them back at that city's chief, a peace sends them home, and after {@link CityCaptiveRules#DAYS} days they are let go.
 */
public final class CityCaptives {
    private CityCaptives() {}

    public static final class Data extends WorldStore<List<CityCaptive>> {
        public static final String NAME = "primordia_city_captives";
        private static final Codec<Squad> SQUAD = CompoundTag.CODEC.comapFlatMap(t -> SquadNbt.read(t).map(DataResult::success).orElseGet(() -> DataResult.error(() -> "not a squad")), SquadNbt::write);
        private static final Codec<CityCaptive> HELD = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Keeper").forGetter(CityCaptive::keeper),
                WorldCodecs.UUID.fieldOf("Town").forGetter(CityCaptive::town),
                WorldCodecs.UUID.fieldOf("From").forGetter(CityCaptive::from),
                WorldCodecs.list(SQUAD).xmap(Roster::new, Roster::stacks).fieldOf("Troops").forGetter(CityCaptive::troops),
                WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(CityCaptive::day)
        ).apply(i, CityCaptive::new));
        static final Codec<List<CityCaptive>> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(HELD, () -> SaveBackups.unreadable(NAME)), "Held", List.<CityCaptive>of()).forGetter(l -> l)
        ).apply(i, List::copyOf));
        public static final Kind<List<CityCaptive>, Data> KIND = WorldStore.kind(NAME, SaveFormats.CITY_CAPTIVES, CODEC, List::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(List<CityCaptive> l) {
            super(KIND, l);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    public static List<CityCaptive> all(MinecraftServer server) {
        return Data.get(server).get();
    }

    /** Those of a town whom a city holds. */
    public static List<CityCaptive> at(MinecraftServer server, UUID keeper, UUID town) {
        return all(server).stream().filter(e -> e.keeper().equals(keeper) && e.town().equals(town)).toList();
    }

    /** A city that fell: those of its garrison who are left are the keeper's now, and their town is told. */
    public static void taken(MinecraftServer server, RivalCity keeper, Town t, RivalCity from, List<Squad> troops) {
        List<Squad> left = troops.stream().filter(s -> s.size() > 0).toList();
        if (left.isEmpty()) return;
        CityCaptive e = new CityCaptive(keeper.id(), t.id(), from.id(), new Roster(left), WorldClock.day(server));
        Data.get(server).update(l -> java.util.stream.Stream.concat(l.stream(), java.util.stream.Stream.of(e)).toList());
        RivalActs.tell(server, t, Notify.text("civ.city_captives.taken", e.size(), from.name(), keeper.name(), CityCaptiveRules.DAYS).withStyle(ChatFormatting.RED));
    }

    /** What a town pays a city for all of its people there, on the money scale. */
    public static int price(MinecraftServer server, UUID keeper, UUID town) {
        int all = 0;
        for (CityCaptive e : at(server, keeper, town)) for (Squad s : e.troops().stacks()) all += s.size() * CivTuning.money(CityCaptiveRules.ransom(s));
        return all;
    }

    public static int held(MinecraftServer server, UUID keeper, UUID town) {
        return at(server, keeper, town).stream().mapToInt(CityCaptive::size).sum();
    }

    /** Why this member can't buy the town's people back from a city now, or empty. */
    public static Optional<Component> refusal(ServerPlayer p, RivalCity c, Town t) {
        if (!Roles.may(p.server, t, p.getUUID(), TownRoles.Act.FUND)) return Optional.of(Component.literal("Only " + t.name() + "'s " + TownRoles.who(TownRoles.Act.FUND) + " can do that."));
        int price = price(p.server, c.id(), t.id());
        if (Money.reach(p, t.id()) < price) return Optional.of(Notify.text("civ.city_captives.short", Money.text(price)));
        return Optional.empty();
    }

    /** A member buys all of the town's people back from a city. The money goes to that city's market. Returns how many came home. */
    public static int ransom(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        List<CityCaptive> theirs = at(server, c.id(), t.id());
        if (theirs.isEmpty() || refusal(p, c, t).isPresent()) return 0;
        int price = price(server, c.id(), t.id());
        if (!Money.payForTown(p, t.id(), price, MoneyRules.RANSOM)) return 0;
        Markets.pay(server, c, price);
        int n = 0;
        for (CityCaptive e : theirs) n += home(server, e, 0);
        RivalActs.tell(server, t, Notify.text("civ.city_captives.ransomed", n, c.name(), Money.text(price)).withStyle(ChatFormatting.GREEN));
        return n;
    }

    /** They go home to their town's garrison, over its limit if need be: nobody is lost at the gate. Hurt for so many days. */
    private static int home(MinecraftServer server, CityCaptive e, int hurt) {
        Data.get(server).update(l -> l.stream().filter(x -> x != e && !x.equals(e)).toList());
        if (TownSavedData.get(server).get(e.town()).isEmpty()) return 0;
        long back = Garrisons.day(server, e.town()) + hurt;
        List<Squad> stacks = new ArrayList<>();
        for (Squad s : e.troops().stacks()) stacks.add(s.withHurt(hurt > 0 ? java.util.Collections.nCopies(s.size(), back) : List.of()));
        Garrisons.change(server, e.town(), r -> r.with(stacks));
        return e.size();
    }

    /**
     * Whoever need not be held any longer goes home: after a peace, when their keeper is gone or is their own town's now, or when
     * their time is up (then hurt). Those of a town that is no more are forgotten. {@code dawn} if towns are reminded today.
     */
    static void settle(MinecraftServer server, boolean dawn) {
        long day = WorldClock.day(server);
        for (CityCaptive e : List.copyOf(all(server))) {
            Town t = TownSavedData.get(server).get(e.town()).orElse(null);
            RivalCity keeper = RivalCityData.get(server).get(e.keeper()).orElse(null);
            if (t == null) {
                Data.get(server).update(l -> l.stream().filter(x -> !x.equals(e)).toList());
                continue;
            }
            UUID us = TownSides.id(server, t.id());
            boolean ours = keeper != null && RealmWars.side(server, keeper.id()).equals(us);
            boolean war = keeper != null && RealmWars.state(server).war(us, RealmWars.side(server, keeper.id())).isPresent();
            if (keeper == null || ours || !war) {
                int n = home(server, e, 0);
                RivalActs.tell(server, t, Notify.text(keeper == null || ours ? "civ.city_captives.freed" : "civ.city_captives.peace", n, keeper == null ? "?" : keeper.name()).withStyle(ChatFormatting.GREEN));
            } else if (CityCaptiveRules.letGo(day, e.day())) {
                int n = home(server, e, CityCaptiveRules.HURT);
                RivalActs.tell(server, t, Notify.text("civ.city_captives.let_go", n, keeper.name(), CityCaptiveRules.HURT).withStyle(ChatFormatting.GREEN));
            } else if (dawn && CityCaptiveRules.warns(day, e.day())) {
                RivalActs.tell(server, t, Notify.text("civ.city_captives.soon", e.size(), keeper.name(), CityCaptiveRules.WARNS, Money.text(price(server, keeper.id(), t.id()))));
            }
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    /** A city holds so many levies of a town, of the city's own people. */
    public static void forTestsHold(MinecraftServer server, RivalCity c, Town t, int n) {
        forTestsPut(server, new CityCaptive(c.id(), t.id(), c.id(), new Roster(List.of(Squad.levies(UUID.randomUUID(), n, c.species(), dev.primordia.neoforge.civ.rival.RivalCityWorld.claimant(c.id())))), WorldClock.day(server)));
    }

    public static void forTestsPut(MinecraftServer server, CityCaptive e) {
        Data.get(server).update(l -> java.util.stream.Stream.concat(l.stream(), java.util.stream.Stream.of(e)).toList());
    }

    public static void forTestsSettle(MinecraftServer server) {
        settle(server, true);
    }

    public static void forTestsForget(MinecraftServer server, Set<UUID> ids) {
        Data.get(server).update(l -> l.stream().filter(e -> !ids.contains(e.keeper()) && !ids.contains(e.town()) && !ids.contains(e.from())).toList());
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        List<CityCaptive> l = all(server);
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, l).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(l::equals).isPresent();
    }
}
