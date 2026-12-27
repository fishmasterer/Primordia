package dev.primordia.neoforge.moment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * What a player carried when the ship took them. It waits in the Nest for them alone: it is kept with the player, not in the
 * block, so nobody else can open it, it never despawns, and it is safe if the Nest is broken. The first Nest they use once
 * they are ashore gives it back.
 */
public record LeftThings(List<ItemStack> stacks) {
    public static final LeftThings NONE = new LeftThings(List.of());

    /** The {@code primordia:left_things} attachment. */
    public static final Codec<LeftThings> CODEC = Versioned.codec(RecordCodecBuilder.create(i -> i.group(
            ItemStack.CODEC.listOf().optionalFieldOf("stacks", List.of()).forGetter(LeftThings::stacks)
    ).apply(i, LeftThings::new)), SaveFormats.LEFT_THINGS);

    /** Puts everything but the journal aside for the player. Adds to what already waits, if anything does. */
    static void leave(ServerPlayer p) {
        Inventory inv = p.getInventory();
        List<ItemStack> out = new ArrayList<>(p.getData(Primordia.LEFT_THINGS).stacks());
        int before = out.size();
        ItemStack held = p.containerMenu.getCarried();
        if (!held.isEmpty()) {
            out.add(held.copy());
            p.containerMenu.setCarried(ItemStack.EMPTY);
        }
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty() || s.is(Primordia.JOURNAL_ITEM.get())) continue;
            out.add(s.copy());
            inv.setItem(i, ItemStack.EMPTY);
        }
        if (out.size() == before) return;
        p.setData(Primordia.LEFT_THINGS, new LeftThings(List.copyOf(out)));
        p.inventoryMenu.broadcastChanges();
    }

    /** Gives back what waits for this player, at the Nest at {@code nest}: into their bag, and beside them what doesn't fit. */
    public static void giveBack(ServerPlayer p, BlockPos nest) {
        LeftThings left = p.getData(Primordia.LEFT_THINGS);
        if (left.stacks().isEmpty()) return;
        p.setData(Primordia.LEFT_THINGS, NONE);
        for (ItemStack s : left.stacks()) {
            ItemStack back = s.copy();
            if (!p.getInventory().add(back) && !back.isEmpty()) p.drop(back, false);
        }
        p.inventoryMenu.broadcastChanges();
        Notify.news(p, Notify.Tone.NOTE, "moment.opening.things_back");
    }
}
