package dev.primordia.neoforge.client.moment;

import dev.primordia.core.anim.FightPose;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.Touch;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A piece of ground something is shown on: before a gate, round a bell stone or on a hill ({@link GateScenes}, {@link RivalScenes}). x runs to the
 * right of one who looks at it from outside, z towards them. The bodies on it are this client's own, and nobody can touch them.
 */
public final class Ground {
    private static final int FIRST_ID = -7_930_000, IDS = 9_000;
    private static int nextId = FIRST_ID;

    final ClientLevel level;
    final BlockPos at;
    final int outX, outZ;
    private final Map<Integer, CreatureEntity> bodies = new HashMap<>();
    private final Set<Integer> here = new HashSet<>();

    Ground(ClientLevel level, BlockPos at, int outX, int outZ) {
        this.level = level;
        this.at = at;
        this.outX = outX;
        this.outZ = outZ;
    }

    /** Whether this body is only shown somewhere. */
    public static boolean actor(Entity e) { return e.getId() <= FIRST_ID && e.getId() > FIRST_ID - IDS; }

    static int id() {
        if (nextId <= FIRST_ID - IDS) nextId = FIRST_ID;
        return nextId--;
    }

    /** Half the crowd and less light where the machine has less to give. */
    static boolean few() { return Touch.on() || Minecraft.getInstance().options.particles().get() == ParticleStatus.MINIMAL; }

    static boolean night(ClientLevel level) {
        long time = level.getDayTime() % 24000;
        return time >= 13000 && time < 23000;
    }

    Vec3 middle() { return Vec3.atBottomCenterOf(at); }

    /** A place of its own in the world. */
    Vec3 to(double x, double y, double z) { return middle().add(x * outZ + z * outX, y, -x * outX + z * outZ); }

    /** How high one stands there, or NaN over water, on a roof and where nothing is loaded. */
    double top(double x, double z) {
        Vec3 p = to(x, 0, z);
        int bx = (int) Math.floor(p.x), bz = (int) Math.floor(p.z), y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        return y <= level.getMinBuildHeight() || Math.abs(y - at.getY()) > 2 || !level.getFluidState(new BlockPos(bx, y - 1, bz)).isEmpty() ? Double.NaN : y - at.getY();
    }

    float yaw(double turn) { return (float) -(turn + Math.toDegrees(Math.atan2(outX, outZ))); }

    /** Someone is there and stands so. They are where they were said to be last for as long as they are named each tick. */
    CreatureEntity stands(int nth, Optional<Genome> body, int dress, double x, double z, double turn, double size, FightPose pose) {
        double y = top(x, z);
        if (body.isEmpty() || Double.isNaN(y)) return null;
        here.add(nth);
        Vec3 p = to(x, y, z);
        float yaw = yaw(turn);
        CreatureEntity c = bodies.get(nth);
        if (c == null) {
            c = Primordia.CREATURE.get().create(level);
            c.setNoAi(true);
            c.setGenome(body.get());
            c.setDress(dress);
            c.getAttribute(Attributes.SCALE).setBaseValue(size);
            c.setNoGravity(true);
            c.noPhysics = true;
            c.setSilent(true);
            c.setInvulnerable(true);
            c.scenery();
            c.setId(id());
            c.setUUID(UUID.randomUUID());
            c.moveTo(p.x, p.y, p.z, yaw, 0);
            c.yRotO = c.yBodyRot = c.yBodyRotO = c.yHeadRot = c.yHeadRotO = yaw;
            level.addEntity(c);
            bodies.put(nth, c);
        } else {
            if (c.position().distanceToSqr(p) > 1e-4) c.setPos(p);
            c.setYRot(yaw);
            c.yBodyRot = c.yHeadRot = yaw;
        }
        c.setOnGround(true);
        c.staged(pose);
        return c;
    }

    /** Whoever wasn't named since the last time is gone. */
    void others() {
        bodies.entrySet().removeIf(e -> {
            if (here.contains(e.getKey())) return false;
            level.removeEntity(e.getValue().getId(), Entity.RemovalReason.DISCARDED);
            return true;
        });
        here.clear();
    }

    void empty() {
        here.clear();
        others();
    }

    void sound(double x, double z, SoundEvent s, float volume, float pitch) {
        Vec3 p = to(x, 1, z);
        level.playLocalSound(p.x, p.y, p.z, s, SoundSource.AMBIENT, volume, pitch, false);
    }
}
