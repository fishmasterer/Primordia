package dev.primordia.neoforge.client;

import dev.primordia.core.civ.vehicle.DesignEntry;
import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.Mount;
import dev.primordia.core.civ.vehicle.PartSection;
import dev.primordia.core.civ.vehicle.VehicleBook;
import dev.primordia.core.civ.vehicle.VehicleCheck;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart.Domain;
import dev.primordia.core.civ.vehicle.VehiclePartSpec;
import dev.primordia.core.civ.vehicle.VehiclePartSpec.Group;
import dev.primordia.core.civ.vehicle.VehicleParts;
import dev.primordia.core.civ.vehicle.VehiclePay;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.vehicle.VehicleStarter;
import dev.primordia.core.civ.vehicle.VehicleTuning;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipFixes;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.vehicle.WorkshopPayloads;
import dev.primordia.neoforge.client.ShipModuleList.Entry;
import dev.primordia.neoforge.client.ShipModuleList.Own;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The Vehicle Workshop's screen: the Shipyard's editor, for vehicles. The parts are the vehicle parts, in lists by what they
 * are for; the check, the numbers and the cost are a vehicle's; and it starts from a starter, a design in the town's
 * garage or their town's shelf, or one of the vehicles the town has, which is then refitted and not built anew. What it builds goes to the
 * server as the Workshop's messages always have, and the server checks it all again.
 */
public class VehicleEditorScreen extends ShipEditorScreen {
    /** One of the lists of parts, or with no group the list of whole vehicles to start from. */
    private static final class Part implements Shelf {
        final Group group;
        private Entry picture;
        private int of = -1;

        Part(Group group) {
            this.group = group;
        }

        @Override
        public String title() {
            return group == null ? Tidepool.tr("vehicle.editor.starters") : group.title;
        }

        /** Its first part, or a cart. */
        @Override
        public Entry picture() {
            if (of != VehicleParts.version()) {
                of = VehicleParts.version();
                picture = group == null ? Entry.of(new Own(Own.Kind.PLAN, VehicleStarter.CART_STARTER.layout(VehicleLooks.DEFAULT), -2, ""))
                        : VehicleParts.ids().stream().filter(id -> group(id) == group).findFirst().map(Entry::of).orElse(null);
            }
            return picture;
        }
    }

    private static final Part STARTERS = new Part(null);
    private static final List<Part> SHELVES = Tab.ALL.stream().flatMap(t -> t.lists.stream()).toList();

    /** What the lists are sorted under, by what the player is after. */
    private record Tab(String key, List<Part> lists) {
        static final List<Tab> ALL = List.of(new Tab("start", List.of(STARTERS)), of("frame", Group.BODY, Group.SEATS, Group.ARMOUR), of("move", Group.WHEELS, Group.BOAT, Group.AIR, Group.ENGINES),
                of("job", Group.FIGHT, Group.TRADE, Group.SWAY, Group.HARVEST), of("looks", Group.LOOKS, Group.LIGHTS));

        private static Tab of(String key, Group... groups) {
            return new Tab(key, java.util.Arrays.stream(groups).map(Part::new).toList());
        }
    }

    private WorkshopPayloads.Open open;
    /** The designs in each list by where they stand in it, or none for one that can't be read here. */
    private final Map<UUID, Optional<VehicleDesign>> read = new HashMap<>();
    /** The saved design on the screen, or null. */
    private WorkshopPayloads.Card card;
    /** The lost vehicle that this would be again, or null. */
    private WorkshopPayloads.Lost lost;
    /** The town's vehicle that is being changed and how it is now, or null for a new one. */
    private WorkshopPayloads.Mine mine;
    private VehicleDesign was;
    /** Sell was pressed once. */
    private boolean selling;
    /** Delete was pressed once. */
    private boolean deleting;
    /** What was asked before a design is saved: another has its name, or there is no room and one has to go. */
    private enum Asked { NOTHING, NAME, ROOM }
    private Asked asked = Asked.NOTHING;
    /** Whether that was for the town's shelf, which one has the name, and which one was picked to go. */
    private boolean sharing;
    private WorkshopPayloads.Card taken, going;
    /** The starter on the screen while nothing was changed on it, so that another may take its place. */
    private ShipLayout untouched;
    private ShipLayout statsOf, costOf;
    private FrameStats stats;
    private Map<String, Integer> cost = Map.of();
    private int ticks;
    /** The vehicle that was asked for once to be towed home. */
    private UUID calling;

    /** What the player drives a trial of, so that the Workshop opens with it again. */
    private record Tried(BlockPos pos, UUID on, ShipLayout design) {}
    private static Tried tried;

    public VehicleEditorScreen(WorkshopPayloads.Open msg) {
        super(Tidepool.tr("vehicle.editor.title"), msg.pos(), ShipLayout.empty(""), first(msg), STARTERS);
        hear(msg);
        if (open.garage().isEmpty() && open.shelf().isEmpty()) untouched = design;
        open.pad().on().flatMap(on -> open.mine().stream().filter(m -> m.id().equals(on) && m.can() == WorkshopPayloads.Can.CHANGE).findFirst()).ifPresent(this::change);
        if (tried != null && tried.pos().equals(msg.pos()) && Objects.equals(tried.on(), mine == null ? null : mine.id())) {
            design = tried.design();
            nameValue = design.name();
            untouched = null;
            costOf = null;
        }
        tried = null;
    }

    /** What the screen opens with: the last design saved, or a cart in the player's colours. */
    private static ShipLayout first(WorkshopPayloads.Open msg) {
        return VehicleDesign.decode(msg.design()).map(VehicleDesign::layout).orElseGet(() -> VehicleStarter.CART_STARTER.layout(looks()));
    }

    /** The player's own colours. */
    private static VehicleLooks looks() {
        var p = Minecraft.getInstance().player;
        return p == null ? VehicleLooks.DEFAULT : Vehicles.speciesLooks(p);
    }

