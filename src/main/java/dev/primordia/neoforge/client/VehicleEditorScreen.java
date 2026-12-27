package dev.primordia.neoforge.client;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.vehicle.DesignEntry;
import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.vehicle.FleetTuning;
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
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.vehicle.VehicleTuning;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipFixes;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.Snap;
import dev.primordia.neoforge.civ.vehicle.WorkshopPayloads;
import dev.primordia.neoforge.civ.vehicle.WorkshopPayloads.Action;
import dev.primordia.neoforge.client.ShipModuleList.Entry;
import dev.primordia.neoforge.client.ui.CardRow;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Pictures;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Where a vehicle's parts are changed, opened from the {@link YardScreen} (docs/vehicles.md, "The editor"). The vehicle stands on the
 * pad with one shelf of part pictures along the foot. What is wrong with it is a pin at the place, with what mends it. Snapping,
 * the mirror, undo, groups and paint are the Shipyard's ({@link ShipEditorScreen}); all that is drawn is its own. What it builds goes to
 * the server, which checks it all again.
 */
public class VehicleEditorScreen extends ShipEditorScreen implements YardView.Over {
    /** What the shelf shows, by what the player is after. */
    private record Tab(String key, List<Group> groups) implements Shelf {
        static final List<Tab> ALL = List.of(new Tab("frame", List.of(Group.BODY, Group.SEATS, Group.ARMOUR)), new Tab("move", List.of(Group.WHEELS, Group.BOAT, Group.AIR, Group.ENGINES)),
                new Tab("job", List.of(Group.FIGHT, Group.TRADE, Group.SWAY, Group.HARVEST)), new Tab("looks", List.of(Group.LOOKS, Group.LIGHTS)));

        @Override
        public String title() {
            return I18n.get("primordia.ui.vehicle.tab." + key);
        }

        @Override
        public Entry picture() {
            return null;
        }
    }

    private static final int CARD_W = 42, CARD_H = 33, SAY_MS = 6000, SURE_MS = 4000, HEARD = 40;
    /** Whether all the numbers are shown. */
    private static boolean numbers;

    private WorkshopPayloads.Open open;
    /** The lost vehicle that this would be again, or null. */
    @Nullable private final WorkshopPayloads.Lost lost;
    /** The town's vehicle that is being changed and how it is now, or null for a new one. */
    @Nullable private WorkshopPayloads.Mine mine;
    private VehicleDesign was;
    /** What it was opened with, or last kept as: anything else would be lost by leaving. */
    private ShipLayout kept;

    private final List<Entry> shelf = new ArrayList<>();
    private Object shelfOf;
    private final Pictures cards = new Pictures(256);
    private final CardRow row = new CardRow(CARD_W, CARD_H, 4, cards, i -> carried != null && lifted == null && shelf.get(i).equals(carried), new CardRow.Host() {
        @Override
        public void press(int i, double mouseX, double mouseY) {
            Entry e = shelf.get(i);
            if (unlock(e).isEmpty()) pick(e, mouseX, mouseY);
            else say(unlock(e));
        }

        @Override
        public void step(int i) {
            byKeys = true;
        }
    });
    private boolean searching, naming, byKeys;
    /** A saved design has its name: whether to put this in its place is asked. */
    @Nullable private WorkshopPayloads.Card taken;
    /** When Leave was pressed once with something to lose. */
    private long leaving;
    @Nullable private FinePress main, pin;
    /** The words down the right, and how far across the numbers at the left reach: the pin keeps off both. */
    private final List<FinePress> side = new ArrayList<>();
    private double numbersTo;
    /** Where the pin is, in the screen's own units: x, y, then the far corner; or null. */
    @Nullable private double[] pinBox;
    private double w, h;

    /** The fix that the pin offers, and the parts it would put on. */
    private ShipLayout pinnedFor;
    @Nullable private Line pinned;
    @Nullable private ShipFixes.Fix mend;
    private List<Placed> mends = List.of();

    private ShipLayout statsOf, costOf;
    private FrameStats stats;
    private Map<String, Integer> cost = Map.of();
    private Object thenOf;
    @Nullable private FrameStats then;
    private int ticks;
    private String sent = "";
    /** Whether a controller's stick goes from part to part on the vehicle. */
    private boolean onVehicle;

    /** What the player drives a trial of, so that the Workshop opens with it again. */
    private record Tried(BlockPos pos, ShipLayout design, ShipLayout kept, VehicleDesign start, @Nullable UUID mine, @Nullable WorkshopPayloads.Lost lost) {}
    @Nullable private static Tried tried;

    VehicleEditorScreen(WorkshopPayloads.Open msg, VehicleDesign start, @Nullable WorkshopPayloads.Mine mine, @Nullable WorkshopPayloads.Lost lost) {
        super(Tidepool.tr("vehicle.editor.title"), msg.pos(), mine == null ? ShipLayout.empty("") : start.layout(), start.layout(), Tab.ALL.get(0));
        YardView.at(msg.pos());
        yaw = YardView.yaw();
        this.open = msg;
        this.mine = mine;
        this.was = mine == null ? null : start;
        this.lost = lost;
        nameValue = lost != null ? lost.name() : start.name();
        kept = current();
        tried = null;
    }

