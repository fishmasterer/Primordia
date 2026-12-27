package dev.primordia.neoforge.client;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.war.PartyDraft;
import dev.primordia.core.civ.war.PartyDraft.Step;
import dev.primordia.core.civ.war.PartyDraft.What;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.PartyActionPayload;
import dev.primordia.neoforge.network.PartyActionPayload.Action;
import dev.primordia.neoforge.network.PartyPayload;
import dev.primordia.neoforge.network.PartyPayload.Hero;
import dev.primordia.neoforge.network.PartyPayload.Up;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The Party screen (docs/squads.md), laid out as Bannerlord's: the player's own party on the right and the town's garrison on the
 * left, those with a name as cards above and a row for each troop under them. A click on a row moves some of it across, and the
 * buttons on it raise or dismiss some. Nothing is settled until Done; the numbers are the server's own rules
 * ({@link PartyDraft}) applied to what it sent, and each says on hover what it is made of.
 */
public final class PartyScreen extends Screen {
    private static final Theme T = Theme.CIV;
    static final int BAD = 0xFFB0362B, GOOD = 0xFF3E7A34;
    private static final int WARM = 0xFFB07A1C, PALE = 0xFFCBB98F;
    private static final int ROW = 27, HEROES = 25, HEADS = 12, FOOT = 42;
    private static final String[] ROMAN = {"I", "II", "III", "IV", "V", "VI"};
    /** What one click does: to one, to five, or to all of them. */
    private static final int[] AMOUNTS = {1, 5, Integer.MAX_VALUE};

    private static PartyPayload view = PartyPayload.NONE;
    /** Which of {@link #AMOUNTS} a click does without a key held; kept while the game runs. */
    private static int amount;

    private PartyDraft draft;
    private int leftScroll, rightScroll;
    /** The row whose Dismiss was clicked once. */
    private String sure = "";
    private final List<Row> rows = new ArrayList<>();

    /** One stack where it is shown. */
    private record Row(boolean mine, Squad s, FocusCard card) {}

    /** What says more about itself under the mouse. */
    private record Hover(Tidepool.Rect at, Supplier<List<String>> lines) {}

    private final List<Hover> hovers = new ArrayList<>();

    private PartyScreen() {
        super(Component.translatable("primordia.ui.party.title"));
        draft = PartyDraft.of(view.party(), view.garrison());
    }

    // ---- opening it --------------------------------------------------------------------------------------------------

    /** Asks the server for it. */
    static void ask() {
        PacketDistributor.sendToServer(PartyActionPayload.of(Action.ASK));
    }

