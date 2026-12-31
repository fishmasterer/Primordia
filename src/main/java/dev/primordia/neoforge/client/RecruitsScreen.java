package dev.primordia.neoforge.client;

import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.war.Offers;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.SquareRanks;
import dev.primordia.core.civ.war.SquareRanks.One;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.YardRanks;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.RecruitsActionPayload;
import dev.primordia.neoforge.network.RecruitsPayload;
import dev.primordia.neoforge.network.RecruitsPayload.Slot;
import dev.primordia.neoforge.network.RecruitsPayload.Voice;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The Recruits screen (docs/squads.md): open ground in the city, village or camp, with those who offer troops, their recruits beside them
 * and the player ({@link SquareRanks}). Whoever is chosen walks over to the player. Nobody is hired and nothing is paid until Hire.
 */
public final class RecruitsScreen extends TroopYardScreen {
    /** Who comes along, or waits with those who offer them, and the colour of those who wait. */
    private static final String YOU = "you", JOINED = "joined";
    private static final int WAITS = 0xB8A98A;
    /** The most of those just hired who still stand there. */
    private static final int STAY = 12;

    private static RecruitsPayload view = RecruitsPayload.NONE;

    /** One place for a recruit: whose, and which of theirs. */
    private record Pick(int voice, int slot) {
        String id() { return voice + "." + slot; }
    }

    /** Some who were hired while the screen is open. */
    private record Joined(String id, String troop, UUID species) {}

    private final Set<Pick> cart = new LinkedHashSet<>();
    private final List<Joined> joined = new ArrayList<>();
    private int hired;
    /** Who is chosen: a recruit's place, or the number of somebody who offers them. */
    private String picked = "";
    /** Whether taking them by force was clicked once. */
    private boolean sure;
    private final BlockPos feet;

    private RecruitsScreen() {
        super(Component.translatable("primordia.ui.recruits.title", view.place()));
        feet = Minecraft.getInstance().player.blockPosition();
    }

    /** Asks how things are now: the fund, once a companion was hired from it. */
    static void again() {
        PacketDistributor.sendToServer(new RecruitsActionPayload(false, List.of()));
    }