    /** The editor as it was before a trial from it at this Workshop, or null when there was none. */
    @Nullable
    static VehicleEditorScreen resume(WorkshopPayloads.Open msg) {
        Tried t = tried;
        tried = null;
        if (t == null || !t.pos().equals(msg.pos()) || !msg.pad().worker().isEmpty()) return null;
        WorkshopPayloads.Mine m = msg.mine().stream().filter(x -> x.id().equals(t.mine()) && x.can() == WorkshopPayloads.Can.CHANGE).findFirst().orElse(null);
        if (t.mine() != null && m == null) return null;
        VehicleEditorScreen s = new VehicleEditorScreen(msg, t.start(), m, t.lost());
        s.design = t.design();
        s.nameValue = t.design().name();
        s.kept = t.kept();
        return s;
    }

    public BlockPos pos() {
        return open.pos();
    }

    /** The Workshop has news: the design on the screen stays. */
    void refresh(WorkshopPayloads.Open msg) {
        open = msg;
        costOf = null;
        if (!msg.pad().worker().isEmpty()) {
            toYard(Tidepool.tr("vehicle.yard.worker", msg.pad().worker()));
            return;
        }
        if (mine != null && open.mine().stream().noneMatch(m -> m.id().equals(mine.id()) && m.can() == WorkshopPayloads.Can.CHANGE && m.design().equals(mine.design()))) {
            mine = null;
            was = null;
            from = ShipLayout.empty("");
            checked = null;
            say(Tidepool.tr("vehicle.editor.gone"));
        }
        if (!msg.says().isEmpty()) say(msg.says());
        rebuildWidgets();
    }

    /** Who works at this pad. Whoever comes second goes back to look on. */
    void bench(WorkshopPayloads.Bench msg) {
        if (!msg.worker().isEmpty()) toYard(Tidepool.tr("vehicle.yard.worker", msg.worker())).bench(msg);
    }

    private YardScreen toYard(String says) {
        YardScreen s = new YardScreen(open, says);
        minecraft.setScreen(s);
        return s;
    }

    // ---- what is being built ----------------------------------------------------------------------------------

    @Override
    Theme kit() {
        return Theme.WORKSHOP;
    }

    /** The Shipyard's words, but for those a vehicle has of its own. */
    @Override
    String word(String key, Object... args) {
        String own = key.replaceFirst("^voyage\\.", "vehicle.");
        return Tidepool.tr(I18n.exists("primordia.ui." + own) ? own : key, args);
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
        if (open.own()) l.modules().stream().filter(p -> armed(VehicleParts.spec(p).orElse(null))).findFirst().ifPresent(p -> out.add(new Line(Tidepool.tr("vehicle.editor.unarmed.line"), true, p, null, null, false, "", Optional::empty)));
        for (VehicleCheck.Issue i : VehicleCheck.of(l, air())) out.add(new Line(i.text(), i.error(), i.where(), null, null, false, "", () -> VehicleCheck.fix(i, l)));
        return out;
    }

    /** What keeps the Workshop from starting, with the design as it should be; or "". */
    private String waits() {
        if (!open.status().isEmpty()) return open.status();
        if (mine != null) return "";
        if (!open.building().isEmpty()) return Tidepool.tr("vehicle.editor.building", open.building(), Math.max(1, (open.ticksLeft() - ticks + 19) / 20));
        if (!open.pad().blocked().isEmpty()) return open.pad().blocked();
        boolean harvests = stats().purpose() == FrameStats.Purpose.HARVESTER;
        if (open.own()) return open.fleet().room(false) ? "" : Notify.text("civ.vehicles.own.limit", open.fleet().vehicles(), open.fleet().most()).getString();
        return open.fleet().room(harvests) ? "" : Notify.text(harvests ? "civ.vehicles.limit_harvesters" : "civ.vehicles.limit", open.fleet().have(harvests), open.fleet().most(harvests)).getString();
    }

    private boolean sound() {
        return issues().stream().noneMatch(Line::error);
    }

    private boolean dirty() {
        return !current().equals(kept);
    }

    @Override
    boolean canRefit() {
        return sound() && waits().isEmpty() && YardDraw.paid(open, cost().pay()) && !(mine != null && current().equals(from));
    }

    @Override
    void refit() {
        if (mine != null) send(Action.REFIT, mine.id());
        else send(Action.BUILD, lost == null ? null : lost.id());
        minecraft.setScreen(null);
    }

    private void send(int action, @Nullable UUID which) {
        PacketDistributor.sendToServer(new Action(open.pos(), action, made().encode(), Optional.ofNullable(which)));
    }

    /** Off to drive it for a minute: the Workshop opens with it again. */
    private void tryIt() {
        Tried t = new Tried(open.pos(), current(), kept, was != null ? was : made(), mine == null ? null : mine.id(), lost);
        send(Action.TRY, null);
        minecraft.setScreen(null);
        tried = t;
    }

