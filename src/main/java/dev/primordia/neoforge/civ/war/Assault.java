package dev.primordia.neoforge.civ.war;

import dev.primordia.core.battle.Breed;
import dev.primordia.core.battle.Hour;
import dev.primordia.core.battle.Nerves;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.war.AssaultEnd;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.neoforge.civ.rival.CityPeople;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One assault on a rival city, from the horn to its end (docs/sieges.md, "How it ends"): how many of each side are in the world, the courage of
 * each of them, those who run, and the last fight in the hall. The rules are {@link AssaultEnd} and {@link Nerves}. All of it is memory-only: a
 * world that closes calls the assault off.
 */
final class Assault {
    /** Without anybody to lead them for so long, the besiegers' troops may give up as a whole. */
    static final int LEADERLESS = 60 * SiegeRules.SECOND;
    /** So many besiegers inside bring the defenders of a quiet way in down on them, who look again this often. */
    private static final int HUNTED = 8, HUNTS = 5 * SiegeRules.SECOND;
    /** How near the hall one who runs is safe, and how long the besiegers' troops have to get away when they are called off. */
    private static final double SAFE = 5;
    /** One who runs is seen to for at least so long. */
    private static final int FLEES = 3 * SiegeRules.SECOND;
    private static final int GETS_AWAY = 20 * SiegeRules.SECOND;
    /** What the second bell gives every defender. */
    private static final double BELL_HEART = 25;
    /** Ticks a hunter has for each block to whoever it goes for, before it counts as unable to get there. */
    private static final int PER_BLOCK = 6;
    /** How far from its middle somebody is still in the hall fight. */
    private static final double IN_HALL = 40;

    /** Null until the garrison is on its walls. */
    private Nerves nerves;
    private final Set<UUID> known = new HashSet<>();
    /** The garrison without its militia, and both. */
    private int defended, all;
    /** The besiegers' troops who have come so far. */
    private int came;
    /** Defenders on their way to the hall with the ticks they have run, and those who got there: hired ones are nobody's troops. */
    private final Map<UUID, Integer> running = new LinkedHashMap<>();
    private final List<Squad> ran = new ArrayList<>();
    private int hired;
    private int away, quiet, retreating = -1;
    private long insideSince;
    /** Defenders who go for somebody, and until when. */
    private final Map<UUID, Long> hunts = new HashMap<>();
    private boolean offered;
    /** Ticks since the walls were won, or -1; and the sum of everybody's health in the hall, to see whether a blow falls. */
    private int hall = -1;
    private int still;
    private double health;
    /** The middle of the ground the hall is fought for on. */
    private Vec3 middle;
    boolean governorDown;
    /** Who stood on each side at the last look, those who wait counted (for the bar). */
    int ours, theirs;

    /** The doors of its Hall, from the first second; null where nothing is built that would hold anybody up. */
    @javax.annotation.Nullable
    HallDoors doors;

    /** Ticks until the horn, while both sides take their places; 0 once it has sounded. */
    private int horn;
    /** How long they may form up, and how near the walls somebody has the fight begin at once. */
    static final int FORMS = 60 * SiegeRules.SECOND;
    private static final double AT_THE_WALL = 12;

    /** Both sides take their places first, and nobody shoots until the horn. */
    void form() {
        horn = FORMS;
    }

    boolean forming() {
        return horn > 0;
    }

    int horn() {
        return horn / SiegeRules.SECOND;
    }

    /** The horn: it begins. */
    void sound(ServerLevel level, Sieges.Geo g, List<? extends LivingEntity> near) {
        if (horn <= 0) return;
        horn = 0;
        quiet = 0;
        for (LivingEntity e : near) if (e instanceof ServerPlayer p) level.playSound(null, p.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 4, 1);
    }

    boolean inHall() {
        return hall >= 0;
    }

    int away() {
        return away;
    }

    int ran() {
        return ran.size() + hired;
    }

    boolean runs(UUID id) {
        return running.containsKey(id);
    }

    /** Something came of what the besiegers do: the wait for a blow starts again. */
    void stirs() {
        quiet = 0;
    }

    /** The leader has them pull back. */
    void retreat() {
        if (retreating < 0) retreating = 0;
    }

    boolean retreats() {
        return retreating >= 0;
    }

