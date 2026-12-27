package dev.primordia.neoforge.voyage;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.voyage.ship.CrewPaths;
import dev.primordia.core.voyage.ship.CrewShots;
import dev.primordia.core.voyage.ship.CrewWork;
import dev.primordia.core.voyage.ship.CrewWork.Hour;
import dev.primordia.core.voyage.ship.CrewWork.Job;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The shipmates as they are seen in a ship's rooms ({@link Berths}): a likeness of each that walks to its station, eats at the stove, sits about
 * in the evening and sleeps by its bunk, and runs to its post when the ship is hit. There only while a player is inside. It is never saved and nothing
 * can hurt, push, lead or carry it off: the creature itself is safe in its owner's storage all the while.
 */
public final class AboardBodies {
    private AboardBodies() {}

    /** The likenesses in each plot, by the creature they are of. */
    private static final ServerScoped<Map<Integer, Map<UUID, CreatureEntity>>> bodies = ServerScoped.of(HashMap::new); // memory-only: made again whenever someone is inside

    static void register() {
        // Nobody inside, or the ship gone: nobody walks there.
        dev.primordia.neoforge.clock.WorldClock.every(20, server -> {
            for (int plot : List.copyOf(bodies.get().keySet())) if (!Interiors.anyone(server, plot)) clear(plot);
        });
    }

    private static void clear(int plot) {
        Map<UUID, CreatureEntity> there = bodies.get().remove(plot);
        if (there != null) there.values().forEach(CreatureEntity::discard);
    }

    /** Has the likenesses in a plot's rooms agree with who crews the ship, and sends each where it should be. */
    static void second(MinecraftServer server, int plot, List<Berths.Mate> mates) {
        if (!Interiors.anyone(server, plot)) {
            clear(plot);
            return;
        }
        Map<UUID, CreatureEntity> there = bodies.get().computeIfAbsent(plot, k -> new HashMap<>());
        there.values().removeIf(b -> {
            if (!b.isRemoved() && mates.stream().anyMatch(m -> m.id().equals(b.aboard().id))) return false;
            b.discard();
            return true;
        });
        if (mates.isEmpty()) return;
        Rooms.Shell shell = Interiors.shellOf(server, plot);
        if (shell.entry() == null) return;
        ServerLevel level = Interiors.level(server);
        ShipEntity ship = Interiors.body(server, plot).orElse(null);
        for (int i = 0; i < mates.size(); i++) {
            Berths.Mate m = mates.get(i);
            CreatureEntity b = there.get(m.id());
            boolean fresh = b == null;
            if (fresh) {
                b = Primordia.CREATURE.get().create(level);
                if (b == null) continue;
                b.setAboard(new Body(plot, m.id(), i));
                b.setGenome(m.body());
                b.setGivenName(m.name());
            }
            Body a = b.aboard();
            a.job = m.job().filter(j -> ship == null || !Berths.relieved(ship, j)).orElse(null);
            a.place = i;
            a.alarm = ship != null && ship.tickCount - ship.lastHit >= 0 && ship.tickCount - ship.lastHit < CrewWork.ALARM_SECONDS * 20;
            a.decide(level, shell, b, there.values(), fresh);
            if (fresh) {
                there.put(m.id(), b);
                level.addFreshEntity(b);
            }
        }
    }

    private static boolean clear(ServerLevel level, int plot, Rooms.Spot s) {
        BlockPos at = Interiors.place(plot, s);
        BlockState there = level.getBlockState(at);
        if (there.isAir() || there.getBlock() instanceof DoorBlock || Interiors.isShell(there)) return true;
        VoxelShape shape = there.getCollisionShape(level, at);
        return shape.isEmpty() || shape.max(Direction.Axis.Y) <= 0.13;
    }

    /** Most floor places the screen is told of: the nearest to where the crew gathers. */
    private static final int FLOOR = 900;

    /** Where things are, for the view of the shipmates' screen: every floor place that can be walked to, where the crew gathers, and for each job where it is done and where one stands for it. */
    static CompoundTag rooms(ServerLevel level, int plot) {
        CompoundTag t = new CompoundTag();
        Rooms.Shell shell = Interiors.shellOf(level.getServer(), plot);
        if (shell.entry() == null) return t;
        List<Rooms.Spot> floor = floor(level, plot, shell);
        Rooms.Spot middle = CrewShots.gather(floor, shell.all(Rooms.Piece.TABLE)).orElse(null);
        if (middle == null) return t;
        t.putLong("Gather", Interiors.place(plot, middle).asLong());
        t.putLongArray("Floor", floor.stream().sorted(java.util.Comparator.comparingInt((Rooms.Spot s) -> Math.abs(s.x() - middle.x()) + 4 * Math.abs(s.y() - middle.y()) + Math.abs(s.z() - middle.z())))
                .limit(FLOOR).mapToLong(s -> Interiors.place(plot, s).asLong()).toArray());
        List<Rooms.Spot> taken = new ArrayList<>();
        for (Job j : Job.values()) CrewPaths.station(shell, j).ifPresent(piece -> CrewPaths.beside(shell, floor, piece, taken).ifPresent(at -> {
            taken.add(at);
            t.putLongArray(j.id(), new long[]{Interiors.place(plot, piece).asLong(), Interiors.place(plot, at).asLong()});
        }));
        return t;
    }

