package dev.primordia.neoforge.civ.war;

import dev.primordia.api.event.VehicleEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.vehicle.Comfort;
import dev.primordia.core.civ.war.MachineRules;
import dev.primordia.core.civ.war.MachineTuning;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.neoforge.civ.vehicle.KnockOuts;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Vehicles among people on foot in a siege, the same for both sides (docs/sieges.md, "Machines and people"): whoever is in the way of one that
 * moves steps aside, whoever one aims at takes cover and is pinned there, and one with too few of its own on foot beside it is boarded: its crew
 * is struck, and then it is knocked out. The rules are {@link MachineRules}; battlefields know none of this.
 */
public final class Machines {
    private Machines() {}

    enum Kind { ASIDE, PINNED, BOARD }

    /** What somebody on foot does about a vehicle until a time; {@code back} is where one who came out by a side door goes in again. */
    record Task(Kind kind, @Nullable Vec3 to, @Nullable UUID vehicle, long until, @Nullable BlockPos back) {}

    /** One vehicle that people climb on: who, when each first could, how long they have worked at it, and the mark over it. */
    private static final class Boarded {
        final UUID city;
        final Map<UUID, Long> by = new LinkedHashMap<>();
        final List<UUID> on = new ArrayList<>();
        int work;
        boolean told;
        @Nullable Display.TextDisplay mark;

        Boarded(UUID city) {
            this.city = city;
        }
    }

    private static final ServerScoped<Map<UUID, Task>> TASKS = ServerScoped.of(HashMap::new); // memory-only: what somebody does for a few seconds
    private static final ServerScoped<Map<UUID, Boarded>> BOARDED = ServerScoped.of(LinkedHashMap::new); // memory-only: an assault doesn't outlive the world closing

    /** Ticks between two looks at who is in the way, and how long a step takes. */
    private static final int LOOKS = 4, STEP = 12;
    /** Blocks a tick above which a vehicle counts as moving. */
    private static final double MOVES = 0.04;
    /** How near a vehicle's box one climbs on, how far before the wall one is still gone for, and how long one takes to come out by a side door. */
    private static final double CLIMB = 1.6, BEFORE_WALL = 10;
    private static final int DOOR = 2 * SiegeRules.SECOND;
    /** How far beside a gate its side door is. */
    private static final int DOOR_ASIDE = 4;
    /** Behind a vehicle, this near it, nobody on the wall can hit somebody. */
    private static final double SHELTER = 3.5;

