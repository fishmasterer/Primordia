package dev.primordia.neoforge.client;

import dev.primordia.core.look.FaceInput;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.nest.NestWork;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.client.ui.WorkPips;
import dev.primordia.neoforge.network.NestActionPayload;
import dev.primordia.neoforge.network.NestWorkPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import dev.primordia.neoforge.network.OpenWorkPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.primordia.neoforge.client.NestFrame.CARD_TITLE;
import static dev.primordia.neoforge.client.NestFrame.T;

/**
 * The Nest's Work tab (Nest system design, mockups v4). Left: the seven roles, who has each and what they are doing or
 * why they wait; roles the level hasn't opened are locked. Under them the Auto switch. Right: the picked role, who is
 * doing it, and who else could, best first, from the Nest, the pack nearby and storage, each with one button.
 */
public class NestWorkScreen extends Screen {
    private OpenWorkPayload view;
    /** The role shown on the right; kept while the game runs. */
    private static String picked = Roles.GUARD;
    private int scroll;

    private static final int ROWS_W = 188, ROW_H = 21, PITCH = 23, CARD_X = 204, CARD_W = 186, CARD_H = 162, LIST_Y = 52, LAND_H = 19, WHO_H = 23, HEAD_H = 11, BUTTONS = 4;
    private final TidepoolButton[] buttons = new TidepoolButton[BUTTONS];
    private TidepoolButton makeHome;
    private final Map<UUID, Map<String, NestRoles.Rating>> rated = new HashMap<>();

    /** One line of the card's list: a heading ({@code row} null) or a creature. */
    private record Line(String heading, Row row, boolean doing) {
        int h() { return row == null ? HEAD_H : WHO_H; }
    }

    private List<Line> lines = List.of();

    public NestWorkScreen(OpenWorkPayload view) {
        super(Component.literal("Work"));
        this.view = view;
    }