    /** Every floor place that can be walked to from the door. */
    static List<Rooms.Spot> floor(ServerLevel level, int plot, Rooms.Shell shell) {
        if (shell.entry() == null) return List.of();
        Rooms.Spot door = new Rooms.Spot(Mth.floor(shell.entry().x()), Mth.floor(shell.entry().y()), Mth.floor(shell.entry().z()));
        return CrewPaths.from(shell, door, s -> clear(level, plot, s)).keySet().stream().filter(s -> CrewPaths.floor(shell, s) && clear(level, plot, s)).sorted(CrewPaths.ORDER).toList();
    }

    /** One of them has its meal. */
    static void eats(MinecraftServer server, int plot, UUID id) {
        CreatureEntity b = bodies.get().getOrDefault(plot, Map.of()).get(id);
        if (b != null && !b.isRemoved()) b.playEat();
    }

    /** Someone uses a shipmate: it says who it is and what it does aboard. */
    public static void use(ServerPlayer p, CreatureEntity b) {
        b.celebrate();
        Notify.bar(p, Notify.Tone.NOTE, "voyage.mate.hello." + (b.aboard().job == null ? "off" : b.aboard().job.id()), b.givenName());
    }

    /** What the look card says of one: whose it is and its job. */
    public static Optional<String[]> look(MinecraftServer server, CreatureEntity b) {
        return Berths.mates(server, b.aboard().plot).stream().filter(m -> m.id().equals(b.aboard().id)).findFirst()
                .map(m -> new String[]{server.getProfileCache() == null ? "" : server.getProfileCache().get(m.owner()).map(com.mojang.authlib.GameProfile::getName).orElse(""),
                        m.job().map(Job::id).orElse("off")});
    }

    /** Where a likeness is going and what it does there. Not saved: the likeness isn't either. */
    public static final class Body {
        final int plot;
        final UUID id;
        private int place;
        @Nullable private Job job;
        private boolean alarm;
        /** What it goes to and turns to, and the place it stands at for it. */
        @Nullable private Rooms.Spot piece, target;
        private String errand = "";
        private Activity does = Activity.NONE;
        private List<Rooms.Spot> way = List.of();
        private int step;

        Body(int plot, UUID id, int place) {
            this.plot = plot;
            this.id = id;
            this.place = place;
        }

        /** Which creature it is a likeness of. */
        public UUID forTestsId() {
            return id;
        }

        /** What it is about, for a test that fails. */
        public String forTestsSays() {
            return job + " to " + target + " for " + errand + ", step " + step + " of " + way;
        }

        private Vec3 at(Rooms.Spot s) {
            return Vec3.atBottomCenterOf(Interiors.place(plot, s));
        }

        private Rooms.Spot spot(Vec3 at) {
            Rooms.Corner c = Rooms.corner(plot);
            return new Rooms.Spot(Mth.floor(at.x) - c.x(), Mth.floor(at.y + 0.6) - c.y(), Mth.floor(at.z) - c.z());
        }

