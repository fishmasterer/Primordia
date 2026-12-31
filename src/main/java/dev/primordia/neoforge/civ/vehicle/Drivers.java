package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.CrewOrders;
import dev.primordia.core.civ.vehicle.DriverSkill;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.work.Job;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Movement;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Who drives a vehicle that no player drives (docs/vehicle-orders.md, "Who drives"): any companion, hero, citizen or guard of the player's.
 * Whoever is chosen walks over and climbs in. {@link #send} is the one way to put somebody at the helm.
 */
public final class Drivers {
    private Drivers() {}

    /** How far off somebody can be asked, and how far from the vehicle the one who asks may be. */
    public static final double RANGE = 32;
    /** Ticks somebody walks before they are put aboard, wherever they got to: a fence may be in the way. */
    private static final int WALKS = 160;
    /** How far past its side a seat can be climbed to. */
    private static final double REACH = 1.2;
    /** The names on one page. */
    private static final int NAMES = CityTalkPayload.MAX_ACTIONS - 2;

    private static final String ASK = "crew:who", SEAT = "crew:seat:", DRIVE = "crew:drive", GUARDS = "crew:guards";

    /** Somebody on their way to a seat. */
    private record Walk(UUID vehicle, @Nullable UUID leader, boolean drives, long until) {}

    private static final ServerScoped<Map<UUID, Walk>> walks = ServerScoped.of(HashMap::new); // memory-only: a few seconds on the way to a seat
    /** Which vehicle a player is choosing a driver for. */
    private static final ServerScoped<Map<UUID, UUID>> asked = ServerScoped.perPlayer(HashMap::new); // memory-only: while the screen is open

    // ---- the rules --------------------------------------------------------------------------------------------

    /** Whether somebody could be asked at all: the player's own to command, grown, on their feet and in no other seat. */
    private static boolean may(ServerPlayer p, CreatureEntity c, VehicleEntity v) {
        return c.isAlive() && c.isOwnedBy(p) && !c.isDowned() && !c.isBaby() && !c.isVehicle() && !c.isLeashed() && (!c.isPassenger() || c.getVehicle() == v);
    }

    /** Why this one can't drive that vehicle, or empty if they can. */
    public static Optional<Component> refusal(VehicleEntity v, CreatureEntity c) {
        if (v.knockedOut() || v.refitting() || v.aloft() || v.stats().seats() == 0 || v.getControllingPassenger() != null) return Optional.of(Notify.text("civ.errands.not_now"));
        return VehicleRules.canDrive(v.design(), Movement.drawnHeight(c)) ? Optional.empty() : Optional.of(Notify.text("civ.drivers.too_small"));
    }

    /**
     * Sends somebody to drive a vehicle: they walk to it, climb in and take the helm from whoever has it. With a {@code leader} and no order
     * yet, the vehicle then follows that player; an order it already has goes on. Returns why not, if they can't.
     */
    public static Optional<Component> send(CreatureEntity c, VehicleEntity v, @Nullable ServerPlayer leader) {
        Optional<Component> no = refusal(v, c);
        if (no.isEmpty()) walk(c, v, leader, true);
        return no;
    }

    /** Sends somebody to any free seat of it. */
    static void aboard(CreatureEntity c, VehicleEntity v, @Nullable ServerPlayer leader) {
        walk(c, v, leader, false);
    }

    private static void walk(CreatureEntity c, VehicleEntity v, @Nullable ServerPlayer leader, boolean drives) {
        long now = v.level().getGameTime();
        walks.get().values().removeIf(w -> now > w.until + WALKS || drives && w.drives && w.vehicle.equals(v.getUUID()));
        Walk w = new Walk(v.getUUID(), leader == null ? null : leader.getUUID(), drives, now + WALKS);
        if (c.getVehicle() == v) climb(c, v, w);
        else walks.get().put(c.getUUID(), w);
    }

    /** Whoever is on the way to it stays where they are. */
    static void callOff(VehicleEntity v) {
        walks.get().values().removeIf(w -> w.vehicle.equals(v.getUUID()));
    }

    /** How many are on their way to it. */
    static int coming(VehicleEntity v) {
        return (int) walks.get().values().stream().filter(w -> w.vehicle.equals(v.getUUID()) && v.level().getGameTime() <= w.until + WALKS).count();
    }

    /** Whether somebody sits in a vehicle under orders, or is on the way to one: they do no other work meanwhile. */
    public static boolean busy(CreatureEntity c) {
        return c.getVehicle() instanceof VehicleEntity v && v.crewMode() != CrewOrders.Mode.NONE || walks.get().containsKey(c.getUUID());
    }

    private static void climb(CreatureEntity c, VehicleEntity v, Walk w) {
        walks.get().remove(c.getUUID());
        if (!c.isAlive() || c.isDowned() || v.getControllingPassenger() != null || v.knockedOut() || v.refitting()) return;
        c.setTarget(null);
        c.getNavigation().stop();
        if (w.drives && v.getFirstPassenger() != c) {
            // The first one in has the helm, so everybody gets off for them. It is all one tick, and the vehicle keeps its order.
            List<Entity> others = new ArrayList<>(v.getPassengers());
            others.remove(c);
            v.ejectPassengers();
            c.startRiding(v, true);
            for (Entity e : others) if (v.getPassengers().size() < v.stats().seats()) e.startRiding(v, true);
        } else if (!w.drives && c.getVehicle() != v) {
            if (v.getPassengers().size() >= v.stats().seats()) return;
            c.startRiding(v, true);
        }
        if (c.getVehicle() != v) return;
        v.level().playSound(null, v.blockPosition(), PrimordiaSounds.VEHICLE_CREAK.get(), SoundSource.NEUTRAL, 0.5f, 1.4f);
        if (v.crewMode() == CrewOrders.Mode.NONE) v.setCrew(CrewOrders.Mode.FOLLOW, w.leader);
        recheck(c);
    }

    /** The tribe looks again at who works: a driver's job is somebody else's until they are back. */
    static void recheck(Entity e) {
        if (e instanceof CreatureEntity c && c.getServer() != null) TribeRoles.tribeOf(c).ifPresent(t -> TribeRoles.recheck(c.getServer(), t));
    }

    /** Walks somebody to the vehicle they were sent to, before anything else they might do. */
    public static final class BoardGoal extends Goal {
        private final CreatureEntity c;

        public BoardGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            return !walks.get().isEmpty() && walks.get().containsKey(c.getUUID());
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            Walk w = walks.get().get(c.getUUID());
            if (w == null) return;
            if (!(((ServerLevel) c.level()).getEntity(w.vehicle) instanceof VehicleEntity v) || !v.isAlive()) {
                walks.get().remove(c.getUUID());
                return;
            }
            c.getLookControl().setLookAt(v);
            double near = (v.getBbWidth() + c.getBbWidth()) / 2 + REACH;
            if (c.distanceToSqr(v) <= near * near || c.level().getGameTime() > w.until) climb(c, v, w);
            else if (c.getNavigation().isDone() || dev.primordia.neoforge.util.Ticks.every(c, 10)) c.getNavigation().moveTo(v, 1.25);
        }

        @Override
        public void stop() {
            c.getNavigation().stop();
        }
    }

    // ---- choosing one -----------------------------------------------------------------------------------------

    /** What somebody is to the player, for the line under their name. */
    private static String kind(CreatureEntity c) {
        if (Heroes.of(c).isPresent()) return "hero";
        if (c.work.job() == Job.GUARD) return "guard";
        return TribeRoles.tribeOf(c).isPresent() ? "citizen" : "companion";
    }

    private static final List<String> KINDS = List.of("hero", "companion", "guard", "citizen");

    /** What somebody adds to a vehicle they drive: only a player's own creature adds anything. */
    static DriverSkill skill(CreatureEntity c) {
        return c.getOwnerUUID() == null ? DriverSkill.NONE
                : DriverSkill.of(c.getAttributeBaseValue(Attributes.MOVEMENT_SPEED), Movement.drawnHeight(c), c.getAttributeBaseValue(Attributes.FOLLOW_RANGE), c.bond.value());
    }

    /** How much harder than usual a vehicle rams for who drives it. */
    public static double ramming(Entity vehicle) {
        return vehicle instanceof VehicleEntity v ? v.skill().ram() : 0;
    }

    /** Who somebody is, and what they would add to this vehicle. */
    private static Component about(CreatureEntity c, VehicleEntity v) {
        DriverSkill s = skill(c);
        List<String> adds = new ArrayList<>();
        adds(adds, "speed", s.speed());
        adds(adds, "turn", s.turn());
        if (v.stats().ram()) adds(adds, "ram", s.ram());
        if (v.stats().boltThrower()) adds(adds, "sight", s.sight());
        Component is = Notify.text("civ.drivers.is." + kind(c));
        return adds.isEmpty() ? is : Component.empty().append(is).append(" " + String.join(", ", adds));
    }

    private static void adds(List<String> to, String what, double share) {
        if (DriverSkill.percent(share) > 0) to.add(Notify.text("civ.drivers.adds." + what, DriverSkill.percent(share)).getString());
    }

    static String name(CreatureEntity c) {
        return c.getName().getString();
    }

    /** Who could drive it, those who can first, and then heroes, companions, guards and citizens, the nearest of each. */
    static List<CreatureEntity> near(ServerPlayer p, VehicleEntity v) {
        List<CreatureEntity> all = p.serverLevel().getEntitiesOfClass(CreatureEntity.class, v.getBoundingBox().inflate(RANGE), c -> may(p, c, v));
        Map<CreatureEntity, Integer> rank = new HashMap<>();
        for (CreatureEntity c : all) rank.put(c, (refusal(v, c).isPresent() ? 10 : 0) + KINDS.indexOf(kind(c)));
        all.sort(Comparator.comparingInt((CreatureEntity c) -> rank.get(c)).thenComparingDouble(c -> c.distanceToSqr(v)));
        return all;
    }

    /** Asks who is to drive. Returns false if there is nobody. */
    static boolean ask(ServerPlayer p, VehicleEntity v) {
        List<CreatureEntity> all = near(p, v);
        if (all.isEmpty()) return false;
        asked.get().put(p.getUUID(), v.getUUID());
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        if (all.stream().anyMatch(c -> guards(c) && refusal(v, c).isEmpty())) acts.add(Errands.choice(GUARDS, "guards", Optional.empty()));
        for (CreatureEntity c : all) {
            if (acts.size() >= NAMES) break;
            if (c == v.getFirstPassenger()) continue;
            Optional<Component> no = refusal(v, c);
            acts.add(new CityTalkPayload.Action(SEAT + key(c), name(c), no.orElseGet(() -> about(c, v)).getString(), no.isEmpty()));
        }
        CreatureEntity speaker = v.getFirstPassenger() instanceof CreatureEntity d ? d : all.get(0);
        if (speaker.getVehicle() == v) acts.add(Errands.choice("crew:back", "back", Optional.empty()));
        talk(p, v, speaker, Notify.text("civ.drivers.who"), acts);
        return true;
    }

    private static boolean guards(CreatureEntity c) {
        return c.work.job() == Job.GUARD && !c.isPassenger();
    }

    private static String key(CreatureEntity c) {
        return c.getUUID().toString().substring(0, 13);
    }

    private static void talk(ServerPlayer p, VehicleEntity v, CreatureEntity speaker, Component said, List<CityTalkPayload.Action> acts) {
        Net.send(p, new CityTalkPayload(speaker.getId(), "", Notify.text("civ.drivers.title", v.design().name()), said, List.of(), acts));
    }

    /** A button of the screen that asks who drives. Returns whether it was one. */
    static boolean act(ServerPlayer p, Entity speaker, String action) {
        if (!action.equals(ASK) && !action.startsWith(SEAT) && !action.equals(DRIVE + CityTalkPayload.CLOSES) && !action.equals(GUARDS)) return false;
        if (action.equals(ASK) && speaker.getVehicle() instanceof VehicleEntity on) asked.get().put(p.getUUID(), on.getUUID());
        UUID id = asked.get().get(p.getUUID());
        if (id == null || !(p.serverLevel().getEntity(id) instanceof VehicleEntity v) || !Vehicles.mayUse(p, v) || v.distanceTo(p) > RANGE
                || v.getPassengers().stream().anyMatch(e -> e instanceof Player)) return true;
        if (action.equals(ASK)) ask(p, v);
        else if (action.equals(GUARDS)) {
            Vehicles.boardGuards(p, v);
            said(p, Notify.text("civ.drivers.coming.guards", v.design().name()));
            if (speaker instanceof CreatureEntity c) talk(p, v, c, Notify.text("civ.drivers.on_the_way"), List.of());
        } else if (action.startsWith(SEAT)) {
            // Whoever is named answers, so that the player sees whom they chose before they come.
            near(p, v).stream().filter(c -> action.equals(SEAT + key(c))).findFirst().ifPresent(c -> talk(p, v, c, Notify.text("civ.drivers.shall_i", v.design().name()),
                    List.of(new CityTalkPayload.Action(DRIVE + CityTalkPayload.CLOSES, Notify.text("civ.errands.ask.drive").getString(),
                            refusal(v, c).orElseGet(() -> Notify.text("civ.errands.ask.drive.hint")).getString(), refusal(v, c).isEmpty()), Errands.choice(ASK, "somebody_else", Optional.empty()))));
        } else if (speaker instanceof CreatureEntity c && may(p, c, v) && c.distanceToSqr(v) <= 4 * RANGE * RANGE) {
            asked.get().remove(p.getUUID());
            said(p, send(c, v, p).orElseGet(() -> Notify.text("civ.drivers.coming", name(c), v.design().name())));
        }
        return true;
    }

    private static void said(ServerPlayer p, Component line) {
        Notify.bar(p, line);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.CREW_ORDER.get(), SoundSource.PLAYERS, 0.8f, 1.1f);
    }

    /** Who drives it now, for its orders screen. */
    static Optional<Component> now(VehicleEntity v) {
        return v.getFirstPassenger() instanceof CreatureEntity c ? Optional.of(Notify.text("civ.drivers.now", name(c), about(c, v))) : Optional.empty();
    }
}
