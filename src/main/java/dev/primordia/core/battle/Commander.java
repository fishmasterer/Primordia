package dev.primordia.core.battle;

import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldPlan;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Leads an army: picks its {@link Plan} by the land, both armies as far as its own can see them, and its nature, changes its mind when the
 * battle turns, and says where each group's post is. What a group does there it decides itself ({@link GroupMind}).
 */
public final class Commander {
    /** Ticks between two looks at the plan, how long one is kept, and by how much a new one must be better. */
    static final int LOOK = 100, KEEP = 1800;
    static final double BETTER = 1.2;
    /** The score of a plan that can't be done here, and below which none is worth doing. */
    private static final double CANNOT = -9, LEAST = -5;
    /** Blocks between the line and the shooters behind it, and the reserve. */
    private static final double BEHIND = 6, RESERVE = 24;

    private final Battle battle;
    private final Army army;
    private final Map<Plan, Double> quirks = new EnumMap<>(Plan.class), scores = new EnumMap<>(Plan.class);
    private Plan plan;
    private Plan told;
    private int since, brokeSeen, moved, searched;
    private boolean halfSpent, turned;
    /** Where the middle of the line should be, and which way it faces. */
    double frontX, frontZ, faceX, faceZ;
    /** Where the enemy is, as far as is known. */
    double enemyX, enemyZ;
    private double[][] way;
    private int wayAt, wayMade = -10_000, noBlow;
    private double[] hold;
    private boolean caught;
    /** How far the line is from the nearest enemy it knows of. */
    double gap = 1e9;
    /** Whether the lines have met. */
    boolean met;
    /** Whose turn it is to hold while the others step back. */
    private int backStep;

    Commander(Battle battle, Army army, SplittableRandom luck) {
        this.battle = battle;
        this.army = army;
        for (Plan p : Plan.values()) quirks.put(p, (luck.nextDouble() * 2 - 1) * army.nature.noise());
        faceX = -army.home.x;
        faceZ = -army.home.z;
    }

    public Plan plan() {
        return plan;
    }

    /** What it thought of each plan it knows when it last looked. */
    public Map<Plan, Double> scores() {
        return scores;
    }

    /** A player picks the plan themselves; null leaves it to the captains. */
    public void pick(Plan p) {
        told = p;
        if (p != null) take(p);
    }

    void tick(int now) {
        if (plan != null && now % 20 != army.id) return;
        if (army.broken) return;
        look();
        if (told == null && (plan == null || now % LOOK == army.id)) decide(now);
        steer(now);
        posts();
    }

    // ---- picking a plan ----------------------------------------------------------------------------------------

    private void look() {
        double sx = 0, sz = 0, n = 0;
        for (Group e : army.enemy.groups) if (army.sight.knows(e, battle.now()) && !e.broken) {
            Sight.Seen s = army.sight.of(e);
            double w = e.count() * (e.fast() ? 0.4 : 1);
            sx += s.x() * w;
            sz += s.z() * w;
            n += w;
        }
        if (n > 0) {
            enemyX = sx / n;
            enemyZ = sz / n;
        } else { // nobody in sight: they are where they came from, or nobody would be fighting
            double out = battle.size.between / 2.0 + 10;
            int all = battle.ground.features().size() + 1;
            Group mid = middle();
            // Then wherever there is something to stand on, one after another, till they are found.
            if (mid != null && mid.off(enemyX, enemyZ) < 20 && battle.now() > 600) searched++;
            int at = searched % all;
            enemyX = at == 0 ? army.enemy.home.x * out : battle.ground.features().get(at - 1).x();
            enemyZ = at == 0 ? army.enemy.home.z * out : battle.ground.features().get(at - 1).z();
        }
    }

