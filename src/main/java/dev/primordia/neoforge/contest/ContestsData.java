package dev.primordia.neoforge.contest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.contest.Contest;
import dev.primordia.core.contest.Contests;
import dev.primordia.core.contest.Fighter;
import dev.primordia.core.weapon.Quality;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.weapon.WeaponsData;
import net.minecraft.server.MinecraftServer;

import java.util.Map;

/** World data {@code primordia_contests}: the {@link Contests}. A championship is kept whole from its announcement on, so its prize never changes. */
public final class ContestsData extends WorldStore<Contests> {
    public static final String NAME = "primordia_contests";

    private static final Codec<Fighter> FIGHTER = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("Name").forGetter(Fighter::name),
            WorldCodecs.field(Codec.STRING, "From", "").forGetter(Fighter::from),
            WorldCodecs.UUID.fieldOf("Species").forGetter(Fighter::species),
            WorldCodecs.field(Codec.INT, "Grade", 1).forGetter(Fighter::grade)
    ).apply(i, Fighter::new));

    public static final Codec<Contest> CONTEST = RecordCodecBuilder.<Contest>create(i -> i.group(
            WeaponsData.DESIGN.fieldOf("Prize").forGetter(Contest::prize),
            WorldCodecs.field(WorldCodecs.byId(Quality::byId, Quality::id, "quality"), "Quality", Quality.PLAIN).forGetter(Contest::quality),
            Codec.list(FIGHTER).fieldOf("Rivals").forGetter(Contest::rivals),
            WorldCodecs.field(Codec.LONG, "Seed", 0L).forGetter(Contest::seed)
    ).apply(i, Contest::new)).validate(c -> c.whole() ? com.mojang.serialization.DataResult.success(c) : com.mojang.serialization.DataResult.error(() -> "a draw of " + c.rivals().size()));

    private static final Codec<Contests.Entry> ENTRY = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.optional(CONTEST, "Open").forGetter(Contests.Entry::open),
            WorldCodecs.field(Codec.LONG, "Next", 0L).forGetter(Contests.Entry::next)
    ).apply(i, Contests.Entry::new));

    public static final Codec<Contests> CODEC = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, ENTRY, () -> SaveBackups.skipped(NAME)), "Chiefs", Map.of()).forGetter(Contests::entries)
    ).apply(i, Contests::new));

    public static final Kind<Contests, ContestsData> KIND = WorldStore.kind(NAME, SaveFormats.CONTESTS, CODEC, () -> Contests.EMPTY, ContestsData::new);
    public static final Factory<ContestsData> FACTORY = KIND.factory();

    private ContestsData(Contests contests) { super(KIND, contests); }

    static ContestsData get(MinecraftServer server) { return KIND.get(server); }
}
