package dev.primordia.neoforge.client;

import dev.primordia.core.tidepool.MicroSwimmers.Kind;
import dev.primordia.core.tidepool.PoolSenses;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tidepool.MicroSwimmer;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * What a Spawnling hears under water: the world above dull and far off, its own pulse while something hunts it, a deep
 * note as anything much bigger comes out of the murk, and the air opening up when it breaks the surface full grown.
 * The pool's music is {@link PoolMusic}.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PoolSound {
    private PoolSound() {}

    /** Ticks before the same giant gets the deep note again, before any does, and before the surface is heard again. */
    private static final int AGAIN = 900, GAP = 160, SURFACE_GAP = 200;
    /** Ticks of coming at you before something counts as hunting you, and how long the feeling lasts at most. */
    private static final int SURE = 10, LONGEST = 30;

    private static final Map<Integer, Integer> CLOSING = new HashMap<>();
    private static final Map<Integer, Long> HEARD = new HashMap<>();
    private static long noteAt = -GAP, surfaceAt = -SURFACE_GAP, beatAt;
    private static boolean under;

    private static void clear() {
        CLOSING.clear();
        HEARD.clear();
        noteAt = -GAP;
        surfaceAt = -SURFACE_GAP;
        beatAt = 0;
        under = false;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = PoolView.spawnling(mc);
        if (p == null) {
            clear();
            return;
        }
        if (mc.isPaused()) return;
        long now = p.level().getGameTime();
        boolean wet = p.isUnderWater();
        if (under && !wet && TidePoolRules.fullSize(TidePoolRules.growthFor(TidePool.data(p).step())) && Math.abs(now - surfaceAt) >= SURFACE_GAP) {
            surfaceAt = now;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(PrimordiaSounds.TIDE_SURFACE.get(), 1f, 0.7f));
        }
        under = wet;
        if (!wet || !p.isAlive()) {
            CLOSING.clear();
            return;
        }
        double hunter = hunter(p);
        if (hunter <= PoolSenses.PULSE_RANGE && Math.abs(now - beatAt) >= PoolSenses.pulseTicks(hunter)) {
            beatAt = now;
            mc.getSoundManager().play(new SimpleSoundInstance(PrimordiaSounds.TIDE_PULSE.get().getLocation(), SoundSource.PLAYERS, PoolSenses.pulseVolume(hunter), 1f,
                    SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        }
        if (now % 5 == 0 && Math.abs(now - noteAt) >= GAP) giants(p, now);
    }

    /**
     * How far off the nearest thing hunting this Spawnling is. The client isn't told who hunts whom, so it goes by what a
     * swimmer could feel: a kind that chases one this size, coming straight at it for half a second.
     */
    private static double hunter(LocalPlayer p) {
        int step = TidePool.data(p).step(), looks = TidePool.seenStep(p);
        double nearest = Double.MAX_VALUE;
        Map<Integer, Integer> still = new HashMap<>();
        Vec3 me = p.getBoundingBox().getCenter();
        for (MicroSwimmer m : p.clientLevel.getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(PoolSenses.PULSE_RANGE))) {
            if (m.isMate() || m.kind() == Kind.LINK_SEGMENT || !m.kind().chases(step, looks)) continue;
            Vec3 to = me.subtract(m.getBoundingBox().getCenter()), going = m.position().subtract(m.xo, m.yo, m.zo);
            double d = to.length();
            boolean closing = going.length() > 0.015 && going.dot(to) > 0.8 * going.length() * d;
            int sure = Mth.clamp(CLOSING.getOrDefault(m.getId(), 0) + (closing ? 1 : -1), 0, LONGEST);
            if (sure > 0) still.put(m.getId(), sure);
            if (sure >= SURE) nearest = Math.min(nearest, d);
        }
        CLOSING.clear();
        CLOSING.putAll(still);
        return nearest;
    }

    private static double length(LivingEntity e) {
        return Math.max(e.getBbWidth(), e.getBbHeight());
    }

    private static void giants(LocalPlayer p, long now) {
        HEARD.values().removeIf(at -> Math.abs(now - at) > AGAIN);
        double range = Math.min(24, PoolView.murk()), mine = length(p);
        LivingEntity biggest = null;
        for (LivingEntity o : p.clientLevel.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range),
                o -> o != p && o.isInWater() && !o.isInvisible() && !o.isSpectator() && !(o instanceof Player q && Stages.isSpawnling(q))
                        && !(o instanceof MicroSwimmer m && m.hasGlowingTag())))
            if (length(o) >= PoolSenses.GIANT * mine && !HEARD.containsKey(o.getId()) && o.distanceTo(p) <= range
                    && (biggest == null || length(o) > length(biggest))) biggest = o;
        if (biggest == null) return;
        HEARD.put(biggest.getId(), now);
        noteAt = now;
        p.clientLevel.playLocalSound(biggest.getX(), biggest.getY(), biggest.getZ(), PrimordiaSounds.TIDE_GIANT.get(), SoundSource.NEUTRAL, 0.9f,
                PoolSenses.giantPitch(length(biggest) / mine), false);
    }

    // ---- the world above ----------------------------------------------------------------------------------------

    /** A sound made in the air reaches a Spawnling's ears under water quieter and lower. */
    @SubscribeEvent
    public static void above(PlaySoundEvent e) {
        SoundInstance s = e.getSound();
        // A loop or a sound that moves is stopped by its own object, so those stay as they are.
        if (s == null || s instanceof TickableSoundInstance || s.isLooping() || s.isRelative() || s.getAttenuation() == SoundInstance.Attenuation.NONE) return;
        if (s.getSource() == SoundSource.RECORDS || s.getSource() == SoundSource.MUSIC || s.getSource() == SoundSource.MASTER || s.getSource() == SoundSource.VOICE) return;
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) return;
        LocalPlayer p = PoolView.spawnling(mc);
        if (p == null || !p.isUnderWater()) return;
        // A splash or a swimmer at the waterline is still in the water.
        BlockPos at = BlockPos.containing(s.getX(), s.getY(), s.getZ());
        if (p.level().getFluidState(at).is(FluidTags.WATER) || p.level().getFluidState(at.below()).is(FluidTags.WATER)
                || p.level().getFluidState(at.above()).is(FluidTags.WATER)) return;
        e.setSound(new Dull(s));
    }

    /** Another sound, heard through water. */
    private record Dull(SoundInstance of) implements SoundInstance {
        @Override public ResourceLocation getLocation() { return of.getLocation(); }
        @Override public WeighedSoundEvents resolve(SoundManager sounds) { return of.resolve(sounds); }
        @Override public Sound getSound() { return of.getSound(); }
        @Override public SoundSource getSource() { return of.getSource(); }
        @Override public boolean isLooping() { return of.isLooping(); }
        @Override public boolean isRelative() { return of.isRelative(); }
        @Override public int getDelay() { return of.getDelay(); }
        @Override public float getVolume() { return of.getVolume() * 0.3f; }
        @Override public float getPitch() { return Math.max(0.5f, of.getPitch() * 0.7f); }
        @Override public double getX() { return of.getX(); }
        @Override public double getY() { return of.getY(); }
        @Override public double getZ() { return of.getZ(); }
        @Override public Attenuation getAttenuation() { return of.getAttenuation(); }
        @Override public boolean canStartSilent() { return of.canStartSilent(); }
        @Override public boolean canPlaySound() { return of.canPlaySound(); }
        @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean looping) { return of.getStream(buffers, sound, looping); }
    }
}
