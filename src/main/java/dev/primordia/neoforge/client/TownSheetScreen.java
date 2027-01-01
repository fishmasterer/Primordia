package dev.primordia.neoforge.client;

import dev.primordia.core.civ.TownRules;
import dev.primordia.core.civ.mood.MoodValue;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.sheet.SheetRow;
import dev.primordia.core.civ.sheet.LoopStep;
import dev.primordia.core.civ.sheet.SheetRow.Cause;
import dev.primordia.core.civ.sheet.SheetRow.Kind;
import dev.primordia.core.civ.sheet.StandingWork;
import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.civ.HallDoors;
import dev.primordia.neoforge.civ.SheetTags;
import dev.primordia.neoforge.civ.SheetTags.Shown;
import dev.primordia.neoforge.civ.TownSheets;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.OpenTownHallPayload;
import dev.primordia.neoforge.network.TownHallActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The sheet of a town or a city (docs/town-sheet.md). The player's own town is seen from above, and each of its four numbers hangs over the place
 * it belongs to: the Houses, the Granary, the Hall and a Guard Post. A click on one says why it moves and what can be done about it.
 * Its governor and marshal stand in front, what needs the player is at the top left and the money at the top right. A city is too far off to be
 * seen, so its numbers are a list. The arrows by the name go to the cities the town holds.
 */
public final class TownSheetScreen extends PlaceScreen {
    /** What else can be chosen beside a row's kind. */
    private static final String MONEY = "money", TOWN = "town", RENAME = "rename", WORK = "work", GOVERNOR = "governor", MARSHAL = "marshal", FOCUS = "focus", FIEF = "fief", FOLK = "folk",
            RESHAPE = dev.primordia.neoforge.civ.HallNeeds.RESHAPE;
    private static final int LINE = 13, NEEDS = 2;
    /** The least part of the window's height that the governor and the marshal have, and the most they are enlarged for it. */
    private static final double SEEN = 0.12, ENLARGED = 2;

    private TownSheets.Show data;
    private List<Shown> rows;
    /** What the lines at the bottom are about: a {@link Kind}, one of the words above, or "" for nothing yet. */
    private String picked = "";
    @Nullable private final Screen parent;
    @Nullable private EditBox name;

    private TownSheetScreen(TownSheets.Show data, @Nullable Screen parent) {
        super(Component.translatable("primordia.ui.sheet.title"));
        this.parent = parent;
        take(data);
        picked = home();
        if (sheet().contains("Walk")) walk(1);
        if (!own()) picked = rows.isEmpty() ? "" : rows.get(0).row().kind().name();
    }

    private void take(TownSheets.Show msg) {
        if (data != null && !data.sheet().getCompound("Sites").equals(msg.sheet().getCompound("Sites")) && msg.sheet().contains("Sites")) look = null; // something was built, or taken down
        data = msg;
        bodies.clear();
        for (String who : new String[]{GOVERNOR, MARSHAL}) SheetTags.body(person(who)).ifPresent(b -> bodies.put(who, b));
        rows = SheetTags.rows(msg.sheet());
        msg.hall().ifPresent(h -> TownTabs.at(h.pos()));
    }

    /** From the server: opens the sheet, or shows the open one anew. */
    public static void open(TownSheets.Show msg) {
        Minecraft mc = Minecraft.getInstance();
        String asked = TownTabs.takeAsked();
        if (msg.sheet().contains("Goods") && msg.hall().isPresent()) {
            TownGoodsScreen.open(msg);
            return;
        }
        if (mc.screen instanceof TownSheetScreen s && s.data.hall().isPresent() == msg.hall().isPresent()) {
            boolean same = s.sheet().getString("Id").equals(msg.sheet().getString("Id"));
            s.take(msg);
            if (s.picked.equals(RENAME)) s.picked = TOWN;
            if (s.picked.equals(RESHAPE)) s.picked = s.home();
            // The same number of the next city, so that they can be told apart at a glance. What only the town has is left behind.
            if (!same && (s.own() || s.kind() == null && !(s.picked.equals(FOLK) && s.sheet().contains("Folk")))) s.picked = s.own() ? s.home() : s.rows.isEmpty() ? "" : s.rows.get(0).row().kind().name();
            s.rebuildWidgets();
            return;
        }
        TownSheetScreen s = new TownSheetScreen(msg, msg.hall().isPresent() ? null : mc.screen);
        if (asked.equals(HallDoors.MOOD) && s.own() && s.walk == 0) s.picked = Kind.LOYALTY.name();
        mc.setScreen(s);
    }

    private CompoundTag sheet() {
        return data.sheet();
    }

    private OpenTownHallPayload hall() {
        return data.hall().orElseThrow();
    }

    /** Whether it is the player's own town, and no city. */
    private boolean own() {
        return sheet().getString("Kind").equals("town") && data.hall().isPresent();
    }

    private boolean may() {
        return sheet().getBoolean("May");
    }

    @Nullable
    private Kind kind() {
        for (Kind k : Kind.values()) if (k.name().equals(picked)) return k;
        return null;
    }

    private Optional<Shown> row() {
        return rows.stream().filter(r -> r.row().kind() == kind()).findFirst();
    }

    private void send(int action, String text) {
        data.hall().ifPresent(h -> PacketDistributor.sendToServer(new TownHallActionPayload(h.pos(), action, text)));
    }

    /** Asks for the same sheet as it is now. */
    void again() {
        send(TownHallActionPayload.SHEET, sheet().getString("Id"));
    }

    /** Which stop of the first look round this is: 1 at Income, 2 at Mood, and 0 without one. */
    private int walk;

    private void walk(int stop) {
        walk = stop;
        picked = stop == 1 ? id(LoopStep.INCOME) : Kind.LOYALTY.name();
    }

    /** They have seen it all, or went their own way, which is as good. */
    private void walked() {
        if (walk == 0) return;
        walk = 0;
        if (Minecraft.getInstance().getConnection() != null) send(TownHallActionPayload.WALKED, "");
    }

    @Override
    public void removed() {
        walked();
        super.removed();
    }

    /** One line about the number the view has gone to, and on to the next. */
    private void round(List<Bit> bits, List<FinePress> acts) {
        heading = Tidepool.tr(walk == 1 ? "walk.income" : "walk.mood", Tidepool.money(sheet().getInt("Walk")));
        note(bits, Tidepool.tr(walk == 1 ? "walk.income.how" : "walk.mood.how"));
        main(acts, walk == 1 ? "walk.next" : "walk.done", () -> {
            if (walk == 1) walk(2);
            else walked();
            rebuildWidgets();
        });
    }

    /** While they learn what a town earns by, the other numbers can wait, unless one is falling. */
    private boolean later(double change) { return own() && sheet().getBoolean("Learning") && change >= 0; }

    private void pick(String what) {
        if (!picked.equals(what)) walked();
        if (own() && picked.equals(what) && stepOf(what) != null) { // a second click goes on to where it is done
            if (main != null) main.run();
            return;
        }
        picked = picked.equals(what) && own() ? home() : what;
        rebuildWidgets();
    }

