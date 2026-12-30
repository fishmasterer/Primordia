package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipStats;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.client.ui.CardRow;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Pictures;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The dock: what the Launch Pad and its Dock Panel open (docs/shipyard.md, "The dock"). The ship fills the screen where it stands,
 * and along the foot are the pictures of all your ships. One from the hangar is shown see-through in its place, to be taken out. The bone
 * button is the likeliest thing to do with the one that is picked, and the words under it are the rest. To change a ship it opens the
 * Shipyard ({@link ShipBuilderScreen}). While the dry dock is at work the same page shows how far it has got.
 */
public class DockScreen extends Screen implements YardView.Over, Slides {
    private enum Kind { OUT, AWAY, NEW }

    /** One card: a ship, and for one in the hangar its row there. */
    private record Item(Kind kind, ShipLayout ship, int row, CompoundTag of) {
        boolean same(@Nullable Item o) {
            return o != null && kind == o.kind && row == o.row && ship.equals(o.ship);
        }
    }

    private static final int CARD_W = 58, CARD_H = 44, CONFIRM_MS = 4000;

    /** What the server told of the ships, or null where only the dry dock's work is known. */
    @Nullable private VoyagePayloads.ShipEditor msg;
    /** The dry dock's work, or null while it rests. */
    @Nullable private VoyagePayloads.Dock job;
    private ShipLayout building = ShipLayout.empty("?");
    private final BlockPos pos;
    private final UUID owner;
    private List<Item> items = List.of();
    @Nullable private Item picked;
    /** What was pressed once, that asks for a second press, and when. */
    private String sure = "";
    private long sureAt;

    private double w, h;
    private final Pictures pictures = new Pictures(256);
    private final CardRow row = new CardRow(CARD_W, CARD_H, 5, pictures, i -> i == at(), new CardRow.Host() {
        @Override
        public void press(int card, double mouseX, double mouseY) {
            Tidepool.click();
            if (card == at() && main != null && main.active) setFocused(main); // chosen twice: on to what is done with it
            else pick(items.get(card));
        }

        @Override
        public void step(int card) {
            pick(items.get(card));
        }
    });
    @Nullable private FinePress main;
    private final List<FinePress> words = new ArrayList<>();
    private boolean turning;
    private float yaw, pitch = 18, zoom = 1, nearer = 1;

    public DockScreen(VoyagePayloads.ShipEditor msg) {
        this(msg.pos(), msg.yard().getUUID("Owner"));
        hear(msg);
        picked = items.isEmpty() ? null : items.get(0);
    }

    public DockScreen(VoyagePayloads.Dock job) {
        this(job.pos(), job.owner());
        show(job);
    }

    private DockScreen(BlockPos pos, UUID owner) {
        super(Component.literal(Tidepool.tr("voyage.berth.title")));
        this.pos = pos;
        this.owner = owner;
        YardView.berth(pos, body());
        yaw = YardView.yaw();
    }

    boolean at(BlockPos pad) {
        return pos.equals(pad);
    }

    /** Whether this screen is about that ship. */
    boolean about(VoyagePayloads.Dock other) {
        return owner.equals(other.owner());
    }

    /** The ship that stands here, or null. */
    @Nullable
    private ShipEntity body() {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        return level.getEntitiesOfClass(ShipEntity.class, new AABB(pos).inflate(24), s -> owner.equals(s.owner())).stream()
                .min(java.util.Comparator.comparingDouble(s -> s.distanceToSqr(pos.getCenter()))).orElse(null);
    }

    // ---- what there is ----------------------------------------------------------------------------------------

    private boolean mine() {
        return msg != null && msg.yard().getBoolean("Mine");
    }

    private void hear(VoyagePayloads.ShipEditor next) {
        msg = next;
        List<Item> all = new ArrayList<>();
        ShipLayout.decode(next.design()).ifPresent(l -> all.add(new Item(Kind.OUT, l, -1, next.yard())));
        ListTag away = next.yard().getList("Hangar", Tag.TAG_COMPOUND);
        for (int i = 0; i < away.size(); i++) {
            CompoundTag t = away.getCompound(i);
            int n = i;
            ShipLayout.decode(t.getString("Design")).ifPresent(l -> all.add(new Item(Kind.AWAY, l, n, t)));
        }
        if (mine() && away.size() + 1 < next.yard().getInt("Slots")) all.add(new Item(Kind.NEW, ShipLayout.starter(Hull.DART), -1, new CompoundTag()));
        items = all;
    }