    private void decide(int now) {
        rate(now);
        Plan best = null;
        for (var e : scores.entrySet()) if (e.getValue() > LEAST && (best == null || e.getValue() > scores.get(best))) best = e.getKey();
        if (plan == null) {
            take(best == null ? standFast() : best);
            return;
        }
        if (best == plan || best == null) return;
        int broke = 0;
        for (Group g : army.groups) if (g.broken || g.standing.isEmpty()) broke++;
        for (Group g : army.enemy.groups) if (g.broken || g.standing.isEmpty()) broke++;
        boolean half = !halfSpent && army.nerve() < 50, side = !turned && sideTurned(now);
        boolean why = broke > brokeSeen || half || side;
        if (now - since < KEEP && !why) return;
        brokeSeen = broke;
        halfSpent |= half;
        turned |= side;
        double old = scores.getOrDefault(plan, 0.0);
        if (scores.get(best) > old + Math.abs(old) * (BETTER - 1)) take(best);
    }

    /** When nothing it knows can be done, such as a herd too small for a ring: they stand where they are, close together. */
    private Plan standFast() {
        for (Plan p : army.nature.knows()) if (p.waits()) return p;
        return Plan.WALL_AND_SHOOT;
    }

    private void take(Plan p) {
        if (p == plan) return;
        plan = p;
        since = battle.now();
        way = null;
        hold = null;
        caught = false;
        gather();
        battle.note(army, "plan", p.displayName);
    }

    /** The front, where the line is now. */
    private void gather() {
        double x = 0, z = 0, n = 0;
        for (Group g : army.groups) if (g.fights() && army.line(g)) {
            x += g.x * g.count();
            z += g.z * g.count();
            n += g.count();
        }
        if (n == 0) return;
        frontX = x / n;
        frontZ = z / n;
    }

    private boolean sideTurned(int now) {
        for (Group e : army.enemy.groups) if (e.fights() && army.sight.of(e).now) {
            double dx = e.x - frontX, dz = e.z - frontZ;
            if (dx * faceX + dz * faceZ < -4 && Math.hypot(dx, dz) < 50 && met) return true;
        }
        return false;
    }

    private void rate(int now) {
        scores.clear();
        double mine = army.strength(), theirs = Math.max(0.1, army.sight.strength()), ratio = mine / theirs, weak = Math.max(0, 1 - ratio), strong = Math.max(0, ratio - 1);
        double shoot = army.shootShare(), shot = army.sight.share(Group::shooters), fast = army.fastShare(), chased = army.sight.share(Group::fast), braced = army.sight.share(g -> g.has(Troop.Trait.BRACED)), bold = army.nature.boldness();
        double line = army.share(g -> g.type == Troop.Group.LINE), wait = army.attacks ? -0.25 : 0.25;
        // Two armies that both wait would wait for ever: the longer nothing happens, the more the one that came to fight wants to.
        noBlow = battle.lastBlow() > now - 200 ? 0 : noBlow + LOOK;
        double itch = noBlow / 1200.0 * (army.attacks ? 0.35 : 0.12);
        for (Plan p : army.nature.knows()) {
            double s = switch (p) {
                case WALL_AND_SHOOT -> 0.5 + wait + 0.9 * (shoot - shot) + 0.5 * weak + 0.3 * line - 0.35 * bold - itch - 0.5 * strong;
                case TAKE_THE_HILL -> {
                    double[] h = hill();
                    yield h == null ? CANNOT : 0.3 + wait * 0.6 + h[2] - 0.7 * Math.max(0, shot - shoot) + 0.3 * shoot + 0.3 * weak + 0.2 * line - 0.1 * bold - itch - 0.5 * strong;
                }
                case HOLD_THE_CROSSING -> {
                    double[] c = crossing();
                    yield c == null ? CANNOT : 0.75 + wait + 0.5 * weak + 0.4 * shoot + 0.3 * chased - 0.35 * bold - itch - 0.5 * strong - (met ? 0.6 : 0);
                }
                case RING -> ringers() < Shape.RING_LEAST ? CANNOT : 0.1 + 1.5 * (chased - fast) + 0.5 * weak - 1.4 * shot - itch;
                case PUSH_TOGETHER -> 0.6 + 0.5 * Math.max(0, shot - shoot) - wait * 0.6 + 0.3 * line + 0.25 * shoot + 0.25 * bold + 0.5 * Math.min(1, strong) - 0.7 * weak + itch;
                case HAMMER_AND_ANVIL -> fast < 0.1 || line + army.share(g -> g.type == Troop.Group.SHOCK) < 0.3 ? CANNOT
                        : 0.62 - 1.2 * Math.max(0, 0.5 - line - army.share(g -> g.type == Troop.Group.SHOCK)) + 0.5 * Math.max(0, shot - shoot) - wait * 0.5 + Math.min(0.5, 1.4 * fast) - 0.4 * chased + 0.2 * bold - 0.5 * weak + itch;
                case RIDERS_FIRST -> fast < 0.3 ? CANNOT : 0.25 - wait * 0.4 + 0.8 * fast + 0.7 * shot - 0.8 * braced + 0.25 * bold - 0.4 * weak + itch;
                case WEAR_THEM_DOWN -> shoot < 0.15 ? CANNOT : 0.4 + 1.5 * (shoot - shot) - 0.7 * chased - 0.2 * bold + 0.2 * weak + (met ? -0.4 : 0);
                case ALL_FORWARD -> 0.05 + 0.65 * bold + Math.min(0.8, 0.9 * strong) + (shoot < 0.05 ? 0.8 * shot : 0) - wait * 0.4 - 0.5 * weak + itch;
                case LEAVE_TOGETHER -> now < 1200 || ratio >= 0.45 && army.nerve() >= 30 ? CANNOT : (ratio < 0.45 ? 0.9 + 1.2 * (0.45 - ratio) : -0.4) - 0.5 * bold + (army.nerve() < 30 ? 0.3 : 0);
            };
            scores.put(p, s + (s > LEAST ? quirks.get(p) : 0));
        }
    }

