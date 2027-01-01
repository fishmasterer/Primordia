package dev.primordia.neoforge.client;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.vehicle.DesignEntry;
import dev.primordia.core.civ.vehicle.FirstVehicle;
import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.vehicle.FleetTuning;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.Mount;
import dev.primordia.core.civ.vehicle.PartSection;
import dev.primordia.core.civ.vehicle.VehicleBook;
import dev.primordia.core.civ.vehicle.SeatFit;
import dev.primordia.core.civ.vehicle.Terrain;
import dev.primordia.core.civ.vehicle.VehicleCheck;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart.Domain;
import dev.primordia.core.civ.vehicle.VehiclePartSpec;
import dev.primordia.core.civ.vehicle.VehiclePartSpec.Group;
import dev.primordia.core.civ.vehicle.VehicleParts;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.vehicle.VehicleTuning;
import dev.primordia.core.craft.CraftRules;
import dev.primordia.core.craft.Rider;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipFixes;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.Snap;
import dev.primordia.neoforge.civ.vehicle.Riders;
import dev.primordia.neoforge.civ.vehicle.WorkshopPayloads;
import dev.primordia.neoforge.civ.vehicle.WorkshopPayloads.Action;
import dev.primordia.neoforge.client.ui.CardRow;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.Movement;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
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
    }

    private static final int CARD_W = 42, CARD_H = 33, HEARD = 40;
    private WorkshopPayloads.Open open;
    /** The lost vehicle that this would be again, or null. */
    @Nullable private final WorkshopPayloads.Lost lost;
    /** The town's vehicle that is being changed and how it is now, or null for a new one. */
    @Nullable private WorkshopPayloads.Mine mine;
    private VehicleDesign was;

    /** A saved design has its name: whether to put this in its place is asked. */
    @Nullable private WorkshopPayloads.Card taken;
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

    /** Whether the guide to a town's first vehicle is on ({@link FirstVehicle}), the frame picked in it, and the step the shelf was last opened for. */
    private boolean guided;
    @Nullable private FirstVehicle.Frame frame;
    @Nullable private FirstVehicle.Step shownFor;
    private final List<FinePress> frames = new ArrayList<>();

    /** What the guide was left with, so that it goes on from there: iron may have to be smelted first. */
    private record Draft(BlockPos pos, @Nullable FirstVehicle.Frame frame, ShipLayout design) {}
    @Nullable private static Draft draft;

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

    /** The editor with the guide to a town's first vehicle: on an empty pad, or with what was left there. */
    static VehicleEditorScreen first(WorkshopPayloads.Open msg) {
        VehicleEditorScreen s = new VehicleEditorScreen(msg, VehicleDesign.framed(ShipLayout.empty("")), null, null);
        s.guided = true;
        if (draft != null && draft.pos().equals(msg.pos())) {
            s.frame = draft.frame();
            s.design = draft.design();
            s.nameValue = draft.design().name();
        }
        return s;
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
        if (msg.first() && draft != null && draft.pos().equals(msg.pos()) && draft.design().equals(t.design())) {
            s.guided = true;
            s.frame = draft.frame();
        }
        return s;
    }

    public BlockPos pos() {
        return open.pos();
    }

    /** The Workshop has news: the design on the screen stays. */
    void refresh(WorkshopPayloads.Open msg) {
        open = msg;
        costOf = null;
        if (guided && !msg.first()) { // the town has one now
            guided = false;
            checked = null;
        }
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
        FirstVehicle.Step step = step();
        String part = step == null ? null : offers().part(step);
        if (part != null) out.add(new Line(Tidepool.tr("vehicle.first." + step.id()), false, null, null, null, false, "", () -> Optional.of(
                new ShipFixes.Fix(ShipFixes.How.ADD, part, null, null, Tidepool.tr("vehicle.first.fit", Entry.of(part).title().toLowerCase(Locale.ROOT))))));
        if (mine != null && FrameStats.domain(l) != FrameStats.domain(from)) out.add(new Line(VehicleRules.refitProblems(was, made(), air()).get(0), true, null, null, null, false, "", Optional::empty));
        if (open.own()) l.modules().stream().filter(p -> armed(VehicleParts.spec(p).orElse(null))).findFirst().ifPresent(p -> out.add(new Line(Tidepool.tr("vehicle.editor.unarmed.line"), true, p, null, null, false, "", Optional::empty)));
        Rider me = driver(), mate = crew();
        for (VehicleCheck.Issue i : VehicleCheck.of(l, air(), me, mate)) out.add(new Line(i.text(), i.error(), i.where(), null, null, false, "", () -> VehicleCheck.fix(i, l, me, mate)));
        return out;
    }

    // ---- who sits in it ---------------------------------------------------------------------------------------

    /** Who builds it is who drives it, as big as they are now. */
    private static Rider driver() {
        var me = net.minecraft.client.Minecraft.getInstance().player;
        return me == null ? Rider.PERSON : Riders.of(me).tall(Movement.drawnHeight(me));
    }

    /** Whoever takes the other seats. */
    private Rider crew() {
        return open.crew().map(Riders::of).orElse(Rider.PERSON);
    }

    /** What the bodies in the seats are drawn by: nobody who is in the world. */
    @Nullable
    private CreatureEntity stand;

    /** The player in the driver's seat and their Workers in the others, each as big as they are. */
    @Override
    java.util.function.Consumer<com.mojang.blaze3d.vertex.PoseStack> pilot(float partialTick) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null || mc.player == null || deck >= 0) return null;
        Genome me = Forms.genome(mc.player).orElse(null), mate = open.crew().orElse(me);
        if (me == null) return null;
        List<FrameStats.Place> seats = FrameStats.seats(design);
        if (seats.isEmpty()) return null;
        if (stand == null || stand.level() != mc.level) stand = dev.primordia.neoforge.Primordia.CREATURE.get().create(mc.level);
        if (stand == null) return null;
        float[] o = dev.primordia.core.voyage.ShipMesh.model(design).origin();
        double size = FrameStats.size(design);
        Rider one = driver(), other = crew();
        return pose -> {
            for (int i = 0; i < seats.size(); i++) {
                FrameStats.Place at = seats.get(i);
                Rider r = i == 0 ? one : other;
                if (r.rig() == null) continue;
                Genome g = i == 0 ? me : mate;
                double time = net.minecraft.Util.getMillis() / 1000.0 + i * 1.7; // not all in one breath
                float scale = (float) (r.own() / r.raw());
                pose.pushPose();
                pose.translate(at.x() / size - o[0] / ShipLayout.WIDE, at.y() / size - o[1] / ShipLayout.HIGH, at.z() / size - o[2] / ShipLayout.WIDE);
                pose.scale((float) (1 / size), (float) (1 / size), (float) (1 / size));
                var cam = mc.gameRenderer.getMainCamera().getPosition();
                VehicleFeel.show(at, i == 0, () -> CreatureRenderer.renderBody(stand, g, r.rig(), new dev.primordia.core.anim.CreatureRig.Motion(0, time, 0, 0), 0, 0, 90 * at.turn(), false, scale, cam.x, cam.y, cam.z,
                        cam, false, pose, mc.renderBuffers().bufferSource(), net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY));
                pose.popPose();
            }
        };
    }

    /** What keeps the Workshop from starting, with the design as it should be; or "". */
    private String waits() {
        if (!open.status().isEmpty()) return open.status();
        if (mine != null) return "";
        if (!open.building().isEmpty()) return Tidepool.tr("vehicle.editor.building", open.building(), Math.max(1, (open.ticksLeft() - ticks + 19) / 20));
        if (!open.pad().blocked().isEmpty()) return open.pad().blocked();
        if (open.own()) return open.fleet().room() ? YardDraw.poor(open, made()) : Notify.text("civ.vehicles.own.limit", open.fleet().vehicles(), open.fleet().most()).getString();
        return open.fleet().full(made()).map(net.minecraft.network.chat.Component::getString).orElseGet(() -> YardDraw.poor(open, made()));
    }

    private boolean sound() {
        return issues().stream().noneMatch(Line::error);
    }

    @Override
    boolean dirty() {
        return !guided && !current().equals(kept);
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

    @Override
    String sure() {
        return Tidepool.tr(sound() ? "vehicle.editor.leave_sure" : "vehicle.editor.leave_sure.unsound");
    }

    @Override
    void leave() {
        toYard("");
    }

    @Override
    public void removed() {
        super.removed();
        if (guided) draft = new Draft(open.pos(), frame, current());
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
        calm();
    }

    // ---- the first vehicle ------------------------------------------------------------------------------------

    /** What the guide asks for now, or null while it is away. */
    @Nullable
    private FirstVehicle.Step step() {
        return guided ? FirstVehicle.next(design) : null;
    }

    /** The frame whose parts are offered. Whoever starts from a part of their own is offered a cart's. */
    private FirstVehicle.Frame offers() {
        return frame == null ? FirstVehicle.Frame.TRADE : frame;
    }

    private void frame(@Nullable FirstVehicle.Frame f) {
        frame = f;
        Tidepool.click();
        unpick();
        ShipLayout next = f == null ? ShipLayout.empty("") : f.layout(YardScreen.looks());
        nameValue = VehicleDesign.framed(next).name();
        change(next);
    }

    /** The shelf opens at what the step is about, once for each, and the frames to pick stand at the left. */
    @Override
    void build() {
        FirstVehicle.Step step = step();
        if (step != shownFor) {
            shownFor = step;
            String part = step == null ? null : offers().part(step);
            if (part != null) {
                group = tabOf(part);
                searching = false;
                searched = "";
                shelfOf = null;
            }
        }
        super.build();
        frames.clear();
        if (step != FirstVehicle.Step.FRAME) return;
        for (FirstVehicle.Frame f : FirstVehicle.Frame.values()) {
            FinePress b = FinePress.key("", Tidepool.tr("vehicle.first.frame." + f.id()), () -> frame(f));
            frames.add(addRenderableWidget(b.at(YardDraw.EDGE + FRAME_PICTURE + 6, FRAMES + f.ordinal() * frameStep() + frameStep() / 2 - 5)));
        }
    }

    private static final double FRAMES = 50;
    private static final int FRAME_PICTURE = 34;

    /** From one frame's picture to the next: closer where the screen is low. */
    private double frameStep() {
        return Math.min(FRAME_PICTURE + 4, (h - 84 - FRAMES) / FirstVehicle.Frame.values().length);
    }

    @Override
    boolean pins() {
        return step() != FirstVehicle.Step.FRAME && super.pins();
    }

    @Override
    boolean lit(int i) {
        FirstVehicle.Step step = step();
        return super.lit(i) || step != null && carried == null && i < shelf.size() && shelf.get(i).module() != null && shelf.get(i).module().equals(offers().part(step));
    }

    /** The guide's own words at the left. Returns the line after. */
    private double guide(Fine f, FirstVehicle.Step step, double x, double y, double room) {
        f.say(YardDraw.text(Tidepool.tr("vehicle.first.title") + "  " + (step.ordinal() + 1) + "/" + FirstVehicle.Step.values().length), x, y, YardDraw.GOLD, 0);
        y += 11;
        if (step == FirstVehicle.Step.FRAME) {
            f.say(YardDraw.text(Tidepool.tr("vehicle.first.frame")), x, y, YardDraw.WHITE, 0);
            VehicleLooks looks = YardScreen.looks();
            int size = (int) Math.min(FRAME_PICTURE, frameStep() - 2);
            for (FirstVehicle.Frame one : FirstVehicle.Frame.values())
                pictures.draw(f.g, one, (int) x + FRAME_PICTURE / 2, (int) (FRAMES + (one.ordinal() + 0.5) * frameStep()), size, (g, cx, cy, px) -> ShipPreview.still(g, one.whole(looks), cx, cy, px, looks.accent()));
            return y;
        }
        if (step != FirstVehicle.Step.BUILD) return y + 2;
        int iron = FirstVehicle.smelt(cost().pay(), YardDraw.have(open, "minecraft:iron_ingot"));
        boolean free = minecraft.player != null && minecraft.player.getAbilities().instabuild;
        y = iron > 0 && !free ? YardDraw.lines(f, Tidepool.tr("vehicle.first.smelt", iron), x, y, room, YardDraw.BAD) : YardDraw.lines(f, Tidepool.tr("vehicle.first.build"), x, y, room, YardDraw.WHITE);
        return YardDraw.lines(f, Tidepool.tr("vehicle.editor.fine.upkeep", CivTuning.money(VehicleRules.UPKEEP_MONEY)), x, y, room, YardDraw.SOFT) + 3;
    }

    /** Lights the button once there is nothing left to fit. */
    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        if (step() != FirstVehicle.Step.BUILD || main == null || !main.active || paintSlot >= 0) return;
        int c = 150 + (int) (90 * Math.sin(net.minecraft.Util.getMillis() / 220.0)) << 24 | 0xFFD65A;
        g.renderOutline(main.getX() - 1, main.getY() - 1, main.getWidth() + 2, main.getHeight() + 2, c);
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

    private static Tab tabOf(String module) {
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
    @Override
    void fill() {
        String want = searched.strip().toLowerCase(Locale.ROOT);
        Object of = List.of(want, group, VehicleParts.version(), open.air(), open.own());
        if (of.equals(shelfOf)) return;
        shelfOf = of;
        shelf.clear();
        for (String id : all()) {
            Entry e = Entry.of(id);
            if (want.isEmpty() ? tabOf(id) == group : e.title().toLowerCase(Locale.ROOT).contains(want)) shelf.add(e);
        }
        shelf.sort(Comparator.comparingInt((Entry e) -> Tab.ALL.indexOf(tabOf(e.module()))).thenComparingInt(e -> tabOf(e.module()).groups().indexOf(group(e.module())))
                .thenComparing(e -> PartSection.of(e.module(), spec(e))));
        row.show(shelf.stream().map(e -> new CardRow.Card(e.module(), e.title(), heading(group(e.module())), !unlock(e).isEmpty(), false, (g, cx, cy, size) -> paintThumb(g, e, cx, cy, size))).toList(), offered());
    }

    /** Where the part that the guide offers stands on the shelf, or the first. */
    private int offered() {
        String part = step() == null ? null : offers().part(step());
        for (int i = 0; part != null && i < shelf.size(); i++) if (part.equals(shelf.get(i).module())) return i;
        return 0;
    }

    @Override
    CardRow cardRow(CardRow.Host host) {
        return new CardRow(CARD_W, CARD_H, 4, cards, this::lit, host);
    }

    @Override
    void press(Entry e, double mx, double my) {
        if (unlock(e).isEmpty()) pick(e, mx, my);
        else say(unlock(e));
    }

    @Nullable
    @Override
    ShipLayout swapped(String id) {
        return null;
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
        SeatFit.place(e.module()).filter(at -> !at.stands()).ifPresent(at -> out.add(Tidepool.tr(CraftRules.cramped(driver().share(at)) ? "vehicle.editor.gives.small" : "vehicle.editor.gives.fits")));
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

    // ---- layout -----------------------------------------------------------------------------------------------

    @Override
    double rowTop() {
        return h - 44;
    }

    @Override
    String does() {
        return Tidepool.tr("vehicle.editor.do." + (mine != null ? "change" : lost != null ? "again" : "build"));
    }

    @Override
    String doesTip() {
        return "";
    }

    @Override
    String searchWord() {
        return narrow() ? super.searchWord() : Tidepool.tr("vehicle.editor.search_all", all().size());
    }

    @Override
    double sideTop() {
        return 27 + (priced() ? 12 : 0) + 22 * Math.max(1, (cost().pay().size() + 3) / 4);
    }

    /** The first line of the check is always pinned, whether it is wrong or only could be better. */
    @Override
    boolean advises() {
        return true;
    }

    @Override
    String offer() {
        return mend == null ? "" : plain(mend.says());
    }

    @Override
    String because() {
        return "";
    }

    /** The words under the bone button. */
    @Override
    List<FinePress> words() {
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
        if (guided && step() != FirstVehicle.Step.FRAME) out.add(FinePress.word(Tidepool.tr("vehicle.first.other"), () -> frame(null)));
        if (dirty() && sound()) out.add(FinePress.word(Tidepool.tr("vehicle.editor.keep"), this::keep));
        out.add(FinePress.word(Tidepool.tr(leaving > 0 ? "vehicle.editor.leave_anyway" : "vehicle.editor.leave"), this::onClose));
        return out;
    }

    /** What the keys do with a part that is picked or in the hand, in a line over the shelf. */
    @Override
    void keys() {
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

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    void backdrop(GuiGraphics g) {
        g.fillGradient(0, 0, width, height, 0xFF3A2C20, 0xFF17100B);
    }

    @Override
    double shadeTop(@Nullable Entry e) {
        return h - 78;
    }

    @Override
    double noteFoot(@Nullable Entry e) {
        return h - (narrow() ? 120 : 106);
    }

    @Override
    double pinFoot() {
        return h - 124;
    }

    /** Whether it costs money: a new vehicle does, a change only its parts. */
    private boolean priced() {
        return mine == null && !design.modules().isEmpty();
    }

    @Override
    void pay(Fine f, @Nullable Entry e, double mx, double my) {
        if (priced()) YardDraw.price(f, open, made(), w - YardDraw.EDGE, 27, true);
        String over = YardDraw.cost(f, open, cost().pay(), w - YardDraw.EDGE, priced() ? 39 : 27, 4, true, mx, my);
        if (over != null) pendingTip = over;
    }

    /** What it is for and its three bars; and all its numbers while they are asked for. */
    @Override
    void left(Fine f, @Nullable Entry e, double mx, double my) {
        FrameStats s = stats();
        double x = YardDraw.EDGE, y = 24, room = Math.min(w * 0.4, 190);
        FirstVehicle.Step step = step();
        if (step == FirstVehicle.Step.FRAME) {
            guide(f, step, x, y, room);
            return;
        }
        f.say(YardDraw.text(Tidepool.tr("vehicle.yard.for." + s.purpose().name().toLowerCase(Locale.ROOT))), x, y, s.purpose() == FrameStats.Purpose.NONE ? YardDraw.SOFT : YardDraw.GOOD, 0);
        YardDraw.bars(f, s, then(e), x, 39);
        y = 39 + 3 * YardDraw.LINE + 3;
        if (step != null) y = guide(f, step, x, y, room);
        String waits = sound() ? waits() : "";
        if (!waits.isEmpty()) y = YardDraw.lines(f, waits, x, y, room, YardDraw.BAD) + 2;
        numbersTo = 0;
        if (!numbers && Touch.on()) f.say(YardDraw.text(Tidepool.tr("vehicle.editor.tap_numbers")), x, y, YardDraw.SOFT, 0);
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
    @Override
    void tell(Fine f, @Nullable Entry e) {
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

    private List<String> fine() {
        FrameStats s = stats();
        List<String> out = new ArrayList<>();
        out.add(Tidepool.tr("vehicle.editor.parts", design.modules().size(), VehicleTuning.MOST_PARTS));
        if (s.cargo() > 0) out.add(Tidepool.tr("vehicle.editor.fine.hold", VehicleRules.holdSlots(s.cargo())));
        if (s.domain() == Domain.LAND && s.speed() > 0) {
            out.add(Terrain.overloaded(design) ? Tidepool.tr("vehicle.editor.fine.overloaded") : Tidepool.tr("vehicle.editor.fine.climbs", Terrain.climbs(design)));
            out.add(Tidepool.tr("vehicle.editor.fine.spans", Terrain.spans(design), Terrain.leaps(design)));
            if (s.heavy()) out.add(Tidepool.tr("vehicle.editor.fine.snaps"));
        }
        if (FrameStats.armour(design, Mount.FRONT) < 1) out.add(Tidepool.tr("vehicle.editor.fine.front"));
        if (FrameStats.armour(design, Mount.SIDES) < 1) out.add(Tidepool.tr("vehicle.editor.fine.sides"));
        out.add(Tidepool.tr("vehicle.editor.fine.upkeep", CivTuning.money(VehicleRules.UPKEEP_MONEY)));
        if (mine == null && open.fleet().purposes().contains(s.purpose())) out.add(Tidepool.tr("vehicle.editor.fine.cheaper", (int) Math.round(FleetTuning.now().cheaper() * 100)));
        return out;
    }

    // ---- keys -------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        onVehicle = false;
        // A phone has no Tab: a tap on the bars shows all the numbers, and one more hides them.
        if (Touch.on() && button == 0 && paintSlot < 0 && carried == null && Fine.from(mx) < YardDraw.EDGE + 120 && Fine.from(my) >= 36 && Fine.from(my) < 39 + 3 * YardDraw.LINE) {
            numbers = !numbers;
            Tidepool.click();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (paintSlot < 0 && !typing() && !hasControlDown()) switch (key) {
            case GLFW.GLFW_KEY_TAB -> {
                numbers = !numbers;
                Tidepool.click();
                return true;
            }
            case GLFW.GLFW_KEY_C -> {
                return true;
            }
            default -> {}
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    void toggleMirror() {
        super.toggleMirror();
        say(Tidepool.tr(mirror ? "vehicle.editor.mirror_on" : "vehicle.editor.mirror_off"));
    }

    // ---- a controller -----------------------------------------------------------------------------------------

    @Override
    public void padGroup(int by) {
        onVehicle = false;
        super.padGroup(by);
    }

    @Override
    public boolean padPick() {
        if (!(getFocused() instanceof FinePress b) || !frames.contains(b)) return super.padPick();
        b.onPress();
        return true;
    }

    /** Up or down on the pad goes through the frames while there is one to pick, and after that from the shelf to the vehicle and back. */
    @Override
    public void padDeck(int by) {
        if (paintSlot < 0 && carried == null && !frames.isEmpty()) {
            setFocused(frames.get(Math.floorMod((frames.contains(getFocused()) ? frames.indexOf(getFocused()) : by > 0 ? -1 : 0) + by, frames.size())));
            Tidepool.click();
            return;
        }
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

    // ---- what a vehicle has none of -----------------------------------------------------------------------------

    @Override
    boolean canWalk() {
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

    /** Development screenshots: the guide with nothing picked, or with a frame and so many of its parts fitted. */
    void devFirst(@Nullable FirstVehicle.Frame f, int fitted) {
        guided = true;
        frame(f);
        for (int i = 0; i < fitted; i++) mend();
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
