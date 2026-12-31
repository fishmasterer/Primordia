package dev.primordia.neoforge.client;

import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart.Domain;
import dev.primordia.core.civ.vehicle.VehicleParts;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.vehicle.VehicleStarter;
import dev.primordia.core.civ.vehicle.VehicleTuning;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.vehicle.WorkshopPayloads;
import dev.primordia.neoforge.civ.vehicle.WorkshopPayloads.Action;
import dev.primordia.neoforge.civ.vehicle.WorkshopPayloads.Can;
import dev.primordia.neoforge.client.ui.CardRow;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Pictures;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The Yard: what the Vehicle Workshop opens (docs/vehicles.md, "The two screens"). The pad fills the screen with whatever is picked on
 * it, see-through where that doesn't stand there; along the foot is one row of pictures, of the town's vehicles, saved designs, lost
 * vehicles or starters. The bone button is the likeliest thing to do with the one that is picked, and the words under it are the rest. To
 * change parts it opens the editor ({@link VehicleEditorScreen}).
 */
public class YardScreen extends Screen implements YardView.Over, Slides {
    /** What a card can be. */
    private enum Kind { MINE, PASTED, GARAGE, TOWN, LOST, STARTER }

    private enum Tab { VEHICLES, DESIGNS, LOST, STARTERS }

    /**
     * One card.
     *
     * @param id     what it is, told by the server; or null for a starter and a pasted code
     * @param design its parts, or null where they can't be read here or it is too far off to look at
     */
    private record Item(Kind kind, @Nullable UUID id, String name, String code, @Nullable VehicleDesign design, @Nullable Object of) {
        boolean same(Item o) {
            return o != null && kind == o.kind && (id != null ? id.equals(o.id) : code.equals(o.code));
        }
    }

    private static final int CARD_W = 58, CARD_H = 44, CONFIRM_MS = 4000, SAY_MS = 6000, MOST_PASTED = 8;
    /** The share codes pasted since the game started, the last first. */
    private static final List<String> PASTED = new ArrayList<>();

    private WorkshopPayloads.Open open;
    private Tab tab;
    private final Map<Tab, List<Item>> items = new java.util.EnumMap<>(Tab.class);
    @Nullable private Item picked;
    private String note = "";
    private long noteAt;
    /** What was pressed once, that asks for a second press, and when. */
    private String sure = "";
    private long sureAt;
    /** Who works at this pad now and the design they have on it, or "". */
    private String worker;
    @Nullable private ShipLayout theirs;

    private double w, h;
    private final Pictures pictures = new Pictures(256);
    private final FinePress[] tabs = new FinePress[Tab.values().length];
    private final CardRow row = new CardRow(CARD_W, CARD_H, 5, pictures, i -> i == at(), new CardRow.Host() {
        @Override
        public void press(int card, double mouseX, double mouseY) {
            Tidepool.click();
            if (card == at() && main != null && main.active) setFocused(main); // chosen twice: on to what is done with it
            else pick(shown().get(card));
        }

        @Override
        public void step(int card) {
            pick(shown().get(card));
        }
    });
    @Nullable private FinePress main;
    private final List<FinePress> words = new ArrayList<>();
    private boolean turning;
    private float yaw, pitch = 24, zoom = 1, nearer = 1;
    private int ticks;

    public YardScreen(WorkshopPayloads.Open msg) {
        this(msg, "");
    }

    YardScreen(WorkshopPayloads.Open msg, String says) {
        super(Component.literal(Tidepool.tr("vehicle.yard.title")));
        YardView.at(msg.pos());
        yaw = YardView.yaw();
        hear(msg);
        tab = Tab.STARTERS;
        for (Tab t : List.of(Tab.VEHICLES, Tab.DESIGNS)) if (tab == Tab.STARTERS && !items.get(t).isEmpty()) tab = t;
        picked = shown().isEmpty() ? null : shown().get(0);
        if (!says.isEmpty()) say(says);
    }

    public BlockPos pos() {
        return open.pos();
    }

