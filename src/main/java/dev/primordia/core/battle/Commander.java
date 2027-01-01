package dev.primordia.core.battle;

import dev.primordia.core.field.FieldPlan;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Leads an army: picks its {@link Plan} by the land, both armies as far as its own can see them, and its nature, changes its mind when the
 * battle turns, and says where each group's post is. What a group does there it decides itself ({@link GroupMind}).
 */
public final class Commander {
    /** Ticks between two looks at the plan. */
    static final int LOOK = 100;
    /** A running body's pace beside its walk: seconds to contact go by it. */
    static final double TOP = 1.6;
    /** Blocks from its own edge at which an army that leaves stops standing in turns and runs. */
    private static final double HOMEWARD = 25;
    /** The furthest from where it formed up that it goes to wait. */
    private static final double MARCH = 50;
    /** Blocks between the line and the shooters behind it. */
    private static final double BEHIND = 6;

    private final Battle battle;
    private final Army army;
    private final Map<Plan, Double> scores = new EnumMap<>(Plan.class);
    private Plan plan;
    private Plan told;
    private int since, moved, searched;
    /** The sides' power beside each other when the battle began, and all of it together. */
    private double balance0, power0;
    /** Our power beside theirs, as last looked at. */
    double balance = 1;
    /** Whether the second stage of the plan is on: the enemy is a few seconds from the line, or was and hasn't got away again. */
    boolean joined;
    /** Whether it leaves the field and is near enough to its edge to run. */
    boolean nearHome;
    /** Where the middle of the line should be, and which way it faces. */
    double frontX, frontZ, faceX, faceZ;
    /** Where the enemy is, as far as is known. */
    double enemyX, enemyZ;
    private double[][] way;
    private int wayAt, wayMade = -10_000;
    private double[] hold;
    /** The place each plan that waits would take, as last looked for. */
    private final Map<Plan, Place> found = new EnumMap<>(Plan.class);
    private boolean caught;
    /** How far the line is from the nearest enemy it knows of. */
    double gap = 1e9;
    /** Whether the lines have met. */
    boolean met;
    /** Whose turn it is to hold while the others step back. */
    private int backStep;

    Commander(Battle battle, Army army) {
        this.battle = battle;
        this.army = army;
        faceX = -army.home.x;
        faceZ = -army.home.z;
    }

    Battle battle() {
        return battle;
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
        if (p == null || p == plan) return;
        found.remove(p); // looked for again: it may be long since the captains thought of it
        take(p);
    }

    void tick(int now) {
        if (plan != null && now % 20 != army.id) return;
        if (!army.stands()) return;
        look();
        if (told == null && (plan == null || now % LOOK == army.id)) decide();
        steer(now);
        posts();
    }

    // ---- picking a plan ----------------------------------------------------------------------------------------