        /** Works out what it should be doing, and the way there if that is something else than before. */
        private void decide(ServerLevel level, Rooms.Shell shell, CreatureEntity b, Collection<CreatureEntity> all, boolean fresh) {
            Hour hour = alarm ? Hour.WORK : CrewWork.hour(level.getServer().overworld().getDayTime());
            Optional<Rooms.Spot> to = Optional.empty();
            does = Activity.NONE;
            if (alarm && job == Job.ENGINEER) to = BurstPanels.first(plot).map(p -> spot(Vec3.atCenterOf(p).subtract(0, 0.5, 0)));
            if (to.isEmpty() && hour == Hour.EAT) to = CrewPaths.first(shell, Rooms.Piece.STOVE).or(() -> CrewPaths.first(shell, Rooms.Piece.TABLE));
            if (to.isEmpty() && (hour == Hour.WORK || hour == Hour.EAT) && job != null) {
                to = CrewPaths.station(shell, job);
                if (alarm || level.getGameTime() / 100 % 3 != 0) does = Activity.WORK; // it looks up from its work now and then
            }
            if (hour == Hour.SLEEP) {
                List<Rooms.Spot> bunks = shell.all(Rooms.Piece.BUNK).stream().sorted(CrewPaths.ORDER).toList();
                if (!bunks.isEmpty()) to = Optional.of(bunks.get(place % bunks.size()));
                does = Activity.REST;
            }
            if (to.isEmpty()) {
                // Off duty, or the evening: somewhere to sit, and somewhere else after a while.
                List<Rooms.Spot> about = new ArrayList<>(shell.all(Rooms.Piece.COUCH));
                about.addAll(shell.all(Rooms.Piece.TABLE));
                about.addAll(shell.all(Rooms.Piece.WINDOW));
                about.addAll(shell.all(Rooms.Piece.NEST));
                about.sort(CrewPaths.ORDER);
                if (!about.isEmpty()) to = Optional.of(about.get((int) Math.floorMod((level.getGameTime() / 800 + place) * 31 + id.hashCode(), (long) about.size())));
            }
            if (to.isEmpty()) return;
            String now = to.get() + (alarm ? "!" : "");
            Rooms.Spot from = fresh ? spot(entry(shell)) : spot(b.position());
            if (!fresh && now.equals(errand) && target != null && (step < way.size() || from.equals(target)) && clear(level, target)) return;
            errand = now;
            piece = to.get();
            Map<Rooms.Spot, Rooms.Spot> reach = CrewPaths.from(shell, from, s -> clear(level, s));
            if (reach.size() < 2 && !fresh) reach = CrewPaths.from(shell, from = spot(entry(shell)), s -> clear(level, s)); // walled in by a refit: back to the door
            List<Rooms.Spot> taken = all.stream().filter(o -> o != b).map(o -> o.aboard().target).filter(java.util.Objects::nonNull).toList();
            List<Rooms.Spot> places = reach.keySet().stream().filter(s -> clear(level, s)).toList(); // where it stands counts only while nothing was put there
            target = CrewPaths.beside(shell, places, piece, taken).orElse(from);
            way = CrewPaths.way(reach, target);
            step = 0;
            if (!fresh && b.position().distanceToSqr(at(from)) < 4) return;
            // Just made, or left in a wall: it is there at once, and nobody saw it come.
            Vec3 at = at(target);
            b.moveTo(at.x, at.y, at.z, b.getYRot(), 0);
            way = List.of();
            face(b, at(piece), 180);
        }

        private Vec3 entry(Rooms.Shell shell) {
            Rooms.Corner c = Rooms.corner(plot);
            Rooms.Entry e = shell.entry();
            return new Vec3(c.x() + e.x(), c.y() + e.y(), c.z() + e.z());
        }

        /** Whether nothing of a player's stands in a place: it walks over a carpet and through a door, and round the rest. */
        private boolean clear(ServerLevel level, Rooms.Spot s) {
            return AboardBodies.clear(level, plot, s);
        }

        /** One tick (server). */
        public void tick(CreatureEntity b) {
            ServerLevel level = (ServerLevel) b.level();
            // A likeness nobody keeps a list of any more, or whose rooms have emptied.
            if (bodies.get().getOrDefault(plot, Map.of()).get(id) != b) {
                b.discard();
                return;
            }
            b.setDeltaMovement(Vec3.ZERO);
            if (step >= way.size()) {
                if (b.activity() != does) b.setActivity(does);
                if (piece != null && does != Activity.REST) face(b, at(piece), 12);
                return;
            }
            if (b.activity() != Activity.NONE) b.setActivity(Activity.NONE);
            Rooms.Spot next = way.get(step);
            if (!clear(level, next)) { // something was put there since
                errand = "";
                way = List.of();
                return;
            }
            Vec3 to = at(next), by = to.subtract(b.position());
            double far = by.length(), pace = alarm ? CrewWork.RUN : CrewWork.WALK;
            if (far <= pace) {
                b.setPos(to);
                step++;
                return;
            }
            Vec3 on = b.position().add(by.scale(pace / far));
            b.setPos(on);
            if (by.horizontalDistanceSqr() > 1e-4) face(b, to, 25);
        }

        private static void face(CreatureEntity b, Vec3 at, float most) {
            Vec3 d = at.subtract(b.position());
            if (d.horizontalDistanceSqr() < 1e-4) return;
            float yaw = Mth.approachDegrees(b.getYRot(), (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90, most);
            b.setYRot(yaw);
            b.setYBodyRot(yaw);
            b.setYHeadRot(yaw);
        }
    }

    // ---- for tests ----------------------------------------------------------------------------------------------

    public static Collection<CreatureEntity> forTestsIn(int plot) {
        return List.copyOf(bodies.get().getOrDefault(plot, Map.of()).values());
    }

    /** What one stands before when it is where it wants to be. */
    public static Optional<BlockPos> forTestsPiece(CreatureEntity b) {
        return b.aboard().step < b.aboard().way.size() ? Optional.empty() : Optional.ofNullable(b.aboard().piece).map(s -> Interiors.place(b.aboard().plot, s));
    }
}