    public BlockPos pos() {
        return open.pos();
    }

    private void hear(WorkshopPayloads.Open msg) {
        open = msg;
        costOf = null;
        read.clear();
        for (WorkshopPayloads.Card c : msg.garage()) read.put(c.id(), VehicleDesign.decode(c.code()));
        for (WorkshopPayloads.Card c : msg.shelf()) read.put(c.id(), VehicleDesign.decode(c.code()));
        for (WorkshopPayloads.Lost l : msg.lost()) read.put(l.id(), VehicleDesign.decode(l.code()));
        // What was picked, as it is now.
        card = card == null ? null : java.util.stream.Stream.concat(msg.garage().stream(), msg.shelf().stream()).filter(c -> c.id().equals(card.id())).findFirst().orElse(null);
        lost = lost == null ? null : msg.lost().stream().filter(l -> l.id().equals(lost.id())).findFirst().orElse(null);
        settled();
    }

    /** The Workshop has news: the design on the screen stays. */
    void refresh(WorkshopPayloads.Open msg) {
        hear(msg);
        if (mine != null && !open.mine().contains(mine)) {
            anew();
            say(Tidepool.tr("vehicle.editor.gone"));
        }
        if (!msg.says().isEmpty()) say(msg.says());
        rebuildWidgets();
    }

    // ---- the look ---------------------------------------------------------------------------------------------

    @Override
    Theme kit() {
        return Theme.WORKSHOP;
    }

    @Override
    void backdrop(GuiGraphics g) {
        VehicleWorkshopLook.wall(g, width, height, CARD_W + 16, listOpen() ? rightX : width, looks());
    }

    @Override
    void floor(List<ShipPreview.Plate> out) {
        if (pitch() < 0) super.floor(out); // boards would hide it from below
        else VehicleWorkshopLook.floor(out, space(), design);
    }

    @Override
    void glass(GuiGraphics g, int x, int y, int w, int h) {
        T.panel(g, x, y, w, h);
    }

    @Override
    void strip(GuiGraphics g, int x, int y, int w, int h) {
        VehicleWorkshopLook.sprite(g, "bar", x, y, w, h);
    }

    @Override
    void listTitle(GuiGraphics g, String title, int x, int y, int w) {
        VehicleWorkshopLook.sprite(g, "ribbon", x - 5, y - 3, font.width(Tidepool.title(title)) + 17, 13);
        g.drawString(font, Tidepool.title(title), x, y, T.plate(), false);
    }

    @Override
    void backing(GuiGraphics g, int x, int y, int w) {
        g.fill(x - 3, y - 2, x + w + 3, y + 9, hintBack());
    }

    @Override
    int hintBack() {
        return 0xC0241509;
    }

    @Override
    int spaceDots() {
        return 0x70F3E2C2;
    }

    // ---- words ------------------------------------------------------------------------------------------------

    /** The Shipyard's words, but for those a vehicle has of its own. */
    @Override
    String word(String key, Object... args) {
        String own = key.replaceFirst("^voyage\\.", "vehicle.") + (!key.startsWith("voyage.editor.refit") ? "" : mine != null ? ".mine" : lost != null ? ".lost" : "");
        return Tidepool.tr(I18n.exists("primordia.ui." + own) ? own : key, args);
    }

    // ---- what is being built ----------------------------------------------------------------------------------

    /** Works on a new vehicle, and not on one the town has. */
    private void anew() {
        settled();
        card = null;
        lost = null;
        mine = null;
        was = null;
        from = ShipLayout.empty("");
        costOf = checked = null;
    }

    /** Works on one of the town's vehicles, from how it is now. */
    private void change(WorkshopPayloads.Mine m) {
        VehicleDesign d = VehicleDesign.decode(m.design()).orElse(null);
        if (d == null) return;
        settled();
        card = null;
        lost = null;
        mine = m;
        was = d;
        from = design = d.layout();
        nameValue = d.name();
        untouched = null;
        undo.clear();
        costOf = checked = null;
    }

    @Override
    void take(Own own) {
        if (asked == Asked.ROOM && own.kind() != Own.Kind.GARAGE && own.kind() != Own.Kind.TOWN) {
            sayFull();
            return;
        }
        switch (own.kind()) {
            case OUT -> {
                WorkshopPayloads.Mine m = open.mine().get(own.row());
                if (m.can() == WorkshopPayloads.Can.AWAY) call(m);
                else change(m);
            }
            case GARAGE, TOWN -> {
                WorkshopPayloads.Card c = card(own);
                if (asked == Asked.ROOM) letGo(c, own.kind() == Own.Kind.TOWN);
                else {
                    whole(own.ship(), false);
                    card = c;
                }
            }
            case LOST -> {
                anew();
                whole(own.ship(), false);
                lost = open.lost().get(own.row());
            }
            default -> whole(own.ship(), true);
        }
    }

    /** One that isn't on the pad is called home on the second press. */
    private void call(WorkshopPayloads.Mine m) {
        if (!m.id().equals(calling)) {
            settled();
            calling = m.id();
            say(Tidepool.tr("vehicle.editor.tow_sure", m.name()));
            return;
        }
        PacketDistributor.sendToServer(new WorkshopPayloads.Action(open.pos(), WorkshopPayloads.Action.TOW, "", Optional.of(m.id())));
        settled();
    }

    /** Off to drive it for a minute: the Workshop opens with it again. */
    private void tryIt() {
        Tidepool.click();
        tried = new Tried(open.pos(), mine == null ? null : mine.id(), current());
        send(WorkshopPayloads.Action.TRY, null);
        onClose();
    }

    /** Nothing is asked any more, and nothing was pressed once. */
    private void settled() {
        calling = null;
        selling = deleting = false;
        asked = Asked.NOTHING;
        taken = going = null;
    }

    /** Puts a whole vehicle in place of what is there. */
    private void whole(ShipLayout l, boolean starter) {
        settled();
        card = null;
        lost = null;
        nameValue = l.name();
        change(l);
        untouched = starter ? design : null;
    }

