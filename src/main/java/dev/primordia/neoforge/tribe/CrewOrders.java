package dev.primordia.neoforge.tribe;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.companion.OrderWheel;
import dev.primordia.core.companion.OrderWheel.Entry;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.civ.Crews;
import dev.primordia.neoforge.civ.Homes;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.WhistleOrders;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Orders to a town's crews from the order wheel ({@link OrderWheel.Crew}): work near a spot first, come along, stand
 * round me, go home, work late, back to work. A called member leaves its job until the order ends. Orders live in
 * memory and end on their own. Guards keep the whistle's own orders ({@link WhistleOrders}).
 */
public final class CrewOrders {
    private CrewOrders() {}

    /** Standing about waiting for the player ends after this long, as a guard's order does. */
    static final int GATHER_TICKS = 10 * 60 * 20;
    /** Working at a spot and staying home last a day. */
    static final int DAY_TICKS = DayRoutine.DAY;

    /** One member's order: {@code at} is where to work, stand or sleep. */
    private record Standing(Entry order, BlockPos at, int crowd, long until) {}

    private static final ServerScoped<Map<UUID, Standing>> STANDING = ServerScoped.of(HashMap::new); // memory-only: everyone is back at work after a restart
    /** member → the night it works late, as {@link TribeDay#late} is for the whole tribe. */
    private static final ServerScoped<Map<UUID, Long>> LATE = ServerScoped.of(HashMap::new); // memory-only: it is for one night

    public static void register() {
        WorldClock.every(100, server -> {
            long now = server.overworld().getGameTime();
            STANDING.get().values().removeIf(s -> now >= s.until()); // the tribe's next check gives them their jobs back
            long night = DayRoutine.nightOf(server.overworld().getDayTime());
            LATE.get().values().removeIf(n -> n < night);
        });
    }

    /** Whether this member was called or sent home, so it isn't at its work. */
    public static boolean called(CreatureEntity c) {
        Standing s = STANDING.get().get(c.getUUID());
        return s != null && s.order() != Entry.WORK_HERE;
    }

    /** Where this member was told to work first. */
    public static Optional<BlockPos> spot(CreatureEntity c) {
        Standing s = STANDING.get().get(c.getUUID());
        return s != null && s.order() == Entry.WORK_HERE ? Optional.of(s.at()) : Optional.empty();
    }

    static boolean late(CreatureEntity c, long dayTime) {
        Long n = LATE.get().get(c.getUUID());
        return n != null && n == DayRoutine.nightOf(dayTime);
    }

    /** How far a plan is from a builder, squared; from the spot it was sent to, plans across the town still count as near. */
    public static double buildDistance(CreatureEntity c, WorkOrder w) {
        return spot(c).map(at -> 0.05 * w.distanceSq(at.getX(), at.getY(), at.getZ())).orElseGet(() -> w.distanceSq(c.getX(), c.getY(), c.getZ()));
    }

    // ---- giving them ------------------------------------------------------------------------------------------------

    /** The order wheel: gives an order to a crew. Returns how many took it. */
    public static int give(ServerPlayer p, OrderWheel.Crew crew, Entry e) {
        Optional<Tribe> t = TribeRoles.commandedBy(p).filter(x -> TownSavedData.get(p.server).get(x.id()).isPresent());
        if (t.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.crew_orders.no_town");
            return 0;
        }
        BlockPos at = e == Entry.WORK_HERE ? WhistleOrders.lookedAt(p) : p.blockPosition();
        return give(p, t.get(), m -> crew.has(m.role(), !m.kin()), Component.translatable("primordia.ui." + crew.key()), e, at);
    }

    /** Some of the town's people, picked on the Hall's pages: a job's crew, a House's ("home:plot"), or one by its id. */
    private record Picked(Tribe town, Component name, Predicate<TribeMember> who) {}

    private static Optional<Picked> picked(ServerPlayer p, UUID town, String who) {
        Optional<Tribe> t = TribeSavedData.get(p.server).get(town).filter(x -> TribeRoles.mayCommand(p, x));
        if (t.isEmpty()) return Optional.empty();
        if (dev.primordia.core.tribe.RoleSkills.JOBS.contains(who))
            return Optional.of(new Picked(t.get(), Component.translatable("primordia.ui.jobs.plural." + who), m -> m.role().equals(who)));
        if (who.startsWith(HOUSE)) {
            String plot = who.substring(HOUSE.length());
            if (plot.isEmpty()) return Optional.of(new Picked(t.get(), Component.translatable("primordia.ui.people.camp"), m -> m.kin() && m.home().isEmpty()));
            return Crews.view(p.server, t.get()).homes().stream().filter(h -> h.plot().equals(plot)).findFirst()
                    .map(h -> new Picked(t.get(), Component.translatable("primordia.ui.people.house", Component.translatable("primordia.ui.people.house." + h.word())),
                            m -> m.home().equals(plot)));
        }
        return t.get().members().stream().filter(m -> m.id().toString().equals(who)).findFirst()
                .map(one -> new Picked(t.get(), name(p.server, t.get(), one), m -> m.id().equals(one.id())));
    }

