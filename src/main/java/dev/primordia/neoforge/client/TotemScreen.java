package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.OpenTotemPayload;
import dev.primordia.neoforge.network.TotemActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The Totem's screens, on the camp hide skin. Before founding: Found a tribe, with the founder body, what comes with
 * you and what changes, the trait from your play style and the tribe's name. After: the Totem screen with its Tribe and
 * Members tabs. Esc closes it, as vanilla container screens do.
 */
public class TotemScreen extends Screen {
    /** The camp's hide skin, or the town's when the screen was opened from a Town Hall tab. */
    private static Theme T = Theme.TRIBE;
    /** Opened from one of a Town Hall's tabs: the town's skin and tab row, showing Members and Jobs. */
    private final boolean town;
    private static final int W = 400, H = 226, TAB_H = 16;
    private static final String[] TABS = {"tribe", "members", "roles", "huts", "rivals"};
    /** A town's Army page, which a Totem has no tab for. */
    private static final int ROW_H = 18;
    /** The tabs after the Totem's own: its stores, and those of the Nest it stands on, in the Nest's order. */
    private static final String[] DOORS = {"nest", "creatures", "stores", "nests"};
    private static final int[] DOOR_ACTION = {TotemActionPayload.NEST, TotemActionPayload.CREATURES, TotemActionPayload.STORES, TotemActionPayload.NESTS};

    private int tabName(String key) {
        return font.width(Tidepool.tr("tribe.tab." + key));
    }
    /** The Roles, Huts and Rivals data, sent just before the screen opens. */
    public static dev.primordia.neoforge.network.TotemTabsPayload tabs = dev.primordia.neoforge.network.TotemTabsPayload.EMPTY;

    private OpenTotemPayload totem;
    private int tab;
    /** The Disband button was clicked once; the next click disbands. */
    private boolean confirmDisband;
    private EditBox name;
    /** The style picked on each hut card, by hut id; kept while the game runs. */
    private static final java.util.Map<String, Integer> STYLE = new java.util.HashMap<>();
    /** Hut cards shown at once; more kinds page with the arrows under the cards (five kinds since the density check). */
    private static final int HUTS_PER_PAGE = 3;
    private static int hutPage;

    /** Rival cards shown at once on the Rivals tab; five rivals since the density check, so they page. */
    private static final int RIVALS_PER_PAGE = 2;
    private static int rivalPage;

    /** The rival cards on the current page. */
    private java.util.List<dev.primordia.neoforge.network.TotemTabsPayload.Rival> shownRivals() {
        var all = tabs.rivals();
        int pages = Math.max(1, (all.size() + RIVALS_PER_PAGE - 1) / RIVALS_PER_PAGE);
        rivalPage = Math.floorMod(rivalPage, pages);
        return all.subList(rivalPage * RIVALS_PER_PAGE, Math.min(all.size(), rivalPage * RIVALS_PER_PAGE + RIVALS_PER_PAGE));
    }

    /** The hut cards on the current page. */
    private java.util.List<dev.primordia.neoforge.network.TotemTabsPayload.Hut> shownHuts() {
        var all = tabs.huts();
        int pages = Math.max(1, (all.size() + HUTS_PER_PAGE - 1) / HUTS_PER_PAGE);
        hutPage = Math.floorMod(hutPage, pages);
        return all.subList(hutPage * HUTS_PER_PAGE, Math.min(all.size(), hutPage * HUTS_PER_PAGE + HUTS_PER_PAGE));
    }

    private static int styleOf(dev.primordia.neoforge.network.TotemTabsPayload.Hut h) {
        int n = Math.max(1, h.styles().size());
        return Math.floorMod(STYLE.getOrDefault(h.hut(), 0), n);
    }

    public TotemScreen(OpenTotemPayload totem) {
        super(Component.literal("Totem"));
        this.totem = totem;
        this.town = TownTabs.on() && totem.founded();
        T = town ? TownTabs.T : Theme.TRIBE;
        if (town) {
            String asked = TownTabs.takeAsked();
            tab = asked.equals(dev.primordia.neoforge.civ.HallDoors.CITIZENS) ? 1 : asked.equals(dev.primordia.neoforge.civ.HallDoors.TRIBE) ? 0 : 2;
        }
        else if (tabs.jobsFirst()) tab = 2; // opened from a job board: straight to Jobs
    }

