package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.tribe.RitualRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeLifeRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The dusk ritual on the server ({@link RitualRules}): a chief who stands by the Totem during the dusk gathering
 * leads a feast; the members dancing round the hearth are blessed with speed until the next dusk, and that night's
 * prowlers are one fewer. After a giant's fall the meat is already there ({@link TribeGiants}): a great feast costs no food and is
 * a bigger night, with the same blessing. Once a day. Not saved: a restart forgets only today's ritual.
 */
public final class DuskRitual {
    private DuskRitual() {}

    /** Ticks the chief has stood by the Totem this gathering, by tribe. */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Integer>> STOOD = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: this gathering's progress
    /** The day each tribe last held its ritual. */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> HELD = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: once a day; a restart may allow one more that day

    public static void register() {
        WorldClock.every(20, DuskRitual::tick);
    }

    public static boolean heldToday(MinecraftServer server, UUID tribe) {
        return HELD.get().getOrDefault(tribe, Long.MIN_VALUE) == WorldClock.day(server);
    }

    static void tick(MinecraftServer server) {
        for (Tribe t : TribeSavedData.get(server).all()) {
            ServerLevel level = Tribes.levelOf(server, t);
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            if (level == null || chief == null || chief.level() != level) continue;
            if (TribeLifeRules.phase(level.getDayTime()) != TribeLifeRules.Phase.GATHER || heldToday(server, t.id())) {
                STOOD.get().remove(t.id());
                continue;
            }
            BlockPos totem = Tribes.totemPos(t);
            if (chief.distanceToSqr(totem.getX() + 0.5, totem.getY(), totem.getZ() + 0.5) > RitualRules.NEAR * RitualRules.NEAR) continue;
            int stood = STOOD.get().merge(t.id(), 20, Integer::sum);
            if (stood == 20) Notify.bar(chief, Notify.Tone.NEWS, TribeWorkData.get(server).greatFeast(t.id()) ? "tribe.dusk_ritual.great_begins" : "tribe.dusk_ritual.tribe_gathers_round_for");
            level.sendParticles(ParticleTypes.NOTE, totem.getX() + 0.5, totem.getY() + 2.5, totem.getZ() + 0.5, 2, 0.6, 0.3, 0.6, 1);
            if (stood % 60 == 0) level.playSound(null, totem, PrimordiaSounds.TRIBE_DRUM.get(), SoundSource.NEUTRAL, 1.0f, 0.9f + stood / 1000f);
            if (stood >= RitualRules.HOLD_TICKS) hold(server, level, t, chief);
        }
    }

    /** The feast and the blessing. Returns whether it was held. */
    public static boolean hold(MinecraftServer server, ServerLevel level, Tribe t, ServerPlayer chief) {
        long day = WorldClock.day(server);
        STOOD.get().remove(t.id());
        boolean great = TribeWorkData.get(server).greatFeast(t.id());
        if (!RitualRules.canHold(day, HELD.get().getOrDefault(t.id(), Long.MIN_VALUE), great ? Integer.MAX_VALUE : t.food(), t.population())) {
            if (chief != null) Notify.bar(chief, Notify.Tone.DANGER, "tribe.dusk_ritual.not_enough_food_for", RitualRules.feast(t.population()));
            HELD.get().put(t.id(), day); // once a day, fed or not
            return false;
        }
        HELD.get().put(t.id(), day);
        if (great) TribeWorkData.get(server).greatFeast(t.id(), false);
        else Tribes.takeFood(server, t.id(), RitualRules.feast(t.population()));
        int blessed = 0;
        for (var m : t.members())
            if (level.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive()) {
                c.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, RitualRules.BLESSING_TICKS, 0, false, true));
                c.celebrate();
                if (great) level.sendParticles(ParticleTypes.HEART, c.getX(), c.getY() + c.getBbHeight() + 0.3, c.getZ(), 3, 0.3, 0.2, 0.3, 0);
                blessed++;
            }
        BlockPos totem = Tribes.totemPos(t);
        level.sendParticles(ParticleTypes.FLAME, totem.getX() + 0.5, totem.getY() + 1, totem.getZ() + 0.5, 30, 1.5, 0.5, 1.5, 0.02);
        level.playSound(null, totem, PrimordiaSounds.TRIBE_HORN.get(), SoundSource.NEUTRAL, 1.2f, 1.0f);
        if (great) {
            level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, totem.getX() + 0.5, totem.getY() + 1.5, totem.getZ() + 0.5, 12, 0.6, 0.4, 0.6, 0.02);
            level.sendParticles(ParticleTypes.FLAME, totem.getX() + 0.5, totem.getY() + 2, totem.getZ() + 0.5, 90, 3, 1.2, 3, 0.05);
            level.playSound(null, totem, PrimordiaSounds.TRIBE_DRUM.get(), SoundSource.NEUTRAL, 1.6f, 0.7f);
            for (ServerPlayer p : TribeTools.side(server, t)) Notify.event(p, "tribe", "tribe.dusk_ritual.great_feast", t.name(), blessed);
        } else if (chief != null) Notify.event(chief, "tribe", "tribe.dusk_ritual.feasts_dances_food_members", t.name(), RitualRules.feast(t.population()), blessed);
        return true;
    }

    /** Cleared between game tests. */
    public static void reset() {
        STOOD.get().clear();
        HELD.get().clear();
    }
}