    /** One second at the walls. {@code attackers} are the town's players there and their companions; its troops are added. */
    void second(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, List<LivingEntity> attackers, boolean still) {
        long now = WorldClock.now(server);
        if (doors == null && g.walled()) doors = new HallDoors(level, c, g);
        int people = attackers.size();
        boolean players = attackers.stream().anyMatch(ServerPlayer.class::isInstance);
        away = players || level.players().stream().anyMatch(p -> SiegeCamp.inCamp(s, p) && dev.primordia.neoforge.civ.rival.RivalCities.members(server, t).contains(p.getUUID())) ? 0 : away + SiegeRules.SECOND;
        quiet += SiegeRules.SECOND;
        if (horn > 0) {
            quiet = 0;
            horn -= SiegeRules.SECOND;
            boolean near = attackers.stream().anyMatch(a -> g.out(a.getX() - g.x() - 0.5, a.getZ() - g.z() - 0.5) < AT_THE_WALL);
            if (horn <= 0 || near || g.walled() && n.stormers.count() + n.stormers.waiting(level) == 0 && n.spawned) {
                horn = 1;
                sound(level, g, attackers);
            }
        }
        n.stormers.muster(level, t, attackers);
        SiegeAllies.muster(level, s, t, n.stormers);
        Ways ways = Ways.of(level, s, g, n, now); // who of them ram is known first
        if (retreating >= 0) n.stormers.runAll();
        List<CreatureEntity> up = CityGuards.fighting(level, n);
        int waits = n.reserves.left();
        int[] room = AssaultEnd.places(people + n.stormers.count() + n.stormers.waiting(level), up.size() + running.size() + waits);
        n.stormers.tick(level, s, g, n, attackers, ways, Math.max(0, room[0] - people), this);
        if (doors != null && !doors.struck()) doors.held();
        SiegeCamp.mend(level, s);
        if (n.spawned && !still) {
            n.reserves.tick(level, c, g, n, room[1] - running.size());
            LaneGuards.tick(level, s, g, n, ways, attackers);
        }
        if (n.spawned && nerves == null) begin(level, s, c, n, people);
        if (nerves != null) {
            nerves.more(true, n.stormers.came() - came); // a party that came later
            came = n.stormers.came();
            feel(level, s, g, n);
            seek(level, g, n, attackers, now);
        }
        n.stormers.report(level, nerves, n.stormers.standing() + n.stormers.waiting(level), CityGuards.fighting(level, n).size() + n.reserves.left(), horn());
    }

    private void begin(ServerLevel level, Sieges.Siege s, RivalCity c, Sieges.Night n, int people) {
        defended = n.garrison;
        all = Math.max(1, defended + GuardRules.militia(defended));
        double attack = people, defend = 0.5 * (all - defended);
        attack += n.stormers.strength(level);
        List<Squad> of = CityTroops.defenders(level.getServer(), c, defended);
        for (Squad x : of) defend += x.rank().strength();
        defend += Math.max(0, defended - of.size());
        came = n.stormers.came();
        nerves = new Nerves(level.random.nextLong(), people + came, attack, all, defend);
        quiet = 0;
    }

    // ---- courage ---------------------------------------------------------------------------------------------------

