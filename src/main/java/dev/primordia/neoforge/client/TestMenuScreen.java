package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.TestMenuPayload;
import dev.primordia.neoforge.network.TestMenuPayload.Button;
import dev.primordia.neoforge.network.TestMenuPayload.Guide;
import dev.primordia.neoforge.network.TestMenuPayload.Kind;
import dev.primordia.neoforge.network.TestMenuPayload.Section;
import dev.primordia.neoforge.network.TestMenuPayload.Tab;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The op Test menu ({@code /primordia test}, or the Test menu key): tabs of buttons the server sent
 * ({@code debug.TestMenu}), each of which runs a command as the player. The first page is a list of systems to try, each
 * with its steps and its own buttons, and the search box finds a button on any page. It holds no rules of its own. Its
 * words are plain English from the server, like the rest of the debug tools.
 */
public class TestMenuScreen extends Screen {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = 400, H = 230, PAD = 10, TAB_H = 16, COLUMNS = 4, GAP = 4, BUTTON_H = 16, HEAD_H = 13,
            LIST_W = 104, ROW_H = 12, LINE_H = 10, SEARCH_W = 104;
    /** Kept between openings, so testing goes on where it left off. */
    private static int tab, scroll, listScroll;
    private static String chosen = "", search = "";

    private TestMenuPayload menu;
    private EditBox box;
    /** The button waiting for a second click, by its command; "" for none. */
    private String asked = "";

    private record Spot(Button button, int x, int y, int w) {}

    private record Heading(String text, int x, int y, int w) {}

    private record Line(String text, int x, int y, int colour) {}

    /** A row of the systems' list: a heading if it has no guide. */
    private record Row(String text, String guide, int y) {}

    private final List<Spot> spots = new ArrayList<>();
    private final List<Heading> headings = new ArrayList<>();
    private final List<Line> lines = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private int tall, listTall;

    private TestMenuScreen(TestMenuPayload menu) {
        super(Component.literal("Test menu"));
        this.menu = menu;
    }