    /** Opens the screen, or refreshes it in place if it's already open for this Totem. */
    static void open(OpenTotemPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TotemScreen s && s.totem.pos().equals(msg.pos()) && s.totem.founded() == msg.founded()) {
            s.totem = msg;
            s.rebuildWidgets();
        } else {
            mc.setScreen(new TotemScreen(msg));
        }
    }

    /** A town's Jobs page: its crews, in place of the tribe's Jobs tab. */
    private final TownCrewsPage crews = new TownCrewsPage(this);

    /** A town's Army page. */

    /** A town's Citizens page: its friends and families, in place of the tribe's Members tab. One citizen's own page is the tribe's. */
    private final TownPeoplePage people = new TownPeoplePage(this);

    private boolean peopleShown() {
        return town && tab == 1 && selectedMember == null && TownCrewsPage.shown();
    }

    OpenTotemPayload totem() {
        return totem;
    }

    /** Opens one citizen's page: its skills, and the jobs it can be given. */
    void openMember(java.util.UUID id) {
        selectedMember = id;
        rebuildWidgets();
    }

    /** Hatches one more of your own kind, for its price. */
    void hatchButton(int x, int y, int w) {
        var hatch = add(TidepoolButton.tide(Component.literal(Tidepool.tr("tribe.hatch")), b -> send(TotemActionPayload.HATCH, ""))
                .bounds(x, y, w, Tidepool.BUTTON_H).theme(T).primary().build());
        hatch.active = totem.refusal().isEmpty();
        hatch.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(totem.refusal().isEmpty()
                ? Tidepool.tr("tribe.hatch_cost", totem.hatchFood(), totem.hatchDna(), totem.population(), totem.cap()) : totem.refusal())));
    }

    private boolean crewsShown() {
        return town && tab == 2 && TownCrewsPage.shown();
    }

    <W extends net.minecraft.client.gui.components.AbstractWidget> W add(W w) {
        return addRenderableWidget(w);
    }

    void rebuild() {
        rebuildWidgets();
    }

    Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    /** Where a tab's content starts: under the Totem's tabs, or under the way back to the town's sheet. */
    private int top(Tidepool.Rect f) {
        if (!town) return f.y() + 22 + TAB_H + 6;
        return f.y() + TownTabs.TOP;
    }

    /** The town's page this tab is: People's Citizens or Tribe, or Jobs. */
    private String townPage() {
        return tab == 1 ? dev.primordia.neoforge.civ.HallDoors.CITIZENS : tab == 0 ? dev.primordia.neoforge.civ.HallDoors.TRIBE : dev.primordia.neoforge.civ.HallDoors.JOBS;
    }

    void send(int action, String text) {
        PacketDistributor.sendToServer(new TotemActionPayload(totem.pos(), action, text == null ? "" : text));
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        String typed = name != null ? name.getValue() : totem.name();
        name = null;
        if (!totem.founded()) {
            int colX = f.x() + 8 + 2 * (f.w() - 16) / 3;
            name = addRenderableWidget(new EditBox(font, colX + 4, f.y() + 112, (f.w() - 16) / 3 - 8, 16, Component.literal(Tidepool.tr("tribe.name"))));
            name.setMaxLength(TotemActionPayload.MAX_NAME);
            name.setValue(typed);
            addRenderableWidget(TidepoolButton.of(Tidepool.tr("tribe.not_yet"), b -> onClose(), f.right() - 12 - 90 - 6 - 110, f.bottom() - 28, 90).theme(T));
            var found = addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("tribe.found")), b -> {
                send(TotemActionPayload.FOUND, name.getValue());
                onClose();
            }).bounds(f.right() - 12 - 110, f.bottom() - 28, 110, Tidepool.BUTTON_H).theme(T).primary().build());
            found.active = totem.refusal().isEmpty();
            return;
        }
        if (town) {
            addRenderableWidget(TownTabs.back(f.x() + 12, f.y())); // what else the town has is opened from its sheet
        }
        // Nine tabs: each as wide as its name, sharing what is left of the row.
        int names = 0, count = TABS.length + DOORS.length;
        for (String key : TABS) names += tabName(key);
        for (String key : DOORS) names += tabName(key);
        int pad = Math.max(2, Math.min(14, (f.w() - 24 - names - (count - 1) * 2) / count));
        int tx = f.x() + 12;
        for (int i = 0; i < TABS.length && !town; i++) {
            int idx = i;
            var b = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("tribe.tab." + TABS[i])), x -> {
                tab = idx;
                rebuildWidgets();
            }, tx, f.y() + 22, tabName(TABS[i]) + pad, TAB_H).theme(T));
            b.active = tab != i;
            tx += tabName(TABS[i]) + pad + 2;
        }
        if (tab == 0 && totem.chief()) { // in a town, the town is renamed at the Hall and the tribe isn't disbanded
            int bx = f.x() + 12;
            if (totem.card().held()) {
                var use = addRenderableWidget(TidepoolButton.tide(Component.literal(totem.card().ability()), b -> send(TotemActionPayload.ABILITY, ""))
                        .bounds(bx, f.bottom() - 28, 100, Tidepool.BUTTON_H).theme(T).primary().build());
                use.active = totem.card().ready();
                bx += 104;
            }
            if (!town) {
                // Two clicks, as disbanding cannot be undone.
                int disbandW = confirmDisband ? 110 : 70;
                addRenderableWidget(TidepoolButton.of(Tidepool.tr(confirmDisband ? "tribe.disband_confirm" : "tribe.disband"), b -> {
                    if (confirmDisband) send(TotemActionPayload.DISBAND, "");
                    else { confirmDisband = true; rebuildWidgets(); }
                }, bx, f.bottom() - 30, disbandW).theme(T));
                // The name box fills the room between Disband and Rename, so the two never overlap (tribe playtest, Dec 2026:
                // with a tribe card held the box sat on top of Disband).
                int renameX = f.right() - 12 - 60, nameX = Math.max(bx + disbandW + 8, renameX - 4 - 150);
                name = addRenderableWidget(new EditBox(font, nameX, f.bottom() - 28, Math.max(40, renameX - 4 - nameX), 16, Component.literal(Tidepool.tr("tribe.name"))));
                name.setMaxLength(TotemActionPayload.MAX_NAME);
                name.setValue(typed);
                addRenderableWidget(TidepoolButton.of(Tidepool.tr("tribe.rename"), b -> send(TotemActionPayload.RENAME, name.getValue()),
                        renameX, f.bottom() - 30, 60).theme(T));
            }
        }
        if (tab == 0) {
            // Food comes back out too: a button, as sneaking with something in the off hand never reaches the Totem.
            int top = top(f);
            addRenderableWidget(TidepoolButton.of(Tidepool.tr("tribe.take_meal"), b -> send(TotemActionPayload.TAKE_MEAL, ""),
                    f.right() - 12 - 96, top + 100, 96).theme(T));
            if (ClientContest.open() != null && totem.chief()) addRenderableWidget(TidepoolButton.of(Tidepool.tr("contest.title"), b -> minecraft.setScreen(new ContestScreen(totem.pos(), this)),
                    f.right() - 12 - 96 - 4 - 96, top + 100, 96).theme(T));
        }
        // The camp's Nest lives in the Totem now (the Nest grew into its foot): its tabs open from here.
        for (int i = 0; i < DOORS.length && !town; i++) {
            int action = DOOR_ACTION[i];
            addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("tribe.tab." + DOORS[i])), x -> send(action, ""),
                    tx, f.y() + 22, tabName(DOORS[i]) + pad, TAB_H).theme(T));
            tx += tabName(DOORS[i]) + pad + 2;
        }
        if (crewsShown()) crews.init(font);
        else if (tab == 2) jobsWidgets(f);
        if (tab == 3 && tabs.huts().size() > HUTS_PER_PAGE) {
            int py = top(f) + 130, x = f.x() + 12;
            addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> { hutPage--; rebuildWidgets(); }, x, py, 14, 12).theme(T));
            addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> { hutPage++; rebuildWidgets(); }, x + 60, py, 14, 12).theme(T));
        }
        if (tab == 4 && totem.founded() && tabs.rivals().size() > RIVALS_PER_PAGE) {
            int py = f.bottom() - 28, x = f.right() - 12 - 74;
            addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> { rivalPage--; rebuildWidgets(); }, x, py, 14, 12).theme(T));
            addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> { rivalPage++; rebuildWidgets(); }, x + 60, py, 14, 12).theme(T));
        }
        // A met player tribe's card: the chief's acts as buttons, in place of the /tribe commands (multiplayer audit, problem 10).
        if (tab == 4 && totem.founded() && totem.chief()) {
            int y = f.y() + 22 + TAB_H + 6, x = f.x() + 12;
            for (var r : shownRivals()) {
                if (y + 52 > f.bottom() - 28 - HOW_TO_H) break;
                int bx = x + 6;
                for (String act : r.acts().isEmpty() ? new String[0] : r.acts().split(",")) {
                    Component label = Component.literal(Tidepool.tr("tribe.act." + act));
                    int bw = font.width(label) + 12;
                    String command = "tribe " + act + (act.equals("friend") || act.equals("challenge") ? " " + r.name() : "");
                    addRenderableWidget(TidepoolButton.of(label, b -> {
                        if (minecraft != null && minecraft.player != null) minecraft.player.connection.sendCommand(command);
                        onClose();
                    }, bx, y + 37, bw, 12).theme(T));
                    bx += bw + 4;
                }
                y += 56;
            }
        }
        if (tab == 3 && totem.chief()) {
            int top = top(f), x = f.x() + 12, n = HUTS_PER_PAGE, cw = (f.w() - 24 - (n - 1) * 6) / n;
            for (int i = 0; i < shownHuts().size(); i++) {
                var h = shownHuts().get(i);
                var plan = addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("tribe.hut_plan")),
                                b -> send(TotemActionPayload.PLAN_HUT, h.hut() + "#" + styleOf(h)))
                        .bounds(x + i * (cw + 6) + 6, top + 104, cw - 12, Tidepool.BUTTON_H).theme(T).primary().build());
                plan.active = h.refusal().isEmpty();
                if (h.styles().size() > 1) {
                    int cx = x + i * (cw + 6);
                    addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> STYLE.put(h.hut(), styleOf(h) - 1), cx + 6, top + 49, 14, 12).theme(T));
                    addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> STYLE.put(h.hut(), styleOf(h) + 1), cx + cw - 20, top + 49, 14, 12).theme(T));
                }
            }
            if (!tabs.building().isEmpty())
                addRenderableWidget(TidepoolButton.of(Tidepool.tr("tribe.hut_cancel"), b -> send(TotemActionPayload.CANCEL_HUT, ""),
                        f.right() - 12 - 70, f.bottom() - 30, 70).theme(T));
        }
        if (tab == 1) membersWidgets(f);
        if (peopleShown()) people.init(font);
        if (tab == 1 && !peopleShown() && selectedMember == null && memberPages(f) > 1) {
            int py = f.bottom() - 28, px = f.right() - 12 - 100 - 6 - 74;
            addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> { memberPage--; rebuildWidgets(); }, px, py, 14, 12).theme(T));
            addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> { memberPage++; rebuildWidgets(); }, px + 60, py, 14, 12).theme(T));
        }
        if (tab == 1 && !peopleShown() && selectedMember == null) hatchButton(f.right() - 12 - 100, f.bottom() - 28, 100);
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
        T.titlePlate(g, font, town ? TownTabs.pageLabel(townPage()) : totem.founded() ? totem.name() : Tidepool.tr("tribe.found_title"), f.cx(), f.y() + 4);
        if (!totem.founded()) renderFounding(g, f);
        else if (tab == 0) renderTribe(g, f);
        else if (peopleShown()) people.render(g, font, mouseX, mouseY);
        else if (tab == 1) renderMembers(g, f);
        else if (crewsShown()) crews.render(g, font, mouseX, mouseY);
        else if (tab == 2) renderJobs(g, f);
        else if (tab == 3) renderHuts(g, f);
        else renderRivals(g, f);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        if (totem.founded() && tab == 3) {
            hutPreview(g, f, mouseX, mouseY);
            hutTooltip(g, f, mouseX, mouseY);
        }
        if (totem.founded() && tab == 2 && !crewsShown()) jobTooltip(g, f, mouseX, mouseY);
    }

    // ---- Found a tribe ----------------------------------------------------------------------------------------

    private void renderFounding(GuiGraphics g, Tidepool.Rect f) {
        int colW = (f.w() - 16) / 3, top = f.y() + 24, colH = f.h() - 24 - 36;
        int x0 = f.x() + 8, x1 = x0 + colW, x2 = x1 + colW;

        T.card(g, x0 + 2, top, colW - 4, colH);
        T.heading(g, font, Tidepool.tr("tribe.founder"), x0 + 8, top + 4, colW - 16);
        ClientForms.self().ifPresent(form -> CreaturePortrait.draw(g, form.genome, x0 + 8, top + 16, x0 + colW - 8, top + colH - 22,
                (float) (CreaturePortrait.FRONT + Math.sin(System.currentTimeMillis() / 2400.0) * 25), 12, true,
                new dev.primordia.core.look.FaceInput(0, 0, form.genome.name().hashCode(), false, true)));
        Tidepool.centred(g, font, Tidepool.tr("tribe.kin_body"), x0 + colW / 2, top + colH - 14, T.cardMuted(), false);

        T.card(g, x1 + 2, top, colW - 4, colH);
        int y = top + 4;
        T.heading(g, font, Tidepool.tr("tribe.comes_with"), x1 + 8, y, colW - 16);
        y += 14;
        for (String line : new String[]{Tidepool.tr("tribe.with_creatures", totem.joining()), Tidepool.tr("tribe.with_food", totem.nestFood()),
                Tidepool.tr("tribe.with_body"), Tidepool.tr("tribe.with_free_kin", totem.freeLeft())}) {
            g.drawString(font, Tidepool.fit(font, line, colW - 16), x1 + 8, y, T.cardText(), false);
            y += 11;
        }
        y += 6;
        T.heading(g, font, Tidepool.tr("tribe.changes"), x1 + 8, y, colW - 16);
        y += 14;
        for (String line : Tidepool.tr("tribe.changes_list").split("\n")) {
            g.drawString(font, Tidepool.fit(font, line, colW - 16), x1 + 8, y, T.cardText(), false);
            y += 11;
        }

        T.card(g, x2 + 2, top, colW - 4, colH);
        y = top + 4;
        T.heading(g, font, Tidepool.tr("tribe.trait"), x2 + 8, y, colW - 16);
        y += 14;
        g.drawString(font, totem.style(), x2 + 8, y, T.head(), false);
        y += 11;
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.ability", totem.ability()), colW - 16), x2 + 8, y, T.cardMuted(), false);
        y += 22;
        g.drawString(font, Tidepool.tr("tribe.name"), x2 + 8, y + 4, T.cardText(), false); // the name box sits under this line
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.claim"), colW - 16), x2 + 8, top + 136, T.cardMuted(), false);

        int fy = f.bottom() - 26;
        String cost = Tidepool.tr("tribe.cost", totem.cost(), totem.dna());
        g.drawString(font, cost, f.x() + 14, fy, totem.dna() >= totem.cost() ? T.text() : Tidepool.BAD, false);
        if (!totem.refusal().isEmpty())
            g.drawString(font, Tidepool.fit(font, totem.refusal(), f.w() - 250), f.x() + 14, fy + 10, Tidepool.BAD, false);
    }

    // ---- Tribe tab --------------------------------------------------------------------------------------------

    private void renderTribe(GuiGraphics g, Tidepool.Rect f) {
        int top = top(f), x = f.x() + 12, w = f.w() - 24, half = (w - 8) / 2;
        T.card(g, x, top, half, 96);
        T.heading(g, font, Tidepool.tr("tribe.trait"), x + 6, top + 4, half - 12);
        g.drawString(font, totem.style(), x + 6, top + 18, T.head(), false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.ability", totem.ability()), half - 12), x + 6, top + 30, T.cardMuted(), false);
        g.drawString(font, Tidepool.tr("tribe.founded_day", totem.foundedDay() + 1), x + 6, top + 50, T.cardText(), false);
        if (totem.freeLeft() > 0) g.drawString(font, Tidepool.tr("tribe.free_left", totem.freeLeft()), x + 6, top + 62, T.cardText(), false);
        var card = totem.card();
        if (card.held()) {
            var path = dev.primordia.core.lineage.Path.ofName(card.name());
            int cx = x + 6;
            if (path.hasIcon()) {
                Tidepool.icon(g, path.icon, cx, top + 73);
                cx += 11;
            }
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.card", card.name(), card.ability()), half - 12 - (cx - x - 6)), cx, top + 74,
                    path.hasIcon() ? path.colour : T.head(), false);
            g.drawString(font, Tidepool.fit(font, card.ready() ? card.effect() : Tidepool.tr("tribe.card_used"), half - 12), x + 6, top + 84, T.cardMuted(), false);
        }

        int rx = x + half + 8;
        T.card(g, rx, top, half, 96);
        T.heading(g, font, Tidepool.tr("tribe.members_food"), rx + 6, top + 4, half - 12);
        g.drawString(font, Tidepool.tr("tribe.population", totem.population(), totem.cap()), rx + 6, top + 20, T.cardText(), false);
        // Show (brief T6): how rivals size the tribe up, by its racks, members, dress and staff.
        String show = Tidepool.tr("tribe.show", String.format(java.util.Locale.ROOT, "%.1f", totem.show() / 10.0));
        g.drawString(font, show, rx + half - 6 - font.width(show), top + 20, T.head(), false);
        T.bar(g, rx + 6, top + 31, half - 12, totem.cap() == 0 ? 0 : (double) totem.population() / totem.cap(), Tidepool.SOCIAL);
        g.drawString(font, Tidepool.tr("tribe.food", totem.food(), totem.foodCap()), rx + 6, top + 44, T.cardText(), false);
        T.bar(g, rx + 6, top + 55, half - 12, totem.foodCap() == 0 ? 0 : (double) totem.food() / totem.foodCap(), Tidepool.ATTACK);
        String upkeep = Tidepool.tr("tribe.upkeep", dev.primordia.core.tribe.TribeRules.upkeep(totem.population())) + (totem.troops() == 0 ? "" : ", " + Tidepool.tr("tribe.upkeep_troops", totem.troops()));
        g.drawString(font, Tidepool.fit(font, upkeep, half - 12), rx + 6, top + 66, T.cardMuted(), false);
        if (totem.starving()) g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.hungry"), half - 12), rx + 6, top + 78, Tidepool.BAD, false);
        // Ready to found a town (Town Hall design, step 5): every rival won and the members to found one.
        var contest = totem.chief() ? ClientContest.open() : null;
        if (contest != null)
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("contest.prize_is", dev.primordia.neoforge.client.editor.WeaponDrawing.title(contest.prize(), contest.quality())), w - 204), x, top + 104, T.head(), false);
        else if (!town && tabs.total() > 0 && tabs.won() >= tabs.total() && totem.population() >= dev.primordia.core.tribe.TribeRules.TOWN_MEMBERS)
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.ready_town"), w - 104), x, top + 104, Tidepool.GOOD, false);
        else g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.feed_hint"), w - 104), x, top + 104, T.muted(), false);
        var powers = totem.powers();
        if (!powers.held()) return;
        T.card(g, x, top + 118, w, 30);
        renderPower(g, powers.diet(), powers.dietReady(), x + 6, top + 123, w - 12);
        renderPower(g, powers.path(), powers.pathReady(), x + 6, top + 135, w - 12);
    }

    /** One of the chief's two powers: its name, and what it does or that it is spent for today. */
    private void renderPower(GuiGraphics g, String id, boolean ready, int x, int y, int w) {
        String name = Tidepool.tr("chief_power." + id);
        g.drawString(font, name, x, y, ready ? T.head() : T.cardMuted(), false);
        int nw = font.width(name) + 6;
        g.drawString(font, Tidepool.fit(font, Tidepool.tr(ready ? "chief_power." + id + ".effect" : "chief_power.used"), w - nw), x + nw, y,
                ready ? T.cardText() : T.cardMuted(), false);
    }

    // ---- Members tab ------------------------------------------------------------------------------------------

    private void renderMembers(GuiGraphics g, Tidepool.Rect f) {
        int top = top(f), x = f.x() + 12, w = f.w() - 24, colW = (w - 6) / 2;
        var open = selectedMember == null ? null : member(selectedMember);
        if (open != null) {
            renderMember(g, f, open);
            return;
        }
        int i = 0;
        for (var m : shownMembers(f)) {
            int col = i % 2, row = i / 2;
            int cx = x + col * (colW + 6), cy = top + row * 24;
            T.card(g, cx, cy, colW, 22);
            Tidepool.icon(g, "role_" + (m.job().isEmpty() ? "idle" : m.job()), cx + 4, cy + 3);
            g.drawString(font, Tidepool.fit(font, m.name() + (m.pinned() ? " \u2691" : ""), colW - 86), cx + 16, cy + 3, T.cardText(), false);
            T.chip(g, font, cx + colW - 70, cy + 3, Tidepool.tr(m.kin() ? "tribe.kin" : "tribe.companion"), m.kin() ? Tidepool.DNA : Tidepool.SAND);
            g.drawString(font, Tidepool.fit(font, activityText(m), colW - 60), cx + 16, cy + 12, m.reason().isEmpty() ? T.cardMuted() : Tidepool.BAD_LIGHT, false);
            if (m.maxHealth() > 0) g.fill(cx + colW - 52, cy + 16, cx + colW - 52 + (int) (46 * Math.min(1, m.health() / m.maxHealth())), cy + 18, Tidepool.HEALTH);
            i++;
        }
        if (tabs.workers().isEmpty()) Tidepool.centred(g, font, Tidepool.tr("tribe.no_members"), f.cx(), top + 30, T.muted(), false);
        if (memberPages(f) > 1)
            Tidepool.centred(g, font, Tidepool.tr("tribe.hut_page", memberPage + 1, memberPages(f)), f.right() - 12 - 100 - 6 - 37, f.bottom() - 26, T.text(), false);
        int fy = f.bottom() - 26;
        g.drawString(font, Tidepool.tr("tribe.hatch_cost", totem.hatchFood(), totem.hatchDna(), totem.population(), totem.cap()), x, fy, T.text(), false);
        if (!totem.refusal().isEmpty()) g.drawString(font, Tidepool.fit(font, totem.refusal(), w - 120), x, fy + 10, Tidepool.BAD, false);
    }

    /** The Members tab's page; a tribe past 12 members pages with the arrows by Hatch, or the mouse wheel. */
    private static int memberPage;

    /** Member cards on one page: two columns of as many rows as fit above the footer (12 on the Totem). */
    private int membersPerPage(Tidepool.Rect f) {
        int top = top(f), rows = Math.max(1, (f.bottom() - 34 - top + 2) / 24);
        return rows * 2;
    }

    private int memberPages(Tidepool.Rect f) {
        int per = membersPerPage(f);
        return Math.max(1, (tabs.workers().size() + per - 1) / per);
    }

    /** The member cards on the current page (Sky's tribe playtest: only the first 12 could be seen). */
    private java.util.List<dev.primordia.neoforge.network.TotemTabsPayload.Worker> shownMembers(Tidepool.Rect f) {
        var all = tabs.workers();
        int per = membersPerPage(f);
        memberPage = Math.floorMod(memberPage, memberPages(f));
        return all.subList(Math.min(all.size(), memberPage * per), Math.min(all.size(), memberPage * per + per));
    }

    /** The member page's skill rows share the card: 12 apart, closer when a town's longer job list would spill out. */
    private int skillRowH(Tidepool.Rect f, int top) {
        int room = memberCardBottom(f) - 2 - (top + 44);
        return Math.max(9, Math.min(12, room / Math.max(1, (tabs.roles().size() + skillColumns() - 1) / skillColumns())));
    }

    private static int skillColumns() {
        return tabs.roles().size() > 9 ? 2 : 1;
    }

    /** The member card ends above the two rows of job buttons. */
    private static int memberCardBottom(Tidepool.Rect f) {
        return f.bottom() - 52;
    }

    /** One member's page: every job skill as a bar with the best marked, why it has its job, and job buttons that pin. */
    private void renderMember(GuiGraphics g, Tidepool.Rect f, dev.primordia.neoforge.network.TotemTabsPayload.Worker m) {
        int top = top(f), x = f.x() + 12, w = f.w() - 24;
        T.card(g, x, top, w, memberCardBottom(f) - top);
        Tidepool.icon(g, "role_" + (m.job().isEmpty() ? "idle" : m.job()), x + 6, top + 5);
        // A hunter's named weapon (brief T extra), right of the name.
        int weaponW = m.weapon().isEmpty() ? 0 : Math.min(font.width(m.weapon()) + 4, w / 2);
        T.heading(g, font, m.name(), x + 18, top + 4, w - 24 - weaponW);
        if (weaponW > 0) g.drawString(font, Tidepool.fit(font, m.weapon(), weaponW - 4), x + w - weaponW - 2, top + 5, Tidepool.SAND, false);
        g.drawString(font, Tidepool.fit(font, activityText(m), w - 12), x + 6, top + 18, m.reason().isEmpty() ? T.cardText() : Tidepool.BAD_LIGHT, false);
        String why = m.pinned() ? Tidepool.tr("jobs.why_pinned")
                : m.job().equals(dev.primordia.core.sim.Roles.IDLE) ? Tidepool.tr("jobs.why_idle")
                : Tidepool.tr(m.best() ? "jobs.why_best" : "jobs.why_fit", jobName(m.job()).toLowerCase(java.util.Locale.ROOT),
                        String.format(java.util.Locale.ROOT, "%.1f", skillOf(m, m.job())));
        g.drawString(font, Tidepool.fit(font, why, w - 12), x + 6, top + 29, T.cardMuted(), false);
        if (m.skills().isEmpty()) {
            g.drawString(font, Tidepool.tr("jobs.away"), x + 6, top + 44, T.cardMuted(), false);
            return;
        }
        int bestIdx = 0;
        for (int i = 1; i < m.skills().size(); i++) if (m.skills().get(i) > m.skills().get(bestIdx)) bestIdx = i;
        // A town's longer list stands in two columns.
        int n = Math.min(tabs.roles().size(), m.skills().size()), cols = skillColumns(), rows = (n + cols - 1) / cols, cw = (w - 12) / cols;
        for (int i = 0; i < n; i++) {
            var r = tabs.roles().get(i);
            float sk = m.skills().get(i);
            int cx = x + 6 + i / rows * cw, y = top + 44 + i % rows * skillRowH(f, top);
            g.drawString(font, jobName(r.role()) + (i == bestIdx ? " \u2605" : ""), cx, y, r.unlocked() ? T.cardText() : T.cardMuted(), false);
            T.bar(g, cx + 84, y + 1, cw - 128, (sk - 0.5) / 1.0, i == bestIdx ? Tidepool.SAND : Tidepool.GOOD);
            g.drawString(font, String.format(java.util.Locale.ROOT, "%.1f", sk), cx + cw - 34, y, T.cardMuted(), false);
        }
    }

    // ---- Roles, Huts and Rivals tabs --------------------------------------------------------------------------

    // ---- Jobs tab (job system redesign, step 3) -----------------------------------------------------------------

    /** The job picked on the Jobs tab, and the member opened on the Members tab; kept while the game runs. */
    private static String selectedJob = dev.primordia.core.sim.Roles.GATHERER;
    private static java.util.UUID selectedMember;
    private static final int JOB_ROW = 22, LIST_W = 214;
    /** The first job row shown: a town's longer job list scrolls. */
    private int jobScroll;

    /** How many job rows fit above the footer. */
    private int visibleJobs(Tidepool.Rect f) {
        return Math.max(1, (f.bottom() - 32 - (jobsTop(f) + 32)) / JOB_ROW);
    }

    private int lastJob(Tidepool.Rect f) {
        jobScroll = Math.max(0, Math.min(jobScroll, tabs.roles().size() - visibleJobs(f)));
        return Math.min(tabs.roles().size(), jobScroll + visibleJobs(f));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        Tidepool.Rect f = frame();
        if (peopleShown() && dy != 0 && people.scrolled(mx, my, dy)) return true;
        if (crewsShown() && dy != 0 && crews.scrolled(mx, my, dy)) return true;
        if (tab == 2 && !crewsShown() && totem.founded() && mx < f.x() + 12 + LIST_W && tabs.roles().size() > visibleJobs(f)) {
            int was = jobScroll;
            jobScroll -= (int) Math.signum(dy);
            lastJob(f);
            if (jobScroll != was) rebuildWidgets();
            return true;
        }
        // The Members list turns its page with the wheel.
        if (totem.founded() && tab == 1 && !peopleShown() && selectedMember == null && dy != 0 && memberPages(f) > 1) {
            memberPage += dy < 0 ? 1 : -1;
            rebuildWidgets();
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    private int jobsTop(Tidepool.Rect f) {
        return top(f);
    }

    private dev.primordia.neoforge.network.TotemTabsPayload.Role selectedRole() {
        for (var r : tabs.roles()) if (r.role().equals(selectedJob)) return r;
        return tabs.roles().isEmpty() ? null : tabs.roles().get(0);
    }

    private int jobIndex(String job) {
        for (int i = 0; i < tabs.roles().size(); i++) if (tabs.roles().get(i).role().equals(job)) return i;
        return -1;
    }

    float skillOf(dev.primordia.neoforge.network.TotemTabsPayload.Worker w, String job) {
        int i = jobIndex(job);
        return i < 0 || i >= w.skills().size() ? 1f : w.skills().get(i);
    }

    private void jobsWidgets(Tidepool.Rect f) {
        int x = f.x() + 12, y = jobsTop(f) + 32;
        boolean cmd = tabs.command();
        var roles = tabs.roles();
        for (int i = jobScroll, last = lastJob(f); i < last; i++) {
            var r = roles.get(i);
            int ry = y + (i - jobScroll) * JOB_ROW;
            int idx = i;
            if (!cmd) continue;
            int bx = x + LIST_W - 4;
            if (idx < roles.size() - 1) addRenderableWidget(TidepoolButton.of(Component.literal("\u25BC"), b -> send(TotemActionPayload.MOVE_JOB, r.role() + "|1"),
                    bx - 12, ry + 4, 12, 12).theme(T));
            if (idx > 0) addRenderableWidget(TidepoolButton.of(Component.literal("\u25B2"), b -> send(TotemActionPayload.MOVE_JOB, r.role() + "|-1"),
                    bx - 25, ry + 4, 12, 12).theme(T));
            if (!r.unlocked()) continue; // a town's boards add seats, and the tab still sets them
            if (tabs.auto() && r.locked()) {
                var lock = addRenderableWidget(TidepoolButton.of(Component.literal("\u26BF"), b -> send(TotemActionPayload.UNLOCK_JOB, r.role()),
                        bx - 40, ry + 4, 13, 12).theme(T));
                lock.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("primordia.ui.jobs.lock_tip")));
            }
            addRenderableWidget(TidepoolButton.of(Component.literal("+"), b -> send(TotemActionPayload.ROLE, r.role() + ":" + (r.target() + 1)),
                    bx - 56, ry + 4, 14, 12).theme(T));
            addRenderableWidget(TidepoolButton.of(Component.literal("-"), b -> send(TotemActionPayload.ROLE, r.role() + ":" + (r.target() - 1)),
                    bx - 72, ry + 4, 14, 12).theme(T)).active = r.target() > 0;
        }
        var sel = selectedRole();
        int px = x + LIST_W + 6, pw = f.right() - 12 - px;
        if (sel != null && cmd) {
            // The selected job's members, each with a pin; then the best of the rest, each with "Give job".
            int cy = panelTop(y, sel, pw);
            for (var w : workersIn(sel.role())) {
                if (cy > f.bottom() - 72) break;
                var pin = addRenderableWidget(TidepoolButton.of(Component.literal(w.pinned() ? "\u2691" : "\u2690"),
                        b -> send(TotemActionPayload.PIN, w.id() + "|" + (w.pinned() ? "" : sel.role())), px + pw - 16, cy + 2, 14, 12).theme(T));
                pin.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(w.pinned() ? "primordia.ui.jobs.unpin" : "primordia.ui.jobs.pin")));
                cy += 20;
            }
            if (sel.unlocked()) {
                cy = Math.max(cy, panelTop(y, sel, pw)) + 12;
                for (var w : bestOfRest(sel.role())) {
                    if (cy > f.bottom() - 52) break;
                    addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.jobs.give"),
                            b -> send(TotemActionPayload.PIN, w.id() + "|" + sel.role()), px + pw - 46, cy + 2, 44, 12).theme(T));
                    cy += 20;
                }
            }
            if (sel.unlocked()) mastery(sel, px + pw - 78, y - 2, 78, 12);
        }
        if (cmd) {
            var auto = addRenderableWidget(TidepoolButton.of(Component.translatable(tabs.auto() ? "primordia.ui.jobs.auto_on" : "primordia.ui.jobs.auto_off"),
                    b -> send(TotemActionPayload.AUTO, tabs.auto() ? "off" : "on"), x, f.bottom() - 28, 64, 14).theme(T));
            auto.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("primordia.ui.jobs.auto_tip")));
        }
        var weapon = sel == null || !cmd ? java.util.Optional.<dev.primordia.core.tribe.Weapon>empty() : dev.primordia.core.tribe.Weapon.parse(sel.weapon());
        if (weapon.isPresent()) { // which of the Armoury's weapons the picked job takes; a click takes the next
            var all = dev.primordia.core.tribe.Weapon.values();
            var next = all[(weapon.get().ordinal() + 1) % all.length];
            var takes = addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.jobs.weapon", Component.translatable("primordia.msg.tribe.tools.weapon." + weapon.get().id())),
                    b -> send(TotemActionPayload.WEAPON, sel.role() + "|" + next.id()), x + 70, f.bottom() - 28, 84, 14).theme(T));
            takes.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("primordia.ui.jobs.weapon_tip." + weapon.get().id())));
        }
        kinTraining(f.right() - 12 - 150, f.bottom() - 28, 150, Tidepool.BUTTON_H);
    }

    /** Job mastery (0.17): DNA for a better job skill. The chief's. */
    void mastery(dev.primordia.neoforge.network.TotemTabsPayload.Role sel, int x, int y, int w, int h) {
        if (!totem.chief()) return;
        String label = sel.nextMasteryDna() == dev.primordia.core.tribe.TribeUpgrades.NEEDS_TOWN ? Tidepool.tr("tribe.needs_town")
                : sel.nextMasteryDna() < 0 ? Tidepool.tr("tribe.mastered") : Tidepool.tr("tribe.master", sel.nextMasteryDna());
        var m = addRenderableWidget(TidepoolButton.of(Component.literal(label), b -> send(TotemActionPayload.UPGRADE, "mastery:" + sel.role()), x, y, w, h).theme(T));
        m.active = sel.nextMasteryDna() >= 0 && ClientState.dna() >= sel.nextMasteryDna();
        if (sel.nextMasteryDna() >= 0) m.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("primordia.ui.tribe.master.tip",
                Math.round(dev.primordia.core.tribe.TribeUpgrades.MASTERY_SKILL * 100), sel.nextMasteryDna(), ClientState.dna())));
    }

    /** Kin training (0.17): DNA for better kin. The chief's. */
    void kinTraining(int x, int y, int w, int h) {
        if (!totem.chief() || !tabs.command()) return;
        // Tiers past the third are citizen training and open once the tribe founds a town (0.20).
        String label = tabs.nextKinDna() == dev.primordia.core.tribe.TribeUpgrades.NEEDS_TOWN ? Tidepool.tr("tribe.kin_needs_town")
                : tabs.nextKinDna() < 0 ? Tidepool.tr("tribe.kin_trained")
                : Tidepool.tr(tabs.kinTier() >= dev.primordia.core.tribe.TribeUpgrades.TRIBE_KIN_TIERS ? "tribe.train_citizens" : "tribe.train_kin",
                        tabs.kinTier() + 1, tabs.nextKinDna());
        var k = addRenderableWidget(TidepoolButton.tide(Component.literal(label), b -> send(TotemActionPayload.UPGRADE, "kin"))
                .bounds(x, y, w, h).theme(T).primary().build());
        k.active = tabs.nextKinDna() >= 0 && ClientState.dna() >= tabs.nextKinDna();
        // What the next tier gives, and the mark it puts on every kin (Fable's review, step 1).
        int next = tabs.kinTier() + 1;
        if (next <= dev.primordia.core.tribe.TribeUpgrades.KIN_TRAINING_BONUS.length) {
            long more = Math.round((dev.primordia.core.tribe.TribeUpgrades.KIN_TRAINING_BONUS[next - 1]
                    - (tabs.kinTier() > 0 ? dev.primordia.core.tribe.TribeUpgrades.KIN_TRAINING_BONUS[tabs.kinTier() - 1] : 0)) * 100);
            var mark = dev.primordia.core.tribe.TribeUpgrades.KinMark.of(next);
            k.setTooltip(net.minecraft.client.gui.components.Tooltip.create(mark.isPresent()
                    ? Component.translatable("primordia.ui.tribe.train_kin.tip_mark", more, Component.translatable("primordia.ui.tribe.kin_mark." + mark.get().name().toLowerCase(java.util.Locale.ROOT)))
                    : Component.translatable("primordia.ui.tribe.train_kin.tip", more)));
        }
    }

    /** At most this many lines of what the picked job does, under its name on the Jobs tab. */
    private static final int DOES_LINES = 2;

    /** What a job does in a few words ({@code jobs.does.<job>} without its "Name: " lead), or "" if the lang file has none. */
    static String does(String job) {
        String key = "primordia.ui.jobs.does." + job;
        if (!net.minecraft.client.resources.language.I18n.exists(key)) return "";
        String s = Component.translatable(key).getString();
        int colon = s.indexOf(": ");
        return colon > 0 && colon < 24 ? s.substring(colon + 2) : s;
    }

    /** The picked job's description, wrapped to the panel; past {@link #DOES_LINES} the last line ends in "..." (the row's tooltip has it all). */
    private java.util.List<String> doesLines(String job, int w) {
        String s = does(job);
        if (s.isEmpty()) return java.util.List.of();
        java.util.List<String> lines = new java.util.ArrayList<>();
        for (var t : font.getSplitter().splitLines(s, w, net.minecraft.network.chat.Style.EMPTY)) lines.add(t.getString().strip());
        if (lines.size() <= DOES_LINES) return lines;
        java.util.List<String> out = new java.util.ArrayList<>(lines.subList(0, DOES_LINES - 1));
        out.add(Tidepool.fit(font, String.join(" ", lines.subList(DOES_LINES - 1, lines.size())), w));
        return out;
    }

    /** Where the picked job's member cards start: under its name and what it does. */
    private int panelTop(int y, dev.primordia.neoforge.network.TotemTabsPayload.Role sel, int pw) {
        int n = doesLines(sel.role(), pw).size() + (gets(sel.role()).isEmpty() ? 0 : 1);
        return y + 12 + (n == 0 ? 0 : n * 9 + 3);
    }

    /** Over a job's row: its name and all of what it does. */
    private void jobTooltip(GuiGraphics g, Tidepool.Rect f, int mx, int my) {
        int x = f.x() + 12, y = jobsTop(f) + 32;
        for (int i = jobScroll, last = lastJob(f); i < last; i++) {
            int ry = y + (i - jobScroll) * JOB_ROW;
            if (mx < x || mx >= x + LIST_W - 80 || my < ry || my >= ry + JOB_ROW - 2) continue;
            var r = tabs.roles().get(i);
            String d = does(r.role());
            if (d.isEmpty()) return;
            java.util.List<String> lines = new java.util.ArrayList<>(java.util.List.of(jobName(r.role())));
            for (var t : font.getSplitter().splitLines(d, 200, net.minecraft.network.chat.Style.EMPTY)) lines.add(t.getString().strip());
            if (!r.unlocked() && !r.hint().isEmpty()) lines.add(r.hint());
            T.tooltip(g, font, lines, mx, my, width, height);
            return;
        }
    }

    /** The members working a job, best first. */
    java.util.List<dev.primordia.neoforge.network.TotemTabsPayload.Worker> workersIn(String job) {
        return tabs.workers().stream().filter(w -> w.job().equals(job))
                .sorted(java.util.Comparator.comparingDouble(w -> -skillOf(w, job))).toList();
    }

    /** The two members outside this job with the highest skill for it. */
    private java.util.List<dev.primordia.neoforge.network.TotemTabsPayload.Worker> bestOfRest(String job) {
        return tabs.workers().stream().filter(w -> !w.job().equals(job) && w.here() && !w.skills().isEmpty())
                .sorted(java.util.Comparator.comparingDouble(w -> -skillOf(w, job))).limit(2).toList();
    }

    /** "Harvesting", "Waiting: nothing ripe", "Resting", "Away". */
    static String activityText(dev.primordia.neoforge.network.TotemTabsPayload.Worker w) {
        if (!w.here()) return Tidepool.tr("jobs.away");
        if (!w.reason().isEmpty()) return Tidepool.tr("jobs.waiting", reasonText(w.reason()));
        if (!w.task().isEmpty()) return Tidepool.tr("jobs.task." + w.task());
        return Tidepool.tr(w.job().equals(dev.primordia.core.sim.Roles.IDLE) ? "jobs.free" : "jobs.between");
    }

    /** A reason code in words, with its item if it names one. */
    static String reasonText(String reason) {
        String detail = dev.primordia.core.job.Reason.detail(reason);
        String item = detail.isEmpty() ? "" : itemName(detail);
        return Tidepool.tr("jobs.reason." + dev.primordia.core.job.Reason.code(reason), item);
    }

    private static String itemName(String id) {
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.tryParse(id));
        return item == net.minecraft.world.item.Items.AIR ? id : Component.translatable(item.getDescriptionId()).getString();
    }

    static String jobName(String job) {
        return Component.translatable("primordia.ui.journal.pack.job." + job).getString();
    }

    /** What a job brought in today, "+31 food today", or "" if the job has nothing to count. */
    static String today(dev.primordia.neoforge.network.TotemTabsPayload.Role r) {
        String key = "primordia.ui.jobs.today." + r.role();
        return net.minecraft.client.resources.language.I18n.exists(key) ? Component.translatable(key, r.today()).getString() : "";
    }

    /** What the town gets from a job ("Gets: food"), for its card; "" if the lang file has no line for it. */
    private static String gets(String job) {
        String key = "primordia.ui.jobs.gets." + job;
        return net.minecraft.client.resources.language.I18n.exists(key) ? Component.translatable(key).getString() : "";
    }

    /** What the town goes without while nobody works a job, or "" if the lang file has no line for it. */
    private static String missing(String job) {
        String key = "primordia.ui.jobs.missing." + job;
        return net.minecraft.client.resources.language.I18n.exists(key) ? Component.translatable(key).getString() : "";
    }

    /** "2 harvesting, 1 waiting: nothing ripe" for a job row. */
    private String liveLine(String job) {
        java.util.Map<String, Integer> tasks = new java.util.LinkedHashMap<>(), reasons = new java.util.LinkedHashMap<>();
        for (var w : tabs.workers()) {
            if (!w.job().equals(job) || !w.here()) continue;
            if (!w.reason().isEmpty()) reasons.merge(w.reason(), 1, Integer::sum);
            else if (!w.task().isEmpty()) tasks.merge(w.task(), 1, Integer::sum);
        }
        java.util.List<String> parts = new java.util.ArrayList<>();
        tasks.forEach((t, n) -> parts.add(n + " " + Tidepool.tr("jobs.task." + t).toLowerCase(java.util.Locale.ROOT)));
        int waiting = reasons.values().stream().mapToInt(Integer::intValue).sum();
        if (waiting > 0) {
            String common = reasons.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).get().getKey();
            parts.add(Tidepool.tr("jobs.live_waiting", waiting, reasonText(common)));
        }
        return String.join(", ", parts);
    }

    private void renderJobs(GuiGraphics g, Tidepool.Rect f) {
        int top = jobsTop(f), x = f.x() + 12, w = f.w() - 24;
        // Top strip: the tribe's needs.
        var n = tabs.needs();
        int gw = (w - 16) / 3;
        String[] labels = {Tidepool.tr("jobs.need_food", n.foodDays() >= 99 ? "-" : String.format(java.util.Locale.ROOT, "%.1f", n.foodDays())),
                Tidepool.tr("jobs.need_materials"), Tidepool.tr("jobs.need_safety")};
        double[] fill = {Math.min(1, n.foodDays() / 5.0), n.materials(), n.safety()};
        String[] key = {"food", "materials", "safety"};
        for (int i = 0; i < 3; i++) {
            int gx = x + i * (gw + 8);
            boolean pulling = key[i].equals(n.pulling());
            g.drawString(font, Tidepool.fit(font, labels[i], gw), gx, top, pulling ? T.head() : T.text(), false);
            T.bar(g, gx, top + 10, gw, fill[i], pulling ? Tidepool.BAD : Tidepool.GOOD);
        }
        if (!n.pulling().isEmpty())
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("jobs.pulling." + n.pulling(), n.hands()), w), x, top + 20, T.head(), false);
        // Left: the job list.
        int y = top + 32;
        for (int i = jobScroll, last = lastJob(f); i < last; i++) {
            var r = tabs.roles().get(i);
            int ry = y + (i - jobScroll) * JOB_ROW;
            if (r.role().equals(selectedJob)) T.cardSelected(g, x, ry, LIST_W, JOB_ROW - 2);
            else T.card(g, x, ry, LIST_W, JOB_ROW - 2);
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.tryParse(r.icon()));
            if (item != net.minecraft.world.item.Items.AIR) {
                g.pose().pushPose();
                g.pose().translate(x + 3, ry + 2, 0);
                g.pose().scale(0.95f, 0.95f, 1);
                g.renderItem(new net.minecraft.world.item.ItemStack(item), 0, 0);
                g.pose().popPose();
            }
            String name = jobName(r.role()) + " " + "\u2605".repeat(r.mastery());
            g.drawString(font, Tidepool.fit(font, name, 80), x + 22, ry + 2, r.unlocked() ? T.cardText() : T.cardMuted(), false);
            if (r.unlocked()) {
                g.drawString(font, r.count() + "/" + r.target(), x + 104, ry + 2, T.cardText(), false);
                // Nobody at it: what the town goes without (Town Hall design: "No Crier: no daily cheer").
                String live = liveLine(r.role());
                if (live.isEmpty() && r.count() == 0) live = missing(r.role());
                else if (r.today() > 0 && !live.contains(":")) live = today(r) + (live.isEmpty() ? "" : " \u00B7 " + live); // a blocked job keeps its live line
                g.drawString(font, Tidepool.fit(font, live, LIST_W - 26), x + 22, ry + 11, T.cardMuted(), false);
            } else g.drawString(font, Tidepool.fit(font, r.hint(), LIST_W - 26), x + 22, ry + 11, T.cardMuted(), false);
        }
        if (tabs.roles().size() > visibleJobs(f)) // a town's longer list scrolls: show which way there is more
            g.drawString(font, (jobScroll > 0 ? "\u25B2" : " ") + (lastJob(f) < tabs.roles().size() ? "\u25BC" : ""), x + LIST_W - 14, y - 9, T.cardMuted(), false);
        // Right: the selected job's members and the best of the rest.
        var sel = selectedRole();
        int px = x + LIST_W + 6, pw = f.right() - 12 - px;
        if (sel != null) {
            T.heading(g, font, jobName(sel.role()), px, y, pw - 82);
            // What the job does, under its name (playtest, Dec 2026: "it's unclear what the roles actually do").
            int dy = y + 12;
            for (var line : doesLines(sel.role(), pw)) {
                g.drawString(font, line, px, dy, T.text(), false);
                dy += 9;
            }
            // The job's card goes on: what the town gets from it, and what it brought in today (or what opens it).
            String gets = gets(sel.role());
            if (!gets.isEmpty()) {
                String more = !sel.unlocked() ? sel.hint() : sel.today() > 0 ? today(sel) : "";
                g.drawString(font, Tidepool.fit(font, gets + (more.isEmpty() ? "" : " \u00B7 " + more), pw), px, dy, T.muted(), false);
            }
            int cy = panelTop(y, sel, pw);
            var in = workersIn(sel.role());
            for (var wk : in) {
                if (cy > f.bottom() - 72) break;
                workerCard(g, px, cy, pw - 18, wk, sel.role());
                cy += 20;
            }
            if (in.isEmpty()) g.drawString(font, Tidepool.fit(font, Tidepool.tr("jobs.nobody"), pw), px, cy + 2, T.muted(), false);
            if (sel.unlocked()) {
                cy = Math.max(cy, panelTop(y, sel, pw)) + (in.isEmpty() ? 12 : 0);
                g.drawString(font, Tidepool.tr("jobs.best_of_rest"), px, cy + 2, T.muted(), false);
                cy += 12;
                for (var wk : bestOfRest(sel.role())) {
                    if (cy > f.bottom() - 52) break;
                    workerCard(g, px, cy, pw - 48, wk, sel.role());
                    cy += 20;
                }
            }
        }
        // Footer: Auto, the order, and who is idle and why.
        int fx = x + (tabs.command() ? 70 : 0), fy = f.bottom() - 26;
        String order = tabs.order().substring(0, 1).toUpperCase(java.util.Locale.ROOT) + tabs.order().substring(1);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("jobs.order", order), 140), fx, fy - 2, T.text(), false);
        long idle = tabs.workers().stream().filter(wk -> wk.here() && wk.job().equals(dev.primordia.core.sim.Roles.IDLE)).count();
        String why = tabs.workers().stream().filter(wk -> wk.here() && !wk.reason().isEmpty()).map(wk -> dev.primordia.core.job.Reason.code(wk.reason()))
                .collect(java.util.stream.Collectors.groupingBy(c -> c, java.util.stream.Collectors.counting())).entrySet().stream()
                .max(java.util.Map.Entry.comparingByValue()).map(e -> reasonText(e.getKey())).orElse("");
        g.drawString(font, Tidepool.fit(font, why.isEmpty() ? Tidepool.tr("tribe.idle", idle) : Tidepool.tr("jobs.idle_why", idle, why), 150),
                fx, fy + 8, T.muted(), false);
        if (!tabs.command()) g.drawString(font, Tidepool.tr("tribe.no_command"), x, f.bottom() - 16, T.muted(), false);
        // Once a town has job boards they set the counts and the Totem's numbers are read-only: say so.
        else if (tabs.boards() > 0) g.drawString(font, Tidepool.fit(font, Tidepool.tr("jobs.boards", tabs.boards()), f.w() - 24), x, f.bottom() - 16, T.muted(), false);
    }

    /** A small member card: name, skill pips for {@code job}, and what it is doing. */
    private void workerCard(GuiGraphics g, int x, int y, int w, dev.primordia.neoforge.network.TotemTabsPayload.Worker wk, String job) {
        T.card(g, x, y, w, 18);
        g.drawString(font, Tidepool.fit(font, wk.name(), w - 46), x + 4, y + 1, T.cardText(), false);
        float skill = skillOf(wk, job);
        int pips = Math.round((skill - 0.5f) * 5); // 0.5 to 1.5 as 0 to 5 pips
        for (int i = 0; i < 5; i++) g.fill(x + w - 40 + i * 7, y + 3, x + w - 35 + i * 7, y + 7, i < pips ? Tidepool.SAND : Tidepool.FAINT);
        g.drawString(font, Tidepool.fit(font, activityText(wk), w - 8), x + 4, y + 9, wk.reason().isEmpty() ? T.cardMuted() : Tidepool.BAD_LIGHT, false);
    }

    // ---- Members tab: cards and the member page --------------------------------------------------------------

    private dev.primordia.neoforge.network.TotemTabsPayload.Worker member(java.util.UUID id) {
        for (var w : tabs.workers()) if (w.id().equals(id)) return w;
        return null;
    }

    /** A click on a job row picks it for the right-hand panel; a click on a member card opens its page. */
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (!totem.founded()) return false;
        Tidepool.Rect f = frame();
        int x = f.x() + 12;
        if (tab == 2 && !crewsShown()) {
            int y = jobsTop(f) + 32;
            for (int i = jobScroll, last = lastJob(f); i < last; i++) {
                int ry = y + (i - jobScroll) * JOB_ROW;
                if (mx >= x && mx < x + LIST_W - 80 && my >= ry && my < ry + JOB_ROW - 2) {
                    selectedJob = tabs.roles().get(i).role();
                    rebuildWidgets();
                    return true;
                }
            }
        }
        if (tab == 1 && !peopleShown() && selectedMember == null) {
            int top = top(f), w = f.w() - 24, colW = (w - 6) / 2, i = 0;
            for (var m : shownMembers(f)) {
                int cx = x + (i % 2) * (colW + 6), cy = top + (i / 2) * 24;
                if (mx >= cx && mx < cx + colW && my >= cy && my < cy + 22) {
                    selectedMember = m.id();
                    rebuildWidgets();
                    return true;
                }
                i++;
            }
        }
        return false;
    }

    private void membersWidgets(Tidepool.Rect f) {
        int top = top(f), x = f.x() + 12, w = f.w() - 24, colW = (w - 6) / 2;
        var open = selectedMember == null ? null : member(selectedMember);
        if (open == null) {
            selectedMember = null;
            return;
        }
        addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.jobs.back"), z -> { selectedMember = null; rebuildWidgets(); },
                f.right() - 12 - 50, f.bottom() - 28, 50, 14).theme(T));
        if (town && totem.chief()) addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.hero.page"), z -> HeroScreen.ask(open.id()),
                f.right() - 12 - 50 - 4 - 70, f.bottom() - 28, 70, 14).theme(T));
        if (!tabs.command() || !open.here()) return;
        // The job buttons, then Unpin, in up to two rows inside the frame: the second row stops short of Back
        // (tribe playtest, Dec 2026: eight jobs and Unpin ran past the panel's right edge).
        java.util.List<String> jobs = new java.util.ArrayList<>();
        for (var r : tabs.roles()) if (r.unlocked()) jobs.add(r.role());
        int n = jobs.size() + (open.pinned() ? 1 : 0);
        if (n == 0) return;
        int gap = 4, perRow = Math.max(1, (n + 1) / 2), bw = Math.min(72, (w - (perRow - 1) * gap) / perRow);
        int secondRowW = f.right() - 12 - 50 - 6 - (town && totem.chief() ? 74 : 0) - x; // room left of Back and Hero
        if (n - perRow > 0) bw = Math.min(bw, (secondRowW - (n - perRow - 1) * gap) / (n - perRow));
        for (int i = 0; i < n; i++) {
            int bx = x + (i % perRow) * (bw + gap), by = f.bottom() - 49 + (i / perRow) * 17;
            if (i < jobs.size()) {
                String job = jobs.get(i);
                var b = addRenderableWidget(TidepoolButton.of(Component.literal(jobName(job)), z -> send(TotemActionPayload.PIN, open.id() + "|" + job),
                        bx, by, bw, 14).theme(T));
                b.active = !(open.pinned() && open.job().equals(job));
                // What the job does, once its line is in the lang file (jobs.does.<role>).
                String does = "primordia.ui.jobs.does." + job;
                if (net.minecraft.client.resources.language.I18n.exists(does))
                    b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(does)));
            } else {
                addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.jobs.unpin"),
                        z -> send(TotemActionPayload.PIN, open.id() + "|"), bx, by, bw, 14).theme(T));
            }
        }
    }

    private void renderHuts(GuiGraphics g, Tidepool.Rect f) {
        int top = top(f), x = f.x() + 12, n = HUTS_PER_PAGE, cw = (f.w() - 24 - (n - 1) * 6) / n;
        for (int i = 0; i < shownHuts().size(); i++) {
            var h = shownHuts().get(i);
            int cx = x + i * (cw + 6);
            T.card(g, cx, top, cw, 126);
            T.heading(g, font, h.title(), cx + 6, top + 4, cw - 12);
            g.drawString(font, Tidepool.tr("tribe.hut_built", h.built(), h.limit()), cx + 6, top + 18, T.cardText(), false);
            int ly = top + 30;
            for (var line : font.split(Component.literal(h.effect()), cw - 12)) {
                if (ly > top + 39) break;
                g.drawString(font, line, cx + 6, ly, T.cardMuted(), false);
                ly += 9;
            }
            String missing = h.missing();
            if (!h.styles().isEmpty()) {
                var st = h.styles().get(styleOf(h));
                Tidepool.centred(g, font, Tidepool.fit(font, Tidepool.tr("tribe.hut_style", st.name()), cw - 44), cx + cw / 2, top + 51, T.cardText(), false);
                missing = st.missing();
            }
            g.drawString(font, Tidepool.tr("tribe.hut_food", h.food()), cx + 6, top + 66, T.cardText(), false);
            String lack = missing.isEmpty() ? Tidepool.tr("tribe.hut_stocked") : Tidepool.tr("tribe.hut_missing", missing);
            ly = top + 78;
            for (var line : font.split(Component.literal(lack), cw - 12)) {
                if (ly > top + 87) break;
                g.drawString(font, line, cx + 6, ly, missing.isEmpty() ? Tidepool.GOOD : Tidepool.BAD, false);
                ly += 9;
            }
            if (!h.refusal().isEmpty()) g.drawString(font, Tidepool.fit(font, h.refusal(), cw - 12), cx + 6, top + 94, Tidepool.BAD, false);
        }
        if (tabs.huts().size() > HUTS_PER_PAGE)
            Tidepool.centred(g, font, Tidepool.tr("tribe.hut_page", hutPage + 1, (tabs.huts().size() + HUTS_PER_PAGE - 1) / HUTS_PER_PAGE),
                    x + 37, top + 132, T.text(), false);
        String strip = tabs.building().isEmpty() ? Tidepool.tr("tribe.hut_none") : tabs.building();
        g.drawString(font, Tidepool.fit(font, strip, f.w() - 24 - 80), x, f.bottom() - 26, T.text(), false);
        // Pinned fishing spots and the Smoke Rack (brief T extras), above the building strip.
        if (!tabs.camp().isEmpty()) g.drawString(font, Tidepool.fit(font, tabs.camp(), f.w() - 24 - 80), x, f.bottom() - 37, T.text(), false);
    }

    /** Turn the player dragged into the hut preview, kept while the screen is open. */
    private float hutYaw;

    /**
     * Hovering the top of a hut card (its name, effect and style) shows the finished hut in the picked style, in 3D,
     * beside the card (Sky: "show a preview of how the actual building will look like first"). It turns slowly.
     */
    private void hutPreview(GuiGraphics g, Tidepool.Rect f, int mx, int my) {
        int top = top(f), x = f.x() + 12, n = HUTS_PER_PAGE, cw = (f.w() - 24 - (n - 1) * 6) / n;
        if (my < top || my > top + 62) return;
        for (int i = 0; i < shownHuts().size(); i++) {
            int cx = x + i * (cw + 6);
            if (mx < cx || mx > cx + cw) continue;
            var h = shownHuts().get(i);
            var kind = java.util.Arrays.stream(dev.primordia.core.tribe.HutKind.values()).filter(k -> k.id().equals(h.hut())).findFirst();
            if (kind.isEmpty()) return;
            var bp = dev.primordia.neoforge.work.Blueprints.get(kind.get().style(styleOf(h)).blueprint());
            if (bp.isEmpty()) return;
            int pw = 130, ph = 120;
            int px = cx + cw + 4 + pw > width ? cx - pw - 4 : cx + cw + 4, py = Math.max(4, Math.min(height - ph - 4, my - ph / 2));
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            T.card(g, px, py, pw, ph);
            BlueprintPreview.render(g, bp.get(), px + 4, py + 4, pw - 8, ph - 8, BlueprintPreview.yaw(hutYaw));
            g.pose().popPose();
            return;
        }
    }

    /** Hovering a hut card's food and stores lines lists every material of the picked style: in stores / needed. */
    private void hutTooltip(GuiGraphics g, Tidepool.Rect f, int mx, int my) {
        int top = top(f), x = f.x() + 12, n = HUTS_PER_PAGE, cw = (f.w() - 24 - (n - 1) * 6) / n;
        if (my < top + 62 || my > top + 100) return;
        for (int i = 0; i < shownHuts().size(); i++) {
            int cx = x + i * (cw + 6);
            if (mx < cx || mx > cx + cw) continue;
            var h = shownHuts().get(i);
            if (h.styles().isEmpty()) return;
            var st = h.styles().get(styleOf(h));
            java.util.List<Component> lines = new java.util.ArrayList<>();
            lines.add(Component.literal(h.title() + ", " + st.name()));
            lines.add(Component.literal(Tidepool.tr("tribe.hut_materials")).withStyle(net.minecraft.ChatFormatting.GRAY));
            for (var m : st.mats()) {
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(m.item()));
                lines.add(Component.literal(Math.min(m.have(), m.need()) + " / " + m.need() + "  ").append(Component.translatable(item.getDescriptionId()))
                        .withStyle(m.have() >= m.need() ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED));
            }
            g.renderComponentTooltip(font, lines, mx, my);
            return;
        }
    }

    /** Room the three route how-to lines take above the tab's footer. */
    private static final int HOW_TO_H = 32;

    private void renderRivals(GuiGraphics g, Tidepool.Rect f) {
        int top = top(f), x = f.x() + 12, w = f.w() - 24;
        if (tabs.rivals().isEmpty()) Tidepool.centred(g, font, Tidepool.tr("tribe.no_rivals"), f.cx(), top + 30, T.muted(), false);
        int y = top;
        for (var r : shownRivals()) {
            T.card(g, x, y, w, 52);
            g.fill(x + 6, y + 6, x + 12, y + 12, 0xFF000000 | r.colour());
            g.drawString(font, Tidepool.fit(font, r.name(), 150), x + 16, y + 5, T.cardText(), false);
            // The same five bands and bar as species standing (docs/glossary.md, "Relationship meters").
            var band = dev.primordia.core.social.Reputation.band(r.meter());
            T.chip(g, font, x + w - 70, y + 3, r.won() ? Tidepool.tr("tribe.rival_won") : Tidepool.bandName(r.meter()), r.won() ? Tidepool.DNA : band.colour);
            if (!r.won()) Tidepool.relationBar(g, x + w - 70, y + 16, 64, r.meter());
            String trait = r.trait() + (r.hidden().isEmpty() ? "" : ", " + r.hidden());
            // Its feuds, friendships and alliance after the traits (docs/rival-relations.md).
            String line = Tidepool.tr("tribe.rival_line", r.members(), trait) + (r.bonds().isEmpty() ? "" : ". " + r.bonds());
            g.drawString(font, Tidepool.fit(font, line, w - (r.won() ? 12 : 84)), x + 6, y + 16, T.cardMuted(), false);
            // Where its camp is from here: coordinates, distance and direction.
            if (!r.where().isEmpty()) g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.rival_where", r.where()), w - 12), x + 6, y + 27, T.cardText(), false);
            // What it hands over once won, on the right of how far you have come.
            String prize = r.prize().isEmpty() ? "" : Tidepool.fit(font, Tidepool.tr("tribe.rival_prize", r.prize()), w / 2);
            if (!prize.isEmpty()) g.drawString(font, prize, x + w - 6 - font.width(prize), y + 39, T.cardMuted(), false);
            if (!r.route().isEmpty() && r.target() > 0) {
                g.drawString(font, Tidepool.tr("tribe.route." + r.route()), x + 6, y + 39, T.cardText(), false);
                T.bar(g, x + 60, y + 40, w - 70 - (prize.isEmpty() ? 0 : font.width(prize) + 6), (double) r.progress() / r.target(), r.route().equals("raid") ? Tidepool.COMBAT : Tidepool.SOCIAL);
            }
            y += 56;
            if (y + 52 > f.bottom() - 28 - HOW_TO_H) break;
        }
        // How to win a rival, one line a route (Spore's tribal stage shows its two ways on the tribe's card).
        int hy = f.bottom() - 26 - HOW_TO_H;
        for (String route : new String[]{"raid", "trade", "trials"}) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.how." + route), w), x, hy, T.muted(), false);
            hy += 10;
        }
        g.drawString(font, Tidepool.tr("tribe.rivals_won", tabs.won(), tabs.total()), x, f.bottom() - 26, T.text(), false);
        if (tabs.rivals().size() > RIVALS_PER_PAGE)
            Tidepool.centred(g, font, Tidepool.tr("tribe.hut_page", rivalPage + 1, (tabs.rivals().size() + RIVALS_PER_PAGE - 1) / RIVALS_PER_PAGE),
                    f.right() - 12 - 37, f.bottom() - 26, T.text(), false);
    }
}