    /** Everybody's place is told, whoever fell since is felt, and those who have had enough turn and run. */
    private void feel(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n) {
        double morale = AssaultEnd.morale(s.empty);
        nerves.hour(Hour.at(level.getServer().overworld().getDayTime()));
        Breed theirs = Crossers.tested(s.city).or(() -> RivalCityData.get(level.getServer()).get(s.city).flatMap(c -> CityPeople.holds(level.getServer(), c)).map(Hearts::of)).orElse(Breed.NONE);
        for (CreatureEntity e : CityGuards.all(level, n)) {
            UUID id = e.getUUID();
            if (e.isDowned() || running.containsKey(id)) continue;
            if (known.add(id)) {
                Squad who = n.who.get(id);
                nerves.join(id, false, who == null ? CityGuards.isMilitia(e) ? 0 : 1 : who.rank().tier(), false, morale, theirs);
            }
            nerves.at(id, CityGuards.placeOf(n, e), e.getX(), e.getY(), e.getZ());
            Hearts.under(nerves, e);
            Hearts.worn(nerves, e);
        }
        n.stormers.feel(level, nerves, known);
        for (Stormers.Fall f : n.stormers.fallen()) {
            known.remove(f.who());
            nerves.fell(f.who(), f.by(), f.shot());
            quiet = 0;
        }
        for (UUID id : n.stormers.gone()) {
            known.remove(id);
            nerves.left(id);
        }
        for (UUID id : List.copyOf(known)) {
            if (n.stormers.has(id)) continue;
            CreatureEntity e = level.getEntity(id) instanceof CreatureEntity x ? x : null;
            if (e != null && e.isAlive() && !e.isDowned()) continue;
            known.remove(id);
            running.remove(id);
            hunts.remove(id);
            var blow = e == null ? null : e.getLastDamageSource();
            Entity by = blow == null ? null : blow.getEntity();
            nerves.fell(id, by == null ? null : by.getUUID(), blow != null && blow.getDirectEntity() != by);
            quiet = 0;
        }
        for (Nerves.Soldier x : nerves.second()) if (x.attacks) n.stormers.breaks(x.id); else if (level.getEntity(x.id) instanceof CreatureEntity e) breaks(g, e);
        Vec3 to = refuge(g);
        for (UUID id : List.copyOf(running.keySet())) {
            int ticks = running.merge(id, SiegeRules.SECOND, Integer::sum);
            if (!(level.getEntity(id) instanceof CreatureEntity e)) continue;
            if (ticks < FLEES || ticks < AssaultEnd.RUNS && e.position().distanceTo(to) > SAFE) continue;
            arrives(level, n, e);
        }
    }

    void forTestsBreak(ServerLevel level, Sieges.Night n, Sieges.Geo g, int many) {
        CityGuards.fighting(level, n).stream().filter(e -> !CityGuards.isMilitia(e)).limit(many).toList().forEach(e -> breaks(g, e));
    }

    /** Takes all their heart from the defenders. */
    void forTestsShake() { nerves.hearten(false, -1000); }

    int forTestsRunning() { return running.size(); }

    private static Vec3 refuge(Sieges.Geo g) {
        return Vec3.atBottomCenterOf(g.stand());
    }

    private void breaks(Sieges.Geo g, CreatureEntity e) {
        if (running.putIfAbsent(e.getUUID(), 0) != null) return;
        hunts.remove(e.getUUID());
        CityGuards.runs(e, BlockPos.containing(refuge(g)));
    }

    /** One who ran is out of the world: a soldier waits in the hall, and one of the militia has gone home. */
    private void arrives(ServerLevel level, Sieges.Night n, CreatureEntity e) {
        running.remove(e.getUUID());
        known.remove(e.getUUID());
        hunts.remove(e.getUUID());
        if (nerves != null) nerves.left(e.getUUID());
        boolean soldier = !CityGuards.isMilitia(e);
        Squad who = CityGuards.leaves(n, e);
        if (who != null) ran.add(who); else if (soldier) hired++;
    }

    // ---- nobody is left out of it ----------------------------------------------------------------------------------