    /** Something changed in the hangar. The same ship stays picked where it is still there. */
    void refresh(VoyagePayloads.ShipEditor next) {
        hear(next);
        job = null;
        int i = at();
        picked = i >= 0 ? items.get(i) : items.isEmpty() ? null : items.get(0);
        sure = "";
        fill(i < 0);
        rebuildWidgets();
    }

    /** How far the dry dock has got. */
    void show(VoyagePayloads.Dock next) {
        boolean began = job == null;
        job = next;
        building = ShipLayout.decode(next.design()).orElse(building);
        if (began && minecraft != null) rebuildWidgets();
    }

    private int at() {
        for (int i = 0; i < items.size(); i++) if (items.get(i).same(picked)) return i;
        return -1;
    }

    private void pick(Item i) {
        if (i.same(picked)) return;
        picked = i;
        sure = "";
        rebuildWidgets();
        setFocused(row);
    }

    private void fill(boolean anew) {
        int paint = ShipClient.speciesPaint(Minecraft.getInstance().player);
        row.show(items.stream().map(i -> new CardRow.Card(List.of(i.kind(), i.ship().encode()), i.kind() == Kind.NEW ? Tidepool.tr("voyage.hangar.new") : i.ship().name(), "",
                i.of().getBoolean("Crippled"), i.kind() == Kind.OUT, (g, cx, cy, size) -> {
                    if (i.kind() != Kind.NEW) ShipPreview.still(g, i.ship(), cx, cy, size, paint);
                    else g.drawCenteredString(Minecraft.getInstance().font, "+", cx, cy - 4, YardDraw.WHITE);
                })).toList(), anew ? Math.max(0, at()) : -1);
    }

    // ---- what can be done with it -----------------------------------------------------------------------------

    private void act(String act, String text, int n) {
        PacketDistributor.sendToServer(new VoyagePayloads.Yard(pos, owner, act, text, n));
    }

    private void build(Item i) {
        main = addRenderableWidget(FinePress.plaque(Tidepool.tr("voyage.berth." + switch (i.kind()) {
            case OUT -> "change";
            case AWAY -> "take_out";
            case NEW -> "draw";
        }), () -> {
            switch (i.kind()) {
                case OUT -> minecraft.setScreen(new ShipBuilderScreen(msg));
                case AWAY -> act("swap", i.of().getString("Design"), i.row());
                case NEW -> minecraft.setScreen(new ShipBuilderScreen(msg).anew());
            }
        }));
        if (!mine() || i.kind() == Kind.NEW) return;
        if (i.kind() == Kind.OUT) {
            word("board", true, () -> {
                PacketDistributor.sendToServer(new VoyagePayloads.Board(pos));
                onClose();
            });
            word("crew", true, () -> minecraft.setScreen(new ShipCrewScreen(this, this::refresh, msg)));
        }
        word("write_plan", true, () -> act("plan", i.ship().encode(), 0));
        if (i.kind() == Kind.AWAY) twice("scrap", !loaded(i), () -> act("scrap", i.of().getString("Design"), i.row()));
    }

    private void word(String key, boolean can, Runnable run) {
        FinePress b = addRenderableWidget(FinePress.word(Tidepool.tr("voyage.berth." + key), run));
        b.active = can;
        words.add(b);
    }

    /** A word that can't be taken back: the first press only asks. */
    private void twice(String key, boolean can, Runnable run) {
        word(sure.equals(key) ? "sure" : key, can, () -> {
            boolean again = sure.equals(key);
            if (again && !Touch.meant(Util.getMillis() - sureAt)) return;
            sure = again ? "" : key;
            sureAt = Util.getMillis();
            if (again) run.run();
            else {
                rebuildWidgets();
                setFocused(words.get(words.size() - 1));
            }
        });
    }

    private static boolean loaded(Item i) {
        return i.of().getInt("Stacks") + i.of().getInt("Creatures") > 0;
    }

    // ---- layout -----------------------------------------------------------------------------------------------

