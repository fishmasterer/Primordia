package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.anim.Activity;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeLifeRules;
import dev.primordia.core.tribe.TribeLifeRules.Phase;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tribe life between jobs, so a camp looks lived in: the dusk gathering at the hearth with dancing, eating and a drum,
 * sleeping round the fire at night, idle members chatting, hatchlings playing tag, and a cheer when the chief comes
 * home. The rules and the games they come from are in {@link TribeLifeRules}. Nothing here is saved, and none of it
 * changes food, DNA or work numbers: only workers' time at the dusk gathering (about two minutes a day).
 */
public final class TribeLife {
    private TribeLife() {}

    /** The gathering outranks jobs (5) like the evening bell does for villagers; orders (3) and fighting (4) win. */
    static final int GATHER_PRIORITY = 4, FREE_PRIORITY = 6;
    /** How far from the Totem a campfire counts as the tribe's hearth. */
    static final int HEARTH_RANGE = 10;

    public static void register() {
        HutLife.register();
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
    }

    public static void add(CreatureEntity c, GoalSelector goals) {
        goals.addGoal(GATHER_PRIORITY, new GatherGoal(c));
        goals.addGoal(GATHER_PRIORITY, new SleepGoal(c)); // the routine (ladder rung 5) comes before the job
        goals.addGoal(GATHER_PRIORITY, new MealGoal(c));
        goals.addGoal(GATHER_PRIORITY, new SquareGoal(c));
        goals.addGoal(GATHER_PRIORITY, new SceneGoal(c));
        goals.addGoal(GATHER_PRIORITY, new MendGoal(c));
        goals.addGoal(GATHER_PRIORITY, new ArmFetch.FetchGoal(c));
        goals.addGoal(FREE_PRIORITY, new ChatGoal(c));
        goals.addGoal(FREE_PRIORITY, new PlayGoal(c));
        goals.addGoal(GATHER_PRIORITY, new DoorGoal(c)); // takes no body part, so it runs beside whatever they are doing
    }

    // ---- shared -----------------------------------------------------------------------------------------------

    /** A member free for camp life: in a tribe on the Work order, standing, not picked to follow, not fighting. */
    static Optional<Tribe> free(CreatureEntity c) {
        if (c.getTarget() != null || c.isOrderedToSit() || TribeGoals.away(c)) return Optional.empty();
        return TribeGoals.tribe(c).filter(t -> TribeGoals.order(c, t) == TribeOrder.WORK);
    }

    static Phase phase(CreatureEntity c) {
        return TribeLifeRules.phase(c.level().getDayTime());
    }

    static int indexOf(Tribe t, UUID member) {
        List<TribeMember> ms = t.members();
        for (int i = 0; i < ms.size(); i++) if (ms.get(i).id().equals(member)) return i;
        return 0;
    }

    private record Hearth(BlockPos pos, long found) {}
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Hearth>> HEARTHS = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: camp life around each hearth, rebuilt from the world

    /** The tribe's hearth: the nearest campfire to the Totem within {@link #HEARTH_RANGE}, else the Totem. Rechecked every 10 seconds. */
    static BlockPos hearth(ServerLevel level, Tribe t) {
        long now = level.getGameTime();
        Hearth h = HEARTHS.get().get(t.id());
        if (h != null && now - h.found() < 200) return h.pos();
        BlockPos totem = Tribes.totemPos(t);
        boolean wet = CampGround.wet(level, totem);
        BlockPos pos = BlockPos.findClosestMatch(totem, HEARTH_RANGE, 4, p -> wet ? SeaCamp.hearth(level, p) : level.getBlockState(p).getBlock() instanceof CampfireBlock)
                .map(BlockPos::immutable).orElse(totem);
        HEARTHS.get().put(t.id(), new Hearth(pos, now));
        return pos;
    }

    /** Where a tribe's people sit of an evening. */
    public static BlockPos fire(ServerLevel level, Tribe t) {
        return hearth(level, t);
    }