    @Override
    ShipLayout.Space space() {
        return ShipLayout.Space.VEHICLE;
    }

    private FrameStats stats() {
        if (statsOf != design) {
            stats = FrameStats.of(design);
            statsOf = design;
        }
        return stats;
    }

    private VehicleDesign made() {
        return VehicleDesign.framed(current());
    }

    @Override
    String code() {
        return made().encode();
    }

    @Override
    Optional<ShipLayout> read(String code) {
        return VehicleDesign.decode(code).map(VehicleDesign::layout);
    }

    @Override
    ShipCost.Change cost() {
        if (costOf != design) {
            cost = mine != null ? VehicleRules.refitCost(was, made()) : FleetRules.cost(made(), open.fleet().purposes());
            costOf = design;
        }
        return new ShipCost.Change(cost, Map.of(), Map.of());
    }

    @Override
    List<Line> check() {
        ShipLayout l = design;
        List<Line> out = new ArrayList<>();
        if (mine != null && FrameStats.domain(l) != FrameStats.domain(from)) out.add(new Line(VehicleRules.refitProblems(was, made(), air()).get(0), true, null, null, null, false, "", Optional::empty));
        for (VehicleCheck.Issue i : VehicleCheck.of(l, air())) {
            Optional<ShipFixes.Fix> fix = VehicleCheck.fix(i, l);
            out.add(new Line(i.text(), i.error(), i.where(), null, null, false, i.error() ? fix.map(ShipFixes.Fix::says).orElse("") : "", () -> fix));
        }
        return out;
    }

    @Override
    List<String> fine() {
        FrameStats s = stats();
        List<String> out = new ArrayList<>();
        out.add(Tidepool.tr("vehicle.editor.fine." + s.purpose().name().toLowerCase(Locale.ROOT)));
        if (s.cargo() > 0) out.add(Tidepool.tr("vehicle.editor.fine.hold", VehicleRules.holdSlots(s.cargo())));
        if (s.steps()) out.add(Tidepool.tr("vehicle.editor.fine.steps"));
        if (FrameStats.armour(design, Mount.FRONT) < 1) out.add(Tidepool.tr("vehicle.editor.fine.front"));
        if (FrameStats.armour(design, Mount.SIDES) < 1) out.add(Tidepool.tr("vehicle.editor.fine.sides"));
        out.add(Tidepool.tr("vehicle.editor.fine.upkeep", dev.primordia.core.civ.CivTuning.money(VehicleRules.UPKEEP_MONEY)));
        if (mine == null && open.fleet().purposes().contains(s.purpose()))
            out.add(Tidepool.tr("vehicle.editor.fine.cheaper", (int) Math.round(dev.primordia.core.civ.vehicle.FleetTuning.now().cheaper() * 100)));
        if (open.fleet().most(harvests()) >= 0)
            out.add(Tidepool.tr(harvests() ? "vehicle.editor.fine.harvesters" : "vehicle.editor.fine.vehicles", open.fleet().have(harvests()), open.fleet().most(harvests())));
        return out;
    }

    private boolean paid() {
        var p = Minecraft.getInstance().player;
        if (p == null) return false;
        if (p.getAbilities().instabuild) return true;
        Map<String, Integer> pockets = new HashMap<>();
        for (String key : cost().pay().keySet()) pockets.put(key, Vehicles.count(p, key));
        return VehiclePay.plan(cost().pay(), pockets, open.pad().chests(), open.pad().stock()).paid();
    }

    /** Pockets, the chests that touch the pad and the town's stockpile together. */
    @Override
    int have(net.minecraft.world.entity.player.Player p, String item) {
        return VehiclePay.have(item, Map.of(item, Vehicles.count(p, item)), open.pad().chests(), open.pad().stock());
    }

    /** What stops the Workshop from starting, with the design as it should be; or "". */
    private String waits() {
        if (mine == null && !open.building().isEmpty()) return Tidepool.tr("vehicle.editor.building", open.building(), Math.max(1, (open.ticksLeft() - ticks + 19) / 20));
        if (!open.status().isEmpty()) return open.status();
        if (mine == null && !open.pad().blocked().isEmpty()) return open.pad().blocked();
        if (mine == null && !open.fleet().room(harvests()))
            return dev.primordia.neoforge.util.Notify.text(harvests() ? "civ.vehicles.limit_harvesters" : "civ.vehicles.limit", open.fleet().have(harvests()), open.fleet().most(harvests())).getString();
        return paid() ? "" : Tidepool.tr("vehicle.editor.short");
    }

    private boolean harvests() {
        return stats().purpose() == FrameStats.Purpose.HARVESTER;
    }

    private boolean sound() {
        return issues().stream().noneMatch(Line::error);
    }

    @Override
    boolean canRefit() {
        return sound() && waits().isEmpty() && !(mine != null && made().layout().equals(from));
    }

    @Override
    void refit() {
        if (mine != null) send(WorkshopPayloads.Action.REFIT, mine.id());
        else send(WorkshopPayloads.Action.BUILD, lost == null ? null : lost.id());
        onClose();
    }

    private void send(int action, UUID which) {
        PacketDistributor.sendToServer(new WorkshopPayloads.Action(open.pos(), action, code(), Optional.ofNullable(which)));
    }

    /** Saves the design to the player's garage or shares it with the town. Asks first where that needs an answer. */
    private void save(boolean share) {
        Tidepool.click();
        settled();
        sharing = share;
        VehicleDesign d = made();
        List<WorkshopPayloads.Card> into = share ? open.shelf() : open.garage();
        List<DesignEntry> all = into.stream().map(WorkshopPayloads.Card::entry).toList();
        int most = share ? VehicleRules.SHELF_SIZE : VehicleRules.GARAGE_SIZE;
        var clash = VehicleBook.clash(all, d.name(), d.encode());
        if (clash.isPresent()) {
            asked = Asked.NAME;
            taken = into.get(all.indexOf(clash.get()));
            say(Tidepool.tr(share ? "vehicle.editor.name_taken.town" : "vehicle.editor.name_taken", taken.name()));
        } else if (all.size() >= most && VehicleBook.has(all, d.name(), d.encode()).isEmpty()) room();
        else send(share ? WorkshopPayloads.Action.SHARE : WorkshopPayloads.Action.SAVE, null);
        rebuildWidgets();
    }

