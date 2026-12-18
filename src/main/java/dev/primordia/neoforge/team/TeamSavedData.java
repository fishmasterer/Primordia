package dev.primordia.neoforge.team;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.team.TeamRoster;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The world's Primordia teams (data/primordia_teams.dat in the overworld), plus each member's last known name and level. */
public final class TeamSavedData extends WorldStore<TeamSavedData.Book> {
    public static final String NAME = "primordia_teams";

    /** The teams (with their open invites, which are not saved) and what was last seen of each player. */
    public static final class Book {
        final TeamRoster roster;
        final Map<UUID, String> names;
        final Map<UUID, Integer> levels;

        Book(TeamRoster roster, Map<UUID, String> names, Map<UUID, Integer> levels) {
            this.roster = roster;
            this.names = names;
            this.levels = levels;
        }

        public TeamRoster roster() {
            return roster;
        }

        Book copy() {
            return new Book(roster.copy(), new HashMap<>(names), new HashMap<>(levels));
        }
    }

    private record Team(UUID id, List<UUID> members) {}

    private record Known(UUID id, String name, int level) {}

    private record Saved(List<Team> teams, List<Known> known) {}

    private static final Codec<Team> TEAM = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Id").forGetter(Team::id),
            WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID), "Members", List.of()).forGetter(Team::members)
    ).apply(i, Team::new));

    private static final Codec<Known> KNOWN = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Id").forGetter(Known::id),
            WorldCodecs.field(Codec.STRING, "Name", "").forGetter(Known::name),
            WorldCodecs.field(Codec.INT, "Level", 0).forGetter(Known::level)
    ).apply(i, Known::new));

    /** {@code Teams} with their members, and {@code Known}: the name and level of each player now on a team. */
    static final Codec<Book> CODEC = RecordCodecBuilder.<Saved>create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(TEAM), "Teams", List.of()).forGetter(Saved::teams),
            WorldCodecs.field(WorldCodecs.list(KNOWN), "Known", List.of()).forGetter(Saved::known)
    ).apply(i, Saved::new)).xmap(TeamSavedData::read, TeamSavedData::write);

    public static final Kind<Book, TeamSavedData> KIND = WorldStore.kind(NAME, SaveFormats.TEAMS, CODEC,
            () -> new Book(new TeamRoster(), new HashMap<>(), new HashMap<>()), TeamSavedData::new).copyOnWrite(Book::copy);
    public static final Factory<TeamSavedData> FACTORY = KIND.factory();

    private TeamSavedData(Book book) {
        super(KIND, book);
    }

    private static Book read(Saved s) {
        Book b = new Book(new TeamRoster(), new HashMap<>(), new HashMap<>());
        for (Team t : s.teams()) b.roster.restore(t.id(), t.members());
        for (Known k : s.known()) {
            b.names.put(k.id(), k.name());
            b.levels.put(k.id(), k.level());
        }
        return b;
    }

    private static Saved write(Book b) {
        List<Team> teams = new ArrayList<>();
        List<Known> known = new ArrayList<>();
        b.roster.teams().forEach((id, members) -> {
            teams.add(new Team(id, members));
            for (UUID m : members) known.add(new Known(m, b.names.getOrDefault(m, "?"), b.levels.getOrDefault(m, 1)));
        });
        return new Saved(teams, known);
    }
}