    /** Looks for the hearth afresh next time (a firepit was just built). */
    static void forgetHearth(Tribe t) {
        HEARTHS.get().remove(t.id());
    }

    public static Vec3 around(BlockPos centre, int index, int count, double radius) {
        double[] o = TribeLifeRules.ringSlot(index, count, radius);
        return new Vec3(centre.getX() + 0.5 + o[0], centre.getY(), centre.getZ() + 0.5 + o[1]);
    }

    public static void moveTo(CreatureEntity c, Vec3 at, double speed) {
        if (c.getNavigation().isDone() || dev.primordia.neoforge.util.Ticks.every(c, 20)) c.getNavigation().moveTo(at.x, at.y, at.z, speed);
    }

    public static double flat(CreatureEntity c, Vec3 at) {
        double dx = c.getX() - at.x, dz = c.getZ() - at.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** A place this far above or below counts as another floor. */
    static final double FLOOR = 2.5;

    /** Not there yet: too far off, or on another floor above or below the place. */
    static boolean off(CreatureEntity c, Vec3 at, double range) {
        return flat(c, at) > range || Math.abs(c.getY() - at.y) > FLOOR;
    }

    /** canUse runs every other tick; a goal waits this many calls between its checks (about half a second). */
    abstract static class Slow extends Goal {
        final CreatureEntity c;
        private int wait;

        Slow(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        boolean slow() {
            if (--wait > 0) return true;
            wait = 5 + c.getRandom().nextInt(3);
            return false;
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void stop() {
            c.getNavigation().stop();
            c.setActivity(Activity.NONE);
        }
    }

    // ---- doors ------------------------------------------------------------------------------------------------

    /**
     * A tribe's people, and a rival city's, open the wooden doors in their way, as villagers do, and shut them behind them. Minecraft's own
     * goal measures to the door's corner, too far for most of our bodies, and an open door leaves less room than most
     * are wide: those squeeze through rather than stand at it for good.
     */
    static final class DoorGoal extends Goal {
        /** How near its middle a door is reached from, past half the body's width. */
        private static final double REACH = 1.2;
        /** The room an open door leaves in its block. */
        private static final float GAP = 0.8f;
        private static final int SQUEEZE_TICKS = 8, FORGET_TICKS = 30;
        private final CreatureEntity c;
        private BlockPos door;
        private net.minecraft.core.Direction way;
        private int at;

        DoorGoal(CreatureEntity c) { this.c = c; }

        @Override
        public boolean canUse() {
            // A body that swims has another navigation, which knows no doors.
            if (!(c.getNavigation() instanceof net.minecraft.world.entity.ai.navigation.GroundPathNavigation nav)) return false;
            // Whoever comes for the Totem's food tries the doors too; only an iron one keeps them out.
            boolean kin = TribeGoals.tribe(c).isPresent() || RivalRaids.isRaider(c) || NightProwlers.isProwler(c) || FoodThieves.isThief(c)
                    || dev.primordia.neoforge.civ.rival.RivalCityWorld.shows(c); // a governor goes in by the Hall's door
            nav.setCanOpenDoors(kin); // its getter tells of passing open doors, not of opening shut ones
            var path = nav.getPath();
            if (!kin || !c.horizontalCollision || path == null || path.isDone()) return false;
            for (int i = Math.max(0, path.getNextNodeIndex() - 1); i < Math.min(path.getNextNodeIndex() + 2, path.getNodeCount()); i++) {
                BlockPos p = path.getNodePos(i);
                if (!net.minecraft.world.level.block.DoorBlock.isWoodenDoor(c.level(), p)) continue;
                Vec3 to = Vec3.atBottomCenterOf(p).subtract(c.position());
                if (Math.abs(to.y) > 1 || to.horizontalDistance() > REACH + c.getBbWidth() / 2) continue;
                door = p.immutable();
                way = net.minecraft.core.Direction.getNearest(to.x, 0, to.z);
                return true;
            }
            return false;
        }

        @Override
        public boolean canContinueToUse() { return at < FORGET_TICKS && !past(); }

        /** On the far side of the door, clear of it. */
        private boolean past() {
            Vec3 on = c.position().subtract(Vec3.atBottomCenterOf(door));
            return on.x * way.getStepX() + on.z * way.getStepZ() > 0.5 + c.getBbWidth() / 2;
        }

        @Override
        public void start() {
            at = 0;
            set(true);
        }

        @Override
        public void stop() { set(false); }

        private void set(boolean open) {
            BlockState s = c.level().getBlockState(door);
            if (s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock d) d.setOpen(c, c.level(), s, door, open);
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            if (++at < SQUEEZE_TICKS || c.getBbWidth() <= GAP || past()) return;
            BlockPos far = door.relative(way);
            Vec3 beyond = Vec3.atBottomCenterOf(far).add(way.getStepX() * 0.1, 0, way.getStepZ() * 0.1);
            if (CampGround.standable(c.level(), far, c.livesInWater()) && c.level().noCollision(c, c.getBoundingBox().move(beyond.subtract(c.position())))) c.setPos(beyond);
        }
    }

    // ---- dusk gathering ---------------------------------------------------------------------------------------

    /** Last tick a drum beat or tune note was played, by tribe, so a ring of members plays each beat once. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> DRUMMED = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: the last drum beat
    static final float[] PENTATONIC = {0, 2, 4, 7, 9, 12};
    /** An evening at the Drum Circle gives Strength for this long: through the night, when raids come. */
    public static final int DRUM_HEART_TICKS = 10 * 60 * 20;

    static final class GatherGoal extends Slow {
        GatherGoal(CreatureEntity c) { super(c); }

        @Override
        public boolean canUse() {
            return !slow() && routine(c) == DayRoutine.Doing.FIRE;
        }

        @Override
        public boolean canContinueToUse() {
            return routine(c) == DayRoutine.Doing.FIRE;
        }

        @Override
        public void tick() {
            Optional<Tribe> ot = free(c);
            if (ot.isEmpty()) return;
            Tribe t = ot.get();
            report(c, t, DayRoutine.Doing.FIRE);
            ServerLevel level = (ServerLevel) c.level();
            // With a Drum Circle the tribe gathers there, and its drums put heart in them for the night.
            Optional<BlockPos> drums = HutLife.drumCircle(level, t);
            BlockPos hearth = drums.orElseGet(() -> hearth(level, t));
            int n = t.members().size(), i = indexOf(t, c.getUUID());
            Vec3 slot = CampGround.place(level, hearth, i, n, drums.isPresent() ? Math.max(3.5, TribeLifeRules.ringRadius(n)) : TribeLifeRules.ringRadius(n));
            Vec3 fire = Vec3.atBottomCenterOf(hearth);
            // The first two of the tribe keep the beat at the camp's drums.
            List<Vec3> seats = drums.isPresent() || i > 1 ? List.of() : CampLand.drums(level, t, hearth);
            boolean drummer = i < seats.size();
            if (drummer) slot = seats.get(i);
            if (off(c, slot, drummer ? 0.8 : 1.5)) {
                moveTo(c, slot, 1.0);
                c.setActivity(Activity.NONE);
                return;
            }
            c.getNavigation().stop();
            c.getLookControl().setLookAt(fire.x, fire.y + 0.5, fire.z);
            light(level, hearth);
            long now = level.getGameTime();
            Activity a = drummer ? Activity.DRUM : TribeLifeRules.atHearth(i, now);
            if (a == Activity.CELEBRATE && c.activity() != Activity.CELEBRATE && i % 3 == 0) Voices.say(c, Voice.Utterance.IDLE);
            c.setActivity(a);
            if (TribeLifeRules.eatsAt(i, now)) c.playEat();
            if (drums.isPresent() && !c.hasEffect(net.minecraft.world.effect.MobEffects.DAMAGE_BOOST))
                c.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_BOOST, DRUM_HEART_TICKS, 0, true, false));
            music(level, t, hearth, now);
        }
    }

    /** What the day asks of a free member now ({@link TribeDay#doing}); work, for anyone not free for camp life. */
    static DayRoutine.Doing routine(CreatureEntity c) {
        return free(c).map(t -> TribeDay.doing(c, t)).orElse(DayRoutine.Doing.WORK);
    }

    /** Reports the routine as the member's activity, so the screens say "Sleeping" rather than idle. */
    static void report(CreatureEntity c, Tribe t, DayRoutine.Doing d) {
        dev.primordia.neoforge.job.Activities.working(c, TribeRoles.roleOf(t, c.getUUID()), dev.primordia.core.job.Ladder.Rung.ROUTINE, d.task);
    }

    /** The first member to reach an unlit campfire hearth lights it. */
    public static void light(ServerLevel level, BlockPos hearth) {
        BlockState s = level.getBlockState(hearth);
        if (s.getBlock() instanceof CampfireBlock && !s.getValue(CampfireBlock.LIT) && CampfireBlock.canLight(s)) {
            level.setBlock(hearth, s.setValue(BlockStateProperties.LIT, true), 11);
            level.playSound(null, hearth, PrimordiaSounds.HEARTH_LIGHT.get(), SoundSource.NEUTRAL, 0.8f, 1.0f);
        }
    }

    /** The drum, and every other bar a few notes of a pentatonic tune; played once per tick for the whole ring. */
    static void music(ServerLevel level, Tribe t, BlockPos hearth, long now) {
        int beat = TribeLifeRules.drum(now);
        if (beat == 0 || Long.valueOf(now).equals(DRUMMED.get().get(t.id()))) return;
        DRUMMED.get().put(t.id(), now);
        level.playSound(null, hearth, PrimordiaSounds.TRIBE_DRUM.get(), SoundSource.RECORDS, beat == 2 ? 0.9f : 0.6f, beat == 2 ? 0.7f : 0.85f);
        // A different tune each bar, from the tick and the tribe, so two nights never sound alike.
        long bar = now / 40;
        if (bar % 2 == 0) {
            int note = (int) Math.floorMod(bar * 31 + now * 7 + t.id().getLeastSignificantBits(), (long) PENTATONIC.length);
            float pitch = (float) Math.pow(2, (PENTATONIC[note] - 6) / 12.0);
            level.playSound(null, hearth, PrimordiaSounds.TRIBE_FLUTE.get(), SoundSource.RECORDS, 0.4f, pitch);
        }
    }

    // ---- the town's square --------------------------------------------------------------------------------------

    /** A protest or a street party ({@link dev.primordia.neoforge.civ.Moods}): a ring round the Town Hall, with signs or with dancing. */
    static final class SquareGoal extends Slow {
        private String carried = "";

        SquareGoal(CreatureEntity c) { super(c); }

        private boolean called() {
            DayRoutine.Doing d = routine(c);
            return d == DayRoutine.Doing.PROTEST || d == DayRoutine.Doing.PARTY;
        }

        @Override
        public boolean canUse() { return !slow() && called(); }

        @Override
        public boolean canContinueToUse() { return called(); }

        @Override
        public void start() { carried = c.tribeTool(); }

        @Override
        public void stop() {
            super.stop();
            if (c.tribeTool().equals(dev.primordia.neoforge.civ.Moods.SIGN)) c.setTribeTool(carried.equals(dev.primordia.neoforge.civ.Moods.SIGN) ? "" : carried);
            c.clearStatus(dev.primordia.core.companion.StatusBoard.Reason.MOOD);
        }

        @Override
        public void tick() {
            Optional<Tribe> ot = free(c);
            if (ot.isEmpty()) return;
            Tribe t = ot.get();
            DayRoutine.Doing d = routine(c);
            report(c, t, d);
            boolean party = d == DayRoutine.Doing.PARTY;
            ServerLevel level = (ServerLevel) c.level();
            Optional<BlockPos> hall = dev.primordia.neoforge.civ.Moods.hall(level, t.id());
            if (hall.isEmpty()) return;
            if (!party) {
                if (!c.tribeTool().equals(dev.primordia.neoforge.civ.Moods.SIGN)) c.setTribeTool(dev.primordia.neoforge.civ.Moods.SIGN);
                c.setStatus(dev.primordia.core.companion.StatusBoard.Reason.MOOD, dev.primordia.neoforge.civ.Moods.cause(level.getServer(), t.id()).id());
            }
            int n = t.members().size(), i = indexOf(t, c.getUUID());
            Vec3 slot = CampGround.place(level, hall.get(), i, n, Math.max(3.5, TribeLifeRules.ringRadius(n)));
            if (off(c, slot, 1.5)) {
                moveTo(c, slot, 1.0);
                c.setActivity(Activity.NONE);
                return;
            }
            c.getNavigation().stop();
            c.getLookControl().setLookAt(hall.get().getX() + 0.5, hall.get().getY() + 0.8, hall.get().getZ() + 0.5);
            long now = level.getGameTime();
            // Protesters wave their signs in turn and call out; at a party everyone dances to the drum.
            boolean wave = (now / 40 + i) % 3 == 0;
            c.setActivity(party ? Activity.CELEBRATE : wave ? Activity.WAVE : Activity.NONE);
            if (!party && wave && now % 40 == i % 40) Voices.say(c, Voice.Utterance.IDLE);
            if (party) music(level, t, hall.get(), now);
        }
    }

    /** In a scene: {@code civ.TownScenes} moves it about, and this keeps its other wishes quiet meanwhile. */
    static final class SceneGoal extends Goal {
        private final CreatureEntity c;

        SceneGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return dev.primordia.neoforge.civ.TownScenes.holds(c.getUUID()) && routine(c) == DayRoutine.Doing.SCENE;
        }

        @Override
        public void start() {
            String what = dev.primordia.neoforge.civ.TownScenes.sceneOf(c.getUUID()); // "Mending a barrel together", not only that there is a scene
            free(c).ifPresent(t -> dev.primordia.neoforge.job.Activities.working(c, TribeRoles.roleOf(t, c.getUUID()), dev.primordia.core.job.Ladder.Rung.ROUTINE,
                    DayRoutine.Doing.SCENE.task + (what.isEmpty() ? "" : "." + what)));
        }
    }