    static VehicleLooks looks() {
        var p = Minecraft.getInstance().player;
        return p == null ? VehicleLooks.DEFAULT : Vehicles.speciesLooks(p);
    }

    // ---- what there is ----------------------------------------------------------------------------------------

    private void hear(WorkshopPayloads.Open msg) {
        open = msg;
        worker = msg.pad().worker();
        if (worker.isEmpty()) theirs = null;
        List<Item> mine = new ArrayList<>(), designs = new ArrayList<>(), lost = new ArrayList<>(), starters = new ArrayList<>();
        for (WorkshopPayloads.Mine m : msg.mine()) mine.add(new Item(Kind.MINE, m.id(), m.name(), m.design(), read(m.design()), m));
        // The one on the pad first, whatever is being done to it.
        msg.pad().on().ifPresent(on -> mine.sort(java.util.Comparator.comparing(i -> !on.equals(i.id()))));
        for (String s : PASTED) VehicleDesign.decode(s).ifPresent(d -> designs.add(new Item(Kind.PASTED, null, d.name(), s, d, null)));
        for (WorkshopPayloads.Card c : msg.garage()) designs.add(new Item(Kind.GARAGE, c.id(), c.name(), c.code(), read(c.code()), c));
        for (WorkshopPayloads.Card c : msg.shelf()) designs.add(new Item(Kind.TOWN, c.id(), c.name(), c.code(), read(c.code()), c));
        for (WorkshopPayloads.Lost l : msg.lost()) lost.add(new Item(Kind.LOST, l.id(), l.name(), l.code(), read(l.code()), l));
        for (VehicleStarter s : VehicleStarter.values()) if (!s.flies() || msg.air() != WorkshopPayloads.Open.AIR_OFF) {
            VehicleDesign d = VehicleDesign.framed(s.layout(looks()));
            if (msg.own() && VehicleRules.armed(d)) continue;
            starters.add(new Item(Kind.STARTER, null, s.title, d.encode(), d, s));
        }
        items.put(Tab.VEHICLES, mine);
        items.put(Tab.DESIGNS, designs);
        items.put(Tab.LOST, lost);
        items.put(Tab.STARTERS, starters);
    }

    @Nullable
    private static VehicleDesign read(String code) {
        return VehicleDesign.decode(code).orElse(null);
    }

    /** The Workshop has news. What was picked stays picked, where it is still there. */
    void refresh(WorkshopPayloads.Open msg) {
        hear(msg);
        if (!msg.says().isEmpty()) say(msg.says());
        Item was = picked;
        int i = at();
        picked = i >= 0 ? shown().get(i) : shown().isEmpty() ? null : shown().get(0);
        if (picked == null || !picked.same(was)) sure = "";
        fill(i < 0);
        rebuildWidgets();
    }

    /** Somebody else changes a vehicle on this pad, or stopped. */
    void bench(WorkshopPayloads.Bench msg) {
        boolean other = !msg.worker().equals(worker);
        worker = msg.worker();
        theirs = worker.isEmpty() ? null : VehicleDesign.decode(msg.design()).map(VehicleDesign::layout).orElse(theirs);
        if (other) rebuildWidgets();
    }

    private List<Item> shown() {
        return items.get(tab);
    }

    /** Where what is picked stands in the row, or -1. */
    private int at() {
        for (int i = 0; i < shown().size(); i++) if (shown().get(i).same(picked)) return i;
        return -1;
    }

    private void pick(Item i) {
        if (i.same(picked)) return;
        picked = i;
        sure = note = "";
        rebuildWidgets();
        setFocused(row);
    }

    private void show(Tab t) {
        tab = t;
        sure = note = "";
        picked = shown().isEmpty() ? null : shown().get(0);
        fill(true);
        rebuildWidgets();
    }

    /** The tab so many further along that has anything in it, for a controller's bumpers. */
    public void padTab(int by) {
        Tab[] all = Tab.values();
        int i = tab.ordinal();
        do i = Math.floorMod(i + by, all.length); while (items.get(all[i]).isEmpty());
        show(all[i]);
        setFocused(row);
        Tidepool.click();
    }