    /** Saves the design to the player's own. Asks first where another has its name. */
    private void keep() {
        VehicleDesign d = made();
        List<DesignEntry> all = open.garage().stream().map(WorkshopPayloads.Card::entry).toList();
        Optional<DesignEntry> clash = VehicleBook.clash(all, d.name(), d.encode());
        if (clash.isPresent()) {
            taken = open.garage().get(all.indexOf(clash.get()));
            say(Tidepool.tr("vehicle.editor.name_taken", taken.name()));
        } else if (all.size() >= VehicleRules.GARAGE_SIZE && VehicleBook.has(all, d.name(), d.encode()).isEmpty()) say(Tidepool.tr("vehicle.editor.full", VehicleRules.GARAGE_SIZE));
        else saved(Action.SAVE, null);
        rebuildWidgets();
    }

    private void answer(int action) {
        if (action == Action.SAVE && open.garage().size() >= VehicleRules.GARAGE_SIZE) say(Tidepool.tr("vehicle.editor.full", VehicleRules.GARAGE_SIZE));
        else saved(action, action == Action.REPLACE ? taken.id() : null);
        taken = null;
        rebuildWidgets();
    }

    private void saved(int action, @Nullable UUID which) {
        send(action, which);
        kept = current();
    }

    /** Leave goes back to the Yard. With something to lose it takes a second press. */
    @Override
    public void onClose() {
        if (dirty() && Util.getMillis() - leaving > SURE_MS) {
            leaving = Util.getMillis();
            say(Tidepool.tr(sound() ? "vehicle.editor.leave_sure" : "vehicle.editor.leave_sure.unsound"));
            rebuildWidgets();
        } else toYard("");
    }

    @Override
    public void removed() {
        super.removed();
        cards.close();
        PacketDistributor.sendToServer(new Action(open.pos(), Action.LEAVE, "", Optional.empty()));
    }

    /** What is carried changes while the screen is open, and so does what the Workshop has left to do. The pad is this player's for as long as the server hears of them. */
    @Override
    public void tick() {
        if (ticks++ % HEARD == 0) {
            String code = made().encode();
            PacketDistributor.sendToServer(new Action(open.pos(), Action.EDIT, code.equals(sent) ? "" : code, Optional.empty()));
            sent = code;
        }
        if (ticks % 10 == 0 && main != null) main.active = canRefit();
        if (leaving > 0 && Util.getMillis() - leaving > SURE_MS) {
            leaving = 0;
            if (paintSlot < 0) rebuildWidgets();
        }
    }

    // ---- the parts --------------------------------------------------------------------------------------------

    private static Group group(String id) {
        return VehicleParts.get(id).map(p -> PartSection.list(p.does())).orElse(Group.LOOKS);
    }

    @Override
    List<? extends Shelf> shelves() {
        return Tab.ALL;
    }

    @Override
    Shelf shelf(String name) {
        return Tab.ALL.stream().filter(t -> t.key().equals(name)).findFirst().orElseThrow();
    }

    @Override
    Shelf shelfOf(String module) {
        return Tab.ALL.stream().filter(t -> t.groups().contains(group(module))).findFirst().orElseThrow();
    }