    // ---- night ------------------------------------------------------------------------------------------------

    /**
     * Night: everyone off watch sleeps, in a Den's or House's bed while there are beds ({@link TribeDay#bed}), else on a
     * nest woven in a ring round the Totem ({@link CampSleep}). A hit wakes a sleeper.
     */
    static final class SleepGoal extends Slow {
        SleepGoal(CreatureEntity c) { super(c); }

        @Override
        public boolean canUse() { return !slow() && routine(c) == DayRoutine.Doing.SLEEP; }

        @Override
        public boolean canContinueToUse() {
            return routine(c) == DayRoutine.Doing.SLEEP && c.getLastHurtByMobTimestamp() < c.tickCount - 100;
        }

        @Override
        public void tick() {
            Optional<Tribe> ot = free(c);
            if (ot.isEmpty()) return;
            Tribe t = ot.get();
            report(c, t, DayRoutine.Doing.SLEEP);
            ServerLevel level = (ServerLevel) c.level();
            int n = t.members().size(), i = indexOf(t, c.getUUID());
            Optional<Vec3> own = TribeDay.bed(level, t, i);
            // No bed in a Den or House: a nest woven in a ring round the Totem (tribe playtest, Dec 2026).
            BlockPos totem = Tribes.totemPos(t);
            Vec3 bed = own.orElseGet(() -> CampGround.place(level, totem, i, n, TribeLifeRules.sleepRadius(n) + CampSleep.RING));
            if (off(c, bed, own.isPresent() ? 0.8 : 1.5) && c.activity() != Activity.REST) {
                moveTo(c, bed, 0.9);
                return;
            }
            c.getNavigation().stop();
            if (own.isEmpty() && c.activity() != Activity.REST && !level.isDay()) {
                BlockPos spot = BlockPos.containing(bed.x, c.getY(), bed.z);
                if (spot.distSqr(totem) > 2) CampSleep.weave(level, spot, totem);
            }
            c.setActivity(Activity.REST);
            if (own.isPresent() && c.tickCount % 100 == 0) HutLife.mend(c, 1); // a night in a bed mends; the ground by the fire does not
        }
    }