    /** What {@link #picked} takes for a House, before its plot. */
    static final String HOUSE = "home:";
    /** How long those looked for glow. */
    private static final int FIND_TICKS = 20 * 20;

    /** Calls those people to the player. */
    static void call(ServerPlayer p, UUID town, String who) {
        picked(p, town, who).ifPresent(k -> give(p, k.town(), k.who(), k.name(), Entry.GATHER_ROUND, p.blockPosition()));
    }

    /** Shows the player where those people are: they glow for a while, and the nearest one's way and distance is told. */
    static void find(ServerPlayer p, UUID town, String who) {
        Optional<Picked> k = picked(p, town, who);
        if (k.isEmpty()) return;
        List<CreatureEntity> here = here(p, k.get().town(), k.get().who());
        if (here.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.crew_orders.nobody", k.get().name());
            return;
        }
        for (CreatureEntity c : here) c.addEffect(new MobEffectInstance(MobEffects.GLOWING, FIND_TICKS, 0, false, false));
        CreatureEntity near = here.stream().min(java.util.Comparator.comparingDouble(c -> c.distanceToSqr(p))).orElseThrow();
        double bearing = Math.toDegrees(Math.atan2(near.getX() - p.getX(), p.getZ() - near.getZ()));
        Notify.bar(p, Notify.Tone.NEWS, "civ.crew_orders.found", k.get().name(), Math.round(near.distanceTo(p)), TribeHud.compass((float) bearing));
    }

    /** Moves a citizen into a House with room. */
    static void home(ServerPlayer p, UUID town, UUID member, String plot) {
        Optional<Picked> k = picked(p, town, member.toString());
        if (k.isPresent() && !Homes.move(p.server, town, member, plot)) Notify.bar(p, Notify.Tone.NOTE, "civ.crew_orders.no_room", k.get().name());
    }

    /** Moves everyone of a House into another, and those there into theirs. */
    static void swap(ServerPlayer p, UUID town, String from, String to) {
        Optional<Picked> k = picked(p, town, HOUSE + from);
        if (k.isPresent() && !dev.primordia.neoforge.civ.Households.swap(p.server, town, from, to)) Notify.bar(p, Notify.Tone.NOTE, "civ.crew_orders.no_swap");
    }

    private static List<CreatureEntity> here(ServerPlayer p, Tribe t, Predicate<TribeMember> who) {
        List<CreatureEntity> out = new ArrayList<>();
        for (TribeMember m : t.members())
            if (who.test(m) && p.serverLevel().getEntity(m.id()) instanceof CreatureEntity c && c.isAlive()) out.add(c);
        return out;
    }

    private static Component name(MinecraftServer server, Tribe t, TribeMember m) {
        ServerLevel level = Tribes.levelOf(server, t);
        return level != null && level.getEntity(m.id()) instanceof CreatureEntity c ? c.getName() : Component.empty();
    }

