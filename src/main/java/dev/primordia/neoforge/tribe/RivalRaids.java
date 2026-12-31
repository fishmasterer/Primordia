package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.nest.RaidRules;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.tribe.RaidWays;
import dev.primordia.core.tribe.RivalKind;
import dev.primordia.core.tribe.RivalRaidRules;
import dev.primordia.core.tribe.RivalRaidView;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeTactics;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Night raids on a tribe by its hostile rivals, built like the 0.11.0 Nest raids ({@code nest.Raids}): announced 30 s
 * ahead, 4 to 6 raiders led by an alpha come from the rival's side, go for the Totem, and take 15% of the food if
 * they reach it. Defeating them pays 50 DNA. Raiders are the rival's own members, so each one killed is a guard
 * defeated. Iron golems treat them as enemies. They never target Spawnlings (group-owned creatures can't).
 */
public final class RivalRaids {
    private RivalRaids() {}

    /** Server switch for tribe raids (spec: server config tribe.raids). */
    public static boolean enabled = true;
    static final String TAG_RAID = "PrimordiaRivalRaid";

    public enum Outcome { DEFENDED, FOOD_TAKEN, GAVE_UP, CALLED_OFF, SCARED_OFF }

    /** One raid on one tribe. */
    public static final class Raid {
        public final UUID tribe, rival;
        final String name;
        final int count;
        final long arriveAt;
        final List<CreatureEntity> raiders = new ArrayList<>();
        Optional<Outcome> outcome = Optional.empty();
        /** How it fights now; a line that breaks up charges. */
        TribeTactics.Raid way = TribeTactics.Raid.CHARGE;
        /** Those who have made their rush. */
        final Set<UUID> rushed = new HashSet<>();
        /** The line, and who goes round it for the food, by way of a spot to the side. */
        Tactics.Line line;
        CreatureEntity thief;
        Vec3 round;
        /** How far round the camp it comes from its rival's own side, radians ({@link RaidWays#turn}). */
        double turn;
        /** A frightened rival's raiders stand still until then, once a raid. */
        private long stopsUntil;
        private boolean frightened;

        Raid(UUID tribe, UUID rival, String name, int count, long arriveAt) {
            this.tribe = tribe;
            this.rival = rival;
            this.name = name;
            this.count = count;
            this.arriveAt = arriveAt;
        }

        public TribeTactics.Raid way() { return way; }

        /** For tests: fights this way from now on. */
        public void forTestsWay(TribeTactics.Raid w) { way = w; }

        public CreatureEntity thief() { return thief; }

        public boolean spawned() { return !raiders.isEmpty(); }

        /** For tests: where its raiders stand, from {@code totem}. */
        public List<String> standing(BlockPos totem) {
            return raiders.stream().map(c -> (c.isAlive() ? "" : "gone ") + c.blockPosition().subtract(totem).toShortString() + (c.getTarget() == null ? "" : " fighting")).toList();
        }
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Raid>> active = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a raid needs the chief at home, so the world closing calls it off (see register)
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> raiderIds = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashSet<>()); // memory-only: raiders spawned this session
    /** tribe → the last day it rolled, so each night rolls once. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> rolled = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: one roll a night; a restart may roll again

    static void register() {
        // The nightly roll runs on the wild events director's clock and switch (its tribe_raid event).
        WorldClock.every(10, RivalRaids::tickAll);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel().isClientSide()) return;
            if (e.getEntity().getPersistentData().getBoolean(TAG_RAID) && !raiderIds.get().contains(e.getEntity().getUUID())) e.setCanceled(true);
            // Raiders count as enemies for iron golems, so a tribe next to a village is defended by its golems.
            if (e.getEntity() instanceof IronGolem g)
                g.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(g, CreatureEntity.class, 10, true, false, RivalRaids::isRaider));
        });
        // Closing the world takes the chief away, which calls a raid off; the raiders leave now.
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> stopping(e.getServer()));
    }

    public static void stopping(MinecraftServer server) {
        for (Raid r : List.copyOf(active.get().values())) end(server, r, Outcome.CALLED_OFF);
        active.get().clear();
        raiderIds.get().clear();
        rolled.get().clear();
    }

    public static boolean isRaider(LivingEntity e) {
        return e.getPersistentData().getBoolean(TAG_RAID);
    }

    public static Optional<Raid> raidOn(UUID tribe) {
        return Optional.ofNullable(active.get().get(tribe));
    }

    /** The way the raid on this tribe comes from, seen from its Totem: a vector of length 1. */
    static Optional<Vec3> from(MinecraftServer server, Tribe t) {
        return raidOn(t.id()).flatMap(r -> RivalSavedData.get(server).get(r.rival).map(v -> from(t, v, r)));
    }

    private static Vec3 from(Tribe t, RivalTribe rival, Raid r) {
        double a = Math.atan2(rival.camp().z() - t.totem().z(), rival.camp().x() - t.totem().x()) + r.turn;
        return new Vec3(Math.cos(a), 0, Math.sin(a));
    }

    /** A drum sounded at {@code pos}: a frightened rival's raiders near it stop and listen, once a raid, until they are struck. */
    static void drumSounds(MinecraftServer server, Tribe t, Vec3 pos) {
        Raid r = active.get().get(t.id());
        if (r == null || r.frightened || !r.spawned() || r.raiders.stream().noneMatch(c -> c.isAlive() && c.position().distanceTo(pos) <= dev.primordia.core.tribe.DrumRules.SEES)
                || RivalSavedData.get(server).get(r.rival).filter(v -> v.kind() == RivalKind.FRIGHTENED).isEmpty()) return;
        r.frightened = true;
        r.stopsUntil = WorldClock.now(server) + RaidWays.STOPS;
        for (ServerPlayer p : TribeTools.side(server, t)) Notify.bar(p, Notify.Tone.NEWS, "tribe.rival_raids.drum_stops_them", r.name);
    }

    /** Whether they stand and listen to a drum still. */
    private static boolean listens(Raid r, List<CreatureEntity> alive, long now) {
        if (now >= r.stopsUntil) return false;
        if (alive.stream().anyMatch(c -> c.getLastHurtByMob() != null && c.tickCount - c.getLastHurtByMobTimestamp() < 20)) {
            r.stopsUntil = 0;
            return false;
        }
        for (CreatureEntity c : alive) {
            Tactics.forget(c.getUUID());
            c.setTarget(null);
            c.getNavigation().stop();
        }
        return true;
    }

    /** The HUD's raid banner for a tribe. */
    public static RivalRaidView view(MinecraftServer server, UUID tribe) {
        Raid r = active.get().get(tribe);
        if (r == null) return RivalRaidView.NONE;
        Optional<Tribe> t = TribeSavedData.get(server).get(tribe);
        Optional<RivalTribe> rv = RivalSavedData.get(server).get(r.rival);
        if (t.isEmpty() || rv.isEmpty()) return RivalRaidView.NONE;
        int secs = (int) Math.max(0, (r.arriveAt - WorldClock.now(server)) / 20);
        Vec3 from = from(t.get(), rv.get(), r).scale(1000);
        return new RivalRaidView(true, r.name, secs, RivalRaidView.bearing(0, 0, (int) from.x, (int) from.z));
    }

    /**
     * Once a second at night, from the wild events director: each tribe whose chief is home rolls once a night for a
     * rival's raid, at {@code nightly} times the rival's personality scale.
     */
    public static void nightlyRoll(MinecraftServer server, double nightly) {
        if (!dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RAIDS)
                || !dev.primordia.neoforge.PrimordiaConfig.hostileAllowed(server)) return;
        long dayTime = WorldClock.dayTime(server);
        if (!RaidRules.isNight(dayTime)) return;
        long today = RaidRules.day(dayTime);
        RivalSavedData data = RivalSavedData.get(server);
        for (Tribe t : TribeSavedData.get(server).all()) {
            if (TribeMove.underway(server, t.id())) continue; // nobody raids a tribe on the move
            if (active.get().containsKey(t.id()) || rolled.get().getOrDefault(t.id(), -1L) == today) continue;
            // A town is raided by rival cities instead (civ.war.TownRaids).
            if (dev.primordia.neoforge.civ.TownSavedData.get(server).get(t.id()).isPresent()) continue;
            if (t.population() < dev.primordia.core.tribe.NightRules.MIN_MEMBERS) continue; // a camp this small has nobody to defend it
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            double dist = chief == null || !chief.level().dimension().location().toString().equals(t.totem().dim()) ? Double.MAX_VALUE
                    : Math.sqrt(chief.blockPosition().distSqr(Tribes.totemPos(t)));
            if (dist > RivalRaidRules.CHIEF_RANGE) continue; // roll later tonight, if the chief comes home
            rolled.get().put(t.id(), today);
            if (!RivalRaidRules.eligible(enabled, true, dist, today, data.lastRaidDay(t.id()))) continue;
            // Nether rivals never raid through a portal (Nether design: raids go one way in the first version).
            Optional<RivalTribe> raider = RivalRaidRules.raider(data.of(t.id()).stream().filter(r -> !r.nether() && !EarlyDeeds.atPeace(server, r.id()) && LowTribes.comes(chief.serverLevel(), t, r)).toList(),
                    r -> Rivals.meter(server, r));
            if (raider.isEmpty() || !RivalRaidRules.rolls(chief.getRandom().nextDouble(), raider.get().personality().raidChanceScale(), level().chance(nightly))) continue;
            start(server, t, raider.get(), RivalRaidRules.WARNING_TICKS * (scouted(server, t) ? dev.primordia.core.nest.NestScouting.WARNING : 1));
            data.raided(t.id(), today);
        }
    }

    /** A fed tribe with a Watch Post sees raids coming, as a Nest with a scout does; so does a town's scout. */
    static boolean scouted(MinecraftServer server, Tribe t) {
        return !t.starving() && (TribeRoles.work(server, t).built(dev.primordia.core.tribe.HutKind.WATCH_POST) > 0 || t.members().stream().anyMatch(m -> m.role().equals(dev.primordia.core.job.JobCatalogue.SCOUT)));
    }

    private static RivalRaidRules.Level level() {
        return dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.TRIBE_RAID_LEVEL);
    }

    /** Players of the tribe's team, the chief counted, near enough to its Totem to fight for it. */
    static int playersHome(MinecraftServer server, Tribe tribe) {
        BlockPos totem = Tribes.totemPos(tribe);
        return (int) TribeTools.side(server, tribe).stream().filter(p -> !p.isSpectator()
                && p.level().dimension().location().toString().equals(tribe.totem().dim())
                && p.blockPosition().distSqr(totem) <= RivalRaidRules.CHIEF_RANGE * RivalRaidRules.CHIEF_RANGE).count();
    }

    /** Announces a raid by {@code rival} on {@code tribe}; raiders arrive after {@code warningTicks}. */
    public static Raid start(MinecraftServer server, Tribe tribe, RivalTribe rival, int warningTicks) {
        boolean open = rival.dwelling() == Dwelling.LAND && !CampGround.covered(Tribes.levelOf(server, tribe), Tribes.totemPos(tribe));
        double turn = open ? RaidWays.turn(rival.kind(), RivalSavedData.get(server).beatenAtDrum(rival.id()), server.overworld().getRandom().nextDouble()) : 0;
        if (turn != 0) warningTicks = Math.max(warningTicks, RaidWays.WARNING);
        int count = Math.min(rival.members(), dev.primordia.neoforge.PrimordiaConfig.raidSizeFor(server,
                RivalRules.raidSize(rival.members(), new java.util.Random(server.overworld().getGameTime()), Rivals.wonCount(server, tribe.id()))));
        count = Math.min(rival.members(), level().size(count) + RivalRaidRules.teamRaiders(playersHome(server, tribe)));
        Raid raid = new Raid(tribe.id(), rival.id(), rival.name(), count, WorldClock.now(server) + warningTicks);
        raid.way = TribeTactics.raid(RivalSavedData.get(server).lastRaidDay(tribe.id()) < 0, count,
                open, server.overworld().getRandom().nextDouble(), RaidWays.holds(rival.kind()));
        raid.turn = turn;
        active.get().put(tribe.id(), raid);
        TribeTools.raidBegan(server, tribe); // a guard strikes the Alarm Drum (brief T5)
        ServerPlayer chief = server.getPlayerList().getPlayer(tribe.chief());
        if (chief != null) {
            var why = Notify.text("tribe.rival_raids.they_arrive_in");
            if (rival.dwelling() == Dwelling.WATER) why.append(". ").append(Notify.text("tribe.rival_raids.from_every_side"));
            else if (turn != 0) why.append(". ").append(Notify.text("tribe.rival_raids.another_way", way(tribe, rival, raid)));
            else if (scouted(server, tribe)) why.append(". ").append(Notify.text(TribeRoles.folds(server, tribe.id()) ? "tribe.rival_raids.post_saw" : "nest.scout.raid",
                    way(tribe, rival, raid)));
            if (rival.dwelling() == Dwelling.LAND) switch (rival.kind()) {
                case HUNGRY -> why.append(" ").append(Notify.text("tribe.rival_raids.manner_hungry"));
                case PROUD -> why.append(" ").append(Notify.text("tribe.rival_raids.manner_proud"));
                case FRIGHTENED -> why.append(" ").append(Notify.text("tribe.rival_raids.manner_frightened"));
                default -> { }
            }
            Notify.Toast.of("alert.raid").title("tribe.rival_raids.are_coming_raid_totem", rival.name()).detail(why).icon(dev.primordia.neoforge.Primordia.TOTEM_ITEM.get())
                    .about(SpeciesRegistry.get(server).find(rival.species()).map(x -> java.util.Collections.nCopies(Math.min(3, raid.count), x.body())).orElse(List.of()))
                    .arrives(warningTicks).alert().send(chief);
            chief.serverLevel().playSound(null, chief.blockPosition(), PrimordiaSounds.WAR_HORN.get(), SoundSource.HOSTILE, 0.8f, 1.1f);
        }
        return raid;
    }

    private static String way(Tribe t, RivalTribe rival, Raid r) {
        Vec3 from = from(t, rival, r);
        return dev.primordia.neoforge.util.Where.compass(from.x * 100, from.z * 100);
    }

    static void tickAll(MinecraftServer server) {
        for (Raid r : List.copyOf(active.get().values())) tick(server, r);
    }

    static void tick(MinecraftServer server, Raid r) {
        Optional<Tribe> t = TribeSavedData.get(server).get(r.tribe);
        Optional<RivalTribe> rival = RivalSavedData.get(server).get(r.rival);
        ServerLevel level = t.map(tr -> Tribes.levelOf(server, tr)).orElse(null);
        ServerPlayer chief = t.map(tr -> server.getPlayerList().getPlayer(tr.chief())).orElse(null);
        if (t.isEmpty() || rival.isEmpty() || rival.get().won() || level == null || chief == null || chief.level() != level) {
            end(server, r, Outcome.CALLED_OFF);
            return;
        }
        Vec3 centre = Vec3.atBottomCenterOf(Tribes.totemPos(t.get()));
        if (chief.position().distanceTo(centre) > RivalRaidRules.CHIEF_RANGE) { end(server, r, Outcome.CALLED_OFF); return; }
        long now = WorldClock.now(server);
        if (now >= r.arriveAt && TribeGiants.guestOf(level, t.get()).isPresent()) { end(server, r, Outcome.SCARED_OFF); return; }
        if (!r.spawned()) {
            if (now >= r.arriveAt) spawn(level, t.get(), rival.get(), r);
            if (!r.spawned() && now >= r.arriveAt) end(server, r, Outcome.CALLED_OFF);
            return;
        }
        List<CreatureEntity> alive = new ArrayList<>();
        for (CreatureEntity c : r.raiders) {
            if (c.isAlive() && !c.isRemoved()) alive.add(c);
            else if (c.getRemovalReason() != null && !c.getRemovalReason().shouldDestroy()) { end(server, r, Outcome.CALLED_OFF); return; }
        }
        if (alive.isEmpty()) { end(server, r, Outcome.DEFENDED); return; }
        if (now > r.arriveAt + RivalRaidRules.GIVE_UP_TICKS) { end(server, r, Outcome.GAVE_UP); return; }
        Tribe tribe = t.get();
        if (listens(r, alive, now)) return;
        fight(level, tribe, r, alive, centre);
        for (CreatureEntity c : alive) {
            if (c.position().distanceToSqr(centre) <= RivalRaidRules.REACH * RivalRaidRules.REACH) {
                end(server, r, Outcome.FOOD_TAKEN);
                return;
            }
            if (Tactics.holds(c) || Tactics.rushes(c)) continue;
            BlockPos totem = Tribes.totemPos(tribe);
            if (c == r.thief && r.way == TribeTactics.Raid.HOLD && sneaks(c, r, totem)) continue;
            // Somebody behind the rock can't be fought: it goes on along the way in instead of standing over them.
            if (c.getTarget() != null && !CampWay.meets(level, totem, c, c.getTarget())) c.setTarget(null);
            if (c.getTarget() == null) {
                LivingEntity target = nearestTarget(level, c, tribe, alive);
                if (target != null) c.setTarget(target);
                else if (c.getNavigation().isDone() || dev.primordia.neoforge.util.Ticks.every(c, 40)) CampWay.approach(level, c, totem, 1.15);
            }
        }
    }

    /** Raiders fight as {@link TribeTactics.Raid} says: they rush whoever comes to meet them, or stand in a line while one goes round it. */
    private static void fight(ServerLevel level, Tribe tribe, Raid r, List<CreatureEntity> alive, Vec3 centre) {
        if (r.way == TribeTactics.Raid.HOLD) {
            boolean thief = r.thief != null && alive.contains(r.thief);
            List<CreatureEntity> line = alive.stream().filter(c -> c != r.thief).toList();
            if (thief && !line.isEmpty()) {
                List<LivingEntity> foes = targets(level, tribe, r.line.at, RivalRaidRules.AGGRO_RANGE + 4);
                if (Tactics.stand(level, line, r.line, foes, true)) return;
            }
            line.forEach(c -> Tactics.forget(c.getUUID())); // the thief is caught, or they have had enough
            r.way = TribeTactics.Raid.CHARGE;
        }
        List<CreatureEntity> fresh = alive.stream().filter(c -> !r.rushed.contains(c.getUUID())).toList();
        if (fresh.isEmpty()) return;
        Map<CreatureEntity, LivingEntity> near = new HashMap<>();
        for (CreatureEntity c : fresh) {
            List<LivingEntity> foes = targets(level, tribe, c.position(), RivalRaidRules.AGGRO_RANGE).stream().filter(f -> CampWay.meets(level, Tribes.totemPos(tribe), c, f)).toList();
            if (!foes.isEmpty()) near.put(c, foes.getFirst());
        }
        if (near.isEmpty()) return;
        List<CreatureEntity> go = List.copyOf(near.keySet());
        go.forEach(c -> r.rushed.add(c.getUUID()));
        Tactics.rush(go, near.values().stream().distinct().toList().size() > 1 ? near.values().stream().distinct().toList()
                : targets(level, tribe, go.getFirst().position(), RivalRaidRules.AGGRO_RANGE));
    }

    /** The thief keeps out of everybody's way: round the side first, then straight for the food. It fights only whoever struck it. Whether it goes on. */
    private static boolean sneaks(CreatureEntity c, Raid r, BlockPos totem) {
        if (c.getLastHurtByMob() != null && c.tickCount - c.getLastHurtByMobTimestamp() < 60) return false;
        c.setTarget(null);
        if (r.round != null && (c.position().subtract(r.round).horizontalDistance() < 3 || c.tickCount > 600)) r.round = null;
        if (!c.getNavigation().isDone() && !dev.primordia.neoforge.util.Ticks.every(c, 20)) return true;
        if (r.round == null || !c.getNavigation().moveTo(r.round.x, r.round.y, r.round.z, 1.2)) {
            r.round = null;
            CampWay.approach((ServerLevel) c.level(), c, totem, 1.2);
        }
        return true;
    }

    /** The chief, if no Spawnling, and the standing members of the tribe round {@code at}, nearest first. */
    static List<LivingEntity> targets(ServerLevel level, Tribe tribe, Vec3 at, double range) {
        List<LivingEntity> out = new ArrayList<>();
        AABB box = new AABB(at, at).inflate(range);
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, box, p -> p.isAlive() && !p.isCreative() && !p.isSpectator()))
            if (RivalRules.mayTarget(Stages.isSpawnling(p), p.getUUID().equals(tribe.chief()), false)) out.add(p);
        out.addAll(level.getEntitiesOfClass(CreatureEntity.class, box, m -> m.isAlive() && !m.isDowned() && tribe.has(m.getUUID())));
        out.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(at)));
        return out;
    }

    /** Blocks further off that one of the tribe counts as for each raider already on it. */
    private static final double CROWDED = 5;

    /** The nearest of the chief and the tribe, those counting as further off who have raiders on them already; never a Spawnling. */
    static LivingEntity nearestTarget(ServerLevel level, CreatureEntity raider, Tribe tribe, List<CreatureEntity> others) {
        return targets(level, tribe, raider.position(), RivalRaidRules.AGGRO_RANGE).stream().filter(e -> CampWay.meets(level, Tribes.totemPos(tribe), raider, e))
                .min(java.util.Comparator.comparingDouble(e -> e.distanceTo(raider) + CROWDED * others.stream().filter(o -> o != raider && o.getTarget() == e).count())).orElse(null);
    }

    static void spawn(ServerLevel level, Tribe t, RivalTribe rival, Raid r) {
        Optional<Genome> body = SpeciesRegistry.get(level.getServer()).find(rival.species()).map(s -> s.body());
        if (body.isEmpty()) return;
        var rng = level.getRandom();
        double toward = Math.atan2(rival.camp().z() - t.totem().z(), rival.camp().x() - t.totem().x()) + r.turn;
        Set<BlockPos> taken = new HashSet<>();
        BlockPos post = Tribes.totemPos(t);
        boolean swim = rival.dwelling() == Dwelling.WATER;
        // People of the caves find a way in through other caves, and dig one where there is none.
        boolean dig = rival.dwelling() == Dwelling.UNDERGROUND && CampGround.covered(level, post);
        List<BlockPos> tunnel = dig && CampWay.deepArrival(level, post, toward, RivalRaidRules.SPAWN_MAX, taken).isEmpty() ? Breach.dig(level, t.id(), post, toward) : List.of();
        for (int i = 0; i < r.count; i++) {
            double angle = swim ? rng.nextDouble() * Math.PI * 2 : toward + (rng.nextDouble() - 0.5) * 0.8; // out of the sea they come from every side
            double dist = RivalRaidRules.SPAWN_MIN + rng.nextDouble() * (RivalRaidRules.SPAWN_MAX - RivalRaidRules.SPAWN_MIN);
            int x = t.totem().x() + (int) Math.round(Math.cos(angle) * dist), z = t.totem().z() + (int) Math.round(Math.sin(angle) * dist);
            if (!level.isLoaded(new BlockPos(x, 0, z))) continue;
            BlockPos at = !tunnel.isEmpty() ? tunnel.get(i % tunnel.size())
                    : dig ? CampWay.deepArrival(level, post, angle, dist, taken).orElseGet(() -> CampWay.arrival(level, post, angle, dist, taken)) : CampWay.arrival(level, post, angle, dist, taken);
            taken.add(at);
            if (swim) for (int up = rng.nextInt(dev.primordia.core.tribe.LowTribeRules.SWIM_IN + 1); up > 0 && CampGround.clear(level, at.above(2), true) && level.getFluidState(at.above(3)).is(net.minecraft.tags.FluidTags.WATER); up--) at = at.above();
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.setGenome(body.get());
            c.setDwelling(rival.dwelling());
            c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, rng.nextFloat() * 360, 0);
            c.setGroupOwner(Owner.settlement(rival.id()));
            c.setPersistenceRequired();
            c.getPersistentData().putBoolean(TAG_RAID, true);
            c.getPersistentData().putUUID(RivalCamps.TAG_RIVAL, rival.id());
            c.refreshBelonging();
            KinDress.fighter(rival, c, i == 0);
            if (!swim && RaidRules.isNight(WorldClock.dayTime(level.getServer()))) c.setTribeTool(CampBlocks.RAID_TORCH.getId().getPath()); // seen coming from afar
            if (i == 0) {
                c.setCustomName(Component.literal(rival.name() + " alpha").withStyle(ChatFormatting.GOLD));
                c.addEffect(new MobEffectInstance(MobEffects.GLOWING, RivalRaidRules.GIVE_UP_TICKS + 200, 0, false, false));
            }
            Rivals.toughen(level.getServer(), rival, c);
            raiderIds.get().add(c.getUUID());
            RivalCamps.adopt(c);
            if (!level.addFreshEntity(c)) { raiderIds.get().remove(c.getUUID()); continue; }
            c.addTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG);
            r.raiders.add(c);
        }
        ServerPlayer chief = level.getServer().getPlayerList().getPlayer(t.chief());
        if (r.spawned() && !tunnel.isEmpty() && chief != null) Notify.alert(chief, "tribe.rival_raids.through_the_rock", rival.name(), dev.primordia.neoforge.util.Where.compass(tunnel.getFirst().getX() - post.getX(), tunnel.getFirst().getZ() - post.getZ()));
        Vec3 centre = Vec3.atBottomCenterOf(post);
        Vec3 out = r.raiders.stream().map(c -> c.position().subtract(centre)).reduce(Vec3.ZERO, Vec3::add).multiply(1, 0, 1).normalize();
        double before = DrumPosts.raidLine(t.id(), centre, out); // beyond the tribe's own line, if a drum called it out here
        Vec3 stands = KinFight.ground(level, centre.add(out.scale(before)));
        // From all sides, or with a cliff or water where they would stand, they charge.
        if (r.way == TribeTactics.Raid.HOLD && r.raiders.size() >= 3 && out.lengthSqr() > 0.5 && Math.abs(stands.y - centre.y) <= 5 && level.getFluidState(BlockPos.containing(stands).below()).isEmpty()) {
            r.line = new Tactics.Line(centre.add(out.scale(before)), out.scale(-1), level.getServer().overworld().getGameTime());
            r.thief = r.raiders.getLast();
            r.round = centre.add(new Vec3(-out.z, 0, out.x).scale((r.thief.getId() & 1) == 0 ? 16 : -16)).add(out.scale(-4));
        } else r.way = TribeTactics.Raid.CHARGE;
        if (r.spawned() && chief != null) Notify.alert(chief, r.way == TribeTactics.Raid.HOLD ? "tribe.rival_raids.they_hold" : "tribe.rival_raids.they_charge", rival.name());
        if (r.spawned()) Alliances.raidArrived(level.getServer(), r);
    }

    /** A raider died: the rival loses that member. */
    static void raiderDied(MinecraftServer server, CreatureEntity c) {
        raiderIds.get().remove(c.getUUID());
        RivalCamps.rivalOf(c).ifPresent(id -> Rivals.raiderDefeated(server, id));
    }

    /** Test hook: a raid comes to its end. */
    public static void endForTests(MinecraftServer server, Raid r, Outcome outcome) { end(server, r, outcome); }

    static void end(MinecraftServer server, Raid r, Outcome outcome) {
        r.outcome = Optional.of(outcome);
        if (outcome != Outcome.CALLED_OFF && outcome != Outcome.SCARED_OFF) { // those say nothing about the drums
            RivalSavedData kept = RivalSavedData.get(server);
            kept.beatenAtDrum(r.rival, RaidWays.beaten(kept.beatenAtDrum(r.rival), outcome == Outcome.DEFENDED && DrumPosts.heldInRaid(r.tribe), r.turn != 0));
        }
        active.get().remove(r.tribe);
        Alliances.raidEnded(r.tribe);
        Optional<Tribe> t = TribeSavedData.get(server).get(r.tribe);
        ServerPlayer chief = t.map(tr -> server.getPlayerList().getPlayer(tr.chief())).orElse(null);
        switch (outcome) {
            case DEFENDED -> {
                t.ifPresent(tr -> KinStories.held(server, tr, r.name));
                t.ifPresent(tr -> dev.primordia.neoforge.weapon.Weapons.win(server, tr.chief(), 1, r.name));
                // Every raider fell before the Totem, so no hut burned: just what a Warlike one wants to see.
                if (RivalSavedData.get(server).get(r.rival).filter(x -> x.kind() == dev.primordia.core.tribe.RivalKind.WARLIKE).isPresent()) RivalMeetings.met(server, r.rival);
                if (chief != null) {
                    Notify.event(chief, "tribe", "tribe.rival_raids.tribe_beat_off_raiders", r.name);
                    Progression.giveDna(chief, RivalRaidRules.DEFENDED_DNA, "defended the tribe");
                }
            }
            case FOOD_TAKEN -> {
                int food = t.map(Tribe::food).orElse(0);
                int taken = t.isEmpty() ? 0 : Tribes.takeFood(server, r.tribe, RivalRaidRules.foodTaken(food));
                RivalSavedData.get(server).get(r.rival).ifPresent(rv -> RivalSavedData.get(server).put(rv.gather(taken)));
                // The raiders carry it off the Larder's food pile, so the pile shrinks at once (brief T4).
                if (taken > 0) TribeSavedData.get(server).get(r.tribe).ifPresent(after -> {
                    ServerLevel pileLevel = Tribes.levelOf(server, after);
                    if (pileLevel != null) FoodPile.show(server, pileLevel, after);
                });
                if (chief != null) dev.primordia.neoforge.util.Notify.event(chief, "tribe", Component.literal(taken > 0
                        ? "The " + r.name + " raiders reached your Totem and carried off " + taken + " food."
                        : "The " + r.name + " raiders reached your Totem, found no food and left.").withStyle(ChatFormatting.RED));
                // Tougher tribes carry fire: with the Totem reached, a hut burns too.
                if (t.isPresent() && RivalRules.torches(Rivals.wonCount(server, r.tribe)))
                    TribeHuts.torch(server, t.get()).ifPresent(hut -> {
                        if (chief != null) dev.primordia.neoforge.util.Notify.alert(chief, "tribe.rival_raids.raiders_burn_hut", r.name, hut);
                    });
            }
            case GAVE_UP -> {
                if (chief != null) Notify.news(chief, Notify.Tone.NOTE, "tribe.rival_raids.raiders_give_up_head", r.name);
            }
            case SCARED_OFF -> {
                if (chief != null) Notify.event(chief, "tribe", "tribe.rival_raids.scared_off", r.name);
            }
            case CALLED_OFF -> {
            }
        }
        for (CreatureEntity c : r.raiders) {
            raiderIds.get().remove(c.getUUID());
            Tactics.forget(c.getUUID());
            RivalCamps.disown(c);
            if (c.isAlive() && !c.isRemoved()) {
                if (c.level() instanceof ServerLevel sl) sl.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.5, c.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
                c.discard();
            }
        }
        t.map(tr -> Tribes.levelOf(server, tr)).ifPresent(level -> Breach.close(level, r.tribe));
    }

    /** Cleared between game tests. */
    public static void reset() {
        Alliances.reset();
        active.get().clear();
        raiderIds.get().clear();
        rolled.get().clear();
    }
}