    private void fill(boolean anew) {
        Optional<UUID> on = open.pad().on();
        row.show(shown().stream().map(i -> new CardRow.Card(List.of(i.kind(), i.name(), i.code()), i.name(), "", i.design() == null && i.kind() != Kind.MINE || !lacks(i).isEmpty(),
                i.id() != null && on.filter(i.id()::equals).isPresent(), (g, cx, cy, size) -> {
                    if (i.design() != null) ShipPreview.still(g, i.design().layout(), cx, cy, size, VehicleLooks.DEFAULT.accent());
                })).toList(), anew ? Math.max(0, at()) : -1);
    }

    private void say(String s) {
        note = s;
        noteAt = Util.getMillis();
    }

    // ---- what can be done with it -----------------------------------------------------------------------------

    private boolean air() {
        return open.air() == WorkshopPayloads.Open.AIR_OPEN;
    }

    /** What a design needs that this world or this town hasn't got, or "". */
    private String lacks(Item i) {
        if (i.design() == null) return i.kind() == Kind.MINE ? "" : Tidepool.tr("vehicle.editor.card.unread");
        ShipLayout l = i.design().layout();
        long gone = l.modules().stream().filter(p -> VehicleParts.get(p.id()).isEmpty()).map(ShipLayout.Placed::id).distinct().count();
        if (gone > 0) return Tidepool.tr("vehicle.editor.card.parts_gone", gone);
        if (open.own() && i.kind() != Kind.MINE && VehicleRules.armed(i.design())) return Tidepool.tr("vehicle.editor.unarmed");
        return i.kind() != Kind.MINE && !air() && FrameStats.domain(l) == Domain.AIR ? Tidepool.tr("vehicle.editor.air_locked", VehicleTuning.AIR_CITIES) : "";
    }

    /** What keeps the Workshop from building anything now, or this design; or "". */
    private String waits(@Nullable VehicleDesign d) {
        if (!worker.isEmpty()) return Tidepool.tr("vehicle.yard.worker", worker);
        if (!open.building().isEmpty()) return Tidepool.tr("vehicle.editor.building", open.building(), Math.max(1, (open.ticksLeft() - ticks + 19) / 20));
        if (!open.status().isEmpty()) return open.status();
        if (!open.pad().blocked().isEmpty()) return open.pad().blocked();
        if (open.own()) return open.fleet().room() ? d == null ? "" : YardDraw.poor(open, d) : Notify.text("civ.vehicles.own.limit", open.fleet().vehicles(), open.fleet().most()).getString();
        return d == null ? "" : open.fleet().full(d).map(Component::getString).orElseGet(() -> YardDraw.poor(open, d));
    }

    private Map<String, Integer> cost(Item i) {
        return i.design() == null || i.kind() == Kind.MINE ? Map.of() : FleetRules.cost(i.design(), open.fleet().purposes());
    }

    private void send(int action, String code, @Nullable UUID which) {
        PacketDistributor.sendToServer(new Action(open.pos(), action, code, Optional.ofNullable(which)));
    }

    /** What the bone button does and whether it can. */
    private void buildMain(Item i) {
        String word;
        Runnable run;
        boolean can;
        if (i.kind() == Kind.MINE) {
            Can state = ((WorkshopPayloads.Mine) i.of()).can();
            boolean away = state == Can.AWAY || state == Can.TOWED;
            word = away ? "tow" : "change";
            can = state == (away ? Can.AWAY : Can.CHANGE) && worker.isEmpty();
            run = away ? () -> send(Action.TOW, "", i.id()) : () -> change(i);
        } else {
            word = i.kind() == Kind.LOST ? "again" : "build";
            can = lacks(i).isEmpty() && waits(i.design()).isEmpty() && YardDraw.paid(open, cost(i));
            run = () -> {
                send(Action.BUILD, i.design().encode(), i.kind() == Kind.LOST ? i.id() : null);
                onClose();
            };
        }
        main = addRenderableWidget(FinePress.plaque(Tidepool.tr("vehicle.yard." + word), run));
        main.active = can;
    }

