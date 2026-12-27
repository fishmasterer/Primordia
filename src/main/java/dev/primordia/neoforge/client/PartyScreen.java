package dev.primordia.neoforge.client;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.war.CaptiveRules;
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
import dev.primordia.core.weapon.Weapon;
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
 * left, those with a name as navy cards above and a cream row for each troop under them. The arrow on a row moves some of it
 * across, gold buttons raise those who are ready, and the row that is picked can be dismissed. Nothing is settled until Done; the
 * captives of both sides are on the same rows once the Captives button above the left side is clicked, and a city they are sold to stands there instead. The
 * numbers are the server's own rules ({@link PartyDraft}) applied to what it sent, and each says on hover what it is made of.
 */
public final class PartyScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int BAD = PartyKit.BAD;
    private static final int ROW = 20, HEROES = 23, HEADS = 13, FOOT = 37, BUTTON = 12;
    /** What one click does: to one, to five, or to all of them. */
    private static final int[] AMOUNTS = {1, 5, Integer.MAX_VALUE};

    private static PartyPayload view = PartyPayload.NONE;
    /** Which of {@link #AMOUNTS} a click does without a key held; kept while the game runs. */
    private static int amount;
    /** Whether the rows are the captives of both sides instead of their troops. */
    private boolean captives;

    private PartyDraft draft;
    private int leftScroll, rightScroll;
    /** The row that is picked, and whether its Dismiss was clicked once. */
    private String picked = "";
    private boolean sure;
    private final List<Row> rows = new ArrayList<>();

    /** One stack where it is shown. */
    private record Row(boolean mine, Squad s, FocusCard card) {}

    /** What says more about itself under the mouse. */
    private record Hover(Tidepool.Rect at, Supplier<List<String>> lines) {}

    private final List<Hover> hovers = new ArrayList<>();

    private PartyScreen() {
        super(Component.translatable("primordia.ui.party.title"));
        draft = start();
        captives = sells();
    }

    private static PartyDraft start() {
        return captain() ? PartyDraft.road(view.party(), view.garrison(), view.held()) : PartyDraft.of(view.party(), view.garrison(), view.held(), view.jail());
    }

    /** Whether the other side is a hero's party and no garrison. */
    private static boolean captain() {
        return !view.captain().equals(PartyActionPayload.GARRISON);
    }

    /** Whether a city stands on the left, which buys captives. */
    private static boolean sells() {
        return !view.buyer().isEmpty();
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
            s.draft = start();
            s.captives = sells() || s.captives && !msg.open();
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

    /** Whether the garrison is that of a city the town holds, not the town's own. */
    private static boolean post() {
        return !view.post().city().isEmpty();
    }

    /** Whether they stand by their own Hall, with its Jail and its food store. */
    private boolean home() {
        return garrison() && !post() && !captain();
    }

    /** Whose garrison it is. */
    private static String place() {
        return post() ? view.post().city() : view.town();
    }

    /** Whether what is shown can be moved across. */
    private boolean moves() {
        return captives ? home() && view.commands() || sells() : garrison() && view.commands();
    }

    /** How many of a city's beaten troops of this kind can still be made captives or let go; the rest came from the party. */
    private int beaten(boolean mine, Squad s) {
        return mine || captives || !view.post().beaten() ? 0 : draft.theirs(view.garrison(), s.species(), PartyDraft.kind(s));
    }

    /** What the rows of a side are. */
    private Roster shown(boolean mine) {
        return captives ? draft.captives(mine).all() : draft.side(mine);
    }

    private int most(boolean mine) {
        if (captives) return mine ? CaptiveRules.party(draft.party().size()) : view.numbers().jailMost();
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
        if (captives ? home() || sells() : garrison()) rows(false);
        else if (!captives) away();
        rows(true);
        if (!sells() && !captain()) tabs();
        for (int i = 0; i < shown(true, view.heroes()); i++) {
            Hero h = view.heroes().get(i);
            if (h.pips() > 0 || !h.is().isEmpty()) addRenderableWidget(new FocusCard(card(true, view.heroes(), i), Component.literal(h.name()), () -> HeroScreen.ask(h.id())));
        }
        Tidepool.Rect f = frame(), left = column(false), right = column(true);
        int by = f.bottom() - 28, w = Math.min(46, f.w() / 8);
        if (post() && !captives) limit();
        if (home() && !captives) {
            int most = call();
            FocusCard leader = new FocusCard(new Tidepool.Rect(left.x(), left.y() + HEADS, Math.min(92, left.w() - most - 3), HEROES - 2), Component.translatable("primordia.ui.party.leader.next"), () -> send(Action.LEADER));
            leader.active = view.commands() && !draft.changed();
            addRenderableWidget(leader);
            var call = addRenderableWidget(TidepoolButton.of(Component.translatable(most < CALL ? "primordia.ui.party.call_up.short" : "primordia.ui.party.call_up", view.numbers().able()), b -> send(Action.CALL_UP), left.right() - most, left.y() + HEADS + 3, most, 15).theme(T));
            call.active = view.commands() && !draft.changed() && view.numbers().able() > 0 && view.garrison().size() < view.numbers().garrisonMost();
            hoverButton(call.getX(), call.getY(), most, 15, () -> List.of(Tidepool.tr("party.call_up"), Tidepool.tr("party.call_up.does", view.town()), Tidepool.tr("party.call_up.able", view.numbers().able())));
        }
        button("done", right.right() - w, by, w, b -> {
            if (draft.changed()) PacketDistributor.sendToServer(new PartyActionPayload(Action.DONE, view.captain(), draft.steps()));
            onClose();
        }).primary().active = problem().isEmpty();
        button("cancel", right.right() - 2 * w - 2, by, w, b -> onClose());
        button("reset", right.right() - 3 * w - 4, by, w, b -> {
            draft = start();
            picked = "";
            rebuildWidgets();
        }).active = draft.changed();
        String much = AMOUNTS[amount] == Integer.MAX_VALUE ? Tidepool.tr("party.all") : "\u00d7" + AMOUNTS[amount];
        int x = right.right() - 3 * w - 6 - MUCH;
        addRenderableWidget(TidepoolButton.of(Component.literal(much), b -> {
            amount = (amount + 1) % AMOUNTS.length;
            rebuildWidgets();
        }, x, by, MUCH, 18).theme(T));
        hoverButton(x, by, MUCH, 18, () -> List.of(Tidepool.tr("party.much"), Tidepool.tr("party.much.keys")));
    }

    /** Whether the left side is troops, or orders away from home, or captives. */
    private void tabs() {
        Tidepool.Rect c = column(false);
        int x = c.x();
        for (boolean of : new boolean[] {false, true}) {
            String label = Tidepool.tr(of ? "party.captives" : garrison() ? "party.garrison.short" : "party.orders");
            int w = font.width(label) + 10;
            var b = addRenderableWidget(TidepoolButton.of(Component.literal(label), z -> {
                captives = of;
                picked = "";
                leftScroll = rightScroll = 0;
                rebuildWidgets();
            }, x, c.y() - 2, w, 13).theme(T));
            if (of == captives) b.primary();
            hoverButton(x, c.y() - 2, w, 13, () -> List.of(of ? Tidepool.tr("party.captives.about") : garrison() ? Tidepool.tr("party.garrison", place()) : Tidepool.tr("party.orders")));
            x += w + 2;
        }
    }

    /** How wide the button is that recruits one of the town's own. */
    private static final int CALL = 104;

    private int call() {
        return Math.min(CALL, column(false).w() / 2 - 2);
    }

    /** Raises and lowers what a held city's garrison may cost a day. */
    private void limit() {
        Tidepool.Rect c = column(false);
        int y = c.y() + HEADS + 4;
        for (boolean more : new boolean[] {false, true}) {
            int x = c.right() - (more ? 14 : 29);
            addRenderableWidget(TidepoolButton.of(Component.literal(more ? "+" : "-"), b -> send(more ? Action.WAGES_MORE : Action.WAGES_LESS), x, y, 14, 14).theme(T)).active = view.spends() && !draft.changed();
            hoverButton(x, y, 14, 14, () -> List.of(Tidepool.tr(more ? "party.limit.more" : "party.limit.less"), Tidepool.tr("party.limit.does", view.post().city())));
        }
    }

    /** How wide the button is that says how many a click moves. */
    private static final int MUCH = 22;

    private TidepoolButton button(String key, int x, int y, int w, net.minecraft.client.gui.components.Button.OnPress press) {
        return addRenderableWidget(TidepoolButton.of(Component.translatable("primordia.ui.party." + key), press, x, y, w, 18).theme(T));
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
            y += 21;
        }
    }

    private void rows(boolean mine) {
        List<Squad> all = sorted(shown(mine));
        Tidepool.Rect c = column(mine);
        int fits = fits(), scroll = Math.max(0, Math.min(mine ? rightScroll : leftScroll, all.size() - fits));
        if (mine) rightScroll = scroll;
        else leftScroll = scroll;
        for (int i = 0; i < Math.min(fits, all.size()); i++) {
            Squad s = all.get(i + scroll);
            Tidepool.Rect r = new Tidepool.Rect(c.x(), rowsTop(mine) + i * ROW, c.w() - (all.size() > fits ? 5 : 0), ROW - 2);
            String id = id(mine, s);
            FocusCard card = new FocusCard(r, Component.literal(name(s)), () -> {
                picked = picked.equals(id) ? "" : id;
                sure = false;
                rebuildWidgets();
            });
            addRenderableWidget(card);
            rows.add(new Row(mine, s, card));
            int x = r.right() - BUTTON - 3, y = r.y() + (r.h() - BUTTON) / 2;
            int theirs = beaten(mine, s);
            if (moves() && theirs > 0) {
                addRenderableWidget(TidepoolButton.of(Component.literal("\u2192"), b -> step(new Step(What.CAPTURE, false, s.species(), PartyDraft.kind(s), "", Math.min(theirs, much()))), x, y, BUTTON, BUTTON).theme(T));
                hoverButton(x, y, BUTTON, BUTTON, () -> List.of(Tidepool.tr("party.beaten.capture", muchSaid(theirs), name(s)), Tidepool.tr("party.beaten.or", view.post().city()), Tidepool.tr("party.much.keys")));
                x -= BUTTON + 1;
            } else if (moves()) {
                addRenderableWidget(TidepoolButton.of(Component.literal(mine ? "\u2190" : "\u2192"), b -> step(new Step(captives ? What.HAND_OVER : What.MOVE, mine, s.species(), PartyDraft.kind(s), "", much())), x, y, BUTTON, BUTTON).theme(T)).active = !(mine && dear(s));
                hoverButton(x, y, BUTTON, BUTTON, () -> mine && dear(s) ? tooDear(s) : List.of(Tidepool.tr(moveKey(mine), muchSaid(s.size()), name(s), view.buyer()), Tidepool.tr("party.much.keys")));
                x -= BUTTON + 1;
            }
            if (picked.equals(id) && s.troop().isPresent()) {
                addRenderableWidget(TidepoolButton.of(Component.literal("?"), b -> TroopScreen.open(s.troop().get(), body(s.species()).orElse(null), view.numbers().colour()), x, y, BUTTON, BUTTON).theme(T));
                hoverButton(x, y, BUTTON, BUTTON, () -> List.of(Tidepool.tr("troops.about", name(s))));
                x -= BUTTON + 1;
            }
            if (picked.equals(id) && (mine || moves() && !sells())) {
                addRenderableWidget(TidepoolButton.of(Component.literal(sure ? "!" : "\u00d7"), b -> {
                    if (sure) step(new Step(captives ? What.FREE : What.DISMISS, mine, s.species(), PartyDraft.kind(s), "", theirs > 0 ? Math.min(theirs, much()) : much()));
                    else {
                        sure = true;
                        rebuildWidgets();
                    }
                }, x, y, BUTTON, BUTTON).theme(T));
                hoverButton(x, y, BUTTON, BUTTON, () -> List.of(Tidepool.tr((captives || theirs > 0 ? "party.free" : "party.dismiss") + (sure ? ".sure" : ""), muchSaid(theirs > 0 ? theirs : s.size()), name(s))));
                x -= BUTTON + 1;
            }
            if (picked.equals(id) && arms(mine, s)) {
                addRenderableWidget(TidepoolButton.of(Component.literal("+"), b -> minecraft.setScreen(new ArmScreen(this, s, weapons(), given -> {
                    for (Weapon w : given) draft = draft.with(new Step(What.ARM, mine, s.species(), PartyDraft.kind(s), w.id().toString(), SquadRules.teaches(w)), day());
                    rebuildWidgets();
                })), x, y, BUTTON, BUTTON).theme(T));
                hoverButton(x, y, BUTTON, BUTTON, () -> List.of(Tidepool.tr("party.arm", name(s)), Tidepool.tr("party.arm.does")));
                x -= BUTTON + 1;
            }
            if (captives) {
                int would = willing(mine, s);
                if (would == 0 || !mine && (sells() || !moves())) continue;
                addRenderableWidget(TidepoolButton.of(Component.literal("+"), b -> step(new Step(What.ENLIST, mine, s.species(), PartyDraft.kind(s), "", much())), x, y, BUTTON, BUTTON).theme(T)).primary();
                hoverButton(x, y, BUTTON, BUTTON, () -> List.of(Tidepool.tr(mine ? "party.enlist" : "party.enlist.garrison", muchSaid(would), name(s)), Tidepool.tr("party.enlist.does"), Tidepool.tr("party.much.keys")));
                continue;
            }
            if (SquadRules.raises(s) == 0 || !mine && (post() || !moves())) continue; // what is to come is under the mouse
            List<Troop> next = s.troop().map(Troop::next).orElse(List.of());
            for (int k = next.size() - 1; k >= 0; k--) {
                Troop to = next.get(k);
                Up up = up(s, to).orElse(null);
                if (up == null) continue;
                boolean can = up.stops().isEmpty() && (up.price() == 0 || view.spends() && fund() >= up.price());
                TidepoolButton b = addRenderableWidget(TidepoolButton.of(Component.literal("\u2191"), z ->
                        step(new Step(What.RAISE, mine, s.species(), PartyDraft.kind(s), to.id(), affords(up))), x, y, BUTTON, BUTTON).theme(T));
                b.active = can;
                if (can) b.primary();
                hoverButton(x, y, BUTTON, BUTTON, () -> upgrade(s, up, to));
                x -= BUTTON + 1;
            }
        }
    }

    private static String id(boolean mine, Squad s) {
        return mine + PartyDraft.kind(s) + s.species();
    }

    /** The player's crafted weapons that nobody wears and no troops were given yet. */
    private List<Weapon> weapons() {
        return ClientWeapons.book().weapons().stream().filter(w -> w.wearer().isEmpty() && !draft.armed(w.id().toString())).toList();
    }

    /** Whether a stack could be given weapons to learn from: at home, or in camp. */
    private boolean arms(boolean mine, Squad s) {
        return !captives && !captain() && !sells() && (mine ? garrison() || view.state().equals("CAMP") : moves()) && SquadRules.learns(s) && !weapons().isEmpty();
    }

    /** How far left of a row's right edge its buttons begin. */
    private int buttons(Row r) {
        Squad s = r.s();
        boolean may = r.mine() || moves() && !sells();
        if (captives) return ((moves() ? 1 : 0) + (picked.equals(id(r.mine(), s)) ? (s.troop().isPresent() ? 1 : 0) + (may ? 1 : 0) : 0) + (may && willing(r.mine(), s) > 0 ? 1 : 0)) * (BUTTON + 1) + 4;
        int n = (moves() ? 1 : 0) + (picked.equals(id(r.mine(), s)) ? (may ? 1 : 0) + (s.troop().isPresent() ? 1 : 0) + (arms(r.mine(), s) ? 1 : 0) : 0);
        if (may && (r.mine() || !post()) && SquadRules.raises(s) > 0) n += (int) s.troop().map(Troop::next).orElse(List.of()).stream().filter(to -> up(s, to).isPresent()).count();
        return n * (BUTTON + 1) + 4;
    }

    private int willing(boolean mine, Squad s) {
        return draft.captives(mine).willing(s.species(), PartyDraft.kind(s));
    }

    /** What moving a row across is called. */
    private String moveKey(boolean mine) {
        if (!captives) return mine ? "party.row.move_left" : "party.row.move_right";
        return sells() ? mine ? "party.captives.sell" : "party.captives.keep" : mine ? "party.captives.jail" : "party.captives.take";
    }

    /** What the city beside them pays for each of some captives. */
    private static int price(Squad s) {
        return CivTuning.money(CaptiveRules.ransom(s));
    }

    /** Whether the city can't pay for one more of some captives today. */
    private boolean dear(Squad s) {
        return sells() && price(s) > view.numbers().purse() - sold();
    }

    private List<String> tooDear(Squad s) {
        return List.of("\u00a7c" + Tidepool.tr("party.captives.dear.why", view.buyer(), Tidepool.number(Math.max(0, view.numbers().purse() - sold())), Tidepool.number(price(s))), Tidepool.tr("party.captives.dear.where"));
    }

    private int sold() {
        return sells() ? draft.jail().all().stacks().stream().mapToInt(s -> s.size() * price(s)).sum() : 0;
    }

    /** What the buttons of the rows say; kept with the widgets, as they stay where they are until those are made anew. */
    private final List<Hover> buttonHovers = new ArrayList<>();

    private void hoverButton(int x, int y, int w, int h, Supplier<List<String>> lines) {
        buttonHovers.add(new Hover(new Tidepool.Rect(x, y, w, h), lines));
    }

    @Override
    protected void rebuildWidgets() {
        buttonHovers.clear();
        super.rebuildWidgets();
    }

    private void step(Step s) {
        draft = draft.with(s, day());
        sure = false;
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
        PartyDraft at = start();
        for (Step s : draft.steps()) {
            if (s.what() == What.RAISE) n += at.raises(s) * at.stack(s.mine(), s.species(), s.kind()).flatMap(x -> Troop.byId(s.to()).flatMap(to -> up(x, to))).map(Up::price).orElse(0);
            at = at.with(s, day());
        }
        return n;
    }

    private int fund() {
        return view.numbers().fund() - cost() + sold();
    }

    /** Why it can't be settled like this, or "". */
    private String problem() {
        if (draft.party().isEmpty() && !draft.held().isEmpty()) return Tidepool.tr("party.unguarded");
        if (draft.held().size() > Math.max(view.held().size(), CaptiveRules.party(draft.party().size()))) return Tidepool.tr("party.too_few_guards", CaptiveRules.GUARDS);
        if (sold() > view.numbers().purse()) return Tidepool.tr("party.city_poor", view.buyer());
        int full = draft.jail().size() - Math.max(view.jail().size(), view.numbers().jailMost());
        if (!sells() && full > 0) return Tidepool.tr("party.jail_over", full);
        int over = draft.other().size() - Math.max(view.garrison().size(), view.numbers().garrisonMost());
        return garrison() && over > 0 ? Tidepool.tr(captain() ? "party.captain_over" : "party.garrison_over", over) : "";
    }

    private static int wage(Roster r) {
        return r.stacks().stream().mapToInt(s -> CivTuning.money(SquadRules.wage(s))).sum();
    }

    private List<RosterRules.Reason> reasons() {
        return RosterRules.reasons(draft.party(), view.numbers().most(), view.numbers().hungry(), view.numbers().spirit(), view.numbers().heroMorale());
    }

    /** Everyone who eats of it: captives do too. */
    private int mouths() {
        return draft.party().size() + draft.held().size();
    }

    /** What the party carries, once it is packed from the store beside it. */
    private int food() {
        int pack = home() ? RosterRules.eats(mouths()) * RosterRules.PACK_DAYS : 0;
        return Math.max(view.numbers().food(), Math.min(pack, view.numbers().food() + view.numbers().store()));
    }

    private static Optional<Genome> body(UUID species) {
        return view.bodies().stream().filter(b -> b.id().equals(species)).findFirst();
    }

    private static String name(Squad s) {
        return PartyKit.name(s);
    }

    // ---- what hovers say ---------------------------------------------------------------------------------------------

    private List<String> about(Squad s, boolean mine) {
        List<String> out = new ArrayList<>(List.of(name(s) + " " + PartyKit.roman(s.rank().tier()), body(s.species()).map(Genome::name).orElse("")));
        if (captives) {
            int would = willing(mine, s);
            out.add(Tidepool.tr("party.captives.count", s.size()));
            out.add(would > 0 ? Tidepool.tr("party.captives.would", would) : Tidepool.tr("party.captives.chance", Math.round(100 * CaptiveRules.agrees(s.rank()))));
            if (mine && dear(s)) out.addAll(tooDear(s));
            else if (sells()) out.add(Tidepool.tr("party.captives.price", Tidepool.number(price(s)), view.buyer()));
            return out;
        }
        int fit = s.fit(day()), hurt = s.size() - fit;
        out.add(Tidepool.tr("party.row.fit", fit) + (hurt == 0 ? "" : ", " + Tidepool.tr("party.row.hurt", hurt)));
        if (hurt > 0) out.add(Tidepool.tr(mine || captain() ? "party.row.mend_road" : "party.row.mend_home"));
        s.troop().ifPresent(t -> {
            out.add(Tidepool.tr("army.group." + t.role().group().name().toLowerCase(Locale.ROOT)));
            if (!t.next().isEmpty()) {
                out.add(Tidepool.tr("party.row.xp", Tidepool.number(s.xp()), Tidepool.number(s.rank().lesson())));
                out.add(Tidepool.tr("party.row.ready", SquadRules.raises(s)));
            }
        });
        out.add(Tidepool.tr("party.row.wage", Tidepool.number(CivTuning.money(SquadRules.wage(s))), Tidepool.number(CivTuning.money(SquadRules.wage(s.withSize(1))))));
        if (s.unpaid() > 0) out.add(Tidepool.tr("party.row.unpaid", s.unpaid()));
        if (arms(mine, s) && !picked.equals(id(mine, s))) out.add(Tidepool.tr("party.row.arm"));
        return out;
    }

    private List<String> upgrade(Squad s, Up up, Troop to) {
        List<String> out = new ArrayList<>(List.of(Tidepool.tr("party.up", Tidepool.tr("troop." + to.id()), PartyKit.roman(to.tier()))));
        need(out, SquadRules.raises(s) > 0, Tidepool.tr("party.up.xp", Tidepool.number(s.xp()), Tidepool.number(s.rank().lesson())));
        need(out, !up.stops().contains("barracks"), Tidepool.tr("army.need.barracks", SquadRules.barracksFor(Squad.Rank.at(to.tier()))));
        need(out, !up.stops().contains("part"), Tidepool.tr("army.need.part", PartyKit.roman(to.partTier())));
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
        T.titlePlate(g, font, post() ? view.post().city() : Tidepool.tr("party.title"), f.cx(), f.y() + 4);
        head(g, true, Tidepool.tr(captives ? "party.captives.yours" : "party.yours"));
        if (sells()) buyer(g);
        else if (captives ? home() : garrison()) head(g, false, captain() ? Tidepool.tr("party.captain", view.leaders().isEmpty() ? "" : view.leaders().getFirst().name()) : "");
        heroes(g, true, view.heroes());
        if (captives) jail(g);
        else if (post()) limit(g);
        else if (garrison()) heroes(g, false, view.leaders());
        else apart(g);
        for (Row r : rows) row(g, r, r.card().lit(mx, my));
        for (boolean mine : new boolean[] {false, true}) if (mine || (captives ? home() || sells() : garrison())) {
            int all = shown(mine).stacks().size();
            Tidepool.Rect c = column(mine);
            if (all == 0) NestFrame.wrapped(g, font, Tidepool.tr(captives ? mine ? "party.captives.none" : sells() ? "party.captives.sell_none" : view.numbers().jailMost() == 0 ? "party.captives.no_jail" : "party.captives.jail_none" : mine ? "party.none" : captain() ? "party.captain.none" : post() ? "party.garrison.none.post" : "party.garrison.none"), c.x() + 2, rowsTop(mine) + 4, c.w() - 6, T.muted());
            PartyKit.bar(g, c.right() - 3, rowsTop(mine), fits(), ROW, all, mine ? rightScroll : leftScroll);
        }
        foot(g, f);
        for (Renderable r : renderables) r.render(g, mx, my, partialTick);
        List<String> says = null;
        for (Hover h : buttonHovers) if (h.at().contains(mx, my)) says = h.lines().get();
        if (says == null) for (Hover h : hovers) if (h.at().contains(mx, my)) says = h.lines().get();
        if (says == null) for (Row r : rows) if (r.card().lit(mx, my) && (r.card().isMouseOver(mx, my) || getFocused() == r.card())) says = about(r.s(), r.mine());
        if (says != null) T.tooltip(g, font, says.stream().filter(s -> !s.isEmpty()).toList(), mx, my, width, height);
    }

    /** Who buys, and what they can still spend today. */
    private void buyer(GuiGraphics g) {
        Tidepool.Rect c = column(false);
        int left = view.numbers().purse() - sold();
        String purse = Tidepool.tr("party.captives.purse", Tidepool.number(left));
        int w = font.width(purse);
        T.heading(g, font, Tidepool.fitTitle(font, view.buyer(), c.w() - w - 10), c.x(), c.y(), c.w() - w - 6);
        Tidepool.right(g, font, purse, c.right(), c.y() + 1, left < 0 ? BAD : T.text(), false);
        hovers.add(new Hover(new Tidepool.Rect(c.right() - w, c.y(), w, 10), () -> List.of(Tidepool.tr("party.captives.purse.why", view.buyer(), Tidepool.number(left)), Tidepool.tr("party.captives.purse.dawn"))));
    }

    /** What there is to know about captives, above those on the left. */
    private void jail(GuiGraphics g) {
        Tidepool.Rect c = column(false);
        String says = sells() ? "party.captives.sells" : home() ? "party.captives.in_jail" : "party.captives.away";
        NestFrame.wrapped(g, font, Tidepool.tr(says, view.buyer()), c.x() + 2, c.y() + HEADS + 1, c.w() - 4, T.muted());
    }

    private void head(GuiGraphics g, boolean mine, String title) {
        Tidepool.Rect c = column(mine);
        int size = shown(mine).size(), most = most(mine);
        String count = size + " / " + most;
        int w = font.width(count);
        if (!title.isEmpty()) T.heading(g, font, Tidepool.fitTitle(font, title, c.w() - w - 10), c.x(), c.y(), c.w() - w - 6);
        Tidepool.right(g, font, count, c.right(), c.y() + 1, size > most ? BAD : T.text(), false);
        hovers.add(new Hover(new Tidepool.Rect(c.right() - w, c.y(), w, 10), () -> {
            if (captives) return mine ? List.of(Tidepool.tr("party.captives.size", size, most), Tidepool.tr("party.captives.size.why", CaptiveRules.GUARDS), Tidepool.tr("party.captives.over"))
                    : List.of(Tidepool.tr("party.captives.jail.size", size, most), Tidepool.tr("party.captives.jail.why", CaptiveRules.JAIL, CaptiveRules.JAIL_LEVEL), Tidepool.tr("party.captives.over"));
            List<String> out = new ArrayList<>(List.of(Tidepool.tr(mine || captain() ? "party.size" : "party.garrison.size", size, most)));
            if (!mine && home()) out.add(Tidepool.tr("party.garrison.eats", RosterRules.eats(size)));
            if (mine) {
                out.add("+" + RosterRules.PARTY + " " + Tidepool.tr("party.size.base"));
                int level = view.numbers().most() - view.numbers().heroTroops() - (view.numbers().marshal() ? RosterRules.MARSHAL : 0) - RosterRules.PARTY;
                out.add((level > 0 ? "+" + level : "\u00a77+0") + " " + Tidepool.tr("party.size.level", RosterRules.PER_LEVEL));
                out.add((view.numbers().marshal() ? "+" + RosterRules.MARSHAL : "\u00a77+0") + " " + Tidepool.tr("party.size.marshal", RosterRules.MARSHAL));
                if (view.numbers().heroTroops() > 0) out.add("+" + view.numbers().heroTroops() + " " + Tidepool.tr("party.size.heroes"));
            } else if (!captain()) out.add(post() ? Tidepool.tr("party.garrison.size.post") : Tidepool.tr("party.garrison.size.why", RosterRules.GARRISON));
            if (size > most) out.add("\u00a7c" + Tidepool.tr(mine ? "party.size.over" : "party.garrison.over"));
            return out;
        }));
    }

    /** How much of a column's width those with a name have. */
    private int across(boolean mine) {
        return column(mine).w() - (mine || !garrison() || captain() ? 0 : call() + 3);
    }

    private int shown(boolean mine, List<Hero> who) {
        return Math.min(who.size(), Math.max(1, across(mine) / 23));
    }

    private Tidepool.Rect card(boolean mine, List<Hero> who, int i) {
        Tidepool.Rect c = column(mine);
        int w = Math.min(92, (across(mine) + 2) / shown(mine, who) - 2);
        return new Tidepool.Rect(c.x() + i * (w + 2), c.y() + HEADS, w, HEROES - 2);
    }

    /** What a hero is and does best, or where they are if they aren't here. */
    private static String line(Hero h) {
        String is = Tidepool.tr("hero." + h.is());
        return !h.task().equals("with") ? Tidepool.tr("hero.task." + h.task() + ".short") : h.skill().isEmpty() ? is : is + ", " + Tidepool.tr("hero.skill." + h.skill()) + " " + h.level();
    }

    /** What a held city's garrison costs a day beside the most it may, and whether it is enough to keep the city quiet. */
    private void limit(GuiGraphics g) {
        Tidepool.Rect c = column(false);
        int y = c.y() + HEADS, pays = wage(draft.other()), needs = view.post().needs(), fit = draft.other().fit(day()), w = c.w() - 33;
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("party.limit", Tidepool.number(pays), Tidepool.number(view.post().limit())), w), c.x() + 2, y + 2, pays > view.post().limit() ? BAD : T.text(), false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr(fit >= needs ? "party.limit.quiet" : "party.limit.unrest", needs), w), c.x() + 2, y + 12, fit >= needs ? T.muted() : BAD, false);
        hovers.add(new Hover(new Tidepool.Rect(c.x(), y, w, 10), () -> List.of(Tidepool.tr("party.limit.what"), Tidepool.tr("party.limit.does", view.post().city()), Tidepool.tr("party.limit.governor"))));
        hovers.add(new Hover(new Tidepool.Rect(c.x(), y + 11, w, 10), () -> List.of(Tidepool.tr("party.limit.rebels", needs), Tidepool.tr("party.limit.rebels.why"))));
    }

    /** Those with a name: a card each, in a row of their own above the troops. */
    private void heroes(GuiGraphics g, boolean mine, List<Hero> who) {
        Tidepool.Rect c = column(mine);
        int y = c.y() + HEADS, all = across(mine);
        if (who.isEmpty()) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("party.no_leader"), all), c.x() + 2, y + 7, T.muted(), false);
            hovers.add(new Hover(new Tidepool.Rect(c.x(), y, Math.min(92, all), HEROES - 2), () -> List.of(Tidepool.tr("party.no_leader"), Tidepool.tr("party.leader.next"))));
            return;
        }
        for (int i = 0; i < shown(mine, who); i++) {
            Hero h = who.get(i);
            Tidepool.Rect r = card(mine, who, i);
            String does = !mine ? "party.hero.drills" : h.pips() == 0 ? "party.hero.you" : "party.hero.with";
            PartyKit.hero(g, font, r, h.name(), h.is().isEmpty() ? Tidepool.tr(does + ".short") : font.width(line(h)) > r.w() - 23 && h.task().equals("with") && !h.skill().isEmpty() ? Tidepool.tr("hero.skill." + h.skill()) + " " + h.level() : line(h), h.body(), view.numbers().colour());
            if (h.choice()) PartyKit.pip(g, r.right() - 4, r.y() + 5, PartyKit.BRASS);
            if ((mine || captain()) && !h.is().isEmpty()) {
                hovers.add(new Hover(r, () -> List.of(h.name(), line(h), h.choice() ? "\u00a76" + Tidepool.tr("hero.waits") : "", Tidepool.tr("hero.click"))));
                continue;
            }
            hovers.add(new Hover(r, () -> List.of(h.name(), Tidepool.tr(does), Tidepool.tr(mine ? "party.hero.never" : "party.leader.next"), mine && h.pips() > 0 ? Tidepool.tr("hero.click") : "")));
        }
    }

    private void apart(GuiGraphics g) {
        Tidepool.Rect c = column(false);
        NestFrame.wrapped(g, font, Tidepool.tr("party.apart." + view.apart(), view.town()), c.x() + 2, c.y() + HEADS + 4, c.w() - 6, T.muted());
    }

    private void row(GuiGraphics g, Row row, boolean lit) {
        Squad s = row.s();
        Tidepool.Rect r = new Tidepool.Rect(row.card().getX(), row.card().getY(), row.card().getWidth(), row.card().getHeight());
        if (captives) {
            int would = willing(row.mine(), s);
            boolean dear = row.mine() && dear(s);
            int before = (row.mine() ? view.held() : view.jail()).all().stacks().stream().filter(x -> Roster.alike(x, s)).mapToInt(Squad::size).sum();
            PartyKit.captives(g, font, r, s, body(s.species()).orElse(null), buttons(row), lit || picked.equals(id(row.mine(), s)), s.size() > before,
                    sells() ? Tidepool.tr(dear ? "party.captives.dear" : "party.captives.each", Tidepool.number(price(s))) : would > 0 ? Tidepool.tr("party.captives.join", would) : "", dear ? BAD : PartyKit.ADDED);
            return;
        }
        int was = view(row.mine()).stacks().stream().filter(x -> Roster.alike(x, s)).mapToInt(Squad::size).sum();
        PartyKit.row(g, font, r, s, body(s.species()).orElse(null), view.numbers().colour(), day(), buttons(row), lit || picked.equals(id(row.mine(), s)), s.size() > was, was == 0);
    }

    /** One side as the server last sent it. */
    private static Roster view(boolean mine) {
        return mine ? view.party() : view.garrison();
    }

    /** What both sides cost, and how the party is: each a word and a number, and what it is made of under the mouse. */
    private void foot(GuiGraphics g, Tidepool.Rect f) {
        int x = column(false).x(), y = f.bottom() - 31, most = f.w() / 8;
        g.fill(x, y - 4, column(true).right(), y - 3, 0xFF9C8A66);
        Roster mine = draft.party();
        String problem = problem();
        if (!problem.isEmpty()) g.drawString(font, Tidepool.fit(font, problem, column(false).w()), x, y - 14, BAD, false);
        int cost = cost(), days = RosterRules.days(food(), mouths());
        int w = (column(true).right() - 3 * Math.min(46, most) - 6 - MUCH - x) / 5;
        List<RosterRules.Reason> why = reasons();
        int morale = RosterRules.morale(why);
        stat(g, x, y, w, "fund", Tidepool.number(fund()), cost > 0 ? BAD : sold() > 0 ? PartyKit.ADDED : T.text(), () -> {
            List<String> out = new ArrayList<>(List.of(Tidepool.tr("party.fund", view.town()), Tidepool.number(view.numbers().fund()) + " " + Tidepool.tr("party.fund.now")));
            if (cost > 0) out.add("\u00a7c-" + Tidepool.number(cost) + " " + Tidepool.tr("party.fund.raises"));
            if (sold() > 0) out.add("\u00a7a+" + Tidepool.number(sold()) + " " + Tidepool.tr("party.fund.captives"));
            return out;
        });
        int all = wage(mine) + (garrison() ? wage(draft.other()) : 0);
        stat(g, x + w, y, w, "wages", Tidepool.number(all), T.text(), () -> {
            List<String> out = new ArrayList<>(List.of(Tidepool.tr("party.wages", Tidepool.number(all))));
            wages(out, mine, "party.yours", "");
            if (garrison()) wages(out, draft.other(), captain() ? "party.captain" : "party.garrison", captain() ? view.leaders().isEmpty() ? "" : view.leaders().getFirst().name() : place());
            out.add(Tidepool.tr("party.wages.who", view.town()));
            return out;
        });
        stat(g, x + 2 * w, y, w, "food", mine.isEmpty() ? "-" : Tidepool.tr("party.days", days), !mine.isEmpty() && days < 1 ? BAD : T.text(), () -> List.of(
                Tidepool.tr("party.food"), Tidepool.tr("party.food.has", food()), Tidepool.tr("party.food.eats", RosterRules.eats(mouths())), Tidepool.tr("party.food.pack", RosterRules.PACK_DAYS)));
        stat(g, x + 3 * w, y, w, "pace", mine.isEmpty() ? "-" : Tidepool.tr("party.pace." + PartyRules.gait(mine.stacks()).name().toLowerCase(Locale.ROOT)), T.text(), () -> {
            List<String> out = new ArrayList<>(List.of(Tidepool.tr("party.pace", String.format(Locale.ROOT, "%.1f", PartyRules.march(mine.stacks())))));
            mine.stacks().stream().min(Comparator.comparingDouble(s -> PartyRules.pace(s))).ifPresent(s -> out.add(Tidepool.tr("party.pace.slowest", name(s))));
            int slower = (int) Math.round(100 * (1 - PartyRules.crowd(mine.size())));
            if (slower > 0) out.add(Tidepool.tr("party.pace.crowd", slower, mine.size()));
            return out;
        });
        stat(g, x + 4 * w, y, w, "morale", mine.isEmpty() ? "-" : String.valueOf(morale), mine.isEmpty() || morale >= 40 ? T.text() : BAD, () -> {
            List<String> out = new ArrayList<>(List.of(Tidepool.tr("party.morale", morale)));
            for (RosterRules.Reason r : why) out.add((r.key().equals("base") ? "" : r.amount() > 0 ? "\u00a7a" : "\u00a7c") + signed(r.amount()) + " " + Tidepool.tr("party.morale." + r.key()));
            out.add(Tidepool.tr("party.morale.does"));
            return out;
        });
    }

    /** What one side is paid, stack by stack. */
    private static void wages(List<String> out, Roster r, String whose, String town) {
        if (r.isEmpty()) return;
        out.add(Tidepool.number(wage(r)) + "  " + Tidepool.tr(whose, town));
        for (Squad s : sorted(r).subList(0, Math.min(5, r.stacks().size()))) out.add("\u00a77  " + Tidepool.number(CivTuning.money(SquadRules.wage(s))) + "  " + s.size() + " " + name(s));
    }

    private void stat(GuiGraphics g, int x, int y, int w, String key, String value, int colour, Supplier<List<String>> says) {
        hovers.add(new Hover(PartyKit.stat(g, font, x, y, w, Tidepool.tr("party.stat." + key), value, colour), says));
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

    static void forShots(PartyPayload msg, boolean captives) {
        view = msg;
        PartyScreen s = new PartyScreen();
        s.captives = captives;
        Minecraft.getInstance().setScreen(s);
        // On the way to a sale two of the first row stand on the city's side already.
        if (sells()) for (int i = 0; i < 2; i++) {
            Squad first = sorted(s.shown(true)).getLast();
            s.step(new Step(What.HAND_OVER, true, first.species(), PartyDraft.kind(first), "", 1));
        }
    }
}
