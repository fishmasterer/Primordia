package dev.primordia.core.team;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Primordia's own teams, kept without scoreboard commands. A player forms or joins a team by using a Kinship
 * Charm on another player (an invite), who answers by using a charm back on them within {@link #INVITE_TICKS}.
 * A team needs at least two members: one left alone is dissolved. Invites are not saved, teams are.
 */
public final class TeamRoster {
    /** How long an invite waits for an answer (60 seconds). */
    public static final long INVITE_TICKS = 1200;
    public static final int DEFAULT_MAX_SIZE = 8;

    public enum Result {
        /** An invite was sent and waits for the other player to answer. */
        INVITED,
        /** The other player had already invited you: you are now teammates. */
        JOINED,
        /** You are already on the same team. */
        ALREADY_TEAMMATES,
        /** You are each on a different team: one of you has to leave first. */
        BOTH_IN_TEAMS,
        /** The team that would grow is at the size cap. */
        TEAM_FULL,
        /** You can't invite yourself. */
        SELF
    }

    private record Invite(UUID from, UUID to, long expires) {}

    private final Map<UUID, Set<UUID>> teams = new HashMap<>();
    private final Map<UUID, UUID> teamOf = new HashMap<>();
    private final List<Invite> invites = new ArrayList<>();

    /** Uses a charm: invites {@code to}, or accepts if {@code to} had already invited {@code from}. */
    public Result invite(UUID from, UUID to, long now, int maxSize) {
        if (from.equals(to)) return Result.SELF;
        if (allied(from, to)) return Result.ALREADY_TEAMMATES;
        UUID a = teamOf.get(from), b = teamOf.get(to);
        if (a != null && b != null) return Result.BOTH_IN_TEAMS;
        UUID existing = a != null ? a : b;
        if (existing != null && teams.get(existing).size() >= maxSize) return Result.TEAM_FULL;
        if (maxSize < 2) return Result.TEAM_FULL;
        invites.removeIf(i -> i.expires <= now);
        boolean answered = invites.removeIf(i -> i.from.equals(to) && i.to.equals(from));
        if (!answered) {
            invites.removeIf(i -> i.from.equals(from) && i.to.equals(to));
            invites.add(new Invite(from, to, now + INVITE_TICKS));
            return Result.INVITED;
        }
        UUID team = existing != null ? existing : UUID.randomUUID();
        add(team, to); // the one who invited first is listed first
        add(team, from);
        return Result.JOINED;
    }

    /** True if {@code from} has an invite to {@code to} still waiting at {@code now}. */
    public boolean hasInvite(UUID from, UUID to, long now) {
        return invites.stream().anyMatch(i -> i.from.equals(from) && i.to.equals(to) && i.expires > now);
    }

    /** Leaves the player's team. Returns the teammates left behind (empty if they had no team). */
    public Set<UUID> leave(UUID player) {
        UUID team = teamOf.remove(player);
        invites.removeIf(i -> i.from.equals(player) || i.to.equals(player));
        if (team == null) return Set.of();
        Set<UUID> members = teams.get(team);
        members.remove(player);
        Set<UUID> rest = Set.copyOf(members);
        if (members.size() < 2) {
            for (UUID m : members) teamOf.remove(m);
            teams.remove(team);
        }
        return rest;
    }

    public boolean allied(UUID a, UUID b) {
        if (a == null || b == null) return false;
        if (a.equals(b)) return true;
        UUID t = teamOf.get(a);
        return t != null && t.equals(teamOf.get(b));
    }

    public Optional<UUID> teamOf(UUID player) {
        return Optional.ofNullable(teamOf.get(player));
    }

    /** The player's team members, themselves included, in join order (just them if they have no team). */
    public List<UUID> membersWith(UUID player) {
        UUID t = teamOf.get(player);
        return t == null ? List.of(player) : List.copyOf(teams.get(t));
    }

    /** Every team, for saving. */
    public Map<UUID, List<UUID>> teams() {
        Map<UUID, List<UUID>> out = new HashMap<>();
        teams.forEach((id, m) -> out.put(id, List.copyOf(m)));
        return Collections.unmodifiableMap(out);
    }

    /** Restores a saved team. Players already on a team keep their first one; teams under two are dropped. */
    public void restore(UUID id, List<UUID> members) {
        List<UUID> fresh = members.stream().filter(m -> !teamOf.containsKey(m)).distinct().toList();
        if (fresh.size() < 2 || teams.containsKey(id)) return;
        for (UUID m : fresh) add(id, m);
    }

    /** A copy that changes independently of this one. */
    public TeamRoster copy() {
        TeamRoster out = new TeamRoster();
        teams.forEach((id, m) -> out.teams.put(id, new LinkedHashSet<>(m)));
        out.teamOf.putAll(teamOf);
        out.invites.addAll(invites);
        return out;
    }

    private void add(UUID team, UUID player) {
        teams.computeIfAbsent(team, k -> new LinkedHashSet<>()).add(player);
        teamOf.put(player, team);
    }
}