    // ---- the four steps ----------------------------------------------------------------------------------------------

    /** Before a {@link LoopStep}'s name in an id. */
    private static final String STEP_ID = "step:";
    /** How high a step's card is, how wide the arrow after it, and the room for the row of them. */
    private static final int CARD = 26, ARROW = 13, CARDS = 33;
    /** What a second click on the chosen step does: the same as its gold button. */
    @Nullable private Runnable main;
    private boolean steps;

    private CompoundTag loop() { return sheet().getCompound("Loop"); }

    private static String id(LoopStep s) { return STEP_ID + s.name(); }

    @Nullable
    private static LoopStep stepOf(String id) {
        for (LoopStep s : LoopStep.values()) if (id(s).equals(id)) return s;
        return null;
    }

    /** What the town's screen opens on: the step that needs the player most. */
    private String home() { return own() && loop().contains("Next") ? STEP_ID + loop().getString("Next") : ""; }

    private double cardWide() { return Math.floor((w - 2 * EDGE - 3 * ARROW) / 4); }

    private boolean tight() { return w < 560; }

    /** The numbers under a step's name. */
    private String under(LoopStep s) {
        CompoundTag l = loop();
        String end = tight() ? ".short" : "";
        return switch (s) {
            case SPICE -> Tidepool.tr("loop.spice.held" + end, l.getInt("Springs"));
            case INCOME -> tight() ? signed(change()) : Tidepool.tr("sheet.at_dawn", signed(change()));
            case BUILD -> built(l);
            case CITIES -> Tidepool.tr("loop.cities.held" + end, l.getInt("Held"), l.getInt("Cities"));
        };
    }

    private static String icon(LoopStep s) {
        return switch (s) {
            case SPICE -> "spice";
            case INCOME -> "coin";
            case BUILD -> "role_builder";
            case CITIES -> "banner";
        };
    }

    /** The four steps in a row, with an arrow from each to the next. */
    private void cards(Fine f) {
        double wide = cardWide(), x = EDGE, y = wordsAt + 15;
        for (LoopStep s : LoopStep.values()) {
            boolean on = picked.equals(id(s)), hot = spot(x, y, wide, CARD, id(s));
            f.box(x, y, wide, CARD, on ? GOLD : hot ? 0xFFCDBF9F : 0xFF6E5A3C);
            f.box(x + 1, y + 1, wide - 2, CARD - 2, 0xFF3A2A1C);
            f.g.pose().pushPose();
            f.g.pose().translate(x + 4, y + 4, 0);
            f.g.pose().scale(2, 2, 1);
            Tidepool.icon(f.g, icon(s), 0, 0);
            f.g.pose().popPose();
            f.say(Component.literal(Tidepool.fit(font, Tidepool.tr("loop." + s.id()), (int) wide - 29)), x + 26, y + 4, on || hot ? GOLD : WHITE, 0);
            int colour = s != LoopStep.INCOME ? SOFT : change() > 0 ? GOOD : change() < 0 ? BAD : SOFT;
            f.say(Component.literal(Tidepool.fit(font, under(s), (int) wide - 29)), x + 26, y + 14, colour, 0);
            x += wide;
            if (s != LoopStep.CITIES) f.say(Component.literal("\u2192"), x + ARROW / 2.0, y + 9, GOLD, 0.5);
            x += ARROW;
        }
    }

    /** The kind of vehicle the town has most of, land before the others, and how many of those it may have: each kind has a limit of its own. */
    private String built(CompoundTag loop) {
        int[] most = null;
        VehiclePart.Domain kind = null;
        for (VehiclePart.Domain d : FleetRules.KINDS) {
            int[] n = loop.getCompound("Kinds").getIntArray(d.name());
            if (n.length != 2 || most != null && n[0] <= most[0]) continue;
            most = n;
            kind = d;
        }
        if (kind == null) return Tidepool.tr(tight() ? "loop.build.any.short" : "loop.build.any", loop.getInt("Vehicles"));
        return tight() ? of(most) : Tidepool.tr("loop.kind." + kind.name().toLowerCase(Locale.ROOT), of(most));
    }

    private static String of(int[] n) { return n[1] < 0 ? Tidepool.number(n[0]) : Tidepool.tr("sheet.of", n[0], n[1]); }

    /** How many vehicles there are of each kind, and may be: "3 of 12 on land". */
    private List<String> kinds() {
        CompoundTag all = loop().getCompound("Kinds");
        List<String> out = new ArrayList<>();
        for (VehiclePart.Domain d : FleetRules.KINDS) {
            int[] n = all.getIntArray(d.name());
            if (n.length == 2) out.add(Tidepool.tr("loop.kind." + d.name().toLowerCase(Locale.ROOT), of(n)));
        }
        return out;
    }

    /** What to do next about a step, and the way to it, in gold. */
    private void advise(LoopStep s, List<Bit> bits, List<FinePress> acts) {
        CompoundTag l = loop();
        String say = l.getString("Say" + s.name()), city = l.getString("City");
        heading = Tidepool.tr("loop.say." + say, city);
        note(bits, Tidepool.tr(s == LoopStep.CITIES && later(0) && !l.contains("CityId") ? "walk.later" : "loop.how." + say, city));
        switch (s) {
            case SPICE -> main(acts, "loop.go.atlas", () -> TownTabs.go(HallDoors.ATLAS));
            case INCOME -> {
                acts.add(FinePress.plaque(Tidepool.tr("loop.go.money"), () -> pick(MONEY)));
                main(acts, "loop.go.plan", () -> TownTabs.go(HallDoors.PLANNER));
            }
            case BUILD -> {
                for (String kind : kinds()) bits.add(bits.size() - 1, new Bit(kind, WHITE, "", 0, List.of(), false));
                acts.add(FinePress.plaque(Tidepool.tr("loop.go.work"), () -> pick(WORK)));
                if (say.equals("build.yard")) main(acts, "loop.go.plan", () -> TownTabs.go(HallDoors.PLANNER));
                else main(acts, "loop.go.vehicles", () -> TownTabs.go(HallDoors.VEHICLES));
            }
            case CITIES -> {
                for (String way : List.of("force", "sway", "trade")) if (l.getCompound("Ways").contains(way)) {
                    String how = l.getCompound("Ways").getString(way);
                    bits.add(bits.size() - 1, new Bit(Tidepool.tr("loop.tag.cities." + way + "." + how), how.equals("open") ? GOOD : how.equals("half") ? GOLD : SOFT, "", 0, List.of(), false));
                }
                acts.add(FinePress.plaque(TownTabs.pageLabel(HallDoors.WAR_MAP), () -> TownTabs.go(HallDoors.WAR_MAP)));
                if (!l.contains("CityId")) {
                    main(acts, "loop.go.atlas", () -> TownTabs.go(HallDoors.ATLAS));
                    return;
                }
                BlockPos at = BlockPos.of(l.getLong("CityAt"));
                acts.add(FinePress.plaque(Tidepool.tr(WayMark.on(city, at) ? "tribe_camp.unmark" : "tribe_camp.mark"), () -> {
                    WayMark.toggle(city, l.getString("CityDim"), at);
                    rebuildWidgets();
                }));
                main(acts, "loop.go.city", () -> send(TownHallActionPayload.SHEET, l.getString("CityId")));
            }
        }
    }

