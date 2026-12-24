package dev.primordia.neoforge.nest;

import dev.primordia.core.companion.Order;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.nest.NestWork;
import dev.primordia.core.remains.Moulting;
import dev.primordia.core.remains.RemainsRules;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Optional;
import java.util.SplittableRandom;

/**
 * Moulting in the world (Palworld audit, idea 3; the rules are {@link Moulting}): brush your pack creature or resident
 * for one item a day, and a Thriving Nest's residents moult into its store at dawn. A day here is the Nest's day, dawn
 * to dawn ({@link NestWork#mealDay}), so the two ways share one count.
 */
public final class Moults {
    private Moults() {}

    /** The in-game day, dawn to dawn. */
    public static long today(ServerLevel level) {
        return NestWork.mealDay(level.getDayTime());
    }

    /** Brushing your own creature: one item from its body if it hasn't moulted today, at the brush's armadillo wear. */
    static void brush(CreatureEntity c, ServerPlayer p, ItemStack brush, InteractionHand hand) {
        ServerLevel level = p.serverLevel();
        long today = today(level);
        if (!ready(c, today)) {
            Notify.bar(p, Notify.Tone.NOTE, "nest.moults.done_today", c.getName().getString());
            return;
        }
        Optional<ItemStack> shed = shed(c.genome().orElseThrow(), new SplittableRandom(c.getRandom().nextLong()));
        if (shed.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "nest.moults.nothing", c.getName().getString());
            return;
        }
        c.setMoultedOn(today);
        c.spawnAtLocation(shed.get(), c.getBbHeight() * 0.5f);
        level.playSound(null, c.blockPosition(), SoundEvents.ARMADILLO_BRUSH, SoundSource.NEUTRAL, 1.0f, 1.0f);
        brush.hurtAndBreak(Moulting.BRUSH_WEAR, p, LivingEntity.getSlotForHand(hand));
    }

    /**
     * Whether it may moult today: not by a brush today, and, for a resident, not into its Nest's store at this dawn.
     */
    public static boolean ready(CreatureEntity c, long today) {
        if (!Moulting.ready(today, c.moultedOn())) return false;
        if (c.order() == Order.NEST && c.keptAt() != null && !dev.primordia.neoforge.tribe.Pens.penned(c) && c.level() instanceof ServerLevel level) {
            NestYard yard = NestLedger.yard(level.getServer(), GlobalPos.of(level.dimension(), c.keptAt()));
            if (yard.mealDay == today && yard.moulted.contains(c.getUUID())) return false;
        }
        return true;
    }

    /** The item a body sheds now, as a stack. */
    public static Optional<ItemStack> shed(Genome body, SplittableRandom rng) {
        return Moulting.shed(body, PartDataLoader.INSTANCE, rng).map(Moults::stack).filter(s -> !s.isEmpty());
    }

    static ItemStack stack(RemainsRules.Drop d) {
        ResourceLocation key = ResourceLocation.tryParse(d.item());
        if (key == null || !BuiltInRegistries.ITEM.containsKey(key)) return ItemStack.EMPTY;
        var item = BuiltInRegistries.ITEM.get(key);
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, d.count());
    }

    /**
     * Dawn at a Thriving Nest: each resident with a body moults one item into the store (the caller puts it away). A
     * resident whose creature is loaded and was already brushed today is skipped. Resets who moulted at the last dawn.
     */
    public static void dawn(ServerLevel level, NestYard yard, java.util.List<Resident> living, long day, boolean thriving,
                     java.util.function.BiConsumer<String, Integer> putAway) {
        yard.moulted.clear();
        if (!thriving) return;
        SplittableRandom rng = new SplittableRandom(level.getRandom().nextLong());
        for (Resident r : living) {
            if (r.body().isEmpty()) continue;
            CreatureEntity loaded = level.getEntity(r.id()) instanceof CreatureEntity c ? c : null;
            if (loaded != null && !Moulting.ready(day, loaded.moultedOn())) continue;
            var drop = Moulting.shed(r.body().get(), PartDataLoader.INSTANCE, rng);
            if (drop.isEmpty() || stack(drop.get()).isEmpty()) continue;
            putAway.accept(drop.get().item(), drop.get().count());
            yard.moulted.add(r.id());
            if (loaded != null) loaded.setMoultedOn(day);
        }
    }
}