    static void got(PartyPayload msg) {
        view = msg;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof PartyScreen s) {
            s.draft = PartyDraft.of(msg.party(), msg.garrison());
            s.rebuildWidgets();
        } else if (msg.open()) mc.setScreen(new PartyScreen());
    }

    static void forget() {
        view = PartyPayload.NONE;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- where things are --------------------------------------------------------------------------------------------

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, 400, 230);
    }

    /** One of the two columns, the player's own on the right. */
    private Tidepool.Rect column(boolean mine) {
        Tidepool.Rect f = frame();
        int w = (f.w() - 24) / 2, top = f.y() + 22;
        return new Tidepool.Rect(mine ? f.right() - 9 - w : f.x() + 9, top, w, f.bottom() - FOOT - top);
    }

    private int rowsTop(boolean mine) {
        return column(mine).y() + HEADS + HEROES;
    }

    private int fits() {
        return Math.max(1, (column(true).bottom() - rowsTop(true)) / ROW);
    }

    private static List<Squad> sorted(Roster r) {
        return r.stacks().stream().sorted(Comparator.comparing(Squad::rank).reversed().thenComparing(PartyDraft::kind).thenComparing(Squad::species)).toList();
    }

    private boolean garrison() {
        return view.apart().isEmpty();
    }

    /** Whether troops can be moved across. */
    private boolean moves() {
        return garrison() && view.commands();
    }

    private static int most(boolean mine) {
        return mine ? view.numbers().most() : view.numbers().garrisonMost();
    }

    private static long day() {
        return view.numbers().day();
    }

    // ---- widgets -----------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        rows.clear();
        if (garrison()) rows(false);
        else away();
        rows(true);
        Tidepool.Rect f = frame(), left = column(false), right = column(true);
        int by = f.bottom() - 21, third = (right.w() - 6) / 3;
        if (garrison()) {
            var call = button("call_up", left.x(), by, Math.min(80, left.w() / 2), b -> send(Action.CALL_UP));
            call.active = view.commands() && !draft.changed() && view.numbers().able() > 0 && view.garrison().size() < view.numbers().garrisonMost();
        }
        String much = AMOUNTS[amount] == Integer.MAX_VALUE ? Tidepool.tr("party.all") : "\u00d7" + AMOUNTS[amount];
        addRenderableWidget(TidepoolButton.of(Component.literal(much), b -> {
            amount = (amount + 1) % AMOUNTS.length;
            rebuildWidgets();
        }, left.right() - 34, by, 34, 15).theme(T));
        button("reset", right.x(), by, third, b -> {
            draft = PartyDraft.of(view.party(), view.garrison());
            rebuildWidgets();
        }).active = draft.changed();
        button("cancel", right.x() + third + 3, by, third, b -> onClose());
        button("done", right.right() - third, by, third, b -> {
            if (draft.changed()) PacketDistributor.sendToServer(new PartyActionPayload(Action.DONE, draft.steps()));
            onClose();
        }).primary().active = problem().isEmpty();
    }

    private TidepoolButton button(String key, int x, int y, int w, net.minecraft.client.gui.components.Button.OnPress press) {
        return addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.party." + key), press, x, y, w, 15).theme(T));
    }

    private static void send(Action a) {
        PacketDistributor.sendToServer(PartyActionPayload.of(a));
    }

    /** Away from home the left side is what the party can be told instead. */
    private void away() {
        if (view.state().isEmpty()) return;
        Tidepool.Rect c = column(false);
        int y = c.y() + 74;
        for (Action a : List.of(Action.MARCH, Action.CAMP, Action.HOME)) {
            button("order." + a.name().toLowerCase(Locale.ROOT), c.x() + 10, y, c.w() - 20, b -> send(a)).active = !view.state().equals(a.name());
            y += 18;
        }
    }

    private void rows(boolean mine) {
        List<Squad> all = sorted(draft.side(mine));
        Tidepool.Rect c = column(mine);
        int fits = fits(), scroll = Math.max(0, Math.min(mine ? rightScroll : leftScroll, all.size() - fits));
        if (mine) rightScroll = scroll;
        else leftScroll = scroll;
        for (int i = 0; i < Math.min(fits, all.size()); i++) {
            Squad s = all.get(i + scroll);
            Tidepool.Rect r = new Tidepool.Rect(c.x(), rowsTop(mine) + i * ROW, c.w() - (all.size() > fits ? 5 : 0), ROW - 2);
            FocusCard card = new FocusCard(r, Component.literal(name(s)), () -> {
                if (moves()) step(new Step(What.MOVE, mine, s.species(), PartyDraft.kind(s), "", much()));
            });
            addRenderableWidget(card);
            rows.add(new Row(mine, s, card));
            int x = r.right() - 14, y = r.y() + 12;
            if (mine || moves()) {
                String id = mine + PartyDraft.kind(s) + s.species();
                addRenderableWidget(TidepoolButton.of(Component.literal(sure.equals(id) ? "!" : "\u00d7"), b -> {
                    if (sure.equals(id)) step(new Step(What.DISMISS, mine, s.species(), PartyDraft.kind(s), "", much()));
                    else {
                        sure = id;
                        rebuildWidgets();
                    }
                }, x, y, 11, 11).theme(T));
                hoverButton(x, y, () -> List.of(Tidepool.tr(sure.equals(id) ? "party.dismiss.sure" : "party.dismiss", muchSaid(s.size()), name(s))));
            }
            List<Troop> next = s.troop().map(Troop::next).orElse(List.of());
            for (int k = next.size() - 1; k >= 0; k--) {
                Troop to = next.get(k);
                Up up = up(s, to).orElse(null);
                if (up == null || !mine && !moves()) continue;
                x -= 13;
                boolean can = SquadRules.raises(s) > 0 && up.stops().isEmpty() && (up.price() == 0 || view.spends() && fund() >= up.price());
                TidepoolButton b = addRenderableWidget(TidepoolButton.of(Component.literal("\u2191"), z ->
                        step(new Step(What.RAISE, mine, s.species(), PartyDraft.kind(s), to.id(), affords(up))), x, y, 11, 11).theme(T));
                b.active = can;
                if (can) b.primary();
                hoverButton(x, y, () -> upgrade(s, up, to));
            }
        }
    }

    /** What the buttons of the rows say; kept with the widgets, as they stay where they are until those are made anew. */
    private final List<Hover> buttonHovers = new ArrayList<>();

    private void hoverButton(int x, int y, Supplier<List<String>> lines) {
        buttonHovers.add(new Hover(new Tidepool.Rect(x, y, 11, 11), lines));
    }

    @Override
    protected void rebuildWidgets() {
        buttonHovers.clear();
        super.rebuildWidgets();
    }

    private void step(Step s) {
        draft = draft.with(s, day());
        sure = "";
        rebuildWidgets();
    }

    /** How many one click means: what the button says, five with Shift held, all with Control. */
    private static int much() {
        return hasControlDown() ? Integer.MAX_VALUE : hasShiftDown() ? 5 : AMOUNTS[amount];
    }

    private static String muchSaid(int size) {
        return Tidepool.number(Math.min(size, much()));
    }

    /** No more than the town's fund still pays for. */
    private int affords(Up up) {
        return up.price() == 0 ? much() : Math.min(much(), fund() / up.price());
    }

    // ---- what the numbers are ----------------------------------------------------------------------------------------

    private static Optional<Up> up(Squad s, Troop to) {
        return s.troop().flatMap(from -> view.steps().stream().filter(u -> u.species().equals(s.species()) && u.from().equals(from.id()) && u.to().equals(to.id())).findFirst());
    }

    /** What the raises so far take from the town's fund. */
    private int cost() {
        int n = 0;
        PartyDraft at = PartyDraft.of(view.party(), view.garrison());
        for (Step s : draft.steps()) {
            if (s.what() == What.RAISE) n += at.raises(s) * at.stack(s.mine(), s.species(), s.kind()).flatMap(x -> Troop.byId(s.to()).flatMap(to -> up(x, to))).map(Up::price).orElse(0);
            at = at.with(s, day());
        }
        return n;
    }

    private int fund() {
        return view.numbers().fund() - cost();
    }

    /** Why it can't be settled like this, or "". */
    private String problem() {
        int over = draft.other().size() - Math.max(view.garrison().size(), view.numbers().garrisonMost());
        return garrison() && over > 0 ? Tidepool.tr("party.garrison_over", over) : "";
    }

    private static int wage(Roster r) {
        return r.stacks().stream().mapToInt(s -> CivTuning.money(SquadRules.wage(s))).sum();
    }

    private List<RosterRules.Reason> reasons() {
        return RosterRules.reasons(draft.party(), view.numbers().most(), view.numbers().hungry(), view.numbers().spirit());
    }

    /** What the party carries, once it is packed from the store beside it. */
    private int food() {
        int pack = garrison() ? RosterRules.eats(draft.party().size()) * RosterRules.PACK_DAYS : 0;
        return Math.max(view.numbers().food(), Math.min(pack, view.numbers().food() + view.numbers().store()));
    }

    static String roman(int tier) {
        return ROMAN[Math.max(1, Math.min(ROMAN.length, tier)) - 1];
    }

    private static Optional<Genome> body(UUID species) {
        return view.bodies().stream().filter(b -> b.id().equals(species)).findFirst();
    }

    private static String name(Squad s) {
        return s.troop().map(t -> Tidepool.tr("troop." + t.id())).orElseGet(() -> Tidepool.tr("army.tier." + s.rank().tier()));
    }

    // ---- what hovers say ---------------------------------------------------------------------------------------------

    private List<String> about(Squad s, boolean mine) {
        List<String> out = new ArrayList<>(List.of(name(s) + " " + roman(s.rank().tier()), body(s.species()).map(Genome::name).orElse("")));
        int fit = s.fit(day()), hurt = s.size() - fit;
        out.add(Tidepool.tr("party.row.fit", fit) + (hurt == 0 ? "" : ", " + Tidepool.tr("party.row.hurt", hurt)));
        if (hurt > 0) out.add(Tidepool.tr(mine ? "party.row.mend_road" : "party.row.mend_home"));
        s.troop().ifPresent(t -> {
            out.add(Tidepool.tr("army.group." + t.role().group().name().toLowerCase(Locale.ROOT)));
            if (!t.next().isEmpty()) {
                out.add(Tidepool.tr("party.row.xp", Tidepool.number(s.xp()), Tidepool.number(s.rank().lesson())));
                out.add(Tidepool.tr("party.row.ready", SquadRules.raises(s)));
            }
        });
        out.add(Tidepool.tr("party.row.wage", Tidepool.number(CivTuning.money(SquadRules.wage(s))), Tidepool.number(CivTuning.money(SquadRules.wage(s.withSize(1))))));
        if (s.unpaid() > 0) out.add(Tidepool.tr("party.row.unpaid", s.unpaid()));
        if (moves()) out.add(Tidepool.tr(mine ? "party.row.move_left" : "party.row.move_right"));
        return out;
    }

    private List<String> upgrade(Squad s, Up up, Troop to) {
        List<String> out = new ArrayList<>(List.of(Tidepool.tr("party.up", Tidepool.tr("troop." + to.id()), roman(to.tier()))));
        need(out, SquadRules.raises(s) > 0, Tidepool.tr("party.up.xp", Tidepool.number(s.xp()), Tidepool.number(s.rank().lesson())));
        need(out, !up.stops().contains("barracks"), Tidepool.tr("army.need.barracks", SquadRules.barracksFor(Squad.Rank.at(to.tier()))));
        need(out, !up.stops().contains("part"), Tidepool.tr("army.need.part", roman(to.partTier())));
        need(out, !up.stops().contains("body"), Tidepool.tr("army.need.body"));
        if (up.price() > 0) {
            need(out, fund() >= up.price(), Tidepool.tr("party.up.cost", Tidepool.number(up.price()), view.town()));
            if (!view.spends()) need(out, false, Tidepool.tr("party.up.not_yours"));
        }
        if (SquadRules.raises(s) > 0) out.add(Tidepool.tr("party.row.ready", SquadRules.raises(s)));
        return out;
    }

    private static void need(List<String> out, boolean met, String what) {
        out.add((met ? "\u00a7a\u2714 " : "\u00a7c\u2718 ") + what);
    }

    private static String signed(int n) {
        return n > 0 ? "+" + n : String.valueOf(n);
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        renderBackground(g, mx, my, partialTick);
        hovers.clear();
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.tr("party.title"), f.cx(), f.y() + 4);
        head(g, true, Tidepool.tr("party.yours"));
        if (garrison()) head(g, false, Tidepool.tr("party.garrison", view.town()));
        heroes(g, true, view.heroes());
        if (garrison()) heroes(g, false, view.leaders());
        else apart(g);
        for (Row r : rows) row(g, r, r.card().lit(mx, my));
        for (boolean mine : new boolean[] {false, true}) if (mine || garrison()) {
            int all = draft.side(mine).stacks().size();
            Tidepool.Rect c = column(mine);
            if (all == 0) NestFrame.wrapped(g, font, Tidepool.tr(mine ? "party.none" : "party.garrison.none"), c.x() + 2, rowsTop(mine) + 4, c.w() - 6, T.muted());
            bar(g, c.right() - 3, rowsTop(mine), fits(), all, mine ? rightScroll : leftScroll);
        }
        foot(g, f);
        for (Renderable r : renderables) r.render(g, mx, my, partialTick);
        List<String> says = null;
        for (Hover h : buttonHovers) if (h.at().contains(mx, my)) says = h.lines().get();
        if (says == null) for (Hover h : hovers) if (h.at().contains(mx, my)) says = h.lines().get();
        if (says == null) for (Row r : rows) if (r.card().lit(mx, my) && (r.card().isMouseOver(mx, my) || getFocused() == r.card())) says = about(r.s(), r.mine());
        if (says != null) T.tooltip(g, font, says.stream().filter(s -> !s.isEmpty()).toList(), mx, my, width, height);
    }

    private void head(GuiGraphics g, boolean mine, String title) {
        Tidepool.Rect c = column(mine);
        int size = draft.side(mine).size(), most = most(mine);
        String count = size + " / " + most;
        int w = font.width(count);
        T.heading(g, font, Tidepool.fitTitle(font, title, c.w() - w - 10), c.x(), c.y(), c.w() - w - 6);
        Tidepool.right(g, font, count, c.right(), c.y() + 1, size > most ? BAD : T.text(), false);
        hovers.add(new Hover(new Tidepool.Rect(c.right() - w, c.y(), w, 10), () -> {
            List<String> out = new ArrayList<>(List.of(Tidepool.tr(mine ? "party.size" : "party.garrison.size", size, most)));
            if (mine) {
                out.add("+" + RosterRules.PARTY + " " + Tidepool.tr("party.size.base"));
                out.add((view.numbers().marshal() ? "+" + RosterRules.MARSHAL : "\u00a77+0") + " " + Tidepool.tr("party.size.marshal", RosterRules.MARSHAL));
            } else out.add(Tidepool.tr("party.garrison.size.why", RosterRules.GARRISON));
            if (size > most) out.add("\u00a7c" + Tidepool.tr(mine ? "party.size.over" : "party.garrison.over"));
            return out;
        }));
    }

    /** Those with a name: a card each, in a row of their own above the troops. */
    private void heroes(GuiGraphics g, boolean mine, List<Hero> who) {
        Tidepool.Rect c = column(mine);
        int y = c.y() + HEADS, w = 27;
        if (who.isEmpty()) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("party.no_leader"), c.w()), c.x() + 2, y + 7, T.muted(), false);
            return;
        }
        for (int i = 0; i < Math.min(who.size(), c.w() / w); i++) {
            Hero h = who.get(i);
            Tidepool.Rect r = new Tidepool.Rect(c.x() + i * w, y, w - 2, HEROES - 3);
            NestFrame.portraitWell(g, r.x(), r.y(), r.w(), r.h());
            TroopLooks.portrait(g, h.body(), null, view.numbers().colour(), r.x(), r.y(), r.w(), r.h());
            hovers.add(new Hover(r, () -> List.of(h.name(), Tidepool.tr(!mine ? "party.hero.drills" : h.pips() == 0 ? "party.hero.you" : "party.hero.with"), Tidepool.tr("party.hero.never"))));
        }
        if (who.size() == 1) g.drawString(font, Tidepool.fit(font, who.getFirst().name(), c.w() - w - 4), c.x() + w + 3, y + 7, T.text(), false);
    }

    private void apart(GuiGraphics g) {
        Tidepool.Rect c = column(false);
        T.heading(g, font, Tidepool.tr("party.orders"), c.x(), c.y(), c.w());
        NestFrame.wrapped(g, font, Tidepool.tr("party.apart." + view.apart(), view.town()), c.x() + 2, c.y() + HEADS + 4, c.w() - 6, T.muted());
    }

    private void row(GuiGraphics g, Row row, boolean lit) {
        Squad s = row.s();
        Tidepool.Rect r = new Tidepool.Rect(row.card().getX(), row.card().getY(), row.card().getWidth(), row.card().getHeight());
        if (lit) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
        else T.card(g, r.x(), r.y(), r.w(), r.h());
        NestFrame.portraitWell(g, r.x() + 2, r.y() + 2, 28, r.h() - 4);
        body(s.species()).ifPresent(b -> TroopLooks.portrait(g, b, s.troop().orElse(null), view.numbers().colour(), r.x() + 2, r.y() + 2, 28, r.h() - 4));
        int fit = s.fit(day()), hurt = s.size() - fit, x = r.x() + 33;
        String well = String.valueOf(fit), ill = hurt == 0 ? "" : "+" + hurt;
        int right = r.right() - 5;
        if (hurt > 0) Tidepool.right(g, font, ill, right, r.y() + 3, BAD, false);
        Tidepool.right(g, font, well, right - font.width(ill), r.y() + 3, T.cardHead(), false);
        g.drawString(font, Tidepool.fit(font, name(s), right - x - font.width(well + ill) - 4), x, r.y() + 3, T.cardHead(), false);
        int tier = s.rank().tier();
        for (int i = 0; i < ROMAN.length; i++) pip(g, x + 2 + i * 6, r.y() + 15, i < tier ? WARM : PALE);
        int learns = SquadRules.needs(s);
        if (learns > 0 && s.troop().isPresent()) T.bar(g, x, r.y() + 19, 36, Math.min(1, (double) (s.xp() % Math.max(1, s.rank().lesson())) / s.rank().lesson() + (SquadRules.raises(s) == s.size() ? 1 : 0)), SquadRules.ready(s) ? GOOD : 0xFF4F7FB0);
        if (s.unpaid() > 0) g.drawString(font, Tidepool.tr("party.unpaid"), x + 40, r.y() + 13, BAD, false);
    }

    private static void pip(GuiGraphics g, int x, int y, int colour) {
        g.fill(x - 1, y - 2, x + 1, y + 2, colour);
        g.fill(x - 2, y - 1, x + 2, y + 1, colour);
    }

    /** The mark beside a list of more than fits. */
    private static void bar(GuiGraphics g, int x, int y, int fits, int all, int scroll) {
        if (all <= fits) return;
        int h = fits * ROW - 2, th = h * fits / all, ty = y + (h - th) * scroll / (all - fits);
        g.fill(x, y, x + 3, y + h, 0xFFBFAE88);
        g.fill(x, ty, x + 3, ty + th, 0xFF7A5A22);
    }

    /** What both sides cost, and how the party is: each a word and a number, and what it is made of under the mouse. */
    private void foot(GuiGraphics g, Tidepool.Rect f) {
        int y = f.bottom() - FOOT + 4;
        Tidepool.Rect left = column(false), right = column(true);
        Roster mine = draft.party();
        String problem = problem();
        if (!problem.isEmpty()) g.drawString(font, Tidepool.fit(font, problem, left.w()), left.x(), y, BAD, false);
        else {
            int cost = cost();
            stat(g, left.x(), y, left.w() / 2, "fund", Tidepool.number(fund()), cost > 0 ? WARM : T.text(), () -> {
                List<String> out = new ArrayList<>(List.of(Tidepool.tr("party.fund", view.town()), Tidepool.number(view.numbers().fund()) + " " + Tidepool.tr("party.fund.now")));
                if (cost > 0) out.add("-" + Tidepool.number(cost) + " " + Tidepool.tr("party.fund.raises"));
                return out;
            });
            if (garrison()) stat(g, left.x() + left.w() / 2, y, left.w() / 2, "wages", Tidepool.number(wage(draft.other())), T.text(), () -> wages(draft.other(), true));
        }
        int col = right.w() / 4;
        List<RosterRules.Reason> why = reasons();
        int morale = RosterRules.morale(why), days = RosterRules.days(food(), mine.size());
        stat(g, right.x(), y, col, "wages", Tidepool.number(wage(mine)), T.text(), () -> wages(mine, false));
        stat(g, right.x() + col, y, col, "food", mine.isEmpty() ? "-" : String.valueOf(days), !mine.isEmpty() && days < 1 ? BAD : T.text(), () -> List.of(
                Tidepool.tr("party.food"), Tidepool.tr("party.food.has", food()), Tidepool.tr("party.food.eats", RosterRules.eats(mine.size()), RosterRules.EAT), Tidepool.tr("party.food.pack", RosterRules.PACK_DAYS)));
        stat(g, right.x() + 2 * col, y, col, "pace", mine.isEmpty() ? "-" : String.format(Locale.ROOT, "%.1f", PartyRules.march(mine.stacks())), T.text(), () -> {
            List<String> out = new ArrayList<>(List.of(Tidepool.tr("party.pace")));
            mine.stacks().stream().min(Comparator.comparingDouble(s -> PartyRules.pace(List.of(s)))).ifPresent(s -> out.add(Tidepool.tr("party.pace.slowest", name(s))));
            return out;
        });
        stat(g, right.x() + 3 * col, y, col, "morale", mine.isEmpty() ? "-" : String.valueOf(morale), mine.isEmpty() || morale >= 40 ? T.text() : BAD, () -> {
            List<String> out = new ArrayList<>(List.of(Tidepool.tr("party.morale", morale)));
            for (RosterRules.Reason r : why) out.add((r.key().equals("base") ? "" : r.amount() > 0 ? "\u00a7a" : "\u00a7c") + signed(r.amount()) + " " + Tidepool.tr("party.morale." + r.key()));
            out.add(Tidepool.tr("party.morale.does"));
            return out;
        });
    }

    private static List<String> wages(Roster r, boolean garrison) {
        List<String> out = new ArrayList<>(List.of(Tidepool.tr("party.wages", Tidepool.number(wage(r)))));
        for (Squad s : sorted(r).subList(0, Math.min(8, r.stacks().size()))) out.add(Tidepool.number(CivTuning.money(SquadRules.wage(s))) + "  " + s.size() + " " + name(s));
        out.add(Tidepool.tr("party.wages.who", view.town()));
        if (garrison) out.add(Tidepool.tr("party.garrison.eats", RosterRules.eats(r.size())));
        return out;
    }

    private void stat(GuiGraphics g, int x, int y, int w, String key, String value, int colour, Supplier<List<String>> says) {
        String label = Tidepool.tr("party.stat." + key);
        g.drawString(font, Tidepool.fit(font, label, w - 2), x, y, T.muted(), false);
        g.drawString(font, value, x, y + 9, colour, false);
        hovers.add(new Hover(new Tidepool.Rect(x, y, w - 2, 18), says));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int by = (int) -Math.signum(dy);
        if (by == 0) return false;
        if (mx >= column(true).x() - 3) rightScroll += by;
        else leftScroll += by;
        rebuildWidgets();
        return true;
    }

    // ---- for pictures ------------------------------------------------------------------------------------------------

    /** Opens it with this in it, whatever the server knows. */
    static void forShots(PartyPayload msg) {
        view = msg;
        Minecraft.getInstance().setScreen(new PartyScreen());
    }
}