    private int ringers() {
        int most = 0;
        for (Group g : army.groups) if (g.fights() && !g.fast()) most = Math.max(most, g.count());
        return most;
    }

    /** The best high ground that can be had before the enemy has it: where, and how much it is worth. */
    private double[] hill() {
        double[] best = null;
        Group g = middle();
        if (g == null) return null;
        for (FieldPlan.Feature f : battle.ground.features()) {
            if (f.kind() != FieldPlan.Kind.HILL && f.kind() != FieldPlan.Kind.RIDGE && f.kind() != FieldPlan.Kind.STONES && f.kind() != FieldPlan.Kind.RUIN) continue;
            if (Math.hypot(f.x(), f.z()) > 45) continue; // the one in the middle: a hill of one's own is only a good place for a wall
            double mine = Math.hypot(f.x() - g.x, f.z() - g.z), theirs = Math.hypot(f.x() - enemyX, f.z() - enemyZ);
            double up = battle.ground.height(f.x(), f.z()) - (battle.ground.height(g.x, g.z) + battle.ground.height(enemyX, enemyZ)) / 2;
            double worth = Math.max(-0.4, Math.min(0.45, up * 0.05)) + Math.max(-0.5, Math.min(0.3, (theirs - mine) / 60));
            if (hold != null && plan == Plan.TAKE_THE_HILL) worth = Math.max(worth, 0.2);
            if (best == null || worth > best[2]) best = new double[]{f.x(), f.z(), worth};
        }
        return best;
    }

    /** The narrowest place on the enemy's way here, if there is one: a ford, or an old road over a marsh. */
    private double[] crossing() {
        double hx = army.home.x * battle.size.between / 2.0, hz = army.home.z * battle.size.between / 2.0;
        if (narrow == null) {
            narrow = new double[0];
            double[][] w = battle.ground.way(-hx, -hz, hx, hz, null);
            double px = -hx, pz = -hz, least = 27;
            for (double[] to : w) {
                double d = Math.hypot(to[0] - px, to[1] - pz);
                for (double s = 0; s < d; s += 3) {
                    double x = px + (to[0] - px) * s / d, z = pz + (to[1] - pz) * s / d;
                    if (Math.hypot(x - hx, z - hz) < 25) continue;
                    double r = battle.ground.room(x, z, -(to[1] - pz) / d, (to[0] - px) / d, 40);
                    if (r < least) {
                        least = r;
                        narrow = new double[]{x, z, (to[0] - px) / d, (to[1] - pz) / d};
                    }
                }
                px = to[0];
                pz = to[1];
            }
        }
        return narrow.length == 0 ? null : narrow;
    }