    /** The line of words at the foot, over the cards or the dry dock's bar. */
    private double foot() {
        return h - 69;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        w = Fine.from(width);
        h = Fine.from(height);
        words.clear();
        main = null;
        if (job != null) twice("stop", true, () -> {
            act("stop", "", 0);
            onClose();
        });
        else if (picked != null) build(picked);
        double y = 9.5;
        if (main != null) {
            main.at(w - YardDraw.EDGE - main.wide(), y);
            y += Fine.PLAQUE_H + 5.5;
        }
        for (FinePress b : words) {
            b.at(w - YardDraw.EDGE - b.wide(), y);
            y += YardDraw.WORD;
        }
        if (job != null) return;
        addRenderableWidget(row.at(YardDraw.EDGE, h - 52, w));
        if (row.size() != items.size()) fill(true);
        setFocused(row);
    }

    /** What has the keys stays as it is laid out. */
    @Override
    protected void setInitialFocus() {}

    @Override
    public void tick() {
        YardView.berth(pos, body()); // another may have been taken out
        if (!sure.isEmpty() && Util.getMillis() - sureAt > CONFIRM_MS) {
            sure = "";
            rebuildWidgets();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        pictures.close();
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!YardView.on()) g.fillGradient(0, 0, width, height, 0xFF141B26, 0xFF07090E);
    }

    /** The ship at its berth, or in its place the one that is picked. */
    private void stage(GuiGraphics g) {
        zoom += (nearer - zoom) * 0.3f;
        ShipLayout l = job != null ? building : picked == null ? null : picked.ship();
        if (!YardView.on()) {
            if (l != null && !l.modules().isEmpty())
                ShipPreview.draw(g, l, 0, 0, width, (int) (foot() / Fine.from(1)), yaw, pitch, ShipClient.speciesPaint(Minecraft.getInstance().player), zoom);
            return;
        }
        YardView.from(yaw, pitch, zoom);
        if (l == null) return;
        if (job != null || picked.kind() == Kind.OUT) YardView.parked(l);
        else YardView.show(l, List.of(new ShipPreview.Layer(l, 0.62f)), List.of(), false, null);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        pictures.frame(g, "");
        renderBackground(g, mouseX, mouseY, partialTick);
        stage(g);
        String tip = null;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400); // over the ship, where it is drawn on the screen
        try (Fine f = Fine.open(g)) {
            YardDraw.shades(f, foot());
            if (job != null) tip = work(f, job, Fine.from(mouseX), Fine.from(mouseY));
            else if (picked != null) about(f, picked);
            // The game's own line over the hotbar isn't seen from here: what the pad answers is said in this one.
            var gui = minecraft.gui;
            String said = sure.isEmpty() ? gui.overlayMessageTime > 0 && gui.overlayMessageString != null ? gui.overlayMessageString.getString() : "" : Tidepool.tr("voyage.berth." + sure + ".ask");
            if (!said.isEmpty()) YardDraw.note(f, said, foot() - (job != null ? 28 : 15));
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        g.pose().popPose();
        int over = job != null ? -1 : row.over(mouseX, mouseY);
        if (tip == null && over >= 0 && over != at()) tip = items.get(over).kind() == Kind.NEW ? Tidepool.tr("voyage.hangar.new") : items.get(over).ship().name();
        if (tip != null) setTooltipForNextRenderPass(Component.literal(tip));
    }

    /** At the top left: the ship's name, what it is and how it stands. */
    private void about(Fine f, Item i) {
        double x = YardDraw.EDGE, y = 24, room = Math.min(w * 0.45, 190);
        YardDraw.name(f, i.kind() == Kind.NEW ? Tidepool.tr("voyage.hangar.new") : i.ship().name(), x, 8, w - 120);
        if (i.kind() == Kind.NEW) YardDraw.lines(f, Tidepool.tr("voyage.hangar.new.about"), x, y, room, YardDraw.SOFT);
        else {
            ShipStats s = ShipStats.of(i.ship());
            y = YardDraw.lines(f, Tidepool.tr("voyage.hangar.ship", i.ship().shipClass().toString(), s.seats(), s.cargo()), x, y, room, YardDraw.GOOD) + 1;
            if (i.of().getBoolean("Crippled")) y = YardDraw.lines(f, Tidepool.tr(i.kind() == Kind.OUT ? "voyage.berth.mending" : "voyage.hangar.row_crippled"), x, y, room, YardDraw.BAD) + 1;
            else if (i.kind() == Kind.AWAY && loaded(i)) y = YardDraw.lines(f, Tidepool.tr("voyage.hangar.row_loaded"), x, y, room, YardDraw.SOFT) + 1;
            y += 3;
            ShipEntity body = i.kind() == Kind.OUT ? body() : null;
            if (body != null) {
                bar(f, "hull", body.getHealth() / Math.max(1, body.getMaxHealth()), Fine.US, x, y);
                y += YardDraw.LINE;
            }
            bar(f, "energy", (i.kind() == Kind.OUT ? msg.fuel() : i.of().getInt("Energy")) / (double) Math.max(1, s.tank()), Fine.YOU, x, y);
        }
        String is = i.kind() == Kind.OUT ? Tidepool.tr("voyage.hangar.on_pad") : i.kind() == Kind.AWAY ? Tidepool.tr("voyage.hangar.away") : "";
        f.say(YardDraw.text(is), x, foot(), YardDraw.WHITE, 0);
        if (mine()) f.say(YardDraw.text(Tidepool.tr("voyage.hangar.slots", msg.yard().getList("Hangar", Tag.TAG_COMPOUND).size() + 1, msg.yard().getInt("Slots"))), w - YardDraw.EDGE, foot(), YardDraw.SOFT, 1);
    }

