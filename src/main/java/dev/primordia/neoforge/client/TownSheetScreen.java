package dev.primordia.neoforge.client;

import dev.primordia.core.civ.TownRules;
import dev.primordia.core.civ.mood.MoodValue;
import dev.primordia.core.civ.sheet.SheetRow;
import dev.primordia.core.civ.sheet.SheetRow.Cause;
import dev.primordia.core.civ.sheet.SheetRow.Kind;
import dev.primordia.core.civ.sheet.StandingWork;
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
import net.minecraft.world.level.levelgen.Heightmap;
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
import java.util.stream.Stream;

/**
 * The sheet of a town or a city (docs/town-sheet.md). The player's own town is seen from above, and each of its five numbers hangs over the place
 * it belongs to: the Houses, the Granary, the Hall, a Guard Post and the Barracks. A click on one says why it moves and what can be done about it.
 * Its governor and marshal stand in front, what needs the player is at the top left and the money at the top right. A city is too far off to be
 * seen, so its numbers are a list. The arrows by the name go to the cities the town holds.
 */
public final class TownSheetScreen extends PlaceScreen {
    /** What else can be chosen beside a row's kind. */
    private static final String MONEY = "money", TOWN = "town", RENAME = "rename", WORK = "work", GOVERNOR = "governor", MARSHAL = "marshal", FOCUS = "focus", FIEF = "fief",
            RESHAPE = dev.primordia.neoforge.civ.HallNeeds.RESHAPE;
    private static final int LINE = 13, NEEDS = 4;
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
        if (mc.screen instanceof TownSheetScreen s && s.data.hall().isPresent() == msg.hall().isPresent()) {
            boolean same = s.sheet().getString("Id").equals(msg.sheet().getString("Id"));
            s.take(msg);
            if (s.picked.equals(RENAME)) s.picked = TOWN;
            if (s.picked.equals(RESHAPE)) s.picked = "";
            // The same number of the next city, so that they can be told apart at a glance. What only the town has is left behind.
            if (!same && s.kind() == null) s.picked = s.own() || s.rows.isEmpty() ? "" : s.rows.get(0).row().kind().name();
            s.rebuildWidgets();
            return;
        }
        TownSheetScreen s = new TownSheetScreen(msg, msg.hall().isPresent() ? null : mc.screen);
        if (asked.equals(HallDoors.MOOD) && s.own()) s.picked = Kind.LOYALTY.name();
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

    private void pick(String what) {
        picked = picked.equals(what) && own() ? "" : what;
        rebuildWidgets();
    }

    // ---- the town ----------------------------------------------------------------------------------------------------

    /** Where the view of the town stands, the way to it from the middle, and how far off the governor and the marshal are. */
    private record Look(CampShots.Shot shot, double[] dir, double out) {}

    @Nullable private Look look;
    /** The bodies of the governor and the marshal. */
    private final Map<String, Genome> bodies = new HashMap<>();
    /** Over which spot each number hangs. */
    private final Map<Kind, Vec3> sites = new EnumMap<>(Kind.class);

    /** Where a number's building is, if it has one and this game can see it. */
    private Optional<BlockPos> site(Kind k) {
        CompoundTag all = sheet().getCompound("Sites");
        return all.contains(k.name()) ? Optional.of(BlockPos.of(all.getLong(k.name()))).filter(minecraft.level::hasChunkAt) : Optional.empty();
    }

    /** What a number without a building of its own hangs over: a spot on the square, each its own. */
    private static double[] aside(Kind k) {
        return switch (k) {
            case PEOPLE -> new double[]{-2, -10};
            case FOOD -> new double[]{-7, -6};
            case LOYALTY -> new double[]{0, 0};
            case SECURITY -> new double[]{2, 10};
            case MILITIA -> new double[]{-7, 6};
        };
    }

