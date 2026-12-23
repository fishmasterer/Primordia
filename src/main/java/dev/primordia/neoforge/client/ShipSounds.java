package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ship.SpeedFeel;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;

/**
 * A ship's engines as layers, not one loop (parts-and-flight.md 5b): an idle hum, a burn whose pitch and loudness follow the
 * throttle, a roar on a boost, wind in air with the glass rattling near top speed, the hull's deep hum in the Deep, and the
 * spool's rising tone with a boom at the jump. Aboard they play all round you; from outside a ship is heard where it is, higher
 * coming and lower going. On a long burn the engines fade out for those aboard, until they rest. Everything is worked out here from what the ship already sends.
 */
final class ShipSounds {
    private ShipSounds() {}

    /** Ships further than this, in blocks, are not heard. */
    private static final double RANGE = 64;

    private static final Map<Integer, List<Layer>> playing = new HashMap<>();
    private static final Map<Integer, float[]> was = new HashMap<>();

    /** How long the engines of the player's own ship have burned without a rest ({@link SpeedFeel#droned}). */
    private static int droned;

    static void tick(Minecraft mc, ShipEntity mine) {
        droned = SpeedFeel.droned(droned, mine != null && burning(mine));
        if (!PrimordiaConfig.get(PrimordiaClientConfig.SHIP_SOUND)) {
            stopAll();
            return;
        }
        playing.values().removeIf(l -> l.stream().allMatch(Layer::over));
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ShipEntity s) || s.work() != null) continue;
            boolean aboard = s == mine;
            double far = s.distanceTo(mc.player);
            onces(mc, s, far);
            if (!aboard && (far > RANGE || s.getControllingPassenger() == null)) continue;
            List<Layer> l = playing.get(s.getId());
            if (l != null && !l.isEmpty() && l.get(0).aboard != aboard) {
                l.forEach(Layer::end);
                l = null;
            }
            if (l == null || l.stream().anyMatch(Layer::over)) {
                if (l != null) l.forEach(Layer::end);
                playing.put(s.getId(), start(mc, s, aboard));
            }
        }
        was.keySet().removeIf(id -> mc.level.getEntity(id) == null);
    }

    private static void stopAll() {
        playing.values().forEach(l -> l.forEach(Layer::end));
        playing.clear();
    }

    /** Gear and the jump: once each time they happen. */
    private static void onces(Minecraft mc, ShipEntity s, double far) {
        float[] w = was.computeIfAbsent(s.getId(), k -> new float[]{s.gear(1), s.spool(), 0});
        float gear = s.gear(1), spool = s.spool();
        if (far < 40 && (w[0] <= 0.02f && gear > 0.02f || w[0] >= 0.98f && gear < 0.98f))
            mc.level.playLocalSound(s.getX(), s.getY(), s.getZ(), PrimordiaSounds.SHIP_GEAR.get(), SoundSource.BLOCKS, 0.6f, 1f, false);
        if (w[1] >= 0.9f && spool <= 0.05f && far < RANGE * 2)
            mc.level.playLocalSound(s.getX(), s.getY(), s.getZ(), PrimordiaSounds.SHIP_JUMP.get(), SoundSource.BLOCKS, 1.5f, 1f, false);
        w[0] = gear;
        w[1] = spool;
    }

    private static List<Layer> start(Minecraft mc, ShipEntity s, boolean aboard) {
        List<Layer> out = new ArrayList<>();
        DoubleSupplier speed = () -> Math.min(1.35, Math.sqrt(sq(s.going())));
        DoubleSupplier push = () -> throttle(s);
        DoubleSupplier air = () -> Deep.is(s.level()) ? 0 : 1;
        // From outside, a ship further off is quieter, and one going away lower. Aboard, a long burn fades out.
        double loud = aboard ? 1 : 2.5;
        DoubleSupplier heard = () -> aboard ? SpeedFeel.heard(droned) : loud;
        out.add(new Layer(PrimordiaSounds.SHIP_ENGINE_IDLE.get(), s, aboard, () -> heard.getAsDouble() * SpeedFeel.idle(s.getControllingPassenger() != null, push.getAsDouble()), () -> 1));
        out.add(new Layer(PrimordiaSounds.SHIP_ENGINE_THRUST.get(), s, aboard, () -> heard.getAsDouble() * SpeedFeel.thrust(push.getAsDouble()),
                () -> SpeedFeel.thrustPitch(push.getAsDouble(), speed.getAsDouble())));
        out.add(new Layer(PrimordiaSounds.SHIP_ENGINE_BOOST.get(), s, aboard, () -> s.boosting() ? loud * 0.7 : 0, () -> 0.9));
        if (aboard) {
            boolean inside = mc.options.getCameraType().isFirstPerson();
            out.add(new Layer(PrimordiaSounds.SHIP_WIND.get(), s, true, () -> SpeedFeel.windSound(speed.getAsDouble(), air.getAsDouble() > 0, inside),
                    () -> 0.75 + 0.35 * Math.min(1, speed.getAsDouble())));
            out.add(new Layer(PrimordiaSounds.SHIP_DEEP_HUM.get(), s, true, () -> air.getAsDouble() > 0 ? 0 : heard.getAsDouble() * (0.25 + 0.3 * Math.min(1, speed.getAsDouble())),
                    () -> SpeedFeel.deepPitch(speed.getAsDouble())));
            out.add(new Layer(PrimordiaSounds.SHIP_SPOOL.get(), s, true, () -> s.spool() > 0.01f ? 0.15 + 0.5 * s.spool() : 0, () -> SpeedFeel.spoolPitch(s.spool())));
        }
        for (Layer l : out) mc.getSoundManager().play(l);
        return out;
    }

    private static double sq(double[] v) {
        return v[0] * v[0] + v[1] * v[1] + v[2] * v[2];
    }

    /** How hard the engines push: the pilot's throttle on their own game, the ship's synced burn on everyone else's. */
    static double throttle(ShipEntity s) {
        if (s.getControllingPassenger() == null) return 0;
        double t = s.isControlledByLocalInstance() ? s.throttle() : s.thrust();
        return s.crippled() ? t * 0.4 : t;
    }

    /** Whether its engines do more than idle. The synced burn of a ship someone else flies is a quarter even as it hovers. */
    private static boolean burning(ShipEntity s) {
        if (s.getControllingPassenger() == null) return false;
        return s.isControlledByLocalInstance() ? Math.abs(s.throttle()) > 0.05 : s.thrust() > 0.3;
    }

    /** One layer, following its ship. */
    private static final class Layer extends AbstractTickableSoundInstance {
        final ShipEntity ship;
        final boolean aboard;
        private final DoubleSupplier loud, high;

        Layer(SoundEvent e, ShipEntity ship, boolean aboard, DoubleSupplier loud, DoubleSupplier high) {
            super(e, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.ship = ship;
            this.aboard = aboard;
            this.loud = loud;
            this.high = high;
            looping = true;
            delay = 0;
            volume = 0.0001f; // a sound at volume 0 is never started
            pitch = (float) Math.max(0.5, high.getAsDouble());
            relative = aboard;
            attenuation = aboard ? Attenuation.NONE : Attenuation.LINEAR;
            if (!aboard) {
                x = ship.getX();
                y = ship.getY();
                z = ship.getZ();
            }
        }

        boolean over() {
            return isStopped() || !Minecraft.getInstance().getSoundManager().isActive(this);
        }

        void end() {
            stop();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            var mc = Minecraft.getInstance();
            if (mc.player == null || ship.isRemoved() || (mc.player.getVehicle() == ship) != aboard || !aboard && ship.distanceTo(mc.player) > RANGE + 8) {
                stop();
                return;
            }
            double want = high.getAsDouble();
            if (!aboard) {
                x = ship.getX();
                y = ship.getY();
                z = ship.getZ();
                Vec3 off = ship.position().subtract(mc.player.position());
                double d = off.length();
                if (d > 0.5) {
                    Vec3 v = ship.position().subtract(ship.xo, ship.yo, ship.zo).subtract(mc.player.position().subtract(mc.player.xo, mc.player.yo, mc.player.zo));
                    want *= SpeedFeel.passing(v.dot(off) / d * 20);
                }
            }
            volume = Math.max(0.0001f, Mth.lerp(0.2f, volume, (float) loud.getAsDouble()));
            pitch = Mth.clamp(Mth.lerp(0.25f, pitch, (float) want), 0.5f, 2f);
        }
    }
}
