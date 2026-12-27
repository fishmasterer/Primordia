package dev.primordia.neoforge.client;

import dev.primordia.core.civ.TownRules;
import dev.primordia.core.civ.mood.MoodValue;
import dev.primordia.core.civ.sheet.SheetRow;
import dev.primordia.core.civ.sheet.SheetRow.Cause;
import dev.primordia.core.civ.sheet.SheetRow.Kind;
import dev.primordia.core.civ.sheet.StandingWork;
import dev.primordia.neoforge.civ.HallDoors;
import dev.primordia.neoforge.civ.SheetTags;
import dev.primordia.neoforge.civ.SheetTags.Shown;
import dev.primordia.neoforge.civ.TownSheets;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.OpenTownHallPayload;
import dev.primordia.neoforge.network.TownHallActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The sheet of a town or a city (docs/town-sheet.md), laid out as a Bannerlord settlement: its five numbers on the left, each with what the next day
 * does to it, and on the right why the one that is picked moves. The arrows by its name go to the cities the town holds. In the player's
 * own town the right side starts with what needs them, and the tiles below open the fund, the day's money and what the town grows by.
 */
public final class TownSheetScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int GOOD = 0xFF3E7A2E, BAD = PartyKit.BAD;
    private static final int HERO = 21, ROW = 25, TILE = 24, FOOT = 26, LINE = 9, DOOR = 13, GAP = 2;
    /** What else can be picked beside a row's kind: what makes the day's money, the town itself, and its new name. */
    private static final String MONEY = "money", TOWN = "town", RENAME = "rename", RESHAPE = dev.primordia.neoforge.civ.HallNeeds.RESHAPE;

    private TownSheets.Show data;
    private List<Shown> rows;
    /** What the right side is about: a {@link Kind}, one of the words above, or "" for what needs the player. */
    private String picked = "";
    @Nullable private final Screen parent;
    @Nullable private EditBox name;
    @Nullable private FocusCard governor;

    private record Hover(Tidepool.Rect at, Supplier<List<String>> lines) {}

    /** What says more about itself under the mouse: what is drawn, and the widgets, which stay until they are made anew. */
    private final List<Hover> hovers = new ArrayList<>(), widgetHovers = new ArrayList<>();

    private TownSheetScreen(TownSheets.Show data, @Nullable Screen parent) {
        super(Component.translatable("primordia.ui.sheet.title"));
        this.parent = parent;
        take(data);
        if (!own()) picked = rows.isEmpty() ? "" : rows.get(0).row().kind().name();
    }

    private void take(TownSheets.Show msg) {
        data = msg;
        rows = SheetTags.rows(msg.sheet());
        msg.hall().ifPresent(h -> TownTabs.at(h.pos()));
    }

    /** From the server: opens the sheet, or shows the open one anew. */
    public static void open(TownSheets.Show msg) {
        Minecraft mc = Minecraft.getInstance();
        String asked = TownTabs.takeAsked();
        if (mc.screen instanceof TownSheetScreen s && s.data.hall().isPresent() == msg.hall().isPresent()) {
            boolean same = s.sheet().getString("Id").equals(msg.sheet().getString("Id"));
            s.take(msg);
            if (s.picked.equals(RENAME)) s.picked = TOWN;
            if (s.picked.equals(RESHAPE)) s.picked = "";
            // The same number of the next city, so that they can be told apart at a glance. What only the town has is left behind.
            if (!same && s.kind() == null) s.picked = s.own() || s.rows.isEmpty() ? "" : s.rows.get(0).row().kind().name();
            s.rebuildWidgets();
            return;
        }
        TownSheetScreen s = new TownSheetScreen(msg, msg.hall().isPresent() ? null : mc.screen);
        if (asked.equals(HallDoors.MOOD) && s.own()) s.picked = Kind.LOYALTY.name();
        mc.setScreen(s);
    }

    private CompoundTag sheet() {
        return data.sheet();
    }

    private OpenTownHallPayload hall() {
        return data.hall().orElseThrow();
    }

    /** Whether it is the player's own town, and no city. */
    private boolean own() {
        return sheet().getString("Kind").equals("town") && data.hall().isPresent();
    }

    private boolean may() {
        return sheet().getBoolean("May");
    }

    @Nullable
    private Kind kind() {
        for (Kind k : Kind.values()) if (k.name().equals(picked)) return k;
        return null;
    }

    private Optional<Shown> row() {
        return rows.stream().filter(r -> r.row().kind() == kind()).findFirst();
    }

    private void send(int action, String text) {
        data.hall().ifPresent(h -> PacketDistributor.sendToServer(new TownHallActionPayload(h.pos(), action, text)));
    }

    /** Asks for the same sheet as it is now. */
    void again() {
        send(TownHallActionPayload.SHEET, sheet().getString("Id"));
    }

    private void pick(String what) {
        picked = picked.equals(what) && own() ? "" : what;
        rebuildWidgets();
    }

    // ---- where things are --------------------------------------------------------------------------------------------

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, 400, 230);
    }

    private Tidepool.Rect left() {
        Tidepool.Rect f = frame();
        return new Tidepool.Rect(f.x() + 9, f.y() + 20, (f.w() - 24) * 12 / 25, f.bottom() - FOOT - TILE - 4 - f.y() - 20);
    }

    private Tidepool.Rect right() {
        Tidepool.Rect f = frame(), l = left();
        return new Tidepool.Rect(l.right() + 6, l.y(), f.right() - 9 - l.right() - 6, l.h());
    }

    /** What the right side has below the causes: the builders of a town, or what a city it holds works for. */
    private Tidepool.Rect below() {
        Tidepool.Rect r = right();
        int h = sheet().getString("Kind").equals("rival") || picked.equals(TOWN) || picked.equals(RENAME) || picked.equals(RESHAPE) ? 0 : own() ? 48 : 40;
        return new Tidepool.Rect(r.x(), r.bottom() - h, r.w(), h);
    }

    private Tidepool.Rect why() {
        Tidepool.Rect r = right(), b = below();
        return new Tidepool.Rect(r.x(), r.y(), r.w(), r.h() - (b.h() == 0 ? 0 : b.h() + 3));
    }

    private int heroes() {
        return sheet().contains("Governor") ? HERO + 2 : 0;
    }

    /** The left or the right half of what is over the numbers. */
    private Tidepool.Rect half(boolean right) {
        Tidepool.Rect l = left();
        int w = (l.w() - 3) / 2;
        return new Tidepool.Rect(right ? l.right() - w : l.x(), l.y(), w, HERO);
    }

    private int rowH() {
        return Math.max(ROW, (left().h() - heroes()) / 5);
    }

    private Tidepool.Rect rowAt(int i) {
        Tidepool.Rect l = left();
        int h = Math.min(ROW + 4, rowH());
        return new Tidepool.Rect(l.x(), l.y() + heroes() + i * h, l.w(), h - 2);
    }

    private Tidepool.Rect tile(int i) {
        Tidepool.Rect f = frame();
        int w = (f.w() - 18) / 3;
        return new Tidepool.Rect(f.x() + 9 + i * w, f.bottom() - FOOT - TILE - 1, w - (i == 2 ? 0 : 3), TILE);
    }

    // ---- widgets -----------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        widgetHovers.clear();
        name = null;
        governor = null;
        Tidepool.Rect f = frame();
        int by = f.bottom() - 22, bw = Math.min(56, f.w() / 6);
        button(Tidepool.tr("sheet.done"), f.right() - 9 - bw, by, bw, 17, this::onClose).primary();
        arrows(f);
        if (sheet().contains("Governor") && data.hall().isPresent()) {
            CompoundTag who = sheet().getCompound("Governor");
            governor = new FocusCard(half(!own()), Component.literal(Tidepool.tr("sheet.hero.governor")), () -> HeroPickScreen.askGovernor(who.getUUID("Place")));
            governor.active = who.getBoolean("May") && who.getBoolean("Heroes");
            addRenderableWidget(governor);
        }
        for (int i = 0; i < rows.size(); i++) {
            Shown s = rows.get(i);
            add(rowAt(i), Tidepool.tr("sheet.row." + s.row().kind().id()), () -> pick(s.row().kind().name()));
        }
        if (own()) {
            button(Tidepool.tr("sheet.plan"), f.right() - 9 - 2 * bw - GAP, by, bw, 17, () -> TownTabs.go(HallDoors.PLANNER));
            if (hall().offers() > 0) button(Tidepool.tr("town.offers", hall().offers()), f.x() + 9, by, 80, 17, () -> TownTabs.go(HallDoors.OFFERS)).primary();
            add(tile(0), Tidepool.tr("sheet.fund"), () -> MoneyScreen.askFund(this));
            add(tile(1), Tidepool.tr("sheet.day"), () -> pick(MONEY));
            add(tile(2), Tidepool.tr("sheet.grow"), () -> pick(TOWN));
            work();
        } else if (sheet().contains("Focus") && data.hall().isPresent()) {
            Tidepool.Rect b = below();
            button(Tidepool.tr("sheet.focus.next"), b.right() - 53, b.y() + 3, 50, DOOR, () -> send(TownHallActionPayload.FOCUS, sheet().getString("Id")));
        }
        if (picked.isEmpty() && own()) needs();
        else if (picked.equals(TOWN) && own()) town();
        else if (picked.equals(RENAME) && own()) rename();
        else if (picked.equals(RESHAPE) && own()) reshape();
        else doors(links());
    }

    private TidepoolButton button(String label, int x, int y, int w, int h, Runnable press) {
        TidepoolButton b = TidepoolButton.of(Component.literal(Tidepool.fit(font, label, w - 4)), z -> press.run(), x, y, w, h).theme(T);
        return addRenderableWidget(b);
    }

    private void add(Tidepool.Rect r, String label, Runnable press) {
        addRenderableWidget(new FocusCard(r, Component.literal(label), press));
    }

    /** Left and right of its name, while there is another place to go to. */
    private void arrows(Tidepool.Rect f) {
        List<CompoundTag> all = sheet().getList("Places", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
        if (all.size() < 2 || data.hall().isEmpty()) return;
        int at = 0, half = font.width(Tidepool.title(plate())) / 2 + 18;
        for (int i = 0; i < all.size(); i++) if (all.get(i).getString("Id").equals(sheet().getString("Id"))) at = i;
        for (int by : new int[]{-1, 1}) {
            CompoundTag to = all.get(Math.floorMod(at + by, all.size()));
            int x = by < 0 ? f.cx() - half - 14 : f.cx() + half;
            button(by < 0 ? "\u2190" : "\u2192", x, f.y() + 1, 14, 14, () -> send(TownHallActionPayload.SHEET, to.getString("Id")));
            widgetHovers.add(new Hover(new Tidepool.Rect(x, f.y() + 1, 14, 14), () -> List.of(to.getString("Name"))));
        }
    }

    /** A small button that opens something, and what it says. */
    private record Door(String label, List<String> says, boolean open, Runnable press) {
        static Door to(String page) {
            return new Door(TownTabs.pageLabel(page), List.of(Tidepool.tr("sheet.door." + page).split("\\|")), true, () -> TownTabs.go(page));
        }
    }

    /** Where the number that is picked can be changed. */
    private List<Door> links() {
        if (!own() || kind() == null) return List.of();
        return switch (kind()) {
            case PEOPLE -> List.of(Door.to(HallDoors.CITIZENS), Door.to(HallDoors.JOBS), Door.to(HallDoors.PLAYERS));
            case FOOD -> List.of(Door.to(HallDoors.GOODS), Door.to(HallDoors.ITEMS), Door.to(HallDoors.JOBS));
            case LOYALTY -> loyalty();
            case SECURITY -> List.of(Door.to(HallDoors.JOBS), Door.to(HallDoors.ARMY), Door.to(HallDoors.WAR_MAP));
            case MILITIA -> List.of(Door.to(HallDoors.ARMY), Door.to(HallDoors.WAR_MAP));
        };
    }

    private List<Door> loyalty() {
        var m = hall().mood();
        List<Door> out = new ArrayList<>();
        String party = !m.may() ? Tidepool.tr("town.mood.tip_rank") : m.unrest().equals("riot") ? Tidepool.tr("town.mood.tip_riot") : m.partyWait() > 0 ? Tidepool.tr("town.mood.tip_wait", m.partyWait())
                : Tidepool.tr("town.mood.tip_party", m.partyFood(), Tidepool.money(m.partyPrice()), MoodValue.PARTY_GAP.whole());
        out.add(new Door(Tidepool.tr("sheet.party"), List.of(party.split("\\|")), m.may() && m.partyWait() == 0 && !m.unrest().equals("riot"), () -> send(TownHallActionPayload.PARTY, "")));
        if (m.unrest().equals("protest"))
            out.add(new Door(Tidepool.tr("town.mood.promise_it"), List.of(Tidepool.tr("town.mood.tip_promise").split("\\|")), m.may(), () -> send(TownHallActionPayload.PROMISE, "")));
        if (m.rows().stream().anyMatch(r -> r.source().equals("anthem")))
            out.add(new Door(Tidepool.tr("town.anthem"), List.of(Tidepool.tr("town.anthem")), true, () -> send(TownHallActionPayload.ANTHEM, "")));
        return out;
    }

    /** Doors in rows of three along the foot of the card on the right. */
    private void doors(List<Door> all) {
        Tidepool.Rect r = why();
        int across = Math.max(1, Math.min(3, all.size())), w = (r.w() - 8 - (across - 1) * GAP) / across, lines = (all.size() + 2) / 3;
        for (int i = 0; i < all.size(); i++) {
            Door d = all.get(i);
            int x = r.x() + 4 + i % 3 * (w + GAP), y = r.bottom() - 3 - (lines - i / 3) * (DOOR + GAP) + GAP;
            button(d.label(), x, y, w, DOOR, d.press()).active = d.open();
            widgetHovers.add(new Hover(new Tidepool.Rect(x, y, w, DOOR), d::says));
        }
    }

    /** What the builders do with nothing to build. */
    private void work() {
        Tidepool.Rect b = below();
        if (b.h() == 0) return;
        StandingWork[] all = StandingWork.values();
        int w = (b.w() - 8 - (all.length - 1) * GAP) / all.length;
        for (int i = 0; i < all.length; i++) {
            StandingWork k = all[i];
            int x = b.x() + 4 + i * (w + GAP), y = b.bottom() - DOOR - 3;
            var button = button(Tidepool.tr("sheet.work." + k.id()), x, y, w, DOOR, () -> send(TownHallActionPayload.WORK, k.id()));
            button.active = may();
            button.primary(sheet().getString("Work").equals(k.id()));
            widgetHovers.add(new Hover(new Tidepool.Rect(x, y, w, DOOR), () -> {
                List<String> says = new ArrayList<>(List.of(Tidepool.tr("sheet.work." + k.id() + ".tip", k.each, StandingWork.HANDS).split("\\|")));
                if (!may()) says.add("- " + Tidepool.tr("sheet.work.rank"));
                return says;
            }));
        }
    }

    private static final int NEED = 11;

    /** Something that needs the player: the page that settles it, and what it says. */
    private record Need(String page, String says) {}

    /** What needs the player, the most pressing first, as many as fit. A welcome goes once its page has been opened. */
    private List<Need> todo() {
        List<Need> out = new ArrayList<>();
        int most = Math.max(1, (why().h() - 17) / NEED);
        for (String line : hall().needs()) {
            String[] f = line.split("\\|", 3);
            if (f.length < 3 || f[1].startsWith("town.needs.welcome.") && TownTabs.seen(f[0])) continue;
            out.add(new Need(f[0], f[2].isEmpty() ? Tidepool.tr(f[1]) : Tidepool.tr(f[1], f[2])));
            if (out.size() == most) break;
        }
        return out;
    }

    private Tidepool.Rect needAt(int i) {
        Tidepool.Rect r = why();
        return new Tidepool.Rect(r.x() + 3, r.y() + 15 + i * NEED, r.w() - 6, NEED);
    }

    private void needs() {
        List<Need> all = todo();
        for (int i = 0; i < all.size(); i++) {
            Need n = all.get(i);
            add(needAt(i), n.says(), () -> {
                if (n.page().equals(HallDoors.OVERVIEW)) pick(TOWN);
                else if (n.page().equals(RESHAPE)) pick(RESHAPE);
                else if (n.page().equals(HallDoors.MOOD)) pick(Kind.LOYALTY.name());
                else TownTabs.go(n.page());
            });
            widgetHovers.add(new Hover(needAt(i), () -> List.of(n.says())));
        }
    }

    /** The town itself: its bell, and all of it that is no number. */
    private void town() {
        Tidepool.Rect r = why();
        if (!hall().checks().isEmpty())
            button(Tidepool.tr("sheet.ring"), r.right() - 49, r.y() + 3, 46, DOOR, () -> send(TownHallActionPayload.RING, "")).primary().active = hall().checks().stream().allMatch(OpenTownHallPayload.Check::met);
        List<Door> all = new ArrayList<>(List.of(Door.to(HallDoors.LOOK),
                new Door(Tidepool.tr("town.rename"), List.of(Tidepool.tr("sheet.door.rename").split("\\|")), sheet().getBoolean("Leads"), () -> pick(RENAME)),
                new Door(Tidepool.tr("town.take_blueprint"), List.of(Tidepool.tr("sheet.door.blueprint").split("\\|")), may(), () -> send(TownHallActionPayload.BLUEPRINT, "")),
                Door.to(HallDoors.VEHICLES), Door.to(HallDoors.TOWNS), Door.to(HallDoors.TRIBE), Door.to(HallDoors.NEST), Door.to(HallDoors.CREATURES), Door.to(HallDoors.NESTS), Door.to(HallDoors.WAR_MAP)));
        if (sheet().getBoolean("Reshape")) all.add(3, new Door(Tidepool.tr("town.reshape"), List.of(Tidepool.tr("town.reshape.tip").split("\\|")), may(), () -> pick(RESHAPE)));
        doors(all);
    }

    /** Whether the citizens may level the town: what they do, and what they leave alone. */
    private void reshape() {
        Tidepool.Rect r = why();
        int y = r.bottom() - 21;
        button(Tidepool.tr("town.reshape.yes"), r.x() + 6, y, 86, 17, () -> send(TownHallActionPayload.RESHAPE, "yes")).primary().active = may();
        button(Tidepool.tr("town.reshape.no"), r.x() + 98, y, 60, 17, () -> send(TownHallActionPayload.RESHAPE, "no")).active = may();
    }

    private void rename() {
        Tidepool.Rect r = why();
        name = addRenderableWidget(new EditBox(font, r.x() + 7, r.y() + 20, r.w() - 14, 16, Component.literal(Tidepool.tr("town.name"))));
        name.setMaxLength(TownRules.MAX_NAME);
        name.setValue(hall().name());
        button(Tidepool.tr("town.rename"), r.x() + 6, r.y() + 42, 70, 17, () -> send(TownHallActionPayload.RENAME, name.getValue())).primary();
        setInitialFocus(name);
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    private String plate() {
        return Tidepool.fitTitle(font, sheet().getString("Name"), frame().w() - 110);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, plate(), f.cx(), f.y() + 4);
        hovers.clear();
        heroes(g, mouseX, mouseY);
        for (int i = 0; i < rows.size(); i++) row(g, rowAt(i), rows.get(i), mouseX, mouseY);
        Tidepool.Rect why = why();
        T.card(g, why.x(), why.y(), why.w(), why.h());
        if (picked.equals(RESHAPE)) {
            T.heading(g, font, Tidepool.tr("town.reshape"), why.x() + 5, why.y() + 4, why.w() - 10);
            wrap(g, Tidepool.tr("town.reshape.says"), why.x() + 5, why.y() + 18, why.w() - 10, T.cardText(), why.bottom() - 25);
        }
        if (picked.equals(RENAME)) T.heading(g, font, Tidepool.tr("town.rename"), why.x() + 5, why.y() + 4, why.w() - 10);
        else if (picked.equals(TOWN)) town(g, why);
        else if (picked.equals(MONEY)) causes(g, why, Tidepool.tr("sheet.why.money"), change(), " " + Tidepool.tr("sheet.a_day"), SheetTags.causes(sheet(), "Money"), Tidepool.tr("sheet.note.money"));
        else if (picked.isEmpty()) needs(g, why, mouseX, mouseY);
        else row().ifPresent(s -> why(g, why, s));
        if (own()) builders(g);
        else if (below().h() > 0) focus(g);
        tiles(g, mouseX, mouseY);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        for (Hover h : widgetHovers) if (h.at().contains(mouseX, mouseY)) {
            tip(g, h, mouseX, mouseY);
            return;
        }
        for (Hover h : hovers) if (h.at().contains(mouseX, mouseY)) {
            tip(g, h, mouseX, mouseY);
            return;
        }
    }

    private void tip(GuiGraphics g, Hover h, int mx, int my) {
        List<String> out = new ArrayList<>();
        for (String s : h.lines().get())
            for (var l : font.getSplitter().splitLines(s, 200, net.minecraft.network.chat.Style.EMPTY)) out.add(l.getString());
        T.tooltip(g, font, out, mx, my, width, height);
    }

    /** Who runs the place: the town's leader and whoever leads its garrison, or how a city is held. */
    private void heroes(GuiGraphics g, int mx, int my) {
        if (!sheet().contains("Governor")) return;
        Tidepool.Rect at = half(!own());
        CompoundTag who = sheet().getCompound("Governor");
        hero(g, at, who, "governor", () -> governor(who));
        if (governor != null && governor.lit(mx, my)) g.renderOutline(at.x(), at.y(), at.w(), at.h(), 0xFFFFE7A3);
        if (own()) {
            CompoundTag marshal = sheet().getCompound("Marshal");
            hero(g, half(true), marshal, "marshal", () -> List.of((name(marshal) + "|" + Tidepool.tr("sheet.marshal.tip")).split("\\|")));
            return;
        }
        Tidepool.Rect l = half(false);
        T.card(g, l.x(), l.y(), l.w(), HERO);
        String held = Tidepool.tr("sheet.held", sheet().getString("Held")), note = sheet().getString("Trouble"), says = note.isEmpty() ? Tidepool.tr("sheet.held.quiet") : note;
        g.drawString(font, Tidepool.fit(font, held, l.w() - 10), l.x() + 5, l.y() + 2, T.head(), false);
        g.drawString(font, Tidepool.fit(font, says, l.w() - 10), l.x() + 5, l.y() + 11, note.isEmpty() ? T.cardMuted() : BAD, false);
        hovers.add(new Hover(l, () -> List.of(held, says)));
    }

    private static String name(CompoundTag who) {
        return who.getString("Name").isEmpty() ? Tidepool.tr("sheet.nobody") : who.getString("Name");
    }

    private void hero(GuiGraphics g, Tidepool.Rect r, CompoundTag who, String role, Supplier<List<String>> tip) {
        String does = Tidepool.tr("sheet.hero." + role);
        var body = SheetTags.body(who);
        if (body.isPresent()) PartyKit.hero(g, font, r, name(who), does, body.get(), sheet().getInt("Colour"));
        else PartyKit.hero(g, font, r, name(who), does);
        hovers.add(new Hover(r, tip));
    }

    /** What the hero who governs gives the place, and what a click does. */
    private List<String> governor(CompoundTag who) {
        List<String> out = new ArrayList<>(List.of(name(who), Tidepool.tr(own() ? "sheet.governor.tip" : "sheet.governor.tip.city")));
        int loyalty = who.getInt("Loyalty"), income = who.getInt("Income");
        if (loyalty > 0) out.add("+ " + Tidepool.tr(own() ? "sheet.governor.loyalty" : "sheet.governor.loyalty.city", loyalty));
        if (income > 0) out.add("+ " + Tidepool.tr("sheet.governor.income", income));
        if (!who.getBoolean("Calm")) out.add("- " + Tidepool.tr("sheet.governor.unrest"));
        else if (!who.getString("Name").isEmpty() && loyalty == 0 && income == 0) out.add(Tidepool.tr("sheet.governor.nothing"));
        if (data.hall().isPresent())
            out.add(!who.getBoolean("May") ? "- " + Tidepool.tr("sheet.governor.rank") : !who.getBoolean("Heroes") ? "- " + Tidepool.tr("sheet.governor.no_heroes") : Tidepool.tr("sheet.governor.pick"));
        return out;
    }

    private static String icon(Kind k) {
        return switch (k) {
            case PEOPLE -> "role_idle";
            case FOOD -> "food";
            case LOYALTY -> "heart_social";
            case SECURITY -> "lock";
            case MILITIA -> "role_guard";
        };
    }

    private static int colour(Shown s) {
        double part = s.most() <= 0 ? 1 : s.row().value() / s.most();
        return switch (s.row().kind()) {
            case LOYALTY, SECURITY -> part < 0.35 ? BAD : part < 0.5 ? 0xFFC98A2B : GOOD;
            case FOOD -> s.subN() < 1 ? BAD : GOOD;
            default -> PartyKit.NAVY;
        };
    }

    private void row(GuiGraphics g, Tidepool.Rect r, Shown s, int mx, int my) {
        SheetRow row = s.row();
        if (row.kind().name().equals(picked) || r.contains(mx, my)) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
        else T.card(g, r.x(), r.y(), r.w(), r.h());
        String called = Tidepool.tr("sheet.row." + row.kind().id());
        int y = r.y() + 3;
        Tidepool.icon(g, icon(row.kind()), r.x() + 4, y - 1);
        g.drawString(font, called, r.x() + 16, y, T.head(), false);
        if (!s.word().isEmpty()) { // only seen from outside
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("sheet.rough." + s.word()), r.w() - 21), r.x() + 16, y + 10, T.cardText(), false);
            return;
        }
        String change = signed(row.change()), value = Tidepool.number((int) Math.round(row.value())) + (row.kind() == Kind.PEOPLE ? "/" + Tidepool.number((int) s.most()) : "");
        int right = r.right() - 5, gap = font.width("+000") + 2;
        Tidepool.right(g, font, change, right, y, row.change() > 0 ? GOOD : row.change() < 0 ? BAD : T.cardMuted(), false);
        Tidepool.right(g, font, value, right - gap, y, T.cardHead(), false);
        int from = r.x() + 16 + font.width(Tidepool.tr("sheet.row.security")) + 6, to = right - gap - font.width("000/000") - 4;
        if (s.most() > 0 && to - from > 24) T.bar(g, from, y + 2, to - from, row.value() / s.most(), colour(s));
        boolean poor = row.change() < 0 || s.sub().equals("security.few");
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("sheet.sub." + s.sub(), s.subN()), r.w() - 21), r.x() + 16, y + 10, poor ? BAD : T.cardMuted(), false);
    }

    /** A change as it is shown: whole, or with one digit behind the point where it is less than one. */
    static String signed(double n) {
        double a = Math.abs(n);
        if (a < 0.05) return "0";
        String s = a < 0.95 ? String.format(Locale.ROOT, "%.1f", a) : Tidepool.number((int) Math.round(a));
        return (n > 0 ? "+" : "-") + s;
    }

    // ---- the right side ----------------------------------------------------------------------------------------------

    private void why(GuiGraphics g, Tidepool.Rect r, Shown s) {
        SheetRow row = s.row();
        String kind = row.kind().id();
        if (!s.word().isEmpty()) {
            T.heading(g, font, Tidepool.tr("sheet.row." + kind), r.x() + 5, r.y() + 4, r.w() - 10);
            wrap(g, Tidepool.tr("sheet.rough"), r.x() + 5, r.y() + 18, r.w() - 10, T.cardText(), r.bottom() - 4);
            return;
        }
        String note = s.note().isEmpty() ? "" : Tidepool.tr("sheet.note." + s.note(), s.noteN());
        if (row.kind() == Kind.LOYALTY && own()) {
            var m = hall().mood();
            String unrest = m.unrest().isEmpty() ? "" : Tidepool.tr("town.mood." + m.unrest(), Tidepool.tr("town.mood.want." + m.cause()));
            note = !unrest.isEmpty() ? unrest : m.partying() ? Tidepool.tr("town.mood.partying") : Tidepool.tr("town.mood.pay", m.pay()) + ". " + note;
        }
        // A number that moves part of the way each day is explained by where it is heading.
        if (row.heads()) causes(g, r, Tidepool.tr("sheet.heads." + kind), 0, Tidepool.number((int) Math.round(row.heading())), row.causes(), note);
        else if (row.kind() == Kind.MILITIA || row.kind() == Kind.SECURITY || row.kind() == Kind.LOYALTY && sheet().getString("Kind").equals("rival"))
            causes(g, r, Tidepool.tr("sheet.made." + kind), 0, Tidepool.number((int) Math.round(row.value())), row.causes(), note);
        else causes(g, r, Tidepool.tr("sheet.why." + kind), row.change(), " " + Tidepool.tr("sheet.a_day"), row.causes(), note);
    }

    /** What makes a number: a line each with its share, and what to know about it. What finds no room is under the mouse. */
    private void causes(GuiGraphics g, Tidepool.Rect r, String title, double change, String total, List<Cause> causes, String note) {
        int x = r.x() + 5, w = r.w() - 10, right = r.right() - 5, y = r.y() + 4;
        String sum = total.startsWith(" ") ? signed(change) + total : total;
        Tidepool.right(g, font, sum, right, y, change > 0 ? GOOD : change < 0 ? BAD : T.cardHead(), false);
        g.drawString(font, Tidepool.title(Tidepool.fitTitle(font, title, w - font.width(sum) - 5)), x, y, T.head(), false);
        y += 12;
        boolean doors = !links().isEmpty();
        int bottom = r.bottom() - 4 - (doors ? DOOR + 2 : 0);
        var said = note.isEmpty() ? List.<net.minecraft.util.FormattedCharSequence>of() : font.split(Component.literal(note), w);
        int space = Math.max(1, (bottom - y - Math.min(2, said.size()) * LINE - (said.isEmpty() ? 0 : 3)) / LINE), show = causes.size() <= space ? causes.size() : space - 1;
        for (int i = 0; i < show; i++, y += LINE) {
            Cause c = causes.get(i);
            String n = c.n() == 0 ? "" : signed(c.n());
            Tidepool.right(g, font, n, right, y, c.n() > 0 ? GOOD : BAD, false);
            g.drawString(font, Tidepool.fit(font, words(c), w - font.width(n) - 4), x, y, T.cardText(), false);
            // A line of the town's mood says under the mouse what makes it, with the town's own numbers.
            if (own() && c.key().startsWith(MOOD_LINE) && c.args().size() == 2)
                hovers.add(new Hover(new Tidepool.Rect(x, y - 1, w, LINE), () -> List.of(Tidepool.tr("town.mood.tip." + c.key().substring(MOOD_LINE.length()), c.args().toArray()).split("\\|"))));
        }
        if (show < causes.size()) {
            g.drawString(font, Tidepool.tr("sheet.more", causes.size() - show), x, y, T.cardMuted(), false);
            y += LINE;
        }
        if (!said.isEmpty()) {
            g.fill(x, y + 1, right, y + 2, 0x55604A28);
            y += 4;
            for (var line : said) {
                if (y + 7 <= bottom + 1) g.drawString(font, line, x, y, T.cardMuted(), false);
                y += LINE;
            }
        }
        // Under the mouse only when something found no room: said twice it is in the way.
        boolean all = show == causes.size() && y - LINE + 7 <= bottom + 1 && causes.stream().allMatch(c -> font.width(words(c)) <= w - font.width(c.n() == 0 ? "" : signed(c.n())) - 4);
        if (!all) hovers.add(new Hover(new Tidepool.Rect(r.x(), r.y(), r.w(), bottom - r.y()), () -> {
            List<String> out = new ArrayList<>(List.of(title));
            for (Cause c : causes) out.add((c.n() == 0 ? "" : signed(c.n()) + " ") + words(c));
            if (!note.isEmpty()) out.add(note);
            return out;
        }));
    }

    private static final String MOOD_LINE = "loyalty.";

    private static String words(Cause c) {
        String mood = c.key().startsWith(MOOD_LINE) && !c.key().equals("loyalty.always") ? c.key().substring(MOOD_LINE.length()) : "";
        return mood.isEmpty() ? Tidepool.tr("sheet.cause." + c.key(), c.args().toArray()) : Tidepool.tr("town.mood.row." + mood);
    }

    private void needs(GuiGraphics g, Tidepool.Rect r, int mx, int my) {
        T.heading(g, font, Tidepool.tr("town.needs"), r.x() + 5, r.y() + 4, r.w() - 10);
        List<Need> all = todo();
        for (int i = 0; i < all.size(); i++) {
            Tidepool.Rect at = needAt(i);
            g.drawString(font, Tidepool.fit(font, "\u2022 " + all.get(i).says(), at.w() - 4), at.x() + 2, at.y() + 1, at.contains(mx, my) ? T.head() : T.cardText(), false);
        }
        if (all.isEmpty()) wrap(g, Tidepool.tr("sheet.needs.none"), r.x() + 5, r.y() + 17, r.w() - 10, T.cardMuted(), r.bottom() - 4);
    }

    /** What the bell and the next size ask for, and everything else there is to know, an icon each. */
    private void town(GuiGraphics g, Tidepool.Rect r) {
        var h = hall();
        int x = r.x() + 5, w = r.w() - 10, y = r.y() + 5, bottom = r.bottom() - 3 - 3 * (DOOR + GAP) - 2;
        g.drawString(font, Tidepool.title(Tidepool.fitTitle(font, h.checks().isEmpty() ? Tidepool.tr("town.top_level") : Tidepool.tr("sheet.bell", h.level() + 1), w - 48)), x, y, T.head(), false);
        y += 13;
        for (var c : h.checks()) {
            if (y + LINE > bottom) break;
            g.drawString(font, Tidepool.fit(font, c.label(), w), x, y, c.met() ? GOOD : BAD, false);
            y += LINE;
        }
        if (!h.nextSize().isEmpty() && y + LINE <= bottom) {
            String needs = h.growth().isEmpty() ? h.nextSize() : Tidepool.tr("sheet.next", h.nextSize(), String.join(", ", h.growth().stream().map(OpenTownHallPayload.Check::label).toList()));
            for (var l : font.split(Component.literal(needs), w).stream().limit(2).toList()) {
                if (y + LINE > bottom) break;
                g.drawString(font, l, x, y, T.cardText(), false);
                y += LINE;
            }
            hovers.add(new Hover(new Tidepool.Rect(x, y - 2 * LINE, w, 2 * LINE), () -> List.of(needs)));
        }
        stats(g, x, y + 3, w, bottom);
    }

    /** One thing to know about the town: its icon, a word or two, and its tooltip. */
    private record Stat(String icon, String label, List<String> tip) {}

    private void stats(GuiGraphics g, int x, int y, int w, int bottom) {
        List<Stat> all = new ArrayList<>();
        for (String line : hall().city().split("\n")) {
            String[] f = line.split("\t", 3);
            if (f.length < 3) continue;
            all.add(new Stat(f[0], f[1], List.of((f[2].startsWith("@") ? Tidepool.tr("town.tip." + f[2].substring(1)) : f[2]).split("\\|"))));
        }
        all.add(new Stat("path_middle", hall().style(), List.of(Tidepool.tr("town.style_tip"), hall().perk())));
        int at = x;
        for (int i = 0; i < all.size(); i++) {
            Stat s = all.get(i);
            int sw = 11 + font.width(s.label());
            if (at > x && at + sw > x + w) {
                at = x;
                y += 10;
            }
            boolean last = y + 20 > bottom && i < all.size() - 1 && at + sw + 6 + 11 + font.width(all.get(i + 1).label()) > x + w;
            if (y + 9 > bottom) return;
            if (last) { // no room for another row: the rest is under the mouse
                List<String> rest = new ArrayList<>(List.of(Tidepool.tr("town.stats_more")));
                for (Stat o : all.subList(i, all.size())) rest.add(o.label());
                g.drawString(font, "+" + (all.size() - i), at, y, T.cardMuted(), false);
                hovers.add(new Hover(new Tidepool.Rect(at, y - 1, 20, 10), () -> rest));
                return;
            }
            Tidepool.icon(g, s.icon(), at, y - 1);
            g.drawString(font, Tidepool.fit(font, s.label(), x + w - at - 11), at + 11, y, T.cardText(), false);
            hovers.add(new Hover(new Tidepool.Rect(at, y - 1, sw, 10), s::tip));
            at += sw + 6;
        }
    }

    /** What is going up, or what the builders do instead. */
    private void builders(GuiGraphics g) {
        Tidepool.Rect b = below();
        if (b.h() == 0) return;
        T.card(g, b.x(), b.y(), b.w(), b.h());
        int x = b.x() + 5, w = b.w() - 10, y = b.y() + 4, idle = sheet().getInt("Idle"), more = Math.max(0, sheet().getInt("Rising") - 1) + sheet().getInt("Planned");
        StandingWork work = StandingWork.byId(sheet().getString("Work"));
        String then = Tidepool.tr("sheet.idle", Tidepool.tr("sheet.work." + work.id()));
        if (sheet().contains("Building")) {
            double done = sheet().getDouble("Progress");
            String part = Math.round(done * 100) + "%";
            Tidepool.right(g, font, part, b.right() - 5, y, T.cardHead(), false);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("sheet.building", sheet().getString("Building")), w - font.width(part) - 4), x, y, T.head(), false);
            T.bar(g, x, y + 10, w, done, PartyKit.ADDED);
            g.drawString(font, Tidepool.fit(font, then, w), x, y + 18, T.cardMuted(), false);
            String waits = sheet().getString("Waits");
            hovers.add(new Hover(new Tidepool.Rect(b.x(), b.y(), b.w(), 26), () -> {
                List<String> out = new ArrayList<>(List.of(sheet().getString("Building"), sheet().getString("Effect")));
                if (!waits.isEmpty()) out.add("- " + Tidepool.tr("sheet.waits"));
                if (more > 0) out.add(Tidepool.tr("sheet.after", more));
                out.add(Tidepool.tr("sheet.idle.tip"));
                return out;
            }));
            return;
        }
        String gives = idle == 0 ? "" : "+" + work.gives(idle);
        Tidepool.right(g, font, gives, b.right() - 5, y, GOOD, false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("sheet.idle.now"), w - font.width(gives) - 4), x, y, T.head(), false);
        int builders = sheet().getInt("Builders");
        g.drawString(font, Tidepool.fit(font, builders == 0 ? Tidepool.tr("sheet.idle.nobody") : Tidepool.tr("sheet.gives." + work.id(), Math.min(StandingWork.HANDS, idle)), w), x, y + 11,
                builders == 0 ? BAD : T.cardMuted(), false);
        hovers.add(new Hover(new Tidepool.Rect(b.x(), b.y(), b.w(), 26), () -> List.of(Tidepool.tr("sheet.idle.now"), Tidepool.tr("sheet.idle.tip"))));
    }

    /** What a city the town holds was told to work for. */
    private void focus(GuiGraphics g) {
        Tidepool.Rect b = below();
        T.card(g, b.x(), b.y(), b.w(), b.h());
        int x = b.x() + 5, w = b.w() - 10;
        boolean has = sheet().contains("Focus");
        g.drawString(font, Tidepool.fit(font, has ? Tidepool.tr("sheet.focus", sheet().getString("Focus")) : Tidepool.tr("sheet.focus.none"), w - (has ? 50 : 0)), x, b.y() + 5, T.head(), false);
        String does = sheet().getString("Does"), says = has && !does.isEmpty() ? Character.toUpperCase(does.charAt(0)) + does.substring(1) + "." : Tidepool.tr("sheet.focus.how");
        wrap(g, says, x, b.y() + 18, w, T.cardMuted(), b.bottom() - 2);
        hovers.add(new Hover(b, () -> List.of(says)));
    }

    // ---- the tiles ---------------------------------------------------------------------------------------------------

    /** What the day's money adds up to. */
    private double change() {
        return SheetTags.causes(sheet(), "Money").stream().mapToDouble(Cause::n).sum();
    }

    private void tiles(GuiGraphics g, int mx, int my) {
        if (own()) {
            double day = change();
            tile(g, 0, Tidepool.tr("sheet.fund"), Tidepool.money(sheet().getInt("Fund")), T.text(), mx, my, true, "sheet.fund.tip");
            tile(g, 1, Tidepool.tr("sheet.day"), signed(day), day < 0 ? BAD : T.text(), mx, my, true, "sheet.day.tip");
            tile(g, 2, Tidepool.tr("sheet.grow"), Tidepool.tr("sheet.size", hall().size(), hall().level()), T.text(), mx, my, true, "sheet.grow.tip");
            return;
        }
        tile(g, 0, Tidepool.tr("sheet.city.size"), Tidepool.tr("sheet.size", sheet().getString("Size"), sheet().getInt("Level")), T.text(), mx, my, false, "sheet.city.size.tip");
        tile(g, 1, Tidepool.tr("sheet.city.ways"), sheet().getString("Ways"), T.text(), mx, my, false, "sheet.city.ways.tip");
        if (sheet().contains("Pays")) tile(g, 2, Tidepool.tr("sheet.city.pays"), Tidepool.money(sheet().getInt("Pays")), T.text(), mx, my, false, "sheet.city.pays.tip");
    }

    private void tile(GuiGraphics g, int i, String label, String value, int colour, int mx, int my, boolean opens, String tip) {
        Tidepool.Rect r = tile(i);
        PartyKit.stat(g, font, r.x(), r.y(), r.w() + 2, label, value, colour);
        if (opens && (r.contains(mx, my) || i == 1 && picked.equals(MONEY) || i == 2 && picked.equals(TOWN))) g.renderOutline(r.x(), r.y(), r.w(), r.h(), PartyKit.BRASS);
        hovers.add(new Hover(r, () -> List.of(Tidepool.tr(tip).split("\\|"))));
    }

    private void wrap(GuiGraphics g, String text, int x, int y, int w, int colour, int bottom) {
        for (var line : font.split(Component.literal(text), w)) {
            if (y + 8 > bottom) return;
            g.drawString(font, line, x, y, colour, false);
            y += LINE;
        }
    }

    // ---- for pictures ------------------------------------------------------------------------------------------------

    /** Picks a row or a tile as a click would. */
    static void show(String what) {
        if (Minecraft.getInstance().screen instanceof TownSheetScreen s) {
            s.picked = what;
            s.rebuildWidgets();
        }
    }
}
