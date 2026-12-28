package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.TownName;
import dev.primordia.core.civ.rival.TownName.Deed;
import dev.primordia.core.civ.rival.TownName.Side;
import dev.primordia.core.civ.rival.Voice;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * What towns are known for ({@link TownName}, docs/town-name.md): the deeds that make a name are told to {@link #did} where they happen, and the
 * people of rival cities and their lords think of the town, and speak to it, by what it is known for.
 */
public final class TownNames {
    private TownNames() {}

    public static final class Data extends WorldStore<Map<UUID, TownName>> {
        public static final String NAME = "primordia_town_names";
        private static final Codec<Side> SIDE = named(Side::byId, Side::id);
        private static final Codec<Deed> DEED = named(Deed::byId, Deed::id);
        private static final Codec<TownName> OF = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(SIDE, Codec.INT), "Points", Map.<Side, Integer>of()).forGetter(TownName::points),
                WorldCodecs.field(WorldCodecs.map(DEED, Codec.LONG), "Last", Map.<Deed, Long>of()).forGetter(TownName::last)
        ).apply(i, TownName::new));
        static final Codec<Map<UUID, TownName>> CODEC = WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, OF, () -> SaveBackups.unreadable(NAME)), "Towns", Map.<UUID, TownName>of()).codec();
        public static final Kind<Map<UUID, TownName>, Data> KIND = WorldStore.kind(NAME, SaveFormats.TOWN_NAMES, CODEC, Map::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Map<UUID, TownName> all) {
            super(KIND, all);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        private static <E> Codec<E> named(Function<String, Optional<E>> byId, Function<E, String> id) {
            return Codec.STRING.comapFlatMap(s -> byId.apply(s).map(DataResult::success).orElseGet(() -> DataResult.error(() -> "unknown: " + s)), id);
        }
    }

    public static TownName of(MinecraftServer server, UUID town) {
        return Data.get(server).get().getOrDefault(town, TownName.NONE);
    }

    /** A town did something people will speak of. Its members hear when it becomes known for it, or stops being so. */
    public static void did(MinecraftServer server, UUID town, Deed d) {
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (t == null) return;
        dev.primordia.neoforge.civ.hero.HeroHearts.did(server, town, d);
        TownName was = of(server, town), now = was.did(d, WorldClock.day(server));
        if (now.equals(was)) return;
        put(server, town, now);
        int from = was.level(d.side), to = now.level(d.side);
        if (from == to) return;
        boolean good = to > from;
        if (to == 0) Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NOTE, "civ.name.forgotten", t.name(), word(d.side, from));
        else Notify.newsAll(server, RivalCities.members(server, t), good ? Notify.Tone.NEWS : Notify.Tone.DANGER, "civ.name.known", t.name(), word(d.side, to));
    }

    private static void put(MinecraftServer server, UUID town, TownName n) {
        TownSavedData towns = TownSavedData.get(server);
        Data.get(server).update(all -> {
            Map<UUID, TownName> next = new HashMap<>(all);
            next.keySet().removeIf(id -> towns.get(id).isEmpty()); // a town that is gone is spoken of no more
            next.put(town, n);
            return Map.copyOf(next);
        });
    }

    private static Component word(Side s, int level) {
        return Notify.text("civ.name.word." + TownName.word(s, level));
    }

    /** What a town is known for in words, the strongest first: "merciful, faithless". Empty if for nothing yet. */
    public static String known(MinecraftServer server, UUID town) {
        return String.join(", ", of(server, town).known().stream().map(w -> Notify.text("civ.name.word." + w).getString()).toList());
    }

    // ---- what a city's ruler and lords make of it ------------------------------------------------------------------------

    /** What the name does to a city's relation to the town, for its card; empty if its ruler doesn't care for what is said. */
    static Optional<RivalCityRules.Modifier> modifier(MinecraftServer server, RivalCity c, Town t) {
        TownName n = of(server, t.id());
        int by = n.moves(c.trait());
        return by == 0 ? Optional.empty() : Side.of(c.trait()).map(s -> new RivalCityRules.Modifier("You are known as " + word(s, n.level(s)).getString(), by));
    }

    /** What a ruler or lord says of the name when they meet somebody of the town. */
    public static Optional<Component> lord(MinecraftServer server, RivalCity c, Town t) {
        int by = of(server, t.id()).moves(c.trait());
        return by == 0 ? Optional.empty() : Side.of(c.trait()).map(s -> Notify.text("civ.name.lord." + s.id() + (by > 0 ? ".likes" : ".minds"), t.name()));
    }

    // ---- what the four voices of a city make of it -------------------------------------------------------------------------

    private static Optional<Voice> voice(RivalCity c, Voice.Role r) {
        return c.roster().voices().stream().filter(v -> v.role() == r).findFirst();
    }

    static int moves(MinecraftServer server, RivalCity c, Town t, Voice.Role r) {
        return voice(c, r).map(of(server, t.id())::moves).orElse(0);
    }

    /** What a voice says of the name when somebody of the town turns to them. */
    static Optional<Component> remark(MinecraftServer server, RivalCity c, Town t, Voice.Role r) {
        TownName n = of(server, t.id());
        return voice(c, r).flatMap(v -> n.remarks(v)).map(x -> Notify.text("civ.name.voice." + x.id() + (n.pleases(x) > 0 ? ".likes" : ".minds"), t.name()));
    }

    /** What sort of person a voice is, so that a player knows what would please them. */
    static Optional<Component> admires(RivalCity c, Voice.Role r) {
        return voice(c, r).filter(v -> v.tempers().size() == 2).map(v -> {
            List<Component> w = v.tempers().stream().<Component>map(x -> Notify.text("civ.name.temper." + x.id())).toList();
            return Notify.text("civ.name.admires", w.get(0), w.get(1));
        });
    }

    /** {@code first}, and then {@code more} if there is any. */
    public static Component said(Component first, Optional<Component> more) {
        return more.<Component>map(m -> Component.empty().append(first).append(" ").append(m)).orElse(first);
    }

    // ---- for tests ---------------------------------------------------------------------------------------------------------

    public static void forTestsPut(MinecraftServer server, UUID town, TownName n) {
        put(server, town, n);
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        Map<UUID, TownName> all = Data.get(server).get();
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, all).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(all::equals).isPresent();
    }
}
