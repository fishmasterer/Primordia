package dev.primordia.neoforge.client;

import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.ShortcutPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.Locale;

/** The way to every screen of a town's people, in a row under the inventory from the Civilization stage on, so that no key has to be known. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
final class ShortcutRow {
    private ShortcutRow() {}

    private enum To {
        PARTY("banner"), SKILLS("level"), JOURNAL("dna"), ATLAS("compass_goal"), TOWN("materials"), HEROES("crown");

        final String icon;

        To(String icon) { this.icon = icon; }

        @Nullable
        KeyMapping key() {
            return switch (this) {
                case PARTY -> PlayerFormClient.PARTY;
                case SKILLS -> PlayerFormClient.SKILLS;
                case JOURNAL -> PlayerFormClient.JOURNAL;
                default -> null;
            };
        }

        void open() {
            switch (this) {
                case PARTY -> PartyScreen.ask();
                case SKILLS -> SkillScreen.ask();
                case JOURNAL -> PlayerFormClient.openJournal();
                default -> PacketDistributor.sendToServer(new ShortcutPayload(ShortcutPayload.To.valueOf(name())));
            }
        }
    }

    /** GUI pixels: from one to the next, the inventory's own height, and how high the row is with a key and a name under each, and with the name alone. */
    private static final int STEP = 34, INVENTORY = 166, WHOLE = 42, NAMED = 31;

    private static final class Button extends AbstractWidget {
        private final InventoryScreen screen;
        private final To to;

        Button(InventoryScreen screen, To to) {
            super(0, 0, STEP - 2, 18, Component.translatable("primordia.ui.shortcut." + to.name().toLowerCase(Locale.ROOT)));
            this.screen = screen;
            this.to = to;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            int top = screen.getGuiTop() + INVENTORY + 2, room = screen.height - top;
            setPosition(screen.width / 2 - To.values().length * STEP / 2 + to.ordinal() * STEP + 1, top);
            setHeight(Math.max(1, Math.min(room, room >= WHOLE ? WHOLE : room >= NAMED ? NAMED : 18)));
            boolean over = isHoveredOrFocused();
            try (Fine f = Fine.open(g)) {
                double middle = (getX() + getWidth() / 2.0) / f.unit, y = top / f.unit;
                f.sprite("ring_us", middle - 9.5, y, 38, 40);
                f.box(middle - 6, y + 3.5, 11, 11, over ? 0xC0140D0B : 0x78140D0B);
                f.icon(to.icon, middle - 4, y + 5.5);
                if (to == To.JOURNAL && !ClientNews.waiting().isEmpty()) f.pips(1, 1, Fine.GOLD, middle + 6, y - 1);
                boolean whole = room >= WHOLE;
                String cap = to.key() == null ? "" : PadKeys.cap(to.key());
                if (whole && !cap.isEmpty()) f.key(cap, middle - Fine.keyWide(cap) / 2.0 - 0.5, y + 17, false);
                if (room >= NAMED) f.say(getMessage(), middle, y + (whole ? 29 : 19), over ? 0xFFFFE7A3 : 0xFFFFFAEA, 0.5);
            }
            if (room < NAMED && over && screen.getMenu().getCarried().isEmpty()) g.renderTooltip(Minecraft.getInstance().font, getMessage(), mx, my);
        }

        @Override
        public void onClick(double mx, double my) {
            screen.onClose(); // what the server says then can be read above the hotbar
            to.open();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }

    /** Whether this player has a town's life to look at. */
    private static boolean shows() {
        var p = Minecraft.getInstance().player;
        if (p == null) return false;
        String stage = dev.primordia.neoforge.form.Forms.get(p).stage();
        return Stage.CIVILIZATION.equals(stage) || Stage.VOYAGE.equals(stage) || ClientState.party.shown();
    }

    @SubscribeEvent
    public static void screen(ScreenEvent.Init.Post e) {
        if (e.getScreen() instanceof InventoryScreen s && shows()) for (To to : To.values()) e.addListener(new Button(s, to));
    }

    /** What the mouse holds isn't thrown away by letting go over one of them. */
    @SubscribeEvent
    public static void released(ScreenEvent.MouseButtonReleased.Pre e) {
        if (!(e.getScreen() instanceof InventoryScreen s) || s.children().stream().noneMatch(c -> c instanceof Button b && b.isMouseOver(e.getMouseX(), e.getMouseY()))) return;
        s.setDragging(false);
        e.setCanceled(true);
    }
}