    private double[] narrow;

    // ---- moving the army ---------------------------------------------------------------------------------------

    /** The group the others stand by: the strongest of the line. */
    Group middle() {
        Group best = null;
        for (Group g : army.groups) if (g.fights() && (best == null || rank(g) > rank(best))) best = g;
        return best;
    }

    private double rank(Group g) {
        return g.strength() + (army.line(g) ? 1000 : 0);
    }

    private void steer(int now) {
        Group mid = middle();
        if (mid == null) return;
        met = false;
        for (Group g : army.groups) if (g.fights() && army.line(g) && g.engaged(now)) met = true;
        gap = nearest(mid);
        double dx = enemyX - frontX, dz = enemyZ - frontZ, d = Math.max(1e-6, Math.hypot(dx, dz));
        switch (plan) {
            case WALL_AND_SHOOT, RING, WEAR_THEM_DOWN -> {
                if (hold == null) hold = stand(mid);
                go(hold[0], hold[1], dx / d, dz / d);
            }
            case TAKE_THE_HILL -> {
                if (hold == null) {
                    double[] h = hill();
                    hold = h == null ? stand(mid) : brow(h);
                }
                // Caught on the way there: a line where they are beats a column on the slope.
                if (!caught && (met || gap < 26) && mid.off(hold[0], hold[1]) > 14) {
                    caught = true;
                    gather();
                    hold = new double[]{frontX, frontZ};
                }
                go(hold[0], hold[1], dx / d, dz / d);
            }
            case HOLD_THE_CROSSING -> {
                double[] c = crossing();
                if (c == null) go(mid.x, mid.z, dx / d, dz / d);
                else go(c[0] + c[2] * 11, c[1] + c[3] * 11, -c[2], -c[3]);
            }
            case PUSH_TOGETHER, HAMMER_AND_ANVIL, RIDERS_FIRST, ALL_FORWARD -> march(now, mid, dx / d, dz / d);
            case LEAVE_TOGETHER -> {
                turn(dx / d, dz / d);
                if (now - moved >= 160) { // in turns: half stand while the others step back
                    moved = now;
                    backStep++;
                    frontX = mid.x + army.home.x * 26;
                    frontZ = mid.z + army.home.z * 26;
                }
            }
        }
    }

    private void go(double x, double z, double fx, double fz) {
        frontX = x;
        frontZ = z;
        turn(fx, fz);
    }

    /** Turns the front, though not for every step the enemy takes to a side. */
    private void turn(double fx, double fz) {
        if (Math.hypot(fx, fz) < 0.1) return;
        if (faceX * fx + faceZ * fz > Math.cos(Math.toRadians(met ? 25 : 12))) return;
        faceX = fx;
        faceZ = fz;
    }

    /** The best ground to stand on near the line's own place, the enemy coming from where they are. */
    private double[] stand(Group mid) {
        double dx = enemyX - mid.x, dz = enemyZ - mid.z, d = Math.max(1, Math.hypot(dx, dz)), most = -1e9;
        double[] best = {mid.x, mid.z};
        for (int ahead = -8; ahead <= 40; ahead += 6) for (int aside = -36; aside <= 36; aside += 6) {
            double x = mid.x + dx / d * ahead - dz / d * aside, z = mid.z + dz / d * ahead + dx / d * aside;
            if (Math.max(Math.abs(x), Math.abs(z)) > battle.size.half() - 14 || Math.hypot(x - enemyX, z - enemyZ) < 45) continue;
            double w = battle.ground.worth(x, z, dx / d, dz / d, 24) - Math.abs(aside) * 0.012 - Math.abs(ahead - 10) * 0.012;
            if (w > most) {
                most = w;
                best = new double[]{x, z};
            }
        }
        return best;
    }

