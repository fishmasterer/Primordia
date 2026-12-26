package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * How guards fight, on both sides (civilization-win-routes.md section 5): a rival city's defenders and a player
 * town's own guards follow the same rules, so a raid on your town is a siege turned around. Pure.
 */
public final class GuardRules {
    private GuardRules() {}

    /** What a guard does, set by the token hung on its post (5.1). */
    public enum Kit {
        /** A shield on the post: high health, slow, holds a doorway or gateway and knocks attackers back. */
        WARDEN("Warden", 1.5, 0.8, 0.85),
        /** A bow or crossbow: only on a wall or tower post; 16-block range, weak up close; ducks when a catapult hits. */
        WATCHER("Watcher", 0.8, 1.0, 1.0),
        /** Nothing on the post: fights with its species' own parts, fast, roams inside the walls. */
        BRAWLER("Brawler", 1.0, 1.0, 1.2);

        public final String displayName;
        /** Multipliers on the species' health, damage and speed. */
        public final double health, damage, speed;

        Kit(String displayName, double health, double damage, double speed) {
            this.displayName = displayName;
            this.health = health;
            this.damage = damage;
            this.speed = speed;
        }
    }

    /**
     * A besieged city's defenders wind up every blow, so they land fewer, and those can be dodged: each does this much more,
     * which keeps a siege about as hard as when they struck without warning. Not a Watcher's arrows.
     */
    public static final double SIEGE_BLOW = 1.4;
    /** The most one blow of a defender does to a player before armour, whatever its move: half a player's health. */
    public static final double SIEGE_BLOW_MOST = 10;

    /** What hangs on a post. */
    public enum Token { SHIELD, BOW, NONE }

    /** The kit a token gives; a bow off a wall or tower post makes a brawler (5.1: watchers only work up high). */
    public static Kit kit(Token token, boolean highPost) {
        return switch (token) {
            case SHIELD -> Kit.WARDEN;
            case BOW -> highPost ? Kit.WATCHER : Kit.BRAWLER;
            case NONE -> Kit.BRAWLER;
        };
    }

    /**
     * Which post each guard takes, or -1 for none: first the guards whose own kind is what a post asks for, then whoever is
     * next, so that every post has a guard while there are any. {@code own} is a guard's kind, empty if it fights as its post says.
     */
    public static List<Integer> places(List<Kit> posts, List<Optional<Kit>> own) {
        List<Integer> out = new ArrayList<>(java.util.Collections.nCopies(own.size(), -1));
        List<Integer> open = new ArrayList<>();
        for (int p = 0; p < posts.size(); p++) {
            int who = -1;
            for (int g = 0; g < own.size() && who < 0; g++) if (out.get(g) < 0 && own.get(g).filter(posts.get(p)::equals).isPresent()) who = g;
            if (who < 0) open.add(p);
            else out.set(who, p);
        }
        for (int g = 0, next = 0; g < own.size() && next < open.size(); g++) if (out.get(g) < 0) out.set(g, open.get(next++));
        return out;
    }

    /** A guard's states (5.2). */
    public enum State { POST, ALARM, ENGAGE, FALL_BACK, DOWNED, RECOVER }

    /** Leash from the post: at peace, and on alarm (5.2). */
    public static final int LEASH = 12, ALARM_LEASH = 24;
    public static final int WATCHER_RANGE = 16;
    /** Most guards on one attacker (5.2: no dogpile). */
    public static final int MAX_ON_ONE = 3;
    /** Health share at which a guard falls back a line. */
    public static final double FALL_BACK_AT = 0.30;
    /** A downed guard gets up at its barracks after this many ticks (40 s), at half health, once (4.5). */
    public static final int RECOVER_TICKS = 800;
    public static final double RECOVER_HEALTH = 0.5;
    /** Ticks a catapult hit makes a wall post's watcher duck (4.3: 8 s). */
    public static final int DUCK_TICKS = 160;
    /** Minutes anyone who attacks stays fair game (section 9.1 item 4). */
    public static final int FAIR_GAME_TICKS = 5 * 60 * 20;

    public static int leash(boolean alarm) {
        return alarm ? ALARM_LEASH : LEASH;
    }

    /** The lines of a defence, outermost first. A guard falling back moves one line in. */
    public enum Line { WALL, GATE, SQUARE, BELL }

    public static Line fallBack(Line from) {
        return from == Line.BELL ? Line.BELL : Line.values()[from.ordinal() + 1];
    }

    public static boolean fallsBack(double health, double max) {
        return max > 0 && health / max <= FALL_BACK_AT;
    }

    /** What an attacker is doing, for target priority (5.2 rule 3). */
    public enum Doing { WORKING_OBJECTIVE, CREWING_VEHICLE, FIGHTING }

    /** One attacker a guard could pick. {@code protectedPlayer}: never a target (section 8 fix 5). */
    public record Foe(UUID id, Doing doing, double distance, boolean protectedPlayer) {}

    /**
     * The attacker a guard takes: whoever works the gate, winch or bell, then a vehicle's crew, then the nearest;
     * never a protected player, and never one already taken by {@link #MAX_ON_ONE} guards.
     */
    public static Optional<Foe> pick(List<Foe> foes, Map<UUID, Integer> takenBy) {
        List<Foe> open = new ArrayList<>();
        for (Foe f : foes) if (!f.protectedPlayer() && takenBy.getOrDefault(f.id(), 0) < MAX_ON_ONE) open.add(f);
        return open.stream().min(Comparator.comparingInt((Foe f) -> f.doing().ordinal()).thenComparingDouble(Foe::distance));
    }

    // ---- garrisons ----------------------------------------------------------------------------------------------

    /** A garrison split between the lines it holds: thirds between wall, gate and square (4.5); no wall, all square. */
    public record Split(int wall, int gate, int square) {
        public int total() {
            return wall + gate + square;
        }
    }

    public static Split split(int guards, boolean walled) {
        if (guards <= 0) return new Split(0, 0, 0);
        if (!walled) return new Split(0, 0, guards);
        int third = guards / 3, rest = guards - 2 * third;
        return new Split(third, third, rest); // the square keeps the remainder
    }

    /** Guards that stand down because the city already likes the attackers: one per 25 loyalty (4.5). */
    public static final int STAND_DOWN_PER = 25;

    public static int standingDown(int loyalty, int guards) {
        return Math.min(guards, Math.max(0, loyalty) / STAND_DOWN_PER);
    }

    /** The militia that joins the rally: half the garrison's number, at half health and half strength (4.5 step 5). */
    public static int militia(int garrison) {
        return garrison / 2;
    }

    /** Guards a war party may bring (4.2), and the Martial town style's extra one (4.7). */
    public static final int WAR_PARTY = 6, WAR_PARTY_MARTIAL = 7, VEHICLES = 3;
}