    private void look() {
        double sx = 0, sz = 0, n = 0;
        for (Group e : army.enemy.groups) if (army.sight.knows(e, battle.now()) && e.fights()) {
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

    /** The best plan by its own sums, the one in use counted for more: that is all that keeps it at one. */
    private void decide() {
        rate();
        Plan best = null;
        double most = 0;
        for (var e : scores.entrySet()) {
            double s = e.getValue() * (e.getKey() == plan ? BattleTuning.now().planKeeps() : 1);
            if (s > most) {
                most = s;
                best = e.getKey();
            }
        }
        if (best != null) take(best);
        else if (plan == null) take(standFast());
    }

    /** When it knows nothing that can be done: they stand where they are. */
    private static Plan standFast() {
        return Plan.WALL_AND_SHOOT;
    }

    private void take(Plan p) {
        if (p == plan) return;
        plan = p;
        since = battle.now();
        way = null;
        hold = null;
        caught = false;
        joined = nearHome = false;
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

    /** Scores every plan it knows and may think of. The figures are in {@link BattleTuning}, and docs/battle-ai.md has the sums. */
    private void rate() {
        scores.clear();
        BattleTuning t = BattleTuning.now();
        Sight sight = army.sight;
        double ours = army.power(g -> true) + army.waitingPower(), theirs = sight.power(g -> true) + army.enemy.waitingPower(), p = (ours + 1) / (theirs + 1);
        balance = p;
        if (balance0 == 0) {
            double we = brought(army), they = brought(army.enemy); // both sides know who came, seen or not
            balance0 = (we + 1) / (they + 1);
            power0 = Math.max(1, we + they);
        }
        boolean stand = false;
        for (Group e : army.enemy.groups) stand |= e.fights();
        double foot = army.part(Group::foot), shots = army.part(Group::shotsOnFoot), riders = army.part(Group::riders), circling = army.part(g -> g.type == dev.primordia.core.civ.war.Troop.Group.RUNNING_SHOTS);
        double most = Math.max(foot, Math.max(shots, riders)), mounted = riders + circling, chased = sight.part(Group::fast), shot = sight.part(Group::shooters), root = Math.sqrt(p);
        double mix = 1 / Math.max(0.01, 1 - circling); // shares of those who don't circle
        double rider = Math.pow(mounted > 0 ? held(chased / mounted, 1, 1.5) : 1.5, 1.5 * Math.max(mounted, chased));
        boolean mayWait = Math.pow(army.underFire() / army.enemy.underFire(), 3 * shot) <= t.outShot();
        for (Plan plan : army.nature.knows()) if (plan.openTo(army.attacks)) scores.put(plan, !stand && plan != Plan.ALL_FORWARD || plan.waits() && (!mayWait || foot == 0) ? 0 : switch (plan) {
            case PUSH_TOGETHER -> t.pushTogether() * foot * mix * root;
            case RIDERS_FIRST -> t.ridersFirst() * riders * mix * root;
            case WEAR_THEM_DOWN -> shots == 0 ? 0 : t.wearThemDown() * shots * mix * (shot > 0 ? held((shots + circling) / shot, 0.5, 2) : 2) * root;
            case TAKE_THE_HILL -> {
                Place h = place(plan);
                yield h == null ? 0 : t.takeTheHill() * (foot + shots) * rider * near(h) / root;
            }
            case WALL_AND_SHOOT -> t.wallAndShoot() * (foot + shots) * worth(place(plan)) * rider / root;
            case RING -> ringed() ? t.ring() * Math.min(foot, shots) * worth(place(plan)) * rider / root : 0;
            case HOLD_THE_CROSSING -> t.holdTheCrossing() * (foot + Math.min(foot, shots)) * held(count(army.enemy) / Math.max(1, count(army)), 1 / 3.0, 3) * worth(place(plan)) * rider / root;
            case ALL_FORWARD -> {
                double heart = t.allForward() * (most + (army.attacks ? 0 : 0.33)), late = army.attacks ? 0.5 : 0.33;
                double blood = army.attacks && p < 0.5 * balance0 ? 0 : heart * (1 - (ours + theirs) / power0) / (1 - late);
                yield !stand ? 1 : Math.max(blood, heart * p * late * 0.5);
            }
            case LEAVE_TOGETHER -> most * held(balance0 / p, 0, 4) / 2 * (chased > 0 ? 0.8 + 0.2 * Math.min(2, mounted / chased) : 1.2) * Math.min(1, root);
        });
    }

    private static double held(double v, double least, double most) {
        return Math.max(least, Math.min(most, v));
    }

    private static double brought(Army of) {
        double n = 0;
        for (Group g : of.groups) n += g.came() * g.worth();
        return n + of.waitingPower();
    }

    /** How many of a side stand, the enemy's as far as is known. */
    private double count(Army of) {
        double n = 0;
        for (Group g : of.groups) if (g.fights()) n += of == army ? g.count() : army.sight.of(g).count();
        return n;
    }

    /** Whether some group can stand in a ring with the shooters' square inside it. */
    private boolean ringed() {
        double ring = 0;
        for (Group g : army.groups) if (g.fights() && g.foot() && g.count() >= Shape.RING_LEAST) ring = Math.max(ring, Shape.RING.width(g.count(), g.body));
        return ring > 0 && ring > square();
    }

    /** How wide a square its shooters on foot make. */
    private double square() {
        int shots = 0;
        double body = 1;
        for (Group g : army.groups) if (g.fights() && g.shotsOnFoot()) {
            shots += g.count();
            body = Math.max(body, g.body);
        }
        return shots == 0 ? 0 : (Math.ceil(Math.sqrt(shots)) - 1) * Shape.TIGHT.apart(body);
    }

    // ---- places to stand ---------------------------------------------------------------------------------------

    /** Somewhere to wait for the enemy: where the line stands, which way it faces, and how wide the place is. */
    private record Place(double x, double z, double faceX, double faceZ, double wide, Kind kind) {}

    /** What is asked of a place: whether a line, a ring or a line across a narrow way is to stand there, or a line behind its own works. */
    private enum Kind { LINE, WOOD, RING, NARROW, WORKS }

    /** The place a plan would take. One that is under way keeps the place it has. */
    private Place place(Plan p) {
        if (p == plan && found.get(p) != null) return found.get(p);
        Group mid = middle();
        Place best = null;
        if (mid != null) switch (p) {
            case HOLD_THE_CROSSING -> {
                double[] c = crossing();
                if (c != null) best = may(mid, new Place(c[0] + c[2] * 11, c[1] + c[3] * 11, -c[2], -c[3], c[4], Kind.NARROW));
            }
            case TAKE_THE_HILL -> { // the highest that is ours to take, or the best ground near by where no hill is
                double top = 0;
                for (FieldPlan.Feature f : battle.ground.features()) if (f.kind() == FieldPlan.Kind.HILL || f.kind() == FieldPlan.Kind.RIDGE || f.kind() == FieldPlan.Kind.STONES || f.kind() == FieldPlan.Kind.RUIN) {
                    Place h = may(mid, at(f, f.kind() == FieldPlan.Kind.WOOD ? Kind.WOOD : Kind.LINE));
                    double up = h == null ? 0 : battle.ground.height(h.x, h.z) - battle.ground.height(mid.x, mid.z);
                    if (up > top) {
                        top = up;
                        best = h;
                    }
                }
                if (best == null) best = open(mid);
            }
            default -> {
                double most = 0;
                List<Place> all = new ArrayList<>();
                for (FieldPlan.Feature f : battle.ground.features()) switch (f.kind()) {
                    case HILL, RIDGE, STONES, RUIN -> all.add(may(mid, at(f, p == Plan.RING ? Kind.RING : Kind.LINE)));
                    case WOOD -> {
                        if (p != Plan.RING) all.add(may(mid, at(f, Kind.WOOD)));
                    }
                    default -> {}
                }
                if (p != Plan.RING) all.add(works());
                for (Place o : all) if (o != null && worth(o) > most) {
                    most = worth(o);
                    best = o;
                }
            }
        }
        found.put(p, best);
        return best;
    }

    private Place at(FieldPlan.Feature f, Kind kind) {
        double[] b = brow(new double[]{f.x(), f.z()});
        double dx = enemyX - b[0], dz = enemyZ - b[1], d = Math.max(1, Math.hypot(dx, dz));
        return new Place(b[0], b[1], dx / d, dz / d, f.reach() * 2, kind);
    }

    /** Right behind what this side has laid, or null if that is nothing. Only a master of its trade thinks of it: it is worth as much as the works themselves. */
    private Place works() {
        long n = battle.works().stream().filter(w -> w.side() == army.home).count();
        if (n == 0 || !army.nature.masters()) return null;
        double out = battle.size.between / 2.0 + Works.BEFORE + 4, x = army.home.x * out, z = army.home.z * out, dx = enemyX - x, dz = enemyZ - z, d = Math.max(1, Math.hypot(dx, dz));
        return new Place(x, z, dx / d, dz / d, Math.max(24, n * Works.APART), Kind.WORKS);
    }

    private Place open(Group mid) {
        double[] s = stand(mid);
        double dx = enemyX - s[0], dz = enemyZ - s[1], d = Math.max(1, Math.hypot(dx, dz));
        return new Place(s[0], s[1], dx / d, dz / d, battle.size.half(), Kind.LINE);
    }

    /** Null for one too far off: past half the way to the enemy they would be there first, and nobody hides in a far corner of the field. */
    private Place may(Group mid, Place p) {
        double d = mid.off(p.x, p.z);
        double out = battle.size.between / 2.0 + 8, from = Math.hypot(p.x - army.home.x * out, p.z - army.home.z * out);
        return from > MARCH || d > 20 && d > mid.off(enemyX, enemyZ) / 2 ? null : p;
    }

    private double near(Place p) {
        Group mid = middle();
        return mid == null ? 1 : 1 - 0.3 * held((mid.off(p.x, p.z) - 50) / 100, 0, 1);
    }

    /** How good a place is to be attacked at: high over what lies before it, wide enough for the line, hard to climb, and near. */
    private double worth(Place p) {
        if (p == null) return 0;
        Ground g = battle.ground;
        double up = g.height(p.x, p.z) - g.height(p.x + p.faceX * 20, p.z + p.faceZ * 20), line = 0, shots = army.part(Group::shotsOnFoot);
        for (Group o : army.groups) if (o.fights() && army.line(o)) line += wide(o) + 2.5;
        double w = 1 + 0.5 * held(Math.toDegrees(Math.atan(up / 20)) / 60, 0, 1), wider = line / Math.max(1, p.wide);
        Sight s = army.sight;
        double us = army.power(o -> true), them = s.power(o -> true), fast = (us - army.power(Group::fast) / 2 + 1) / (them - s.power(Group::fast) / 2 + 1) / balance;
        if (p.kind == Kind.RING) return w * near(p) * 1.5 * held(p.wide / Math.max(1, square()), 0.7, 1) * fast; // on hard ground, where riders count for less
        if (ledge(p.x, p.z, p.faceX, p.faceZ)) w *= 1 + 0.5 * held((shots - 0.05) / 0.2, 0, 1);
        if (p.kind == Kind.NARROW) return wider < 0.5 ? 0 : w * near(p) * (0.67 + 0.83 * held((wider - 0.5) / 2.5, 0, 1)); // the narrower the better, if the line fills it
        w *= 1 - 0.33 * held((wider - 3) / 3, 0, 1);
        boolean steep = true;
        for (int i = -2; i <= 2 && steep; i++) steep = steep(p.x - p.faceZ * line * i / 5, p.z + p.faceX * line * i / 5, p.faceX, p.faceZ);
        if (steep) w *= 1.3;
        if (p.kind == Kind.WOOD) w *= fast * (us - army.power(Group::shooters) / 2 + 1) / (them - s.power(Group::shooters) / 2 + 1) / balance; // riders and shooters count for less
        return w * near(p);
    }

    /** Whether nobody can walk straight up to a spot from the front: a step of two blocks or more in the last fifteen. */
    private boolean steep(double x, double z, double fx, double fz) {
        for (int s = 0; s < 15; s++) if (battle.ground.height(x + fx * s, z + fz * s) - battle.ground.height(x + fx * (s + 1), z + fz * (s + 1)) >= 2) return true;
        return false;
    }

    /** Whether shooters behind a line here see over it. */
    private boolean ledge(double x, double z, double fx, double fz) {
        return battle.ground.height(x - fx * BEHIND, z - fz * BEHIND) >= battle.ground.height(x + fx * 20, z + fz * 20) + 4;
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
                        narrow = new double[]{x, z, (to[0] - px) / d, (to[1] - pz) / d, r};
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
        joins();
        double dx = enemyX - frontX, dz = enemyZ - frontZ, d = Math.max(1e-6, Math.hypot(dx, dz));
        switch (plan) {
            case WALL_AND_SHOOT, RING, TAKE_THE_HILL -> {
                if (hold == null) {
                    Place p = place(plan);
                    hold = p == null ? stand(mid) : new double[]{p.x, p.z};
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
            case PUSH_TOGETHER, RIDERS_FIRST, ALL_FORWARD, WEAR_THEM_DOWN -> march(now, mid, dx / d, dz / d);
            case LEAVE_TOGETHER -> {
                nearHome |= battle.size.half() - (mid.x * army.home.x + mid.z * army.home.z) < HOMEWARD;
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

    /** Whether the second stage of the plan is on. It goes by the seconds the nearest enemy needs to be at the line, or at the riders where they go first. */
    private void joins() {
        BattleTuning t = BattleTuning.now();
        boolean riders = plan == Plan.RIDERS_FIRST;
        Group first = null;
        for (Group g : army.groups) if (g.fights() && (riders ? g.riders() : g.foot()) && (first == null || g.strength() > first.strength())) first = g;
        if (first == null || first.job == Job.CHARGE) {
            joined = true;
            return;
        }
        double least = Double.MAX_VALUE, time = 0;
        for (Group e : army.enemy.groups) if (e.fights() && army.sight.knows(e, battle.now())) {
            Sight.Seen s = army.sight.of(e);
            double d = first.off(s.x(), s.z());
            if (d < least) {
                least = d;
                time = d / (e.speed() * TOP * 20);
            }
        }
        if (least == Double.MAX_VALUE) { // nobody in sight: none left, or not here yet
            joined = army.enemyMostlyBroken();
            return;
        }
        joined = time < (joined ? riders ? t.ridersPart() : t.parts() : riders ? t.ridersJoin() : t.joins());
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

    /** What share of the enemy water slows: nobody waits behind a river for those who swim. */
    private double slowed() {
        double n = 0, all = 0;
        for (Group e : army.enemy.groups) if (e.fights()) {
            all += e.count();
            if (!e.breed().swims()) n += e.count();
        }
        return all == 0 ? 1 : n / all;
    }

    /** The best ground to stand on near the line's own place, the enemy coming from where they are. */
    private double[] stand(Group mid) {
        double dx = enemyX - mid.x, dz = enemyZ - mid.z, d = Math.max(1, Math.hypot(dx, dz)), most = -1e9;
        double[] best = {mid.x, mid.z};
        for (int ahead = -8; ahead <= 40; ahead += 6) for (int aside = -36; aside <= 36; aside += 6) {
            double x = mid.x + dx / d * ahead - dz / d * aside, z = mid.z + dz / d * ahead + dx / d * aside;
            if (Math.max(Math.abs(x), Math.abs(z)) > battle.size.half() - 14 || Math.hypot(x - enemyX, z - enemyZ) < 45) continue;
            double w = battle.ground.worth(x, z, dx / d, dz / d, 24, slowed(), army.groups.stream().filter(Group::fights).allMatch(g -> g.breed().swims())) - Math.abs(aside) * 0.012 - Math.abs(ahead - 10) * 0.012;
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
        if (plan == Plan.WEAR_THEM_DOWN && gap < 60 && shooting()) stood++;
        double behind = 0;
        int n = 0;
        for (Group g : army.groups) if (g.fights() && g.told == null && (g.job == Job.WALK_UP || g.job == Job.HELP || g.job == Job.HOLD && plan == Plan.WEAR_THEM_DOWN)) {
            behind = Math.max(behind, g.off(g.postX, g.postZ) - 5 + g.ragged);
            n++;
        }
        if (behind <= 5) lagged = 0;
        double step = mid.speed() * 20 * (plan == Plan.ALL_FORWARD ? 1.4 : plan == Plan.WEAR_THEM_DOWN && gap < 60 ? stood < STANDS && shooting() ? 0 : 0.6 : 0.95) * (n > 0 && behind > 9 && lagged++ < LAGS ? 0 : behind > 5 ? 0.5 : 1);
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

    /** Seconds the line has stood for its stragglers since it was last whole, and the most it does before it goes on slowly. */
    private int lagged;
    private static final int LAGS = 30;

    /** Seconds the line has waited for its shooters, and the most it does in a battle: in a wood they could go on for ever. */
    private int stood;
    private static final int STANDS = 60;

    /** Whether its shooters on foot are shooting: while they do, the line that wears them down waits. */
    private boolean shooting() {
        for (Group g : army.groups) if (g.fights() && g.shotsOnFoot() && g.range() > 0 && battle.now() - g.lastLoosed < 200) return true;
        return false;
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

    /** Whether shooters behind the line stand high enough to shoot over it. */
    boolean over;

    /** Lays the groups out round the front: the line side by side, shock at its ends, shooters behind, riders out to the sides. */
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
        line.sort((a, b) -> Double.compare(aside(b), aside(a)));
        double all = 0;
        for (Group g : line) all += wide(g) + 2.5;
        double at = all / 2;
        for (Group g : line) {
            post(g, at - (wide(g) + 2.5) / 2, 0);
            at -= wide(g) + 2.5;
        }
        double[] ends = {all / 2, all / 2}; // how far the line reaches to its right and its left
        int k = 0;
        for (Group g : shock) {
            int e = k++ % 2;
            g.side = e == 0 ? -1 : 1;
            post(g, g.side * (ends[e] + wide(g) / 2 + 1), -3);
            ends[e] += wide(g) + 2;
        }
        double end = Math.max(ends[0], ends[1]);
        shots.sort((a, b) -> Double.compare(aside(b), aside(a)));
        // Shooters can't shoot through their own line. From a height they stand behind it and shoot over; on the level, at its ends.
        over = ledge(frontX, frontZ, faceX, faceZ);
        double sw = 0, wing = end;
        for (Group g : shots) sw += wide(g) + 3;
        double sat = sw / 2;
        int w = 0;
        for (Group g : shots) {
            if (over || plan == Plan.RING) post(g, sat - (wide(g) + 3) / 2, plan == Plan.RING ? 0 : -BEHIND);
            else {
                int s = w % 2 == 0 ? 1 : -1;
                post(g, s * (ends[s < 0 ? 0 : 1] + wide(g) / 2 + 2 + w / 2 * (wide(g) + 3)), -2);
                wing = Math.max(wing, Math.abs(ends[s < 0 ? 0 : 1] + wide(g) + 3 + w / 2 * (wide(g) + 3)));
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
        if (plan == Plan.LEAVE_TOGETHER) {
            int i = 0;
            for (Group g : army.groups) if (g.fights() && !g.fast() && i++ % 2 == backStep % 2) { // the ones who go this time go furthest
                g.postX += army.home.x * 14;
                g.postZ += army.home.z * 14;
            }
        }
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
