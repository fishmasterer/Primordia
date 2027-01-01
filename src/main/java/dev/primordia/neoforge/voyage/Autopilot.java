package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.AutoRoute;
import dev.primordia.core.galaxy.DeepRules;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.voyage.ship.FlightRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.headquarters.Stations;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.voyage.space.DeepPayloads;
import dev.primordia.neoforge.voyage.space.Warps;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * No Man's Sky's autopilot (docs/autopilot.md): a ship flies itself to its course, or straight on, while its pilot walks about
 * inside. It keeps to this star, goes no faster than a pilot would, and stops beside what it was sent to: landing, docking and
 * warping stay the pilot's. It lets go when anyone steers, when an enemy comes near, and when nobody who may fly is aboard.
 */
public final class Autopilot {
    private Autopilot() {}

    /** An enemy this near ends it, in blocks: well before it shoots ({@code VoidRules.CORSAIR_LEASH}). */
    static final double FOE = 96;
    /** Nor does it start within this many ticks of a hit. */
    private static final int QUIET = 200;
    /** How long it waits for someone on their way between a seat and the rooms, or for the ship to load, in ticks. */
    private static final int GRACE = 100;
    /** It has met something it can't get past when it goes less than this far in this many ticks. */
    private static final int STUCK = 160;
    private static final double MOVED = 10;
    /** The longest it flies at once, in ticks: far more than the longest way there is. */
    private static final int LONGEST = 12000;
    /** Within this many blocks of where it stops it has got there. */
    private static final double THERE = 3;

    /** Keeps the way ahead of a ship loaded, as nobody may be out there to do it. */
    private static final TicketType<ChunkPos> WAY = TicketType.create("primordia_autopilot", Comparator.comparingLong(ChunkPos::toLong), 60);

    private static final class Trip {
        UUID by;
        /** The id of the planet or station, or "" for straight on. */
        String body;
        AutoRoute.Goal goal;
        AutoRoute.Nose nose;
        final int began;
        int away, noHelm, gone, stoodAt;
        Vec3 stood;
        boolean up;

        Trip(UUID by, String body, int now, ShipEntity ship) {
            this.by = by;
            this.body = body;
            began = stoodAt = now;
            stood = ship.position();
            nose = new AutoRoute.Nose(ship.getYRot(), 0, 0, 0);
        }
    }

    private static final ServerScoped<Map<UUID, Trip>> trips = ServerScoped.of(HashMap::new); // memory-only: a restart leaves the ship where it is, as with no pilot

    // ---- on and off -------------------------------------------------------------------------------------------