    private Look find() {
        double[] middle = foot();
        double reach = 12;
        List<Vec3> see = new ArrayList<>();
        for (Kind k : Kind.values()) {
            Optional<BlockPos> at = site(k);
            if (at.isEmpty()) continue;
            reach = Math.max(reach, Math.hypot(at.get().getX() - middle[0], at.get().getZ() - middle[2]) + 5);
            see.add(over(at.get()));
        }
        for (int x = -6; x <= 6; x += 4) for (int z = -6; z <= 6; z += 4) see.add(CampView.floor(new double[]{middle[0] + x, middle[1], middle[2] + z}).add(0, 0.8, 0));
        double[] first = CampShots.dir(0, 0, 0, 0, minecraft.player.getYRot());
        Look best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (int eighths : new int[]{0, 1, -1, 2, -2, 3, -3, 4}) for (double lift : CampShots.STREET_LIFTS) {
            double[] dir = CampShots.turned(first, eighths);
            CampShots.Shot s = CampShots.lifted(CampShots.over(middle, dir, reach), lift);
            double good = CampView.shows(s, see) - CampShots.trouble(eighths, lift, 0), high = s.eye()[1] - middle[1];
            if (good <= most) continue;
            most = good;
            best = new Look(s, dir, Math.hypot(s.eye()[0] - middle[0], s.eye()[2] - middle[2]) - 0.62 * high);
        }
        return best;
    }

