package dev.primordia.neoforge.weapon;

import dev.primordia.core.weapon.Enchant;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.EnumMap;
import java.util.Map;

/** Putting an enchanted book on a weapon ({@link Enchant}): sneak and use the book on an anvil, with the weapon on. */
public final class WeaponBooks {
    private WeaponBooks() {}

    /** How often an anvil wears from it, as in Minecraft. */
    private static final float WEARS = .12F;

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (e.getHand() != InteractionHand.MAIN_HAND || !e.getEntity().isShiftKeyDown() || !e.getItemStack().is(Items.ENCHANTED_BOOK) || !e.getLevel().getBlockState(e.getPos()).is(BlockTags.ANVIL)) return;
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            if (e.getEntity() instanceof ServerPlayer p) use(p, e.getItemStack(), e.getPos());
        });
    }

    /** The enchantments in a book that a weapon can have, with their levels. */
    public static Map<Enchant, Integer> in(ItemStack book) {
        Map<Enchant, Integer> out = new EnumMap<>(Enchant.class);
        var has = book.get(DataComponents.STORED_ENCHANTMENTS);
        if (has != null) for (var e : has.entrySet()) e.getKey().unwrapKey().map(k -> k.location()).filter(id -> id.getNamespace().equals("minecraft")).flatMap(id -> Enchant.byId(id.getPath()))
                .ifPresent(x -> out.put(x, e.getIntValue()));
        return out;
    }

    /** Puts all of a book that fits on the first weapon worn that takes any of it. Says why not otherwise. */
    public static boolean use(ServerPlayer p, ItemStack book, BlockPos anvil) {
        Map<Enchant, Integer> in = in(book);
        String why = in.isEmpty() ? "book" : "none";
        for (Weapon w : Weapons.worn(p)) {
            Weapon with = w;
            int cost = 0;
            for (var e : in.entrySet()) {
                Enchant.Bar bar = e.getKey().bar(with, e.getValue());
                if (bar == Enchant.Bar.NONE) {
                    with = with.with(e.getKey(), e.getValue());
                    cost += e.getKey().cost(e.getValue());
                } else if (why.equals("none") || why.equals("family")) why = bar.name().toLowerCase(java.util.Locale.ROOT);
            }
            if (cost == 0) continue;
            if (!p.hasInfiniteMaterials()) {
                if (p.experienceLevel < cost) {
                    Notify.bar(p, Notify.Tone.NOTE, "weapon.book.levels", cost);
                    return false;
                }
                p.giveExperienceLevels(-cost);
                book.shrink(1);
                wear(p, anvil);
            }
            Weapons.enchanted(p, with);
            p.level().levelEvent(LevelEvent.SOUND_ANVIL_USED, anvil, 0);
            Notify.bar(p, Notify.Tone.PLAIN, "weapon.book.done", with.title());
            return true;
        }
        Notify.bar(p, Notify.Tone.NOTE, "weapon.book.no." + why);
        return false;
    }

    private static void wear(ServerPlayer p, BlockPos at) {
        Level level = p.level();
        BlockState was = level.getBlockState(at);
        if (!was.is(BlockTags.ANVIL) || p.getRandom().nextFloat() >= WEARS) return;
        BlockState now = AnvilBlock.damage(was);
        if (now != null) {
            level.setBlock(at, now, 2);
            return;
        }
        level.removeBlock(at, false);
        level.levelEvent(LevelEvent.SOUND_ANVIL_BROKEN, at, 0);
    }
}