    /** Where on a height to stand: a little over its top toward the enemy, so the ground before the line is seen and shot over. */
    private double[] brow(double[] h) {
        double dx = enemyX - h[0], dz = enemyZ - h[1], d = Math.max(1, Math.hypot(dx, dz)), top = battle.ground.height(h[0], h[1]);
        double[] best = {h[0], h[1]};
        for (int s = 2; s <= 14; s += 2) {
            double x = h[0] + dx / d * s, z = h[1] + dz / d * s;
            if (battle.ground.height(x, z) < top - 2 || battle.ground.solid(x, z)) break;
            best = new double[]{x, z};
        }
        return best;
    }

    /** The whole line forward, no faster than it can keep together. */
    private void march(int now, Group mid, double fx, double fz) {
        if (met || gap < 12) { // they have met: the front is where the line fights
            gather();
            way = null;
            turn(fx, fz);
            return;
        }
        if (way == null || now - wayMade > 300) {
            if (way == null) gather();
            way = battle.ground.way(frontX, frontZ, enemyX, enemyZ, null);
            wayMade = now;
            wayAt = 0;
        }
        double behind = 0;
        int n = 0;
        for (Group g : army.groups) if (g.fights() && g.told == null && (g.job == Job.WALK_UP || g.job == Job.HELP)) {
            behind = Math.max(behind, g.off(g.postX, g.postZ) - 5 + g.ragged);
            n++;
        }
        boolean riders = plan == Plan.RIDERS_FIRST && gap < 42 && now - since < 1200 && !battle.fightsFast(army);
        double step = riders ? 0 : mid.speed() * 20 * (plan == Plan.ALL_FORWARD ? 1.4 : 0.95) * (n > 0 && behind > 9 ? 0 : behind > 5 ? 0.5 : 1);
        while (step > 0 && wayAt < way.length) {
            double dx = way[wayAt][0] - frontX, dz = way[wayAt][1] - frontZ, d = Math.hypot(dx, dz);
            if (d <= step) {
                step -= d;
                frontX = way[wayAt][0];
                frontZ = way[wayAt++][1];
            } else {
                frontX += dx / d * step;
                frontZ += dz / d * step;
                step = 0;
            }
        }
        // Over a ford the line faces the way it goes, and dresses again on the far bank.
        if (gap > 45 && wayAt < way.length) {
            double dx = way[wayAt][0] - frontX, dz = way[wayAt][1] - frontZ, d = Math.hypot(dx, dz);
            if (d > 6) turn((dx / d + fx) / 2, (dz / d + fz) / 2);
        } else turn(fx, fz);
    }

    /** How far the nearest known enemy that stands is from a group. */
    private double nearest(Group g) {
        double least = 1e9;
        for (Group e : army.enemy.groups) if (e.fights() && army.sight.knows(e, battle.now())) {
            Sight.Seen s = army.sight.of(e);
            least = Math.min(least, Math.hypot(s.x() - g.x, s.z() - g.z) - 4);
        }
        return least;
    }

    // ---- posts -------------------------------------------------------------------------------------------------

