package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutRules;
import dev.primordia.core.tribe.Tribe;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** The wood and stone in the tribe's stores that go towards a hut, which take food off its price ({@link HutRules#off}). */
final class HutHelp {
    private HutHelp() {}

    private static final Predicate<ItemStack> LOGS = s -> s.is(ItemTags.LOGS);
    private static final Predicate<ItemStack> STONE = s -> s.is(ItemTags.STONE_CRAFTING_MATERIALS) || s.is(Items.STONE);

    private static Predicate<ItemStack> what(int bit) { return bit == HutRules.LOGS ? LOGS : STONE; }

    /** What can pay: the Totem's stores and the chests beside it. Never what a player carries, so nobody loses a thing they had on them. */
    private static List<Container> from(MinecraftServer server, Tribe t) {
        var level = Tribes.levelOf(server, t);
        return level == null ? List.of() : TribeHuts.stores(level, t);
    }

    /** What staking this hut takes now, by name ("12 Birch Log, 4 Oak Log, 16 Cobblestone"), in the order {@link #take} does. */
    static String takes(MinecraftServer server, Tribe t, HutKind k, int bits) {
        Map<String, Integer> out = new LinkedHashMap<>();
        each(server, t, k, bits, (c, i, n) -> out.merge(c.getItem(i).getHoverName().getString(), n, Integer::sum));
        return out.entrySet().stream().map(e -> e.getValue() + " " + e.getKey()).collect(java.util.stream.Collectors.joining(", "));
    }

    private interface Part { void of(Container c, int slot, int n); }

    /** Each part of a stack that pays for this hut. */
    private static void each(MinecraftServer server, Tribe t, HutKind k, int bits, Part part) {
        for (int bit : new int[]{HutRules.LOGS, HutRules.STONE}) {
            int left = (bits & bit) == 0 ? 0 : HutRules.helpItems(k);
            for (Container c : from(server, t))
                for (int i = 0; i < c.getContainerSize() && left > 0; i++) {
                    if (!what(bit).test(c.getItem(i))) continue;
                    int n = Math.min(left, c.getItem(i).getCount());
                    part.of(c, i, n);
                    left -= n;
                }
        }
    }

    /** Which of the two there is enough of for this hut, as {@link HutRules#LOGS} and {@link HutRules#STONE}. */
    static int ready(MinecraftServer server, Tribe t, HutKind k) {
        int bits = 0;
        for (int bit : new int[]{HutRules.LOGS, HutRules.STONE}) {
            int have = 0;
            for (Container c : from(server, t)) for (int i = 0; i < c.getContainerSize(); i++) if (what(bit).test(c.getItem(i))) have += c.getItem(i).getCount();
            if (have >= HutRules.helpItems(k)) bits |= bit;
        }
        return bits;
    }

    /** Takes what {@link #ready} found. */
    static void take(MinecraftServer server, Tribe t, HutKind k, int bits) {
        each(server, t, k, bits, (c, i, n) -> {
            c.removeItem(i, n);
            c.setChanged();
        });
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