    static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
    }

    // ---- what somebody does ------------------------------------------------------------------------------------------

    /** What a creature does about a vehicle now, or null. */
    @Nullable
    static Task task(CreatureEntity c) {
        Task t = c.getServer() == null ? null : TASKS.get().get(c.getUUID());
        if (t == null) return null;
        if (WorldClock.now(c.getServer()) < t.until) return t;
        TASKS.get().remove(c.getUUID());
        return null;
    }

    static boolean busy(CreatureEntity c) {
        return task(c) != null;
    }

    static boolean pinned(LivingEntity e) {
        return e instanceof CreatureEntity c && task(c) instanceof Task t && t.kind == Kind.PINNED;
    }

    static boolean boards(CreatureEntity c) {
        return task(c) instanceof Task t && t.kind == Kind.BOARD;
    }

    /** Whether it has climbed on. */
    static boolean on(CreatureEntity c) {
        return task(c) instanceof Task t && t.kind == Kind.BOARD && BOARDED.get().get(t.vehicle) instanceof Boarded b && b.on.contains(c.getUUID());
    }

    /** Whether somebody is on this vehicle to strike its crew: a closed cabin doesn't keep them out, it only takes them longer. */
    public static boolean strikes(VehicleEntity v, @Nullable Entity by) {
        return by != null && BOARDED.get().get(v.getUUID()) instanceof Boarded b && b.on.contains(by.getUUID());
    }

    /** Whether enemies are on a vehicle now. */
    public static boolean boarded(VehicleEntity v) {
        return BOARDED.get().get(v.getUUID()) instanceof Boarded b && !b.on.isEmpty();
    }

    /** A vehicle that carried a squad is knocked out in a siege: whoever rode beside its crew is thrown off, a little the worse for it. */
    public static void thrown(ServerLevel level, VehicleEntity v) {
        if (Sieges.nights().isEmpty() || !Carriers.carries(v)) return;
        for (Entity e : List.copyOf(v.getPassengers())) if (e instanceof CreatureEntity c && !c.isDowned() && Sieges.nights().values().stream().anyMatch(n -> n.stormers.has(c)))
            c.setHealth(Math.max(1, c.getHealth() - c.getMaxHealth() * (float) MachineTuning.now().thrown()));
    }

    // ---- cover -------------------------------------------------------------------------------------------------------

    /**
     * A machine aims at somebody. Whoever can takes cover, where nothing it throws reaches them: they are pinned. Returns whether they are.
     * One who is hand to hand with somebody, or on a vehicle, can't.
     */
    public static boolean aimed(LivingEntity at) {
        if (!(at instanceof CreatureEntity c) || c.getServer() == null) return false;
        if (pinned(c)) return true;
        if (boards(c) || !CityGuards.takesCover(c) || c.getTarget() != null && c.inStrikeReach(c.getTarget(), 1)) return false;
        pin(c, WorldClock.now(c.getServer()) + (long) MachineTuning.now().pinnedSeconds() * SiegeRules.SECOND);
        return true;
    }

    static void pin(CreatureEntity c, long until) {
        if (boards(c)) return;
        TASKS.get().put(c.getUUID(), new Task(Kind.PINNED, null, null, until, null));
        c.setTarget(null);
    }

    /** Whether a machine has no reason to aim at somebody: they are in cover already. */
    public static boolean inCover(LivingEntity e) {
        return pinned(e);
    }

    /** Whether somebody on foot is close behind a vehicle of their own as seen from {@code from}, so that nothing from there hits them. */
    static boolean sheltered(ServerLevel level, LivingEntity who, Vec3 from) {
        if (who.isPassenger()) return who.getVehicle() instanceof VehicleEntity && !(who instanceof Player);
        for (VehicleEntity v : level.getEntitiesOfClass(VehicleEntity.class, who.getBoundingBox().inflate(SHELTER), v -> !v.knockedOut() && v.sortie() == null)) {
            Vec3 to = v.position().subtract(who.position()).multiply(1, 0, 1), eye = from.subtract(who.position()).multiply(1, 0, 1);
            if (to.lengthSqr() > 0.01 && to.lengthSqr() < eye.lengthSqr() && to.normalize().dot(eye.normalize()) > 0.7) return true;
        }
        return false;
    }

    // ---- every tick --------------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        if (Sieges.nights().isEmpty() && raided.get().isEmpty()) {
            if (!BOARDED.get().isEmpty() || !TASKS.get().isEmpty()) clear();
            return;
        }
        BOARDED.get().forEach((id, b) -> {
            for (ServerLevel level : server.getAllLevels()) if (level.getEntity(id) instanceof VehicleEntity v) hold(level, v, b);
        });
        if (server.getTickCount() % LOOKS != 0) return;
        for (var e : Sieges.nights().entrySet()) Sieges.on(server, e.getKey()).filter(Sieges.Siege::fighting).ifPresent(s -> aside(server, s, e.getValue()));
    }

    /** Whoever has climbed on stays where they hold on to it, and its mark over it. */
    private static void hold(ServerLevel level, VehicleEntity v, Boarded b) {
        double yaw = Math.toRadians(v.getYRot()), half = v.getBbWidth() / 2 + 0.25;
        for (int i = 0; i < b.on.size(); i++) {
            if (!(level.getEntity(b.on.get(i)) instanceof CreatureEntity c)) continue;
            double side = i == 2 ? 0 : i == 0 ? half : -half, back = i == 2 ? -half : 0;
            c.getNavigation().stop();
            c.setDeltaMovement(Vec3.ZERO);
            c.fallDistance = 0;
            c.setPos(v.getX() + side * Math.cos(yaw) - back * Math.sin(yaw), v.getY() + 0.5, v.getZ() + side * Math.sin(yaw) + back * Math.cos(yaw));
            c.setYRot(v.getYRot() + (i == 2 ? 0 : i == 0 ? 90 : -90));
        }
        if (b.mark != null && !b.mark.isRemoved()) b.mark.teleportTo(v.getX(), v.getY() + v.getBbHeight() + 2.2, v.getZ());
    }

    /** People before a vehicle that moves get out of its way. Guards who hold a line in a gateway stand firm. */
    private static void aside(MinecraftServer server, Sieges.Siege s, Sieges.Night n) {
        List<UUID> all = new ArrayList<>(s.party);
        if (n.sortie != null) all.add(n.sortie);
        ServerLevel level = null;
        List<CreatureEntity> foot = null;
        for (UUID id : all) {
            VehicleEntity v = null;
            for (ServerLevel l : server.getAllLevels()) if (l.getEntity(id) instanceof VehicleEntity x) {
                v = x;
                level = l;
            }
            if (v == null || v.knockedOut() || Math.hypot(v.getX() - v.xo, v.getZ() - v.zo) < MOVES) continue;
            if (foot == null) {
                foot = new ArrayList<>(CityGuards.standing(level, n));
                foot.addAll(n.stormers.fighting());
            }
            for (CreatureEntity c : foot) aside(v, c);
        }
    }

    private static void aside(VehicleEntity v, CreatureEntity c) {
        if (c.isPassenger() || Math.abs(c.getY() - v.getY()) > 3 || c.distanceToSqr(v) > 100 || busy(c) || CityGuards.firm(c)) return;
        double yaw = Math.toDegrees(Math.atan2(-(v.getX() - v.xo), v.getZ() - v.zo));
        double[] by = MachineRules.aside(c.getX() - v.getX(), c.getZ() - v.getZ(), yaw, (v.getBbWidth() + c.getBbWidth()) / 2);
        if (by == null) return;
        TASKS.get().put(c.getUUID(), new Task(Kind.ASIDE, c.position().add(by[0], 0, by[1]), v.getUUID(), WorldClock.now(c.getServer()) + STEP, null));
    }

    // ---- boarding ----------------------------------------------------------------------------------------------------

    /** One second of it at a besieged city: its guards go for the besiegers' vehicles, and the besiegers for its wagon. */
    static void second(ServerLevel level, Sieges.Siege s, Town t, Sieges.Geo g, Sieges.Night n, List<LivingEntity> attackers, long now) {
        List<CreatureEntity> guards = CityGuards.fighting(level, n), ours = n.stormers.free();
        Predicate<LivingEntity> onFoot = a -> a.isAlive() && !a.isPassenger() && !(a instanceof CreatureEntity c && (c.isDowned() || boards(c)));
        List<VehicleEntity> all = level.getEntities(Vehicles.VEHICLE.get(), g.area().inflate(SiegeRules.BANNER_RANGE), v -> true);
        for (VehicleEntity v : all) {
            if (s.town.equals(v.town())) {
                double out = g.out(v.getX() - g.x() - 0.5, v.getZ() - g.z() - 0.5);
                List<CreatureEntity> may = v.knockedOut() || out > BEFORE_WALL ? List.of() : guards.stream().filter(CityGuards::mayBoard).toList();
                board(level, s.city, v, may, beside(v, attackers, onFoot), List.of(), g, n, t, now, () -> CityGuards.fighting(level, n));
            } else if (v.getUUID().equals(n.sortie)) {
                List<LivingEntity> players = attackers.stream().filter(a -> a instanceof ServerPlayer p && onFoot.test(p) && p.getBoundingBox().inflate(CLIMB).intersects(v.getBoundingBox())).toList();
                board(level, s.city, v, v.knockedOut() ? List.of() : ours, beside(v, guards, onFoot), players, g, n, t, now, () -> n.stormers.fighting());
            }
        }
        for (var e : List.copyOf(BOARDED.get().entrySet())) if (e.getValue().city.equals(s.city) && !(level.getEntity(e.getKey()) instanceof VehicleEntity)) leave(level, e.getKey());
    }

    private static final ServerScoped<java.util.Set<UUID>> raided = ServerScoped.of(java.util.HashSet::new); // memory-only: a raid ends with the world

    /** One second of a raid on a town: the raiders do to its crewed war vehicles what a city's guards do to them before its walls. */
    static void raid(ServerLevel level, Town t, List<CreatureEntity> raiders, List<LivingEntity> own, AABB about, long now) {
        raided.get().add(t.id());
        Predicate<LivingEntity> onFoot = a -> a.isAlive() && !a.isPassenger() && !(a instanceof CreatureEntity c && (c.isDowned() || boards(c)));
        List<CreatureEntity> may = raiders.stream().filter(c -> onFoot.test(c) && !(c.getTarget() != null && c.inStrikeReach(c.getTarget(), 1))).toList();
        for (VehicleEntity v : level.getEntitiesOfClass(VehicleEntity.class, about, v -> t.id().equals(v.town()) && v.isVehicle() && MachineRules.machine(v.design())))
            board(level, t.id(), v, may, beside(v, own, onFoot), List.of(), null, null, t, now, () -> raiders);
        for (var e : List.copyOf(BOARDED.get().entrySet())) if (e.getValue().city.equals(t.id()) && (!(level.getEntity(e.getKey()) instanceof VehicleEntity v) || v.knockedOut())) leave(level, e.getKey());
    }

    static void raidOver(ServerLevel level, UUID town) {
        raided.get().remove(town);
        for (var e : List.copyOf(BOARDED.get().entrySet())) if (e.getValue().city.equals(town)) leave(level, e.getKey());
    }

    private static int beside(VehicleEntity v, List<? extends LivingEntity> own, Predicate<LivingEntity> onFoot) {
        double range = MachineTuning.now().escortRange() + v.getBbWidth() / 2;
        return (int) own.stream().filter(a -> onFoot.test(a) && a.distanceTo(v) <= range).count();
    }

    private static void board(ServerLevel level, UUID city, VehicleEntity v, List<CreatureEntity> may, int beside, List<LivingEntity> players, @Nullable Sieges.Geo g, @Nullable Sieges.Night n, Town t, long now,
                              java.util.function.Supplier<List<CreatureEntity>> side) {
        Boarded b = BOARDED.get().get(v.getUUID());
        if (v.knockedOut() || MachineRules.escorted(beside) || may.isEmpty() && b == null && players.isEmpty()) {
            if (b != null) leave(level, v.getUUID());
            return;
        }
        if (b == null) BOARDED.get().put(v.getUUID(), b = new Boarded(city));
        List<CreatureEntity> fit = side.get();
        for (UUID id : List.copyOf(b.by.keySet())) if (!(level.getEntity(id) instanceof CreatureEntity c) || !fit.contains(c) || task(c) == null) {
            b.by.remove(id);
            b.on.remove(id);
            TASKS.get().remove(id);
        }
        // The nearest go for it, as many as there is room for on it.
        boolean outside = g != null && g.walled() && !Ways.inside(g, v.position());
        List<CreatureEntity> near = may.stream().filter(c -> !busy(c) && c.distanceTo(v) <= MachineTuning.now().boardFrom()).sorted(Comparator.comparingDouble(c -> c.distanceToSqr(v))).toList();
        for (int i = 0, room = MachineRules.climbOn(beside, b.by.size()); i < room && i < near.size(); i++) {
            CreatureEntity c = near.get(i);
            // Behind a wall they come out by a side door, and go in by it again.
            boolean door = outside && Ways.inside(g, c.position());
            b.by.put(c.getUUID(), door ? now + DOOR : now);
            TASKS.get().put(c.getUUID(), new Task(Kind.BOARD, null, v.getUUID(), now + 3 * SiegeRules.SECOND, door ? c.blockPosition() : null));
        }
        for (var e : b.by.entrySet()) if (level.getEntity(e.getKey()) instanceof CreatureEntity c) {
            Task was = TASKS.get().get(c.getUUID());
            TASKS.get().put(c.getUUID(), new Task(Kind.BOARD, null, v.getUUID(), now + 3 * SiegeRules.SECOND, was.back));
            if (was.back != null && outside && now >= e.getValue() && Ways.inside(g, c.position())) sideDoor(level, g, v, c);
            if (!b.on.contains(c.getUUID()) && c.getBoundingBox().inflate(CLIMB).intersects(v.getBoundingBox())) b.on.add(c.getUUID());
        }
        List<LivingEntity> on = new ArrayList<>();
        for (UUID id : b.on) if (level.getEntity(id) instanceof LivingEntity e) on.add(e);
        on.addAll(players);
        if (on.isEmpty()) {
            b.work = Math.max(0, b.work - 1);
            if (b.by.isEmpty() && b.work == 0) leave(level, v.getUUID());
            return;
        }
        if (!b.told) told(level, v, b, t, n);
        work(level, v, b, on, n);
    }

    /** Out through the wall beside the gate that is nearest to the vehicle. */
    private static void sideDoor(ServerLevel level, Sieges.Geo g, VehicleEntity v, CreatureEntity c) {
        SiegeRules.Gate gate = Ways.nearest(g, v.position());
        int side = (c.getId() & 1) == 0 ? DOOR_ASIDE : -DOOR_ASIDE;
        Vec3 at = g.face(gate, 2).add(gate.dx == 0 ? side : 0, 0, gate.dz == 0 ? side : 0);
        BlockPos to = CityGuards.ground(level, at);
        if (Math.abs(to.getY() - v.getY()) > 4) to = BlockPos.containing(at.x, v.getY(), at.z);
        c.getNavigation().stop();
        c.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
    }

    /** One second of those on it: its crew first, one after the other, and then the vehicle itself. */
    private static void work(ServerLevel level, VehicleEntity v, Boarded b, List<LivingEntity> on, @Nullable Sieges.Night n) {
        LivingEntity by = on.get(b.work % on.size());
        List<LivingEntity> crew = v.getPassengers().stream().filter(e -> e instanceof LivingEntity l && l.isAlive() && !(l instanceof CreatureEntity c && c.isDowned())).map(e -> (LivingEntity) e).toList();
        by.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        if (!crew.isEmpty()) {
            LivingEntity who = crew.getFirst();
            // Citizens who only drive it are no soldiers: they get off and run.
            if (n != null && who instanceof CreatureEntity c && v.sortie() == null && !n.attackers.contains(c.getUUID())) {
                c.stopRiding();
                c.runFrom(by);
                return;
            }
            double share = MachineRules.onCrew(on.size(), v.comforts().contains(Comfort.CABIN), MachineRules.plated(v.design()));
            who.invulnerableTime = 0;
            who.hurt(level.damageSources().mobAttack(by), (float) (who.getMaxHealth() * share));
            return;
        }
        b.work++;
        level.playSound(null, v.blockPosition(), PrimordiaSounds.RAM_HIT.get(), SoundSource.HOSTILE, 0.8f, 1.4f);
        level.sendParticles(ParticleTypes.CRIT, v.getX(), v.getY() + 0.5, v.getZ(), 8, 0.7, 0.3, 0.7, 0.1);
        if (b.work < MachineTuning.now().wreckSeconds()) return;
        KnockOuts.boarded(level, v);
        leave(level, v.getUUID());
    }

    /** The first is on it: a large mark stands over it, and the besiegers hear what to do about it. */
    private static void told(ServerLevel level, VehicleEntity v, Boarded b, Town t, Sieges.Night n) {
        b.told = true;
        b.mark = mark(level, v);
        level.playSound(null, v.blockPosition(), PrimordiaSounds.SIEGE_ALARM.get(), SoundSource.HOSTILE, 1.5f, 1.4f);
        MinecraftServer server = level.getServer();
        if (v.sortie() != null) Sieges.tell(server, t, Notify.text("civ.machines.boards_wagon").withStyle(net.minecraft.ChatFormatting.GOLD));
        else {
            Sieges.tell(server, t, Notify.text("civ.machines.boarded", v.design().name(), MachineTuning.now().escort()).withStyle(net.minecraft.ChatFormatting.RED));
            NeoForge.EVENT_BUS.post(new VehicleEvent.Boarded(v, v.town()));
        }
    }

    @Nullable
    private static Display.TextDisplay mark(ServerLevel level, VehicleEntity v) {
        Display.TextDisplay d = EntityType.TEXT_DISPLAY.create(level);
        if (d == null) return null;
        CompoundTag tag = d.saveWithoutId(new CompoundTag());
        tag.putString("text", Component.Serializer.toJson(Notify.text("civ.machines.mark").withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.BOLD), level.registryAccess()));
        tag.putString("billboard", "center");
        tag.putBoolean("see_through", true);
        tag.putInt("teleport_duration", 1);
        CompoundTag tr = new CompoundTag();
        tr.put("translation", Vehicles.floats(0, 0, 0));
        tr.put("scale", Vehicles.floats(3, 3, 3));
        tr.put("left_rotation", Vehicles.floats(0, 0, 0, 1));
        tr.put("right_rotation", Vehicles.floats(0, 0, 0, 1));
        tag.put("transformation", tr);
        d.load(tag);
        d.setPos(v.getX(), v.getY() + v.getBbHeight() + 2.2, v.getZ());
        d.addTag("primordia_catapult_stone"); // cleared up as a missile is, if the world closes
        level.addFreshEntity(d);
        return d;
    }

    /** Whoever was on a vehicle, or on the way to it, lets it be; those who came out by a side door go in again. */
    private static void leave(ServerLevel level, UUID vehicle) {
        Boarded b = BOARDED.get().remove(vehicle);
        if (b == null) return;
        if (b.mark != null) b.mark.discard();
        for (UUID id : b.by.keySet()) {
            Task t = TASKS.get().remove(id);
            if (t != null && t.back != null && level.getEntity(id) instanceof CreatureEntity c && c.isAlive() && !c.isDowned()) c.teleportTo(t.back.getX() + 0.5, t.back.getY(), t.back.getZ() + 0.5);
        }
    }

    /** A siege's fight is over: nobody is on anything any more. */
    static void end(ServerLevel level, Sieges.Night n) {
        for (var e : List.copyOf(BOARDED.get().entrySet())) if (Sieges.nights().get(e.getValue().city) == n || Sieges.nights().get(e.getValue().city) == null) leave(level, e.getKey());
        for (UUID id : n.guards) TASKS.get().remove(id);
        for (CreatureEntity c : n.stormers.all()) TASKS.get().remove(c.getUUID());
    }

    private static void clear() {
        for (Boarded b : BOARDED.get().values()) if (b.mark != null) b.mark.discard();
        BOARDED.get().clear();
        TASKS.get().clear();
    }

    // ---- for tests ---------------------------------------------------------------------------------------------------

    /** A leader has the machines go. */
    public static void forTestsGo(UUID city, net.minecraft.server.level.ServerPlayer p) {
        Storm.order(p, dev.primordia.neoforge.network.FieldOrderPayload.of(dev.primordia.core.field.FieldCommand.Say.MACHINES_GO, dev.primordia.core.field.FieldCommand.MACHINES));
    }

    /** One who took cover gets up now. */
    public static void forTestsUp(CreatureEntity c) {
        TASKS.get().remove(c.getUUID());
    }

    public static boolean forTestsPinned(CreatureEntity c) {
        return pinned(c);
    }

    public static boolean forTestsAside(CreatureEntity c) {
        return task(c) instanceof Task t && t.kind == Kind.ASIDE;
    }

    /** How many are on a vehicle, and how many have set out for it, those among them. */
    public static int[] forTestsBoarders(VehicleEntity v) {
        Boarded b = BOARDED.get().get(v.getUUID());
        return b == null ? new int[2] : new int[]{b.on.size(), b.by.size()};
    }
}