    private void main(List<FinePress> acts, String key, Runnable press) {
        main = press;
        acts.add(FinePress.gold(Tidepool.tr(key, loop().getString("City")), press));
    }

    /** What a step says over its place in the town, or "" for nothing: what it is, and what it gives. */
    private String[] over(LoopStep s) {
        CompoundTag l = loop();
        String[] none = {"", ""};
        return switch (s) {
            case SPICE -> l.getInt("Springs") == 0 ? none : new String[]{Tidepool.tr("loop.tag.spice", l.getInt("Springs")), Tidepool.tr("sheet.at_dawn", signed(l.getInt("SpringPays")))};
            case INCOME -> l.getInt("Works") == 0 ? none : new String[]{Tidepool.tr("loop.tag.works", l.getInt("Works")), Tidepool.tr("sheet.at_dawn", signed(l.getInt("WorksPay")))};
            case BUILD -> l.getInt("Vehicles") == 0 ? none : new String[]{Tidepool.tr("loop.tag.vehicles", l.getInt("Vehicles")), kinds().isEmpty() ? "" : kinds().getFirst()};
            case CITIES -> l.getString("City").isEmpty() || l.getString("SayCITIES").equals("cities.all") ? none : new String[]{l.getString("City"), Tidepool.tr("loop.tag." + l.getString("SayCITIES"))};
        };
    }

    // ---- the town ----------------------------------------------------------------------------------------------------

    @Nullable private TownLook look;
    /** The bodies of the governor and the marshal. */
    private final Map<String, Genome> bodies = new HashMap<>();
    /** Over which spot each number hangs. */
    private final Map<Kind, Vec3> sites = new EnumMap<>(Kind.class);
    /** The same for the steps. */
    private final Map<LoopStep, Vec3> places = new EnumMap<>(LoopStep.class);

    /** Where a number's building is, if it has one and this game can see it. */
    private Optional<BlockPos> site(Kind k) { return site(k.name()); }

    private Optional<BlockPos> site(String k) {
        CompoundTag all = sheet().getCompound("Sites");
        return all.contains(k) ? Optional.of(BlockPos.of(all.getLong(k))).filter(CampView::here) : Optional.empty();
    }

    /** What a number without a building of its own hangs over: a spot on the square, each its own. */
    private static double[] aside(Kind k) {
        return switch (k) {
            case PEOPLE -> new double[]{-2, -10};
            case FOOD -> new double[]{-7, -6};
            case LOYALTY -> new double[]{0, 0};
            case DEFENDERS -> new double[]{2, 10};
        };
    }

    /** The same for the steps. Wellsprings and cities are far off, so theirs hang at the back of the picture. */
    private static double[] aside(LoopStep s) {
        return switch (s) {
            case SPICE -> new double[]{-16, -9};
            case INCOME -> new double[]{-10, 9};
            case BUILD -> new double[]{-3, 13};
            case CITIES -> new double[]{-22, 5};
        };
    }

    private TownLook find() { return TownLook.find(foot(), java.util.Arrays.stream(Kind.values()).flatMap(k -> site(k).stream()).toList()); }

    @Override
    BlockPos place() { return data.hall().map(OpenTownHallPayload::pos).orElseGet(CampView::ground); }

    @Override
    Set<UUID> people() { return Set.of(); }

    @Override
    void gather() {
        if (!own()) return; // whatever was in view before stays behind the list
        if (look == null) {
            look = find();
            sites.clear();
            for (LoopStep s : LoopStep.values()) {
                double[] by = aside(s);
                places.put(s, site(s.name()).map(TownLook::over).orElseGet(() -> CampView.floor(CampShots.spot(foot(), look.dir(), by[0], by[1])).add(0, 3, 0)));
            }
            for (Kind k : Kind.values()) {
                double[] by = aside(k);
                sites.put(k, site(k).map(TownLook::over).orElseGet(() -> k == Kind.LOYALTY ? TownLook.over(place()) : CampView.floor(CampShots.spot(foot(), look.dir(), by[0], by[1])).add(0, 2, 0)));
            }
        }
        CampView.to(look.shot());
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        double[] eye = look.shot().eye();
        for (String who : new String[]{GOVERNOR, MARSHAL}) {
            CreatureEntity c = made("sheet:" + who, bodies.get(who));
            if (c == null) continue;
            double[] spot = CampShots.spot(foot(), look.dir(), look.out(), 0);
            double far = Math.hypot(eye[1] - spot[1], Math.hypot(eye[0] - spot[0], eye[2] - spot[2])), side = far * 0.16;
            Vec3 feet = CampView.free(CampShots.spot(foot(), look.dir(), look.out(), who.equals(GOVERNOR) ? -side : side), look.dir());
            double wants = SEEN * 2 * far * Math.tan(Math.toRadians(look.shot().fov() / 2)) / Math.max(0.5, size(c));
            stand(cast, now, who, c, feet, eye, c.getScale() * c.getAgeScale() * (float) Math.clamp(wants, 1, ENLARGED));
        }
        cast(cast, now, new HashSet<>(), eye);
        CampView.ghost(List.of());
    }

    // ---- what can be chosen ------------------------------------------------------------------------------------------

    private CompoundTag person(String who) { return sheet().getCompound(who.equals(GOVERNOR) ? "Governor" : "Marshal"); }

    @Override
    int tiles() { return 0; }

    @Override
    Theme theme() { return Theme.CIV; }

    @Override
    List<String> ids() {
        List<String> out = new ArrayList<>();
        if (own() && loop().contains("Next")) for (LoopStep s : LoopStep.values()) out.add(id(s));
        for (Shown r : rows) out.add(r.row().kind().name());
        return out;
    }

    @Override
    String chosen() { return picked; }

    @Override
    void press(String id) { pick(id); }

    @Override
    void step(int by) {
        List<String> all = ids();
        if (all.isEmpty()) return;
        int at = all.indexOf(picked);
        walked();
        picked = all.get(Math.floorMod(at < 0 ? by > 0 ? 0 : -1 : at + by, all.size()));
        rebuildWidgets();
    }

    @Override
    boolean typing() { return name != null && name.isFocused(); }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    // ---- the lines at the bottom -------------------------------------------------------------------------------------

    /** A few words, and a number after them in its own colour; what the mouse over them says. {@code alone} for a sentence, in as many lines as it needs. */
    private record Bit(String text, int colour, String number, int numberColour, List<String> tip, boolean alone) {
        static Bit of(String text, int colour) { return new Bit(text, colour, "", 0, List.of(), true); }

