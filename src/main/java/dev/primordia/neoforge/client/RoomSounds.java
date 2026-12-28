package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ship.RoomNoise;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.Zone;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.RoomView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.SplittableRandom;

/** Plays a small sound of the room you are in now and then ({@link RoomNoise}). Only the player's own game does any of it. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class RoomSounds {
    private RoomSounds() {}

    /** Ticks between looks at the room, and how far off the thing that is heard may stand, in blocks. */
    private static final int LOOK = 10, REACH = 6;

    private static ClientLevel level;
    private static Zone room = Zone.NONE;
    private static RoomNoise last;
    private static int age, next;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) {
            level = mc.level;
            room = Zone.NONE;
            last = null;
            age = 0;
            next = RoomNoise.GAP_MIN;
        }
        if (level == null || mc.player == null || mc.isPaused() || age++ % LOOK != 0 || !Interiors.is(level) || !PrimordiaConfig.get(PrimordiaClientConfig.PLACE_SOUND)) return;
        RandomSource r = level.random;
        Zone now = zone(mc.player.blockPosition());
        if (now != room && now != Zone.NONE) {
            room = now;
            next = Math.min(next, age + Mth.nextInt(r, RoomNoise.SOON_MIN, RoomNoise.SOON_MAX));
        }
        if (age < next) return;
        next = age + Mth.nextInt(r, RoomNoise.GAP_MIN, RoomNoise.GAP_MAX);
        last = RoomNoise.next(room, last, new SplittableRandom(r.nextLong()));
        if (last == null) return;
        Vec3 at = from(last, mc.player.blockPosition(), mc.player.getEyePosition(), r);
        mc.getSoundManager().play(new SimpleSoundInstance(SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, last.sound())), SoundSource.AMBIENT,
                0.5f + 0.2f * r.nextFloat(), 0.92f + 0.16f * r.nextFloat(), SoundInstance.createUnseededRandom(), at.x, at.y, at.z));
    }

    /** The room somebody stands in, by the floor under them, or none on a stair or a ladder. */
    private static Zone zone(BlockPos at) {
        int plot = Rooms.plotAt(at.getX(), at.getZ());
        if (plot == 0) return Zone.NONE;
        Rooms.Corner c = Rooms.corner(plot);
        RoomView v = new RoomView(level, c);
        for (int down = 0; down < Rooms.UP; down++) {
            Zone z = v.zone(at.getX() - c.x(), at.getY() - down - c.y(), at.getZ() - c.z());
            if (z != Zone.NONE) return z;
        }
        return Zone.NONE;
    }

    /** Where it is heard from: the nearest thing that makes it, or a place in the walls round the listener. */
    private static Vec3 from(RoomNoise noise, BlockPos feet, Vec3 ear, RandomSource r) {
        return (noise.from.isEmpty() ? java.util.Optional.<BlockPos>empty()
                : BlockPos.findClosestMatch(feet, REACH, 2, b -> level.getBlockState(b).getBlock() instanceof Interiors.PieceBlock p && noise.from.contains(p.piece())))
                .map(Vec3::atCenterOf).orElseGet(() -> {
                    double turn = r.nextDouble() * Math.PI * 2;
                    return ear.add(Math.cos(turn) * 4, r.nextDouble() * 2 - 0.5, Math.sin(turn) * 4);
                });
    }
}