    /** Someone aboard asks for it, from their seat or the rooms: on, or off. */
    public record Press(boolean on) implements CustomPacketPayload {
        public static final Type<Press> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "autopilot"));
        public static final StreamCodec<ByteBuf, Press> STREAM_CODEC = ByteBufCodecs.BOOL.map(Press::new, Press::on);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void payloads(net.neoforged.neoforge.network.registration.PayloadRegistrar r) {
        r.playToServer(Press.TYPE, Press.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) press(p, msg.on());
        }));
    }

    public static boolean on(ShipEntity ship) {
        return trips.get().containsKey(ship.getUUID());
    }

    /** The ship a player sits in or is inside of. */
    private static Optional<ShipEntity> aboard(ServerPlayer p) {
        if (p.getVehicle() instanceof ShipEntity s) return Optional.of(s);
        int plot = Interiors.is(p.level()) ? Interiors.plotOf(p) : 0;
        return plot == 0 ? Optional.empty() : Interiors.shipAt(p.server, plot);
    }

    /** Turns it on or off for the ship a player is aboard. Whether it did. */
    public static boolean press(ServerPlayer p, boolean on) {
        ShipEntity ship = aboard(p).orElse(null);
        if (ship == null) return no(p, "not_aboard");
        if (!ship.mayFly(p)) return no(p, "not_yours");
        if (ship.getControllingPassenger() instanceof ServerPlayer pilot && pilot != p) return no(p, "has_pilot");
        if (on == on(ship)) return false; // two presses crossed
        if (!on) {
            stop(ship, "off", Notify.Tone.NOTE);
            return true;
        }
        Optional<String> no = refusal(p, ship);
        if (no.isPresent()) return no(p, no.get());
        String body = Deep.courseOf(p).orElse("");
        Trip t = new Trip(p.getUUID(), body, p.server.getTickCount(), ship);
        if (Deep.is(ship.level())) {
            AutoRoute.Goal goal = goal(ship, body).orElse(null);
            if (goal == null) return no(p, body.isEmpty() ? "in_the_way" : "no_course");
            if (left(ship, goal) <= THERE) return no(p, "there");
            t.goal = goal;
        } else {
            if (body.isEmpty() || !Deep.leaves(ship.level()) || Deep.overBody(p, ship.level()).filter(body::equals).isPresent()) return no(p, "course_first");
            t.up = true;
        }
        trips.get().put(ship.getUUID(), t);
        ship.setAuto(true);
        everyone(ship).forEach(q -> Notify.bar(q, Notify.Tone.NEWS, body.isEmpty() ? "voyage.auto.straight" : "voyage.auto.on"));
        tell(ship, t);
        return true;
    }

    private static boolean no(ServerPlayer p, String why) {
        Notify.bar(p, Notify.Tone.NOTE, "voyage.auto." + why);
        return false;
    }

    /** Why it can't fly this ship now, whatever the course. */
    private static Optional<String> refusal(ServerPlayer p, ShipEntity ship) {
        if (!Deep.on()) return Optional.of("no_space");
        if (ship.docked() != 0) return Optional.of("docked");
        if (ship.work() != null || ship.crippled()) return Optional.of("broken");
        if (Warps.bound(ship).isPresent()) return Optional.of("warping");
        if (!Deep.is(ship.level()) && ship.onGround()) return Optional.of("take_off");
        if (centre(ship)) return Optional.of("centre");
        if (foe(ship, p) || ship.tickCount - ship.lastHit < QUIET) return Optional.of("foe");
        if (hostile(ship, p) && !(ship.getControllingPassenger() instanceof ServerPlayer)) return Optional.of("helm");
        return Optional.empty();
    }

    /** The pilot picked something else round this star on the map: it goes there instead. */
    public static void retarget(ServerPlayer p, ShipEntity ship, String body) {
        Trip t = trips.get().get(ship.getUUID());
        if (t == null) return;
        t.by = p.getUUID();
        t.body = body;
        if (!t.up) t.goal = goal(ship, body).orElse(t.goal);
        tell(ship, t);
    }

    /** Lets go of a ship: whoever has the helm flies it from there, and with nobody there it waits where it is. */
    private static void stop(ShipEntity ship, String why, Notify.Tone tone) {
        trips.get().remove(ship.getUUID());
        ship.setAuto(false);
        if (Deep.is(ship.level())) Deep.wasAt(ship);
        for (ServerPlayer p : everyone(ship)) {
            Net.send(p, new DeepPayloads.Auto(false, "", 0));
            if (why.isEmpty()) continue;
            if (tone == Notify.Tone.DANGER) {
                Notify.title(p, Notify.text("voyage.auto.title"), Notify.text("voyage.auto." + why));
                p.playNotifySound(SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1f, 0.7f); // the rooms are a world of their own: nothing outside is heard there
            } else Notify.bar(p, tone, "voyage.auto." + why);
        }
    }

    private static List<ServerPlayer> everyone(ShipEntity ship) {
        List<ServerPlayer> out = new ArrayList<>(Rides.inside(ship));
        for (Entity e : ship.getPassengers()) if (e instanceof ServerPlayer p) out.add(p);
        return out;
    }

    // ---- what ends it -----------------------------------------------------------------------------------------

    private static boolean centre(ShipEntity ship) {
        return Deep.systemOf(ship.level(), ship.position()).filter(s -> s.role() == Star.Role.CENTRE).isPresent();
    }

    /** Whether something near means this ship harm. */
    private static boolean foe(ShipEntity ship, ServerPlayer p) {
        return !ship.level().getEntitiesOfClass(Voids.CorsairEntity.class, ship.getBoundingBox().inflate(FOE),
                c -> c.isAlive() && c.hostileTo(p) && !c.gaveUp() && !c.adrift() && !c.leaving() && !c.enginesOut() && !ShipPowers.calm(c)).isEmpty();
    }

    /**
     * Whether an empire at war with the pilot holds this star. Its ships go for whoever is at the helm, so somebody has to stay
     * there: nobody slips past them by walking about inside.
     */
    private static boolean hostile(ShipEntity ship, ServerPlayer p) {
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        return town != null && Deep.systemOf(ship.level(), ship.position()).flatMap(s -> EmpireRealms.empireAt(p.server, s.address(), town))
                .filter(id -> EmpireFleets.hostile(p.server, town, id)).isPresent();
    }

    /** Someone aboard who may fly this ship: whoever turned it on if they still are, else anyone. */
    private static Optional<ServerPlayer> flier(ShipEntity ship, Trip t) {
        List<ServerPlayer> all = everyone(ship).stream().filter(p -> p.isAlive() && ship.mayFly(p)).toList();
        return all.stream().filter(p -> p.getUUID().equals(t.by)).findFirst().or(() -> all.stream().findFirst());
    }

    /** Each tick, before ships climb out of a sky or dive into one ({@link Deep}). */
    public static void tick(MinecraftServer server) {
        if (trips.get().isEmpty()) return;
        int now = server.getTickCount();
        for (Map.Entry<UUID, Trip> e : List.copyOf(trips.get().entrySet())) {
            Trip t = e.getValue();
            ShipEntity ship = Jumps.find(server, e.getKey()).orElse(null);
            if (ship == null) {
                // One that has just climbed out of a sky may take longer to load than that: it is waited for as long as its riders are.
                if (!Jumps.awaited(e.getKey()) && ++t.gone > GRACE) trips.get().remove(e.getKey());
                continue;
            }
            t.gone = 0;
            ServerPlayer p = flier(ship, t).orElse(null);
            t.away = p != null ? 0 : Jumps.awaited(e.getKey()) ? t.away : t.away + 1;
            if (p == null) {
                if (t.away > GRACE) stop(ship, "nobody", Notify.Tone.NOTE);
                continue;
            }
            t.by = p.getUUID();
            if (!Deep.on() || ship.docked() != 0 || ship.work() != null || Warps.bound(ship).isPresent()) {
                stop(ship, "", Notify.Tone.NOTE);
                continue;
            }
            if (ship.crippled() || ship.tickCount - ship.lastHit < 20 || now % 5 == 0 && foe(ship, p)) {
                stop(ship, "danger", Notify.Tone.DANGER);
                continue;
            }
            if (now % 5 == 0) {
                t.noHelm = ship.getControllingPassenger() instanceof ServerPlayer || !hostile(ship, p) ? 0 : t.noHelm + 5;
                if (t.noHelm > GRACE / 2) {
                    stop(ship, "helm_left", Notify.Tone.DANGER);
                    continue;
                }
            }
            if (t.up && !Deep.is(ship.level()) && ship.getY() >= DeepRules.LEAVE) {
                ShipEntity out = Deep.rise(p, ship).orElse(null);
                trips.get().remove(e.getKey());
                AutoRoute.Goal goal = out == null ? null : goal(out, t.body).orElse(null);
                if (goal == null) {
                    stop(out == null ? ship : out, "blocked", Notify.Tone.NOTE);
                    continue;
                }
                Trip on = new Trip(t.by, t.body, now, out);
                on.goal = goal;
                trips.get().put(out.getUUID(), on);
                out.setAuto(true);
                hold(out, Vec3.ZERO);
                continue;
            }
            if (!t.up && left(ship, t.goal) <= THERE) {
                stop(ship, t.body.isEmpty() ? "end" : t.body.equals(AutoRoute.STATION) ? "at_station" : "arrived", Notify.Tone.NEWS);
                continue;
            }
            if (now - t.began > LONGEST || now - t.stoodAt >= STUCK && ship.position().distanceTo(t.stood) < MOVED) {
                stop(ship, "blocked", Notify.Tone.NOTE);
                continue;
            }
            if (now - t.stoodAt >= STUCK) {
                t.stood = ship.position();
                t.stoodAt = now;
            }
            if (now % 5 == 0) hold(ship, ship.getDeltaMovement());
            if (now % 20 == 0) {
                tell(ship, t);
                if (!t.up) Deep.wasAt(ship);
            }
        }
    }

    // ---- flying -----------------------------------------------------------------------------------------------

    private static double gap(ShipEntity ship) {
        return DeepRules.gap(ship.body().width());
    }

    private static double left(ShipEntity ship, AutoRoute.Goal g) {
        return g.left(ship.getX(), ship.getY(), ship.getZ());
    }

    private static Optional<AutoRoute.Station> station(ShipEntity ship) {
        return Stations.of(ship.getServer(), SystemLayout.starAt(ship.getX(), ship.getZ()))
                .map(s -> new AutoRoute.Station(s.at().getX(), s.at().getY(), s.at().getZ(), Math.hypot(HqPlan.STATION.x1(), HqPlan.STATION.z1())));
    }

    private static Optional<SystemLayout> layout(ShipEntity ship) {
        return Deep.systemOf(ship.level(), ship.position()).map(s -> Deep.layout(ship.getServer(), s));
    }

    private static Optional<AutoRoute.Goal> goal(ShipEntity ship, String body) {
        if (body.equals(AutoRoute.STATION)) return station(ship).map(s -> AutoRoute.to(s, gap(ship)));
        return layout(ship).flatMap(l -> body.isEmpty() ? AutoRoute.ahead(l, station(ship), ship.getX(), ship.getY(), ship.getZ(), ship.getYRot(), gap(ship))
                : AutoRoute.to(l, body, gap(ship)));
    }

    /** One tick of it: turns the ship and says how fast it goes now, or null when it doesn't fly it. Called by the ship as it moves. */
    static double[] fly(ShipEntity ship, double[] v, FlightRules.Craft craft, double cap) {
        Trip t = trips.get().get(ship.getUUID());
        if (t == null) return null;
        if (t.up) return FlightRules.fly(v, new FlightRules.Stick(0, 0, 1, ship.getYRot(), 0), craft, false); // straight up, clear of the hills
        // It waits for the way to load: out in what isn't, the ship would stop being there.
        if (!((ServerLevel) ship.level()).isPositionEntityTicking(BlockPos.containing(ship.position().add(v[0] * 10, 0, v[2] * 10)))) {
            t.stoodAt = ship.getServer().getTickCount();
            t.stood = ship.position();
            return new double[]{v[0] * 0.8, v[1] * 0.8, v[2] * 0.8};
        }
        SystemLayout l = layout(ship).orElse(null);
        if (l == null || t.goal == null) return null;
        double[] way = AutoRoute.way(l, station(ship), t.goal, ship.getX(), ship.getY(), ship.getZ(), gap(ship), ship.body().high());
        AutoRoute.Step s = AutoRoute.fly(t.nose, v, way, craft, cap, left(ship, t.goal));
        t.nose = s.nose();
        ship.setYRot(net.minecraft.util.Mth.wrapDegrees((float) t.nose.yaw()));
        ship.yBodyRot = ship.yHeadRot = ship.getYRot();
        return s.velocity();
    }

    private static void hold(ShipEntity ship, Vec3 v) {
        ChunkPos c = new ChunkPos(BlockPos.containing(ship.position().add(v.scale(10))));
        ((ServerLevel) ship.level()).getChunkSource().addRegionTicket(WAY, c, 6, c);
    }

    /** Tells everyone aboard where it goes and how long that takes, about. */
    private static void tell(ShipEntity ship, Trip t) {
        int seconds = t.up ? 0 : (int) Math.ceil(left(ship, t.goal) / Math.max(0.1, ship.fullSpeed(true)) / 20);
        for (ServerPlayer p : everyone(ship)) Net.send(p, new DeepPayloads.Auto(true, t.body, seconds));
    }

    /** The name of the key, for messages that speak of it. */
    public static Component key() {
        return Component.keybind("key.primordia.autopilot");
    }
}