    /** The other things, in words under it. */
    private void buildWords(Item i) {
        boolean reads = i.design() != null, whole = reads && lacks(i).isEmpty();
        if (i.kind() != Kind.LOST) word("try", whole, () -> {
            send(Action.TRY, i.design().encode(), null);
            onClose();
        });
        if (i.kind() != Kind.MINE) word("change_first", reads && worker.isEmpty(), () -> change(i));
        if (i.kind() != Kind.STARTER) word("code", reads, () -> {
            minecraft.keyboardHandler.setClipboard(i.design().encode());
            say(Tidepool.tr("vehicle.yard.copied"));
        });
        WorkshopPayloads.Card card = i.of() instanceof WorkshopPayloads.Card c ? c : null;
        switch (i.kind()) {
            case MINE -> {
                if (((WorkshopPayloads.Mine) i.of()).can() == Can.CHANGE) twice("scrap", worker.isEmpty(), () -> {
                    send(Action.SELL, i.code(), i.id());
                    onClose();
                });
            }
            case PASTED -> {
                word("keep", whole, () -> {
                    send(Action.SAVE, i.code(), null);
                    PASTED.remove(i.code());
                });
                word("forget", true, () -> {
                    PASTED.remove(i.code());
                    refresh(open);
                });
            }
            case GARAGE -> {
                if (!open.own()) word("share", whole, () -> send(Action.SHARE, i.code(), null));
                twice("delete", true, () -> send(Action.DELETE, "", i.id()));
            }
            case TOWN -> {
                if (open.leads()) word(card.locked() ? "unlock" : "lock", true, () -> send(Action.LOCK, "", i.id()));
                if (card.mine()) twice("delete", true, () -> send(Action.DELETE, "", i.id()));
            }
            case LOST -> twice("forget", true, () -> send(Action.FORGET, "", i.id()));
            default -> {}
        }
    }

