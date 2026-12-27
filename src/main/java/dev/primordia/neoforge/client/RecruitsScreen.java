package dev.primordia.neoforge.client;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.war.Offers;
import dev.primordia.core.civ.war.PartyDraft;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.RecruitsActionPayload;
import dev.primordia.neoforge.network.RecruitsPayload;
import dev.primordia.neoforge.network.RecruitsPayload.Slot;
import dev.primordia.neoforge.network.RecruitsPayload.Voice;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The Recruits screen (docs/squads.md), laid out as Bannerlord's: those who offer troops on the left, each with three places for
 * recruits beside them, and the player's party on the right with whoever is in the cart already in it. Nobody is hired and nothing
 * is paid until Recruit.
 */
public final class RecruitsScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int VOICE = 35, ROW = 20, HEADS = 13, FOOT = 37;

    private static RecruitsPayload view = RecruitsPayload.NONE;

    /** One place for a recruit: whose, and which of theirs. */
    private record Pick(int voice, int slot) {}

    private record Tile(Pick pick, FocusCard card) {}

    private record Hover(Tidepool.Rect at, Supplier<List<String>> lines) {}

    private final Set<Pick> cart = new LinkedHashSet<>();
    private final List<Tile> tiles = new ArrayList<>();
    private final List<Hover> hovers = new ArrayList<>();
    private int scroll, voiceScroll;
    /** Whether taking them by force was clicked once. */
    private boolean sure;

    private RecruitsScreen() {
        super(Component.translatable("primordia.ui.recruits.title", view.place()));
    }

    /** Asks how things are now: the fund, once a companion was hired from it. */
    static void again() {
        PacketDistributor.sendToServer(new RecruitsActionPayload(false, List.of()));
    }

    /** What the server says about a place: it opens the screen, or tells an open one how things are now. */
    static void got(RecruitsPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof RecruitsScreen s) {
            view = msg;
            s.cart.clear();
            s.sure = false;
            s.rebuildWidgets();
        } else if (msg.open()) {
            view = msg;
            mc.setScreen(new RecruitsScreen());
        }
    }

    static void forget() {
        view = RecruitsPayload.NONE;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- where things are --------------------------------------------------------------------------------------------

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, 400, 230);
    }

    private Tidepool.Rect column(boolean mine) {
        Tidepool.Rect f = frame();
        int w = (f.w() - 24) / 2, top = f.y() + 22;
        return new Tidepool.Rect(mine ? f.right() - 9 - w : f.x() + 9, top, w, f.bottom() - FOOT - top);
    }

    private int fits(int row) {
        return Math.max(1, (column(true).h() - HEADS) / row);
    }

    private Tidepool.Rect voice(int shown) {
        Tidepool.Rect c = column(false);
        return new Tidepool.Rect(c.x(), c.y() + HEADS + shown * VOICE, c.w() - (view.voices().size() > fits(VOICE) ? 5 : 0), VOICE - 1);
    }

    private static int tileWidth(Tidepool.Rect v) {
        return Math.min(32, (v.w() - 66) / 3 - 2);
    }

    // ---- the cart ----------------------------------------------------------------------------------------------------

    private static Slot slot(Pick p) {
        return view.voices().get(p.voice()).slots().get(p.slot());
    }

    private static boolean offers(Slot s) {
        return !s.troop().isEmpty() && s.needs() == 0;
    }

    private int cost() {
        return cart.stream().mapToInt(p -> slot(p).price()).sum();
    }

    /** What keeps one more from the cart: a key under {@code recruits.stop}, or "". */
    private String stop(Slot s) {
        return !view.stop().isEmpty() ? view.stop() : view.party().size() + (cart.size() + 1) * Offers.BAND > view.numbers().most() ? "full" : cost() + s.price() > view.numbers().fund() ? "poor" : "";
    }

    private void toggle(Pick p) {
        if (!cart.remove(p) && offers(slot(p)) && stop(slot(p)).isEmpty()) cart.add(p);
        rebuildWidgets();
    }

    /** The party as it will be, the new ones apart from those who are there. */
    private List<Squad> fresh() {
        Roster r = Roster.NONE;
        for (Pick p : cart) r = r.with(new Squad(UUID.randomUUID(), Squad.Rank.at(Troop.byId(slot(p).troop()).orElseThrow().tier()), Troop.byId(slot(p).troop()), Offers.BAND, List.of(), slot(p).species(), new Claimant(Claimant.SETTLEMENT, slot(p).species()), 0, 0));
        return sorted(r);
    }

    private static List<Squad> sorted(Roster r) {
        return r.stacks().stream().sorted(Comparator.comparing(Squad::rank).reversed().thenComparing(PartyDraft::kind).thenComparing(Squad::species)).toList();
    }

    private static int wage(List<Squad> l) {
        return l.stream().mapToInt(s -> CivTuning.money(SquadRules.wage(s))).sum();
    }

    // ---- widgets -----------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        tiles.clear();
        int fits = fits(VOICE);
        voiceScroll = Math.max(0, Math.min(voiceScroll, view.voices().size() - fits));
        for (int i = voiceScroll; i < Math.min(view.voices().size(), voiceScroll + fits); i++) {
            Tidepool.Rect v = voice(i - voiceScroll);
            int w = tileWidth(v), n = view.voices().get(i).slots().size();
            for (int k = 0; k < n; k++) {
                Pick p = new Pick(i, k);
                Slot s = slot(p);
                FocusCard card = new FocusCard(new Tidepool.Rect(v.right() - 3 - (n - k) * (w + 2) + 2, v.y() + 2, w, v.h() - 4),
                        Component.literal(s.troop().isEmpty() ? Tidepool.tr("recruits.dawn") : Tidepool.tr("troop." + s.troop())), () -> toggle(p));
                addRenderableWidget(card);
                tiles.add(new Tile(p, card));
            }
        }
        if (view.force()) {
            Tidepool.Rect r = force();
            addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.recruits.force" + (sure ? ".sure" : "")), b -> takeAll(), r.x(), r.y(), r.w(), r.h()).theme(T));
        }
        Tidepool.Rect f = frame(), right = column(true);
        int by = f.bottom() - 28, w = Math.min(46, f.w() / 8);
        button("hire", right.right() - w, by, w, this::hire).primary().active = !cart.isEmpty();
        addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.recruits.troops"), b -> troops(), f.right() - 55, f.y() + 3, 48, 16).theme(T));
        if (view.voices().size() > 2) // a city, which has a Playhouse: a village has two who offer troops and a tribe one
            addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.recruits.playhouse"), b -> HeroScreen.askPlayhouse(), f.x() + 7, f.y() + 3, 58, 16).theme(T));
        button("cancel", right.right() - 2 * w - 2, by, w, this::onClose);
        button("all", right.right() - 3 * w - 4, by, w, () -> {
            for (int i = 0; i < view.voices().size(); i++) for (int k = 0; k < view.voices().get(i).slots().size(); k++) {
                Pick p = new Pick(i, k);
                if (offers(slot(p)) && stop(slot(p)).isEmpty()) cart.add(p);
            }
            rebuildWidgets();
        }).active = tiles.stream().anyMatch(t -> !cart.contains(t.pick()) && offers(slot(t.pick())) && stop(slot(t.pick())).isEmpty());
    }

    private TidepoolButton button(String key, int x, int y, int w, Runnable press) {
        return addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.recruits." + key), b -> press.run(), x, y, w, 18).theme(T));
    }

    /** The page of the one last put in the cart, or of the first who is offered here. */
    private void troops() {
        Slot s = cart.isEmpty() ? view.voices().stream().flatMap(v -> v.slots().stream()).filter(x -> !x.troop().isEmpty()).findFirst().orElse(null) : slot(List.copyOf(cart).getLast());
        if (s != null) TroopScreen.open(Troop.byId(s.troop()).orElseThrow(), body(s.species()).orElse(null), view.numbers().colour());
    }

    /** The place stays on the screen, so that whoever was hired is seen in the party. */
    private void hire() {
        PacketDistributor.sendToServer(new RecruitsActionPayload(false, cart.stream().map(p -> new RecruitsActionPayload.Pick(view.voices().get(p.voice()).id(), p.slot(), slot(p).troop())).toList()));
    }

    /** Where the way to take them by force is: under those who offer them, of whom a beaten place has two at most. */
    private Tidepool.Rect force() {
        Tidepool.Rect c = column(false);
        return new Tidepool.Rect(c.x(), c.bottom() - 20, c.w(), 18);
    }

    private void takeAll() {
        if (sure) PacketDistributor.sendToServer(new RecruitsActionPayload(true, List.of()));
        sure = !sure;
        rebuildWidgets();
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    private static Optional<Genome> body(UUID species) {
        return view.bodies().stream().filter(b -> b.id().equals(species)).findFirst();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        renderBackground(g, mx, my, partialTick);
        hovers.clear();
        Tidepool.Rect f = frame(), left = column(false), right = column(true);
        T.panel(g, f);
        T.titlePlate(g, font, getTitle().getString(), f.cx(), f.y() + 4);
        String land = view.land().isEmpty() ? "" : Tidepool.tr("recruits.land." + view.land());
        T.heading(g, font, Tidepool.fitTitle(font, Tidepool.tr("recruits.who"), left.w() - font.width(land) - 10), left.x(), left.y(), left.w() - font.width(land) - 6);
        Tidepool.right(g, font, land, left.right(), left.y() + 1, T.muted(), false);
        int fits = fits(VOICE);
        for (int i = voiceScroll; i < Math.min(view.voices().size(), voiceScroll + fits); i++) voice(g, view.voices().get(i), voice(i - voiceScroll));
        PartyKit.bar(g, left.right() - 3, left.y() + HEADS, fits, VOICE, view.voices().size(), voiceScroll);
        for (Tile t : tiles) tile(g, t, t.card().lit(mx, my));
        if (view.force()) hovers.add(new Hover(force(), () -> List.of(Tidepool.tr("recruits.force"), Tidepool.tr("recruits.force.what"), "\u00a7c" + Tidepool.tr("recruits.force.cost", view.place(), Offers.FORCE, Offers.FORCE_CITY))));
        if (!view.stop().isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr("recruits.stop." + view.stop(), view.town()), left.x() + 2, left.y() + HEADS + Math.min(fits, view.voices().size()) * VOICE + 3, left.w() - 6, PartyKit.BAD);
        party(g, right);
        foot(g, f);
        for (Renderable r : renderables) r.render(g, mx, my, partialTick);
        List<String> says = null;
        for (Hover h : hovers) if (h.at().contains(mx, my)) says = h.lines().get();
        for (Tile t : tiles) if (t.card().lit(mx, my)) says = about(t.pick());
        if (says != null) T.tooltip(g, font, says.stream().filter(s -> !s.isEmpty()).toList(), mx, my, width, height);
    }

    private void voice(GuiGraphics g, Voice v, Tidepool.Rect r) {
        T.card(g, r.x(), r.y(), r.w(), r.h());
        Tidepool.Rect face = new Tidepool.Rect(r.x() + 3, r.y() + 5, 24, 24);
        g.fill(face.x(), face.y(), face.right(), face.bottom(), PartyKit.BRASS);
        g.fill(face.x() + 1, face.y() + 1, face.right() - 1, face.bottom() - 1, PartyKit.NAVY);
        TroopLooks.portrait(g, v.body(), null, view.numbers().colour(), face.x() + 1, face.y() + 1, 22, 22);
        int x = face.right() + 3, w = r.right() - 3 - v.slots().size() * (tileWidth(r) + 2) - x;
        g.drawString(font, Tidepool.fit(font, v.name(), w), x, r.y() + 4, T.cardHead(), false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("recruits.role." + v.role()), w), x, r.y() + 13, T.muted(), false);
        String standing = "\u2764 " + v.standing();
        g.drawString(font, standing, x, r.y() + 23, v.standing() < 0 ? PartyKit.BAD : T.text(), false);
        int bx = x + font.width("\u2764 -99") + 2;
        int bw = x + w - bx;
        if (bw > 8) {
            T.bar(g, bx, r.y() + 24, bw, Math.max(0, Math.min(1, v.standing() / 100.0)), PartyKit.ADDED);
            // Where the places open that aren't yet.
            for (Slot s : v.slots()) if (s.needs() > 0) g.fill(bx + bw * s.needs() / 100, r.y() + 23, bx + bw * s.needs() / 100 + 1, r.y() + 30, PartyKit.BAD);
        }
        hovers.add(new Hover(new Tidepool.Rect(r.x(), r.y(), x + w - r.x(), r.h()), () -> List.of(v.name(), Tidepool.tr("recruits.role." + v.role()),
                Tidepool.tr("recruits.standing", v.standing()), Tidepool.tr("recruits.standing.how"))));
    }

    private void tile(GuiGraphics g, Tile t, boolean lit) {
        Slot s = slot(t.pick());
        Tidepool.Rect r = new Tidepool.Rect(t.card().getX(), t.card().getY(), t.card().getWidth(), t.card().getHeight());
        boolean in = cart.contains(t.pick());
        if (!offers(s)) {
            g.fill(r.x(), r.y(), r.right(), r.bottom(), 0xFFCFC2A2);
            g.renderOutline(r.x(), r.y(), r.w(), r.h(), 0xFFB5A27C);
            if (s.needs() > 0) {
                lock(g, r.cx(), r.y() + 4);
                Tidepool.centred(g, font, String.valueOf(s.needs()), r.cx(), r.bottom() - 11, T.muted(), false);
            } else Tidepool.centred(g, font, "\u2600", r.cx(), r.y() + 10, T.muted(), false);
            return;
        }
        g.fill(r.x(), r.y(), r.right(), r.bottom(), in ? 0xFFDDEBD8 : 0xFFFFF8E6);
        g.renderOutline(r.x(), r.y(), r.w(), r.h(), in ? PartyKit.ADDED : lit ? PartyKit.NAVY : 0xFF9C8A66);
        Troop troop = Troop.byId(s.troop()).orElseThrow();
        body(s.species()).ifPresent(b -> TroopLooks.portrait(g, b, troop, view.numbers().colour(), r.x() + 1, r.y() + 1, r.w() - 2, 16));
        int n = troop.tier(), x = r.cx() - n * 3 + 3;
        for (int i = 0; i < n; i++) PartyKit.pip(g, x + i * 6, r.y() + 19, PartyKit.NAVY);
        Tidepool.centred(g, font, Tidepool.number(s.price()), r.cx(), r.bottom() - 8, in || stop(s).isEmpty() ? T.text() : stop(s).equals("poor") ? PartyKit.BAD : T.muted(), false);
    }

    /** A small padlock. */
    private static void lock(GuiGraphics g, int cx, int y) {
        int c = 0xFF5A4E3A;
        g.fill(cx - 3, y, cx + 3, y + 2, c);
        g.fill(cx - 3, y + 2, cx - 1, y + 5, c);
        g.fill(cx + 1, y + 2, cx + 3, y + 5, c);
        g.fill(cx - 5, y + 5, cx + 5, y + 12, c);
        g.fill(cx - 1, y + 7, cx + 1, y + 10, 0xFFCFC2A2);
    }

    private void party(GuiGraphics g, Tidepool.Rect c) {
        int size = view.party().size(), most = view.numbers().most();
        String count = size + (cart.isEmpty() ? "" : " +" + cart.size() * Offers.BAND) + " / " + most;
        int w = font.width(count);
        T.heading(g, font, Tidepool.fitTitle(font, Tidepool.tr("party.yours"), c.w() - w - 10), c.x(), c.y(), c.w() - w - 6);
        Tidepool.right(g, font, count, c.right(), c.y() + 1, cart.isEmpty() ? T.text() : PartyKit.ADDED, false);
        List<Squad> fresh = fresh(), all = new ArrayList<>(fresh);
        all.addAll(sorted(view.party()));
        int fits = fits(ROW), top = c.y() + HEADS;
        scroll = Math.max(0, Math.min(scroll, all.size() - fits));
        if (all.isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr("recruits.none"), c.x() + 2, top + 4, c.w() - 6, T.muted());
        for (int i = scroll; i < Math.min(all.size(), scroll + fits); i++) {
            Squad s = all.get(i);
            boolean in = i < fresh.size();
            PartyKit.row(g, font, new Tidepool.Rect(c.x(), top + (i - scroll) * ROW, c.w() - (all.size() > fits ? 5 : 0), ROW - 2), s, body(s.species()).orElse(null), view.numbers().colour(), view.numbers().day(), 5, false, in, in);
        }
        PartyKit.bar(g, c.right() - 3, top, fits, ROW, all.size(), scroll);
    }

    private void foot(GuiGraphics g, Tidepool.Rect f) {
        int x = column(false).x(), y = f.bottom() - 31, all = column(true).right() - 3 * Math.min(46, f.w() / 8) - 6 - x;
        g.fill(x, y - 4, column(true).right(), y - 3, 0xFF9C8A66);
        int cost = cost(), fund = view.numbers().fund(), now = wage(view.party().stacks()), then = now + wage(fresh());
        int small = all * 17 / 100, wide = (all - 2 * small) / 2;
        boolean room = wide >= 74;
        stat(g, x, y, small, "cart", String.valueOf(cart.size() * Offers.BAND), T.text(), () -> List.of(Tidepool.tr("recruits.cart", cart.size() * Offers.BAND), Tidepool.tr("recruits.cart.joins")));
        stat(g, x + small, y, small, "price", Tidepool.number(cost), T.text(), () -> {
            List<String> out = new ArrayList<>(List.of(Tidepool.tr("recruits.price", Tidepool.number(cost))));
            for (Pick p : cart) out.add(Tidepool.number(slot(p).price()) + "  " + Tidepool.tr("troop." + slot(p).troop()));
            return out;
        });
        stat(g, x + 2 * small, y, wide, "fund", cost == 0 ? Tidepool.number(fund) : (room ? Tidepool.number(fund) + " \u2192 " : "") + Tidepool.number(fund - cost), T.text(),
                () -> List.of(Tidepool.tr("party.fund", view.town()), Tidepool.number(fund) + " " + Tidepool.tr("party.fund.now"), cost == 0 ? "" : "\u00a7c-" + Tidepool.number(cost) + " " + Tidepool.tr("recruits.fund.cart")));
        stat(g, x + 2 * small + wide, y, wide, "wages", then == now ? Tidepool.number(now) : (room ? Tidepool.number(now) + " \u2192 " : "") + Tidepool.number(then), T.text(),
                () -> List.of(Tidepool.tr("party.wages", Tidepool.number(then)), Tidepool.tr("party.wages.who", view.town())));
    }

    private void stat(GuiGraphics g, int x, int y, int w, String key, String value, int colour, Supplier<List<String>> says) {
        hovers.add(new Hover(PartyKit.stat(g, font, x, y, w, Tidepool.tr("recruits.stat." + key), value, colour), says));
    }

    private List<String> about(Pick p) {
        Slot s = slot(p);
        Voice v = view.voices().get(p.voice());
        if (s.needs() > 0) return List.of(Tidepool.tr("recruits.locked", s.needs(), v.name()), Tidepool.tr("recruits.locked.now", v.standing()), Tidepool.tr("recruits.standing.how"));
        if (s.troop().isEmpty()) return List.of(Tidepool.tr("recruits.dawn"), Tidepool.tr("recruits.dawn.more", v.name()));
        Troop t = Troop.byId(s.troop()).orElseThrow();
        List<String> out = new ArrayList<>(List.of(Offers.BAND + " \u00d7 " + Tidepool.tr("troop." + t.id()) + " " + PartyKit.roman(t.tier()), body(s.species()).map(Genome::name).orElse(""),
                Tidepool.tr("army.group." + t.role().group().name().toLowerCase(Locale.ROOT)), Tidepool.tr("recruits.price", Tidepool.number(s.price()))));
        if (!t.next().isEmpty()) out.add(Tidepool.tr("recruits.becomes", String.join(", ", t.next().stream().map(n -> Tidepool.tr("troop." + n.id())).toList())));
        String stop = cart.contains(p) ? "" : stop(s);
        out.add(stop.isEmpty() ? Tidepool.tr(cart.contains(p) ? "recruits.out" : "recruits.in") : "\u00a7c" + Tidepool.tr("recruits.stop." + stop, view.town()));
        return out;
    }

    /** The other mouse button opens a recruit's page. */
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 1) for (Tile t : tiles) if (t.card().isMouseOver(mx, my) && offers(slot(t.pick()))) {
            TroopScreen.open(Troop.byId(slot(t.pick()).troop()).orElseThrow(), body(slot(t.pick()).species()).orElse(null), view.numbers().colour());
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int by = (int) -Math.signum(dy);
        if (by == 0) return false;
        if (mx >= column(true).x() - 3) scroll += by;
        else voiceScroll += by;
        rebuildWidgets();
        return true;
    }

    // ---- for pictures ------------------------------------------------------------------------------------------------

    /** Opens it with this in it, and so many of the first who can be hired in the cart. */
    static void forShots(RecruitsPayload msg, int picks) {
        view = msg;
        RecruitsScreen s = new RecruitsScreen();
        for (int i = 0; i < msg.voices().size() && s.cart.size() < picks; i++) if (offers(slot(new Pick(i, 0)))) s.cart.add(new Pick(i, 0));
        Minecraft.getInstance().setScreen(s);
    }
}