    static void open(OpenWorkPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof NestWorkScreen s && s.view.pos().equals(msg.pos())) {
            s.view = msg;
            s.rated.clear();
            s.list();
        } else mc.setScreen(new NestWorkScreen(msg));
    }

    private Tidepool.Rect frame() {
        return NestFrame.frame(width, height);
    }

    private int top() {
        return frame().y() + NestFrame.TOP;
    }

    private Tidepool.Rect roleRow(int i) {
        return new Tidepool.Rect(frame().x() + 10, top() + i * PITCH, ROWS_W, ROW_H);
    }

    private Tidepool.Rect autoSwitch() {
        return new Tidepool.Rect(frame().x() + 10, top() + NestRoles.ALL.size() * PITCH + 4, 26, 13);
    }

    private Tidepool.Rect roleCard() {
        return new Tidepool.Rect(frame().x() + CARD_X, top(), CARD_W, CARD_H);
    }

    private Map<String, NestRoles.Rating> ratings(Row r) {
        return rated.computeIfAbsent(r.id(), id -> r.ratings());
    }

    private int pips(Row r) {
        NestRoles.Rating x = ratings(r).get(picked);
        return x == null ? 0 : x.pips();
    }

    private boolean open(String role) {
        return NestWork.open(view.shell().level()).contains(role);
    }

    private boolean does(Row r, String role) {
        return r.place() == OpenCreaturesPayload.NEST && r.role().equals(role);
    }

    /** Works out the card's list for the picked role: who does it, then who could, best first. */
    private void list() {
        List<Line> out = new ArrayList<>();
        List<Row> doing = view.rows().stream().filter(r -> does(r, picked)).toList();
        List<Row> could = NestRoles.bestAt(view.rows().stream().filter(r -> !does(r, picked) && pips(r) > 0).toList(), this::ratings, picked);
        if (!doing.isEmpty()) out.add(new Line(Tidepool.tr("nest.work.doing"), null, false));
        for (Row r : doing) out.add(new Line("", r, true));
        if (!could.isEmpty()) out.add(new Line(Tidepool.tr("nest.work.could"), null, false));
        for (Row r : could) out.add(new Line("", r, false));
        lines = out;
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
    }

    /** What the land gives the picked role; null for a role that brings nothing in. */
    private List<String> gives() {
        return view.ground().gives().get(picked);
    }

    /** Where the list starts: lower when the card says what the land gives. */
    private int listY() {
        return LIST_Y + (gives() == null ? 0 : LAND_H);
    }

    /** How many lines fit from line {@code from} on. */
    private int fits(int from) {
        int y = listY(), n = 0;
        while (from + n < lines.size() && y + lines.get(from + n).h() <= CARD_H - 4) y += lines.get(from + n++).h();
        return n;
    }

    private int maxScroll() {
        int s = 0;
        while (s < lines.size() && s + fits(s) < lines.size()) s++;
        return s;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        NestFrame.camp = view.shell().camp();
        NestFrame.at(view.pos());
        for (var b : NestFrame.buttons(font, frame(), NestFrame.TAB_WORK, view.pos())) addRenderableWidget(b);
        Tidepool.Rect c = roleCard();
        for (int i = 0; i < BUTTONS; i++) {
            final int slot = i;
            buttons[i] = addRenderableWidget(TidepoolButton.of(Component.empty(), b -> press(slot), c.right() - 8 - 44, 0, 44, 16).theme(T));
        }
        Tidepool.Rect mh = NestFrame.makeHome(frame());
        makeHome = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.make_home")),
                b -> PacketDistributor.sendToServer(new NestActionPayload(view.pos(), NestActionPayload.MAKE_HOME)), mh.x(), mh.y(), mh.w(), mh.h()).theme(Theme.NEST_NIGHT));
        list();
    }

    /** The creatures shown now, top to bottom: button {@code i} is the {@code i}th one's. */
    private List<Line> shownCreatures() {
        return lines.subList(scroll, scroll + fits(scroll)).stream().filter(l -> l.row() != null).toList();
    }

    private void press(int slot) {
        List<Line> shown = shownCreatures();
        if (slot >= shown.size()) return;
        Line l = shown.get(slot);
        boolean unpin = l.doing() && pinned(l.row());
        PacketDistributor.sendToServer(new NestWorkPayload(view.pos(), l.row().id(), l.row().place(), unpin ? "" : picked));
    }

    private boolean pinned(Row r) {
        return view.worker(r.id()).map(OpenWorkPayload.Worker::pinned).orElse(false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Drawn first in render, under the panel.
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        NestFrame.camp = view.shell().camp();
        NestFrame.at(view.pos());
        if (NestFrame.clickTab(font, frame(), mx, my, NestFrame.TAB_WORK, view.pos())) return true;
        for (int i = 0; i < NestRoles.ALL.size(); i++) {
            if (!roleRow(i).contains(mx, my)) continue;
            picked = NestRoles.ALL.get(i);
            scroll = 0;
            list();
            Tidepool.click();
            return true;
        }
        if (view.owner() && autoSwitch().contains(mx, my)) {
            Tidepool.click();
            PacketDistributor.sendToServer(NestWorkPayload.auto(view.pos(), !view.auto()));
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (!roleCard().contains(mx, my)) return super.mouseScrolled(mx, my, dx, dy);
        scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(dy)));
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
        Tidepool.Rect f = frame();
        NestFrame.camp = view.shell().camp();
        NestFrame.at(view.pos());
        makeHome.visible = view.owner() && !view.shell().home();
        NestFrame.draw(g, font, f, view.shell().ownerName(), NestFrame.TAB_WORK, view.shell().home(), mouseX, mouseY);
        for (int i = 0; i < NestRoles.ALL.size(); i++) drawRole(g, i, mouseX, mouseY);
        drawAuto(g);
        drawCard(g);
        super.render(g, mouseX, mouseY, partialTick);
        if (makeHome.visible && makeHome.isMouseOver(mouseX, mouseY)) NestFrame.makeHomeTip(g, font, mouseX, mouseY, width, height);
    }

    private void drawRole(GuiGraphics g, int i, int mouseX, int mouseY) {
        String role = NestRoles.ALL.get(i);
        Tidepool.Rect r = roleRow(i);
        boolean open = open(role);
        NestFrame.slate(g, r.x(), r.y(), r.w(), r.h(), role.equals(picked) || r.contains(mouseX, mouseY), !open);
        NestFrame.medal(g, role, r.x() + 5, r.y() + 3, !open);
        g.drawString(font, WorkPips.name(role), r.x() + 25, r.y() + 7, open ? T.text() : 0xFF6F878C, false);
        int x = r.x() + 72;
        if (!open) {
            g.drawString(font, Tidepool.tr("nest.work.locked", NestRoles.opensAt(role)), x, r.y() + 7, NestFrame.FAINT, false);
            Tidepool.icon(g, "lock", r.right() - 16, r.y() + 6);
            return;
        }
        List<Row> doing = view.rows().stream().filter(c -> does(c, role)).toList();
        if (doing.isEmpty()) {
            String s = role.equals(Roles.HUNTER) && nobodyCan(role) ? "nest.work.needs_meat" : role.equals(Roles.BUILDER) && nobodyCan(role) ? "nest.work.needs_arms" : "nest.work.nobody";
            g.drawString(font, Tidepool.tr(s), x, r.y() + 7, s.equals("nest.work.nobody") ? NestFrame.FAINT : NestFrame.ALERT_TEXT, false);
            return;
        }
        int shown = Math.min(doing.size(), 4);
        for (int k = 0; k < shown; k++) {
            NestFrame.well(g, x, r.y() + 3, 16, 15, false);
            portrait(g, doing.get(k), x + 1, r.y() + 4, x + 15, r.y() + 17);
            x += 18;
        }
        boolean[] waits = {false};
        String note = doing.size() == 1 ? note(doing.get(0), waits) : doing.size() > shown ? "+" + (doing.size() - shown) : "";
        g.drawString(font, Tidepool.fit(font, note, r.right() - 5 - x - 2), x + 2, r.y() + 7, waits[0] ? NestFrame.ALERT_TEXT : NestFrame.SOFT, false);
    }

    /** No resident's body can do {@code role}. */
    private boolean nobodyCan(String role) {
        return view.rows().stream().noneMatch(r -> r.place() == OpenCreaturesPayload.NEST && ratings(r).containsKey(role) && ratings(r).get(role).pips() > 0);
    }

    /** What a resident is doing, or why it waits ({@code waits[0]}); "away" when it isn't loaded. */
    private String note(Row r, boolean[] waits) {
        var w = view.worker(r.id()).orElse(null);
        if (w == null) return "";
        if (!w.reason().isEmpty()) {
            waits[0] = true;
            return TotemScreen.reasonText(w.reason());
        }
        return !w.task().isEmpty() ? Tidepool.tr("jobs.task." + w.task()) : r.here() ? Tidepool.tr("jobs.between") : Tidepool.tr("creatures.away");
    }

    private void drawAuto(GuiGraphics g) {
        if (!view.owner()) return;
        Tidepool.Rect s = autoSwitch();
        boolean on = view.auto();
        g.fill(s.x() + 1, s.y(), s.right() - 1, s.bottom(), on ? NestFrame.GOOD : 0xFF24404B);
        g.fill(s.x(), s.y() + 1, s.right(), s.bottom() - 1, on ? NestFrame.GOOD : 0xFF24404B);
        g.fill(s.x() + 1, s.y() + 1, s.right() - 1, s.bottom() - 1, on ? NestFrame.MOSS : 0xFF16262E);
        int kx = on ? s.right() - 12 : s.x() + 1;
        g.fill(kx, s.y() + 1, kx + 11, s.bottom() - 1, T.text());
        g.drawString(font, Tidepool.tr("nest.work.auto"), s.right() + 5, s.y() + 3, T.text(), false);
        g.drawString(font, Tidepool.tr(on ? "nest.work.auto_on" : "nest.work.auto_off"), s.right() + 10 + font.width(Tidepool.tr("nest.work.auto")), s.y() + 3, T.muted(), false);
    }

    private void drawCard(GuiGraphics g) {
        Tidepool.Rect c = roleCard();
        for (TidepoolButton b : buttons) b.visible = false;
        NestFrame.card(g, c.x(), c.y(), c.w(), c.h(), false);
        NestFrame.medal(g, picked, c.x() + 8, c.y() + 7, false);
        g.drawString(font, Tidepool.title(WorkPips.name(picked)), c.x() + 28, c.y() + 10, CARD_TITLE, false);
        boolean open = open(picked);
        long working = view.rows().stream().filter(r -> does(r, picked)).count();
        if (open) Tidepool.right(g, font, Tidepool.tr("nest.work.count", working), c.right() - 8, c.y() + 10, T.cardMuted(), false);
        else Tidepool.right(g, font, Tidepool.tr("nest.work.locked", NestRoles.opensAt(picked)), c.right() - 8, c.y() + 10, NestFrame.RUST, false);
        NestFrame.wrapped(g, font, Tidepool.tr("nest.work.does." + picked, picked.equals(Roles.HUNTER) ? view.radius() + NestWork.HUNT_BEYOND : view.radius()),
                c.x() + 8, c.y() + 25, c.w() - 16, T.cardText());
        List<String> gives = gives();
        if (gives != null) {
            String s = Tidepool.tr(gives.isEmpty() ? "nest.work.land_none" : "nest.work.land");
            g.drawString(font, s, c.x() + 8, c.y() + 52, gives.isEmpty() ? NestFrame.RUST : T.cardMuted(), false);
            int x = c.x() + 14 + font.width(s);
            for (String id : gives) {
                NestFrame.portraitWell(g, x, c.y() + 47, 16, 16);
                NestFrame.smallItem(g, new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                        net.minecraft.resources.ResourceLocation.parse(id))), x + 1, c.y() + 48, 14);
                x += 18;
            }
        }
        NestFrame.rule(g, c.x() + 8, c.y() + listY() - 5, c.w() - 16, true);
        if (lines.isEmpty()) {
            g.drawString(font, Tidepool.tr("nest.work.none_can"), c.x() + 8, c.y() + listY(), T.cardMuted(), false);
            return;
        }
        int y = c.y() + listY(), slot = 0, n = fits(scroll);
        for (Line l : lines.subList(scroll, scroll + n)) {
            if (l.row() == null) g.drawString(font, l.heading(), c.x() + 8, y, T.cardMuted(), false);
            else drawWho(g, c, l, y, buttons[slot++], open);
            y += l.h();
        }
        int more = lines.size() - scroll - n;
        g.drawString(font, more > 0 ? Tidepool.tr("nest.work.more", more) : Tidepool.tr("nest.work.pips"), c.x(), c.bottom() + 8, T.muted(), false);
    }

    private void drawWho(GuiGraphics g, Tidepool.Rect c, Line l, int y, TidepoolButton b, boolean open) {
        Row r = l.row();
        NestFrame.portraitWell(g, c.x() + 8, y, 22, 20);
        portrait(g, r, c.x() + 9, y + 1, c.x() + 29, y + 19);
        int right = c.right() - 8 - 44 - 4, px = right - WorkPips.W, room = px - 3 - (c.x() + 35);
        boolean[] waits = {false};
        String note = switch (r.place()) {
            case OpenCreaturesPayload.PACK -> Tidepool.tr("nest.work.in_pack");
            case OpenCreaturesPayload.STORAGE -> Tidepool.tr("creatures.in_storage");
            default -> l.doing() ? note(r, waits) : r.role().isEmpty() ? Tidepool.tr("nest.work.no_role") : Tidepool.tr("nest.work.now", WorkPips.name(r.role()));
        };
        g.drawString(font, Tidepool.fit(font, r.name(), room), c.x() + 35, y + 1, T.cardText(), false);
        g.drawString(font, Tidepool.fit(font, note, room), c.x() + 35, y + 11, waits[0] ? NestFrame.RUST : T.cardMuted(), false);
        WorkPips.draw(g, pips(r), px, y + 7, WorkPips.CARD_ON, WorkPips.CARD_OFF);
        if (!view.owner() || !open) return;
        boolean here = r.place() == OpenCreaturesPayload.NEST;
        b.visible = true;
        b.setY(y + 2);
        b.setMessage(Component.literal(Tidepool.tr(!here ? "nest.work.bring" : !l.doing() ? "nest.work.give" : pinned(r) ? "nest.work.pinned" : "nest.work.pin")));
        b.active = here || view.rows().stream().filter(o -> o.place() == OpenCreaturesPayload.NEST).count() < dev.primordia.core.nest.NestLevels.residents(view.shell().level());
        b.primary(!here && b.active);
        NestFrame.shadow(g, b);
    }

    private void portrait(GuiGraphics g, Row r, int x0, int y0, int x1, int y1) {
        r.genome().ifPresent(genome -> CreaturePortrait.draw(g, genome, x0, y0, x1, y1,
                CreaturePortrait.FRONT, 10, false, new FaceInput(0, 0, genome.name().hashCode(), false, true)));
    }
}