    private static int give(ServerPlayer p, Tribe t, Predicate<TribeMember> crew, Component who, Entry e, BlockPos at) {
        List<CreatureEntity> took = here(p, t, m -> crew.test(m) && !(e == Entry.GO_HOME && m.role().equals(Roles.GUARD))); // somebody has to keep the town
        took.removeIf(CreatureEntity::isDowned);
        if (took.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.crew_orders.nobody", who);
            return 0;
        }
        boolean work = e == Entry.WORK_HERE || e == Entry.CREW_LATE || e == Entry.BACK_TO_WORK;
        if (work && TribeRoles.work(p.server, t).order() != TribeOrder.WORK) TribeRoles.setOrder(p.server, t, TribeOrder.WORK);
        for (CreatureEntity c : took) order(p, t, c, e, at, took.size());
        TribeRoles.recheck(p.server, t); // jobs pause for those called away, and come back
        Notify.bar(p, Notify.Tone.NEWS, "civ.crew_orders." + e.name().toLowerCase(java.util.Locale.ROOT), who, took.size());
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_HORN.get(), SoundSource.PLAYERS, 0.9f, work ? 0.8f : 1.1f);
        return took.size();
    }

    private static void order(ServerPlayer p, Tribe t, CreatureEntity c, Entry e, BlockPos at, int crowd) {
        UUID id = c.getUUID();
        long now = p.server.overworld().getGameTime();
        STANDING.get().remove(id);
        TribeGoals.FOLLOWING.get().remove(id);
        WhistleOrders.release(id);
        switch (e) {
            case WORK_HERE -> {
                STANDING.get().put(id, new Standing(e, at, crowd, now + DAY_TICKS));
                WorkData.get(p.server).board().release(id); // a builder looks again, from there
            }
            case COME_ALONG -> TribeGoals.FOLLOWING.get().put(id, p.getUUID());
            case GATHER_ROUND -> STANDING.get().put(id, new Standing(e, at, crowd, now + GATHER_TICKS));
            case GO_HOME -> STANDING.get().put(id, new Standing(e, Tribes.totemPos(t), crowd, now + DAY_TICKS));
            case CREW_LATE -> LATE.get().put(id, DayRoutine.nightAhead(p.serverLevel().getDayTime()));
            default -> LATE.get().remove(id);
        }
        if (e != Entry.CREW_LATE) {
            c.setTarget(null);
            c.getNavigation().stop();
        }
    }

    /** Sends a crew somewhere for {@code ticks}, away from its work. Returns how many went. */
    public static int sendAway(MinecraftServer server, Tribe t, String job, BlockPos at, int ticks) {
        ServerLevel level = Tribes.levelOf(server, t);
        if (level == null) return 0;
        List<CreatureEntity> took = new ArrayList<>();
        for (TribeMember m : t.members())
            if (m.role().equals(job) && level.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive() && !c.isDowned()) took.add(c);
        for (CreatureEntity c : took) {
            release(c);
            STANDING.get().put(c.getUUID(), new Standing(Entry.GATHER_ROUND, at, took.size(), server.overworld().getGameTime() + ticks));
        }
        if (!took.isEmpty()) TribeRoles.recheck(server, t);
        return took.size();
    }

    /** Keeps one member at a place for {@code ticks}; asked again before then, it stays longer. */
    public static void keepAt(CreatureEntity c, BlockPos at, int ticks) {
        STANDING.get().put(c.getUUID(), new Standing(Entry.GATHER_ROUND, at, 1, c.getServer().overworld().getGameTime() + ticks));
    }

    /** One member comes along with a player. */
    public static void follow(CreatureEntity c, ServerPlayer p) {
        release(c);
        TribeGoals.FOLLOWING.get().put(c.getUUID(), p.getUUID());
    }

    /** One member is free of whatever it was told. */
    public static void release(CreatureEntity c) {
        STANDING.get().remove(c.getUUID());
        TribeGoals.FOLLOWING.get().remove(c.getUUID());
        WhistleOrders.release(c.getUUID());
    }

    /** Sends a crew to do a House's favour. */
    static void favour(ServerPlayer p, UUID town, String plot, String job) {
        if (TribeSavedData.get(p.server).get(town).filter(x -> TribeRoles.mayCommand(p, x)).isEmpty()) return;
        TownSavedData.get(p.server).get(town).ifPresent(t -> dev.primordia.neoforge.civ.Favours.send(p.server, t, plot, job)
                .ifPresentOrElse(why -> Notify.bar(p, why.copy()), () -> Notify.bar(p, Notify.Tone.NEWS, "civ.favours.sent", Component.translatable("primordia.ui.jobs.plural." + job))));
    }

    /** Every order to this tribe's members is over. */
    static void forget(Tribe t) {
        STANDING.get().keySet().removeIf(t::has);
        LATE.get().keySet().removeIf(t::has);
    }

    // ---- carrying them out ------------------------------------------------------------------------------------------

    /** A called member walks to the player's spot and waits there; one sent home goes to its bed, or to the Hall if it has none. */
    static final class CalledGoal extends Goal {
        private final CreatureEntity c;
        private final TribeWorkRules.Progress walk = new TribeWorkRules.Progress();
        private int wait;

        CalledGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (--wait > 0) return false;
            wait = 5; // canUse runs every other tick
            return called(c) && c.getTarget() == null && TribeGoals.tribe(c).isPresent();
        }

        @Override
        public boolean canContinueToUse() {
            return called(c) && c.getTarget() == null;
        }

        @Override
        public void start() {
            walk.reset();
        }

        @Override
        public void tick() {
            Standing s = STANDING.get().get(c.getUUID());
            if (s == null) return;
            Optional<Vec3> bed = s.order() != Entry.GO_HOME ? Optional.empty()
                    : TribeGoals.tribe(c).flatMap(t -> TribeDay.bed((ServerLevel) c.level(), t, TribeLife.indexOf(t, c.getUUID())));
            BlockPos at = bed.map(BlockPos::containing).orElse(s.at());
            double near = (bed.isPresent() ? 1 : 2 + Math.sqrt(s.crowd())) + c.getBbWidth() / 2, left = TribeGoals.dist(c, at);
            if (left <= near) {
                c.getNavigation().stop();
                if (bed.isPresent()) c.setActivity(Activity.REST);
                return;
            }
            c.setActivity(Activity.NONE);
            // Too far or too wide for the way there: brought over, as a member with a load is (TribeGoals.goHome).
            if (walk.stuck(left)) {
                walk.reset();
                if (c.teleportNear(at, 2)) return;
            }
            TribeGoals.walkTo(c, at, 1.25);
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void stop() {
            c.setActivity(Activity.NONE);
            c.getNavigation().stop();
        }
    }
}