    /** Lays the groups out round the front: the line side by side, shock at its ends, shooters behind, riders out to the sides, a reserve. */
    private void posts() {
        double len = Math.hypot(faceX, faceZ);
        faceX /= len;
        faceZ /= len;
        List<Group> line = new ArrayList<>(), shock = new ArrayList<>(), shots = new ArrayList<>(), fast = new ArrayList<>();
        for (Group g : army.groups) {
            if (!g.fights()) continue;
            if (army.line(g)) line.add(g);
            else if (g.fast()) fast.add(g);
            else if (g.shooters()) shots.add(g);
            else shock.add(g);
        }
        boolean spare = shock.size() > 1 || line.size() > 2 || unseen() > 0.45 && shock.size() > 0 && !met;
        reserve = plan == Plan.ALL_FORWARD || plan == Plan.LEAVE_TOGETHER || plan == Plan.RING ? null : reserve != null && reserve.fights() && (spare || met) ? reserve : spare && !met ? shock.isEmpty() ? line.getLast() : shock.getLast() : null;
        line.remove(reserve);
        shock.remove(reserve);
        line.sort((a, b) -> Double.compare(aside(b), aside(a)));
        double all = 0;
        for (Group g : line) all += wide(g) + 2.5;
        double at = all / 2;
        for (Group g : line) {
            post(g, at - (wide(g) + 2.5) / 2, 0);
            at -= wide(g) + 2.5;
        }
        double end = all / 2;
        int k = 0;
        for (Group g : shock) {
            int s = k++ % 2 == 0 ? -1 : 1;
            post(g, s * (end + wide(g) / 2 + 1), -3);
            g.side = s;
        }
        if (k > 0) end += wide(shock.getFirst()) + 2;
        shots.sort((a, b) -> Double.compare(aside(b), aside(a)));
        // Shooters can't shoot through their own line. From a height they stand behind it and shoot over; on the level, at its ends.
        boolean over = battle.ground.height(frontX - faceX * BEHIND, frontZ - faceZ * BEHIND) >= battle.ground.height(frontX + faceX * 20, frontZ + faceZ * 20) + 4;
        double sw = 0, wing = end;
        for (Group g : shots) sw += wide(g) + 3;
        double sat = sw / 2;
        int w = 0;
        for (Group g : shots) {
            if (over || plan == Plan.RING) post(g, sat - (wide(g) + 3) / 2, plan == Plan.RING ? 0 : -BEHIND);
            else {
                int s = w % 2 == 0 ? 1 : -1;
                post(g, s * (all / 2 + (s < 0 && !shock.isEmpty() ? wide(shock.getFirst()) + 2 : 0) + wide(g) / 2 + 2 + w / 2 * (wide(g) + 3)), -2);
                wing = Math.max(wing, Math.abs(all / 2 + wide(g) + 3 + w / 2 * (wide(g) + 3)));
                w++;
            }
            sat -= wide(g) + 3;
        }
        end = wing;
        boolean left = false, right = false;
        for (Group g : fast) if (g.side < 0) right |= true; else if (g.side > 0) left |= true;
        for (Group g : fast) {
            if (g.side == 0) {
                g.side = left == right ? aside(g) >= 0 ? 1 : -1 : left ? -1 : 1;
                if (g.side > 0) left = true;
                else right = true;
            }
            post(g, g.side * (end + 12 + wide(g) / 2), -4);
        }
        if (reserve != null) post(reserve, 0, -RESERVE);
        if (plan == Plan.LEAVE_TOGETHER) {
            int i = 0;
            for (Group g : army.groups) if (g.fights() && !g.fast() && i++ % 2 == backStep % 2) { // the ones who go this time go furthest
                g.postX += army.home.x * 14;
                g.postZ += army.home.z * 14;
            }
        }
    }

    Group reserve;

    /** How much of the enemy's strength is out of sight. */
    private double unseen() {
        double n = 0, all = 0;
        for (Group e : army.enemy.groups) {
            all += e.strengthAtStart;
            if (!e.standing.isEmpty() && !army.sight.knows(e, battle.now())) n += e.strengthAtStart;
        }
        return all == 0 ? 0 : n / all;
    }

    double off(Group g) {
        return g.off(frontX, frontZ);
    }

    private double aside(Group g) {
        return (g.x - frontX) * faceZ - (g.z - frontZ) * faceX;
    }

    private static double wide(Group g) {
        return (g.shape == Shape.TIGHT ? Shape.TIGHT : Shape.LINE).width(g.count(), g.body);
    }

    private void post(Group g, double left, double ahead) {
        double x = frontX + faceZ * left + faceX * ahead, z = frontZ - faceX * left + faceZ * ahead;
        double most = battle.size.half() - 4;
        x = Math.max(-most, Math.min(most, x));
        z = Math.max(-most, Math.min(most, z));
        // Not in the river: in toward the middle of the line, where the way is.
        for (int i = 0; i < 8 && (battle.ground.deep(x, z) || battle.ground.solid(x, z) || battle.ground.wet(x, z) && !battle.ground.wet(frontX, frontZ)); i++) {
            x += (frontX + faceX * ahead - x) * 0.25;
            z += (frontZ + faceZ * ahead - z) * 0.25;
        }
        g.postX = x;
        g.postZ = z;
        g.postFaceX = faceX;
        g.postFaceZ = faceZ;
    }
}