    /** Defenders with nothing to do go for the besiegers who are inside, and one who can't get at anybody gives his place up. */
    private void seek(ServerLevel level, Sieges.Geo g, Sieges.Night n, List<LivingEntity> attackers, long now) {
        List<LivingEntity> inside = attackers.stream().filter(a -> a.isAlive() && (!g.walled() || Ways.inside(g, a.position()))).toList();
        if (inside.isEmpty()) {
            insideSince = 0;
            for (UUID id : hunts.keySet()) if (level.getEntity(id) instanceof CreatureEntity e) CityGuards.hunts(e, null);
            hunts.clear();
            return;
        }
        if (insideSince == 0) insideSince = now;
        List<CreatureEntity> up = CityGuards.fighting(level, n);
        // The strongest group whose way in nobody comes at.
        if (g.walled() && inside.size() >= HUNTED && now % HUNTS < SiegeRules.SECOND) {
            Map<String, List<CreatureEntity>> idle = new HashMap<>();
            for (CreatureEntity e : CityGuards.atWays(level, n)) {
                String way = LaneGuards.holds(n, e.getUUID());
                if (!hunts.containsKey(e.getUUID()) && inside.stream().noneMatch(a -> a.distanceTo(e) <= GuardRules.ALARM_LEASH) && !n.mind.pressed.contains(way)) idle.computeIfAbsent(way, k -> new ArrayList<>()).add(e);
            }
            idle.values().stream().max(Comparator.comparingInt(List::size)).ifPresent(group -> group.forEach(e -> hunt(e, inside, now)));
        }
        for (CreatureEntity e : up) {
            if (CityGuards.crews(e)) continue;
            UUID id = e.getUUID();
            Long until = hunts.get(id);
            long since = now - Math.max(insideSince, CityGuards.struckAt(e));
            if (since < SiegeRules.SECOND * 5 && until != null) hunts.put(id, now + AssaultEnd.IDLE_OUT);
            if (until == null) {
                if (since >= AssaultEnd.IDLE) hunt(e, inside, now);
            } else if (now >= until) arrives(level, n, e);
            else nearest(e, inside).ifPresent(a -> CityGuards.hunts(e, a.blockPosition()));
        }
        // Once only the crews of the engines are left, they leave them.
        if (up.stream().allMatch(CityGuards::crews) && n.reserves.left() == 0) for (CreatureEntity e : up) breaks(g, e);
    }

    private static java.util.Optional<LivingEntity> nearest(CreatureEntity e, List<LivingEntity> of) {
        return of.stream().min(Comparator.comparingDouble(a -> a.distanceToSqr(e)));
    }

    private void hunt(CreatureEntity e, List<LivingEntity> inside, long now) {
        LivingEntity a = nearest(e, inside).orElseThrow();
        if (CityGuards.onTheWall(e)) CityGuards.comeDown((ServerLevel) e.level(), e);
        CityGuards.hunts(e, a.blockPosition());
        hunts.put(e.getUUID(), now + AssaultEnd.IDLE_OUT + (long) (PER_BLOCK * a.distanceTo(e)));
    }

    // ---- how it ends -----------------------------------------------------------------------------------------------

    /** Whether the fight at the walls is over in this second, and what comes of it. */
    void end(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, List<LivingEntity> attackers) {
        if (retreating >= 0) {
            retreating += SiegeRules.SECOND;
            if (retreating >= GETS_AWAY || n.stormers.count() == 0) over(server, level, s, c, t, AssaultEnd.End.CALLED_OFF);
            return;
        }
        int players = (int) attackers.stream().filter(ServerPlayer.class::isInstance).count(), troops = n.stormers.standing() + n.stormers.waiting(level);
        if (nerves == null) { // nobody has come in sight of the walls yet
            if (away >= AssaultEnd.LEFT || quiet >= AssaultEnd.QUIET) over(server, level, s, c, t, AssaultEnd.End.CALLED_OFF);
            return;
        }
        int up = CityGuards.fighting(level, n).size(), waits = n.reserves.left();
        theirs = up + waits;
        ours = players + troops;
        s.meter = Math.max(0, Math.min(1, 1 - (theirs + running.size()) / (double) all));
        if (c.trait() == RivalTrait.DEVOUT && !n.secondBell && s.meter >= 1 / 3.0 && up > 0) {
            n.secondBell = true;
            nerves.hearten(false, BELL_HEART);
            level.playSound(null, g.bell(), PrimordiaSounds.SIEGE_ALARM.get(), SoundSource.BLOCKS, 3, 0.6f);
            Sieges.tell(server, t, Notify.text("civ.storm.second_bell", c.name()).withStyle(ChatFormatting.RED));
        }
        if (!offered && s.meter >= 0.5) {
            offered = true;
            Sieges.offer(server, s, c, t, n);
        }
        AssaultEnd.End end = AssaultEnd.walls(up, waits, running.size(), ran(), defended, troops, players, away, quiet);
        // With the walls won the Hall's doors are left, and then whoever ran behind them.
        if ((end == AssaultEnd.End.TAKEN || end == AssaultEnd.End.HALL) && doors != null && !doors.down()) {
            if (!doors.struck()) {
                quiet = 0;
                Sieges.tell(server, t, Notify.text("civ.storm.doors", c.name()).withStyle(ChatFormatting.GOLD));
                level.playSound(null, g.stand(), PrimordiaSounds.SIEGE_DRUM.get(), SoundSource.HOSTILE, 3, 0.8f);
            }
            if (doors.second(level, atDoors(level, n, attackers))) quiet = 0;
            if (troops == 0 && players == 0 && away >= AssaultEnd.LOST) end = AssaultEnd.End.LOST;
            else end = away >= AssaultEnd.LEFT || quiet >= AssaultEnd.QUIET ? AssaultEnd.End.CALLED_OFF : AssaultEnd.End.NONE;
            if (doors.down()) level.playSound(null, g.stand(), SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 4, 1.2f);
        }
        if (doors != null) dev.primordia.neoforge.civ.rival.RivalCities.storms(server, c, t, dev.primordia.core.civ.war.MachineRules.force(theirs + running.size() == 0 ? 1 : s.meter, doors.lost()));
        switch (end) {
            case TAKEN -> Sieges.win(server, level, s, c, t, g);
            case HALL -> toHall(server, level, s, c, t, g, n);
            case LOST, CALLED_OFF -> over(server, level, s, c, t, end);
            default -> {}
        }
    }

