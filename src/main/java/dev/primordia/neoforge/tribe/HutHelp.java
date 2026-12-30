package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutRules;
import dev.primordia.core.tribe.Tribe;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** The wood and stone a chief puts towards a hut, which take food off its price ({@link HutRules#off}). */
final class HutHelp {
    private HutHelp() {}

    private static final Predicate<ItemStack> LOGS = s -> s.is(ItemTags.LOGS);
    private static final Predicate<ItemStack> STONE = s -> s.is(ItemTags.STONE_CRAFTING_MATERIALS) || s.is(Items.STONE);

    private static Predicate<ItemStack> what(int bit) { return bit == HutRules.LOGS ? LOGS : STONE; }

    /** What can pay, in the order it is taken: the Totem's stores, then what the chief carries. */
    private static List<Container> from(ServerPlayer p, Tribe t) {
        List<Container> out = new ArrayList<>(Tribes.levelOf(p.server, t) == null ? List.of() : TribeHuts.stores(Tribes.levelOf(p.server, t), t));
        out.add(p.getInventory());
        return out;
    }

    /** Which of the two there is enough of for this hut, as {@link HutRules#LOGS} and {@link HutRules#STONE}. */
    static int ready(ServerPlayer p, Tribe t, HutKind k) {
        int bits = 0;
        for (int bit : new int[]{HutRules.LOGS, HutRules.STONE}) {
            int have = 0;
            for (Container c : from(p, t)) for (int i = 0; i < c.getContainerSize(); i++) if (what(bit).test(c.getItem(i))) have += c.getItem(i).getCount();
            if (have >= HutRules.helpItems(k)) bits |= bit;
        }
        return bits;
    }

    /** Takes what {@link #ready} found. */
    static void take(ServerPlayer p, Tribe t, HutKind k, int bits) {
        for (int bit : new int[]{HutRules.LOGS, HutRules.STONE}) {
            if ((bits & bit) == 0) continue;
            int left = HutRules.helpItems(k);
            for (Container c : from(p, t)) {
                for (int i = 0; i < c.getContainerSize() && left > 0; i++) {
                    if (!what(bit).test(c.getItem(i))) continue;
                    left -= c.removeItem(i, left).getCount();
                    c.setChanged();
                }
            }
        }
    }

    /** Hands back what was put towards a hut that never stood. */
    static void giveBack(ServerPlayer p, HutKind k, int bits) {
        for (int bit : new int[]{HutRules.LOGS, HutRules.STONE}) {
            if ((bits & bit) == 0) continue;
            ItemStack s = new ItemStack(bit == HutRules.LOGS ? Items.OAK_LOG : Items.COBBLESTONE, HutRules.helpItems(k));
            if (!p.getInventory().add(s)) p.drop(s, false);
        }
    }
}
