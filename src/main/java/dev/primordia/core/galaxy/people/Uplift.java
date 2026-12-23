package dev.primordia.core.galaxy.people;

/**
 * A Monolith at work on a planet's people (docs/planet-peoples.md, "Monoliths"), Spore's own: it carries a camp or a
 * city all the way to an empire. Kept with the people it raises, also once it is done.
 *
 * @param team  the key of the town, team or player that set it down, or "" when none is at work
 * @param camp  the camp it raises or raised to a city, or -1 when it was set down by a city that was always one
 * @param city  the city it raises, or -1 while that is still a camp
 * @param x     where the Monolith stands
 * @param dawns dawns it has worked: only those one of its team was in the star system for
 * @param done  whether its people have an empire
 * @param away  dawns in a row that somebody was in the star system for and nobody of its team was
 * @param lapsed the team whose Monolith stopped by itself and who has yet to be told, or ""
 */
public record Uplift(String team, int camp, int city, int x, int y, int z, int dawns, boolean done, int away, String lapsed) {
    /** No Monolith. */
    public static final Uplift NONE = new Uplift("", -1, -1, 0, 0, 0, 0, false, 0, "");

    public boolean none() {
        return team.isEmpty();
    }

    /** Whether it is at work: set down, and its people not yet in space. */
    public boolean rising() {
        return !none() && !done;
    }

    /** The same once its Monolith was taken away: nobody raises these people now, but a camp that became a city is one. */
    Uplift stopped() {
        return new Uplift("", camp, city, 0, 0, 0, 0, false, 0, lapsed);
    }

    /** The same once its team stayed away too long: it stands there still, for anybody to take up. */
    Uplift lapse() {
        return new Uplift("", camp, city, x, y, z, 0, false, 0, team);
    }

    Uplift awayFor(int dawnsAway) {
        return new Uplift(team, camp, city, x, y, z, dawns, done, dawnsAway, lapsed);
    }

    /** The same, its team having heard that it stopped. */
    public Uplift told() {
        return new Uplift(team, camp, city, x, y, z, dawns, done, away, "");
    }

    /** Whether a Monolith stands here, at work or not. */
    public boolean stands(int bx, int by, int bz) {
        return x == bx && y == by && z == bz && (!none() || x != 0 || y != 0 || z != 0);
    }

    public Uplift with(int city, int dawns, boolean done) {
        return new Uplift(team, camp, city, x, y, z, dawns, done, away, lapsed);
    }

    /** Whether a camp has become a city: its fire and huts are under that now. */
    public boolean grown(int c) {
        return camp == c && city >= 0;
    }
}