    // ---- the Mender's Hut -------------------------------------------------------------------------------------

    /**
     * A member hurt below {@link HutLife#HURT_SHARE} of its health, with nothing to fight, walks to the Mender's Hut,
     * lies down on one of its straw beds and mends there until it is whole. Without a Mender's Hut the hurt carry on.
     */
    static final class MendGoal extends Slow {
        MendGoal(CreatureEntity c) { super(c); }

        Optional<Vec3> spot() {
            Optional<Tribe> t = free(c);
            if (t.isEmpty() || c.isBaby()) return Optional.empty();
            return HutLife.mendSpot((ServerLevel) c.level(), t.get(), indexOf(t.get(), c.getUUID()));
        }

        @Override
        public boolean canUse() {
            return !slow() && c.getHealth() < c.getMaxHealth() * HutLife.HURT_SHARE && spot().isPresent();
        }

        @Override
        public boolean canContinueToUse() {
            return c.getHealth() < c.getMaxHealth() && c.getLastHurtByMobTimestamp() < c.tickCount - 100 && spot().isPresent();
        }

        @Override
        public void tick() {
            Optional<Vec3> at = spot();
            Optional<Tribe> t = free(c);
            if (at.isEmpty() || t.isEmpty()) return;
            dev.primordia.neoforge.job.Activities.working(c, TribeRoles.roleOf(t.get(), c.getUUID()), dev.primordia.core.job.Ladder.Rung.ROUTINE, "mend");
            if (off(c, at.get(), 1.0) && c.activity() != Activity.REST) {
                moveTo(c, at.get(), 1.0);
                return;
            }
            c.getNavigation().stop();
            c.setActivity(Activity.REST);
            if (c.tickCount % 40 == 0) HutLife.mend(c, dev.primordia.neoforge.civ.Townsfolk.mending(c.getServer(), t.get().id()));
        }
    }

