package dev.primordia.neoforge.civ.war;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.PartyGoodsActionPayload;
import dev.primordia.neoforge.network.PartyGoodsPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The player's own 36 slots beside their party's goods ({@link PartyGoods}), which have none: the screen is told of them row by row, and asks for what
 * it wants by a row's number ({@link PartyGoodsActionPayload}).
 */
public final class PartyGoodsMenu extends AbstractContainerMenu {
    /** From one slot to the next, and how far below the others the hotbar is, in GUI pixels. */
    public static final int STEP = 18, HOTBAR = 58;
    /** What goes out at once, so that no message is too large. */
    private static final int PAGE = 256 << 10;

    private final Inventory inv;
    /** What the screen was last told of each row. */
    private final Map<Integer, List<Object>> told = new HashMap<>();
    private PartyGoodsPayload.Head head;
    private boolean opened;

    public PartyGoodsMenu(int id, Inventory inv) {
        super(Primordia.PARTY_GOODS_MENU.get(), id);
        this.inv = inv;
        for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c + r * 9 + 9, 1 + c * STEP, 1 + r * STEP));
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, 1 + c * STEP, 1 + HOTBAR));
    }

    /** Shift-click puts a stack in with the party's goods. The client waits for what the server says. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (player instanceof ServerPlayer p) {
            Slot s = slots.get(index);
            PartyGoods.put(p, s.getItem(), s.getItem().getCount());
            if (s.getItem().isEmpty()) s.setByPlayer(ItemStack.EMPTY);
            else s.setChanged();
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) { return player.isAlive(); }

    public void act(ServerPlayer p, PartyGoodsActionPayload m) {
        GoodsStore s = PartyGoods.of(p);
        GoodsStore.Row r = s.row(m.row()).orElse(null);
        switch (m.action()) {
            case TAKE -> {
                if (r != null) PartyGoods.take(p, r, Math.clamp(m.amount(), 1, r.count()));
            }
            case KEEP -> {
                if (r != null) s.keep(r, !r.kept());
            }
            case STORE -> {
                ItemStack held = getCarried();
                PartyGoods.put(p, held, Math.max(1, m.amount()));
                setCarried(held.isEmpty() ? ItemStack.EMPTY : held);
            }
            case STORE_ALL -> PartyGoods.putAll(p);
            case LEAD -> PartyGoods.lead(p);
            case GIVE_BACK -> PartyGoods.giveBack(p, m.what());
            case OPEN -> {}
        }
        broadcastChanges();
    }

    /** Once a tick, and after every click. */
    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (inv.player instanceof ServerPlayer p) tell(p);
    }

    private int seen = -1, wait;

    private void tell(ServerPlayer p) {
        GoodsStore s = PartyGoods.of(p);
        boolean changed = s.changes() != seen;
        // Who carries, and where the party is, change without the goods.
        if (!changed && opened && ++wait < 10) return;
        wait = 0;
        seen = s.changes();
        PartyGoodsPayload.Head now = PartyGoodsPayload.head(p);
        List<PartyGoodsPayload.Row> rows = new ArrayList<>();
        List<Integer> gone = new ArrayList<>(told.keySet());
        if (changed) for (GoodsStore.Row r : s.rows()) {
            gone.remove((Integer) r.id);
            List<Object> is = List.of(r.count(), r.kept());
            if (is.equals(told.put(r.id, is))) continue;
            rows.add(PartyGoodsPayload.row(r));
        } else gone.clear();
        gone.forEach(told::remove);
        if (opened && rows.isEmpty() && gone.isEmpty() && now.equals(head)) return;
        head = now;
        boolean first = !opened;
        opened = true;
        List<PartyGoodsPayload.Row> page = new ArrayList<>();
        int bytes = 0;
        for (PartyGoodsPayload.Row r : rows) {
            if (bytes > 0 && bytes + r.bytes() > PAGE) {
                Net.send(p, new PartyGoodsPayload(containerId, first, List.copyOf(page), List.of(), now, first ? PartyGoodsPayload.bodies(p) : List.of()));
                first = false;
                page.clear();
                bytes = 0;
            }
            page.add(r);
            bytes += r.bytes();
        }
        Net.send(p, new PartyGoodsPayload(containerId, first, page, gone, now, first ? PartyGoodsPayload.bodies(p) : List.of()));
    }
}