    /** Asks which saved design to let go, to be picked in the list. */
    private void room() {
        asked = Asked.ROOM;
        open(STARTERS);
        sayFull();
    }

    private void sayFull() {
        say(Tidepool.tr(sharing ? "vehicle.editor.full.town" : "vehicle.editor.full", sharing ? VehicleRules.SHELF_SIZE : VehicleRules.GARAGE_SIZE));
    }

    /** One was picked to go: it goes on the second press. */
    private void letGo(WorkshopPayloads.Card c, boolean onShelf) {
        if (onShelf != sharing || !c.mine()) sayFull();
        else if (!c.equals(going)) {
            going = c;
            say(Tidepool.tr("vehicle.editor.let_go_sure", c.name()));
        } else {
            send(WorkshopPayloads.Action.SWAP, c.id());
            settled();
        }
    }

    /** What is carried changes while the screen is open, and so does what the Workshop has left to do. */
    @Override
    public void tick() {
        super.tick();
        if (++ticks % 10 == 0 && refitButton != null) refitButton.active = canRefit();
    }

    // ---- the lists --------------------------------------------------------------------------------------------

    private static Group group(String id) {
        return VehicleParts.get(id).map(p -> PartSection.list(p.does())).orElse(Group.LOOKS);
    }

    @Override
    List<? extends Shelf> shelves() {
        return SHELVES;
    }

    @Override
    Shelf shelf(String name) {
        return name.equals("STARTERS") ? STARTERS : of(Group.valueOf(name));
    }

    @Override
    Shelf shelfOf(String module) {
        return of(group(module));
    }

    private static Shelf of(Group g) {
        return SHELVES.stream().filter(p -> p.group == g).findFirst().orElseThrow();
    }

    @Override
    boolean asking() {
        return group == STARTERS;
    }

    // The panel: the search box, a tab for each thing the player may be after, the lists under it, and a note at the foot.

    @Override
    int panelWide() {
        return Math.max(160, Math.min(210, width * 36 / 100));
    }

    @Override
    boolean searchFirst() {
        return true;
    }

