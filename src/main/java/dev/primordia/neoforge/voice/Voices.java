package dev.primordia.neoforge.voice;

import dev.primordia.core.voice.Voice;
import dev.primordia.core.voice.Voice.Layer;
import dev.primordia.core.voice.Voice.Utterance;
import dev.primordia.core.social.Display;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * Plays a creature's {@link Voice} in the world: looks up the vanilla sounds, plays the first layer now and the
 * later layers a few ticks on, following the creature if it moves.
 */
public final class Voices {
    private Voices() {}

    private record Pending(LivingEntity source, Layer layer, long at) {}

    private static final dev.primordia.neoforge.util.ServerScoped<List<Pending>> pending = dev.primordia.neoforge.util.ServerScoped.of(() -> new ArrayList<>()); // memory-only: sounds queued for the next ticks

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer().overworld().getGameTime()));
        NeoForge.EVENT_BUS.addListener(Voices::onSoundAtEntity);
        NeoForge.EVENT_BUS.addListener(Voices::onSoundAtPosition);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post e) -> {
            if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p && creature(p) && e.getNewDamage() > 0 && p.isAlive())
                say(p, Utterance.HURT);
        });
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) -> {
            if (!e.isCanceled() && e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p && creature(p)) say(p, Utterance.DEATH);
        });
    }

    // ---- a player's creature body: its own hurt and death sounds, and footsteps from its feet ------------

    /** The human hurt and death sounds a creature body replaces with its own voice. */
    private static final java.util.Set<String> HUMAN_VOICE = java.util.Set.of("entity.player.hurt", "entity.player.death",
            "entity.player.hurt_drown", "entity.player.hurt_on_fire", "entity.player.hurt_freeze", "entity.player.hurt_sweet_berry_bush");

    private static boolean creature(Player p) {
        return Forms.isEvolved(p) && Forms.genome(p).isPresent();
    }

    /** The local player's own sounds, on their client. */
    private static void onSoundAtEntity(net.neoforged.neoforge.event.PlayLevelSoundEvent.AtEntity e) {
        if (e.getEntity() instanceof Player p) adjust(e, p);
    }

    /** Sounds a player makes, as the server sends them to everyone else (they carry a position, not the player). */
    private static void onSoundAtPosition(net.neoforged.neoforge.event.PlayLevelSoundEvent.AtPosition e) {
        if (e.getSource() != SoundSource.PLAYERS) return;
        var pos = e.getPosition();
        for (Player p : e.getLevel().players()) {
            if (p.distanceToSqr(pos) < 1e-6) { adjust(e, p); return; }
        }
    }

    private static void adjust(net.neoforged.neoforge.event.PlayLevelSoundEvent e, Player p) {
        if (e.getSound() == null || !creature(p)) return;
        String path = e.getSound().value().getLocation().getPath();
        if (HUMAN_VOICE.contains(path)) { e.setCanceled(true); return; } // the server plays the creature's own (see register)
        if (path.endsWith(".step")) {
            Voice.Footfall f = footfall(p);
            e.setNewPitch(e.getNewPitch() * f.pitch());
            e.setNewVolume(e.getNewVolume() * f.volume());
        }
    }

    /** How this body's feet change its steps. */
    public static Voice.Footfall footfall(LivingEntity e) {
        var genome = e instanceof Player p ? Forms.genome(p) : e instanceof CreatureEntity c ? c.genome() : Optional.<dev.primordia.core.genome.Genome>empty();
        return genome.map(g -> Voice.footfall(g, PartDataLoader.INSTANCE, e.getScale())).orElse(Voice.Footfall.PLAIN);
    }

    /** A creature's footstep on a block: the block's own step sound, shaped by its feet; many legs skitter. */
    public static void footstep(LivingEntity e, SoundEvent step, float volume, float pitch) {
        Voice.Footfall f = footfall(e);
        String id = BuiltInRegistries.SOUND_EVENT.getKey(step).toString();
        List<Layer> layers = new ArrayList<>();
        layers.add(new Layer(id, volume * f.volume(), Math.max(0.5f, Math.min(2f, pitch * f.pitch())), 0));
        if (f.skitter()) layers.add(new Layer(id, volume * f.volume() * 0.5f, Math.max(0.5f, Math.min(2f, pitch * f.pitch() * 1.2f)), 2));
        play(e, layers);
    }

    /** The voice of a player's creature body or a creature, at its current size. */
    public static Voice.Profile profile(LivingEntity e) {
        var genome = e instanceof Player p ? Forms.genome(p) : e instanceof CreatureEntity c ? c.genome() : Optional.<dev.primordia.core.genome.Genome>empty();
        boolean sea = e instanceof Player p ? dev.primordia.neoforge.tidepool.TidePool.isSpawnling(p)
                : e instanceof dev.primordia.neoforge.tidepool.MicroSwimmer;
        if (sea && genome.isPresent()) return Voice.sea(genome.get(), PartDataLoader.INSTANCE, e.getBbHeight());
        return genome.map(g -> Voice.of(g, PartDataLoader.INSTANCE, e.getScale())).orElseGet(() -> Voice.plain(e.getScale()));
    }

    /** Idle calls made lately, so a herd takes turns instead of all calling at once (see {@link dev.primordia.core.voice.Crowd}). */
    private static final dev.primordia.neoforge.util.ServerScoped<dev.primordia.core.voice.Crowd> crowd =
            dev.primordia.neoforge.util.ServerScoped.of(dev.primordia.core.voice.Crowd::new); // memory-only: a few seconds of calls

    /**
     * Idle chatter on the creature's own timer: skipped while enough others nearby just called. Calls with a reason
     * (a tribe's talk, a celebration, pain) use {@link #say} and always play.
     */
    public static void chatter(LivingEntity e) {
        if (crowd.get().allow(e.level().dimension().location().toString(), e.getX(), e.getY(), e.getZ(), e.level().getGameTime()))
            say(e, e instanceof CreatureEntity c && !c.isTame() && c.getTarget() == null ? dev.primordia.core.voice.ApexVoice.alone(profile(e), rng(e)) : Utterance.IDLE);
    }

    public static void say(LivingEntity e, Utterance u) {
        play(e, Voice.speak(profile(e), u, rng(e)));
    }

    /** An apex's own sound for a blow any creature might strike. @return whether it has one */
    public static boolean blow(CreatureEntity c, dev.primordia.core.companion.MoveRules.Kind k) {
        String apex = profile(c).apex(), id = apex == null ? null : dev.primordia.core.voice.ApexVoice.blow(apex, k);
        if (id == null) return false;
        c.playSound(sound(id), k == dev.primordia.core.companion.MoveRules.Kind.STOMP ? 1 : 2, 0.95f + 0.1f * c.getRandom().nextFloat());
        return true;
    }

    /** A wild creature performing the display (or asking for the food) it wants. */
    public static void ask(LivingEntity e, Optional<Display> wish) {
        play(e, Voice.ask(profile(e), wish, rng(e)));
    }

    private static final float ALPHA_PITCH = 0.78f;

    private static RandomGenerator rng(LivingEntity e) {
        return new java.util.SplittableRandom(e.getRandom().nextLong());
    }

    private static void play(LivingEntity e, List<Layer> layers) {
        if (!(e.level() instanceof ServerLevel level) || e.isSilent()) return;
        long now = level.getServer().overworld().getGameTime();
        for (Layer l : layers) {
            if (e instanceof CreatureEntity c && c.isAlpha()) l = new Layer(l.sound(), l.volume() * 1.15f, Math.max(0.5f, l.pitch() * ALPHA_PITCH), l.delay()); // deeper than its herd
            if (l.delay() <= 0) emit(e, l);
            else {
                Pending later = new Pending(e, l, now + l.delay());
                synchronized (pending.get()) { pending.get().add(later); }
            }
        }
    }

    private static void tick(long now) {
        List<Pending> due = new ArrayList<>();
        synchronized (pending.get()) {
            for (Iterator<Pending> it = pending.get().iterator(); it.hasNext(); ) {
                Pending p = it.next();
                if (p.at() <= now) { due.add(p); it.remove(); }
            }
        }
        for (Pending p : due) if (!p.source().isRemoved()) emit(p.source(), p.layer());
    }

    private static void emit(LivingEntity e, Layer l) {
        SoundEvent sound = sound(l.sound());
        if (sound == null || !(e.level() instanceof ServerLevel level)) return;
        SoundSource source = e instanceof Player ? SoundSource.PLAYERS : e.getSoundSource();
        level.playSound(null, e.getX(), e.getY(), e.getZ(), sound, source, l.volume(), l.pitch());
    }

    /**
     * The sound for a voice id. A vanilla id the voice code uses plays through Primordia's own event for it
     * ({@code primordia:voice.<path>}: same files, a creature subtitle); anything else is looked up as it is.
     * Null if this game has no such sound.
     */
    public static SoundEvent sound(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return null;
        if (rl.getNamespace().equals("minecraft")) {
            SoundEvent own = BuiltInRegistries.SOUND_EVENT.get(ResourceLocation.fromNamespaceAndPath(
                    dev.primordia.neoforge.Primordia.MODID, dev.primordia.neoforge.sound.PrimordiaSounds.voicePath(id)));
            if (own != null) return own;
        }
        return BuiltInRegistries.SOUND_EVENT.get(rl);
    }

    /** Cleared between game tests. */
    public static void reset() {
        synchronized (pending.get()) { pending.get().clear(); }
    }
}