        int wide() { return Tidepool.font().width(text + number); }
    }

    private record Put(Bit bit, double x, double y) {}

    private final List<Put> puts = new ArrayList<>();
    /** How far up the row of words, and the lines about what is chosen, begin. */
    private double wordsAt, textAt;
    private String heading = "", value = "";

    @Override
    double wordsY() { return wordsAt; }

    @Override
    double factsY() { return textAt; }

    @Override
    double shadeY() { return wordsAt - 17; }

    @Override
    void buttons() {
        name = null;
        List<Bit> bits = new ArrayList<>();
        List<FinePress> doors = new ArrayList<>(), acts = new ArrayList<>();
        heading = value = "";
        main = null;
        about(bits, doors, acts);
        boolean narrow = w < 560 || !doors.isEmpty() || picked.equals(RENAME);
        double wide = acts.stream().mapToInt(b -> b.wide() + 9).sum(), room = narrow || acts.isEmpty() ? w - 2 * EDGE : w - 2 * EDGE - wide - 9;
        // Laid out from the bottom up, so that the words are as low as they can be.
        double bottom = h - 9;
        if (!acts.isEmpty()) {
            double x = w - EDGE;
            for (FinePress b : acts.reversed()) {
                x -= addRenderableWidget(b).wide();
                b.at(x, bottom - 11 - (b.bone() ? 3 : 0));
                x -= 9;
            }
            if (narrow) bottom -= 19;
        }
        List<List<FinePress>> lines = flow(doors, w - 2 * EDGE);
        bottom -= lines.size() * LINE;
        for (int i = 0; i < lines.size(); i++) {
            double x = EDGE;
            for (FinePress b : lines.get(i)) x += addRenderableWidget(b).at(x, bottom + i * LINE).wide() + 13;
        }
        puts.clear();
        double x = 0, y = 0;
        List<Bit> split = new ArrayList<>();
        for (Bit b : bits) {
            if (!b.alone()) split.add(b);
            else for (var l : font.getSplitter().splitLines(b.text(), (int) room, Style.EMPTY)) split.add(Bit.of(l.getString().strip(), b.colour()));
        }
        for (Bit b : split) {
            if (x > 0 && (b.alone() || x + b.wide() > room)) {
                x = 0;
                y += 11;
            }
            puts.add(new Put(b, x, y));
            x += b.wide() + 10;
            if (b.alone()) x = room;
        }
        double high = (heading.isEmpty() ? 0 : 12) + (bits.isEmpty() ? 0 : y + 11) + (picked.equals(RENAME) ? 16 : 0);
        textAt = bottom - Math.max(high, narrow ? 0 : 23);
        steps = own() && loop().contains("Next") && !picked.equals(RENAME) && textAt - CARDS - 17 > h * 0.5;
        wordsAt = textAt - 17 - (steps ? CARDS : 0);
        if (picked.equals(RENAME)) typeName();
        pages();
        top();
    }

    /** Words in as many lines as they need. */
    private static List<List<FinePress>> flow(List<FinePress> all, double room) {
        List<List<FinePress>> out = new ArrayList<>();
        double x = 0;
        for (FinePress b : all) {
            if (out.isEmpty() || x + b.wide() > room) {
                out.add(new ArrayList<>());
                x = 0;
            }
            out.getLast().add(b);
            x += b.wide() + 13;
        }
        return out;
    }

    /** The town's other pages, and the way out. */
    private void pages() {
        double x = w - EDGE;
        List<FinePress> right = new ArrayList<>(List.of(FinePress.word(Tidepool.tr("sheet.done"), this::onClose)));
        if (own()) right.add(FinePress.word(Tidepool.tr("sheet.plan"), () -> TownTabs.go(HallDoors.PLANNER)));
        for (FinePress b : right) {
            x -= addRenderableWidget(b).wide();
            b.at(x, wordsY());
            x -= 13;
        }
        if (!own()) {
            if (data.hall().isPresent()) addRenderableWidget(FinePress.word(Tidepool.tr("sheet.grow"), () -> send(TownHallActionPayload.SHEET, ""))).at(EDGE, wordsY());
            return;
        }
        List<FinePress> row = new ArrayList<>();
        for (String page : List.of(HallDoors.CITIZENS, HallDoors.JOBS, HallDoors.GOODS, HallDoors.ARMY)) row.add(door(page));
        row.add(word(Tidepool.tr("sheet.grow"), TOWN));
        words(row, x);
    }

    private FinePress word(String text, String to) { return FinePress.word(text, () -> pick(to)).on(() -> picked.equals(to)); }

    private static FinePress door(String page) { return tip(FinePress.word(TownTabs.pageLabel(page), () -> TownTabs.go(page)), says(Tidepool.tr("sheet.door." + page))); }

    private static Component says(String lines) { return Component.literal(lines.replace('|', '\n')); }

    /** Where the number that is chosen can be changed, the likeliest last and in gold. */
    private static FinePress go(Kind k, String page, boolean gold) {
        String text = Tidepool.tr("sheet.go." + k.id() + "." + page);
        return tip(gold ? FinePress.gold(text, () -> TownTabs.go(page)) : FinePress.plaque(text, () -> TownTabs.go(page)), says(Tidepool.tr("sheet.door." + page)));
    }