    /** A list's name over its parts. */
    private static String heading(Group g) {
        return I18n.get("primordia.ui.vehicle.list." + g.name().toLowerCase(Locale.ROOT));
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

    /** Whether a part is a weapon that a player's own vehicle can't have. */
    private boolean armed(VehiclePartSpec s) {
        return open.own() && s != null && s.group() == Group.FIGHT;
    }

    /** The parts this world has, but for those of the air where nothing flies. */
    private List<String> all() {
        return VehicleParts.ids().stream().filter(id -> open.air() != WorkshopPayloads.Open.AIR_OFF || !airOnly(VehicleParts.get(id).map(VehicleParts.Part::does).orElse(null))).toList();
    }

    /** Fills the shelf: the open list in its order, or whatever has the word that is looked for in its name. */
    private void fill() {
        String want = searched.strip().toLowerCase(Locale.ROOT);
        Object of = List.of(want, group, VehicleParts.version(), open.air(), open.own());
        if (of.equals(shelfOf)) return;
        shelfOf = of;
        shelf.clear();
        for (String id : all()) {
            Entry e = Entry.of(id);
            if (want.isEmpty() ? shelfOf(id) == group : e.title().toLowerCase(Locale.ROOT).contains(want)) shelf.add(e);
        }
        shelf.sort(Comparator.comparingInt((Entry e) -> Tab.ALL.indexOf(shelfOf(e.module()))).thenComparingInt(e -> ((Tab) shelfOf(e.module())).groups().indexOf(group(e.module())))
                .thenComparing(e -> PartSection.of(e.module(), spec(e))));
        row.show(shelf.stream().map(e -> new CardRow.Card(e.module(), e.title(), heading(group(e.module())), !unlock(e).isEmpty(), false, (g, cx, cy, size) -> paintThumb(g, e, cx, cy, size))).toList(), 0);
    }

    /** What flies waits for the town to hold enough cities. */
    @Override
    String unlock(Entry e) {
        if (armed(spec(e))) return Tidepool.tr("vehicle.editor.unarmed");
        return !air() && airOnly(spec(e)) ? Tidepool.tr("vehicle.editor.air_locked", VehicleTuning.AIR_CITIES) : "";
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

    /** The part that is told about: under the mouse, in the hand, picked on the vehicle, or where the keys are on the shelf. */
    @Nullable
    private Entry told(int mouseX, int mouseY) {
        int over = carried == null ? row.over(mouseX, mouseY) : -1;
        if (over >= 0) return shelf.get(over);
        if (carried != null) return carried;
        if (selected != null) return Entry.of(selected.id());
        return byKeys && row.isFocused() && row.focus() < shelf.size() ? shelf.get(row.focus()) : null;
    }

    /** The numbers as they would be with what is in the hand, or with a part of the shelf at its best place; or null. */
    @Nullable
    private FrameStats then(@Nullable Entry e) {
        if (carried != null) return snap == null ? null : FrameStats.of(shown());
        if (e == null || selected != null || !unlock(e).isEmpty()) return null;
        Object of = List.of(design, e.module(), mirror);
        if (!of.equals(thenOf)) {
            thenOf = of;
            then = Snap.best(design, e.module()).map(p -> FrameStats.of(with(design, Snap.placed(design, p, mirror)))).orElse(null);
        }
        return then;
    }

    // ---- the pin ----------------------------------------------------------------------------------------------

    /** The first thing that is wrong and what mends it, worked out again only when the vehicle changes. */
    private void look() {
        if (pinnedFor == design) return;
        pinnedFor = design;
        pinned = issues().stream().findFirst().orElse(null);
        mend = pinned == null ? null : pinned.fix().get().orElse(null);
        mends = mend == null || mend.how() != ShipFixes.How.ADD ? List.of() : Snap.best(design, mend.module()).map(p -> Snap.placed(design, p, mirror)).orElse(List.of());
    }

    private boolean pins() {
        look();
        return pinned != null && carried == null && step == null && !boxing && paintSlot < 0;
    }

    /** Does what the pin offers. Returns whether there was anything. */
    private boolean mend() {
        if (!pins() || mend == null) return false;
        switch (mend.how()) {
            case GO -> show(mend.where());
            case FIX -> {
                Tidepool.click();
                change(mend.ship());
            }
            case ADD -> {
                if (mends.isEmpty()) carry(Entry.of(mend.module()));
                else {
                    Tidepool.click();
                    change(with(design, mends));
                }
            }
        }
        return true;
    }

    /** Where the pin stands, on the screen. */
    private float[] pinAt() {
        if (!mends.isEmpty()) return middle(mends.get(0));
        if (pinned.where() != null && design.modules().contains(pinned.where())) return middle(pinned.where());
        float[] m = middle(design);
        return onScreen(m[0], m[1], m[2]);
    }

    // ---- layout -----------------------------------------------------------------------------------------------

    /** Of a half of a split screen, where there is less room across. */
    private boolean narrow() {
        return w < 400;
    }

    private int px(double fine) {
        return (int) Math.round(fine / Fine.from(1));
    }

    @Override
    protected void init() {
        w = Fine.from(width);
        h = Fine.from(height);
        main = pin = null;
        super.init();
    }

    @Override
    void build() {
        rowY = barY = px(h - 78);
        prevX0 = 0;
        prevX1 = width;
        double x = YardDraw.EDGE, right = w - YardDraw.EDGE;
        if (naming) {
            EditBox box = new EditBox(font, px(x), px(6), px(120), 14, Component.literal(Tidepool.tr("voyage.editor.name")));
            box.setMaxLength(ShipDesign.MAX_NAME);
            box.setValue(nameValue);
            box.setResponder(v -> nameValue = v);
            addRenderableWidget(box);
            setFocused(box);
        } else addRenderableWidget(new Name(px(x), px(6), px(Math.min(w - 130, Tidepool.font().width(Tidepool.title(nameValue)) + 4)), px(15)));

        main = addRenderableWidget(FinePress.plaque(Tidepool.tr("vehicle.editor.do." + (mine != null ? "change" : lost != null ? "again" : "build")), this::refit));
        main.at(right - main.wide(), 9.5);
        main.active = canRefit();
        double y = 27 + 22 * Math.max(1, (cost().pay().size() + 3) / 4);
        side.clear();
        for (FinePress b : words()) {
            side.add(addRenderableWidget(b.at(right - b.wide(), y)));
            y += YardDraw.WORD;
        }

        for (Tab t : Tab.ALL) {
            FinePress b = addRenderableWidget(FinePress.word(t.title(), () -> open(t)).on(() -> group == t && searched.isBlank()));
            x += b.at(x, h - 75).wide() + (narrow() ? 8 : 12);
        }
        tabsEnd = x;
        if (searching) {
            EditBox box = new EditBox(font, px(right - 100), px(h - 79), px(100), 14, Component.literal(Tidepool.tr("voyage.editor.search")));
            box.setHint(Component.literal(Tidepool.tr("voyage.editor.search")));
            box.setMaxLength(24);
            box.setValue(searched);
            box.setResponder(v -> {
                searched = v;
                fill();
            });
            addRenderableWidget(box);
            setFocused(box);
            searchAt = right - 104;
        } else {
            FinePress b = FinePress.word(narrow() ? Tidepool.tr("voyage.editor.search") : Tidepool.tr("vehicle.editor.search_all", all().size()), this::search);
            addRenderableWidget(b.at(searchAt = right - b.wide(), h - 75));
        }
        keys();
        look();
        if (pinned != null) {
            pin = addRenderableWidget(FinePress.key("", mend == null ? "" : mend.says().replaceFirst("\\.$", ""), this::mend));
            pin.visible = false; // until it is known where
        }
        addRenderableWidget(row.at(YardDraw.EDGE, h - 44, w));
        fill();
        if (getFocused() == null) setFocused(row);
    }

    private double tabsEnd, searchAt;

    /** The words under the bone button. */
    private List<FinePress> words() {
        List<FinePress> out = new ArrayList<>();
        if (taken != null) {
            out.add(FinePress.word(Tidepool.tr("vehicle.editor.replace"), () -> answer(Action.REPLACE)));
            out.add(FinePress.word(Tidepool.tr("vehicle.editor.keep_both"), () -> answer(Action.SAVE)));
            out.add(FinePress.word(Tidepool.tr("vehicle.editor.dont_save"), () -> {
                taken = null;
                say("");
                rebuildWidgets();
            }));
            return out;
        }
        FinePress drive = FinePress.word(Tidepool.tr("vehicle.yard.try"), this::tryIt), back = FinePress.word(Tidepool.tr("voyage.editor.undo"), this::undo);
        drive.active = sound();
        back.active = !undo.isEmpty();
        out.add(drive);
        out.add(FinePress.word(Tidepool.tr("voyage.editor.mode.paint"), () -> openPaint(0)));
        out.add(back);
        if (dirty() && sound()) out.add(FinePress.word(Tidepool.tr("vehicle.editor.keep"), this::keep));
        out.add(FinePress.word(Tidepool.tr(leaving > 0 ? "vehicle.editor.leave_anyway" : "vehicle.editor.leave"), this::onClose));
        return out;
    }

    /** What the keys do with a part that is picked or in the hand, in a line over the shelf. */
    private void keys() {
        boolean many = chosen.size() > 1, one = selected != null;
        if (carried == null && !one && !many) return;
        List<FinePress> line = new ArrayList<>();
        if (!many) {
            line.add(FinePress.key("R", Tidepool.tr("voyage.editor.turn"), this::turn));
            line.add(FinePress.key("F", Tidepool.tr("voyage.editor.flip"), this::flip));
        }
        if (one) line.add(FinePress.key("G", Tidepool.tr("voyage.editor.another"), () -> another(selected)));
        if (one || many) line.add(FinePress.key("Del", Tidepool.tr("vehicle.editor.take_off"), this::remove));
        line.add(FinePress.key("Esc", Tidepool.tr("voyage.editor.let_go"), this::unpick));
        double x = YardDraw.EDGE;
        for (FinePress b : line) x += addRenderableWidget(b).at(x, h - (narrow() ? 106 : 92)).wide() + 8;
    }

    /** What has the keys stays as it is laid out. */
    @Override
    protected void setInitialFocus() {}

    /** The vehicle's name. A press on it changes it. */
    private final class Name extends AbstractWidget {
        Name(int x, int y, int wide, int high) {
            super(x, y, wide, high, Component.literal(nameValue));
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            naming = true;
            rebuildWidgets();
        }

        @Override
        public boolean keyPressed(int key, int scan, int mods) {
            if (!net.minecraft.client.gui.navigation.CommonInputs.selected(key)) return false;
            onClick(0, 0);
            return true;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            try (Fine f = Fine.open(g)) {
                String s = nameValue.isBlank() ? Tidepool.tr("voyage.editor.name") : nameValue;
                f.say(Tidepool.title(Tidepool.fit(font, s, (int) ((w - 130) * 0.8))), YardDraw.EDGE, 8, isHoveredOrFocused() ? YardDraw.GOLD : YardDraw.WHITE, 0);
            }
            if (isHovered()) pendingTip = word("voyage.editor.name.tip");
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    @Override
    void open(Shelf t) {
        group = t;
        searched = "";
        searching = false;
        rebuildWidgets();
        setFocused(row);
    }

    private void search() {
        searching = true;
        rebuildWidgets();
    }

    @Override
    boolean overList(double mx, double my) {
        return my >= barY;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (YardView.on()) return;
        super.renderBackground(g, mouseX, mouseY, partialTick);
    }

    @Override
    void backdrop(GuiGraphics g) {
        g.fillGradient(0, 0, width, height, 0xFF3A2C20, 0xFF17100B);
    }

    @Override
    void glass(GuiGraphics g, int x, int y, int w, int h) {
        T.panel(g, x, y, w, h);
    }

    @Override
    int spaceDots() {
        return 0x70F3E2C2;
    }

    @Override
    float cellSize() {
        return YardView.on() ? YardView.cell(height) : super.cellSize();
    }

    /** What the pin would put on is seen too, fainter than what is in the hand. */
    @Override
    void layers(List<ShipPreview.Layer> layers, List<ShipPreview.Plate> plates) {
        super.layers(layers, plates);
        if (pins() && !mends.isEmpty()) layers.add(new ShipPreview.Layer(only(with(design, mends), mends::contains, false), 0.35f + 0.1f * (float) Math.sin(Util.getMillis() / 250.0)));
    }

    /** On the pad in the world; or, where that isn't near, by itself as the Shipyard has it. */
    @Override
    void renderPreview(GuiGraphics g, float partialTick) {
        if (!YardView.on()) {
            super.renderPreview(g, partialTick);
            return;
        }
        pitch = Math.max(4, pitch); // there is ground under it
        if (swing != null) swing[1] = Math.max(4, swing[1]);
        easeView();
        pvX0 = 0;
        pvX1 = width;
        pvTop = 0;
        pvBottom = paintSlot >= 0 ? height : barY;
        List<ShipPreview.Layer> layers = new ArrayList<>();
        List<ShipPreview.Plate> plates = new ArrayList<>();
        layers(layers, plates);
        YardView.from(yaw, pitch, zoom);
        YardView.show(design, layers, plates, carried != null || step != null || boxing, lookAt);
        view = YardView.view(width, height);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (paintSlot >= 0) {
            super.render(g, mouseX, mouseY, partialTick);
            return;
        }
        pendingTip = null;
        cards.frame(g, List.of(slotColour(design, 1), slotColour(design, 0)));
        renderBackground(g, mouseX, mouseY, partialTick);
        if (carried != null && !devHeld) snap = padAt != null ? padAt : snapAt(mouseX, mouseY);
        if (step != null && !devHeld) step = stepAt(mouseX, mouseY);
        renderPreview(g, partialTick);
        g.flush();
        com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX); // all else is over the vehicle
        if (view != null) renderFrames(g, mouseX, mouseY);
        Entry e = told(mouseX, mouseY);
        try (Fine f = Fine.open(g)) {
            YardDraw.shades(f, h - 78);
            left(f, e);
            String over = YardDraw.cost(f, open, cost().pay(), w - YardDraw.EDGE, 27, 4, true, Fine.from(mouseX), Fine.from(mouseY));
            if (over != null) pendingTip = over;
            tell(f, e);
            said(f);
            pin(f);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        if (carried != null && snap == null && !devHeld && padAt == null) thumb(g, carried, mouseX, mouseY, 26);
        if (carried == null && step == null && !boxing && !overWidget(mouseX, mouseY) && view != null && pendingTip == null) {
            Placed hot = moduleAt(mouseX, mouseY);
            if (hot != null) pendingTip = Entry.of(hot.id()).title();
        }
        if (pendingTip != null && carried == null && !rightDown) tip(g, font.split(Component.literal(pendingTip), 180), mouseX, mouseY);
    }

    /** By the mouse, or under the pin where it would cover that. */
    private void tip(GuiGraphics g, List<FormattedCharSequence> lines, int mouseX, int mouseY) {
        int wide = lines.stream().mapToInt(font::width).max().orElse(0), y = mouseY;
        if (pinBox != null && mouseX + 8 < pinBox[2] && mouseX + 16 + wide > pinBox[0] && mouseY - 16 < pinBox[3] && mouseY + 10 * lines.size() > pinBox[1])
            y = (int) pinBox[3] + 17;
        g.renderTooltip(font, lines, mouseX, y);
    }

    /** What it is for and its three bars; and all its numbers while they are asked for. */
    private void left(Fine f, @Nullable Entry e) {
        FrameStats s = stats();
        double x = YardDraw.EDGE, y = 24, room = Math.min(w * 0.4, 190);
        f.say(YardDraw.text(Tidepool.tr("vehicle.yard.for." + s.purpose().name().toLowerCase(Locale.ROOT))), x, y, s.purpose() == FrameStats.Purpose.NONE ? YardDraw.SOFT : YardDraw.GOOD, 0);
        YardDraw.bars(f, s, then(e), x, 39);
        y = 39 + 3 * YardDraw.LINE + 3;
        String waits = sound() ? waits() : "";
        if (!waits.isEmpty()) y = YardDraw.lines(f, waits, x, y, room, YardDraw.BAD) + 2;
        numbersTo = 0;
        if (!numbers) return;
        for (Number n : numbers(mine == null ? design : from, shown())) {
            f.say(YardDraw.text(n.name()), x, y, YardDraw.SOFT, 0);
            String is = n.same() ? n.now() : n.now() + " (" + n.was() + ")";
            numbersTo = Math.max(numbersTo, x + 50 + font.width(is));
            f.say(YardDraw.text(is), x + 50, y, n.bad() || n.better() < 0 ? YardDraw.BAD : n.better() > 0 ? YardDraw.GOOD : YardDraw.WHITE, 0);
            y += 10;
        }
        for (String line : fine()) if (y < h - 104) y = YardDraw.lines(f, line, x, y + 1, room, YardDraw.SOFT) - 1;
    }

    /** The name of a part and what it does, after the lists' names, or where there is little room on a line of its own. */
    private void tell(Fine f, @Nullable Entry e) {
        double x = narrow() ? YardDraw.EDGE : tabsEnd + 6, y = narrow() ? h - 90 : h - 75, room = (narrow() ? w - YardDraw.EDGE : searchAt - 8) - x;
        if (room < 40) return;
        if (e == null) {
            if (!narrow()) f.say(YardDraw.text(Tidepool.fit(font, searched.isBlank() ? I18n.get("primordia.ui.vehicle.tab." + ((Tab) group).key() + ".tip") : Tidepool.tr("vehicle.editor.found", shelf.size()), (int) room)), x, y, YardDraw.SOFT, 0);
            return;
        }
        String name = Tidepool.fit(font, e.title(), (int) room), no = unlock(e);
        f.say(YardDraw.text(name), x, y, YardDraw.WHITE, 0);
        double at = font.width(name) + 6;
        if (room - at < 30) return;
        List<String> says = new ArrayList<>(gives(e));
        if (e.variant() != null) says = new ArrayList<>(says.subList(0, Math.min(2, says.size())));
        String all = !no.isEmpty() ? no : e.variant() == null ? word("voyage.editor.unknown") : (says.isEmpty() ? "" : String.join(", ", says) + ". ") + e.variant().description();
        f.say(YardDraw.text(Tidepool.fit(font, all, (int) (room - at))), x + at, y, no.isEmpty() ? YardDraw.SOFT : YardDraw.BAD, 0);
    }

    /** What just happened, or what to do with what is in the hand. */
    private void said(Fine f) {
        boolean said = !note.isEmpty() && Util.getMillis() - noteAt < SAY_MS;
        String s = said ? note : step != null || chosen.size() > 1 ? word("voyage.editor.hint." + (step != null ? "step" : "group")) : "";
        if (!s.isEmpty()) YardDraw.note(f, s, h - (narrow() ? 120 : 106));
    }

    /** What is wrong, at the place, with what mends it under that. */
    private void pin(Fine f) {
        pinBox = null;
        if (pin == null) return;
        pin.visible = pins() && view != null && mend != null;
        if (!pins() || view == null) return;
        float[] at = pinAt();
        String text = pinned.text().replaceFirst("\\.$", "");
        double y = Math.clamp(Fine.from(at[1]) - 14, 92, h - 124), left = Math.max(YardDraw.EDGE, numbersTo) + 10, right = w - YardDraw.EDGE;
        for (FinePress b : side) if (b.top() < y + 38 && b.top() + YardDraw.WORD > y) right = Math.min(right, b.left() - 8);
        double room = Math.min(right - left, 230), wide = Math.min(room, Math.max(font.width(text), pin.wide()));
        double x = Math.clamp(Fine.from(at[0]) + 8, left, Math.max(left, right - wide));
        f.sprite("pip_gold", x - 6, y + 1, 8, 10);
        double under = YardDraw.lines(f, text, x, y, room, pinned.error() ? YardDraw.BAD : YardDraw.GOLD) + 3;
        pin.setKey(selected == null ? "F" : "");
        pin.at(x, under);
        double unit = Fine.from(1);
        pinBox = new double[]{(x - 6) / unit, y / unit, (x + wide) / unit, (under + 13) / unit};
    }

    // ---- the numbers ------------------------------------------------------------------------------------------

    @Override
    List<Number> numbers(ShipLayout before, ShipLayout after) {
        FrameStats a = FrameStats.of(before), b = FrameStats.of(after);
        int heldB = held(b);
        List<Number> out = new ArrayList<>();
        out.add(number("weight", a.weight(), b.weight(), -1, false));
        out.add(number(b.domain() == Domain.AIR ? "airspeed" : "speed", Math.max(a.speed(), a.airSpeed()), Math.max(b.speed(), b.airSpeed()), 1, false));
        out.add(number("holds", held(a), heldB, 1, heldB < b.weight()));
        out.add(number("hull", a.hull(), b.hull(), 1, false));
        out.add(number("cargo", a.cargo(), b.cargo(), 1, false));
        out.add(number("seats", a.seats(), b.seats(), 1, false));
        double half = mine != null ? 0.5 : 1;
        out.add(number("seconds", half * a.buildTicks() / 20, half * b.buildTicks() / 20, -1, false));
        return out;
    }

    /** The weight it keeps up, whichever way it goes. */
    private static int held(FrameStats s) {
        return s.domain() == Domain.SEA ? s.floats() : s.domain() == Domain.AIR ? s.lift() : s.carry();
    }

    private static Number number(String key, double was, double now, int more, boolean bad) {
        return new Number(Tidepool.tr("vehicle.editor.stat." + key), VehicleCheck.speed(was), VehicleCheck.speed(now), now - was, more * (int) Math.signum(now - was), 0, 0, bad, () -> "");
    }

    @Override
    List<String> fine() {
        FrameStats s = stats();
        List<String> out = new ArrayList<>();
        out.add(Tidepool.tr("vehicle.editor.parts", design.modules().size(), VehicleTuning.MOST_PARTS));
        if (s.cargo() > 0) out.add(Tidepool.tr("vehicle.editor.fine.hold", VehicleRules.holdSlots(s.cargo())));
        if (s.steps()) out.add(Tidepool.tr("vehicle.editor.fine.steps"));
        if (FrameStats.armour(design, Mount.FRONT) < 1) out.add(Tidepool.tr("vehicle.editor.fine.front"));
        if (FrameStats.armour(design, Mount.SIDES) < 1) out.add(Tidepool.tr("vehicle.editor.fine.sides"));
        out.add(Tidepool.tr("vehicle.editor.fine.upkeep", CivTuning.money(VehicleRules.UPKEEP_MONEY)));
        if (mine == null && open.fleet().purposes().contains(s.purpose())) out.add(Tidepool.tr("vehicle.editor.fine.cheaper", (int) Math.round(FleetTuning.now().cheaper() * 100)));
        return out;
    }

    // ---- keys -------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        byKeys = onVehicle = false;
        if (naming && !overWidget(mx, my)) {
            naming = false;
            rebuildWidgets();
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (paintSlot >= 0) return super.keyPressed(key, scan, mods);
        boolean done = key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
        if (getFocused() instanceof EditBox box && box.isFocused()) {
            if (!done) return super.keyPressed(key, scan, mods);
            if (naming) naming = false;
            else if (key == GLFW.GLFW_KEY_ESCAPE || searched.isBlank()) {
                searching = false;
                searched = "";
            }
            setFocused(null);
            byKeys = true;
            rebuildWidgets();
            setFocused(row);
            return true;
        }
        if (hasControlDown()) {
            if (key != GLFW.GLFW_KEY_F) return super.keyPressed(key, scan, mods);
            search();
            return true;
        }
        if (carried != null) {
            int dx = key == GLFW.GLFW_KEY_RIGHT ? 1 : key == GLFW.GLFW_KEY_LEFT ? -1 : 0, dy = key == GLFW.GLFW_KEY_DOWN ? 1 : key == GLFW.GLFW_KEY_UP ? -1 : 0;
            if (dx != 0 || dy != 0) {
                padMove(dx, dy);
                return true;
            }
            if (done && key != GLFW.GLFW_KEY_ESCAPE) {
                padPlace();
                return true;
            }
        }
        switch (key) {
            case GLFW.GLFW_KEY_F -> {
                if (carried != null || selected != null) flip();
                else mend();
                return true;
            }
            case GLFW.GLFW_KEY_G -> {
                copyModule();
                return true;
            }
            case GLFW.GLFW_KEY_TAB -> {
                numbers = !numbers;
                Tidepool.click();
                return true;
            }
            case GLFW.GLFW_KEY_C -> {
                return true;
            }
            case GLFW.GLFW_KEY_M -> {
                toggleMirror();
                pinnedFor = null;
                say(Tidepool.tr(mirror ? "vehicle.editor.mirror_on" : "vehicle.editor.mirror_off"));
                return true;
            }
            default -> {
                return super.keyPressed(key, scan, mods);
            }
        }
    }

    // ---- a controller -----------------------------------------------------------------------------------------

    /** The bumpers go from list to list. */
    @Override
    public void padGroup(int by) {
        if (paintSlot >= 0) return;
        if (carried != null) letGo();
        onVehicle = false;
        byKeys = true;
        Tidepool.click();
        open(Tab.ALL.get(Math.floorMod(Tab.ALL.indexOf(group) + by, Tab.ALL.size())));
    }

    /** Up or down on the pad goes from the shelf to the vehicle and back. */
    @Override
    public void padDeck(int by) {
        if (paintSlot >= 0 || carried != null || design.modules().isEmpty()) return;
        onVehicle = !onVehicle;
        byKeys = true;
        Tidepool.click();
        selected = onVehicle ? selected != null ? selected : design.modules().get(0) : null;
        rebuildWidgets();
        setFocused(row);
    }

    @Override
    public boolean padHolds() {
        return paintSlot < 0 && (carried != null || onVehicle && selected != null);
    }

    @Override
    public void padMove(int dx, int dy) {
        if (carried != null || selected == null || view == null) {
            super.padMove(dx, dy);
            return;
        }
        List<Placed> all = design.modules();
        double[][] at = new double[all.size()][];
        for (int i = 0; i < at.length; i++) {
            float[] s = middle(all.get(i));
            at[i] = new double[]{s[0], s[1]};
        }
        float[] here = middle(selected);
        int i = Snap.toward(at, here[0], here[1], dx, dy);
        if (i < 0) return;
        selected = all.get(i);
        rebuildWidgets();
    }

    /** Puts down what is in the hand, or takes up the part the stick is on. */
    @Override
    public void padPlace() {
        if (carried != null || selected == null) {
            super.padPlace();
            return;
        }
        Placed p = selected;
        another(p);
        lifted = p;
        padAt = p;
    }

    @Override
    public void padLetGo() {
        onVehicle = false;
        unpick();
    }

    /** One button mends what the pin shows, or else takes back; the other only takes back. */
    @Override
    public void padUndo(boolean only) {
        if (paintSlot < 0 && (only || !mend())) undo();
    }

    @Override
    public boolean padPick() {
        if (paintSlot >= 0 || getFocused() != row || row.size() == 0) return false;
        byKeys = true;
        row.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
        down = false;
        if (carried != null) padMove(0, 0);
        return true;
    }

    // ---- what a vehicle has none of -----------------------------------------------------------------------------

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
        VehicleLooks l = YardScreen.looks();
        return slot == 0 ? l.paint() : l.accent();
    }

    // ---- for pictures -----------------------------------------------------------------------------------------

    /** Development screenshots: this layout, with a list open by its key and a part of it in the hand, or none. */
    public void devParts(@Nullable ShipLayout l, String tab, String hold) {
        if (l != null) change(l.withName(nameValue));
        open(shelf(tab));
        if (hold.isEmpty()) return;
        carry(Entry.of(hold));
        padMove(0, 0);
    }

    /** Development screenshots: a part picked, the numbers, or a word looked for. */
    public void devMore(int part, boolean all, String word) {
        numbers = all;
        searched = word;
        searching = !word.isEmpty();
        selected = part < 0 ? null : design.modules().get(part);
        rebuildWidgets();
    }
}