    // ---- dawn meal and midday break ---------------------------------------------------------------------------

    /**
     * Dawn: walk to the stores (the Totem) and eat. Midday: stop where they work for a short break and a bite, half the
     * camp at a time. Shown only: the food is the tribe's daily upkeep, already counted.
     */
    static final class MealGoal extends Slow {
        private boolean ate;

        MealGoal(CreatureEntity c) { super(c); }

        DayRoutine.Doing now() {
            DayRoutine.Doing d = routine(c);
            return d == DayRoutine.Doing.MEAL || d == DayRoutine.Doing.BREAK ? d : DayRoutine.Doing.WORK;
        }

        @Override
        public boolean canUse() { return !slow() && now() != DayRoutine.Doing.WORK; }

        @Override
        public boolean canContinueToUse() { return now() != DayRoutine.Doing.WORK; }

        @Override
        public void start() { ate = false; }

        @Override
        public void tick() {
            Optional<Tribe> ot = free(c);
            if (ot.isEmpty()) return;
            Tribe t = ot.get();
            DayRoutine.Doing d = now();
            report(c, t, d);
            boolean served = false;
            if (d == DayRoutine.Doing.MEAL) {
                // The dawn meal is eaten at the Larder (the town's Granary once it has one), else round the Totem.
                Optional<BlockPos> store = HutLife.mealSpot((ServerLevel) c.level(), t);
                served = store.isPresent();
                int n = t.members().size(), i = indexOf(t, c.getUUID());
                Vec3 at = CampGround.place((ServerLevel) c.level(), store.orElseGet(() -> Tribes.totemPos(t)), i, n, served ? Math.max(3.5, TribeLifeRules.ringRadius(n)) : TribeLifeRules.ringRadius(n));
                if (off(c, at, 1.5)) {
                    moveTo(c, at, 1.0);
                    return;
                }
            }
            c.getNavigation().stop();
            c.setActivity(Activity.NONE);
            if (!ate) {
                c.playEat();
                ate = true;
                // Cooked on a burning firepit, the meal heals more (brief T4).
                if (served) HutLife.mend(c, dev.primordia.core.tribe.TribeRules.mealHeal(HutLife.MEAL_HEAL, Firepit.lit(c.getServer(), t)));
            }
        }
    }