    /** Everything about what is chosen: what is said, words that open more, and the buttons. */
    private void about(List<Bit> bits, List<FinePress> doors, List<FinePress> acts) {
        if (walk > 0) {
            round(bits, acts);
            return;
        }
        Kind k = kind();
        if (k != null) row().ifPresent(s -> number(s, bits));
        if (k != null && own()) switch (k) {
            case PEOPLE -> acts.addAll(List.of(go(k, HallDoors.JOBS, false), go(k, HallDoors.CITIZENS, true)));
            case FOOD -> acts.addAll(List.of(go(k, HallDoors.JOBS, false), tip(FinePress.gold(Tidepool.tr("sheet.go.food.goods"), () -> TownGoodsScreen.go("food")), says(Tidepool.tr("sheet.door.goods")))));
            case LOYALTY -> {
                List<Door> all = loyalty();
                for (Door d : all.reversed()) {
                    FinePress b = tip(d == all.getFirst() ? FinePress.gold(d.label(), d.press()) : FinePress.plaque(d.label(), d.press()), says(String.join("|", d.says())));
                    b.active = d.open();
                    acts.add(b);
                }
            }
            case DEFENDERS -> acts.addAll(List.of(go(k, HallDoors.JOBS, false), go(k, HallDoors.ARMY, true)));
        }
        LoopStep step = stepOf(picked);
        if (step != null) advise(step, bits, acts);
        else switch (picked) {
            case "" -> bits.add(Bit.of(Tidepool.tr("sheet.pick"), SOFT));
            case MONEY -> {
                heading = Tidepool.tr("sheet.day");
                value = signed(change());
                for (Cause c : SheetTags.causes(sheet(), "Money")) bits.add(cause(c));
                note(bits, Tidepool.tr("sheet.note.money"));
            }
            case WORK -> work(bits, doors);
            case TOWN -> town(bits, doors, acts);
            case RENAME -> {
                heading = Tidepool.tr("town.rename");
                acts.add(FinePress.word(Tidepool.tr("party.cancel"), () -> pick(TOWN)));
                acts.add(FinePress.gold(Tidepool.tr("town.rename"), () -> send(TownHallActionPayload.RENAME, name.getValue())));
            }
            case RESHAPE -> { // whether the citizens may level the town: what they do, and what they leave alone
                heading = Tidepool.tr("town.reshape");
                bits.add(Bit.of(Tidepool.tr("town.reshape.says"), SOFT));
                FinePress no = FinePress.plaque(Tidepool.tr("town.reshape.no"), () -> send(TownHallActionPayload.RESHAPE, "no")), yes = FinePress.gold(Tidepool.tr("town.reshape.yes"), () -> send(TownHallActionPayload.RESHAPE, "yes"));
                no.active = yes.active = may();
                acts.addAll(List.of(no, yes));
            }
            case GOVERNOR -> {
                CompoundTag who = person(GOVERNOR);
                List<String> all = governor(who);
                heading = all.getFirst();
                value = Tidepool.tr("sheet.hero.governor");
                for (String s : all.subList(1, all.size())) bits.add(new Bit(s.startsWith("+ ") || s.startsWith("- ") ? s.substring(2) : s, s.startsWith("+ ") ? GOOD : s.startsWith("- ") ? BAD : SOFT, "", 0, List.of(), false));
                if (data.hall().isEmpty()) return;
                FinePress b = FinePress.gold(Tidepool.tr("sheet.governor.choose"), () -> HeroPickScreen.askGovernor(who.getUUID("Place")));
                b.active = who.getBoolean("May") && who.getBoolean("Heroes");
                acts.add(b);
            }
            case MARSHAL -> {
                heading = name(person(MARSHAL));
                value = Tidepool.tr("sheet.hero.marshal");
                note(bits, Tidepool.tr("sheet.marshal.tip").replace('|', ' '));
                if (own()) acts.add(FinePress.gold(TownTabs.pageLabel(HallDoors.ARMY), () -> TownTabs.go(HallDoors.ARMY)));
            }
            case FOCUS -> {
                boolean has = sheet().contains("Focus");
                heading = has ? Tidepool.tr("sheet.focus", sheet().getString("Focus")) : Tidepool.tr("sheet.focus.none");
                String does = sheet().getString("Does");
                note(bits, has && !does.isEmpty() ? Character.toUpperCase(does.charAt(0)) + does.substring(1) + "." : Tidepool.tr("sheet.focus.how"));
                if (has && data.hall().isPresent()) acts.add(FinePress.gold(Tidepool.tr("sheet.focus.next"), () -> send(TownHallActionPayload.FOCUS, sheet().getString("Id"))));
            }
            case FIEF -> {
                String given = sheet().getString("Given");
                heading = given.isEmpty() ? Tidepool.tr("sheet.fief.none") : Tidepool.tr("sheet.fief.given", given);
                note(bits, given.isEmpty() ? Tidepool.tr("sheet.fief.how") : Tidepool.tr("sheet.fief.tip", given));
                if (sheet().getBoolean("Gives") && data.hall().isPresent())
                    acts.add(FinePress.gold(Tidepool.tr("sheet.fief.give"), () -> HeroPickScreen.askFief(person(GOVERNOR).getUUID("Place"))));
            }
            case FOLK -> { // how a city's people live, and what they like
                heading = Tidepool.tr("its_people");
                value = PeopleWords.lives(sheet().getCompound("Folk"));
                for (String s : PeopleWords.more(sheet().getCompound("Folk"))) bits.add(new Bit(s, SOFT, "", 0, List.of(), false));
            }
            default -> {}
        }
    }

    private static void note(List<Bit> to, String text) { to.add(Bit.of(text, SOFT)); }

    private Bit cause(Cause c) {
        // A line of the town's mood says under the mouse what makes it, with the town's own numbers.
        List<String> tip = own() && c.key().startsWith(MOOD_LINE) && c.args().size() == 2
                ? List.of(Tidepool.tr("town.mood.tip." + c.key().substring(MOOD_LINE.length()), c.args().toArray()).split("\\|")) : List.of();
        return new Bit(words(c) + (c.n() == 0 ? "" : " "), SOFT, c.n() == 0 ? "" : signed(c.n()), c.n() > 0 ? GOOD : BAD, tip, false);
    }

    /** Why a number moves. */
    private void number(Shown s, List<Bit> bits) {
        SheetRow row = s.row();
        heading = label(row.kind());
        if (!s.word().isEmpty()) {
            value = Tidepool.tr("sheet.rough." + s.word());
            note(bits, Tidepool.tr("sheet.rough"));
            return;
        }
        // A number that moves part of the way each day is explained by where it is heading.
        value = number(s) + ". " + Tidepool.tr("sheet.sub." + s.sub(), s.subN()) + (row.heads() ? ". " + Tidepool.tr("sheet.heading", Tidepool.number((int) Math.round(row.heading()))) : "");
        for (Cause c : row.causes()) bits.add(cause(c));
        String note = s.note().isEmpty() ? "" : Tidepool.tr("sheet.note." + s.note(), s.noteN());
        if (row.kind() == Kind.LOYALTY && own()) {
            var m = hall().mood();
            String unrest = m.unrest().isEmpty() ? "" : Tidepool.tr("town.mood." + m.unrest(), Tidepool.tr("town.mood.want." + m.cause()));
            note = !unrest.isEmpty() ? unrest : m.partying() ? Tidepool.tr("town.mood.partying") : m.pay() == 100 ? note : Tidepool.tr("town.mood.pay", m.pay()) + ". " + note;
        }
        if (row.kind() != Kind.LOYALTY && later(row.change())) note = Tidepool.tr("walk.later");
        if (!note.isEmpty()) note(bits, note);
    }

    /** What a number is called: a town has a Mood, and a city that is held Loyalty. */
    private String label(Kind k) { return Tidepool.tr(k == Kind.LOYALTY && !sheet().getString("Kind").equals("held") ? "loop.mood" : "sheet.row." + k.id()); }

    private static String number(Shown s) {
        String n = Tidepool.number((int) Math.round(s.row().value()));
        return s.row().kind() == Kind.PEOPLE ? Tidepool.tr("sheet.of", n, Tidepool.number((int) s.most())) : n;
    }