    @Override
    int shelfButtons(int x, int w) {
        searchRow(x, 6, w);
        int each = w / Tab.ALL.size();
        for (int i = 0; i < Tab.ALL.size(); i++) {
            Tab t = Tab.ALL.get(i);
            boolean on = t.lists().contains(group);
            var b = tb(I18n.get("primordia.ui.vehicle.tab." + t.key()), btn -> open(t.lists().get(0))).bounds(x + i * each, on ? 23 : 25, each - 1, on ? 17 : 15)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(net.minecraft.network.chat.Component.literal(I18n.get("primordia.ui.vehicle.tab." + t.key() + ".tip"))));
            if (on) b.primary();
            addRenderableWidget(b.build());
        }
        List<Part> lists = Tab.ALL.stream().filter(t -> t.lists().contains(group)).findFirst().orElseThrow().lists();
        if (lists.size() == 1) return 44;
        each = w / lists.size();
        for (int i = 0; i < lists.size(); i++) {
            Part p = lists.get(i);
            var b = tb(chip(p), btn -> open(p)).bounds(x + i * each, 43, each - 1, 14).theme(Theme.WORKSHOP_CHIP);
            if (p == group) b.primary();
            addRenderableWidget(b.build());
        }
        return 60;
    }

    /** A list's name on its button, in a word. */
    private static String chip(Part p) {
        return I18n.get("primordia.ui.vehicle.list." + p.group.name().toLowerCase(Locale.ROOT));
    }

    @Override
    void listHead(GuiGraphics g) {
        g.fill(rightX + 6, 40, width - 6, 42, 0xFFE9C46A);
    }

    @Override
    String[] section(Entry e) {
        VehiclePartSpec s = spec(e);
        if (s == null && e.own() != null) {
            String of = "primordia.ui.vehicle.whole." + switch (e.own().kind()) {
                case OUT -> "mine";
                case LOST -> "lost";
                case GARAGE -> "garage";
                case TOWN -> "town";
                default -> "starter";
            };
            return new String[]{I18n.get(of), I18n.get(of + ".hint")};
        }
        if (s == null) return null;
        String key = "primordia.ui.vehicle.section." + PartSection.of(e.module(), s).key();
        return new String[]{I18n.get(key), I18n.get(key + ".hint")};
    }

    @Override
    int noteHigh() {
        return group == STARTERS ? 0 : 58;
    }

    /** What the part under the mouse does, weighs and costs, or what the list is for. */
    @Override
    void renderNote(GuiGraphics g, Entry e, int x, int y, int w) {
        T.card(g, x, y, w, 55);
        VehiclePartSpec s = e == null ? null : spec(e);
        String title, aside, text, foot;
        if (s != null) {
            title = e.title();
            aside = Tidepool.tr("vehicle.note.weight", e.variant().mass());
            text = e.variant().description();
            String u = unlock(e);
            foot = u.isEmpty() ? costLine(e.variant().cost()).strip() : u;
        } else if (searched.isBlank() && group instanceof Part p && p.group != null) {
            title = chip(p);
            aside = aside();
            text = I18n.get("primordia.ui.vehicle.list." + p.group.name().toLowerCase(Locale.ROOT) + ".about");
            foot = "";
        } else {
            title = Tidepool.tr("voyage.editor.found");
            aside = aside();
            text = Tidepool.tr("vehicle.note.point");
            foot = "";
        }
        g.drawString(font, Tidepool.fit(font, title, w - 16 - font.width(aside)), x + 5, y + 4, T.cardHead(), false);
        g.drawString(font, aside, x + w - 5 - font.width(aside), y + 4, T.cardMuted(), false);
        int row = y + 14, room = foot.isEmpty() ? 4 : 3;
        var all = font.split(net.minecraft.network.chat.Component.literal(text), w - 10);
        for (var line : all.subList(0, Math.min(room, all.size()))) {
            g.drawString(font, line, x + 5, row, T.cardText(), false);
            row += 10;
        }
        if (!foot.isEmpty()) g.drawString(font, Tidepool.fit(font, foot, w - 10), x + 5, y + 44, T.cardMuted(), false);
    }

    /** A row's numbers, each with its name, as many as there is room for. */
    @Override
    void rowLine(GuiGraphics g, Entry e, int x, int y, int w) {
        VehiclePartSpec s = spec(e);
        if (s == null || !unlock(e).isEmpty()) {
            super.rowLine(g, e, x, y, w);
            return;
        }
        int right = x + w;
        boolean any = false;
        for (String[] f : facts(s)) {
            int name = font.width(f[0]) + 3;
            if (x + name + font.width(f[1]) > right) break;
            g.drawString(font, f[0], x, y, T.cardMuted(), false);
            g.drawString(font, f[1], x + name, y, T.cardGood(), false);
            x += name + font.width(f[1]) + 6;
            any = true;
        }
        if (!any) g.drawString(font, Tidepool.fit(font, Tidepool.tr("vehicle.note.looks"), right - x), x, y, T.cardMuted(), false);
    }

    /** A part's numbers, the one it is picked for first. */
    private static List<String[]> facts(VehiclePartSpec s) {
        List<String[]> out = new ArrayList<>();
        fact(out, "seats", s.seats(), "");
        fact(out, "cargo", s.cargo(), "+");
        fact(out, "armour", s.armour(), "");
        fact(out, "carry", s.carry(), "");
        fact(out, "float", s.floats(), "");
        fact(out, "lift", s.wing() + s.bag(), "");
        fact(out, "pull", s.pull(), "");
        fact(out, "top", s.top(), "");
        fact(out, "sail", s.sail(), "+");
        fact(out, "turn", s.turn(), "+");
        if (s.group().purpose() && s.cargo() == 0) fact(out, "power", s.power(), "");
        fact(out, "hull", s.hull(), "+");
        return out;
    }

    private static void fact(List<String[]> out, String key, int n, String sign) {
        if (n > 0) out.add(new String[]{I18n.get("primordia.ui.vehicle.fact." + key), sign + n + (key.equals("armour") ? "%" : "")});
    }

    /** "What is it for?": with nothing built yet a starter for it, and else the list that helps. */
    @Override
    List<Ask> asks() {
        List<Ask> out = new ArrayList<>(List.of(ask("haul", VehicleStarter.CART_STARTER, Group.TRADE), ask("fight", VehicleStarter.RAM_WAGON, Group.FIGHT), ask("sway", VehicleStarter.BANNER_CART, Group.SWAY),
                ask("harvest", VehicleStarter.TAP_WAGON, Group.HARVEST), ask("crew", VehicleStarter.CREW_WAGON, Group.SEATS), ask("sail", VehicleStarter.SKIFF_STARTER, Group.BOAT)));
        if (air()) out.add(ask("fly", VehicleStarter.BALLOON, Group.AIR));
        return out;
    }

    private Ask ask(String id, VehicleStarter starter, Group helps) {
        return new Ask(Tidepool.tr("vehicle.goal." + id), Tidepool.tr("vehicle.goal." + id + ".tip"), false, () -> {
            if (mine == null && (design.modules().isEmpty() || design == untouched)) whole(starter.layout(looks()), true);
            open(of(helps));
        });
    }

    @Override
    List<Entry> entries() {
        List<Entry> out = new ArrayList<>();
        String want = searched.strip().toLowerCase(Locale.ROOT);
        if (group == STARTERS && want.isEmpty()) {
            for (int i = 0; i < open.mine().size(); i++) {
                WorkshopPayloads.Mine m = open.mine().get(i);
                ShipLayout l = VehicleDesign.decode(m.design()).map(VehicleDesign::layout).orElseGet(() -> ShipLayout.empty(m.name()));
                out.add(Entry.of(new Own(Own.Kind.OUT, l, i, Tidepool.tr(m.equals(mine) ? "vehicle.editor.mine.now" : m.can() == WorkshopPayloads.Can.AWAY ? "vehicle.editor.mine.away" : "vehicle.editor.mine.change"))));
            }
            for (int i = 0; i < open.lost().size(); i++) {
                WorkshopPayloads.Lost l = open.lost().get(i);
                out.add(Entry.of(new Own(Own.Kind.LOST, shape(l.id(), l.name()), i, Tidepool.tr("vehicle.editor.lost", l.day()))));
            }
            cards(out, Own.Kind.GARAGE, open.garage());
            cards(out, Own.Kind.TOWN, open.shelf());
            int row = 0;
            VehicleLooks looks = looks();
            for (VehicleStarter s : VehicleStarter.values()) if (!s.flies() || air()) out.add(Entry.of(new Own(Own.Kind.PLAN, s.layout(looks), row++, s.about)));
            out.add(new Entry(null, null, null));
            return out;
        }
        for (String id : VehicleParts.ids()) {
            if (open.air() == WorkshopPayloads.Open.AIR_OFF && airOnly(VehicleParts.get(id).map(VehicleParts.Part::does).orElse(null))) continue;
            Entry e = Entry.of(id);
            if (want.isEmpty() ? of(group(id)) == group : e.title().toLowerCase(Locale.ROOT).contains(want)) out.add(e);
        }
        if (onlyMine) out.removeIf(e -> !unlock(e).isEmpty());
        out.sort(Comparator.comparing((Entry e) -> !unlock(e).isEmpty()).thenComparing(e -> PartSection.of(e.module(), spec(e))));
        return out;
    }

    private void cards(List<Entry> out, Own.Kind kind, List<WorkshopPayloads.Card> all) {
        for (int i = 0; i < all.size(); i++) out.add(Entry.of(new Own(kind, shape(all.get(i).id(), all.get(i).name()), i, about(all.get(i), kind == Own.Kind.TOWN))));
    }

    /** A saved design's parts, or none where it can't be read. */
    private ShipLayout shape(UUID id, String name) {
        return read.getOrDefault(id, Optional.empty()).map(VehicleDesign::layout).orElseGet(() -> ShipLayout.empty(name));
    }

    /** A saved design's line in the list: what stands in its way first, then how many there are, then who made it. */
    private String about(WorkshopPayloads.Card c, boolean onShelf) {
        String lacks = lacks(c.id());
        if (!lacks.isEmpty()) return lacks;
        if (c.locked()) return Tidepool.tr("vehicle.editor.card.locked");
        if (c.built() > 0) return Tidepool.tr("vehicle.editor.card.built", c.built());
        return !onShelf ? Tidepool.tr("vehicle.editor.card.garage") : c.author().isEmpty() ? Tidepool.tr("vehicle.editor.card.town") : Tidepool.tr("vehicle.editor.card.by", c.author());
    }

    /** What a saved design needs that this world or this town hasn't got, or "". */
    private String lacks(UUID id) {
        VehicleDesign d = read.getOrDefault(id, Optional.empty()).orElse(null);
        if (d == null) return Tidepool.tr("vehicle.editor.card.unread");
        long gone = d.layout().modules().stream().filter(p -> VehicleParts.get(p.id()).isEmpty()).map(ShipLayout.Placed::id).distinct().count();
        if (gone > 0) return Tidepool.tr("vehicle.editor.card.parts_gone", gone);
        return !air() && FrameStats.domain(d.layout()) == Domain.AIR ? Tidepool.tr("vehicle.editor.air_locked", VehicleTuning.AIR_CITIES) : "";
    }

    private static VehiclePartSpec spec(Entry e) {
        return e.module() == null ? null : VehicleParts.get(e.module()).map(VehicleParts.Part::does).orElse(null);
    }

    /** Whether the town builds what flies. */
    private boolean air() {
        return open.air() == WorkshopPayloads.Open.AIR_OPEN;
    }

    private static boolean airOnly(VehiclePartSpec s) {
        return s != null && s.on().equals(Set.of(Domain.AIR));
    }

    private WorkshopPayloads.Card card(Own own) {
        return (own.kind() == Own.Kind.TOWN ? open.shelf() : open.garage()).get(own.row());
    }

    /** What flies waits for the town to hold enough cities. */
    @Override
    String unlock(Entry e) {
        if (e.own() != null) {
            if (e.own().kind() == Own.Kind.LOST) return read.get(open.lost().get(e.own().row()).id()).isEmpty() ? Tidepool.tr("vehicle.editor.card.unread") : "";
            // One that can't be read is there only to be let go.
            if (e.own().kind() == Own.Kind.GARAGE || e.own().kind() == Own.Kind.TOWN)
                return asked == Asked.ROOM || read.get(card(e.own()).id()).isPresent() ? "" : Tidepool.tr("vehicle.editor.card.unread");
            WorkshopPayloads.Can can = e.own().kind() == Own.Kind.OUT ? open.mine().get(e.own().row()).can() : WorkshopPayloads.Can.CHANGE;
            return can == WorkshopPayloads.Can.CHANGE || can == WorkshopPayloads.Can.AWAY ? "" : Tidepool.tr("vehicle.editor.mine." + can.name().toLowerCase(Locale.ROOT));
        }
        VehiclePartSpec s = spec(e);
        return !air() && airOnly(s) ? Tidepool.tr("vehicle.editor.air_locked", VehicleTuning.AIR_CITIES) : "";
    }

    @Override
    String howFound(String unlock) {
        return unlock;
    }

    @Override
    String badge(Entry e) {
        return "";
    }

    @Override
    boolean yardPanel() {
        return false;
    }

    @Override
    String tipFor(Entry e) {
        if (e.own() != null) switch (e.own().kind()) {
            case OUT -> {
                WorkshopPayloads.Can can = open.mine().get(e.own().row()).can();
                return can == WorkshopPayloads.Can.CHANGE ? Tidepool.tr("vehicle.editor.mine.tip") : Notify.text("civ.vehicles.cant_change." + can.name().toLowerCase(Locale.ROOT)).getString();
            }
            case LOST -> {
                return open.lost().get(e.own().row()).about() + "\n" + (unlock(e).isEmpty() ? Tidepool.tr("vehicle.editor.lost.tip") : Tidepool.tr("vehicle.editor.card.unread.tip"));
            }
            case GARAGE, TOWN -> {
                if (!unlock(e).isEmpty()) return Tidepool.tr("vehicle.editor.card.unread.tip");
                return Tidepool.tr(asked == Asked.ROOM ? "vehicle.editor.let_go.tip" : "vehicle.editor.card.tip");
            }
            default -> {
                return Tidepool.tr("vehicle.editor.starter.tip");
            }
        }
        if (e.module() == null) return Tidepool.tr("vehicle.editor.empty_ship.tip");
        return super.tipFor(e);
    }

    /** What a part gives, the main thing first. */
    @Override
    List<String> gives(Entry e) {
        List<String> out = new ArrayList<>();
        VehiclePartSpec s = spec(e);
        if (s == null) return out;
        give(out, "voice", s.voice());
        if (s.top() > 0) out.add(Tidepool.tr("vehicle.editor.gives.top", s.top()));
        give(out, "carry", s.carry());
        give(out, "float", s.floats());
        give(out, "lift", s.wing() + s.bag());
        give(out, "pull", s.pull());
        give(out, "seats", s.seats());
        give(out, "cargo", s.cargo());
        if (s.armour() > 0) out.add(Tidepool.tr("vehicle.editor.gives.armour", s.armour()));
        give(out, "sail", s.sail());
        give(out, "turn", s.turn());
        give(out, "power", s.power());
        give(out, "hull", s.hull());
        return out;
    }

    private static void give(List<String> out, String key, int by) {
        if (by > 0) out.add("+" + by + " " + Tidepool.tr("vehicle.editor.gives." + key));
    }

    @Override
    List<String> asksFor(Entry e) {
        List<String> out = super.asksFor(e);
        VehiclePartSpec s = spec(e);
        if (s == null) return out;
        if (s.driven()) out.add(Tidepool.tr("vehicle.editor.asks.engine"));
        if (s.onBed()) out.add(Tidepool.tr("vehicle.editor.asks.bed"));
        if (s.row()) out.add(Tidepool.tr("vehicle.editor.asks.row"));
        if (s.on().size() == 1) out.add(Tidepool.tr("vehicle.editor.asks." + s.on().iterator().next().name().toLowerCase(Locale.ROOT)));
        if (e.variant().limit() > 0) out.add(Tidepool.tr("vehicle.editor.asks.limit", e.variant().limit()));
        return out;
    }

    @Override
    String aside() {
        return Tidepool.tr("vehicle.editor.parts", design.modules().size(), VehicleTuning.MOST_PARTS);
    }

    // ---- the numbers ------------------------------------------------------------------------------------------

    @Override
    List<Number> numbers(ShipLayout before, ShipLayout after) {
        // A new vehicle has none before it to be better or worse than: only what is in the hand changes its numbers.
        if (before.modules().isEmpty()) before = design;
        FrameStats a = FrameStats.of(before), b = FrameStats.of(after);
        double pull = Math.max(b.pull(), 1);
        int heldA = held(a), heldB = held(b);
        List<Number> out = new ArrayList<>();
        out.add(number("weight", a.weight(), b.weight(), a.weight() / pull, b.weight() / pull, -1, false, b.weight(), b.pull()));
        out.add(number(b.domain() == Domain.AIR ? "airspeed" : "speed", Math.max(a.speed(), a.airSpeed()), Math.max(b.speed(), b.airSpeed()), a.speedBar(), b.speedBar(), 1, false, says(b.on(VehicleRules.Ground.ROAD)), says(b.on(VehicleRules.Ground.ROUGH)), says(b.on(VehicleRules.Ground.RIVER)), says(b.on(VehicleRules.Ground.OPEN_SEA)), says(b.airSpeed())));
        out.add(number("holds", heldA, heldB, heldA / 120.0, heldB / 120.0, 1, heldB < b.weight(), heldB, b.weight()));
        out.add(number("hull", a.hull(), b.hull(), a.healthBar(), b.healthBar(), 1, false));
        out.add(number("cargo", a.cargo(), b.cargo(), a.cargo() / (double) VehicleRules.MAX_HOLD, b.cargo() / (double) VehicleRules.MAX_HOLD, 1, false, VehicleRules.holdSlots(b.cargo())));
        out.add(number("seats", before.modules().isEmpty() ? 0 : a.seats(), after.modules().isEmpty() ? 0 : b.seats(), a.seats() / (double) VehicleTuning.MOST_SEATS, b.seats() / (double) VehicleTuning.MOST_SEATS, 1, false));
        double half = mine != null ? 0.5 : 1;
        out.add(number("seconds", before.modules().isEmpty() ? 0 : half * a.buildTicks() / 20, half * b.buildTicks() / 20, half * a.buildTicks() / VehicleTuning.AIR_BUILD_TICKS, half * b.buildTicks() / VehicleTuning.AIR_BUILD_TICKS, -1, false));
        return out;
    }

    /** The weight it keeps up, whichever way it goes. */
    private static int held(FrameStats s) {
        return s.domain() == Domain.SEA ? s.floats() : s.domain() == Domain.AIR ? s.lift() : s.carry();
    }

    private static String says(double v) {
        return VehicleCheck.speed(v);
    }

    private static Number number(String key, double was, double now, double had, double has, int more, boolean bad, Object... args) {
        return new Number(Tidepool.tr("vehicle.editor.stat." + key), says(was), says(now), now - was, more * (int) Math.signum(now - was), Math.min(1, had), Math.min(1, has), bad, () -> Tidepool.tr("vehicle.editor.stat." + key + ".tip", args));
    }

    @Override
    int underName() {
        return 44;
    }

    /** Under the name: what it is for, and the three bars. */
    @Override
    void renderPower(GuiGraphics g, int mouseX, int mouseY) {
        FrameStats s = FrameStats.of(shown());
        VehicleWorkshopLook.sprite(g, "sign", 1, 1, CARD_W + 2, 42);
        g.drawString(font, s.purpose().title, 6, 18, s.purpose() == FrameStats.Purpose.NONE ? T.muted() : Tidepool.GOOD, true);
        String[] keys = {"speed", "health", "power"};
        double[] full = {s.speedBar(), s.healthBar(), s.powerBar()};
        int[] colours = {0xFF6FC3FF, 0xFF7BD389, 0xFFFFB84A};
        int each = CARD_W / 3;
        for (int i = 0; i < 3; i++) {
            int x = 6 + i * each, w = each - 6;
            small(g, Tidepool.tr("vehicle.editor.bar." + keys[i]), x, 29, w, T.text());
            g.fill(x, 37, x + w, 40, T.trough());
            g.fill(x, 37, x + (int) Math.round(w * full[i]), 40, colours[i]);
            if (mouseX >= x && mouseX < x + each && mouseY >= 28 && mouseY < 41) pendingTip = Tidepool.tr("vehicle.editor.bar." + keys[i] + ".tip");
        }
        if (mouseX >= 6 && mouseX < CARD_W && mouseY >= 17 && mouseY < 28) pendingTip = Tidepool.tr("vehicle.editor.fine." + s.purpose().name().toLowerCase(Locale.ROOT));
    }

    /** What the Workshop waits for, or else what kind of vehicle it is. */
    @Override
    String size() {
        String waits = sound() ? waits() : "";
        if (!waits.isEmpty()) return waits;
        FrameStats s = stats();
        return Tidepool.tr("vehicle.editor.kind." + (s.heavy() ? "heavy_" : "light_") + s.domain().name().toLowerCase(Locale.ROOT)) + (mine != null ? ". " + Tidepool.tr("vehicle.editor.refitting", was.name()) : "");
    }

    // ---- the keys' line and the paint -------------------------------------------------------------------------

    /** Into the garage and onto the town's shelf, what can be done with a saved design, and to and from the vehicles the town has. */
    @Override
    void doors(List<Button> row) {
        if (asked == Asked.ROOM) settled(); // the list was closed with none picked
        if (asked == Asked.NAME) {
            if (taken.mine()) row.add(hint("", Tidepool.tr("vehicle.editor.replace"), b -> answer(WorkshopPayloads.Action.REPLACE), true, "vehicle.editor.replace.tip"));
            row.add(hint("", Tidepool.tr("vehicle.editor.keep_both"), b -> answer(sharing ? WorkshopPayloads.Action.SHARE : WorkshopPayloads.Action.SAVE), true, "vehicle.editor.keep_both.tip"));
            row.add(hint("", Tidepool.tr("vehicle.editor.dont_save"), b -> {
                Tidepool.click();
                settled();
                say("");
                rebuildWidgets();
            }, false, "vehicle.editor.dont_save.tip"));
            return;
        }
        Button drive = hint("", Tidepool.tr("vehicle.editor.try"), b -> tryIt(), false, "vehicle.editor.try.tip");
        drive.active = sound();
        row.add(drive);
        Button save = hint("", Tidepool.tr("vehicle.editor.save"), b -> save(false), false, "vehicle.editor.save.tip");
        save.active = sound();
        row.add(save);
        Button share = hint("", Tidepool.tr("vehicle.editor.share"), b -> save(true), false, "vehicle.editor.share.tip");
        share.active = sound();
        row.add(share);
        if (card != null && mine == null) {
            if (card.mine()) row.add(hint("", Tidepool.tr(deleting ? "vehicle.editor.delete_sure" : "vehicle.editor.delete"), b -> delete(), deleting, "vehicle.editor.delete.tip"));
            if (open.leads() && open.shelf().contains(card)) row.add(hint("", Tidepool.tr(card.locked() ? "vehicle.editor.unlock" : "vehicle.editor.lock"), b -> {
                Tidepool.click();
                send(WorkshopPayloads.Action.LOCK, card.id());
            }, card.locked(), "vehicle.editor.lock.tip"));
        }
        if (mine != null) row.add(hint("", Tidepool.tr("vehicle.editor.as_new"), b -> {
            anew();
            Tidepool.click();
            rebuildWidgets();
        }, false, "vehicle.editor.as_new.tip"));
        else if (card == null && !open.mine().isEmpty()) row.add(hint("", Tidepool.tr("vehicle.editor.mine"), b -> {
            Tidepool.click();
            open(STARTERS);
        }, false, "vehicle.editor.mine.open.tip"));
        if (mine != null) row.add(hint("", Tidepool.tr(selling ? "vehicle.editor.sell_sure" : "vehicle.editor.sell"), b -> sell(), selling, "vehicle.editor.sell.tip"));
    }

    /** For pictures: the first press on a vehicle that isn't on the pad. */
    void devAway() {
        open.mine().stream().filter(m -> m.can() == WorkshopPayloads.Can.AWAY).findFirst().ifPresent(this::call);
    }

    /** Development screenshots: the first design of the garage opened, and then another saved under its name; or the first lost vehicle. */
    void devGarage(boolean ask, boolean gone) {
        take(new Own(gone ? Own.Kind.LOST : Own.Kind.GARAGE, shape(gone ? open.lost().get(0).id() : open.garage().get(0).id(), ""), 0, ""));
        devOpen(0, "");
        if (!ask) return;
        design = VehicleStarter.CART_STARTER.layout(looks()).withName(nameValue);
        save(false);
    }

    /** What to do about a name that is taken: put this in its place, or keep both, for which there must be room. */
    private void answer(int action) {
        Tidepool.click();
        if (action != WorkshopPayloads.Action.REPLACE && (sharing ? open.shelf().size() >= VehicleRules.SHELF_SIZE : open.garage().size() >= VehicleRules.GARAGE_SIZE)) {
            room();
            return;
        }
        send(action, action == WorkshopPayloads.Action.REPLACE ? taken.id() : null);
        settled();
        rebuildWidgets();
    }

    /** Deletes the saved design on the screen, on the second press. What is on the screen stays there. */
    private void delete() {
        Tidepool.click();
        if (deleting) send(WorkshopPayloads.Action.DELETE, card.id());
        deleting = !deleting;
        rebuildWidgets();
    }

    /** Sells the parked vehicle, on the second press. */
    private void sell() {
        Tidepool.click();
        if (!selling) {
            selling = true;
            rebuildWidgets();
            return;
        }
        PacketDistributor.sendToServer(new WorkshopPayloads.Action(open.pos(), WorkshopPayloads.Action.SELL, was.encode(), Optional.of(mine.id())));
        onClose();
    }

    @Override
    boolean canWalk() {
        return false;
    }

    @Override
    boolean beltShown() {
        return false;
    }

    @Override
    boolean glows() {
        return false;
    }

    /** What a vehicle is drawn in where it has no paint, in the world as here. */
    @Override
    int speciesPaint() {
        return VehicleLooks.DEFAULT.accent();
    }

    @Override
    int stock(int slot) {
        VehicleLooks l = looks();
        return slot == 0 ? l.paint() : l.accent();
    }
}