    // ---- day --------------------------------------------------------------------------------------------------

    /** Who is chatting with whom (both ways), so two members never pick the same partner. */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, UUID>> CHATTING = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: who chats with whom now

    static boolean idleAdult(CreatureEntity o) {
        return o.isAlive() && !o.isBaby() && !o.isDowned() && o.getTarget() == null && o.activity() == Activity.NONE
                && o.getNavigation().isDone() && !CHATTING.get().containsKey(o.getUUID());
    }

    /** An idle adult goes over to another and they chatter for a few seconds, sometimes ending in a happy hop. */
    static final class ChatGoal extends Slow {
        private CreatureEntity partner;
        private int walk, talk;
        private boolean done;

        ChatGoal(CreatureEntity c) { super(c); }

        @Override
        public boolean canUse() {
            if (slow() || c.isBaby() || phase(c) != Phase.DAY || CHATTING.get().containsKey(c.getUUID())) return false;
            if (c.getRandom().nextInt(TribeLifeRules.CHAT_ODDS) != 0) return false;
            Optional<Tribe> t = free(c);
            if (t.isEmpty()) return false;
            CreatureEntity best = null;
            double bestD = Double.MAX_VALUE;
            for (CreatureEntity o : c.level().getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(16),
                    o -> o != c && t.get().has(o.getUUID()) && idleAdult(o))) {
                double d = o.distanceToSqr(c);
                if (d < bestD) { best = o; bestD = d; }
            }
            if (best == null) return false;
            partner = best;
            return true;
        }

