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
 * Primordia's own teams, kept without scoreboard commands. A player forms or joins a team with a handshake on
 * another player (an invite: sneak and right-click them with an empty hand), who answers with one back within {@link #INVITE_TICKS}.
 * A team needs at least two members: one left alone is dissolved. Invites are not saved, teams are.
 * <p>Each team has a name and a leader. The leader is whoever first offered the handshake; they can rename the team,
 * pass the lead to someone else and remove members, and only they bring in a new player: a handshake between a
 * member and a player without a team does nothing ({@link Result#NOT_LEADER}, {@link Result#ASK_LEADER}). When the leader leaves, the longest-standing member leads.
 */
public final class TeamRoster {
    /** How long an invite waits for an answer (60 seconds). */
    public static final long INVITE_TICKS = 1200;
    public static final int DEFAULT_MAX_SIZE = 8;
    /** Longest team name, in characters. */
    public static final int MAX_NAME = 24;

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
        SELF,
        /** You are on a team you don't lead: only its leader brings in a new player. */
        NOT_LEADER,
        /** They are on a team they don't lead: shake hands with its leader to join. */
        ASK_LEADER,
        /** Towns the two of you (or your teammates) lead are at war: make peace first. Decided outside the roster. */
        AT_WAR
    }

    private record Invite(UUID from, UUID to, long expires) {}

    private final Map<UUID, Set<UUID>> teams = new HashMap<>();
    private final Map<UUID, UUID> teamOf = new HashMap<>();
    private final List<Invite> invites = new ArrayList<>();
    private final Map<UUID, String> names = new HashMap<>();
    private final Map<UUID, UUID> leaders = new HashMap<>();

    /** Uses a charm: invites {@code to}, or accepts if {@code to} had already invited {@code from}. */
    public Result invite(UUID from, UUID to, long now, int maxSize) {
        if (from.equals(to)) return Result.SELF;
        if (allied(from, to)) return Result.ALREADY_TEAMMATES;
        UUID a = teamOf.get(from), b = teamOf.get(to);
        if (a != null && b != null) return Result.BOTH_IN_TEAMS;
        if (a != null && !from.equals(leaders.get(a))) return Result.NOT_LEADER;
        if (b != null && !to.equals(leaders.get(b))) return Result.ASK_LEADER;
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
        add(team, to); // the one who invited first is listed first, and leads a new team
        add(team, from);
        leaders.putIfAbsent(team, to);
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
            names.remove(team);
            leaders.remove(team);
        } else if (player.equals(leaders.get(team))) {
            leaders.put(team, members.iterator().next()); // the longest-standing member takes the lead
        }
        return rest;
    }

    /** The leader removes {@code target} from the team. Returns the members left, or empty if not allowed. */
    public Optional<Set<UUID>> kick(UUID by, UUID target) {
        if (by.equals(target) || !isLeader(by) || !allied(by, target)) return Optional.empty();
        return Optional.of(leave(target));
    }

    /** The leader hands the lead to a teammate. False if {@code by} doesn't lead or {@code target} isn't on the team. */
    public boolean promote(UUID by, UUID target) {
        if (by.equals(target) || !isLeader(by) || !allied(by, target)) return false;
        leaders.put(teamOf.get(by), target);
        return true;
    }

    /** The leader names the team. The name is trimmed and cut to {@link #MAX_NAME}; a blank name clears it. */
    public boolean rename(UUID by, String name) {
        if (!isLeader(by)) return false;
        String clean = cleanName(name);
        if (clean.isEmpty()) names.remove(teamOf.get(by));
        else names.put(teamOf.get(by), clean);
        return true;
    }

    /** A name as it would be saved: printable characters only, trimmed, at most {@link #MAX_NAME} long. */
    public static String cleanName(String name) {
        if (name == null) return "";
        StringBuilder b = new StringBuilder();
        name.codePoints().filter(c -> c >= 0x20 && c != 0x7F && c != 0xA7).forEach(b::appendCodePoint); // § is a format code
        String t = b.toString().trim().replaceAll("\\s+", " ");
        return t.length() > MAX_NAME ? t.substring(0, MAX_NAME).trim() : t;
    }

    public boolean isLeader(UUID player) {
        UUID t = teamOf.get(player);
        return t != null && player.equals(leaders.get(t));
    }

    /** The leader of the player's team, if they have one. */
    public Optional<UUID> leaderOf(UUID player) {
        UUID t = teamOf.get(player);
        return t == null ? Optional.empty() : Optional.ofNullable(leaders.get(t));
    }

    /** The name the player's team was given, or empty if none (or no team). */
    public Optional<String> nameOf(UUID player) {
        UUID t = teamOf.get(player);
        return t == null ? Optional.empty() : Optional.ofNullable(names.get(t));
    }

    /** A team's name and leader by team id, for saving. */
    public Optional<String> teamName(UUID team) { return Optional.ofNullable(names.get(team)); }

    public Optional<UUID> teamLeader(UUID team) { return Optional.ofNullable(leaders.get(team)); }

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
        restore(id, members, null, null);
    }

    /** Restores a saved team with its name and leader; a missing or departed leader falls to the first member. */
    public void restore(UUID id, List<UUID> members, String name, UUID leader) {
        List<UUID> fresh = members.stream().filter(m -> !teamOf.containsKey(m)).distinct().toList();
        if (fresh.size() < 2 || teams.containsKey(id)) return;
        for (UUID m : fresh) add(id, m);
        leaders.put(id, leader != null && fresh.contains(leader) ? leader : fresh.get(0));
        String clean = cleanName(name);
        if (!clean.isEmpty()) names.put(id, clean);
    }

    private void add(UUID team, UUID player) {
        teams.computeIfAbsent(team, k -> new LinkedHashSet<>()).add(player);
        teamOf.put(player, team);
    }
}
