package dev.primordia.neoforge.client;

import dev.primordia.core.anim.Thud;
import dev.primordia.core.battle.Impact;
import dev.primordia.core.companion.MoveRules.HitKind;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.client.ground.MoteParticle;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.BlowPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;

/** What a blow on a battlefield looks and sounds like: the shove, the pause, what flies off, and the thud. */
final class BlowsClient {
    private BlowsClient() {}

    /** Chips and dust are made this near, in blocks. */
    private static final double SEEN = 32;
    /** Blows heard in one tick, those within {@link #CLOSE} blocks and charges aside. */
    private static final int HEARD = 3;
    private static final double CLOSE = 8;
    private static long heardAt;
    private static int heard;

    static void accept(BlowPayload msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(msg.to()) instanceof LivingEntity to)) return;
        LivingEntity by = level.getEntity(msg.by()) instanceof LivingEntity l ? l : null;
        Impact i = msg.impact();
        double wx = Mth.cos(msg.way()), wz = Mth.sin(msg.way());
        if (to instanceof CreatureEntity c) c.struck(wx, wz, i.shove(), i.hold());
        if (i.kind() == Impact.Kind.PUSHED) return;
        if (i.kind() == Impact.Kind.BROKEN && to instanceof CreatureEntity c) c.reels(wx, wz, 0, 0); // whatever it was about to do, it can't
        if (by instanceof CreatureEntity c && i.kind() != Impact.Kind.SHOT) {
            // Whoever ran onto spikes is the one thrown: the one who held them only holds still.
            if (i.kind() == Impact.Kind.GUARDED) c.reels(-wx, -wz, i.shove(), i.hold());
            else c.struck(0, 0, 0, i.hold());
        }
        if (i.kind() == Impact.Kind.MISSED) {
            if (by != null && Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(by.position()) < CLOSE) play(level, by, PrimordiaSounds.HIT_SWIPE.get(), 0.4f, 0.8f);
            return;
        }
        double away = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(to.position());
        if (away < SEEN) flies(level, to, by, i, wx, wz, away > SEEN / 2);
        sounds(level, to, by, msg, away);
    }

    /** @param far whether to make half as many: only so many of our particles are alive at once */
    private static void flies(ClientLevel level, LivingEntity to, LivingEntity by, Impact i, double wx, double wz, boolean far) {
        RandomSource r = level.random;
        double half = to.getBbWidth() * 0.5, y = to.getY(0.6);
        if (i.kind() == Impact.Kind.GUARDED) {
            double x = by == null ? to.getX() - wx * half : (to.getX() + by.getX()) / 2, z = by == null ? to.getZ() - wz * half : (to.getZ() + by.getZ()) / 2;
            for (int n = 0; n < 4; n++) level.addParticle(ParticleTypes.ELECTRIC_SPARK, x, y, z, r.nextGaussian() * 0.12, 0.05 + r.nextDouble() * 0.12, r.nextGaussian() * 0.12);
            return;
        }
        MoteParticle.chips(to, to.getX() - wx * half, y, to.getZ() - wz * half, wx, wz, (i.kind() == Impact.Kind.SHOT ? 2 : i.heavy() ? 6 : 4) / (far ? 2 : 1));
        if (!i.heavy()) return;
        boolean charge = i.kind() == Impact.Kind.CHARGED || i.kind() == Impact.Kind.STOPPED;
        for (int n = (charge ? 14 : 4) / (far ? 2 : 1); n > 0; n--) {
            double a = r.nextDouble() * Math.PI * 2, out = half + 0.2;
            level.addParticle(Motes.CHARGE.type(), to.getX() + Math.cos(a) * out, to.getY() + 0.1, to.getZ() + Math.sin(a) * out,
                    Math.cos(a) * 0.08 + wx * 0.05, 0.03 + r.nextDouble() * (charge ? 0.06 : 0.02), Math.sin(a) * 0.08 + wz * 0.05);
        }
    }

    private static void sounds(ClientLevel level, LivingEntity to, LivingEntity by, BlowPayload msg, double away) {
        Impact i = msg.impact();
        boolean charge = i.kind() == Impact.Kind.CHARGED || i.kind() == Impact.Kind.STOPPED;
        if (level.getGameTime() != heardAt) {
            heardAt = level.getGameTime();
            heard = 0;
        }
        if (!charge && away > CLOSE && ++heard > HEARD) return;
        // Deeper for bigger bodies.
        float size = by == null ? to.getBbWidth() : Math.max(by.getBbWidth(), to.getBbWidth()), pitch = Mth.clamp(1.25f - 0.22f * size, 0.65f, 1.2f);
        if (charge) {
            play(level, to, PrimordiaSounds.CHARGE_HIT.get(), 3, pitch);
            if (i.kind() == Impact.Kind.STOPPED) play(level, to, PrimordiaSounds.BRACE.get(), 1.5f, pitch);
            return;
        }
        if (i.kind() == Impact.Kind.GUARDED) {
            play(level, to, PrimordiaSounds.PARRY.get(), i.heavy() ? 0.9f : 0.7f, pitch);
            return;
        }
        if (msg.on() == HitKind.GUARDED) { // off a shell or plates, whatever struck
            play(level, to, PrimordiaSounds.HIT_GUARDED.get(), 0.8f, pitch);
            return;
        }
        Thud thud = i.kind() == Impact.Kind.SHOT ? Thud.GORE : by instanceof CreatureEntity c ? c.thud() : Thud.BLUNT;
        play(level, to, switch (thud) {
            case BITE -> PrimordiaSounds.BITE_FANGS.get();
            case CRUNCH -> PrimordiaSounds.CRUNCH.get();
            case GORE -> PrimordiaSounds.BITE_GORE.get();
            case RAKE -> PrimordiaSounds.HIT_SWIPE.get();
            case SLAM -> PrimordiaSounds.TAIL_SLAM.get();
            case BLUNT -> i.heavy() ? PrimordiaSounds.HIT_HEAVY.get() : PrimordiaSounds.HIT_SOFT.get();
            case STOMP -> PrimordiaSounds.STOMP.get();
        }, i.heavy() ? 1 : 0.7f, pitch);
        if (i.kind() == Impact.Kind.BROKEN) play(level, to, PrimordiaSounds.STAGGER.get(), 0.7f, pitch);
        if (msg.on() == HitKind.OPEN) play(level, to, PrimordiaSounds.BONE_CRACK.get(), 0.8f, pitch);
        else if (i.heavy() && thud != Thud.BLUNT) play(level, to, PrimordiaSounds.HIT_HEAVY.get(), 0.6f, pitch);
    }

    private static void play(ClientLevel level, LivingEntity at, SoundEvent sound, float volume, float pitch) {
        level.playLocalSound(at.getX(), at.getY(0.5), at.getZ(), sound, SoundSource.HOSTILE, volume, pitch * (0.94f + 0.12f * level.random.nextFloat()), false);
    }
}
