package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ship.CrewRights;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.voyage.Hangars;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * Who besides you may fly your ship, rebuild it, furnish its rooms, berth crew in it and open its hold: only you, your team, or the players
 * you name; and a switch that locks furnishing for everyone but you. Opened from the dock ({@link DockScreen}).
 */
public class ShipCrewScreen extends Screen {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = 240, H = 250, ROWS = 4;
    /** The rows of rights, top to bottom, by the act each sends. */
    private static final String[] RIGHTS = {"fly", "rebuild", "furnish", "crew", "hold"};
    /** How far apart the rows are, and how high their buttons. */
    private static final int PITCH = 17, TALL = 16;
    /** How far down the name box is: below the rights and the lock. */
    private static final int NAMES = 24 + RIGHTS.length * PITCH + 22;
    private final Screen back;
    private final java.util.function.Consumer<VoyagePayloads.ShipEditor> told;
    private VoyagePayloads.ShipEditor msg;
    private int page;
    private String typed = "";

    /** {@code back} is the screen it goes back to, and {@code told} hears of every change. */
    ShipCrewScreen(Screen back, java.util.function.Consumer<VoyagePayloads.ShipEditor> told, VoyagePayloads.ShipEditor msg) {
        super(Component.literal(Tidepool.tr("voyage.crew.title")));
        this.back = back;
        this.told = told;
        this.msg = msg;
    }

    /** The server took a change. */
    void refresh(VoyagePayloads.ShipEditor next) {
        msg = next;
        told.accept(next);
        rebuildWidgets();
    }

    private CrewRights crew() {
        return Hangars.readCrew(msg.yard().getCompound("Crew"));
    }

    private void send(String act, String text) {
        PacketDistributor.sendToServer(new VoyagePayloads.Yard(msg.pos(), msg.yard().getUUID("Owner"), act, text, 0));
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int rowY(int i) {
        return frame().y() + NAMES + 20 + i * 14;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        CrewRights c = crew();
        int x = f.x() + 12, w = f.w() - 24, col = w / 2;
        for (int i = 0; i < RIGHTS.length; i++) {
            String right = RIGHTS[i];
            CrewRights.Access a = switch (right) {
                case "fly" -> c.fly();
                case "rebuild" -> c.rebuild();
                case "furnish" -> c.furnish();
                case "crew" -> c.crew();
                default -> c.hold();
            };
            addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.crew.access." + a.id())), b -> send(right, a.next().id()))
                    .bounds(x + col, f.y() + 24 + i * PITCH, col, TALL).theme(T).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.crew." + right + ".tip")))).build());
        }
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr(c.locked() ? "voyage.crew.locked" : "voyage.crew.unlocked")), b -> send("lock", ""))
                .bounds(x + col, f.y() + 24 + RIGHTS.length * PITCH, col, TALL).theme(T).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.crew.lock.tip")))).build());
        EditBox name = new EditBox(font, x, f.y() + NAMES, w - 50, 15, Component.literal(Tidepool.tr("voyage.crew.name")));
        name.setMaxLength(16);
        name.setHint(Component.literal(Tidepool.tr("voyage.crew.name")));
        name.setValue(typed);
        name.setResponder(v -> typed = v);
        addRenderableWidget(name);
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.crew.add")), b -> {
            if (typed.isBlank()) return;
            send("name", typed.strip());
            typed = "";
        }).bounds(f.right() - 12 - 46, f.y() + NAMES - 1, 46, 17).theme(T).build());
        List<String> names = List.copyOf(c.named().values());
        int pages = Math.max(1, (names.size() + ROWS - 1) / ROWS);
        page = Math.min(page, pages - 1);
        for (int i = 0; i < ROWS && page * ROWS + i < names.size(); i++) {
            String who = names.get(page * ROWS + i);
            addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.crew.remove")), b -> send("unname", who)).bounds(f.right() - 12 - 46, rowY(i), 46, 13).theme(T).build());
        }
        if (pages > 1) for (int by : new int[]{-1, 1}) addRenderableWidget(TidepoolButton.of(by < 0 ? "<" : ">", b -> {
            page = Math.max(0, Math.min(pages - 1, page + by));
            rebuildWidgets();
        }, by < 0 ? x : x + 18, f.bottom() - 28, 16).theme(T));
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.crew.back")), b -> onClose()).bounds(f.right() - 12 - 70, f.bottom() - 28, 70, 18).theme(T).primary().build());
    }

    @Override
    public void onClose() {
        minecraft.setScreen(back);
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
        int x = f.x() + 12, w = f.w() - 24;
        T.titlePlate(g, font, Tidepool.tr("voyage.crew.title"), f.cx(), f.y() + 4);
        for (int i = 0; i < RIGHTS.length; i++) g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.crew." + RIGHTS[i]), w / 2 - 4), x, f.y() + 28 + i * PITCH, T.text(), false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.crew.lock"), w / 2 - 4), x, f.y() + 28 + RIGHTS.length * PITCH, T.text(), false);
        List<String> names = List.copyOf(crew().named().values());
        for (int i = 0; i < ROWS && page * ROWS + i < names.size(); i++) g.drawString(font, names.get(page * ROWS + i), x + 2, rowY(i) + 3, T.text(), false);
        if (names.isEmpty()) {
            int y = rowY(0) + 2;
            for (var line : font.split(Component.literal(Tidepool.tr("voyage.crew.none")), w)) {
                g.drawString(font, line, x, y, T.muted(), false);
                y += 10;
            }
        }
    }
}