    /** Just over the roof of whatever stands there. */
    private Vec3 over(BlockPos at) {
        return new Vec3(at.getX() + 0.5, Math.max(at.getY() + 2, minecraft.level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ())) + 0.8, at.getZ() + 0.5);
    }

    @Override
    BlockPos place() { return data.hall().map(OpenTownHallPayload::pos).orElseGet(() -> minecraft.player.blockPosition()); }

    @Override
    Set<UUID> people() { return Set.of(); }

    @Override
    void gather() {
        if (!own()) return; // whatever was in view before stays behind the list
        if (look == null) {
            look = find();
            sites.clear();
            for (Kind k : Kind.values()) {
                double[] by = aside(k);
                sites.put(k, site(k).map(this::over).orElseGet(() -> k == Kind.LOYALTY ? over(place()) : CampView.floor(CampShots.spot(foot(), look.dir(), by[0], by[1])).add(0, 2, 0)));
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
    List<String> ids() { return rows.stream().map(r -> r.row().kind().name()).toList(); }

    @Override
    String chosen() { return picked; }

    @Override
    void press(String id) { pick(id); }

    @Override
    void step(int by) {
        List<String> all = ids();
        if (all.isEmpty()) return;
        int at = all.indexOf(picked);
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
    void buttons() {
        name = null;
        List<Bit> bits = new ArrayList<>();
        List<FinePress> doors = new ArrayList<>(), acts = new ArrayList<>();
        heading = value = "";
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
        wordsAt = textAt - 17;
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
        if (!own()) return;
        List<FinePress> row = new ArrayList<>();
        for (String page : List.of(HallDoors.CITIZENS, HallDoors.JOBS, HallDoors.GOODS, HallDoors.ARMY, HallDoors.WAR_MAP)) row.add(door(page));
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
        Kind k = kind();
        if (k != null) row().ifPresent(s -> number(s, bits));
        if (k != null && own()) switch (k) {
            case PEOPLE -> acts.addAll(List.of(go(k, HallDoors.JOBS, false), go(k, HallDoors.CITIZENS, true)));
            case FOOD -> acts.addAll(List.of(go(k, HallDoors.JOBS, false), go(k, HallDoors.GOODS, true)));
            case LOYALTY -> {
                List<Door> all = loyalty();
                for (Door d : all.reversed()) {
                    FinePress b = tip(d == all.getFirst() ? FinePress.gold(d.label(), d.press()) : FinePress.plaque(d.label(), d.press()), says(String.join("|", d.says())));
                    b.active = d.open();
                    acts.add(b);
                }
            }
            case SECURITY -> acts.addAll(List.of(go(k, HallDoors.ARMY, false), go(k, HallDoors.JOBS, true)));
            case MILITIA -> acts.add(go(k, HallDoors.ARMY, true));
        }
        switch (picked) {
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
        heading = Tidepool.tr("sheet.row." + row.kind().id());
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
            note = !unrest.isEmpty() ? unrest : m.partying() ? Tidepool.tr("town.mood.partying") : Tidepool.tr("town.mood.pay", m.pay()) + ". " + note;
        }
        if (!note.isEmpty()) note(bits, note);
    }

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
            if (hall().offers() > 0) left(FinePress.word(Tidepool.tr("town.offers", hall().offers()), () -> TownTabs.go(HallDoors.OFFERS)));
            for (Need n : todo()) {
                String fit = Tidepool.fit(font, n.says(), (int) (w - 2 * EDGE - 110));
                FinePress b = left(FinePress.word(fit, () -> {
                    if (n.page().equals(HallDoors.OVERVIEW)) pick(TOWN);
                    else if (n.page().equals(RESHAPE)) pick(RESHAPE);
                    else if (n.page().equals(HallDoors.MOOD)) pick(Kind.LOYALTY.name());
                    else TownTabs.go(n.page());
                }));
                if (!fit.equals(n.says())) tip(b, Component.literal(n.says()));
            }
            right(tip(FinePress.word(Tidepool.tr("sheet.fund") + " " + Tidepool.money(sheet().getInt("Fund")), () -> MoneyScreen.askFund(this)), says(Tidepool.tr("sheet.fund.tip"))));
            right(tip(word(signed(change()) + " " + Tidepool.tr("sheet.a_day"), MONEY), says(Tidepool.tr("sheet.day.tip"))));
            right(word(sheet().contains("Building") ? Tidepool.tr("sheet.building", sheet().getString("Building")) : Tidepool.tr("sheet.idle.now"), WORK));
            for (String who : new String[]{GOVERNOR, MARSHAL}) if (!person(who).contains("Body")) right(word(Tidepool.tr(who.equals(GOVERNOR) ? "sheet.no_governor" : "sheet.no_marshal"), who));
            return;
        }
        // A city: its five numbers are a list, as it is too far off to be seen.
        leftDown += LINE;
        if (sheet().contains("Held")) leftDown += LINE;
        leftDown += 4;
        for (Shown s : rows) left(word(s.word().isEmpty() ? Tidepool.tr("sheet.row." + s.row().kind().id()) + " " + number(s) : Tidepool.tr("sheet.row." + s.row().kind().id()), s.row().kind().name()));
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
        if (!own()) f.box(0, 0, w, h, 0xA0120B08);
        f.say(Tidepool.title(title()), EDGE, titleY(), WHITE, 0);
        double y = titleY() + 15;
        if (own()) {
            line(f, Tidepool.tr("sheet.size", hall().size(), hall().level()), EDGE, y, w * 0.5, SOFT);
            for (Standing s : standing) {
                body(s, s.id());
                tag(s.feet().add(0, s.tall() + 0.2, 0), name(person(s.id())), WHITE, Tidepool.tr("sheet.hero." + s.id()), SOFT, picked.equals(s.id()), s.id());
            }
            for (Shown s : rows) hang(s);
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
        double x = EDGE + rows.stream().mapToInt(s -> font.width(Tidepool.tr("sheet.row." + s.row().kind().id()) + " " + number(s))).max().orElse(0) + 12;
        for (Shown s : rows) {
            boolean rough = !s.word().isEmpty();
            String says = rough ? Tidepool.tr("sheet.rough." + s.word()) : under(s);
            f.say(Component.literal(says), x, y, rough ? SOFT : moves(s), 0);
            y += LINE;
        }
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
        String id = s.row().kind().name(), line = Tidepool.tr("sheet.row." + s.row().kind().id()) + " " + number(s), under = under(s);
        double half = Math.max(font.width(line), font.width(under)) / 2.0 + 6, x = Math.clamp(on[0] * w, EDGE + half, w - EDGE - half), y = Math.clamp(on[1] * h, 50, Math.max(50, low() - 30));
        if (x - half < leftIn + 4) y = Math.max(y, leftDown + 26);
        if (x + half > w - rightIn - 4) y = Math.max(y, rightDown + 26);
        tagAt(x, y, line, WHITE, under, moves(s), picked.equals(id), id);
        if (site(s.row().kind()).isPresent() || s.row().kind() == Kind.LOYALTY) thing(at.add(0, -3, 0), 5, id);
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
            case LOYALTY, SECURITY -> part < 0.35 ? BAD : part < 0.5 ? GOLD : GOOD;
            case FOOD -> s.subN() < 1 ? BAD : GOOD;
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

    private static String words(Cause c) {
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
