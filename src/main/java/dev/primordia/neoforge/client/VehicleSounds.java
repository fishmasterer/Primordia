package dev.primordia.neoforge.client;

import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * The sound of a vehicle under way: carts rumble and knock, boats swish through the water. One looping sound per
 * vehicle near the player, louder and higher the faster it goes, silent when it stands still. Like vanilla's
 * minecart sound, it follows the vehicle and stops when the vehicle goes.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class VehicleSounds {
    private VehicleSounds() {}

    /** How close a vehicle must be to get a sound, in blocks. */
    static final double RANGE = 40;
    private static final Map<Integer, Loop> PLAYING = new HashMap<>();

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) { PLAYING.clear(); return; }
        if (mc.level.getGameTime() % 10 != 0) return;
        PLAYING.values().removeIf(Loop::isStopped);
        for (VehicleEntity v : mc.level.getEntitiesOfClass(VehicleEntity.class, mc.player.getBoundingBox().inflate(RANGE))) {
            if (PLAYING.containsKey(v.getId())) continue;
            Loop loop = new Loop(v);
            PLAYING.put(v.getId(), loop);
            mc.getSoundManager().play(loop);
        }
    }

    static final class Loop extends AbstractTickableSoundInstance {
        private final VehicleEntity vehicle;
        private float level;

        Loop(VehicleEntity v) {
            super(v.flies() != null ? PrimordiaSounds.SHIP_WIND.get() : v.design().chassis().domain == VehiclePart.Domain.SEA ? PrimordiaSounds.VEHICLE_SAIL.get() : v.railCar() ? PrimordiaSounds.VEHICLE_RAIL.get() : PrimordiaSounds.VEHICLE_ROLL.get(),
                    SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
            this.vehicle = v;
            this.looping = true;
            this.delay = 0;
            this.volume = 0.0001f; // a sound at volume 0 is never started
            this.attenuation = Attenuation.LINEAR;
            this.x = v.getX();
            this.y = v.getY();
            this.z = v.getZ();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            if (vehicle.isRemoved()) { stop(); return; }
            x = vehicle.getX();
            y = vehicle.getY();
            z = vehicle.getZ();
            double dx = vehicle.getX() - vehicle.xo, dz = vehicle.getZ() - vehicle.zo;
            float speed = (float) Math.sqrt(dx * dx + dz * dz) * 20; // blocks a second
            float target = Mth.clamp(speed / 6f, 0f, 1f);
            level += (target - level) * 0.15f;
            boolean afloat = vehicle.isInWater() || vehicle.design().chassis().domain == VehiclePart.Domain.SEA;
            boolean grounded = vehicle.onGround() || afloat || vehicle.flies() != null || vehicle.railed();
            volume = grounded && level > 0.02f ? 0.15f + level * 0.75f : 0.0001f;
            pitch = 0.75f + level * 0.5f;
        }
    }
}
