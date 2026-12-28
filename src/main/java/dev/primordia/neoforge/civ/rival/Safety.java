package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CitySafety;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.tribe.Villages;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * How safe each rival city is (docs/city-safety.md, rules in {@link CitySafety}). Only what happened on the roads is kept; the rest is
 * asked of its garrison, its tribes and the sieges each time.
 */
public final class Safety {
    private Safety() {}

    /** World data {@code primordia_city_safety}. */
    public static final class Data extends WorldStore<CitySafety.State> {
        public static final String NAME = "primordia_city_safety";
        private static final Codec<CitySafety.Roads> ROADS = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.DOUBLE, "Robbed", 0.0).forGetter(CitySafety.Roads::robbed),
                WorldCodecs.field(Codec.DOUBLE, "Beaten", 0.0).forGetter(CitySafety.Roads::beaten),
                Codec.LONG.fieldOf("Day").forGetter(CitySafety.Roads::day)
        ).apply(i, CitySafety.Roads::new));
        static final Codec<CitySafety.State> CODEC = WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, ROADS, () -> SaveBackups.unreadable(NAME)), "Cities", Map.<UUID, CitySafety.Roads>of())
                .codec().xmap(CitySafety.State::new, CitySafety.State::roads);
        public static final Kind<CitySafety.State, Data> KIND = WorldStore.kind(NAME, SaveFormats.CITY_SAFETY, CODEC, () -> CitySafety.State.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(CitySafety.State s) {
            super(KIND, s);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    // ---- asking -----------------------------------------------------------------------------------------------------

    /** How safe a city is now, 0 to 100. */
    public static double of(MinecraftServer server, RivalCity c) {
        return parts(server, c, 0).sum();
    }

    /** What makes it, as it will be {@code later} days from now if nothing else happens. */
    public static CitySafety.Parts parts(MinecraftServer server, RivalCity c, int later) {
        long day = WorldClock.day(server) + later;
        return CitySafety.parts(c.guards(day) + dev.primordia.neoforge.civ.war.Roamers.patrolling(server, c.id()), c.resting(), c.guardsAtMost(), c.citizens(), Data.get(server).get().of(c.id(), day), Villages.unsafe(server, c.id(), later), Sieges.shut(server, c.id()), Troubles.of(server, c.id()), later);
    }

    /** For the bench: everything that keeps a city from being quiet. */
    static String why(MinecraftServer server, RivalCity c) {
        CitySafety.Parts p = parts(server, c, 0);
        String why = (p.guards() < CitySafety.QUIET ? " few guards" : "") + (p.robbed() < 0 ? " robbed" : "") + (p.tribes() < 0 ? " raided tribes" : "") + (p.siege() < 0 ? " besieged" : "") + (p.market() < 0 ? " empty market" : "");
        return why.strip();
    }

    // ---- what happens ------------------------------------------------------------------------------------------------

    /** Somebody was robbed here, by robbers or by a player. */
    public static void robbed(MinecraftServer server, String dim, double x, double z) {
        near(server, dim, x, z).ifPresent(c -> {
            double was = of(server, c);
            RealmBench.note("robbed near a city", was);
            change(server, c, CitySafety.Roads::robbedOn);
            if (was >= CitySafety.UNSAFE && of(server, c) < CitySafety.UNSAFE)
                RivalActs.holder(server, c.id()).ifPresent(t -> Notify.alertAll(server, RivalCities.members(server, t), "civ.safety.unsafe", c.name()));
        });
    }

    /** Robbers were beaten here. */
    public static void beaten(MinecraftServer server, String dim, double x, double z) {
        near(server, dim, x, z).ifPresent(c -> {
            RealmBench.note("robbers beaten near a city", of(server, c));
            change(server, c, CitySafety.Roads::beatenOn);
        });
    }

    /** The robbers' hideout by the road between two cities is gone: both are better off. */
    public static void cleared(MinecraftServer server, UUID a, UUID b) {
        for (UUID id : List.of(a, b))
            RivalCityData.get(server).get(id).filter(c -> !c.castle()).filter(c -> counts(server, c)).ifPresent(c -> change(server, c, CitySafety.Roads::clearedOn));
    }

    private static void change(MinecraftServer server, RivalCity c, BiFunction<CitySafety.Roads, Long, CitySafety.Roads> how) {
        long today = WorldClock.day(server);
        Data.get(server).update(s -> s.with(c.id(), how.apply(s.of(c.id(), today), today)));
    }

    /** The city a place on the road is nearest to. Nothing happens to one whose town has nobody on. */
    private static Optional<RivalCity> near(MinecraftServer server, String dim, double x, double z) {
        return RivalCityData.get(server).places().stream().filter(c -> !c.castle() && c.dim().equals(dim) && Math.hypot(c.x() - x, c.z() - z) <= CitySafety.REACH)
                .min(Comparator.comparingDouble((RivalCity c) -> Math.hypot(c.x() - x, c.z() - z)).thenComparing(RivalCity::id))
                .filter(c -> counts(server, c));
    }

    static boolean counts(MinecraftServer server, RivalCity c) {
        return !EarlyCities.asleep(server, c.id()) && RivalActs.holder(server, c.id()).map((Town t) -> RivalMinds.on(server, t)).orElse(true);
    }

    /** A city is gone. */
    public static void forget(MinecraftServer server, UUID city) {
        Data.get(server).update(s -> s.roads().containsKey(city) ? s.without(city) : s);
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        CitySafety.State s = Data.get(server).get();
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, s).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(s::equals).isPresent();
    }
}
