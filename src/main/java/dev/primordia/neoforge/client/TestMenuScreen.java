package dev.primordia.neoforge.client;

import dev.primordia.core.debug.TestGuides;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.TestMenuPayload;
import dev.primordia.neoforge.network.TestMenuPayload.Button;
import dev.primordia.neoforge.network.TestMenuPayload.Guide;
import dev.primordia.neoforge.network.TestMenuPayload.Kind;
import dev.primordia.neoforge.network.TestMenuPayload.Section;
import dev.primordia.neoforge.network.TestMenuPayload.Tab;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The op Test menu ({@code /primordia test}, or the Test menu key). One screen: what there is to test down the left, in groups
 * that open in place, with the tools under them; the chosen one beside it. A test has one button that sets it up, and
 * one step at a time to mark as working or broken ({@link TestMarks}). The step stays on screen while playing
 * ({@link DebugOverlay}). The buttons come from the server ({@code debug.TestMenu}) and each runs a command as the
 * player: the screen holds no rules of its own. Its words are plain English, like the rest of the debug tools.
 *
 * <p>Everything is laid out as it is drawn, and what can be pressed is noted then ({@link #hits}).
 */
public class TestMenuScreen extends Screen implements Busy {
    static final int GOLD = 0xFFF0D08C, LIT = 0xFFFFE29A, SOFT = 0xFFD9C9A4, DIM = 0xFFA08A6C, WHITE = 0xFFFFFAEA, EXPECT = 0xFF9FE6D6, OK = 0xFF8FE07C, BAD = 0xFFFF8A6A;
    private static final int INK = 0xFF33200F, LINE = 0xFF140D0B, RULE = 0x59C8B18A;
    private static final int TEXT = 10, BUTTON = 14, TOP = 25;
    private static final String TRY = "primordia test try ", REPORT = "primordia report", AGAIN = "Click again";
    /** What the buttons along the bottom are called where there is little room. */
    private static final Map<String, String> SHORT = Map.of("God mode", "God", "Heal all", "Heal", "Next dawn", "Dawn", "Finish builds", "Finish");
    /** What a tool's page says over its buttons, by its title. */
    private static final Map<String, String> TOOLS = Map.of("Jump to a stage", "Press one and you are there, with what that stage starts with.",
            "Bosses and raids", "Press one and it comes to you. If it needs a town or a tribe, you get one first.",
            "King and apex moves", "Press a move to get it, again to lose it. Each apex gives one or the other. Without a tribe, you must be King to use them.",
            "Go somewhere", "Press one and you are taken there. If it needs a town, you get one first.",
            "Change your town", "Press one and your town changes. Without a town, a size gives you one.",
            "Give me things", "Press one and it is yours.", "Time and weather", "Night and the next dawn are at the bottom.",
            "Numbers on screen", "What the game counts, for a closer look. Press one again to hide it.");

    /** Kept between openings, so testing goes on where it left off: the test or tool that is shown, the open group, and the search. */
    private static String chosen = "", open = "", search = "";
    private static int listScroll;

    private TestMenuPayload menu;
    private EditBox box;
    private int scroll, tall, listTall;
    /** How far apart the lines of the list are: a little closer when that makes it fit. */
    private int row = 12;
    /** The button waiting for a second click, by its command; "" for none. */
    private String asked = "";
    private String tip = "";

    /** Something to press, where it was last drawn. */
    private record Hit(int x, int y, int w, int h, Runnable press) {
        boolean at(double mx, double my) { return mx >= x && my >= y && mx < x + w && my < y + h; }
    }

    private final List<Hit> hits = new ArrayList<>();
    /** The part of the screen that things are drawn in now: outside it they can't be seen or pressed. */
    private int clipTop, clipBottom;
    private int mx, my;

    private TestMenuScreen(TestMenuPayload menu) {
        super(Component.literal("Test menu"));
        this.menu = menu;
    }

    public static void show(TestMenuPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TestMenuScreen s) s.menu = msg;
        else if (!msg.refresh()) {
            TestMenuScreen s = new TestMenuScreen(msg);
            if (!msg.current().isEmpty()) s.choose(msg.current());
            else if (s.guide().isEmpty() && s.tool().isEmpty())
                msg.guides().stream().filter(g -> known(g).filter(k -> !TestMarks.done(k)).isPresent()).findFirst().or(() -> msg.guides().stream().findFirst()).ifPresent(g -> s.choose(g.id()));
            mc.setScreen(s);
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
        box = new EditBox(font, 13, 9, listWidth() - 8, 10, Component.literal("Search"));
        box.setBordered(false);
        box.setTextColor(WHITE & 0xFFFFFF);
        box.setHint(Component.literal("Search...").withStyle(Style.EMPTY.withColor(0xA8957A)));
        box.setMaxLength(24);
        box.setValue(search);
        box.setResponder(v -> {
            if (v.equals(search)) return;
            search = v;
            scroll = 0;
            asked = "";
        });
        addWidget(box);
    }

    private boolean small() { return width < 400; }

    private int listWidth() { return small() ? 100 : 122; }

    /** The chosen test, unless a tool is. */
    private Optional<Guide> guide() { return menu.guides().stream().filter(g -> g.id().equals(chosen)).findFirst(); }

    private Optional<Tab> tool() { return menu.tabs().stream().filter(t -> t.title().equals(chosen)).findFirst(); }

    /** The test as this game knows it, which is what the marks go by. Empty for one that only the server has. */
    private static Optional<TestGuides.Guide> known(Guide g) { return TestGuides.byId(g.id()); }

    /** Shows a test, by its id, or a tool, by its title. */
    void choose(String what) {
        chosen = what;
        open = guide().map(Guide::group).orElse(""); // a tool closes the group, so all the tools are in sight
        scroll = 0;
        asked = "";
        if (box != null) {
            box.setValue("");
            setFocused(null);
        }
    }

    /** Types into the search box, for the unattended pictures. */
    void search(String words) { box.setValue(words); }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- drawing ------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0xA8120B08);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        this.mx = mx;
        this.my = my;
        hits.clear();
        tip = "";
        int w = listWidth(), x = w + 26, wide = width - x - 9;
        g.fill(0, 0, w + 16, height, 0x6B100A07);
        half(g, (w + 16) * 2, 0, 1, height * 2, RULE);
        g.fill(9, 6, 9 + w, 19, 0xBF0C0704);
        half(g, 18, 38, w * 2, 1, 0xFF8D765A);
        box.render(g, mx, my, pt);

        clip(g, TOP - 2, height - 3);
        long lines = menu.guides().stream().map(Guide::group).distinct().count() + menu.guides().stream().filter(q -> q.group().equals(open)).count() + menu.tabs().size();
        row = lines * 12 + 8 > clipBottom - clipTop ? 11 : 12;
        listScroll = Math.clamp(listScroll, 0, Math.max(0, listTall - (clipBottom - clipTop)));
        listTall = list(g, 9, TOP - listScroll, w) - (TOP - listScroll) + 2;
        bar(g, w + 13, listScroll, listTall);
        g.disableScissor();

        int foot = height - 38;
        clip(g, 0, foot);
        scroll = Math.clamp(scroll, 0, Math.max(0, tall - foot));
        int y = 9 - scroll;
        y = !search.isBlank() ? found(g, x, y, wide) : tool().isPresent() ? tool(g, tool().get(), x, y, wide) : guide().isPresent() ? test(g, guide().get(), x, y, wide) : y;
        tall = y + scroll + 2;
        bar(g, width - 4, scroll, tall);
        g.disableScissor();

        clipTop = foot;
        clipBottom = height;
        always(g, x, wide);
        if (!tip.isEmpty()) say(g, font, Tidepool.fit(font, tip, wide), x, height - 36, SOFT);
    }

    private void clip(GuiGraphics g, int top, int bottom) {
        clipTop = top;
        clipBottom = bottom;
        g.enableScissor(0, top, width, bottom);
    }

    /** A thin bar that shows how far down a list is, if it doesn't fit. */
    private void bar(GuiGraphics g, int x, int at, int tall) {
        int h = clipBottom - clipTop;
        if (tall <= h) return;
        int bar = Math.max(12, h * h / tall);
        int y = clipTop + (h - bar) * at / (tall - h);
        g.fill(x, y, x + 1, y + bar, GOLD);
    }

    private int list(GuiGraphics g, int x, int y, int w) {
        String group = "";
        for (Guide q : menu.guides()) {
            if (!q.group().equals(group)) {
                group = q.group();
                String name = group;
                List<Guide> all = menu.guides().stream().filter(o -> o.group().equals(name)).toList();
                long done = all.stream().filter(o -> known(o).filter(TestMarks::done).isPresent()).count();
                boolean hot = press(x, y - 2, w, row, () -> open = open.equals(name) ? "" : name);
                say(g, font, name, x, y, hot || open.equals(name) ? WHITE : SOFT);
                String count = done + "/" + all.size();
                say(g, font, count, x + w - font.width(count), y, done == 0 ? DIM : OK);
                y += row;
            }
            if (!group.equals(open)) continue;
            row(g, q.title(), x, y, w, q.id(), 6);
            int right = x + w - 8, at = y;
            known(q).ifPresent(k -> {
                if (TestMarks.anyBroken(k)) cross(g, right, at + 1);
                else if (TestMarks.done(k)) tick(g, right, at + 1);
            });
            y += row;
        }
        half(g, x * 2, y * 2 + 3, w * 2, 1, RULE);
        y += 6;
        for (Tab t : menu.tabs()) {
            row(g, t.title(), x, y, w, t.title(), t.title().equals(chosen) ? 6 : 0);
            y += row;
        }
        return y;
    }

    private void row(GuiGraphics g, String title, int x, int y, int w, String what, int in) {
        boolean on = what.equals(chosen) && search.isBlank(), hot = press(x, y - 2, w, row, () -> choose(what));
        if (on) {
            g.fill(x, y - 2, x + w, y + row - 2, 0x38F0D08C);
            g.fill(x, y - 2, x + 1, y + row - 2, GOLD);
        } else if (hot) g.fill(x, y - 2, x + w, y + row - 2, 0x20F0D08C);
        say(g, font, Tidepool.fit(font, title, w - in - 12), x + in, y, on ? LIT : in > 0 || hot ? WHITE : SOFT);
    }

    // ---- a test -------------------------------------------------------------------------------------------------

    private int test(GuiGraphics g, Guide q, int x, int y, int w) {
        title(g, q.title(), x, y);
        y = text(g, q.about().get(0), x, y + 15, w, SOFT) + 3;
        if (!small()) y = text(g, "You start with: " + q.about().get(1), x, y, w, SOFT) + 5;
        List<Button> starts = q.buttons().stream().filter(b -> b.command().startsWith(TRY)).toList(), rest = q.buttons().stream().filter(b -> !b.command().startsWith(TRY)).toList();
        int at = x;
        for (int i = 0; i < starts.size(); i++) {
            Button b = starts.get(i);
            int wide = Math.max(font.width(b.label()), font.width(AGAIN)) + 12, down = i == 0 ? 0 : 1;
            if (at > x && at + wide > x + w) {
                at = x;
                y += 19;
            }
            button(g, b, at, y + down, wide, i == 0 ? 17 : BUTTON, i == 0);
            at += wide + 6;
        }
        y += small() ? 23 : 27;
        TestGuides.Guide k = known(q).orElse(null);
        y = k == null ? plain(g, q, x, y, w) : steps(g, k, x, y, w);
        List<Button> last = new ArrayList<>(rest);
        if (k != null && TestMarks.anyBroken(k)) last.add(0, new Button("Write bug report", REPORT, "A file with what you marked as broken, and everything about where you are", Kind.CLOSE, false));
        return flow(g, last, x, y + 4, w);
    }

    /** The steps: those done with their mark, the one to do now in full with its two buttons, and what comes after. */
    private int steps(GuiGraphics g, TestGuides.Guide k, int x, int y, int w) {
        int now = TestMarks.now(k);
        for (int i = 0; i < k.steps().size(); i++) {
            TestGuides.Step s = k.steps().get(i);
            int n = i;
            if (i == now) {
                int h = (lines(font, s.action(), w - 20).size() + lines(font, s.expect(), w - 20).size()) * TEXT + 25;
                g.fill(x - 4, y - 3, x + w + 4, y - 3 + h, 0x800C0704);
                g.fill(x - 4, y - 3, x - 3, y - 3 + h, GOLD);
                say(g, font, String.valueOf(i + 1), x + 2, y, GOLD);
                y = text(g, s.action(), x + 14, y, w - 20, WHITE);
                y = text(g, s.expect(), x + 14, y + 1, w - 20, EXPECT) + 2;
                int a = font.width("Works") + 12, b = font.width("Broken") + 12;
                small(g, "Works", x + 14, y, a, () -> TestMarks.mark(k, n, true), "It did what the blue line says");
                small(g, "Broken", x + 18 + a, y, b, () -> TestMarks.mark(k, n, false), "It didn't. The step goes into the bug report");
                y += 22;
                continue;
            }
            boolean marked = TestMarks.marked(k, i);
            if (TestMarks.works(k, i)) tick(g, x, y + 1);
            else if (marked) cross(g, x, y + 1);
            else say(g, font, String.valueOf(i + 1), x + 2, y, DIM);
            boolean hot = marked && press(x, y - 2, w, 13, () -> TestMarks.unmark(k, n));
            if (hot) tip = "Click to take the mark away and do this step again";
            say(g, font, Tidepool.fit(font, s.action(), w - 16), x + 14, y, hot ? WHITE : marked ? 0xFFB7A888 : SOFT);
            y += 13;
        }
        return y;
    }

    /** The steps of a test that only the server knows: they can be read but not marked. */
    private int plain(GuiGraphics g, Guide q, int x, int y, int w) {
        int n = 1;
        for (TestMenuPayload.Step s : q.steps()) {
            say(g, font, String.valueOf(n++), x + 2, y, GOLD);
            y = text(g, s.action(), x + 14, y, w - 16, WHITE);
            y = text(g, s.expect(), x + 14, y, w - 16, EXPECT) + 3;
        }
        return y;
    }

    // ---- the tools ----------------------------------------------------------------------------------------------

    private int tool(GuiGraphics g, Tab t, int x, int y, int w) {
        title(g, t.title(), x, y);
        y = text(g, TOOLS.getOrDefault(t.title(), "Press a button and it happens to you."), x, y + 15, w, SOFT) + 6;
        return sections(g, t.sections(), x, y, w);
    }

    private int sections(GuiGraphics g, List<Section> sections, int x, int y, int w) {
        int columns = Math.clamp(w / 76, 2, 4), wide = (w - 4 * (columns - 1)) / columns;
        for (Section s : sections) {
            if (s.buttons().isEmpty()) continue;
            say(g, font, Tidepool.fit(font, s.title(), w), x, y, GOLD);
            y += 12;
            for (int i = 0; i < s.buttons().size(); i++) button(g, s.buttons().get(i), x + i % columns * (wide + 4), y + i / columns * 17, wide, BUTTON, false);
            y += (s.buttons().size() + columns - 1) / columns * 17 + 5;
        }
        return y;
    }

    /** What has the words that are searched for: tests by their words, and every tool's buttons. */
    private int found(GuiGraphics g, int x, int y, int w) {
        String want = search.strip().toLowerCase(Locale.ROOT);
        title(g, "Search", x, y);
        y += 18;
        List<Guide> tests = menu.guides().stream().filter(q -> (q.title() + " " + String.join(" ", q.about())).toLowerCase(Locale.ROOT).contains(want)).toList();
        if (!tests.isEmpty()) {
            say(g, font, "Tests", x, y, GOLD);
            y += 12;
            for (Guide q : tests) {
                boolean hot = press(x, y - 2, w, row, () -> choose(q.id()));
                if (hot) g.fill(x, y - 2, x + w, y + row - 2, 0x20F0D08C);
                say(g, font, Tidepool.fit(font, q.title(), w), x + 6, y, WHITE);
                int from = x + 12 + font.width(q.title());
                if (from < x + w - 40) say(g, font, Tidepool.fit(font, q.about().get(0), x + w - from), from, y, DIM);
                y += row;
            }
            y += 5;
        }
        List<Section> out = new ArrayList<>();
        for (Tab t : menu.tabs()) for (Section s : t.sections()) {
            boolean all = (t.title() + " " + s.title()).toLowerCase(Locale.ROOT).contains(want);
            List<Button> some = s.buttons().stream().filter(b -> all || (b.label() + " " + b.tip()).toLowerCase(Locale.ROOT).contains(want)).toList();
            if (!some.isEmpty()) out.add(new Section(t.title() + ": " + s.title(), some));
        }
        if (tests.isEmpty() && out.isEmpty()) return text(g, "Nothing here has those words. Try a shorter one.", x, y, w, SOFT);
        return sections(g, out, x, y, w);
    }

    /** The buttons that are there whatever is chosen. */
    private void always(GuiGraphics g, int x, int w) {
        List<Button> all = menu.always();
        half(g, x * 2, (height - 26) * 2, w * 2, 1, RULE);
        if (all.isEmpty()) return;
        int gaps = 4 * (all.size() - 1), most = (w - gaps) / all.size(), need = gaps;
        boolean little = small();
        for (Button b : all) need += font.width(little ? SHORT.getOrDefault(b.label(), b.label()) : b.label()) + 12;
        for (Button b : all) {
            Button q = little ? new Button(SHORT.getOrDefault(b.label(), b.label()), b.command(), b.tip(), b.kind(), b.on()) : b;
            int wide = need > w ? most : font.width(q.label()) + 12;
            button(g, q, x, height - 21, wide, BUTTON, false);
            x += wide + 4;
        }
    }

    // ---- pieces -------------------------------------------------------------------------------------------------

    /** Buttons in a row, as wide as their words, going on to the next line. */
    private int flow(GuiGraphics g, List<Button> buttons, int x, int y, int w) {
        int at = x;
        for (Button b : buttons) {
            int wide = Math.min(w, font.width(b.label()) + 12);
            if (at > x && at + wide > x + w) {
                at = x;
                y += 17;
            }
            button(g, b, at, y, wide, BUTTON, false);
            at += wide + 4;
        }
        return buttons.isEmpty() ? y : y + 17;
    }

    private void button(GuiGraphics g, Button b, int x, int y, int w, int h, boolean main) {
        boolean asks = asked.equals(b.command()), hot = press(x, y, w, h, () -> press(b));
        if (hot) tip = b.tip();
        face(g, asks ? AGAIN : b.label(), x, y, w, h, main && !asks, asks || b.on(), hot);
    }

    private void small(GuiGraphics g, String label, int x, int y, int w, Runnable press, String about) {
        boolean hot = press(x, y, w, 13, press);
        if (hot) tip = about;
        face(g, label, x, y, w, 13, false, false, hot);
    }

    private void face(GuiGraphics g, String label, int x, int y, int w, int h, boolean main, boolean on, boolean hot) {
        int rim = main ? 0xFFC8B18A : on ? GOLD : hot ? 0xFFEADCB8 : 0xFF8D765A, body = main ? hot ? 0xFFFFF6DC : 0xFFEADCB8 : on ? 0xFF4E3413 : hot ? 0xFF3A271B : 0xFF1C120D;
        int l = x * 2, t = y * 2, b = t + h * 2;
        half(g, l, t - 1, w * 2, h * 2 + 2, LINE);
        half(g, l - 1, t, w * 2 + 2, h * 2, LINE);
        half(g, l + 1, t, w * 2 - 2, h * 2, rim);
        half(g, l, t + 1, w * 2, h * 2 - 2, rim);
        half(g, l + 1, t + 1, w * 2 - 2, h * 2 - 2, body);
        if (main) {
            half(g, l + 1, t, w * 2 - 2, 2, WHITE);
            half(g, l + 1, b - 3, w * 2 - 2, 3, 0xFFC8B18A);
        }
        String s = Tidepool.fit(font, label, w - 4);
        int tx = x + (w - font.width(s) + 1) / 2, ty = y + (h - 7) / 2;
        if (main) g.drawString(font, s, tx, ty, INK, false);
        else say(g, font, s, tx, ty, on ? LIT : WHITE);
    }

    /** Notes a place that can be pressed, as far as it is in sight. Whether the pointer is on it. */
    private boolean press(int x, int y, int w, int h, Runnable press) {
        int top = Math.max(y, clipTop), bottom = Math.min(y + h, clipBottom);
        if (bottom <= top) return false;
        Hit hit = new Hit(x, top, w, bottom - top, press);
        hits.add(hit);
        return hit.at(mx, my);
    }

    private void title(GuiGraphics g, String s, int x, int y) {
        outlined(g, font, Tidepool.title(s), x, y, WHITE);
    }

    static List<String> lines(Font font, String s, int w) {
        return font.getSplitter().splitLines(s, w, Style.EMPTY).stream().map(l -> l.getString()).toList();
    }

    private int text(GuiGraphics g, String s, int x, int y, int w, int colour) {
        for (String l : lines(font, s, w)) {
            say(g, font, l, x, y, colour);
            y += TEXT;
        }
        return y;
    }

    /** Fills a box given in half pixels. */
    private static void half(GuiGraphics g, int x, int y, int w, int h, int colour) {
        g.pose().pushPose();
        g.pose().scale(0.5f, 0.5f, 1);
        g.fill(x, y, x + w, y + h, colour);
        g.pose().popPose();
    }

    private static final float[][] ROUND = {{-0.5f, 0}, {0.5f, 0}, {0, -0.5f}, {0, 0.5f}, {0.5f, 0.5f}, {-0.5f, 0.5f}, {0, 1}, {0.5f, 1}};

    /** Text with a thin dark line round it, which reads on anything. */
    static void say(GuiGraphics g, Font font, String s, int x, int y, int colour) {
        outlined(g, font, Component.literal(s), x, y, colour);
    }

    private static void outlined(GuiGraphics g, Font font, Component s, int x, int y, int colour) {
        for (float[] o : ROUND) {
            g.pose().pushPose();
            g.pose().translate(x + o[0], y + o[1], 0);
            g.drawString(font, s, 0, 0, LINE, false);
            g.pose().popPose();
        }
        g.drawString(font, s, x, y, colour, false);
    }

    private static final String[] TICK = {".......#", "......##", "#....##.", "##..##..", ".####...", "..##...."}, CROSS = {"#....#", "##..##", ".####.", "..##..", ".####.", "##..##", "#....#"};

    private static void tick(GuiGraphics g, int x, int y) { dots(g, TICK, x, y, OK); }

    private static void cross(GuiGraphics g, int x, int y) { dots(g, CROSS, x, y, BAD); }

    private static void dots(GuiGraphics g, String[] rows, int x, int y, int colour) {
        for (int pass = 0; pass < 2; pass++) for (int j = 0; j < rows.length; j++) for (int i = 0; i < rows[j].length(); i++) {
            if (rows[j].charAt(i) != '#') continue;
            if (pass == 0) half(g, x * 2 + i, y * 2 + 1 + j, 3, 3, LINE);
            else half(g, x * 2 + i + 1, y * 2 + j + 2, 1, 1, colour);
        }
    }

    // ---- pressing -----------------------------------------------------------------------------------------------

    @Override
    public void busy(Places to) {
        for (Hit h : hits) to.gui(h.x(), h.y(), h.w(), h.h());
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        setFocused(null);
        if (super.mouseClicked(mx, my, button)) return true;
        for (Hit h : List.copyOf(hits)) if (h.at(mx, my)) {
            Tidepool.click();
            h.press().run();
            return true;
        }
        asked = "";
        return false;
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
        if (b.command().startsWith(TRY)) guide().flatMap(TestMenuScreen::known).filter(TestMarks::done).ifPresent(TestMarks::again); // started again: from its first step
        if (b.command().equals(REPORT)) TestMarks.tellAll();
        var connection = minecraft.player.connection;
        if (b.kind() != Kind.STAY) onClose(); // first, so a screen the command opens isn't closed again
        connection.sendCommand(b.command());
        if (b.kind() == Kind.STAY) connection.sendCommand("primordia test refresh");
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int by = -(int) Math.signum(dy) * 20;
        if (mx < listWidth() + 16) listScroll += by; // held to what there is when it is drawn
        else scroll += by;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (box.isFocused()) { // the menu's own key is a letter there
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                setFocused(null);
                box.setValue("");
                return true;
            }
            return box.keyPressed(key, scan, mods) || super.keyPressed(key, scan, mods);
        }
        if (key == GLFW.GLFW_KEY_F && hasControlDown()) {
            setFocused(box);
            return true;
        }
        if (PlayerFormClient.TEST_MENU.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
