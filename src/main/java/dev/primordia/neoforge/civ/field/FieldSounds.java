package dev.primordia.neoforge.civ.field;

import dev.primordia.core.voice.Voice.Utterance;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * What a battle sounds like from the server's side (docs/battlefields.md, "What you hear"): horns, captains who answer, roars and cheers. A crowd is one
 * sound for all of them and a few real voices of its own species over it, each at a moment of its own.
 */
final class FieldSounds {
    /** Blocks a captain and a crowd are heard over: as far as their sounds carry (tools/sounds/events.py). */
    private static final double CALLS = 64, CROWDS = 96;
    /** How far off a sound that has to be heard across the whole field is put, in blocks. */
    private static final double FAR = 28;

    private record Later(int at, Runnable what) {}

    private final FieldLevel level;
    private final RandomSource luck = RandomSource.create();
    private final List<Later> later = new ArrayList<>();
    private int now;

    FieldSounds(FieldLevel level) {
        this.level = level;
    }

    void tick() {
        now++;
        List<Later> due = later.stream().filter(l -> l.at <= now).toList();
        later.removeAll(due);
        due.forEach(l -> l.what.run());
    }

    void in(int ticks, Runnable what) {
        later.add(new Later(now + ticks, what));
    }

    /** No two of anything quite alike. */
    private float shift(double pitch) {
        return (float) (pitch * (0.95 + 0.1 * luck.nextDouble()));
    }

    private void send(ServerPlayer p, Holder<SoundEvent> sound, double x, double y, double z, double volume, double pitch) {
        p.connection.send(new ClientboundSoundPacket(sound, SoundSource.NEUTRAL, x, y, z, (float) volume, shift(pitch), luck.nextLong()));
    }

    private void near(Holder<SoundEvent> sound, Vec3 at, double range, double volume, double pitch) {
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(at) < range * range) send(p, sound, at.x, at.y, at.z, volume, pitch);
    }

    /** One player hears it from the side where it is, however far off that is. */
    private void toward(ServerPlayer p, Holder<SoundEvent> sound, Vec3 at, double most, double volume, double pitch) {
        Vec3 way = at.subtract(p.getEyePosition());
        Vec3 from = way.length() <= most ? at : p.getEyePosition().add(way.normalize().scale(most));
        send(p, sound, from.x, from.y, from.z, volume, pitch);
    }

    // ---- horns ----------------------------------------------------------------------------------------------------

    /** A player's own horn, and the enemy's that answers it a moment later. */
    void horns(ServerPlayer p, Vec3 theirs) {
        send(p, PrimordiaSounds.BATTLE_HORN_OURS, p.getX(), p.getEyeY(), p.getZ(), 1, 1);
        in(30 + luck.nextInt(12), () -> {
            if (p.level() == level) toward(p, PrimordiaSounds.BATTLE_HORN_THEIRS, theirs, FAR, 1, 1);
        });
    }

    /** An army has broken. */
    void broken(Vec3 where) {
        for (ServerPlayer p : level.players()) toward(p, PrimordiaSounds.BATTLE_HORN_BROKEN, where, FAR, 1, 1);
    }

    // ---- voices ---------------------------------------------------------------------------------------------------

    enum Call { GO, HOLD, BACK }

    /** Captains answer an order, one after the other. Far ones are heard all the same: this is how a player knows it was taken. */
    void answer(ServerPlayer p, Call call, List<Vec3> captains) {
        var sound = switch (call) {
            case GO -> PrimordiaSounds.BATTLE_CALL_GO;
            case HOLD -> PrimordiaSounds.BATTLE_CALL_HOLD;
            case BACK -> PrimordiaSounds.BATTLE_CALL_BACK;
        };
        int at = 2;
        double pitch = 0.92 + 0.16 * luck.nextDouble();
        for (Vec3 c : captains) {
            double own = pitch, loud = at == 2 ? 0.8 : 0.5;
            in(at, () -> {
                if (p.level() == level) toward(p, sound, c, CALLS / 3, loud, own);
            });
            at += 6 + luck.nextInt(6);
            pitch *= luck.nextBoolean() ? 1.122 : 0.891; // a step up or down, as another horn would be
        }
    }

    /** @param wide how wide a body is: the larger, the deeper their voices together */
    private static double deep(double wide) {
        return Math.clamp(1.2 - 0.17 * wide, 0.78, 1.1);
    }

    /** A group sent at the enemy. */
    void roar(Vec3 at, int count, double wide, List<CreatureEntity> some) {
        near(PrimordiaSounds.BATTLE_ROAR, at, CROWDS, 0.45 + 0.55 * Math.min(1, count / 16.0), deep(wide));
        for (CreatureEntity c : some) in(4 + luck.nextInt(34), () -> say(c, Utterance.ROAR));
    }

    /** The side that has won. @param crowd whether all of them join in, and not only those named */
    void cheer(Vec3 at, int count, double wide, List<CreatureEntity> some, boolean crowd) {
        if (crowd) near(PrimordiaSounds.BATTLE_CHEER, at, CROWDS, 0.45 + 0.55 * Math.min(1, count / 20.0), deep(wide) + 0.05);
        Utterance[] says = {Utterance.HAPPY, Utterance.CALL, Utterance.HAPPY, Utterance.ROAR};
        for (CreatureEntity c : some) in(1 + luck.nextInt(30), () -> {
            if (c.isRemoved() || !c.isAlive()) return;
            c.celebrate();
            say(c, says[luck.nextInt(says.length)]);
        });
    }

    private static void say(CreatureEntity c, Utterance u) {
        if (!c.isRemoved() && c.isAlive()) Voices.say(c, u);
    }
}