    private void word(String key, boolean can, Runnable run) {
        FinePress b = addRenderableWidget(FinePress.word(Tidepool.tr("vehicle.yard." + key), run));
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
                say(Tidepool.tr("vehicle.yard." + key + ".ask"));
                rebuildWidgets();
                setFocused(words.get(words.size() - 1));
            }
        });
    }

    /** Into the editor with it. */
    private void change(Item i) {
        minecraft.setScreen(new VehicleEditorScreen(open, i.design(), i.of() instanceof WorkshopPayloads.Mine m ? m : null, i.of() instanceof WorkshopPayloads.Lost l ? l : null));
    }

    /** Makes a card of the share code on the clipboard. */
    private void paste() {
        String code = minecraft.keyboardHandler.getClipboard().strip();
        VehicleDesign d = read(code);
        if (d == null) {
            say(Tidepool.tr("vehicle.editor.no_code"));
            return;
        }
        PASTED.remove(code);
        PASTED.add(0, code);
        if (PASTED.size() > MOST_PASTED) PASTED.remove(MOST_PASTED);
        hear(open);
        show(Tab.DESIGNS);
        say(Tidepool.tr("vehicle.yard.pasted", d.name()));
    }

    // ---- layout -----------------------------------------------------------------------------------------------

    /** The row of words at the foot, over the cards. */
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
        if (picked != null) {
            buildMain(picked);
            buildWords(picked);
            double y = 9.5;
            main.at(w - YardDraw.EDGE - main.wide(), y);
            y += Fine.PLAQUE_H + 5.5;
            for (FinePress b : words) {
                b.at(w - YardDraw.EDGE - b.wide(), y);
                y += YardDraw.WORD;
            }
        }
        double x = YardDraw.EDGE;
        for (Tab t : Tab.values()) {
            List<Item> all = items.get(t);
            if (all.isEmpty() && t != Tab.DESIGNS) continue;
            FinePress b = tabs[t.ordinal()] = addRenderableWidget(FinePress.word(Tidepool.tr("vehicle.yard.tab." + t.name().toLowerCase(java.util.Locale.ROOT)) + (all.isEmpty() ? "" : " " + all.size()), () -> show(t)).on(() -> tab == t));
            x += b.at(x, foot()).wide() + (w < 400 ? 8 : 12);
        }
        if (tab == Tab.DESIGNS) {
            FinePress b = addRenderableWidget(FinePress.word(Tidepool.tr("vehicle.yard.paste"), this::paste));
            b.at(w - YardDraw.EDGE - b.wide(), foot());
        }
        addRenderableWidget(row.at(YardDraw.EDGE, h - 52, w));
        if (row.size() != shown().size()) fill(true);
        setInitialFocus(row);
    }

    /** What has the keys stays as it is laid out. */
    @Override
    protected void setInitialFocus() {}

    @Override
    public void tick() {
        ticks++;
        if (!sure.isEmpty() && Util.getMillis() - sureAt > CONFIRM_MS) {
            sure = "";
            rebuildWidgets();
        } else if (ticks % 10 == 0 && main != null && picked != null && picked.kind() != Kind.MINE) // what is carried changes while it is open
            main.active = lacks(picked).isEmpty() && waits(picked.design()).isEmpty() && YardDraw.paid(open, cost(picked));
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
        if (!YardView.on()) g.fillGradient(0, 0, width, height, 0xFF3A2C20, 0xFF17100B);
    }

    /** Puts what is picked on the pad. */
    private void stage(GuiGraphics g) {
        zoom += (nearer - zoom) * 0.3f;
        VehicleDesign d = picked == null ? null : picked.design();
        ShipLayout l = theirs != null ? theirs : d == null ? null : d.layout();
        if (!YardView.on()) {
            if (l != null) ShipPreview.draw(g, l, 0, 0, width, (int) (foot() / Fine.from(1)), yaw, pitch, VehicleLooks.DEFAULT.accent(), zoom);
            return;
        }
        YardView.from(yaw, pitch, zoom);
        if (l == null) return;
        if (theirs == null && picked.id() != null && open.pad().on().filter(picked.id()::equals).isPresent()) YardView.parked(l);
        else YardView.show(l, List.of(new ShipPreview.Layer(l, theirs != null ? 1 : 0.62f)), List.of(), false, null);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        pictures.frame(g, "");
        renderBackground(g, mouseX, mouseY, partialTick);
        stage(g);
        String tip = null;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400); // over the vehicle, where it is drawn on the screen
        try (Fine f = Fine.open(g)) {
            YardDraw.shades(f, foot());
            if (picked != null) tip = about(f, picked, Fine.from(mouseX), Fine.from(mouseY));
            else YardDraw.lines(f, Tidepool.tr("vehicle.yard.empty"), YardDraw.EDGE, 9, w * 0.5, YardDraw.SOFT);
            if (!note.isEmpty() && Util.getMillis() - noteAt < SAY_MS) YardDraw.note(f, note, foot() - 15);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        g.pose().popPose();
        if (tip != null) setTooltipForNextRenderPass(Component.literal(tip));
        else {
            int over = row.over(mouseX, mouseY);
            if (over >= 0 && over != at()) setTooltipForNextRenderPass(Component.literal(shown().get(over).name()));
        }
    }

    /** At the top left: its name, what it is for, how it stands, its bars and what it costs. Returns what the mouse is on. */
    @Nullable
    private String about(Fine f, Item i, double mx, double my) {
        double x = YardDraw.EDGE, y = 24, room = Math.min(w * 0.5, 190);
        YardDraw.name(f, i.name(), x, 8, w - 120);
        FrameStats s = i.design() == null ? null : FrameStats.of(i.design().layout());
        if (s != null) {
            String is = i.of() instanceof VehicleStarter starter ? starter.about : Tidepool.tr("vehicle.yard.for." + s.purpose().name().toLowerCase(java.util.Locale.ROOT)) + ". " + Tidepool.tr("vehicle.yard.seats", s.seats());
            y = YardDraw.lines(f, is, x, y, room, YardDraw.GOOD) + 1;
        }
        if (i.of() instanceof WorkshopPayloads.Lost l) {
            y = YardDraw.lines(f, Tidepool.tr("vehicle.yard.lost", l.day(), l.where()), x, y, room, YardDraw.BAD) + 1;
            if (l.wreck() > 0) y = YardDraw.lines(f, Tidepool.tr("vehicle.yard.wreck", l.wreck()), x, y, room, YardDraw.GOOD) + 1;
            if (!l.plate().isEmpty()) y = YardDraw.lines(f, l.plate(), x, y, room, YardDraw.SOFT) + 1;
            if (!l.carried().isEmpty()) y = YardDraw.lines(f, Tidepool.tr("vehicle.yard.carried", l.carried()), x, y, room, YardDraw.SOFT) + 1;
        } else {
            String how = stands(i);
            if (!how.isEmpty()) y = YardDraw.lines(f, how, x, y, room, YardDraw.SOFT) + 1;
        }
        String no = !lacks(i).isEmpty() ? lacks(i) : i.kind() == Kind.MINE ? worker.isEmpty() ? "" : waits(null) : waits(i.design());
        if (!no.isEmpty()) y = YardDraw.lines(f, no, x, y, room, YardDraw.BAD) + 1;
        if (s == null) return null;
        y += 3;
        YardDraw.bars(f, s, null, x, y);
        y += 3 * YardDraw.LINE + 4;
        Map<String, Integer> cost = cost(i);
        if (cost.isEmpty()) return null;
        int across = Math.clamp((int) (w * 0.45 / YardDraw.ITEM), 2, 4);
        boolean right = y + 23 + YardDraw.ITEMS * ((cost.size() + across - 1) / across) > foot() - 2; // it says so much that they go under the words at the right
        if (right) {
            x = w - YardDraw.EDGE;
            y = words.isEmpty() ? 34 : words.getLast().top() + YardDraw.WORD + 3;
        }
        f.say(YardDraw.text(Tidepool.tr("vehicle.yard.costs")), x, y, YardDraw.SOFT, right ? 1 : 0);
        YardDraw.price(f, open, i.design(), x, y + 11, right);
        return YardDraw.cost(f, open, cost, x, y + 23, across, right, mx, my);
    }

    /** How one of the town's vehicles stands, or where a design is from. */
    private String stands(Item i) {
        if (i.of() instanceof WorkshopPayloads.Mine m) {
            String is = Tidepool.tr("vehicle.yard.stands." + m.can().name().toLowerCase(java.util.Locale.ROOT));
            return is + (m.built() > 0 ? " " + Tidepool.tr("vehicle.yard.built_on", m.built()) : "") + (m.plate().isEmpty() ? "" : " " + m.plate());
        }
        if (i.kind() == Kind.PASTED) return Tidepool.tr("vehicle.yard.from_code");
        if (!(i.of() instanceof WorkshopPayloads.Card c)) return "";
        String is = i.kind() == Kind.GARAGE ? Tidepool.tr("vehicle.yard.yours") : c.author().isEmpty() ? Tidepool.tr("vehicle.yard.towns") : Tidepool.tr("vehicle.yard.by", c.author());
        return is + (c.locked() ? " " + Tidepool.tr("vehicle.yard.locked") : "") + (c.built() > 0 ? " " + Tidepool.tr("vehicle.yard.has_built", c.built()) : "");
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

    /** Development screenshots: the tab by this name with its card so far along picked. */
    public void devShow(String name, int card) {
        show(Tab.valueOf(name));
        if (card < shown().size()) pick(shown().get(card));
    }

    /** Development screenshots: the guide to a first vehicle, as a town with none has it. */
    void devFirst() {
        minecraft.setScreen(VehicleEditorScreen.first(open));
    }

    /** Development screenshots: opens the editor with what is picked. */
    public void devChange() {
        if (picked != null) change(picked);
    }
}