    public static void show(TestMenuPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TestMenuScreen s) {
            s.menu = msg;
            s.lay();
        } else if (!msg.refresh()) {
            if (!msg.current().isEmpty()) chosen = msg.current();
            mc.setScreen(new TestMenuScreen(msg));
        }
    }

    /** The key: asks the server for the menu. Nothing happens for a player who isn't an operator. */
    static void key() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.hasPermissions(2)) mc.player.connection.sendCommand("primordia test");
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        box = new EditBox(font, frame().right() - PAD - SEARCH_W, frame().bottom() - 18, SEARCH_W, 13, Component.literal("Search"));
        box.setHint(Component.literal("Find a button..."));
        box.setMaxLength(24);
        box.setValue(search);
        box.setResponder(v -> {
            if (v.equals(search)) return;
            search = v;
            scroll = 0;
            asked = "";
            lay();
        });
        addRenderableWidget(box);
        lay();
    }

    private Tidepool.Rect frame() { return Tidepool.frame(width, height, W, H); }

    private int top() { return frame().y() + 14 + TAB_H + 6; }

    private int bottom() { return frame().bottom() - 32; }

    /** The first page is the systems to try; the server's tabs follow it. */
    private int pages() { return menu.tabs().size() + 1; }

    private String title(int page) { return page == 0 ? "Try it" : menu.tabs().get(page - 1).title(); }

    private boolean searching() { return !search.isBlank(); }

    private boolean trying() { return tab == 0 && !searching(); }

    /** Places what the open page shows, from 0 at the top of the list. */
    private void lay() {
        tab = Math.max(0, Math.min(tab, pages() - 1));
        spots.clear();
        headings.clear();
        lines.clear();
        rows.clear();
        int x = frame().x() + PAD, w = frame().w() - PAD * 2 - 6;
        if (searching()) tall = sections(found(), x, w);
        else if (tab == 0) tall = guide(x, w);
        else tall = sections(menu.tabs().get(tab - 1).sections(), x, w);
        scrollTo(scroll);
        listScroll = Math.max(0, Math.min(listTall - (bottom() - top()), listScroll));
    }

    private int sections(List<Section> sections, int x, int w) {
        int y = 0;
        for (Section s : sections) {
            if (s.buttons().isEmpty()) continue;
            headings.add(new Heading(s.title(), x, y, w));
            y = buttons(s.buttons(), x, y + HEAD_H, w, COLUMNS) + 5;
        }
        if (sections.isEmpty()) lines.add(new Line("No button has that in its name or its tip", x, y + 2, T.muted()));
        return y;
    }

    private int buttons(List<Button> buttons, int x, int y, int width, int columns) {
        int w = (width - GAP * (columns - 1)) / columns;
        for (int i = 0; i < buttons.size(); i++)
            spots.add(new Spot(buttons.get(i), x + i % columns * (w + GAP), y + i / columns * (BUTTON_H + GAP), w));
        return y + (buttons.size() + columns - 1) / columns * (BUTTON_H + GAP);
    }

    /** Every button that has the words in its name, tip or heading, and every system's own under its title. */
    private List<Section> found() {
        String want = search.strip().toLowerCase(Locale.ROOT);
        List<Section> out = new ArrayList<>();
        for (Guide g : menu.guides())
            if ((g.title() + " " + String.join(" ", g.about())).toLowerCase(Locale.ROOT).contains(want)) out.add(new Section("Try it: " + g.title(), g.buttons()));
        for (Tab t : menu.tabs()) for (Section s : t.sections()) {
            boolean all = s.title().toLowerCase(Locale.ROOT).contains(want);
            List<Button> hits = s.buttons().stream().filter(b -> all || (b.label() + " " + b.tip()).toLowerCase(Locale.ROOT).contains(want)).toList();
            if (!hits.isEmpty()) out.add(new Section(t.title() + ": " + s.title(), hits));
        }
        return out;
    }

    /** The systems down the left, and the chosen one beside them: its buttons, what it is, and its steps. */
    private int guide(int x, int w) {
        int y = 0;
        String group = "";
        for (Guide g : menu.guides()) {
            if (!g.group().equals(group)) {
                group = g.group();
                rows.add(new Row(group, "", y));
                y += ROW_H;
            }
            rows.add(new Row(g.title(), g.id(), y));
            y += ROW_H;
        }
        listTall = y;
        Guide g = menu.guides().stream().filter(q -> q.id().equals(chosen)).findFirst().or(() -> menu.guides().stream().findFirst()).orElse(null);
        if (g == null) return 0;
        chosen = g.id();
        int left = x + LIST_W + 8, wide = w - LIST_W - 8;
        headings.add(new Heading(g.title(), left, 0, wide));
        y = text(g.about().get(0), left, HEAD_H, wide, T.text());
        y = text("You get: " + g.about().get(1), left, y + 2, wide, T.muted()) + 3;
        y = buttons(g.buttons(), left, y, wide, 3) + 3;
        headings.add(new Heading("What to try", left, y, wide));
        y += HEAD_H;
        int n = 1;
        for (TestMenuPayload.Step s : g.steps()) {
            lines.add(new Line(n++ + ".", left, y, T.head()));
            y = text(s.action(), left + 12, y, wide - 12, T.text());
            y = text(s.expect(), left + 12, y, wide - 12, T.dna()) + 4;
        }
        return y;
    }

    private int text(String s, int x, int y, int w, int colour) {
        for (var part : font.getSplitter().splitLines(s, w, Style.EMPTY)) {
            lines.add(new Line(part.getString(), x, y, colour));
            y += LINE_H;
        }
        return y;
    }

    private int maxScroll() { return Math.max(0, tall - (bottom() - top())); }

    private void scrollTo(int to) { scroll = Math.max(0, Math.min(maxScroll(), to)); }

    private Tidepool.Rect tabAt(int i) {
        Tidepool.Rect f = frame();
        int w = (f.w() - PAD * 2) / pages();
        return new Tidepool.Rect(f.x() + PAD + i * w, f.y() + 14, w - 2, TAB_H);
    }

    private void choose(int to) {
        tab = Math.floorMod(to, pages());
        scroll = 0;
        search = "";
        box.setValue("");
        asked = "";
        lay();
    }

    private Button under(double mx, double my) {
        if (my < top() || my >= bottom()) return null;
        for (Spot s : spots) if (new Tidepool.Rect(s.x(), s.y() + top() - scroll, s.w(), BUTTON_H).contains(mx, my)) return s.button();
        return null;
    }

    /** Types into the search box, for the unattended pictures. */
    void search(String words) { box.setValue(words); }

    private Row rowUnder(double mx, double my) {
        if (!trying() || my < top() || my >= bottom()) return null;
        for (Row r : rows) if (!r.guide().isEmpty() && new Tidepool.Rect(frame().x() + PAD, r.y() + top() - listScroll, LIST_W, ROW_H).contains(mx, my)) return r;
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
        renderBackground(g, mx, my, pt);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, getTitle().getString(), f.cx(), f.y() + 2);
        for (int i = 0; i < pages(); i++) {
            Tidepool.Rect r = tabAt(i);
            boolean open = i == tab && !searching();
            T.tab(g, r.x(), r.y(), r.w(), r.h(), open);
            Tidepool.centred(g, font, title(i), r.cx(), r.y() + 5, open ? T.head() : T.text(), false);
        }
        Button hot = under(mx, my);
        g.enableScissor(f.x() + PAD - 1, top(), f.right() - PAD + 1, bottom());
        for (Heading h : headings) T.heading(g, font, h.text(), h.x(), h.y() + top() - scroll + 2, h.w());
        for (Line l : lines) g.drawString(font, l.text(), l.x(), l.y() + top() - scroll + 1, l.colour(), false);
        for (Spot s : spots) {
            Button b = s.button();
            int y = s.y() + top() - scroll;
            if (y + BUTTON_H < top() || y > bottom()) continue;
            boolean lit = b.on() || asked.equals(b.command());
            T.button(g, s.x(), y, s.w(), BUTTON_H, b == hot ? 1 : 0, lit);
            String text = asked.equals(b.command()) ? "Click again" : b.on() ? b.label() + ": on" : b.label();
            Tidepool.centred(g, font, Tidepool.fit(font, text, s.w() - 6), s.x() + s.w() / 2, y + 5, T.buttonText(lit, true), false);
        }
        Row row = rowUnder(mx, my);
        if (trying()) for (Row r : rows) {
            int x = f.x() + PAD, y = r.y() + top() - listScroll;
            if (r.guide().isEmpty()) {
                T.heading(g, font, r.text(), x, y + 3, LIST_W);
                continue;
            }
            boolean open = r.guide().equals(chosen);
            if (open || r == row) g.fill(x, y, x + LIST_W, y + ROW_H - 1, open ? 0x50FFFFFF : 0x28FFFFFF);
            g.drawString(font, Tidepool.fit(font, r.text(), LIST_W - 8), x + 4, y + 2, open ? T.head() : T.text(), false);
        }
        g.disableScissor();
        if (trying() && listTall > bottom() - top()) {
            int h = bottom() - top(), bar = h * h / listTall, x = f.x() + PAD + LIST_W + 2, y = top() + (h - bar) * listScroll / (listTall - h);
            g.fill(x, y, x + 1, y + bar, T.head());
        }
        if (maxScroll() > 0) {
            int h = bottom() - top(), bar = Math.max(12, h * h / tall), x = f.right() - PAD - 2;
            g.fill(x, top(), x + 2, bottom(), T.trough());
            g.fill(x, top() + (h - bar) * scroll / maxScroll(), x + 2, top() + (h - bar) * scroll / maxScroll() + bar, T.head());
        }
        // What the button under the pointer does, and the command it stands for.
        String tip = hot == null ? searching() ? "Every page's buttons with these words" : trying() ? "Set one up, then follow its steps. They stay on screen while you play" : "Point at a button to see what it does" : hot.tip();
        String command = hot == null ? "/primordia test help lists every command" : "/" + hot.command().strip();
        g.drawString(font, Tidepool.fit(font, tip, f.w() - PAD * 2), f.x() + PAD, f.bottom() - 27, T.text(), false);
        g.drawString(font, Tidepool.fit(font, command, f.w() - PAD * 2 - SEARCH_W - 8), f.x() + PAD, f.bottom() - 16, T.muted(), false);
        box.render(g, mx, my, pt);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        setFocused(null);
        for (int i = 0; i < pages(); i++) if (tabAt(i).contains(mx, my)) {
            Tidepool.click();
            choose(i);
            return true;
        }
        Row row = rowUnder(mx, my);
        if (row != null) {
            Tidepool.click();
            chosen = row.guide();
            scroll = 0;
            asked = "";
            lay();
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
        int by = -(int) Math.signum(dy) * 20;
        if (trying() && new Tidepool.Rect(frame().x() + PAD, top(), LIST_W, bottom() - top()).contains(mx, my))
            listScroll = Math.max(0, Math.min(listTall - (bottom() - top()), listScroll + by));
        else scrollTo(scroll + by);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (box.isFocused() && key != org.lwjgl.glfw.GLFW.GLFW_KEY_TAB) { // the menu's own key is a letter there
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
                setFocused(null);
                box.setValue("");
                return true;
            }
            return box.keyPressed(key, scan, mods) || super.keyPressed(key, scan, mods);
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_F && hasControlDown()) {
            setFocused(box);
            return true;
        }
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