    private static List<LivingEntity> atDoors(ServerLevel level, Sieges.Night n, List<LivingEntity> players) {
        List<LivingEntity> out = new ArrayList<>(players);
        out.addAll(n.stormers.fighting());
        for (java.util.UUID id : n.attackers) if (!n.stormers.has(id) && level.getEntity(id) instanceof CreatureEntity companion) out.add(companion);
        return out;
    }

    /** Beaten off, or called off: the camp stands as it did, and whoever fell is out of the next fight too. */
    static void over(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Town t, AssaultEnd.End how) {
        Sieges.Night n = Sieges.nights().get(s.city);
        int[] fell = n == null ? new int[2] : CityGuards.settle(level, s.city, n, WorldClock.day(server) + RivalArmies.HEALED);
        int left = dev.primordia.neoforge.civ.rival.RivalCityData.get(server).get(s.city).orElse(c).guards(WorldClock.day(server));
        Sieges.tell(server, t, Notify.text(how == AssaultEnd.End.LOST ? "civ.storm.lost" : "civ.storm.called_off", c.name(), fell[0] + fell[1], fell[0], left).withStyle(ChatFormatting.YELLOW));
        toCamp(server, s);
        Sieges.after(server, s);
        Sieges.stand(server, s);
        RivalCity now = dev.primordia.neoforge.civ.rival.RivalCityData.get(server).get(s.city).orElse(c);
        if (Blockade.comesOut(level, s, now)) Blockade.sally(level, s, now, t);
    }

    /** The siege is a camp again. A gate that was beaten down stays down; one that was opened from inside is shut again. */
    static void toCamp(MinecraftServer server, Sieges.Siege s) {
        s.phase = SiegeRules.Phase.DECLARED;
        s.meter = 0;
        s.gathers = AssaultEnd.GATHERS;
        for (int i = 0; i < s.open.length; i++) s.open[i] = s.gates[i] >= 1;
        dev.primordia.neoforge.civ.rival.RivalCities.stormOver(server, s.city, s.town);
        dev.primordia.neoforge.civ.rival.RivalCities.putProgress(server, s.city, s.town, dev.primordia.core.civ.rival.AtlasView.FORCE, dev.primordia.core.civ.rival.AtlasView.KEPT, 0);
        Sieges.Data.get(server).setDirty();
    }

    // ---- the hall --------------------------------------------------------------------------------------------------

