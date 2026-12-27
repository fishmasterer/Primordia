package dev.primordia.neoforge.home;

import dev.primordia.core.home.HomeFindShapes.Look;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.core.home.HomeFinds.Kind;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.Where;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The finds on the sea floor and in the caves (rules in {@link HomeFinds}): none is guarded. Neither can be seen from
 * afar, so one not yet found gives itself away to a creature near its own height; then a shell, a crust or a crystal is
 * taken once by each player, and a painted wall read. Their ribs and skulls are dug as a bone field's are
 * ({@link HomeFindWork#dig}).
 */
final class HomeHollows {
    private HomeHollows() {}

    /** Finds each player has been told are near, so each says so once a visit. */
    private static final ServerScoped<Map<UUID, Set<String>>> told = ServerScoped.of(HashMap::new); // memory-only: said again after a restart, which does no harm

    /** Once a second for a creature within 64 blocks of one, at any height. */
    static void near(ServerPlayer p, ServerLevel level, HomeFindsWorld.Placed f, double d, int bits) {
        if (!HomeFinds.level(f.kind(), p.getY() - f.y())) return;
        if (f.kind() == Kind.CHIMNEY_RING && d <= f.kind().radius && p.isInWater() && HomeFindsWorld.stands(level, f)) warm(p);
        if (HomeFinds.has(bits, HomeFinds.FOUND_BIT)) return;
        if (d <= f.kind().radius + 2) {
            if (HomeFindsWorld.stands(level, f)) HomeFindWork.found(p, f);
            return;
        }
        if (d > HomeFinds.NOTICE || told.get().getOrDefault(p.getUUID(), Set.of()).contains(f.key())) return;
        if (!level.hasChunk(f.x() >> 4, f.z() >> 4) || !HomeFindsWorld.stands(level, f)) return;
        told.get().computeIfAbsent(p.getUUID(), k -> new HashSet<>()).add(f.key());
        Notify.bar(p, Notify.Tone.HINT, f.kind().layer == HomeFinds.Layer.SEA ? "home_finds.notice.sea" : "home_finds.notice.cave",
                Where.compass(f.x() + 0.5 - p.getX(), f.z() + 0.5 - p.getZ()));
    }

    private static void warm(ServerPlayer p) {
        if (p.getHealth() < p.getMaxHealth()) p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, HomeFinds.WARM_TICKS, 0, true, false, true));
    }

    /** Takes a shell's meat, a chimney's crust or a ripe crystal: once each for every player. */
    static void gather(ServerPlayer p, HomeFindsWorld.At a) {
        String key = a.find().key();
        int bits = HomeFindWork.bits(p, key), bit = HomeFinds.spotBit(a.work().spot());
        if (HomeFinds.has(bits, bit)) {
            Notify.bar(p, Notify.Tone.NOTE, "home_finds.dug");
            return;
        }
        HomeFindWork.mark(p, key, bit);
        Look look = a.work().look();
        Progression.giveDna(p, HomeFinds.GATHER, switch (look) {
            case SHELL -> "opened a great shell";
            case CRUST -> "broke a crust from a warm chimney";
            default -> "took a ripe crystal";
        });
        if (look == Look.SHELL) p.getFoodData().eat(HomeFinds.SHELL_FOOD, 0.5f);
        if (look == Look.CRUST) p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, HomeFinds.WARM_TICKS, 1, true, false, true));
        int had = HomeFinds.spots(bits | bit);
        String kind = look.id();
        if (had >= HomeFinds.GATHERS) Notify.bar(p, Notify.Tone.HINT, "home_finds." + kind + ".all");
        else Notify.bar(p, Notify.Tone.HINT, "home_finds." + kind + ".some", had, HomeFinds.GATHERS);
        ServerLevel level = p.serverLevel();
        level.playSound(null, a.pos(), look == Look.CRYSTAL ? SoundEvents.AMETHYST_CLUSTER_BREAK : look == Look.SHELL ? SoundEvents.TURTLE_EGG_CRACK : SoundEvents.BASALT_BREAK,
                SoundSource.BLOCKS, 1f, 0.9f);
        level.sendParticles(look == Look.CRYSTAL ? ParticleTypes.END_ROD : ParticleTypes.BUBBLE, a.pos().getX() + 0.5, a.pos().getY() + 1, a.pos().getZ() + 0.5, 16, 0.4, 0.3, 0.4, 0.02);
    }

    /** Reads a painted wall: an old tale, and DNA the first time. */
    static void read(ServerPlayer p, HomeFindsWorld.At a) {
        String key = a.find().key();
        Notify.news(p, Notify.Tone.NEWS, "home_finds.tale." + HomeFinds.tale(a.find().seed()));
        if (HomeFinds.has(HomeFindWork.bits(p, key), HomeFinds.SHARE_BIT)) return;
        HomeFindWork.mark(p, key, HomeFinds.SHARE_BIT);
        Progression.giveDna(p, HomeFinds.TALE, "read a painted wall");
        p.serverLevel().playSound(null, a.pos(), SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1f, 0.6f);
    }
}
