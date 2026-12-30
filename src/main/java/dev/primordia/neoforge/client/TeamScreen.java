package dev.primordia.neoforge.client;

import dev.primordia.core.team.TeamRoster;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.TeamActionPayload;
import dev.primordia.neoforge.network.TeamInfoPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * The team menu (K, or from the Journal's Pack page): the team's name, its members with their level, state and
 * where they are, who leads, and whether teammates are labelled in the world. The leader can rename the team, pass
 * the lead and remove members (removing asks twice). The member list scrolls, so every button stays on screen
 * however large the GUI scale is.
 */
public class TeamScreen extends Screen implements Busy {
    /** The latest team the server sent, kept so the screen opens with something while it asks for an update. */
    static TeamInfoPayload last = TeamInfoPayload.NONE;

    /** The team menu is a camp hide with lacing and a painted band. */
    private static final Theme T = Theme.TRIBE;
    private static final int ROW = 28, CARD = 26, MINI_H = 14;
    private static final int DOWN = 0xFFA4301E;

    private Button leave, markers, rename;
    @Nullable private EditBox name;
    private int scroll;
    /** The member the leader clicked Remove on once; a second click removes them. */
    @Nullable private UUID armedKick;
    /** Leave was clicked once: the menu shows what leaving costs, and a second click leaves. */
    private boolean armedLeave;

    public TeamScreen() {
        super(Component.literal("Team"));
    }

    static void accept(TeamInfoPayload info) {
        last = info;
        if (net.minecraft.client.Minecraft.getInstance().screen instanceof TeamScreen s) s.refresh();
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, 300, 236);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        build(null);
        PacketDistributor.sendToServer(TeamActionPayload.refresh());
    }

    /** Lays the widgets out for the current team, keeping {@code typed} in the name box if given. */
    private void build(@Nullable String typed) {
        clearWidgets();
        Tidepool.Rect f = frame();
        int by = f.bottom() - 28;
        markers = addRenderableWidget(TidepoolButton.of(markerLabel(), b -> {
            TeammateMarkers.enabled = !TeammateMarkers.enabled;
            b.setMessage(Component.literal(markerLabel()));
        }, f.x() + 12, by, 130).theme(T));
        leave = addRenderableWidget(TidepoolButton.of(Tidepool.tr(armedLeave ? "team.leave_sure" : "team.leave"), b -> {
            if (!armedLeave) {
                // The first click only says what leaving costs.
                armedLeave = true;
                b.setMessage(Component.literal(Tidepool.tr("team.leave_sure")));
                return;
            }
            armedLeave = false;
            PacketDistributor.sendToServer(TeamActionPayload.leave());
            b.active = false;
        }, f.right() - 12 - 90, by, 90).theme(T));
        name = null;
        rename = null;
        if (last.inTeam() && last.youLead() && !last.scoreboard()) {
            int x = f.x() + 12, y = f.y() + 22, w = f.w() - 24 - 70;
            name = addRenderableWidget(new EditBox(font, x + 1, y + 1, w - 2, 14, Component.literal(Tidepool.tr("team.name_hint"))));
            name.setMaxLength(TeamRoster.MAX_NAME);
            name.setHint(Component.literal(Tidepool.tr("team.name_hint")));
            name.setValue(typed != null ? typed : last.name());
            rename = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("team.rename")), b -> submitName(),
                    x + w + 4, y, 66, 16).theme(T));
        }
        boolean inTeam = last.inTeam();
        leave.visible = leave.active = inTeam && !last.scoreboard();
        markers.visible = markers.active = inTeam;
    }

    private void refresh() {
        String typed = name != null && name.isFocused() ? name.getValue() : null;
        armedKick = null;
        armedLeave = false;
        build(typed);
        clampScroll();
    }

    private void submitName() {
        if (name == null) return;
        String clean = TeamRoster.cleanName(name.getValue());
        if (!clean.equals(last.name())) PacketDistributor.sendToServer(TeamActionPayload.rename(clean));
        name.setFocused(false);
        setFocused(null);
    }

    private static String markerLabel() {
        return Tidepool.tr(TeammateMarkers.enabled ? "team.markers_on" : "team.markers_off");
    }

    // ---- the member list ---------------------------------------------------------------------------------------

    /** Below the line saying who leads; for the leader that line sits under the name box, which ends 38 px down. */
    private int listTop() { return frame().y() + (name != null ? 54 : 38); }

    private int listBottom() { return frame().bottom() - 34; }

    private int visibleRows() { return Math.max(1, (listBottom() - listTop() + 2) / ROW); }

    private void clampScroll() {
        scroll = Math.max(0, Math.min(scroll, last.members().size() - visibleRows()));
    }

    /** Whether the leader's Lead and Remove buttons show on this row. */
    private boolean controls(TeamInfoPayload.Member m) {
        return last.youLead() && !last.scoreboard() && !m.self();
    }

    /** The leader's two buttons on a row: {x, y, w} for Lead, then for Remove. */
    private int[][] miniButtons(int x, int y, int w) {
        int removeW = 46, leadW = 40;
        int rx = x + w - 6 - removeW, lx = rx - 3 - leadW, my = y + (CARD - MINI_H) / 2;
        return new int[][] {{lx, my, leadW}, {rx, my, removeW}};
    }

    /** "Live here" on the row of a teammate whose town the viewer may make their home: {x, y, w}, left of the leader's buttons. */
    private int[] moveButton(TeamInfoPayload.Member m, int x, int y, int w) {
        int moveW = 52, my = y + (CARD - MINI_H) / 2;
        return new int[] {(controls(m) ? miniButtons(x, y, w)[0][0] - 3 : x + w - 6) - moveW, my, moveW};
    }

    @Override
    public void busy(Places to) {
        to.gui(frame());
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (armedLeave) {
            // A click anywhere else calls it off.
            armedLeave = false;
            if (leave != null) leave.setMessage(Component.literal(Tidepool.tr("team.leave")));
        }
        if (button != 0 || !last.inTeam()) return false;
        Tidepool.Rect f = frame();
        int x = f.x() + 12, w = f.w() - 24, y = listTop();
        var members = last.members();
        for (int i = scroll; i < members.size() && i < scroll + visibleRows(); i++, y += ROW) {
            var m = members.get(i);
            if (!m.move().isEmpty() && inside(mx, my, moveButton(m, x, y, w))) {
                Tidepool.click();
                PacketDistributor.sendToServer(TeamActionPayload.live(m.id()));
                return true;
            }
            if (!controls(m)) continue;
            int[][] b = miniButtons(x, y, w);
            if (inside(mx, my, b[0])) {
                Tidepool.click();
                // A guest's first button ends their guest time; the lead can be passed once they are a full member.
                PacketDistributor.sendToServer(m.guest() ? TeamActionPayload.trust(m.id()) : TeamActionPayload.promote(m.id()));
                return true;
            }
            if (inside(mx, my, b[1])) {
                Tidepool.click();
                if (m.id().equals(armedKick)) {
                    PacketDistributor.sendToServer(TeamActionPayload.kick(m.id()));
                    armedKick = null;
                } else armedKick = m.id();
                return true;
            }
        }
        armedKick = null;
        return false;
    }

    private static boolean inside(double mx, double my, int[] b) {
        return mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + MINI_H;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (sy != 0 && last.members().size() > visibleRows()) {
            scroll -= (int) Math.signum(sy);
            clampScroll();
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (name != null && name.isFocused() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            submitName();
            return true;
        }
        // K closes the menu again, unless you are typing a name.
        if ((name == null || !name.isFocused()) && PlayerFormClient.TEAM.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        String title = !last.inTeam() ? Tidepool.tr("team.title_none")
                : last.name().isEmpty() ? Tidepool.tr("team.title") : last.name();
        T.titlePlate(g, font, Tidepool.fit(font, title, f.w() - 60), f.cx(), f.y() + 4);
        int x = f.x() + 12, w = f.w() - 24;
        if (!last.inTeam()) {
            int y = f.y() + 24;
            Tidepool.glyphLarge(g, "team", f.cx() - 16, y);
            y += 38;
            String[] help = Tidepool.tr(last.scoreboard() ? "team.help_scoreboard" : "team.help").split("\n");
            for (String line : help) {
                if (y + 10 > f.bottom() - 8) break;
                Tidepool.centred(g, font, line, f.cx(), y, T.text(), false);
                y += 11;
            }
            for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
            return;
        }
        // Under the title: who leads and how full the team is (the leader sees the name box above this).
        String leaderName = last.members().stream().filter(TeamInfoPayload.Member::leader).map(TeamInfoPayload.Member::name).findFirst().orElse("");
        String count = Tidepool.tr("team.count", last.members().size(), last.maxSize());
        String sub = last.youLead() ? Tidepool.tr("team.you_lead") + "  ·  " + count
                : leaderName.isEmpty() ? count : Tidepool.tr("team.led_by", leaderName) + "  ·  " + count;
        Tidepool.centred(g, font, Tidepool.fit(font, sub, w), f.cx(), listTop() - 12, T.muted(), false);

        var members = last.members();
        int y = listTop();
        for (int i = scroll; i < members.size() && i < scroll + visibleRows(); i++, y += ROW)
            drawRow(g, members.get(i), x, y, w, mouseX, mouseY);
        if (members.size() > visibleRows()) {
            String more = Tidepool.tr("team.scroll", scroll + 1, Math.min(members.size(), scroll + visibleRows()), members.size());
            Tidepool.right(g, font, more, f.right() - 12, listBottom() - 2, T.muted(), false);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        if (!armedLeave && armedKick == null) for (int i = scroll, at = listTop(); i < members.size() && i < scroll + visibleRows(); i++, at += ROW)
            if (mouseY >= at && mouseY < at + CARD && mouseX >= x && mouseX < x + w - (controls(members.get(i)) ? 100 : 0) - (members.get(i).move().isEmpty() ? 0 : 58))
                T.tooltip(g, font, knows(members.get(i)), mouseX, mouseY, width, height);
        // Before leaving or removing: what it costs, by the pointer.
        if (armedLeave) members.stream().filter(TeamInfoPayload.Member::self).findFirst()
                .ifPresent(m -> loses(g, Tidepool.tr("team.leave_loses"), m.loses(), mouseX, mouseY));
        else if (armedKick != null) members.stream().filter(m -> m.id().equals(armedKick)).findFirst()
                .ifPresent(m -> loses(g, Tidepool.tr("team.remove_loses", m.name()), m.loses(), mouseX, mouseY));
    }

    /** What the team sees of somebody's skills: how far they have come in all, and what they are best at. */
    private static java.util.List<String> knows(TeamInfoPayload.Member m) {
        java.util.List<String> out = new java.util.ArrayList<>(java.util.List.of(m.name(), Tidepool.tr("status.level", m.level()), Tidepool.tr("team.skill_level", m.grown())));
        for (var s : m.best()) out.add(Tidepool.tr("skill." + s.skill().id()) + " " + s.level());
        return out;
    }

    /** A tooltip with a heading and what a teammate loses, a wrapped line each. */
    private void loses(GuiGraphics g, String heading, String lines, int mouseX, int mouseY) {
        if (lines.isEmpty()) return;
        java.util.List<net.minecraft.util.FormattedCharSequence> out = new java.util.ArrayList<>(font.split(Component.literal(heading), 210));
        for (String line : lines.split("\n")) out.addAll(font.split(Component.literal("- " + line), 210));
        g.renderTooltip(font, out, mouseX, mouseY);
    }

    private void drawRow(GuiGraphics g, TeamInfoPayload.Member m, int x, int y, int w, int mouseX, int mouseY) {
        if (m.self()) T.cardSelected(g, x, y, w, CARD);
        else T.card(g, x, y, w, CARD);
        Tidepool.medallion(g, x + 1, y + 1, m.downed());
        Tidepool.glyph(g, m.downed() ? "rapport" : "team", x + 5, y + 5);
        if (m.downed()) Tidepool.icon(g, "downed", x + 8, y + 8);
        Tidepool.medallionRim(g, x + 1, y + 1, m.downed());
        boolean buttons = controls(m), move = !m.move().isEmpty();
        int textW = (buttons ? w - 30 - 100 : w - 30 - 40) - (move ? 58 : 0);
        int nx = x + 30;
        if (m.leader()) {
            String crown = Tidepool.tr("team.leader_tag");
            nx += T.chip(g, font, nx, y + 2, crown, T.head()) + 3;
            textW -= font.width(crown) + 11;
        }
        String nameLine = m.name() + (m.self() ? " " + Tidepool.tr("team.you") : "");
        g.drawString(font, Tidepool.fit(font, nameLine, textW), nx, y + 4, m.downed() ? DOWN : T.cardText(), false);
        String lv = Tidepool.tr("level_short", m.level());
        String state = buttons ? m.state() + "  ·  " + lv : m.state();
        g.drawString(font, Tidepool.fit(font, state, (buttons ? w - 30 - 100 : w - 30 - 40) - (move ? 58 : 0)), x + 30, y + 15, m.downed() ? DOWN : T.cardMuted(), false);
        if (move) {
            int[] b = moveButton(m, x, y, w);
            mini(g, b, Tidepool.tr("team.live_here"), mouseX, mouseY, false);
            if (inside(mouseX, mouseY, b))
                g.renderTooltip(font, font.split(Component.literal(Tidepool.tr("team.live_here_tip", m.move())), 210), mouseX, mouseY);
        }
        if (!buttons) {
            if (!move) Tidepool.right(g, font, lv, x + w - 8, y + 10, T.head(), false);
            return;
        }
        int[][] b = miniButtons(x, y, w);
        mini(g, b[0], Tidepool.tr(m.guest() ? "team.trust" : "team.make_leader"), mouseX, mouseY, false);
        boolean armed = m.id().equals(armedKick);
        mini(g, b[1], Tidepool.tr(armed ? "team.remove_sure" : "team.remove"), mouseX, mouseY, armed);
    }

    private void mini(GuiGraphics g, int[] b, String label, int mouseX, int mouseY, boolean primary) {
        boolean hover = inside(mouseX, mouseY, b);
        T.button(g, b[0], b[1], b[2], MINI_H, hover ? 1 : 0, primary);
        String s = Tidepool.fit(font, label, b[2] - 4);
        Tidepool.centred(g, font, s, b[0] + b[2] / 2, b[1] + 3, T.buttonText(primary, true), false);
    }
}
