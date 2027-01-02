package dev.primordia.core.battle;

import java.util.SplittableRandom;

/**
 * Stands in for the game: moves the bodies of a {@link Battle}, keeps them from standing in one another, and deals their blows and shots.
 * How a blow is made is much simpler than a creature's own fighting, so what this shows is how armies move, not how strong a troop is.
 */
public final class BattleSim {
    /** A body like a middling creature's: health, blow, blocks a tick at a walk, reach and width. */
    public static final Battle.Body BODY = new Battle.Body(20, 2.4, 0.11, 1.5, 0.9);
    public static final Battle.Body LEADER = new Battle.Body(70, 4, 0.13, 1.8, 1.3);
    /** Ticks between shots, and that a shot's mark is drawn for. */
    private static final int SHOT = 60;

    /** A shot in the air, for the replay. */
    public record Shot(int tick, double x, double z, double tx, double tz, boolean hit) {}

    public final Battle battle;
    public final java.util.List<Shot> shots = new java.util.ArrayList<>();
    private final SplittableRandom luck;
    private int[] ready;
    private final java.util.List<Fighter> all = new java.util.ArrayList<>();
    /** Nanoseconds spent in the battle's own minds. */
    public long minds, worst;
    public int blows, flanks, guarded, broken;
    /** Blows made, by kind, and what came of those that troops dealt troops. */
    public final java.util.Map<String, Integer> made = new java.util.TreeMap<>(), met = new java.util.TreeMap<>();
    /** When each was last hit, and last turned a blow aside, for the replay. */
    final java.util.Map<Fighter, Integer> hitAt = new java.util.HashMap<>(), turnedAt = new java.util.HashMap<>();
    /** Damage dealt, by side and sort of troop. */
    public final java.util.Map<String, Double> dealt = new java.util.TreeMap<>();

    public BattleSim(Battle battle, long seed) {
        this.battle = battle;
        luck = new SplittableRandom(seed ^ 0x5151);
        for (Army a : battle.armies) all.addAll(a.fighters);
        ready = new int[all.size()];
    }

    public void tick() {
        if (all.size() != battle.armies.get(0).fighters.size() + battle.armies.get(1).fighters.size()) { // a wave has come
            for (Army a : battle.armies) for (Fighter f : a.fighters) if (!all.contains(f)) all.add(f);
            ready = java.util.Arrays.copyOf(ready, all.size());
        }
        long from = System.nanoTime();
        battle.tick();
        long took = System.nanoTime() - from;
        minds += took;
        if (battle.now() > 200) worst = Math.max(worst, took);
        act();
    }

    /** Does what everyone wants now. */
    void act() {
        move();
        int start = luck.nextInt(all.size()); // nobody always strikes first
        for (int i = 0; i < all.size(); i++) {
            Fighter f = all.get((start + i) % all.size());
            shoot(f);
            blow(f);
        }
    }

    /** Who was taught what a player can teach troops, and who last hurt each. */
    java.util.function.Predicate<Fighter> taught = f -> false;
    private record Hurt(Fighter by, int at) {}
    private final java.util.Map<Fighter, Hurt> lastHurt = new java.util.HashMap<>();
    private static final java.util.Set<dev.primordia.core.skill.Talent> LESSONS = java.util.EnumSet.of(dev.primordia.core.skill.Talent.KIN_TRIP, dev.primordia.core.skill.Talent.KIN_HOLD, dev.primordia.core.skill.Talent.TWO_PIN);

    /** Chargers that ran onto stakes. */
    public int staked;

    private void move() {
        int now = battle.now();
        for (Fighter f : all) if (f.up() && f.staked > 0) {
            staked++;
            f.downUntil = now + 20;
            f.health -= f.staked * f.whole;
            if (f.health <= 0) battle.fell(f, luck.nextDouble() < 0.5);
        }
        for (int i = 0; i < all.size(); i++) {
            Fighter f = all.get(i);
            if (!f.up()) continue;
            double pace = now < f.downUntil ? 0 : f.pace * f.speed * battle.pace(f) * (battle.wades(f) ? dev.primordia.core.field.FieldWork.WADES : 1);
            double nx = f.x + f.goX * pace + f.pushX + f.thrownX, nz = f.z + f.goZ * pace + f.pushZ + f.thrownZ;
            f.thrownX = f.thrownZ = 0;
            if (f.aloft() || f.under() || !battle.ground.solid(nx, nz) || battle.ground.solid(f.x, f.z)) {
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

    private void shoot(Fighter f) {
        int now = battle.now();
        if (!f.up() || !f.shoots || f.foe == null || !f.foe.up() || now < f.downUntil || now < ready[f.id]) return;
        Fighter to = f.foe;
        double d = f.off(to);
        ready[f.id] = now + (int) ((SHOT + luck.nextInt(20)) * Skill.takes(f.tier));
        battle.loosed(f);
        double chance = (1 - (0.2 + 0.012 * d) * battle.strays(f)) * (to.group != null && to.group.shape() == Shape.LOOSE ? Blows.LOOSE : 1);
        boolean hit = luck.nextDouble() < chance;
        double off = hit ? 0 : 2.5;
        shots.add(new Shot(now, f.x, f.z, to.x + (luck.nextDouble() - 0.5) * off, to.z + (luck.nextDouble() - 0.5) * off, hit));
        if (hit) hurt(f, to, f.damage * Blows.shot(f, to, battle.ground), true);
    }

    private void blow(Fighter f) {
        if (!f.lands || !f.up() || !f.foe.up()) return;
        int now = battle.now();
        Fighter to = f.foe;
        blows++;
        if (!Blows.front(to, f.x, f.z)) flanks++;
        made.merge(f.blow == null ? "charge" : f.blow.name(), 1, Integer::sum);
        java.util.List<Fighter> swept = battle.swept(f);
        came(f, to, battle.land(f), now);
        for (Fighter o : swept) if (o.up()) came(f, o, battle.sweeps(f, o), now);
    }

    private void came(Fighter f, Fighter to, Battle.Blow blow, int now) {
        if (f.group != null && to.group != null) met.merge((f.blow == null ? "charge" : f.blow.name()) + " " + blow.met(), 1, Integer::sum);
        switch (blow.met()) {
            case GUARDED -> {
                guarded++;
                turnedAt.put(to, now);
            }
            case DODGED -> {}
            case STOPPED -> {
                f.downUntil = now + 20;
                hurt(to, f, to.damage * blow.times(), false);
            }
            case HIT, BROKEN -> {
                if (blow.knocks()) to.downUntil = now + 30;
                hurt(f, to, f.damage * blow.times(), false);
                if (to.broken(now)) broken++;
            }
        }
    }

    private void hurt(Fighter by, Fighter to, double damage, boolean shot) {
        to.health -= damage;
        hitAt.put(to, battle.now());
        if (by.group != null) dealt.merge(by.army.id + " " + by.group.type + (shot ? " shots" : ""), damage, Double::sum);
        battle.struck(by, to, damage, shot);
        if (!shot && to.health > 0 && taught.test(by)) {
            Hurt was = lastHurt.put(to, new Hurt(by, battle.now()));
            battle.lessons().landed(by, to, was != null && battle.now() - was.at <= dev.primordia.core.skill.TechniqueRules.PIN_WITHIN_TICKS ? was.by : null, LESSONS);
        }
        if (to.health <= 0) battle.fell(to, luck.nextDouble() < 0.5);
    }
}
