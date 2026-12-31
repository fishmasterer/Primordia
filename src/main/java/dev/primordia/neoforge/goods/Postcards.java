package dev.primordia.neoforge.goods;

import dev.primordia.core.editor.Postcard;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Postcards: a picture taken in the editor as something to hand to a friend, trade or hang in an item frame. One is a filled
 * map of its own that no walking about ever draws on, so it needs nothing of ours to be seen or saved. It takes a paper, and a
 * player makes one a minute at most, because each is a map file in the world.
 */
public final class Postcards {
    private Postcards() {}

    /** How many numbers a map's colours have: 62 colours in four shades. */
    public static final int COLOURS = 62 * 4;

    private static final ServerScoped<Map<UUID, Long>> last = ServerScoped.of(HashMap::new); // memory-only: when each player last sent one; a restart clears it

    /** Why none is made now, as the end of a line's key, or null if one is. */
    @javax.annotation.Nullable
    private static String refusal(ServerPlayer p) {
        if (!PrimordiaConfig.get(PrimordiaConfig.POSTCARDS)) return "off";
        Long sent = last.get().get(p.getUUID());
        if (sent != null && p.serverLevel().getGameTime() - sent < Postcard.WAIT) return "wait";
        return p.hasInfiniteMaterials() || p.getInventory().countItem(Items.PAPER) > 0 ? null : "paper";
    }

    /** A player asks for one. What they wrote goes past the server's own filter first, as a sign's text does. */
    public static void ask(ServerPlayer p, byte[] picture, String name) {
        if (!Postcard.valid(picture, COLOURS) || refusal(p) != null) return;
        p.getTextFilter().processStreamMessage(clean(name)).thenAcceptAsync(f -> {
            if (!p.hasDisconnected()) make(p, picture, f.filteredOrEmpty());
        }, p.server);
    }

    private static String clean(String name) {
        String s = StringUtil.filterText(name).strip();
        return s.length() > Postcard.LETTERS ? s.substring(0, Postcard.LETTERS) : s;
    }

    /** Makes one and hands it over, for a paper; false if it may not be now. */
    public static boolean make(ServerPlayer p, byte[] picture, String name) {
        if (!Postcard.valid(picture, COLOURS) || refusal(p) != null) return false;
        last.get().put(p.getUUID(), p.serverLevel().getGameTime());
        if (!p.hasInfiniteMaterials()) p.getInventory().clearOrCountMatchingItems(s -> s.is(Items.PAPER), 1, p.inventoryMenu.getCraftSlots());
        ServerLevel level = p.serverLevel();
        MapItemSavedData data = MapItemSavedData.createFresh(0, 0, (byte) 0, false, false, level.dimension()).locked();
        System.arraycopy(picture, 0, data.colors, 0, picture.length);
        data.setDirty();
        var id = level.getFreeMapId();
        level.setMapData(id, data);
        ItemStack card = new ItemStack(Items.FILLED_MAP);
        card.set(DataComponents.MAP_ID, id);
        String of = clean(name);
        card.set(DataComponents.ITEM_NAME, of.isEmpty() ? Component.translatable("primordia.ui.postcard") : Component.translatable("primordia.ui.postcard.of", of));
        card.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("primordia.ui.postcard.from", p.getGameProfile().getName()).withStyle(ChatFormatting.GRAY))));
        p.getInventory().placeItemBackInInventory(card);
        return true;
    }

    /** The colours of a map by their numbers, 0xRRGGBB, -1 for a number that is none. */
    public static int[] palette() {
        int[] out = new int[COLOURS];
        for (int i = 0; i < out.length; i++) {
            int abgr = i < 4 ? 0 : MapColor.getColorFromPackedId(i);
            out[i] = i < 4 ? -1 : (abgr & 0xFF) << 16 | abgr & 0xFF00 | abgr >> 16 & 0xFF;
        }
        return out;
    }
}
