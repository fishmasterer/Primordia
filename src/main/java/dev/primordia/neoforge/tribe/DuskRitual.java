package dev.primordia.neoforge.tribe;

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
 * prowlers are one fewer. Once a day. Not saved: a restart forgets only today's ritual.
 */
public final class DuskRitual {
    private DuskRitual() {}

    /** Ticks the chief has stood by the Totem this gathering, by tribe. */
    static final Map<UUID, Integer> STOOD = new HashMap<>();
    /** The day each tribe last held its ritual. */
    static final Map<UUID, Long> HELD = new HashMap<>();

    public static void register() {
        WorldClock.every(20, DuskRitual::tick);
    }

    public static boolean heldToday(MinecraftServer server, UUID tribe) {
        return HELD.getOrDefault(tribe, Long.MIN_VALUE) == WorldClock.day(server);
    }

    static void tick(MinecraftServer server) {
        for (Tribe t : TribeSavedData.get(server).all()) {
            ServerLevel level = Tribes.levelOf(server, t);
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            if (level == null || chief == null || chief.level() != level) continue;
            if (TribeLifeRules.phase(level.getDayTime()) != TribeLifeRules.Phase.GATHER || heldToday(server, t.id())) {
                STOOD.remove(t.id());
                continue;
            }
            BlockPos totem = Tribes.totemPos(t);
            if (chief.distanceToSqr(totem.getX() + 0.5, totem.getY(), totem.getZ() + 0.5) > RitualRules.NEAR * RitualRules.NEAR) continue;
            int stood = STOOD.merge(t.id(), 20, Integer::sum);
            if (stood == 20) chief.displayClientMessage(Component.literal("The tribe gathers round you for the dusk ritual...")
                    .withStyle(ChatFormatting.GOLD), true);
            level.sendParticles(ParticleTypes.NOTE, totem.getX() + 0.5, totem.getY() + 2.5, totem.getZ() + 0.5, 2, 0.6, 0.3, 0.6, 1);
            if (stood % 60 == 0) level.playSound(null, totem, PrimordiaSounds.TRIBE_DRUM.get(), SoundSource.NEUTRAL, 1.0f, 0.9f + stood / 1000f);
            if (stood >= RitualRules.HOLD_TICKS) hold(server, level, t, chief);
        }
    }

    /** The feast and the blessing. Returns whether it was held. */
    public static boolean hold(MinecraftServer server, ServerLevel level, Tribe t, ServerPlayer chief) {
        long day = WorldClock.day(server);
        STOOD.remove(t.id());
        if (!RitualRules.canHold(day, HELD.getOrDefault(t.id(), Long.MIN_VALUE), t.food(), t.population())) {
            if (chief != null) chief.displayClientMessage(Component.literal("Not enough food for a feast: the ritual needs "
                    + RitualRules.feast(t.population()) + " food").withStyle(ChatFormatting.RED), true);
            HELD.put(t.id(), day); // once a day, fed or not
            return false;
        }
        HELD.put(t.id(), day);
        Tribes.takeFood(server, t.id(), RitualRules.feast(t.population()));
        int blessed = 0;
        for (var m : t.members())
            if (level.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive()) {
                c.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, RitualRules.BLESSING_TICKS, 0, false, true));
                c.celebrate();
                blessed++;
            }
        BlockPos totem = Tribes.totemPos(t);
        level.sendParticles(ParticleTypes.FLAME, totem.getX() + 0.5, totem.getY() + 1, totem.getZ() + 0.5, 30, 1.5, 0.5, 1.5, 0.02);
        level.playSound(null, totem, PrimordiaSounds.TRIBE_HORN.get(), SoundSource.NEUTRAL, 1.2f, 1.0f);
        if (chief != null) chief.sendSystemMessage(Component.literal("The " + t.name() + " feasts and dances (" + RitualRules.feast(t.population())
                + " food). " + blessed + " members are quick until tomorrow's dusk, and the ritual keeps a prowler off tonight.")
                .withStyle(ChatFormatting.GOLD));
        return true;
    }

    /** Cleared between game tests. */
    public static void reset() {
        STOOD.clear();
        HELD.clear();
    }
}
