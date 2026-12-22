package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The creatures aboard a parked ship beside the ones in its owner's Storage, with a button on each to send it across.
 * The server checks every move and answers with fresh lists.
 */
public class SpecimenScreen extends Screen {
    private static final Theme T = Theme.CREATURE;
    private static final int W = 320, H = 206, ROW = 19, ROWS = 7;

    private CompoundTag list;
    private final int[] page = new int[2];

    public SpecimenScreen(CompoundTag list) {
        super(Component.literal(Tidepool.tr("voyage.specimens.title")));
        this.list = list;
    }

    void refresh(CompoundTag next) {
        list = next;
        rebuildWidgets();
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    /** Side 0 is aboard, side 1 is Storage. */
    private ListTag side(int side) {
        return list.getList(side == 0 ? "Aboard" : "Stored", Tag.TAG_COMPOUND);
    }

    private int columnW() {
        return (frame().w() - 32) / 2;
    }

    private int columnX(int side) {
        return frame().x() + 12 + side * (columnW() + 8);
    }

    private int rowY(int row) {
        return frame().y() + 38 + row * ROW;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        for (int side = 0; side < 2; side++) {
            final int s = side;
            ListTag all = side(side);
            int pages = Math.max(1, (all.size() + ROWS - 1) / ROWS);
            page[side] = Math.min(page[side], pages - 1);
            int x = columnX(side), w = columnW();
            for (int i = 0; i < ROWS && page[side] * ROWS + i < all.size(); i++) {
                CompoundTag c = all.getCompound(page[side] * ROWS + i);
                String key = side == 0 ? "voyage.specimens.store" : "voyage.specimens.load";
                var move = TidepoolButton.tide(Component.literal(Tidepool.tr(key)),
                                b -> PacketDistributor.sendToServer(new VoyagePayloads.MoveSpecimen(c.getUUID("Id"), s == 1)))
                        .bounds(x + w - 44, rowY(i), 42, 16).theme(T).build();
                if (side == 0 && !c.getBoolean("Mine")) {
                    move.active = false;
                    move.setTooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.specimens.wild.tip"))));
                }
                addRenderableWidget(move);
            }
            if (pages > 1) for (int by : new int[]{-1, 1}) {
                var turn = TidepoolButton.of(by < 0 ? "<" : ">", b -> {
                    page[s] = Math.max(0, Math.min(pages - 1, page[s] + by));
                    rebuildWidgets();
                }, by < 0 ? x : x + 18, f.bottom() - 26, 16).theme(T);
                addRenderableWidget(turn);
            }
        }
        addRenderableWidget(TidepoolButton.of(Tidepool.tr("voyage.specimens.close"), b -> onClose(), f.right() - 12 - 50, f.bottom() - 26, 50).theme(T));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
        T.panel(g, frame());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.titlePlate(g, font, Tidepool.tr("voyage.specimens.title"), f.cx(), f.y() + 4);
        for (int side = 0; side < 2; side++) {
            int x = columnX(side), w = columnW();
            String head = side == 0 ? Tidepool.tr("voyage.specimens.aboard", list.getInt("Used"), list.getInt("Slots")) : Tidepool.tr("voyage.specimens.storage");
            T.heading(g, font, Tidepool.fit(font, head, w), x, f.y() + 24, w);
            ListTag all = side(side);
            if (all.isEmpty()) {
                int y = rowY(0);
                for (var line : font.split(Component.literal(Tidepool.tr(side == 0 ? "voyage.specimens.aboard.none" : "voyage.specimens.storage.none")), w)) {
                    g.drawString(font, line, x, y, T.muted(), false);
                    y += 10;
                }
            }
            for (int i = 0; i < ROWS && page[side] * ROWS + i < all.size(); i++) {
                CompoundTag c = all.getCompound(page[side] * ROWS + i);
                String name = c.getString("Name") + (side == 0 ? "  " + Tidepool.tr("voyage.specimens.slots", c.getInt("Slots")) : "");
                g.drawString(font, Tidepool.fit(font, name, w - 50), x + 2, rowY(i) + 4, T.text(), false);
            }
        }
    }
}
