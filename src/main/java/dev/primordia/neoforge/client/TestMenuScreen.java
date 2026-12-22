package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.TestMenuPayload;
import dev.primordia.neoforge.network.TestMenuPayload.Button;
import dev.primordia.neoforge.network.TestMenuPayload.Kind;
import dev.primordia.neoforge.network.TestMenuPayload.Section;
import dev.primordia.neoforge.network.TestMenuPayload.Tab;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The op Test menu ({@code /primordia test}, or the Test menu key): tabs of buttons the server sent
 * ({@code debug.TestMenu}), each of which runs a command as the player. It holds no rules of its own. Its words are
 * plain English from the server, like the rest of the debug tools.
 */
public class TestMenuScreen extends Screen {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = 400, H = 230, PAD = 10, TAB_H = 16, COLUMNS = 4, GAP = 4, BUTTON_H = 16, HEAD_H = 13;
    /** Kept between openings, so testing goes on where it left off. */
    private static int tab, scroll;

    private List<Tab> tabs;
    /** The button waiting for a second click, by its command; "" for none. */
    private String asked = "";

    private record Spot(Button button, int x, int y, int w) {}

    private record Heading(String text, int y) {}

    private final List<Spot> spots = new ArrayList<>();
    private final List<Heading> headings = new ArrayList<>();
    private int tall;

    private TestMenuScreen(List<Tab> tabs) {
        super(Component.literal("Test menu"));
        this.tabs = tabs;
    }

    public static void show(TestMenuPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TestMenuScreen s) {
            s.tabs = msg.tabs();
            s.lay();
        } else if (!msg.refresh()) mc.setScreen(new TestMenuScreen(msg.tabs()));
    }

    /** The key: asks the server for the menu. Nothing happens for a player who isn't an operator. */
    static void key() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.hasPermissions(2)) mc.player.connection.sendCommand("primordia test");
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        lay();
    }

    private Tidepool.Rect frame() { return Tidepool.frame(width, height, W, H); }

    private int top() { return frame().y() + 14 + TAB_H + 6; }

    private int bottom() { return frame().bottom() - 32; }

    /** Places the open tab's headings and buttons, from 0 at the top of the list. */
    private void lay() {
        tab = Math.max(0, Math.min(tab, tabs.size() - 1));
        spots.clear();
        headings.clear();
        int w = (frame().w() - PAD * 2 - 6 - GAP * (COLUMNS - 1)) / COLUMNS, y = 0;
        if (!tabs.isEmpty()) for (Section s : tabs.get(tab).sections()) {
            if (s.buttons().isEmpty()) continue;
            headings.add(new Heading(s.title(), y));
            y += HEAD_H;
            for (int i = 0; i < s.buttons().size(); i++)
                spots.add(new Spot(s.buttons().get(i), frame().x() + PAD + i % COLUMNS * (w + GAP), y + i / COLUMNS * (BUTTON_H + GAP), w));
            y += (s.buttons().size() + COLUMNS - 1) / COLUMNS * (BUTTON_H + GAP) + 5;
        }
        tall = y;
        scrollTo(scroll);
    }

    private int maxScroll() { return Math.max(0, tall - (bottom() - top())); }

    private void scrollTo(int to) { scroll = Math.max(0, Math.min(maxScroll(), to)); }

    private Tidepool.Rect tabAt(int i) {
        Tidepool.Rect f = frame();
        int w = (f.w() - PAD * 2) / Math.max(1, tabs.size());
        return new Tidepool.Rect(f.x() + PAD + i * w, f.y() + 14, w - 2, TAB_H);
    }

    private void choose(int to) {
        tab = Math.floorMod(to, Math.max(1, tabs.size()));
        scroll = 0;
        asked = "";
        lay();
    }

    private Button under(double mx, double my) {
        if (my < top() || my >= bottom()) return null;
        for (Spot s : spots) if (new Tidepool.Rect(s.x(), s.y() + top() - scroll, s.w(), BUTTON_H).contains(mx, my)) return s.button();
        return null;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, getTitle().getString(), f.cx(), f.y() + 2);
        for (int i = 0; i < tabs.size(); i++) {
            Tidepool.Rect r = tabAt(i);
            T.tab(g, r.x(), r.y(), r.w(), r.h(), i == tab);
            Tidepool.centred(g, font, tabs.get(i).title(), r.cx(), r.y() + 5, i == tab ? T.head() : T.text(), false);
        }
        Button hot = under(mx, my);
        g.enableScissor(f.x() + PAD - 1, top(), f.right() - PAD + 1, bottom());
        for (Heading h : headings) T.heading(g, font, h.text(), f.x() + PAD, h.y() + top() - scroll + 2, f.w() - PAD * 2 - 6);
        for (Spot s : spots) {
            Button b = s.button();
            int y = s.y() + top() - scroll;
            if (y + BUTTON_H < top() || y > bottom()) continue;
            boolean lit = b.on() || asked.equals(b.command());
            T.button(g, s.x(), y, s.w(), BUTTON_H, b == hot ? 1 : 0, lit);
            String text = asked.equals(b.command()) ? "Click again" : b.on() ? b.label() + ": on" : b.label();
            Tidepool.centred(g, font, Tidepool.fit(font, text, s.w() - 6), s.x() + s.w() / 2, y + 5, T.buttonText(lit, true), false);
        }
        g.disableScissor();
        if (maxScroll() > 0) {
            int h = bottom() - top(), bar = Math.max(12, h * h / tall), x = f.right() - PAD - 2;
            g.fill(x, top(), x + 2, bottom(), T.trough());
            g.fill(x, top() + (h - bar) * scroll / maxScroll(), x + 2, top() + (h - bar) * scroll / maxScroll() + bar, T.head());
        }
        // What the button under the pointer does, and the command it stands for.
        String tip = hot == null ? "Point at a button to see what it does" : hot.tip();
        String command = hot == null ? "/primordia test help lists every command" : "/" + hot.command().strip();
        g.drawString(font, Tidepool.fit(font, tip, f.w() - PAD * 2), f.x() + PAD, f.bottom() - 27, T.text(), false);
        g.drawString(font, Tidepool.fit(font, command, f.w() - PAD * 2), f.x() + PAD, f.bottom() - 16, T.muted(), false);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        for (int i = 0; i < tabs.size(); i++) if (tabAt(i).contains(mx, my)) {
            Tidepool.click();
            choose(i);
            return true;
        }
        Button b = under(mx, my);
        if (b == null) {
            asked = "";
            return super.mouseClicked(mx, my, button);
        }
        Tidepool.click();
        press(b);
        return true;
    }

    private void press(Button b) {
        if (minecraft == null || minecraft.player == null) return;
        if (b.kind() == Kind.CONFIRM && !asked.equals(b.command())) {
            asked = b.command();
            return;
        }
        asked = "";
        if (b.kind() == Kind.TYPE) {
            minecraft.setScreen(new ChatScreen("/" + b.command()));
            return;
        }
        var connection = minecraft.player.connection;
        if (b.kind() != Kind.STAY) onClose(); // first, so a screen the command opens isn't closed again
        connection.sendCommand(b.command());
        if (b.kind() == Kind.STAY) connection.sendCommand("primordia test refresh");
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scrollTo(scroll - (int) Math.signum(dy) * 20);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (PlayerFormClient.TEST_MENU.matches(key, scan)) {
            onClose();
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_TAB) {
            choose(tab + (hasShiftDown() ? -1 : 1));
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
