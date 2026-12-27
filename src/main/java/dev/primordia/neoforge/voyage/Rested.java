package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.fight.BoardRules;
import dev.primordia.core.voyage.ship.Comfort;
import dev.primordia.core.voyage.ship.Comfort.Kind;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Rested: after sleeping or eating aboard a furnished ship one heals faster and gets hungry more slowly for a while ({@link Comfort}). */
public final class Rested {
    private Rested() {}

    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, Primordia.MODID);
    public static final DeferredHolder<MobEffect, MobEffect> EFFECT = EFFECTS.register("rested", Effect::new);

    private static final class Effect extends MobEffect {
        Effect() { super(MobEffectCategory.BENEFICIAL, 0xF0C766); }
    }

    private static final Map<Kind, TagKey<Block>> TAGS = Arrays.stream(Kind.values())
            .collect(Collectors.toUnmodifiableMap(k -> k, k -> TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "comfort/" + k.id))));

    /** How often hunger is looked at, in ticks. */
    private static final int EVERY = 10;
    /** How exhausted each rested player was when last looked at. */
    private static final ServerScoped<Map<UUID, Float>> tired = ServerScoped.of(HashMap::new); // memory-only: after a restart hunger is counted from there

    public static void register(IEventBus modBus) {
        EFFECTS.register(modBus);
        NeoForge.EVENT_BUS.addListener((LivingHealEvent e) -> e.setAmount((float) (e.getAmount() * Comfort.heals(level(e.getEntity())))));
        NeoForge.EVENT_BUS.addListener((PlayerWakeUpEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.isSleepingLongEnough()) rest(p);
        });
        NeoForge.EVENT_BUS.addListener((LivingEntityUseItemEvent.Finish e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getItem().getFoodProperties(p) != null) rest(p);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) tired.get().remove(p.getUUID());
        });
        WorldClock.everyPlayer(EVERY, Rested::hunger);
    }

    /** How well rested somebody is, 0 to 3. */
    public static int level(LivingEntity who) {
        MobEffectInstance on = who.getEffect(EFFECT);
        return on == null ? 0 : Math.min(3, on.getAmplifier() + 1);
    }

    /** Takes back a share of what made a rested player hungry since they were last looked at. */
    static void hunger(ServerPlayer p) {
        int level = level(p);
        if (level == 0) {
            tired.get().remove(p.getUUID());
            return;
        }
        float now = p.getFoodData().getExhaustionLevel(), was = tired.get().getOrDefault(p.getUUID(), now);
        // Where it is less, some of it was just turned into hunger, and it is counted from there.
        if (now > was) p.getFoodData().setExhaustion(now = was + (now - was) * (float) Comfort.hungers(level));
        tired.get().put(p.getUUID(), now);
    }

    /** The kinds of furniture players have put in a ship's rooms. */
    static Set<Kind> kinds(ServerLevel level, int plot) {
        Set<Kind> out = EnumSet.noneOf(Kind.class);
        for (Rooms.Spot at : Interiors.free(level.getServer(), plot)) {
            BlockState s = level.getBlockState(Interiors.place(plot, at));
            if (!s.isAir()) for (Kind k : Kind.values()) if (s.is(TAGS.get(k))) out.add(k);
        }
        if (!level.getEntitiesOfClass(HangingEntity.class, Interiors.bounds(plot)).isEmpty()) out.add(Kind.PICTURE);
        return out;
    }

    private static int plot(ServerPlayer p) {
        int plot = Interiors.is(p.level()) ? Interiors.plotOf(p) : 0;
        return BoardRules.hostilePlot(plot) ? 0 : plot;
    }

    /** Somebody slept or ate. Aboard a furnished ship they are rested. */
    static void rest(ServerPlayer p) {
        int plot = plot(p), was = level(p), level = plot == 0 ? 0 : Comfort.level(kinds(p.serverLevel(), plot).size());
        if (level == 0) return;
        p.addEffect(new MobEffectInstance(EFFECT, Comfort.TICKS, level - 1, false, false, true));
        if (level > was) Notify.bar(p, Notify.Tone.NEWS, "voyage.rested");
    }

    /** Someone looks at a bunk: how comfortable the ship is, and what would make it more so. */
    static void tell(ServerPlayer p) {
        int plot = plot(p);
        if (plot == 0) return;
        Set<Kind> has = kinds(p.serverLevel(), plot);
        int all = Kind.values().length, level = Comfort.level(has.size());
        List<Kind> next = Comfort.missing(has, 1);
        Component more = next.isEmpty() ? Component.empty() : Component.translatable("primordia.ui.voyage.comfort." + next.getFirst().id);
        if (level == 0) Notify.bar(p, Notify.Tone.NOTE, "voyage.comfort.none", has.size(), Comfort.least(), more);
        else if (level < 3) Notify.bar(p, Notify.Tone.NOTE, "voyage.comfort.some", has.size(), all, more);
        else Notify.bar(p, Notify.Tone.NOTE, "voyage.comfort.best", has.size(), all);
    }

    public static Set<Kind> forTestsKinds(ServerPlayer p) {
        return kinds(p.serverLevel(), plot(p));
    }

    public static void forTestsRest(ServerPlayer p) {
        rest(p);
    }

    public static void forTestsHunger(ServerPlayer p) {
        hunger(p);
    }
}
