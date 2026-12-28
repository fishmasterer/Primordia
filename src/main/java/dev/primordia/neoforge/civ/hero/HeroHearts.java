package dev.primordia.neoforge.civ.hero;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroHeart;
import dev.primordia.core.civ.hero.HeroHeart.Temper;
import dev.primordia.core.civ.rival.TownName.Deed;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * Heroes judge what their player's town does ({@link HeroHeart}, docs/hero-hearts.md). Deeds come from
 * {@link dev.primordia.neoforge.civ.rival.TownNames#did}, and what a hero has to say reaches their player when they are next on.
 */
public final class HeroHearts {
    private HeroHearts() {}

    private static final Codec<Temper> TEMPER = named(Temper::byId, Temper::id);
    private static final Codec<Deed> DEED = named(Deed::byId, Deed::id);

    static final Codec<HeroHeart> CODEC = RecordCodecBuilder.create(i -> i.group(
            TEMPER.fieldOf("Temper").forGetter(HeroHeart::temper),
            WorldCodecs.field(Codec.INT, "Feels", 0).forGetter(HeroHeart::feels),
            DEED.optionalFieldOf("Says").forGetter(HeroHeart::says),
            WorldCodecs.field(Codec.LONG, "Spoke", HeroHeart.NEVER).forGetter(HeroHeart::spoke),
            WorldCodecs.field(Codec.LONG, "Until", HeroHeart.NEVER).forGetter(HeroHeart::until),
            WorldCodecs.field(Codec.LONG, "Doubts", HeroHeart.NEVER).forGetter(HeroHeart::doubts),
            WorldCodecs.field(Codec.LONG, "Warned", HeroHeart.NEVER).forGetter(HeroHeart::warned),
            WorldCodecs.field(Codec.BOOL, "Leaves", false).forGetter(HeroHeart::leaves),
            WorldCodecs.field(Codec.BOOL, "Heard", true).forGetter(HeroHeart::heard)
    ).apply(i, HeroHeart::new));

    private static <E> Codec<E> named(Function<String, Optional<E>> byId, Function<E, String> id) {
        return Codec.STRING.comapFlatMap(s -> byId.apply(s).map(DataResult::success).orElseGet(() -> DataResult.error(() -> "unknown: " + s)), id);
    }

    private static List<Hero> of(MinecraftServer server, UUID town) {
        return Heroes.book(server).heroes().values().stream().filter(h -> RivalCities.townOf(server, h.owner()).filter(t -> t.id().equals(town)).isPresent()).toList();
    }

    /** The day of a player's town. Only days on which one of its people is on count, for feelings, promises and warnings alike. */
    static long day(ServerPlayer p) {
        return RivalCities.townOf(p.server, p.getUUID()).map(t -> Garrisons.day(p.server, t.id())).orElse(0L);
    }

    /** Who of a town's heroes can't bear a deed, by name: those who will still have patience after it, or those who will have had enough. */
    public static List<String> minds(MinecraftServer server, UUID town, Deed d, boolean enough) {
        long day = Garrisons.day(server, town);
        return of(server, town).stream().filter(h -> h.heart().temper().minds(d) < 0 && h.heart().did(d, day, h.hired()).level() == -2 == enough).map(Hero::name).toList();
    }

    private static void change(MinecraftServer server, UUID id, UnaryOperator<HeroHeart> how) {
        Heroes.Data.get(server).update(b -> b.change(id, h -> h.with(how.apply(h.heart()))));
    }

    /** A town did something: the heroes of its people make of it what they will. */
    public static void did(MinecraftServer server, UUID town, Deed d) {
        long day = Garrisons.day(server, town);
        for (Hero h : of(server, town)) {
            HeroHeart now = h.heart().did(d, day, h.hired());
            change(server, h.id(), x -> now);
            ServerPlayer p = server.getPlayerList().getPlayer(h.owner());
            if (p != null && now.level() == 1 && h.heart().level() < 1) Notify.news(p, Notify.Tone.NEWS, "civ.heroes.proud", h.name());
        }
    }

    /** Their player is about: they say what they have to say. */
    static void look(ServerPlayer p, Hero h) {
        HeroHeart e = h.heart();
        if (e.heard()) return;
        e.says().ifPresent(d -> Notify.event(p, "town", "civ.heroes.says", h.name(), words(d)));
        if (e.leaves()) Notify.alert(p, "civ.heroes.goes", h.name());
        else if (e.level() == -2 && e.warned() == HeroHeart.NEVER) Notify.alert(p, h.hired() ? "civ.heroes.warns" : "civ.heroes.sulks", h.name());
        change(p.server, h.id(), x -> x.told(day(p)));
    }

    /** What a hero says of a deed they mind. */
    static net.minecraft.network.chat.Component words(Deed d) {
        return Notify.text("civ.heroes.says." + d.id());
    }

    /** Dawn of a town's day: whoever has had enough goes, once their player has heard it and they are back from whatever they do, and feelings settle a little. */
    static void dawn(MinecraftServer server, UUID town) {
        long day = Garrisons.day(server, town);
        for (Hero h : of(server, town)) {
            if (h.heart().leaves() && h.heart().heard() && (h.duty().kind() == Duty.Kind.NONE || h.duty().kind() == Duty.Kind.GOVERN)) {
                Heroes.leave(server, h);
                ServerPlayer p = server.getPlayerList().getPlayer(h.owner());
                if (p != null) Notify.alert(p, "civ.heroes.gone", h.name());
            } else change(server, h.id(), x -> x.dawn(day));
        }
    }

    /** A player answers what one of theirs had to say: that it won't happen again, or that it had to be done. */
    static void answer(ServerPlayer p, UUID id, boolean promise) {
        long day = day(p);
        if (Heroes.get(p.server, id).filter(h -> h.owner().equals(p.getUUID())).isEmpty()) return;
        change(p.server, id, x -> promise ? x.promised(day) : x.refused());
    }

    // ---- for tests ------------------------------------------------------------------------------------------------------

    public static void forTestsPut(MinecraftServer server, UUID id, HeroHeart heart) {
        change(server, id, x -> heart);
    }
}