    /** What the server says about a place: it opens the screen, or tells an open one how things are now. */
    static void got(RecruitsPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof RecruitsScreen s) {
            RecruitsPayload was = view;
            view = msg;
            if (msg.party().size() > was.party().size()) s.join(was);
            s.cart.clear();
            s.sure = false;
            s.rebuildWidgets();
        } else if (msg.open()) {
            view = msg;
            mc.setScreen(new RecruitsScreen());
        }
    }

    /** Those who were hired stay with the player, and don't go back to where they waited. */
    private void join(RecruitsPayload was) {
        for (Pick p : all(was)) {
            Slot s = was.voices().get(p.voice()).slots().get(p.slot());
            if (!offers(s) || p.voice() < view.voices().size() && !slot(p).troop().isEmpty()) continue;
            Joined j = new Joined(JOINED + hired++, s.troop(), s.species());
            joined.add(j);
            Vec3 at = stood.remove(p.id());
            if (at != null) stood.put(j.id(), at);
        }
        while (joined.size() > STAY) joined.removeFirst();
    }

    static void forget() {
        view = RecruitsPayload.NONE;
    }

    // ---- who is chosen -----------------------------------------------------------------------------------------------

    private static List<Pick> all(RecruitsPayload v) {
        List<Pick> out = new ArrayList<>();
        for (int i = 0; i < v.voices().size(); i++) for (int k = 0; k < v.voices().get(i).slots().size(); k++) out.add(new Pick(i, k));
        return out;
    }

    /** Those who can be seen: somebody waits there, and their place is open. */
    private static List<Pick> seen() { return all(view).stream().filter(p -> offers(slot(p))).toList(); }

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

    private static Squad squad(Slot s) {
        Troop t = Troop.byId(s.troop()).orElseThrow();
        return new Squad(UUID.randomUUID(), Squad.Rank.at(t.tier()), Optional.of(t), Offers.BAND, List.of(), s.species(), new Claimant(Claimant.SETTLEMENT, s.species()), 0, 0);
    }

    private static int wage(Squad s) { return CivTuning.money(SquadRules.wage(s)); }

    private static int wage(Roster r) { return r.stacks().stream().mapToInt(RecruitsScreen::wage).sum(); }

    @Nullable
    private Pick pick() { return seen().stream().filter(p -> p.id().equals(picked)).findFirst().orElse(null); }

    @Nullable
    private Voice voice() {
        for (int i = 0; i < view.voices().size(); i++) if (picked.equals(String.valueOf(i))) return view.voices().get(i);
        return null;
    }

    @Override
    List<String> ids() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < view.voices().size(); i++) {
            int voice = i;
            out.add(String.valueOf(i));
            seen().stream().filter(p -> p.voice() == voice).map(Pick::id).forEach(out::add);
        }
        return out;
    }

    @Override
    String chosen() { return picked; }

    /** A second click on a recruit takes them along, or sends them back. */
    @Override
    void press(String id) {
        Pick p = pick();
        if (p != null && id.equals(picked)) {
            toggle(p);
            return;
        }
        picked = id;
        sure = false;
        rebuildWidgets();
    }

    @Override
    void step(int by) {
        List<String> all = ids();
        if (all.isEmpty()) return;
        picked = all.get(Math.floorMod(all.indexOf(picked) + by, all.size()));
        sure = false;
        rebuildWidgets();
    }

    // ---- the square --------------------------------------------------------------------------------------------------

    /** Where each stood last, and who is still walking. */
    private final Map<String, Vec3> stood = new HashMap<>();
    private final Map<String, CampView.Walk> walks = new HashMap<>();

    @Override
    BlockPos place() { return feet; }

    @Override
    Set<UUID> people() { return Set.of(); }

    private static Optional<Genome> body(UUID species) {
        return view.bodies().stream().filter(b -> b.id().equals(species)).findFirst();
    }

    @Nullable
    private One one(Map<String, CreatureEntity> bodies, String id, @Nullable Genome body, String troop, int colour) {
        CreatureEntity c = made("recruits:" + id, body);
        if (c == null) return null;
        if (!troop.isEmpty()) c.setSquadMarks(SquadMarks.of(colour, false, Troop.byId(troop).orElse(null)));
        bodies.put(id, c);
        return new One(id, tall(c));
    }

    @Override
    void gather() {
        Map<String, CreatureEntity> bodies = new HashMap<>();
        List<SquareRanks.Group> groups = new ArrayList<>();
        List<One> along = new ArrayList<>();
        for (Joined j : joined) {
            One o = one(bodies, j.id(), body(j.species()).orElseGet(() -> standIn(view.bodies())), j.troop(), view.numbers().colour());
            if (o != null) along.add(o);
        }
        for (int i = 0; i < view.voices().size(); i++) {
            One who = one(bodies, String.valueOf(i), view.voices().get(i).body(), "", 0);
            if (who == null) continue;
            List<One> recruits = new ArrayList<>();
            for (Pick p : seen()) if (p.voice() == i) {
                One o = one(bodies, p.id(), body(slot(p).species()).orElseGet(() -> standIn(view.bodies())), slot(p).troop(), cart.contains(p) ? view.numbers().colour() : WAITS);
                if (o == null) continue;
                recruits.add(o);
                if (cart.contains(p)) along.add(o);
            }
            groups.add(new SquareRanks.Group(who, recruits));
        }
        One you = one(bodies, YOU, ClientForms.self().map(f -> f.genome).orElse(null), "", 0);
        SquareRanks.Square square = SquareRanks.stand(groups, you == null ? new One(YOU, 1) : you, along);
        double half = Math.ceil(Math.max(4, square.half())), aspect = (double) width / Math.max(1, height);
        if (yard == null) yard = MusterYard.find(null, half, aspect);
        CampShots.Shot shot = yard.shot(half, aspect);
        CampView.to(shot);
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Map<String, Vec3> before = new HashMap<>(stood);
        stood.clear();
        square.at().forEach((id, spot) -> {
            CreatureEntity c = bodies.get(id);
            if (c == null) return;
            Vec3 at = floor(YardRanks.spot(yard.middle(), yard.dir(), spot, true, 0)), was = before.get(id);
            CampView.Walk going = walks.get(id);
            if (was != null && was.distanceToSqr(at) > 0.01) walks.put(id, CampView.Walk.now(going == null ? was : going.from().lerp(was, going.gone()), at));
            stood.put(id, at);
            stand(cast, now, id, c, at, shot.eye(), whole(c) * (float) Math.min(1, YardRanks.LARGEST / tall(c)));
            CampView.Walk walk = walks.get(id);
            if (walk != null && walk.gone() < 1) cast.set(cast.size() - 1, cast.getLast().going(walk));
        });
        walks.values().removeIf(q -> q.gone() >= 1);
        cast(cast, now, others(), shot.eye());
        CampView.ghost(List.of());
    }

    // ---- the buttons -------------------------------------------------------------------------------------------------

    @Override
    void buttons() {
        if (pick() == null && voice() == null) picked = seen().isEmpty() ? "0" : seen().getFirst().id();
        List<FinePress> row = new ArrayList<>();
        row.add(FinePress.word(Tidepool.tr("recruits.troops"), this::troops));
        if (view.voices().size() > 2) // a city, which has a Playhouse: a village has two who offer troops and a tribe one
            row.add(FinePress.word(Tidepool.tr("recruits.playhouse"), HeroScreen::askPlayhouse));
        if (view.force()) row.add(tip(FinePress.word(Tidepool.tr("recruits.force" + (sure ? ".sure" : "")), this::takeAll).on(() -> sure), Component.literal(
                Tidepool.tr("recruits.force.what") + "\n\u00a7c" + Tidepool.tr("recruits.force.cost", view.place(), Offers.FORCE, Offers.FORCE_CITY))));
        FinePress cancel = FinePress.word(Tidepool.tr("recruits.cancel"), this::onClose), all = FinePress.word(Tidepool.tr("recruits.all"), () -> {
            for (Pick p : seen()) if (stop(slot(p)).isEmpty()) cart.add(p);
            rebuildWidgets();
        });
        all.active = seen().stream().anyMatch(p -> !cart.contains(p) && stop(slot(p)).isEmpty());
        double x = w - EDGE;
        for (FinePress b : List.of(cancel, all)) {
            x -= addRenderableWidget(b).wide();
            b.at(x, wordsY());
            x -= 13;
        }
        words(row, x);
        List<FinePress> end = new ArrayList<>();
        Pick p = pick();
        if (p != null) {
            FinePress b = FinePress.plaque(Tidepool.tr(cart.contains(p) ? "recruits.stay" : "recruits.take", Offers.BAND), () -> toggle(p));
            String stop = cart.contains(p) ? "" : stop(slot(p));
            b.active = stop.isEmpty();
            if (!stop.isEmpty()) tip(b, "recruits.stop." + stop, view.town());
            end.add(b);
        }
        FinePress hire = FinePress.gold(cart.isEmpty() ? Tidepool.tr("recruits.hire") : Tidepool.tr("recruits.hire.for", cart.size() * Offers.BAND, Tidepool.number(cost())), this::hire);
        hire.active = !cart.isEmpty();
        end.add(hire);
        end(1, end);
    }

    /** The page of the one chosen, or of the first who is offered here. */
    private void troops() {
        Pick p = pick();
        Slot s = p != null ? slot(p) : view.voices().stream().flatMap(v -> v.slots().stream()).filter(x -> !x.troop().isEmpty()).findFirst().orElse(null);
        if (s != null) page(s);
    }

    private static void page(Slot s) { TroopScreen.open(Troop.byId(s.troop()).orElseThrow(), body(s.species()).orElse(null), view.numbers().colour()); }

    /** The place stays on the screen, with whoever was hired beside the player. */
    private void hire() {
        PacketDistributor.sendToServer(new RecruitsActionPayload(false, cart.stream().map(p -> new RecruitsActionPayload.Pick(view.voices().get(p.voice()).id(), p.slot(), slot(p).troop())).toList()));
    }

    private void takeAll() {
        if (sure) PacketDistributor.sendToServer(new RecruitsActionPayload(true, List.of()));
        sure = !sure;
        rebuildWidgets();
    }

    /** The other mouse button opens a recruit's page. */
    @Override
    public boolean mouseClicked(double x, double y, int button) {
        String id = button == 1 ? under() : null;
        for (Pick p : seen()) if (p.id().equals(id)) {
            page(slot(p));
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    // ---- what is said ------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        title(f, getTitle().getString(), false);
        double y = titleY() + 15;
        if (!view.land().isEmpty()) {
            say(f, Tidepool.tr("recruits.land." + view.land()), EDGE, y, false, SOFT, List::of);
            y += LINE;
        }
        for (String line : said(view.stop().isEmpty() ? Tidepool.tr("recruits.more") : Tidepool.tr("recruits.stop." + view.stop(), view.town()))) {
            f.say(Component.literal(line), EDGE, y, view.stop().isEmpty() ? SOFT : BAD, 0);
            y += 10;
        }
        party(f);
        for (Standing s : standing) if (!s.id().equals(YOU) && !s.id().startsWith(JOINED)) body(s, s.id());
        for (int i = 0; i < view.voices().size(); i++) tag(String.valueOf(i), role(view.voices().get(i)), next(view.voices().get(i)), view.voices().get(i).standing() < 0 ? BAD : SOFT);
        for (Pick p : seen()) {
            // Those who come along have one name together, and in a narrow window the price alone has to do.
            boolean on = picked.equals(p.id()), poor = !cart.contains(p) && stop(slot(p)).equals("poor");
            if (cart.contains(p) && !on) continue;
            String price = Tidepool.number(slot(p).price());
            if (narrow() && !on) tag(p.id(), price, "", SOFT);
            else tag(p.id(), Tidepool.tr("troop." + slot(p).troop()) + " " + Offers.BAND, Tidepool.tr("recruits.each", price), poor ? BAD : SOFT);
        }
        along();
        chosen(f);
    }

    /** Somebody who offers troops, by name and by what they are. */
    private static String role(Voice v) { return Tidepool.tr("recruits.voice", v.name(), Tidepool.tr("recruits.role." + v.role())); }

    /** That they only offer troops and aren't one of them, or when there are some to be had. */
    private static String next(Voice v) {
        if (v.slots().stream().anyMatch(RecruitsScreen::offers)) return Tidepool.tr("recruits.offers");
        int needs = v.slots().stream().mapToInt(Slot::needs).filter(n -> n > 0).min().orElse(0);
        return needs > 0 ? Tidepool.tr("recruits.next", needs) : v.slots().stream().anyMatch(s -> s.troop().isEmpty()) ? Tidepool.tr("recruits.next.dawn") : "";
    }

    /** One name over the player and those who come along. */
    private void along() {
        Set<String> with = new HashSet<>(Set.of(YOU));
        for (Pick p : cart) with.add(p.id());
        for (Joined j : joined) with.add(j.id());
        List<Standing> all = standing.stream().filter(s -> with.contains(s.id())).toList();
        if (all.isEmpty()) return;
        int n = (cart.size() + joined.size()) * Offers.BAND;
        double top = all.stream().mapToDouble(s -> s.feet().y + s.tall()).max().orElseThrow();
        Vec3 at = all.stream().map(Standing::feet).reduce(Vec3.ZERO, Vec3::add).scale(1.0 / all.size());
        tag(new Vec3(at.x, top + 0.3, at.z), n == 0 ? Tidepool.tr("recruits.you") : Tidepool.tr("recruits.along", n), n == 0 ? WHITE : GOOD, "", SOFT, false, "");
    }

    /** The player's party with those who come along, what the town's fund has left, and what they all cost a day. */
    private void party(Fine f) {
        title(f, Tidepool.tr("party.yours"), true);
        double y = titleY() + 15;
        int size = view.party().size() + cart.size() * Offers.BAND, cost = cost(), fund = view.numbers().fund(), wages = wage(view.party()) + cart.stream().mapToInt(p -> wage(squad(slot(p)))).sum();
        say(f, Tidepool.tr("party.of", size, view.numbers().most()), w - EDGE, y, true, cart.isEmpty() ? SOFT : GOOD, () -> List.of(Tidepool.tr("party.size", size, view.numbers().most()), cart.isEmpty() ? "" : Tidepool.tr("recruits.cart.joins")));
        double x = say(f, Tidepool.tr("party.says.fund", Tidepool.number(fund - cost)), w - EDGE, y + LINE, true, cost > 0 ? BAD : SOFT, () -> List.of(Tidepool.tr("party.fund", view.town()),
                Tidepool.number(fund) + " " + Tidepool.tr("party.fund.now"), cost == 0 ? "" : "\u00a7c-" + Tidepool.number(cost) + " " + Tidepool.tr("recruits.fund.cart")));
        int eats = RosterRules.eats(size, RosterRules.free(size, view.numbers().before()));
        if (SquadTuning.now().townWages() <= 0) say(f, Tidepool.tr("party.says.eats", eats), x, y + LINE, true, SOFT, () -> List.of(Tidepool.tr("party.eats", eats), Tidepool.tr("party.eats.hungry")));
        else say(f, Tidepool.tr("party.says.wages", Tidepool.number(wages)), x, y + LINE, true, SOFT, () -> List.of(Tidepool.tr("party.wages", Tidepool.number(wages)), Tidepool.tr("party.wages.who", view.town())));
    }

    /** Two lines about who is chosen. */
    private void chosen(Fine f) {
        Pick p = pick();
        Voice v = voice();
        if (p == null && v == null) return;
        String first, second, stop = "";
        List<String> more;
        if (p != null) {
            Slot s = slot(p);
            Troop t = Troop.byId(s.troop()).orElseThrow();
            first = Tidepool.tr(SquadTuning.now().townWages() > 0 ? "recruits.says" : "recruits.says.once", Tidepool.tr("troop." + t.id()) + " " + PartyKit.roman(t.tier()), Tidepool.number(s.price()), Tidepool.number(wage(squad(s))), Offers.BAND);
            second = Tidepool.tr("army.group." + t.role().group().name().toLowerCase(Locale.ROOT)) + (t.next().isEmpty() ? "" : ". " + becomes(t));
            if (!cart.contains(p) && !stop(s).isEmpty()) stop = Tidepool.tr("recruits.stop." + stop(s), view.town());
            more = List.of(body(s.species()).map(Genome::name).orElse(""), first, second, stop.isEmpty() ? Tidepool.tr(cart.contains(p) ? "recruits.out" : "recruits.in") : "\u00a7c" + stop);
        } else {
            first = role(v) + ". " + Tidepool.tr("recruits.stays");
            second = Tidepool.tr("recruits.standing", v.standing()) + ". " + Tidepool.tr("recruits.standing.how");
            more = new ArrayList<>(List.of(first, second));
            for (Slot s : v.slots()) if (s.needs() > 0) more.add(Tidepool.tr("recruits.locked", s.needs(), v.name()));
            if (v.slots().stream().anyMatch(s -> s.needs() == 0 && s.troop().isEmpty())) more.add(Tidepool.tr("recruits.dawn.more", v.name()));
        }
        double y = textY(), to = narrow() ? w - EDGE : room[0], under = narrow() ? w - EDGE : room[1];
        line(f, first, EDGE, y, to - EDGE, WHITE);
        line(f, stop.isEmpty() ? second : stop, EDGE, y + 13, under - EDGE, stop.isEmpty() ? SOFT : BAD);
        if (mx >= EDGE && mx < Math.min(to, EDGE + Math.max(font.width(first), font.width(second))) && my >= y - 1 && my < y + 23) tip = more.stream().filter(s -> !s.isEmpty()).toList();
    }

    private static String becomes(Troop t) { return Tidepool.tr("recruits.becomes", String.join(", ", t.next().stream().map(n -> Tidepool.tr("troop." + n.id())).toList())); }

    // ---- for pictures ------------------------------------------------------------------------------------------------

    /** Opens it with this in it, and so many of the first who can be hired beside the player. */
    static void forShots(RecruitsPayload msg, int picks) {
        view = msg;
        RecruitsScreen s = new RecruitsScreen();
        seen().stream().filter(p -> p.slot() == 0).limit(picks).forEach(s.cart::add);
        Minecraft.getInstance().setScreen(s);
    }
}
