package dev.primordia.neoforge.client;

import dev.primordia.core.civ.rival.CityBargain;
import dev.primordia.core.civ.rival.CityDealings;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.neoforge.client.editor.Hall;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.BargainOfferPayload;
import dev.primordia.neoforge.network.BargainPayload;
import dev.primordia.neoforge.network.BargainPayload.Kind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The bargaining table with a city's chief ({@code docs/city-dealings.md}): the two of them in a hall ({@link Hall}), what is offered on the table
 * between them with its name under it, and one bar for how fair it is. Asking for something opens one short list and nothing more.
 */
public final class BargainScreen extends Screen implements Slides {
    private static final int BONE = 0xFFFFFAEA, SAND = 0xFFC9B894, GOLD = 0xFFF0C766, GOOD = 0xFF8FD6A0, BAD = 0xFFF0A08A;
    /** How many rows a list shows, and how wide it is, in fine pixels. */
    private static final int ROWS = 6, LIST_W = 116, ROW = 13;
    private static final String CREDITS = "";

    /** The list that is open. */
    private enum Open { NONE, ADD, ASK, GOODS, WAR, END, CITY, OURS }

    private BargainPayload deal;
    private final Hall hall = new Hall();
    /** What lies on each side, in the order it was put there: goods by id, {@link #CREDITS}, or a promise's id. */
    private final Map<String, Integer> gives = new LinkedHashMap<>(), gets = new LinkedHashMap<>();
    private Open open = Open.NONE;
    private int first;
    /** Why the last offer came to nothing, until the table changes. */
    private Component no;

    private BargainScreen(BargainPayload deal) {
        super(Component.literal(deal.city()));
        this.deal = deal;
        start();
    }

