package dev.primordia.neoforge.form;

import dev.primordia.core.companion.HealerRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.EffectCure;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Set;

/** Shaken: caught healing by a boss, one can neither heal nor be healed for a while ({@link HealerRules}). */
public final class Shaken {
    private Shaken() {}

    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, Primordia.MODID);
    public static final DeferredHolder<MobEffect, MobEffect> EFFECT = EFFECTS.register("shaken", Effect::new);

    private static final class Effect extends MobEffect {
        Effect() { super(MobEffectCategory.HARMFUL, 0x8A6F7E); }

        /** Milk would be one more thing to drink in its face. */
        @Override
        public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effect) {}
    }

    public static void register(IEventBus modBus) {
        EFFECTS.register(modBus);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (LivingHealEvent e) -> { if (is(e.getEntity())) e.setCanceled(true); });
    }

    public static boolean is(Entity e) { return e instanceof LivingEntity l && l.hasEffect(EFFECT); }

    /** Whether {@code healer} is too shaken to help anyone, and tells them so. */
    public static boolean stops(LivingEntity healer) {
        if (!is(healer)) return false;
        if (healer instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NOTE, "form.shaken.cant_heal");
        return true;
    }

    /** A boss caught them healing: whatever they were eating or drinking is dropped. */
    public static void shake(LivingEntity who, LivingEntity by) {
        if (who.isUsingItem()) who.stopUsingItem();
        if (who.addEffect(new MobEffectInstance(EFFECT, HealerRules.SHAKEN_TICKS), by) && who instanceof ServerPlayer p)
            Notify.bar(p, Notify.Tone.NOTE, "form.shaken.shaken", HealerRules.SHAKEN_TICKS / 20);
    }
}