        @Override
        public void start() {
            walk = talk = 0;
            done = false;
            CHATTING.get().put(c.getUUID(), partner.getUUID());
            CHATTING.get().put(partner.getUUID(), c.getUUID());
        }

        @Override
        public boolean canContinueToUse() {
            return partner != null && partner.isAlive() && partner.getTarget() == null && !done && walk < 200
                    && free(c).isPresent() && phase(c) == Phase.DAY;
        }

        @Override
        public void stop() {
            super.stop();
            if (partner != null) {
                CHATTING.get().remove(partner.getUUID());
                partner = null;
            }
            CHATTING.get().remove(c.getUUID());
        }

        @Override
        public void tick() {
            c.getLookControl().setLookAt(partner, 30, 30);
            if (c.distanceTo(partner) > 2.2) {
                moveTo(c, partner.position(), 0.9);
                walk++; // a partner that keeps wandering off ends it
                return;
            }
            c.getNavigation().stop();
            partner.getNavigation().stop();
            partner.getLookControl().setLookAt(c, 30, 30);
            if (talk % 40 == 5) Voices.say((talk / 40) % 2 == 0 ? c : partner, Voice.Utterance.IDLE); // taking turns
            if (++talk >= TribeLifeRules.CHAT_TICKS) {
                if (c.getRandom().nextInt(3) == 0) {
                    c.celebrate();
                    partner.celebrate();
                }
                done = true;
            }
        }
    }

    /** Who tagged whom last (tagged → tagger, with the tick), so a tagged hatchling chases back at once. */
    private record Tag(UUID by, long at) {}
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Tag>> TAGGED = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a game of tag

    /** Hatchlings play tag: chase another hatchling (or a grown member), tag it with a hop, run off, get chased back. */
    static final class PlayGoal extends Slow {
        private CreatureEntity it;
        private int time, flee;
        private Vec3 away;

        PlayGoal(CreatureEntity c) { super(c); }

        @Override
        public boolean canUse() {
            if (slow() || !c.isBaby() || phase(c) != Phase.DAY) return false;
            Optional<Tribe> t = free(c);
            if (t.isEmpty()) return false;
            Tag tag = TAGGED.get().remove(c.getUUID());
            if (tag != null && c.level().getGameTime() - tag.at() < 60 && c.level() instanceof ServerLevel sl
                    && sl.getEntity(tag.by()) instanceof CreatureEntity back) {
                it = back;
                return true;
            }
            if (c.getRandom().nextInt(TribeLifeRules.PLAY_ODDS) != 0) return false;
            CreatureEntity baby = null, grown = null;
            for (CreatureEntity o : c.level().getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(16),
                    o -> o != c && o.isAlive() && t.get().has(o.getUUID()))) {
                if (o.isBaby() && (baby == null || o.distanceToSqr(c) < baby.distanceToSqr(c))) baby = o;
                else if (!o.isBaby() && o.distanceTo(c) < 10 && (grown == null || o.distanceToSqr(c) < grown.distanceToSqr(c))) grown = o;
            }
            it = baby != null ? baby : grown;
            return it != null;
        }

        @Override
        public void start() {
            time = 0;
            flee = 0;
        }

        @Override
        public boolean canContinueToUse() {
            return it != null && it.isAlive() && time < TribeLifeRules.PLAY_TICKS && phase(c) == Phase.DAY && free(c).isPresent();
        }

        @Override
        public void stop() {
            super.stop();
            it = null;
        }

        @Override
        public void tick() {
            time++;
            if (flee > 0) {
                flee--;
                moveTo(c, away, 1.3);
                if (flee == 0 && !it.isBaby()) time = TribeLifeRules.PLAY_TICKS; // grown-ups don't chase back
                return;
            }
            c.getLookControl().setLookAt(it, 30, 30);
            if (c.distanceTo(it) > 1.6) {
                moveTo(c, it.position(), 1.35);
                return;
            }
            // Tag! Both hop, and this one runs off the other way.
            c.celebrate();
            it.celebrate();
            Voices.say(c, Voice.Utterance.IDLE);
            if (it.isBaby()) TAGGED.get().put(it.getUUID(), new Tag(c.getUUID(), c.level().getGameTime()));
            Vec3 d = c.position().subtract(it.position()).multiply(1, 0, 1);
            d = d.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : d.normalize();
            away = c.position().add(d.scale(6));
            flee = 40;
        }
    }

    // ---- coming home ------------------------------------------------------------------------------------------

    /** Ticks each tribe's chief has been away. Not saved: after a restart the first homecoming is quiet. */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Integer>> AWAY = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: after a restart the first homecoming is quiet

    static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) return;
        for (Tribe t : TribeSavedData.get(server).all()) {
            ServerLevel level = Tribes.levelOf(server, t);
            if (level == null) continue;
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            boolean online = chief != null && chief.level() == level;
            double d = online ? Math.sqrt(chief.distanceToSqr(Vec3.atBottomCenterOf(Tribes.totemPos(t)))) : Double.MAX_VALUE;
            int was = AWAY.get().getOrDefault(t.id(), 0);
            if (TribeLifeRules.welcomes(was, online, d)) welcome(level, t, chief);
            AWAY.get().put(t.id(), TribeLifeRules.away(was, online, d, 20));
        }
    }

    /** Members near the chief turn, cheer and call; a few of them call out, not all at once. */
    static void welcome(ServerLevel level, Tribe t, ServerPlayer chief) {
        int calls = 0;
        boolean any = false;
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(chief.blockPosition()).inflate(24),
                c -> t.has(c.getUUID()) && !c.isDowned() && c.getTarget() == null)) {
            any = true;
            c.getLookControl().setLookAt(chief, 30, 30);
            c.celebrate();
            if (calls++ < 3) Voices.say(c, Voice.Utterance.CALL);
        }
        if (any) Notify.bar(chief, Notify.Tone.NEWS, "tribe.tribe_life.welcome_home", t.name());
    }

    /** For game tests. */
    static void forget(UUID tribe) {
        AWAY.get().remove(tribe);
        HEARTHS.get().remove(tribe);
        DRUMMED.get().remove(tribe);
        TribeDay.forget(tribe);
    }
}