    /** What is going up, and what the builders do with nothing to build. */
    private void work(List<Bit> bits, List<FinePress> doors) {
        int idle = sheet().getInt("Idle"), more = Math.max(0, sheet().getInt("Rising") - 1) + sheet().getInt("Planned"), builders = sheet().getInt("Builders");
        StandingWork now = StandingWork.byId(sheet().getString("Work"));
        if (sheet().contains("Building")) {
            heading = Tidepool.tr("sheet.building", sheet().getString("Building"));
            value = Math.round(sheet().getDouble("Progress") * 100) + "%";
            bits.add(Bit.of(sheet().getString("Effect"), SOFT));
            if (!sheet().getString("Waits").isEmpty()) bits.add(Bit.of(Tidepool.tr("sheet.waits"), BAD));
            if (more > 0) bits.add(Bit.of(Tidepool.tr("sheet.after", more), SOFT));
        } else {
            heading = Tidepool.tr("sheet.idle.now");
            if (idle > 0) value = "+" + now.gives(idle);
            bits.add(Bit.of(builders == 0 ? Tidepool.tr("sheet.idle.nobody") : Tidepool.tr("sheet.gives." + now.id(), Math.min(StandingWork.HANDS, idle)), builders == 0 ? BAD : SOFT));
        }
        note(bits, Tidepool.tr("sheet.idle.tip"));
        for (StandingWork k : StandingWork.values()) {
            String tip = Tidepool.tr("sheet.work." + k.id() + ".tip", k.each, StandingWork.HANDS) + (may() ? "" : "|" + Tidepool.tr("sheet.work.rank"));
            FinePress b = tip(FinePress.word(Tidepool.tr("sheet.work." + k.id()), () -> send(TownHallActionPayload.WORK, k.id())).on(() -> k == now), says(tip));
            b.active = may();
            doors.add(b);
        }
    }

    /** The town itself: its bell, what it grows by, and all of it that is no number. */
    private void town(List<Bit> bits, List<FinePress> doors, List<FinePress> acts) {
        var all = hall();
        heading = all.checks().isEmpty() ? Tidepool.tr("town.top_level") : Tidepool.tr("sheet.bell", all.level() + 1);
        for (var c : all.checks()) bits.add(new Bit(c.label(), c.met() ? GOOD : BAD, "", 0, List.of(), false));
        if (!all.nextSize().isEmpty()) note(bits, all.growth().isEmpty() ? all.nextSize() : Tidepool.tr("sheet.next", all.nextSize(), all.growth().stream().map(OpenTownHallPayload.Check::label).collect(Collectors.joining(", "))));
        for (String line : all.city().split("\n")) {
            String[] f = line.split("\t", 3);
            if (f.length == 3) bits.add(new Bit(f[1], WHITE, "", 0, List.of((f[2].startsWith("@") ? Tidepool.tr("town.tip." + f[2].substring(1)) : f[2]).split("\\|")), false));
        }
        bits.add(new Bit(all.style(), WHITE, "", 0, List.of(Tidepool.tr("town.style_tip"), all.perk()), false));
        if (!all.checks().isEmpty()) {
            FinePress ring = FinePress.gold(Tidepool.tr("sheet.ring"), () -> send(TownHallActionPayload.RING, ""));
            ring.active = all.checks().stream().allMatch(OpenTownHallPayload.Check::met);
            acts.add(ring);
        }
        for (String who : new String[]{GOVERNOR, MARSHAL}) if (!person(who).contains("Body")) doors.add(word(Tidepool.tr(who.equals(GOVERNOR) ? "sheet.no_governor" : "sheet.no_marshal"), who));
        doors.add(door(HallDoors.LOOK));
        FinePress rename = tip(word(Tidepool.tr("town.rename"), RENAME), says(Tidepool.tr("sheet.door.rename"))), plan = tip(FinePress.word(Tidepool.tr("town.take_blueprint"), () -> send(TownHallActionPayload.BLUEPRINT, "")), says(Tidepool.tr("sheet.door.blueprint")));
        rename.active = sheet().getBoolean("Leads");
        plan.active = may();
        doors.addAll(List.of(rename, plan));
        if (sheet().getBoolean("Reshape")) doors.add(tip(word(Tidepool.tr("town.reshape"), RESHAPE), says(Tidepool.tr("town.reshape.tip"))));
        for (String page : List.of(HallDoors.PLAYERS, HallDoors.ITEMS, HallDoors.VEHICLES, HallDoors.TOWNS, HallDoors.TRIBE, HallDoors.NEST, HallDoors.CREATURES, HallDoors.NESTS)) doors.add(door(page));
    }

    private void typeName() {
        double unit = 1 / Fine.from(1);
        name = addRenderableWidget(new EditBox(font, (int) (EDGE * unit), (int) ((textAt + 13) * unit), (int) (Math.min(170, w / 2) * unit), 16, Component.literal(Tidepool.tr("town.name"))));
        name.setMaxLength(TownRules.MAX_NAME);
        name.setValue(hall().name());
        setInitialFocus(name);
    }

    /** Something that can be done about loyalty, and what it says. */
    private record Door(String label, List<String> says, boolean open, Runnable press) {}

    private List<Door> loyalty() {
        var m = hall().mood();
        List<Door> out = new ArrayList<>();
        String party = !m.may() ? Tidepool.tr("town.mood.tip_rank") : m.unrest().equals("riot") ? Tidepool.tr("town.mood.tip_riot") : m.partyWait() > 0 ? Tidepool.tr("town.mood.tip_wait", m.partyWait())
                : Tidepool.tr("town.mood.tip_party", m.partyFood(), Tidepool.money(m.partyPrice()), MoodValue.PARTY_GAP.whole());
        out.add(new Door(Tidepool.tr("sheet.party"), List.of(party.split("\\|")), m.may() && m.partyWait() == 0 && !m.unrest().equals("riot"), () -> send(TownHallActionPayload.PARTY, "")));
        if (m.unrest().equals("protest"))
            out.add(new Door(Tidepool.tr("town.mood.promise_it"), List.of(Tidepool.tr("town.mood.tip_promise").split("\\|")), m.may(), () -> send(TownHallActionPayload.PROMISE, "")));
        if (m.rows().stream().anyMatch(r -> r.source().equals("anthem")))
            out.add(new Door(Tidepool.tr("town.anthem"), List.of(Tidepool.tr("town.anthem")), true, () -> send(TownHallActionPayload.ANTHEM, "")));
        return out;
    }

    // ---- the lines at the top ----------------------------------------------------------------------------------------

    private String title() { return Tidepool.fitTitle(font, sheet().getString("Name"), (int) (w * 0.5)); }

    /** How far down the lines on each side of the top go, and how far in, so that the numbers keep off them. */
    private double leftDown, rightDown, leftIn, rightIn;

    private FinePress left(FinePress b) {
        addRenderableWidget(b).at(EDGE, leftDown);
        leftIn = Math.max(leftIn, EDGE + b.wide());
        leftDown += LINE;
        return b;
    }

    private void right(FinePress b) {
        addRenderableWidget(b).at(w - EDGE - b.wide(), rightDown);
        rightIn = Math.max(rightIn, EDGE + b.wide());
        rightDown += LINE;
    }

