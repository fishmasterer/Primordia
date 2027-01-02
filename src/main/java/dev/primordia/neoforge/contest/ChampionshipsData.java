package dev.primordia.neoforge.contest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.contest.BodyClass;
import dev.primordia.core.contest.Championship;
import dev.primordia.core.contest.GuestRules.Guest;
import dev.primordia.core.people.Contest;
import dev.primordia.core.weapon.CarvingRules.Prize;
import dev.primordia.core.weapon.Quality;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.weapon.WeaponsData;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** World data {@code primordia_championships}: what goes on in the cities' colosseums. A championship is kept whole from the day it opens, so its prize never changes. */
public final class ChampionshipsData extends WorldStore<ChampionshipsData.Kept> {
    public static final String NAME = "primordia_championships";

    /**
     * @param open      the championship each city holds now
     * @param won       how many each player has won, which lowers what a bet pays
     * @param practised the day each player was last paid for a practice fight
     * @param bets      what each player who is in one now has put on themselves: theirs again if the game stops before it is decided
     * @param day       the day the cities last thought about opening one
     */
    public record Kept(Map<UUID, Championship> open, Map<UUID, Integer> won, Map<UUID, Long> practised, Map<UUID, Integer> bets, long day) {
        static final Kept NONE = new Kept(Map.of(), Map.of(), Map.of(), Map.of(), -1);

        public Kept {
            open = Map.copyOf(open);
            won = Map.copyOf(won);
            practised = Map.copyOf(practised);
            bets = Map.copyOf(bets);
        }

        Kept opened(Championship c) { return new Kept(WorldCodecs.with(open, c.city(), c), won, practised, bets, day); }

        Kept closed(UUID city) { return new Kept(WorldCodecs.without(open, city), won, practised, bets, day); }

        Kept champion(UUID player) { return new Kept(open, WorldCodecs.with(won, player, won.getOrDefault(player, 0) + 1), practised, bets, day); }

        Kept paid(UUID player, long on) { return new Kept(open, won, WorldCodecs.with(practised, player, on), bets, day); }

        Kept bet(UUID player, int put) { return new Kept(open, won, practised, WorldCodecs.with(bets, player, bets.getOrDefault(player, 0) + put), day); }

        Kept decided(UUID player) { return new Kept(open, won, practised, WorldCodecs.without(bets, player), day); }

        Kept thought(long on) { return new Kept(open, won, practised, bets, on); }
    }

    private static final Codec<Prize> PRIZE = RecordCodecBuilder.create(i -> i.group(
            WeaponsData.DESIGN.fieldOf("Design").forGetter(Prize::design),
            WorldCodecs.field(WorldCodecs.byId(Quality::byId, Quality::id, "quality"), "Quality", Quality.PLAIN).forGetter(Prize::quality)
    ).apply(i, Prize::new));

    private static final Codec<Guest> GUEST = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Owner").forGetter(Guest::owner),
            WorldCodecs.flag("Told").forGetter(Guest::told),
            WorldCodecs.UUID.fieldOf("Id").forGetter(Guest::id),
            Codec.STRING.fieldOf("Name").forGetter(Guest::name),
            WorldCodecs.field(Codec.STRING, "From", "").forGetter(Guest::from),
            GenomeCodecs.GENOME.fieldOf("Body").forGetter(Guest::body)
    ).apply(i, Guest::new));

    public static final Codec<Championship> CHAMPIONSHIP = RecordCodecBuilder.<Championship>create(i -> i.group(
            WorldCodecs.UUID.fieldOf("City").forGetter(Championship::city),
            WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(Championship::day),
            PRIZE.fieldOf("Prize").forGetter(Championship::prize),
            WorldCodecs.field(Codec.INT, "Lords", 0).forGetter(Championship::lords),
            Codec.list(ContestsData.FIGHTER).fieldOf("Rivals").forGetter(Championship::rivals),
            WorldCodecs.field(Codec.LONG, "Seed", 0L).forGetter(Championship::seed),
            WorldCodecs.unless(WorldCodecs.byId(Contest::byId, Contest::id, "contest"), "Contest", Contest.FIGHT).forGetter(Championship::contest),
            WorldCodecs.optional(WorldCodecs.byId(BodyClass::byId, BodyClass::id, "class"), "Class").forGetter(Championship::held),
            WorldCodecs.unless(WorldCodecs.list(GUEST), "Guests", List.of()).forGetter(Championship::guests)
    ).apply(i, Championship::new)).validate(c -> c.whole() ? DataResult.success(c) : DataResult.error(() -> "a championship of " + c.rivals().size()));

    static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, CHAMPIONSHIP, () -> SaveBackups.skipped(NAME)), "Open", Map.of()).forGetter(Kept::open),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.INT, () -> SaveBackups.skipped(NAME)), "Won", Map.of()).forGetter(Kept::won),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.LONG, () -> SaveBackups.skipped(NAME)), "Practised", Map.of()).forGetter(Kept::practised),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.INT, () -> SaveBackups.skipped(NAME)), "Bets", Map.of()).forGetter(Kept::bets),
            WorldCodecs.field(Codec.LONG, "Day", -1L).forGetter(Kept::day)
    ).apply(i, Kept::new));

    public static final Kind<Kept, ChampionshipsData> KIND = WorldStore.kind(NAME, SaveFormats.CHAMPIONSHIPS, CODEC, () -> Kept.NONE, ChampionshipsData::new);
    public static final Factory<ChampionshipsData> FACTORY = KIND.factory();

    private ChampionshipsData(Kept k) { super(KIND, k); }

    static ChampionshipsData get(MinecraftServer server) { return KIND.get(server); }
}
