package dev.primordia.core.battle;

import dev.primordia.core.civ.war.Troop;

import java.util.SplittableRandom;

/**
 * Stands in for the game: moves the bodies of a {@link Battle}, keeps them from standing in one another, and deals their blows and shots.
 * How a blow is made is much simpler than a creature's own fighting, so what this shows is how armies move, not how strong a troop is.
 */
public final class BattleSim {
    /** A body like a middling creature's: health, blow, blocks a tick at a walk, reach and width. */
    public static final Battle.Body BODY = new Battle.Body(20, 2.4, 0.11, 1.5, 0.9);
    public static final Battle.Body LEADER = new Battle.Body(70, 4, 0.13, 1.8, 1.3);
    /** Ticks between blows, between shots, and that a shot's mark is drawn for. */
    private static final int BLOW = 30, SHOT = 60;

    /** A shot in the air, for the replay. */
    public record Shot(int tick, double x, double z, double tx, double tz, boolean hit) {}

    public final Battle battle;
    public final java.util.List<Shot> shots = new java.util.ArrayList<>();
    private final SplittableRandom luck;
    private final int[] ready;
    private final double[] pushX, pushZ;
    private final java.util.List<Fighter> all = new java.util.ArrayList<>();
    /** Nanoseconds spent in the battle's own minds. */
    public long minds, worst;
    public int blows, flanks;
    /** Damage dealt, by side and sort of troop. */
    public final java.util.Map<String, Double> dealt = new java.util.TreeMap<>();

    public BattleSim(Battle battle, long seed) {
        this.battle = battle;
        luck = new SplittableRandom(seed ^ 0x5151);
        for (Army a : battle.armies) all.addAll(a.fighters);
        ready = new int[all.size()];
        pushX = new double[all.size()];
        pushZ = new double[all.size()];
    }

    public void tick() {
        long from = System.nanoTime();
        battle.tick();
        long took = System.nanoTime() - from;
        minds += took;
        if (battle.now() > 200) worst = Math.max(worst, took);
        move();
        int start = luck.nextInt(all.size()); // nobody always strikes first
        for (int i = 0; i < all.size(); i++) strike(all.get((start + i) % all.size()));
    }

    private void move() {
        int now = battle.now();
        java.util.Arrays.fill(pushX, 0);
        java.util.Arrays.fill(pushZ, 0);
        for (int i = 0; i < all.size(); i++) {
            Fighter a = all.get(i);
            if (!a.up()) continue;
            for (int j = i + 1; j < all.size(); j++) {
                Fighter b = all.get(j);
                double dx = b.x - a.x, dz = b.z - a.z, room = (a.body + b.body) / 2;
                if (!b.up() || Math.abs(dx) > room || Math.abs(dz) > room) continue;
                double d = Math.hypot(dx, dz);
                if (d >= room) continue;
                if (d < 1e-3) {
                    dx = 0.01;
                    d = 0.01;
                }
                double by = (room - d) * 0.3;
                pushX[i] -= dx / d * by;
                pushZ[i] -= dz / d * by;
                pushX[j] += dx / d * by;
                pushZ[j] += dz / d * by;
            }
        }
        for (int i = 0; i < all.size(); i++) {
            Fighter f = all.get(i);
            if (!f.up()) continue;
            double pace = now < f.downUntil ? 0 : f.pace * f.speed * battle.ground.pace(f.x, f.z);
            double nx = f.x + f.goX * pace + pushX[i], nz = f.z + f.goZ * pace + pushZ[i];
            if (!battle.ground.solid(nx, nz) || battle.ground.solid(f.x, f.z)) {
                f.x = nx;
                f.z = nz;
            } else if (!battle.ground.solid(nx, f.z)) f.x = nx;
            else if (!battle.ground.solid(f.x, nz)) f.z = nz;
            double l = Math.hypot(f.lookX, f.lookZ);
            if (l > 1e-6 && now >= f.downUntil) { // turning takes a moment
                double c = f.faceX * f.lookX / l + f.faceZ * f.lookZ / l, s = f.faceX * f.lookZ / l - f.faceZ * f.lookX / l;
                double turn = Math.toRadians(9 + 2 * f.tier), by = Math.max(-turn, Math.min(turn, Math.atan2(s, c))), x = f.faceX;
                f.faceX = x * Math.cos(by) - f.faceZ * Math.sin(by);
                f.faceZ = x * Math.sin(by) + f.faceZ * Math.cos(by);
            }
        }
    }

    private void strike(Fighter f) {
        int now = battle.now();
        if (!f.up() || f.foe == null || !f.foe.up() || now < f.downUntil || now < ready[f.id]) return;
        Fighter to = f.foe;
        double d = f.off(to);
        if (f.shoots) {
            ready[f.id] = now + SHOT + luck.nextInt(20);
            battle.loosed(f);
            double chance = (0.8 - 0.012 * d) * (to.group != null && to.group.shape() == Shape.LOOSE ? Blows.LOOSE : 1);
            boolean hit = luck.nextDouble() < chance;
            double off = hit ? 0 : 2.5;
            shots.add(new Shot(now, f.x, f.z, to.x + (luck.nextDouble() - 0.5) * off, to.z + (luck.nextDouble() - 0.5) * off, hit));
            if (hit) hurt(f, to, f.damage * Blows.shot(f, to, battle.ground), true);
            return;
        }
        if (d > SoldierMind.gap(f, to) + 0.15) return;
        double run = f.run();
        ready[f.id] = now + BLOW + luck.nextInt(8);
        blows++;
        boolean front = Blows.front(to, f.x, f.z), charge = f.has(Troop.Trait.FAST) && run >= Blows.RUN_LEAST;
        if (!front) flanks++;
        if (charge && Blows.stops(to, f)) { // it runs onto the spikes
            f.downUntil = now + 20;
            f.run = 0;
            hurt(to, f, to.damage * 1.5, false);
            return;
        }
        if (front && now >= to.downUntil && luck.nextDouble() < 0.25 + 0.05 * to.tier + (to.group != null && to.group.stance == Group.Stance.HOLD ? 0.15 : to.group != null && to.group.stance == Group.Stance.WALK ? 0.1 : 0)) return; // dodged or braced for
        if (charge && Blows.knocks(f, run)) to.downUntil = now + 30;
        f.run = 0;
        hurt(f, to, f.damage * Blows.blow(f, to, run) * (0.8 + 0.4 * luck.nextDouble()), false);
    }

    private void hurt(Fighter by, Fighter to, double damage, boolean shot) {
        to.health -= damage;
        if (by.group != null) dealt.merge(by.army.id + " " + by.group.type + (shot ? " shots" : ""), damage, Double::sum);
        battle.struck(by, to, damage, shot);
        if (to.health <= 0) battle.fell(to, luck.nextDouble() < 0.5);
    }
}