    private void top() {
        double x = EDGE + font.width(Tidepool.title(title())) + 10;
        List<CompoundTag> all = sheet().getList("Places", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
        if (all.size() > 1 && data.hall().isPresent()) {
            int at = 0;
            for (int i = 0; i < all.size(); i++) if (all.get(i).getString("Id").equals(sheet().getString("Id"))) at = i;
            for (int by : new int[]{-1, 1}) {
                CompoundTag to = all.get(Math.floorMod(at + by, all.size()));
                FinePress b = tip(FinePress.word(by < 0 ? "<" : ">", () -> send(TownHallActionPayload.SHEET, to.getString("Id"))), Component.literal(to.getString("Name")));
                x += addRenderableWidget(b).at(x, titleY()).wide() + 9;
            }
        }
        leftIn = x;
        leftDown = titleY() + 15 + LINE;
        rightDown = titleY();
        rightIn = 0;
        if (own()) {
            if (loop().contains("Raid")) left(FinePress.word(Tidepool.fit(font, loop().getString("Raid"), (int) (w - 2 * EDGE - 110)), () -> TownTabs.go(HallDoors.WAR_MAP)).colour(BAD));
            if (loop().contains("Rival")) left(FinePress.word(Tidepool.fit(font, Tidepool.tr("loop.rival." + loop().getString("RivalBar"), loop().getString("Rival"), loop().getString("RivalAt")), (int) (w - 2 * EDGE - 110)), () -> TownTabs.go(HallDoors.ATLAS)).colour(BAD));
            if (hall().offers() > 0) left(FinePress.word(Tidepool.tr("town.offers", hall().offers()), () -> TownTabs.go(HallDoors.OFFERS)));
            for (Need n : todo()) {
                String fit = Tidepool.fit(font, n.says(), (int) (w - 2 * EDGE - 110));
                FinePress b = left(FinePress.word(fit, () -> {
                    if (n.page().equals(HallDoors.OVERVIEW)) pick(TOWN);
                    else if (n.page().equals(RESHAPE)) pick(RESHAPE);
                    else if (n.page().equals(HallDoors.MOOD)) pick(Kind.LOYALTY.name());
                    else TownTabs.go(n.page());
                }));
                if (n.page().equals(HallDoors.MOOD)) b.colour(BAD);
                if (!fit.equals(n.says())) tip(b, Component.literal(n.says()));
            }
            right(tip(FinePress.word(Tidepool.tr("sheet.fund") + " " + Tidepool.money(sheet().getInt("Fund")), () -> MoneyScreen.askFund(this)), says(Tidepool.tr("sheet.fund.tip"))));
            right(tip(word(Tidepool.tr("sheet.at_dawn", signed(change())), MONEY), says(Tidepool.tr("sheet.day.tip"))));
            return;
        }
        // A city: its five numbers are a list, as it is too far off to be seen.
        leftDown += LINE;
        if (sheet().contains("Held")) leftDown += LINE;
        leftDown += 4;
        for (Shown s : rows) left(word(s.word().isEmpty() ? label(s.row().kind()) + " " + number(s) : label(s.row().kind()), s.row().kind().name()));
        if (sheet().contains("Folk")) left(word(Tidepool.tr("its_people"), FOLK));
        if (sheet().contains("Governor")) {
            String who = person(GOVERNOR).getString("Name");
            rightDown += sheet().contains("Pays") ? LINE : 0;
            right(word(who.isEmpty() ? Tidepool.tr("sheet.no_governor") : Tidepool.tr("sheet.hero.governor") + " " + who, GOVERNOR));
            right(word(sheet().contains("Focus") ? Tidepool.tr("sheet.focus", sheet().getString("Focus")) : Tidepool.tr("sheet.focus.none"), FOCUS));
            String given = sheet().getString("Given");
            if (!given.isEmpty() || sheet().getBoolean("Gives")) right(word(given.isEmpty() ? Tidepool.tr("sheet.fief.none") : Tidepool.tr("sheet.fief.given", given), FIEF));
        }
    }

    /** Something that needs the player: the page that settles it, and what it says. */
    private record Need(String page, String says) {}

    /** What needs the player, the most pressing first. A welcome goes once its page has been opened. */
    private List<Need> todo() {
        List<Need> out = new ArrayList<>();
        for (String line : hall().needs()) {
            String[] f = line.split("\\|", 3);
            if (f.length < 3 || f[1].startsWith("town.needs.welcome.") && TownTabs.seen(f[0])) continue;
            out.add(new Need(f[0], f[2].isEmpty() ? Tidepool.tr(f[1]) : Tidepool.tr(f[1], f[2])));
            if (out.size() == NEEDS) break;
        }
        return out;
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override
    boolean words(double x, double y, double wide) { return false; } // the numbers are kept off the page's words where they are placed

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        // A city is far off: behind its list is the town it was opened from, or nothing, never what the player happens to look at.
        if (!own()) f.box(0, 0, w, h, CampView.on() ? 0xA0120B08 : 0xFF1E1510);
        f.say(Tidepool.title(title()), EDGE, titleY(), WHITE, 0);
        double y = titleY() + 15;
        if (own()) {
            line(f, Tidepool.tr("sheet.size", hall().size(), hall().level()) + (loop().getInt("Cities") == 0 ? "" : ". " + Tidepool.tr("loop.hold", loop().getInt("Held"), loop().getInt("Cities"))), EDGE, y, w * 0.6, SOFT);
            for (Standing s : standing) {
                body(s, s.id());
                tag(s.feet().add(0, s.tall() + 0.2, 0), name(person(s.id())), WHITE, Tidepool.tr("sheet.hero." + s.id()), SOFT, picked.equals(s.id()), s.id());
            }
            for (Shown s : rows) hang(s);
            for (LoopStep s : LoopStep.values()) hang(s);
            if (steps) cards(f);
        } else city(f, y);
        if (!heading.isEmpty()) {
            f.say(Component.literal(heading), EDGE, textAt, GOLD, 0);
            line(f, value, EDGE + font.width(heading) + 8, textAt, w - 2 * EDGE - font.width(heading) - 8, WHITE);
        }
        double from = textAt + (heading.isEmpty() ? 0 : 12);
        for (Put p : puts) {
            Bit b = p.bit();
            double x = EDGE + p.x(), at = from + p.y();
            f.say(Component.literal(b.text()), x, at, b.colour(), 0);
            if (!b.number().isEmpty()) f.say(Component.literal(b.number()), x + font.width(b.text()), at, b.numberColour(), 0);
            if (!b.tip().isEmpty() && mx >= x && mx < x + b.wide() && my >= at - 1 && my < at + 10) tip = b.tip();
        }
    }

    /** What stands at the top about a city, and what the next day does to each number of its list. */
    private void city(Fine f, double y) {
        line(f, Tidepool.tr("sheet.size", sheet().getString("Size"), sheet().getInt("Level")), EDGE, y, w * 0.5, SOFT);
        line(f, Tidepool.tr("sheet.city.ways") + ": " + sheet().getString("Ways"), EDGE, y += LINE, w * 0.5, SOFT);
        if (sheet().contains("Held")) {
            String trouble = sheet().getString("Trouble");
            line(f, Tidepool.tr(sheet().getBoolean("Castle") ? "sheet.held.castle" : "sheet.held", sheet().getString("Held")) + ". " + (trouble.isEmpty() ? Tidepool.tr("sheet.held.quiet") : trouble), EDGE, y += LINE, w - 2 * EDGE, trouble.isEmpty() ? SOFT : BAD);
        }
        if (sheet().contains("Pays")) f.say(Component.literal(Tidepool.tr("sheet.city.pays") + " " + Tidepool.money(sheet().getInt("Pays"))), w - EDGE, titleY(), WHITE, 1);
        y += LINE + 4;
        boolean folk = sheet().contains("Folk");
        double x = EDGE + Math.max(folk ? font.width(Tidepool.tr("its_people")) : 0, rows.stream().mapToInt(s -> font.width(label(s.row().kind()) + " " + number(s))).max().orElse(0)) + 12;
        for (Shown s : rows) {
            boolean rough = !s.word().isEmpty();
            String says = rough ? Tidepool.tr("sheet.rough." + s.word()) : under(s);
            f.say(Component.literal(says), x, y, rough ? SOFT : moves(s), 0);
            y += LINE;
        }
        if (folk) line(f, PeopleWords.lives(sheet().getCompound("Folk")), x, y, w - EDGE - x, SOFT);
    }

    /** What the next day does to a number, or how it stands when nothing moves it. */
    private static String under(Shown s) {
        double n = s.row().change();
        return Math.abs(n) < 0.05 ? Tidepool.tr("sheet.sub." + s.sub(), s.subN()) : Tidepool.tr("sheet.at_dawn", signed(n));
    }

    private static int moves(Shown s) {
        double n = s.row().change();
        return n < -0.05 || colour(s) == BAD ? BAD : n > 0.05 ? GOOD : SOFT;
    }

    /** A number over its place in the town. One whose place is out of the picture, or under the words at the top, stays beside them. */
    private void hang(Shown s) {
        Vec3 at = sites.get(s.row().kind());
        double[] on = at == null ? null : on(at);
        if (on == null) return;
        boolean mood = s.row().kind() == Kind.LOYALTY;
        String id = s.row().kind().name(), line = label(s.row().kind()) + (mood ? "" : " " + number(s)), under = mood ? Tidepool.tr("sheet.sub." + s.sub(), s.subN()) : under(s);
        hang(on, line, WHITE, under, mood ? colour(s) : moves(s), id, mood ? TownMood.lit(s.row().value()) : -1);
        if (site(s.row().kind()).isPresent() || s.row().kind() == Kind.LOYALTY) thing(at.add(0, -3, 0), 5, id);
    }

    /** A step over its place in the town, if it has something to say there. */
    private void hang(LoopStep s) {
        Vec3 at = places.get(s);
        double[] on = at == null ? null : on(at);
        String[] says = over(s);
        if (on == null || says[0].isEmpty()) return;
        boolean city = s == LoopStep.CITIES, good = city ? loop().getString("SayCITIES").contains("open") : s != LoopStep.BUILD;
        hang(on, says[0], city ? GOLD : WHITE, says[1], good ? GOOD : SOFT, id(s), -1);
        if (site(s.name()).isPresent()) thing(at.add(0, -3, 0), 5, id(s));
    }

    /** A name there, but in the window and clear of the lines at the top. */
    private void hang(double[] on, String line, int colour, String under, int underColour, String id, int five) {
        double half = Math.max(font.width(line), font.width(under) + (five < 0 ? 0 : 29)) / 2.0 + 6, x = Math.clamp(on[0] * w, EDGE + half, w - EDGE - half), y = Math.clamp(on[1] * h, 50, Math.max(50, low() - 30));
        if (x - half < leftIn + 4) y = Math.max(y, leftDown + 26);
        if (x + half > w - rightIn - 4) y = Math.max(y, rightDown + 26);
        tagAt(x, y, line, colour, under, underColour, picked.equals(id), id, five);
    }

    private static String name(CompoundTag who) {
        return who.getString("Name").isEmpty() ? Tidepool.tr("sheet.nobody") : who.getString("Name");
    }

    /** What the hero who governs gives the place, and what a click does. */
    private List<String> governor(CompoundTag who) {
        List<String> out = new ArrayList<>(List.of(name(who), Tidepool.tr(own() ? "sheet.governor.tip" : "sheet.governor.tip.city")));
        int loyalty = who.getInt("Loyalty"), income = who.getInt("Income");
        if (loyalty > 0) out.add("+ " + Tidepool.tr(own() ? "sheet.governor.loyalty" : "sheet.governor.loyalty.city", loyalty));
        if (income > 0) out.add("+ " + Tidepool.tr("sheet.governor.income", income));
        if (!who.getBoolean("Calm")) out.add("- " + Tidepool.tr("sheet.governor.unrest"));
        else if (!who.getString("Name").isEmpty() && loyalty == 0 && income == 0) out.add(Tidepool.tr("sheet.governor.nothing"));
        if (data.hall().isPresent())
            out.add(!who.getBoolean("May") ? "- " + Tidepool.tr("sheet.governor.rank") : !who.getBoolean("Heroes") ? "- " + Tidepool.tr("sheet.governor.no_heroes") : Tidepool.tr("sheet.governor.pick"));
        return out;
    }

    private static int colour(Shown s) {
        double part = s.most() <= 0 ? 1 : s.row().value() / s.most();
        return switch (s.row().kind()) {
            case LOYALTY -> part < 0.35 ? BAD : part < 0.5 ? GOLD : GOOD;
            case FOOD -> s.subN() < 1 ? BAD : GOOD;
            case DEFENDERS -> s.sub().endsWith("fall") ? BAD : SOFT;
            default -> SOFT;
        };
    }

    /** A change as it is shown: whole, or with one digit behind the point where it is less than one. */
    static String signed(double n) {
        double a = Math.abs(n);
        if (a < 0.05) return "0";
        String s = a < 0.95 ? String.format(Locale.ROOT, "%.1f", a) : Tidepool.number((int) Math.round(a));
        return (n > 0 ? "+" : "-") + s;
    }

    private static final String MOOD_LINE = "loyalty.";

    static String words(Cause c) {
        String mood = c.key().startsWith(MOOD_LINE) && !c.key().equals("loyalty.always") ? c.key().substring(MOOD_LINE.length()) : "";
        return mood.isEmpty() ? Tidepool.tr("sheet.cause." + c.key(), c.args().toArray()) : Tidepool.tr("town.mood.row." + mood);
    }

    /** What the day's money adds up to. */
    private double change() {
        return SheetTags.causes(sheet(), "Money").stream().mapToDouble(Cause::n).sum();
    }

    // ---- for pictures ------------------------------------------------------------------------------------------------

    /** Chooses a number or a word as a click would. */
    static void show(String what) {
        if (Minecraft.getInstance().screen instanceof TownSheetScreen s) {
            s.picked = what;
            s.rebuildWidgets();
        }
    }
}
