package dev.primordia.neoforge.civ.rival;

import dev.primordia.api.event.CityEvent;
import dev.primordia.api.event.RivalEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.AimTuning;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.ShoreRules;
import dev.primordia.core.civ.rival.ShoreRules.Shore;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The city nearest one that a town has won shores up against the way it was won ({@link ShoreRules}). {@link RivalActs.Data} saves it. */
public final class Shoring {
    private Shoring() {}

    /** When a town last set one off: the cities that come along with another are won in the same moment, and count once. */
    private static final ServerScoped<Map<UUID, Integer>> LAST = ServerScoped.of(HashMap::new); // memory-only: one moment

    static void register() {
        NeoForge.EVENT_BUS.addListener((CityEvent.Joined e) -> {
            for (Bar b : Bar.values()) if (b.wins.name().equals(e.kind)) won(e.getServer(), e.getCity(), e.getTown(), b);
        });
    }

    /** What a city does now to keep a way shut, if anything. */
    public static Optional<Shore> of(MinecraftServer server, UUID city) {
        return Optional.ofNullable(RivalActs.Data.get(server).shores().get(city)).filter(s -> WorldClock.day(server) < s.until() && RivalCities.holder(server, city).isEmpty());
    }

    public static int defenders(MinecraftServer server, UUID city, int sum) {
        return ShoreRules.defenders(sum, of(server, city).orElse(null));
    }

    public static double mood(MinecraftServer server, UUID city, double mood) {
        return ShoreRules.mood(mood, of(server, city).orElse(null));
    }

    /** What its card says of it. */
    static Optional<String> line(MinecraftServer server, RivalCity c) {
        return of(server, c.id()).map(s -> Notify.text(key("line", s.way()), s.until() - WorldClock.day(server)).getString());
    }

    private static String key(String what, Bar way) {
        return "civ.shoring." + what + "." + way.name().toLowerCase(Locale.ROOT);
    }

    private static void won(MinecraftServer server, UUID city, UUID town, Bar way) {
        if (!RivalMinds.enabled()) return;
        Integer last = LAST.get().put(town, server.getTickCount());
        if (last != null && last == server.getTickCount()) return;
        RivalCityData data = RivalCityData.get(server);
        RivalCity won = data.get(city).orElse(null);
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (won == null || t == null) return;
        data.atlas(town).stream().filter(id -> !id.equals(city)).map(data::get).flatMap(Optional::stream)
                .filter(c -> data.onMap(c) && c.dim().equals(won.dim()) && !c.castle() && !data.conquest(c.id()) && !data.outer(c.id()) && !data.isCharter(c.id()) && !EarlyCities.asleep(server, c.id()) && !LowCities.is(c)
                        && RivalActs.holder(server, c.id()).isEmpty() && RivalActs.distance(c, won) <= data.rings().wide(AimTuning.now().reach()))
                .min(Comparator.comparingDouble((RivalCity c) -> RivalActs.distance(c, won)).thenComparing(RivalCity::id)).ifPresent(c -> {
                    RivalActs.Data acts = RivalActs.Data.get(server);
                    Shore now = ShoreRules.next(acts.shores().get(c.id()), way, WorldClock.day(server));
                    acts.shores().put(c.id(), now);
                    acts.setDirty();
                    RivalActs.tell(server, t, Notify.text(key("told", way), c.name(), won.name()).withStyle(ChatFormatting.YELLOW));
                    NeoForge.EVENT_BUS.post(new RivalEvent.Shored(server, Races.nation(server, c.id()), c.id(), id(c.id()), way, now.times()));
                });
    }

    /** The id it is shown under: one a city. */
    public static UUID id(UUID city) {
        return UUID.nameUUIDFromBytes(("shore " + city).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** A dawn: its nation's carts come, and what is over ends. */
    static void newDay(MinecraftServer server) {
        RivalActs.Data acts = RivalActs.Data.get(server);
        for (UUID city : List.copyOf(acts.shores().keySet())) {
            Shore s = acts.shores().get(city);
            if (of(server, city).isEmpty()) {
                acts.shores().remove(city);
                acts.setDirty();
                NeoForge.EVENT_BUS.post(new RivalEvent.Shored(server, Races.nation(server, city), city, id(city), s.way(), 0));
            } else if (ShoreRules.trade(s) > 0) Races.push(server, city, Bar.TRADE, Races.nation(server, city), ShoreRules.trade(s) * CityRace.POINT);
        }
    }

    public static void forTestsDawn(MinecraftServer server) {
        newDay(server);
    }

    /** A city shores up as if one near it had just been won (tests). */
    public static void forTestsPut(MinecraftServer server, UUID city, Shore s) {
        RivalActs.Data.get(server).shores().put(city, s);
    }
}