    private static void bar(Fine f, String key, double share, String colour, double x, double y) {
        f.say(YardDraw.text(Tidepool.tr("voyage.panel." + key)), x, y, YardDraw.SOFT, 0);
        f.bar(6, x + 40, y + 1.5, 70, colour, Math.clamp(share, 0, 1));
    }

    /** The dry dock at work: how far it is, and pictures of what it waits for. Returns what the mouse is on. */
    @Nullable
    private String work(Fine f, VoyagePayloads.Dock d, double mx, double my) {
        double x = YardDraw.EDGE, y = foot();
        YardDraw.name(f, building.name(), x, 8, w - 120);
        boolean waits = !d.missing().isEmpty();
        f.say(YardDraw.text(Tidepool.tr(waits ? "voyage.dock.missing" : "voyage.dock.working")), x, 24, waits ? YardDraw.BAD : YardDraw.GOOD, 0);
        f.say(YardDraw.text(Tidepool.tr("voyage.dock.progress", d.done(), d.steps())), x, y - 12, YardDraw.WHITE, 0);
        f.bar(9, x, y, (int) (w - 2 * x), Fine.YOU, d.done() / (double) Math.max(1, d.steps()));
        if (!waits) {
            YardDraw.lines(f, Tidepool.tr("voyage.dock.working.tip"), x, y + 16, w - 2 * x, YardDraw.SOFT);
            return null;
        }
        String over = null;
        double at = x;
        for (Map.Entry<String, Integer> e : new java.util.TreeMap<>(d.missing()).entrySet()) {
            if (at + YardDraw.ITEM > w - x) break;
            f.g.pose().pushPose();
            f.g.pose().translate(at, y + 15, 0);
            f.g.renderItem(ShipEditorScreen.picture(e.getKey()), 0, 0);
            f.g.pose().translate(0, 0, 200);
            f.say(YardDraw.text(String.valueOf(e.getValue())), 17, 6, YardDraw.BAD, 0);
            f.g.pose().popPose();
            if (mx >= at && mx < at + YardDraw.ITEM && my >= y + 15 && my < y + 31) over = e.getValue() + " " + Vehicles.itemWords(e.getKey());
            at += YardDraw.ITEM + 6;
        }
        YardDraw.lines(f, Tidepool.tr("voyage.dock.missing.tip"), x, y + 38, w - 2 * x, YardDraw.SOFT);
        return over;
    }

    // ---- looking round it -------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        turning = Fine.from(my) < foot() - 4;
        return turning;
    }

    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        return Slides.picture(this, x, y, foot() - 4);
    }


    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!turning) return super.mouseDragged(mx, my, button, dx, dy);
        turn((float) dx * 0.6f, (float) dy * 0.4f);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        turning = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (super.mouseScrolled(mx, my, sx, sy)) return true;
        near(sy > 0 ? 1.12 : 1 / 1.12);
        return true;
    }

    public void turn(float dx, float dy) {
        yaw += dx;
        pitch = Math.clamp(pitch + dy, 4, 80);
    }

    public void near(double by) {
        nearer = (float) Math.clamp(nearer * by, 0.6, 2.5);
    }

    // ---- for pictures -----------------------------------------------------------------------------------------

    /** Development screenshots: the card so far along picked. */
    public void devPick(int card) {
        if (card < items.size()) pick(items.get(card));
    }
}
