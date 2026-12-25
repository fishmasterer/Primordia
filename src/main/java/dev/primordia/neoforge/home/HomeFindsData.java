package dev.primordia.neoforge.home;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.home.HomeFindBook;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Map;

/**
 * World data {@code primordia_home_finds}: what each player and tribe has done at each find on the home world, the
 * day each heap's giant fell and each nest went quiet, and where the old camps were put ({@link HomeFindBook}).
 */
public final class HomeFindsData extends WorldStore<HomeFindBook> {
    public static final String NAME = "primordia_home_finds";

    private static final Codec<HomeFindBook.Find> FIND = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.INT), "Players", Map.of()).forGetter(HomeFindBook.Find::players),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.INT), "Tribes", Map.of()).forGetter(HomeFindBook.Find::tribes),
            WorldCodecs.field(Codec.LONG, "Fell", -1L).forGetter(HomeFindBook.Find::fell),
            WorldCodecs.field(Codec.LONG, "Quiet", -1L).forGetter(HomeFindBook.Find::quiet)
    ).apply(i, HomeFindBook.Find::new));

    private static final Codec<HomeFindBook.OldCamp> CAMP = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("Key").forGetter(HomeFindBook.OldCamp::key),
            Codec.STRING.fieldOf("Dim").forGetter(HomeFindBook.OldCamp::dim),
            Codec.INT.fieldOf("X").forGetter(HomeFindBook.OldCamp::x),
            Codec.INT.fieldOf("Y").forGetter(HomeFindBook.OldCamp::y),
            Codec.INT.fieldOf("Z").forGetter(HomeFindBook.OldCamp::z),
            WorldCodecs.byName(HomeFinds.Camp.class).fieldOf("Kind").forGetter(HomeFindBook.OldCamp::kind),
            WorldCodecs.field(Codec.INT, "Turn", 0).forGetter(HomeFindBook.OldCamp::turn)
    ).apply(i, HomeFindBook.OldCamp::new));

    static final Codec<HomeFindBook> CODEC = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, FIND), "Finds", Map.of()).forGetter(HomeFindBook::finds),
            WorldCodecs.field(WorldCodecs.list(CAMP), "Camps", List.of()).forGetter(HomeFindBook::camps)
    ).apply(i, HomeFindBook::new));

    public static final Kind<HomeFindBook, HomeFindsData> KIND = WorldStore.kind(NAME, SaveFormats.HOME_FINDS, CODEC, () -> HomeFindBook.EMPTY, HomeFindsData::new);
    public static final Factory<HomeFindsData> FACTORY = KIND.factory();

    private HomeFindsData(HomeFindBook b) {
        super(KIND, b);
    }

    public static HomeFindsData get(MinecraftServer server) {
        return KIND.get(server);
    }
}
