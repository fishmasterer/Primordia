package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.HeldTown;
import dev.primordia.core.civ.war.HeldTownRules;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notices;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Towns of players that a rival ruler took in a siege and holds ({@code docs/held-towns.md}). Nothing built is touched and its people keep
 * everything they own. While it is held they can't build or change the town, recruit or post troops in it, and what the town itself
 * earns a day goes to the holder. It comes back as it was: retaken at its square, bought back, at any peace, when its holder is no more,
 * or after {@link HeldTownRules#DAYS} days played. Everything asks {@link #held}.
 */
public final class HeldTowns {
    private HeldTowns() {}

    public static final class Data extends WorldStore<List<HeldTown>> {
        public static final String NAME = "primordia_held_towns";
        private static final Codec<HeldTown> ONE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Town").forGetter(HeldTown::town),
                WorldCodecs.UUID.fieldOf("Holder").forGetter(HeldTown::holder),
                WorldCodecs.UUID.fieldOf("City").forGetter(HeldTown::city),
                WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(HeldTown::day),
                WorldCodecs.field(Codec.INT, "Troops", 0).forGetter(HeldTown::troops)
        ).apply(i, HeldTown::new));
        static final Codec<List<HeldTown>> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(ONE, () -> SaveBackups.unreadable(NAME)), "Towns", List.<HeldTown>of()).forGetter(l -> l)
        ).apply(i, List::copyOf));
        public static final Kind<List<HeldTown>, Data> KIND = WorldStore.kind(NAME, SaveFormats.HELD_TOWNS, CODEC, List::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(List<HeldTown> l) {
            super(KIND, l);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    /** Whether rulers take towns at all (config {@code townsCanBeTaken}). Off: a ruler at a town only raids it, and none is held. */
    public static boolean enabled() {
        return TownSides.enabled() && PrimordiaConfig.get(PrimordiaConfig.TOWNS_TAKEN);
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> warn(e.getServer(),
                Files.exists(e.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(Data.NAME + ".dat"))));
    }

    /**
     * A world from before rulers took towns: the people of every town that stands in it are told once, at their next login, that one can.
     * The file of this store marks that they were ({@code known}), so it is written even while nobody holds anything.
     */
    static void warn(MinecraftServer server, boolean known) {
        if (known || !enabled()) return;
        for (Town t : TownSavedData.get(server).all())
            Notices.later(server, RivalCities.members(server, t), Notify.text("civ.held_town.can_now", t.name(), dev.primordia.core.civ.war.TownRaidRules.HOLD / 20 / 60).withStyle(ChatFormatting.GOLD));
        Data.get(server).update(ArrayList::new); // the same towns in a new list, so that the store is saved
    }

    public static void forTestsWarn(MinecraftServer server, boolean known) {
        warn(server, known);
    }

    public static List<HeldTown> all(MinecraftServer server) {
        return Data.get(server).get();
    }

    /** Who holds a town, if anybody. The one question everything asks. */
    public static Optional<HeldTown> held(MinecraftServer server, UUID town) {
        for (HeldTown h : all(server)) if (h.town().equals(town)) return Optional.of(h);
        return Optional.empty();
    }

    public static boolean is(MinecraftServer server, UUID town) {
        return held(server, town).isPresent();
    }

    private static long played(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).onlineDays(town);
    }

    private static void told(MinecraftServer server, Town t, Component msg) {
        TownSides.of(server, TownSides.id(server, t.id())).map(TownSides.Side::towns).orElse(List.of(t)).forEach(x -> RivalActs.tell(server, x, msg));
    }

    // ---- falling and coming back --------------------------------------------------------------------------------------

    /** A ruler's troops hold the square: the town is theirs to hold. Returns how many of them stay. */
    static int take(MinecraftServer server, Town t, RivalCity city, String ruler, int left) {
        if (is(server, t.id())) return 0;
        int stay = HeldTownRules.garrison(left, Garrisons.most(server, t.id()));
        HeldTown h = new HeldTown(t.id(), RealmWars.side(server, city.id()), city.id(), played(server, t.id()), stay);
        Data.get(server).update(l -> Stream.concat(l.stream(), Stream.of(h)).toList());
        told(server, t, Notify.text("civ.held_town.taken", t.name(), ruler, stay, HeldTownRules.DAYS).withStyle(ChatFormatting.RED));
        return stay;
    }

    /** The town is its people's again, as it was. */
    static void free(MinecraftServer server, HeldTown h, String why) {
        Data.get(server).update(l -> l.stream().filter(x -> !x.town().equals(h.town())).toList());
        TownSavedData.get(server).get(h.town()).ifPresent(t -> told(server, t, Notify.text("civ.held_town." + why, t.name(), RealmWars.name(server, h.holder())).withStyle(ChatFormatting.GREEN)));
    }

    /** So many of the holder's fell in a try to retake it that failed. */
    static void fell(MinecraftServer server, UUID town, int n) {
        Data.get(server).update(l -> l.stream().map(x -> x.town().equals(town) ? x.fewer(Math.min(n, x.troops() - 1)) : x).toList());
    }

    /**
     * Towns that need not be held any longer come back: at a peace, when the holder or its city is no more, when the town is gone,
     * or when the time is up. {@code dawn} if both are reminded today.
     */
    static void settle(MinecraftServer server, boolean dawn) {
        for (HeldTown h : List.copyOf(all(server))) {
            Town t = TownSavedData.get(server).get(h.town()).orElse(null);
            if (t == null) {
                Data.get(server).update(l -> l.stream().filter(x -> !x.town().equals(h.town())).toList());
                continue;
            }
            RivalCity city = RivalCityData.get(server).get(h.city()).orElse(null);
            boolean gone = city == null || !RealmWars.side(server, city.id()).equals(h.holder());
            long played = played(server, t.id());
            if (gone) free(server, h, "holder_gone");
            else if (RealmWars.state(server).war(TownSides.id(server, t.id()), h.holder()).isEmpty()) free(server, h, "peace");
            else if (HeldTownRules.over(played, h.day())) free(server, h, "time_up");
            else if (dawn && HeldTownRules.warns(played, h.day())) told(server, t, Notify.text("civ.held_town.soon", t.name(), RealmWars.name(server, h.holder()), HeldTownRules.WARNS));
        }
    }

    // ---- what it costs while it lasts -----------------------------------------------------------------------------------

    /** What the town itself earned today goes to its holder's city, into its market. Returns whether it was taken. */
    public static boolean income(MinecraftServer server, UUID town, int money) {
        HeldTown h = held(server, town).orElse(null);
        if (h == null) return false;
        RivalCityData.get(server).get(h.city()).ifPresent(c -> Markets.pay(server, c, Math.max(0, money)));
        return true;
    }

    /** Why nothing can be built or changed, nobody recruited and nobody posted in a town now, or empty. */
    public static Optional<Component> refusal(MinecraftServer server, Town t) {
        return held(server, t.id()).map(h -> Notify.text("civ.held_town.cant", t.name(), RealmWars.name(server, h.holder())));
    }

    // ---- buying it back -------------------------------------------------------------------------------------------------

    public static int price(MinecraftServer server, Town t) {
        return HeldTownRules.price(WarPayments.income(server, t));
    }

    /** Whether this city's chief can sell the town back: any city of the side that holds it. */
    public static boolean sells(MinecraftServer server, RivalCity c, Town t) {
        return held(server, t.id()).filter(h -> RealmWars.side(server, c.id()).equals(h.holder())).isPresent();
    }

    public static Optional<Component> buyRefusal(ServerPlayer p, Town t) {
        if (!Roles.may(p.server, t, p.getUUID(), TownRoles.Act.FUND)) return Optional.of(Component.literal("Only " + t.name() + "'s " + TownRoles.who(TownRoles.Act.FUND) + " can do that."));
        int price = price(p.server, t);
        if (Money.reach(p, t.id()) < price) return Optional.of(Notify.text("civ.war_pay.cant", Money.text(price)));
        return Optional.empty();
    }

    /** The town pays its holder to go. The money goes to that city's market. */
    public static boolean buyBack(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        HeldTown h = held(server, t.id()).orElse(null);
        if (h == null || !sells(server, c, t) || buyRefusal(p, t).isPresent()) return false;
        int price = price(server, t);
        if (!Money.payForTown(p, t.id(), price, MoneyRules.TRIBUTE)) return false;
        Markets.pay(server, c, price);
        free(server, h, "bought");
        return true;
    }

    // ---- retaking it ----------------------------------------------------------------------------------------------------

    /** Why this player can't call the town's people to retake it now, or empty. Its own leader or Marshal may, and an ally's. */
    public static Optional<Component> retakeRefusal(ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        if (!is(server, t.id())) return Optional.of(Notify.text("civ.held_town.not_held", t.name()));
        boolean own = Roles.may(server, t, p.getUUID(), TownRoles.Act.WAR_BANNER);
        boolean ally = dev.primordia.neoforge.civ.Diplomacy.allies(server, t.id()).stream().anyMatch(a -> Roles.may(server, a, p.getUUID(), TownRoles.Act.WAR_BANNER));
        if (!own && !ally) return Optional.of(Component.literal("Only " + t.name() + "'s " + TownRoles.who(TownRoles.Act.WAR_BANNER) + " or an ally's can do that."));
        if (TownRaids.raidOn(t.id()).isPresent()) return Optional.of(Notify.text("civ.held_town.fighting"));
        if (!dev.primordia.neoforge.clock.WorldClock.isNight(server) && !TownRaids.forTestsSummon) return Optional.of(Notify.text("civ.held_town.by_night"));
        return Optional.empty();
    }

    /** The fight for the square begins: the holder's troops come out, and whoever kills them all before dawn has the town back. */
    public static boolean retake(ServerPlayer p, Town t) {
        HeldTown h = held(p.server, t.id()).orElse(null);
        if (h == null || retakeRefusal(p, t).isPresent()) return false;
        return TownRaids.retake(p.server, t, h).isPresent();
    }

    // ---- for tests ------------------------------------------------------------------------------------------------------

    public static void forTestsPut(MinecraftServer server, HeldTown h) {
        Data.get(server).update(l -> Stream.concat(l.stream().filter(x -> !x.town().equals(h.town())), Stream.of(h)).toList());
    }

    public static void forTestsSettle(MinecraftServer server) {
        settle(server, true);
    }

    public static void forTestsForget(MinecraftServer server, Set<UUID> ids) {
        Data.get(server).update(l -> l.stream().filter(h -> !ids.contains(h.town()) && !ids.contains(h.city()) && !ids.contains(h.holder())).toList());
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        List<HeldTown> l = all(server);
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, l).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(l::equals).isPresent();
    }
}