    public static void open(BargainPayload deal) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof BargainScreen s && s.deal.entity() == deal.entity()) s.again(deal);
        else mc.setScreen(new BargainScreen(deal));
    }

    /** The server says why nothing came of an offer. */
    public static void refused(Component why) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof BargainScreen s) s.no = why;
        else mc.gui.setOverlayMessage(why, false);
    }

    /** The table looks different now: what can't be had any more is taken off it. */
    private void again(BargainPayload now) {
        deal = now;
        gives.entrySet().removeIf(e -> e.getValue() > most(false, e.getKey()));
        gets.entrySet().removeIf(e -> e.getValue() > most(true, e.getKey()));
        start();
        Component said = no;
        fill();
        no = said;
    }

    /** Tribute is asked for at once, so the town's part starts as all of it, as far as it can pay. */
    private void start() {
        if (deal.demands() > 0 && gives.isEmpty()) gives.put(CREDITS, Math.min(deal.fund(), deal.demands()));
    }

    // ---- the sums -----------------------------------------------------------------------------------------------------------

    private Optional<BargainPayload.Row> row(String item) {
        return deal.rows().stream().filter(r -> r.item().equals(item)).findFirst();
    }

    private Optional<BargainPayload.Promise> promise(String id) {
        return deal.promises().stream().filter(p -> p.id().equals(id)).findFirst();
    }

    private CityGoods.Good good(BargainPayload.Row r) {
        return new CityGoods.Good(r.item(), r.stock(), r.supply(), r.need(), r.usual(), deal.markUp());
    }

    /** The most of something a side can put down. */
    private int most(boolean theirs, String what) {
        if (what.equals(CREDITS)) return theirs ? CityBargain.most(deal.purse(), promised()) : deal.fund();
        if (promise(what).isPresent()) return 1;
        return row(what).map(r -> !theirs ? r.mine() : r.given() ? 0 : good(r).whole()).orElse(0);
    }

    /** What the ruler counts the town's own cities on the table as. */
    private int cities() {
        return gives.keySet().stream().flatMap(id -> promise(id).stream()).mapToInt(BargainPayload.Promise::price).sum();
    }

    private int promised() {
        return gets.keySet().stream().flatMap(id -> promise(id).stream()).mapToInt(BargainPayload.Promise::price).sum();
    }

    private int worth(boolean theirs) {
        long sum = 0;
        for (var e : (theirs ? gets : gives).entrySet()) {
            var r = row(e.getKey());
            if (r.isPresent()) sum += theirs ? good(r.get()).asksFor(e.getValue()) : pays(r.get(), e.getValue());
        }
        return (int) Math.min(Integer.MAX_VALUE, sum);
    }

    private long pays(BargainPayload.Row r, int crates) {
        return r.given() ? (long) r.usual() * crates : good(r).paysFor(crates);
    }

    /** What a gift does to the standing: their favourite food counts for more than it is worth, and what they can't eat for nothing. */
    private int thinks(CityBargain.Deal d) {
        double goods = 0;
        for (var e : gives.entrySet()) {
            var r = row(e.getKey());
            if (r.isPresent()) goods += pays(r.get(), e.getValue()) * r.get().gift();
        }
        return CityDealings.giftRelation(CityBargain.sum(new CityBargain.Deal(d.pays(), goods, 0, 0, 0, 0)), deal.treaty());
    }

    /** The goods the town lays down that pass a test, by name. */
    private String named(java.util.function.Predicate<BargainPayload.Row> which) {
        return String.join(", ", gives.keySet().stream().flatMap(k -> row(k).stream()).filter(which).map(r -> name(r.item())).toList());
    }

    private CityBargain.Deal sum() {
        return new CityBargain.Deal(gives.getOrDefault(CREDITS, 0), worth(false), gets.getOrDefault(CREDITS, 0), worth(true), promised(), deal.demands(), cities());
    }

    private boolean empty() {
        return gives.isEmpty() && gets.isEmpty();
    }

    private boolean can(CityBargain.Deal d) {
        return !empty() && CityBargain.accepts(d) && stops(d).isEmpty();
    }

    /** What stands in the way of a deal, however fair it is: what the ruler says and the plain meaning. */
    private Optional<String[]> stops(CityBargain.Deal d) {
        if (deal.demands() > 0) return Optional.empty();
        if (!gets.isEmpty() && !deal.asks()) return Optional.of(new String[]{tr("said.rested"), tr("note.rested")});
        if (!d.gift() && !named(BargainPayload.Row::given).isEmpty()) return Optional.of(new String[]{tr("said.only_gift"), tr("note.only_gift", named(BargainPayload.Row::given))});
        if (cities() > 0 && gets.isEmpty()) return Optional.of(new String[]{tr("said.for_what"), tr("note.for_what")});
        if (d.asks() > most(true, CREDITS)) return Optional.of(new String[]{tr("said.purse"), tr("note.purse", Money.number(most(true, CREDITS)))});
        if (d.gift() && !deal.gift()) return Optional.of(new String[]{tr("said.no_gift"), tr("note.no_gift")});
        return Optional.empty();
    }

    /** Changes the credits until the deal is fair. */
    private void fair() {
        CityBargain.Deal d = CityBargain.fair(sum(), deal.fund(), most(true, CREDITS));
        if (d.pays() > 0) put(gives, CREDITS, d.pays());
        else gives.remove(CREDITS);
        if (d.asks() > 0) put(gets, CREDITS, d.asks());
        else gets.remove(CREDITS);
        fill();
    }

    private void put(Map<String, Integer> side, String what, int n) {
        if (side.containsKey(what) || side.size() < Hall.PLACES) side.put(what, n);
    }

    private void offer() {
        CityBargain.Deal d = sum();
        Map<String, Integer> crates = new LinkedHashMap<>();
        gives.forEach((k, n) -> { if (row(k).isPresent()) crates.put(k, -n); });
        gets.forEach((k, n) -> { if (row(k).isPresent()) crates.put(k, n); });
        PacketDistributor.sendToServer(new BargainOfferPayload(deal.entity(), d.pays(), d.asks(), crates, java.util.stream.Stream.concat(gets.keySet().stream(), gives.keySet().stream()).filter(k -> promise(k).isPresent()).toList(), (int) d.goods(), (int) d.wants()));
    }

    // ---- what can be pressed -------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        fill();
    }

    private double fw() { return Fine.from(width); }

    private double fh() { return Fine.from(height); }

    private static String tr(String key, Object... args) { return Tidepool.tr("bargain." + key, args); }

    /** Lays out everything that can be pressed, again whenever the table changes. */
    private void fill() {
        no = null;
        clearWidgets();
        for (boolean theirs : new boolean[]{false, true}) {
            Map<String, Integer> side = theirs ? gets : gives;
            int i = 0;
            for (String what : List.copyOf(side.keySet())) {
                double y = lineY(i++), x = lineX(theirs, what, side.get(what)) + labelWide(what, side.get(what)) + 5;
                if (promise(what).isEmpty()) {
                    addRenderableWidget(FinePress.word("-", () -> step(theirs, what, -1)).at(x, y));
                    addRenderableWidget(FinePress.word("+", () -> step(theirs, what, 1)).at(x + 11, y));
                    x += 22;
                }
                addRenderableWidget(FinePress.word("×", () -> {
                    side.remove(what);
                    if (theirs) gets.computeIfPresent(CREDITS, (k, n) -> Math.min(n, most(true, CREDITS)) > 0 ? Math.min(n, most(true, CREDITS)) : null);
                    fill();
                }).at(x, y));
            }
            boolean more = side.size() < Hall.PLACES && (theirs ? deal.asks() : deal.demands() > 0 || deal.gift() || deal.asks());
            if (!more) continue;
            Open list = theirs ? Open.ASK : Open.ADD;
            FinePress add = FinePress.word(tr(theirs ? "ask" : "add"), () -> show(open == list ? Open.NONE : list)).on(() -> open == list);
            addRenderableWidget(add.at(middle(theirs) - add.wide() / 2.0, lineY(side.size()) + 1));
        }
        FinePress offer = FinePress.plaque(tr("offer"), this::offer);
        offer.active = can(sum());
        addRenderableWidget(offer.at(fw() - 10 - offer.wide(), fh() - 25));
        FinePress fair = FinePress.word(tr("fair"), this::fair);
        fair.active = !empty() && deal.demands() + gets.size() > 0 && CityBargain.sum(sum()) != 0;
        addRenderableWidget(fair.at(fw() - 22 - offer.wide() - fair.wide(), fh() - 21));
        addRenderableWidget(FinePress.word(tr("leave"), this::onClose).at(10, fh() - 21));
        list();
    }

    /** Only a list to swipe; a finger held still moves more at once. */
    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) { return dev.primordia.core.phone.Finger.Slide.WHEEL; }

    @Override
    public boolean holdIsShift() { return true; }

    private void step(boolean theirs, String what, int by) {
        boolean more = hasShiftDown() || Touch.shift();
        Map<String, Integer> side = theirs ? gets : gives;
        int n = side.getOrDefault(what, 0), many = what.equals(CREDITS) ? more ? 10 : n >= 10_000 ? 1_000 : 100 : more ? 4 : 1;
        // Credits go to round hundreds, so a sum that was made fair is easy to round off.
        int to = !what.equals(CREDITS) || more ? n + by * many : by > 0 ? (n / many + 1) * many : (n + many - 1) / many * many - many;
        to = Math.min(to, most(theirs, what));
        if (to <= 0) side.remove(what);
        else side.put(what, to);
        fill();
    }

    private void show(Open what) {
        open = what;
        first = 0;
        fill();
    }

    /** One row of the open list: what it says, what stands behind it, and what it does. */
    private record Choice(String name, String note, Runnable run) {}

    private List<Choice> choices() {
        boolean theirs = open != Open.ADD && open != Open.OURS;
        List<Choice> out = new ArrayList<>();
        switch (open) {
            case ADD -> {
                if (!gives.containsKey(CREDITS) && deal.fund() > 0) out.add(new Choice(org.apache.commons.lang3.StringUtils.capitalize(Tidepool.tr("money.name")), tr("fund", Money.number(deal.fund())), () -> lay(false, CREDITS)));
                if (can(Kind.OURS)) out.add(new Choice(tr("city"), tr("ours.note"), () -> show(Open.OURS)));
                for (BargainPayload.Row r : deal.rows()) if (r.mine() > 0 && (!r.given() || deal.gift() && deal.demands() <= 0) && !gives.containsKey(r.item()) && !gets.containsKey(r.item())) out.add(new Choice(name(r.item()), tr("have", r.mine()), () -> lay(false, r.item())));
            }
            case ASK -> {
                if (!gets.containsKey(CREDITS) && most(true, CREDITS) > 0) out.add(new Choice(org.apache.commons.lang3.StringUtils.capitalize(Tidepool.tr("money.name")), tr("purse", Money.number(most(true, CREDITS))), () -> lay(true, CREDITS)));
                out.add(new Choice(tr("goods"), tr("goods.note"), () -> show(Open.GOODS)));
                if (can(Kind.WAR)) out.add(new Choice(tr("war"), tr("war.note"), () -> show(Open.WAR)));
                if (can(Kind.END)) out.add(new Choice(tr("end"), tr("end.note"), () -> show(Open.END)));
                if (can(Kind.CITY)) out.add(new Choice(tr("city"), tr("city.note"), () -> show(Open.CITY)));
            }
            case GOODS -> {
                for (BargainPayload.Row r : deal.rows()) if (!r.given() && good(r).whole() > 0 && !gets.containsKey(r.item()) && !gives.containsKey(r.item())) out.add(new Choice(name(r.item()), tr("have", good(r).whole()), () -> lay(true, r.item())));
            }
            case CITY, OURS -> {
                for (BargainPayload.Promise p : deal.promises()) if (p.kind() == Kind.valueOf(open.name()) && !gets.containsKey(p.id()) && !gives.containsKey(p.id())) out.add(new Choice(p.with(), Money.number(p.price()), () -> lay(theirs, p.id())));
            }
            case WAR, END -> {
                for (BargainPayload.Promise p : deal.promises()) if (p.kind() == Kind.valueOf(open.name())) out.add(new Choice(p.with(), p.price() > 0 ? Money.number(p.price()) : tr("gladly"), () -> lay(theirs, p.id())));
            }
            default -> {}
        }
        return out;
    }

    /** Whether something of this kind can still be put down: one war and one end to trade, and neither beside cities. */
    private boolean can(Kind kind) {
        List<Kind> there = java.util.stream.Stream.concat(gets.keySet().stream(), gives.keySet().stream()).flatMap(k -> promise(k).stream()).map(BargainPayload.Promise::kind).toList();
        boolean city = kind == Kind.CITY || kind == Kind.OURS;
        return deal.promises().stream().anyMatch(p -> p.kind() == kind && !gets.containsKey(p.id()) && !gives.containsKey(p.id()))
                && (city ? !there.contains(Kind.WAR) && !there.contains(Kind.END) : !there.contains(kind) && !there.contains(Kind.CITY) && !there.contains(Kind.OURS));
    }

    private void lay(boolean theirs, String what) {
        put(theirs ? gets : gives, what, Math.min(what.equals(CREDITS) ? 100 : 1, Math.max(1, most(theirs, what))));
        show(Open.NONE);
    }

    private double listX() {
        return Math.min(fw() * 0.43, fw() - LIST_W - 4);
    }

    private void list() {
        if (open == Open.NONE) return;
        List<Choice> all = choices();
        first = Math.max(0, Math.min(first, all.size() - ROWS));
        for (int i = 0; i < Math.min(ROWS, all.size()); i++) {
            Choice c = all.get(first + i);
            addRenderableWidget(FinePress.word(c.name(), c.run()).at(listX() + 6, 20 + i * ROW));
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (open == Open.NONE || sy == 0) return false;
        int was = first;
        first = Math.max(0, Math.min(choices().size() - ROWS, first - (int) Math.signum(sy)));
        if (first != was) fill();
        return true;
    }

    // ---- where things are ----------------------------------------------------------------------------------------------------

    private double middle(boolean theirs) {
        return Hall.edge(fw(), fh(), theirs)[0];
    }

    private double lineY(int i) {
        return Math.min(Hall.edge(fw(), fh(), false)[1] + 4, fh() - 86) + i * ROW;
    }

    private String label(String what, int n) {
        var p = promise(what);
        if (p.isPresent()) return switch (p.get().kind()) {
            case WAR -> tr("war.on", p.get().with());
            case END -> tr("end.with", p.get().with());
            case CITY, OURS -> p.get().with();
        };
        return Money.number(n) + " " + (what.equals(CREDITS) ? Tidepool.tr("money.name") : name(what));
    }

    private int labelWide(String what, int n) {
        return Tidepool.font().width(label(what, n));
    }

    /** Where a line under the table starts, its small signs counted. */
    private double lineX(boolean theirs, String what, int n) {
        int wide = labelWide(what, n) + (promise(what).isPresent() ? 12 : 34);
        return Math.clamp(Math.round(middle(theirs) - wide / 2.0), 4, Math.max(4, fw() - 4 - wide));
    }

    private static String name(String item) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)).getDescription().getString();
    }

    // ---- drawing -------------------------------------------------------------------------------------------------------------

    private List<Hall.Thing> things(boolean theirs) {
        List<Hall.Thing> out = new ArrayList<>();
        (theirs ? gets : gives).forEach((what, n) -> {
            var p = promise(what);
            if (p.isPresent()) out.add(new Hall.Thing(p.get().kind() == Kind.WAR ? Hall.Kind.WAR : Hall.Kind.PAPER, "", 1));
            else if (what.equals(CREDITS)) out.add(new Hall.Thing(Hall.Kind.COINS, "", n < 500 ? 1 : n < 2000 ? 2 : 3));
            else out.add(new Hall.Thing(Hall.Kind.GOODS, what, n < 3 ? 1 : n < 8 ? 2 : 3));
        });
        if (theirs && deal.demands() > 0) out.add(new Hall.Thing(Hall.Kind.PAPER, "", 1));
        return out;
    }

    /** What the ruler says to the table as it is, and the plain meaning under it. */
    private String[] words(CityBargain.Deal d) {
        boolean yes = CityBargain.accepts(d);
        if (deal.demands() > 0) return new String[]{tr(yes ? "said.paid" : "said.unpaid"), yes ? tr("note.spared") : tr("note.wants", Money.number(deal.demands()))};
        if (empty() && deal.gift()) {
            Optional<BargainPayload.Row> loved = deal.rows().stream().filter(r -> r.gift() > 1).findFirst();
            if (loved.isPresent()) return new String[]{tr(deal.asks() ? "said.open" : "said.rested"), tr("note.loves", name(loved.get().item()))};
        }
        if (empty()) return new String[]{tr(deal.asks() ? "said.open" : "said.rested"), deal.asks() ? "" : tr("note.rested")};
        Optional<String[]> stops = stops(d);
        if (stops.isPresent()) return stops.get();
        if (d.gift()) {
            String bad = named(r -> r.gift() <= 0), loved = named(r -> r.gift() > 1);
            if (!bad.isEmpty()) return new String[]{tr("said.inedible"), tr("note.inedible", bad, thinks(d))};
            if (!loved.isEmpty()) return new String[]{tr("said.loved"), tr("note.loved", loved, thinks(d))};
            return new String[]{tr("said.gift"), tr("note.gift", thinks(d))};
        }
        double b = CityBargain.balance(d);
        if (!yes) return new String[]{tr(b < -0.4 ? "said.far" : "said.near"), tr("note.refuses")};
        int thanks = CityBargain.thanks(d);
        return new String[]{tr(thanks > 0 ? "said.generous" : "said.fair"), thanks > 0 ? tr("note.thanks", thanks) : tr("note.fair")};
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        Minecraft mc = Minecraft.getInstance();
        CityBargain.Deal d = sum();
        double balance = empty() ? 0 : CityBargain.balance(d);
        var them = mc.level != null && mc.level.getEntity(deal.entity()) instanceof CreatureEntity c && c.genome().isPresent() ? new Hall.Sitter(c.genome().get(), c.getUUID().hashCode(), c.dress()) : null;
        var me = mc.player == null ? null : ClientForms.self().map(f -> new Hall.Sitter(f.genome, mc.player.getUUID().hashCode())).orElse(null);
        hall.seat(me, them);
        hall.lay(things(false), things(true));
        hall.draw(g, width, height, balance);
        String[] says = words(d);
        try (Fine f = Fine.open(g)) {
            f.shade(0, f.h - 78, f.w, 78, 0xE00E0A08, true);
            // Who sits where.
            f.say(Component.literal(mc.player == null ? "" : mc.player.getGameProfile().getName()), 10, 8, BONE, 0);
            f.say(Component.literal(deal.town()), 10, 18, SAND, 0);
            f.say(Component.literal(deal.chief()), f.w - 10, 8, BONE, 1);
            f.say(Component.literal(deal.chief().contains(deal.city()) ? Tidepool.bandName(deal.relation()) : deal.city() + ", " + Tidepool.bandName(deal.relation())), f.w - 10, 18, SAND, 1);
            // The names of what lies on the table.
            for (boolean theirs : new boolean[]{false, true}) {
                int i = 0;
                for (var e : (theirs ? gets : gives).entrySet()) {
                    double x = lineX(theirs, e.getKey(), e.getValue()), y = lineY(i++);
                    f.box(x - 4, y - 2, labelWide(e.getKey(), e.getValue()) + (promise(e.getKey()).isPresent() ? 20 : 42), 12, 0x9016100C);
                    f.say(Component.literal(label(e.getKey(), e.getValue())), x, y, BONE, 0);
                }
                if (theirs && deal.demands() > 0) f.say(Component.literal(tr("peace", CityDealings.spareDays())), middle(true), lineY(0), BONE, 0.5);
            }
            // What the ruler makes of it: its words, and the bar with the mark for fair in its middle.
            double mid = f.w / 2, y = f.h - 46;
            f.say(Component.literal(says[0]), mid, y, BONE, 0.5);
            int half = 64;
            boolean yes = empty() ? CityBargain.accepts(d) : can(d);
            f.box(mid - half, y + 13, half * 2, 3, 0xC0120D0A);
            double to = mid + balance * half;
            if (!empty()) f.box(Math.min(mid, to), y + 13.5, Math.abs(to - mid), 2, yes ? GOOD : BAD);
            f.box(mid - 0.5, y + 11, 1, 7, GOLD);
            f.box(to - 1, y + 11.5, 2, 6, BONE);
            if (no != null) f.say(Component.literal(no.getString()), mid, y + 21, BAD, 0.5);
            else f.say(Component.literal(says[1]), mid, y + 21, empty() ? SAND : yes ? GOOD : BAD, 0.5);
            if (d.pays() != d.asks()) f.say(Component.literal(tr("left", Money.number(deal.fund()), Money.number(deal.fund() - d.pays() + d.asks()))), 10, f.h - 34, SAND, 0);
            if (open != Open.NONE) {
                List<Choice> all = choices();
                int rows = Math.min(ROWS, Math.max(1, all.size()));
                f.box(listX(), 4, LIST_W, 18 + rows * ROW, 0xE0171009);
                f.box(listX(), 4 + 18 + rows * ROW, LIST_W, 0.5, 0xFFC8B18A);
                f.say(Component.literal(tr(open == Open.ADD ? "add.title" : open == Open.WAR ? "war" : open == Open.END ? "end" : open == Open.GOODS ? "goods" : open == Open.CITY || open == Open.OURS ? "city" : "ask.title")), listX() + 6, 8, GOLD, 0);
                if (all.isEmpty()) f.say(Component.literal(tr("nothing")), listX() + 6, 20, SAND, 0);
                if (all.size() > ROWS) f.say(Component.literal((first + 1) + "-" + (first + ROWS) + "/" + all.size()), listX() + LIST_W - 6, 8, SAND, 1);
                for (int i = 0; i < Math.min(ROWS, all.size()); i++) {
                    Choice c = all.get(first + i);
                    if (Tidepool.font().width(c.name()) + Tidepool.font().width(c.note()) < LIST_W - 18) f.say(Component.literal(c.note()), listX() + LIST_W - 6, 20 + i * ROW, SAND, 1);
                }
            }
        }
        for (var r : renderables) r.render(g, mx, my, pt);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    // ---- pictures ------------------------------------------------------------------------------------------------------------

    /** Lays a deal down for a picture: "short", "fair", "ask" with the list open, or as it is. */
    void forShots(String what) {
        gives.clear();
        gets.clear();
        open = Open.NONE;
        start();
        if (what.equals("tribute")) deal.rows().stream().filter(r -> r.mine() > 0).findFirst().ifPresent(r -> put(gives, r.item(), Math.min(4, r.mine())));
        else {
            put(gives, CREDITS, 200);
            deal.rows().stream().filter(r -> r.mine() > 0).findFirst().ifPresent(r -> put(gives, r.item(), Math.min(4, r.mine())));
            if (!what.equals("ask")) deal.promises().stream().filter(p -> p.kind() == Kind.WAR && p.price() > 0).findFirst().or(() -> deal.promises().stream().findFirst()).ifPresent(p -> put(gets, p.id(), 1));
        }
        fill();
        if (what.equals("ask")) show(Open.ASK);
        if (what.equals("fair") || what.equals("tribute")) fair();
    }
}
