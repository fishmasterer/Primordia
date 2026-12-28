package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.roam.CaptiveLord;
import dev.primordia.core.civ.roam.Leader;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.TownSavedData;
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
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Leaders of rival cities whom a town holds (docs/leaders.md, "Captive leaders"). A leader who goes down before a player's army and lives is
 * taken, as a lord is in Bannerlord: while they are held their city sends no lord, as while they hide. The town lets them go for nothing, which
 * their city thinks well of, or for the ransom their side pays; and they go free when the war between the two is over.
 */
public final class LordCaptives {
    private LordCaptives() {}

    public static final class Data extends WorldStore<List<CaptiveLord>> {
        public static final String NAME = "primordia_lord_captives";
        private static final Codec<CaptiveLord> HELD = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("City").forGetter(CaptiveLord::city),
                WorldCodecs.UUID.fieldOf("Leader").forGetter(CaptiveLord::leader),
                WorldCodecs.UUID.fieldOf("Holder").forGetter(CaptiveLord::holder),
                WorldCodecs.field(Codec.LONG, "Since", 0L).forGetter(CaptiveLord::since)
        ).apply(i, CaptiveLord::new));
        static final Codec<List<CaptiveLord>> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(HELD, () -> SaveBackups.unreadable(NAME)), "Held", List.<CaptiveLord>of()).forGetter(l -> l)
        ).apply(i, List::copyOf));
        public static final Kind<List<CaptiveLord>, Data> KIND = WorldStore.kind(NAME, SaveFormats.LORD_CAPTIVES, CODEC, List::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(List<CaptiveLord> held) {
            super(KIND, held);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    /** Everybody a town holds. */
    public static List<CaptiveLord> held(MinecraftServer server, UUID holder) {
        return Data.get(server).get().stream().filter(c -> c.holder().equals(holder)).toList();
    }

    /** The one who holds a city's leader, if anybody does. */
    public static Optional<CaptiveLord> of(MinecraftServer server, UUID city) {
        return Data.get(server).get().stream().filter(c -> c.city().equals(city)).findFirst();
    }

    /** Whether a city's leader is somebody's captive: they are not at home, on the road or in hiding. */
    public static boolean captive(MinecraftServer server, UUID city) {
        return of(server, city).isPresent();
    }

    public static String name(MinecraftServer server, CaptiveLord c) {
        return Leaders.name(server, c.city());
    }

    private static boolean ruler(MinecraftServer server, UUID city) {
        return Civilizations.isSeat(server, city) && Civilizations.of(server, city).filter(x -> x.cities().size() > 1).isPresent();
    }

    /** What their side pays for them today. */
    public static int price(MinecraftServer server, CaptiveLord c) {
        int level = Clans.of(server, c.city()).map(dev.primordia.core.civ.clan.Clan::level).orElseGet(() -> RivalCityData.get(server).get(c.city()).map(RivalCity::level).orElse(1));
        return CaptiveLord.ransom(level, ruler(server, c.city()), WorldClock.day(server) - c.since());
    }

    /** A town's army beat a city's leader, who went down and lives: they are the town's captive from now. */
    public static void take(MinecraftServer server, UUID city, Town town) {
        Leader l = Leaders.of(server, city).orElse(null);
        if (l == null || captive(server, city)) return;
        Data.get(server).update(all -> {
            List<CaptiveLord> next = new ArrayList<>(all);
            next.add(new CaptiveLord(city, l.id(), town.id(), WorldClock.day(server)));
            return List.copyOf(next);
        });
        Leaders.held(server, city, true);
        RivalActs.tell(server, town, Notify.text("civ.lord_captive.taken", l.name(), Clans.home(server, city).map(x -> Clans.of(server, x)).orElse("?")).withStyle(ChatFormatting.GOLD));
    }

    private static Optional<CaptiveLord> remove(MinecraftServer server, UUID city) {
        Optional<CaptiveLord> was = of(server, city);
        if (was.isEmpty()) return was;
        Data.get(server).update(all -> all.stream().filter(c -> !c.city().equals(city)).toList());
        Leaders.held(server, city, false);
        return was;
    }

    /** Their side pays for them, into the town's fund, and they go home. Returns what it paid; nothing if they are not held. */
    public static int ransom(MinecraftServer server, UUID city) {
        CaptiveLord c = of(server, city).orElse(null);
        Town t = c == null ? null : TownSavedData.get(server).get(c.holder()).orElse(null);
        if (t == null) return 0;
        int sum = price(server, c);
        String who = name(server, c);
        remove(server, city);
        Money.earnFund(server, t.id(), sum, MoneyRules.RANSOM);
        RivalActs.tell(server, t, Notify.text("civ.lord_captive.ransomed", who, Money.number(sum)).withStyle(ChatFormatting.GOLD));
        return sum;
    }

    /** The town lets them go. For nothing but goodwill, their city thinks better of it. */
    public static boolean release(MinecraftServer server, UUID city, boolean goodwill) {
        CaptiveLord c = of(server, city).orElse(null);
        if (c == null) return false;
        String who = name(server, c);
        remove(server, city);
        if (goodwill) {
            RivalCities.addRelation(server, city, c.holder(), CaptiveLord.GOODWILL, "you let its leader go");
            dev.primordia.neoforge.civ.rival.TownNames.did(server, c.holder(), dev.primordia.core.civ.rival.TownName.Deed.FREED_LEADER);
        }
        TownSavedData.get(server).get(c.holder()).ifPresent(t -> RivalActs.tell(server, t, Notify.text(goodwill ? "civ.lord_captive.let_go" : "civ.lord_captive.freed", who).withStyle(ChatFormatting.GOLD)));
        return true;
    }

    /** Each dawn: whoever is held by a town that is gone, or that is no longer at war with their city, goes home; and one who has an heir is nobody's captive. */
    public static void newDay(MinecraftServer server) {
        for (CaptiveLord c : List.copyOf(Data.get(server).get())) {
            Town t = TownSavedData.get(server).get(c.holder()).orElse(null);
            RivalCity city = Clans.home(server, c.city()).orElse(null);
            boolean same = Leaders.of(server, c.city()).filter(l -> l.id().equals(c.leader())).isPresent();
            if (t == null || city == null || !same) Data.get(server).update(all -> all.stream().filter(o -> !o.city().equals(c.city())).toList());
            else if (!(TownSides.enabled() && TownSides.war(server, city, t).isPresent())) release(server, c.city(), false);
        }
    }

    /** Whoever went by one id goes by another ({@link Clans}). */
    static void renamed(MinecraftServer server, UUID was, UUID now) {
        Data.get(server).update(all -> all.stream().noneMatch(c -> c.city().equals(was)) ? all : all.stream().map(c -> c.city().equals(was) ? new CaptiveLord(now, c.leader(), c.holder(), c.since()) : c).toList());
    }

    static void forget(MinecraftServer server, UUID city) {
        Data.get(server).update(all -> all.stream().noneMatch(c -> c.city().equals(city)) ? all : all.stream().filter(c -> !c.city().equals(city)).toList());
    }

    public static void forTestsForget(MinecraftServer server, java.util.Set<UUID> cities) {
        Data.get(server).update(all -> all.stream().filter(c -> !cities.contains(c.city())).toList());
    }
}