    /** The walls are won, and enough of those who held them stand in the hall: everybody else is put away, and it begins in a moment. */
    private void toHall(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n) {
        hall = 0;
        s.phase = SiegeRules.Phase.CAPTAIN;
        nerves = null;
        n.stormers.putAway();
        CityGuards.clearField(level, n);
        Sieges.Data.get(server).setDirty();
        level.playSound(null, g.stand(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 4, 0.8f);
        Sieges.tell(server, t, Notify.text(c.castle() ? "civ.storm.to_hall_castle" : "civ.storm.to_hall", c.name(), ran(), AssaultEnd.BEFORE_HALL / SiegeRules.SECOND).withStyle(ChatFormatting.GOLD));
    }

    /** One second of the hall. */
    void hallSecond(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, List<LivingEntity> attackers) {
        int was = hall;
        hall += SiegeRules.SECOND;
        if (hall < AssaultEnd.BEFORE_HALL) return;
        if (retreating >= 0) {
            over(server, level, s, c, t, AssaultEnd.End.CALLED_OFF);
            return;
        }
        if (was < AssaultEnd.BEFORE_HALL) {
            stage(level, s, c, g, n, attackers);
            return;
        }
        Vec3 mid = middle == null ? refuge(g) : middle;
        List<LivingEntity> ours = new ArrayList<>(attackers.stream().filter(a -> a.position().distanceTo(mid) <= IN_HALL).toList());
        List<CreatureEntity> foes = foes(level, n);
        n.stormers.inHall(level, n, foes, mid, attackers);
        ours.addAll(n.stormers.all());
        this.ours = ours.size();
        theirs = foes.size();
        double now = 0;
        for (LivingEntity e : ours) now += e.getHealth();
        for (LivingEntity e : foes) now += e.getHealth();
        still = Math.abs(now - health) < 1e-3 ? still + SiegeRules.SECOND : 0;
        health = now;
        AssaultEnd.End end = AssaultEnd.hall(foes.size(), ours.size(), still);
        if (end == AssaultEnd.End.TAKEN) Sieges.win(server, level, s, c, t, g);
        else if (end == AssaultEnd.End.LOST) over(server, level, s, c, t, end);
    }

    /** Those who still fight for the hall, the governor among them. */
    private List<CreatureEntity> foes(ServerLevel level, Sieges.Night n) {
        List<CreatureEntity> out = new ArrayList<>(CityGuards.standing(level, n));
        if (!governorDown && n.chief != null && level.getEntity(n.chief) instanceof CreatureEntity e && e.isAlive() && !e.isDowned()) out.add(e);
        return out;
    }

    /** Both sides take their places. */
    private void stage(ServerLevel level, Sieges.Siege s, RivalCity c, Sieges.Geo g, Sieges.Night n, List<LivingEntity> attackers) {
        HallSpots spots = HallSpots.of(level, c, g);
        middle = spots.middle();
        int many = AssaultEnd.hallDefends(ran() + 1); // the governor is one of them
        CityGuards.governor(level, c, g, n, spots.seat());
        n.pool.clear();
        ran.sort(Comparator.comparingInt((Squad q) -> q.rank().tier()).reversed());
        List<Squad> shoot = ran.stream().filter(q -> q.troop().filter(x -> x.role().kit() == GuardRules.Kit.WATCHER).isPresent()).toList();
        List<Squad> foot = ran.stream().filter(q -> !shoot.contains(q)).toList();
        n.pool.addAll(shoot);
        n.pool.addAll(foot);
        int shots = 0;
        for (int i = 1; i < many; i++) {
            // One who shoots and one on foot in turn, while there are both.
            boolean bow = shots < shoot.size() && shots < AssaultEnd.HALL_SHOOT && (i % 2 == 1 || i - 1 - shots >= foot.size() + hired);
            if (bow) shots++;
            CityGuards.inHall(level, c, g, n, bow ? GuardRules.Kit.WATCHER : i % 4 == 0 ? GuardRules.Kit.WARDEN : GuardRules.Kit.BRAWLER, spots.defender(level, bow ? shots - 1 : i - 1 - shots, bow));
        }
        int room = AssaultEnd.hallAttacks(many), at = 0;
        List<LivingEntity> first = new ArrayList<>(attackers);
        first.sort(Comparator.comparing(a -> !(a instanceof ServerPlayer)));
        for (LivingEntity a : first) {
            boolean player = a instanceof ServerPlayer;
            if (!player && at >= room) break;
            Vec3 to = spots.attacker(level, at++);
            a.stopRiding();
            a.fallDistance = 0;
            if (a instanceof ServerPlayer p) p.teleportTo(level, to.x, to.y, to.z, spots.yaw(), 0); else a.teleportTo(to.x, to.y, to.z);
        }
        n.stormers.enterHall(level, Math.max(0, room - at), at, spots);
        level.playSound(null, g.stand(), PrimordiaSounds.SIEGE_DRUM.get(), SoundSource.HOSTILE, 3, 0.8f);
    }
}
