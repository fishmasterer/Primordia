package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.companion.Bond;
import dev.primordia.core.diorama.Daylight;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.nest.Box;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.phone.Finger;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.client.editor.EditorStage;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.client.ui.BeastTile;
import dev.primordia.neoforge.client.ui.BodyStills;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.WorkPips;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.network.CreatureMovePayload;
import dev.primordia.neoforge.network.HeroActionPayload;
import dev.primordia.neoforge.network.NestActionPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static dev.primordia.neoforge.network.OpenCreaturesPayload.NEST;
import static dev.primordia.neoforge.network.OpenCreaturesPayload.PACK;
import static dev.primordia.neoforge.network.OpenCreaturesPayload.STORAGE;

/**
 * The Nest's Creatures tab: the box (Sky, 30 Dec 2026). Everybody in it stands on a card, whole, in the land it comes from: newcomers
 * first, then the ones with a star, then the rest in the order you choose, with plain ones of a kind in one bunch. Whoever is picked
 * stands at the left with all that matters about it and what can be done; your party and those who live here are along the bottom. With a
 * full party you tap who rests. A card can also be dragged to where it should go. The server checks every move and sends the tab again.
 */
public class CreaturesScreen extends Screen implements Slides, Busy {
    private OpenCreaturesPayload view;
    @Nullable private UUID selected;
    /** The kind whose bunch is open, or null for all kinds. */
    @Nullable private String opened;
    /** What the box shows only: a role, {@link #SWIMS}, {@link #GLIDES} or {@link #ALPHAS}; null for all. Kept while the game runs. */
    @Nullable private static String good;
    /** Whether the next one tapped in the party goes to rest, for the picked one to come. */
    private boolean swapping;
    /** The first row of the box shown, and the first of those who live here. */
    private int scroll, homeFrom;
    @Nullable private Row dragging;
    private double pressX, pressY;
    private boolean dragged;
    /** Newcomers looked at while the tab is open: the server has been told. */
    private final Set<UUID> met = new HashSet<>();
    /** The creature on the stage: how far it is turned, whether the mouse is turning it, and when it was put there. */
    private float yaw = 210;
    private boolean turning;
    private long landed;
    @Nullable private EditorStage stage;
    @Nullable private EditorStage.Scene shown;

    /** Everything is laid out in fine pixels. */
    private double w, h;
    private final List<FinePress> pages = new ArrayList<>();
    private final Map<Box.Sort, FinePress> sorts = new java.util.EnumMap<>(Box.Sort.class);
    private FinePress main, toNest, toBox, release, makeHome, hero, grow, back, bunch;
    /** When Release was first pressed, and for which creature: a second press within {@link #CONFIRM_MS} lets it go. */
    private long releaseArmedAt;
    @Nullable private UUID releaseArmedFor;
    private static final int CONFIRM_MS = 4000;

    private static final int EDGE = 9, GAP = 5, NEST_PLACES = 6, WHITE = 0xFFFFFAEA, SOFT = 0xFFD9C9A4, GOLD = 0xFFF0C766;
    private static final String SWIMS = "swims", GLIDES = "glides", ALPHAS = "alpha";
    private static final List<String> GOOD = java.util.stream.Stream.concat(NestRoles.ALL.stream(), java.util.stream.Stream.of(SWIMS, GLIDES, ALPHAS)).toList();

    /** Worked out once for each view: each creature's ratings and what its body can do, and the box as it is ordered. */
    private final Map<UUID, Map<String, NestRoles.Rating>> rated = new HashMap<>();
    private final Map<UUID, Set<String>> able = new HashMap<>();
    @Nullable private List<Box.Tile<Row>> tiles;

    public CreaturesScreen(OpenCreaturesPayload view) {
        super(Component.literal("Creatures"));
        this.view = view;
        for (Row r : view.rows()) if (r.id().equals(asked)) pick(r);
        asked = null;
        if (selected == null) pickFirst();
    }

    /** Whom the screen opens on next. */
    @Nullable private static UUID asked;

    static void meet(UUID id) { asked = id; }

    static void open(OpenCreaturesPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CreaturesScreen s && s.view.pos().equals(msg.pos())) s.refresh(msg);
        else mc.setScreen(new CreaturesScreen(msg));
    }

    private void refresh(OpenCreaturesPayload msg) {
        view = msg;
        rated.clear();
        able.clear();
        tiles = null;
        swapping = false;
        if (opened != null && rows(STORAGE).stream().noneMatch(r -> kind(r).equals(opened))) opened = null;
        if (picked() == null) pickFirst();
        follow();
    }

    /** The first one in the box, or else whoever is with you or lives here. */
    private void pickFirst() {
        selected = null;
        if (!tiles().isEmpty()) stand(tiles().get(0).top());
        else for (int p : new int[]{PACK, NEST, STORAGE}) if (selected == null && !rows(p).isEmpty()) stand(rows(p).get(0));
    }

    private void stand(Row r) {
        if (!r.id().equals(selected)) landed = Util.getMillis();
        selected = r.id();
        yaw = 210;
        releaseArmedFor = null;
        swapping = false;
    }

    /** Puts one on the stage because the player tapped it: a newcomer is one no more, once the tab is opened again. */
    private void pick(Row r) {
        stand(r);
        if (r.fresh() && r.place() == STORAGE && met.add(r.id())) PacketDistributor.sendToServer(new CreatureMovePayload(view.pos(), r.id(), STORAGE, OpenCreaturesPayload.SEEN));
    }

    private List<Row> rows(int of) {
        return view.rows().stream().filter(r -> r.place() == of).toList();
    }

    private static String kind(Row r) {
        return r.genome().map(Genome::name).orElse("");
    }

    // ---- the box -------------------------------------------------------------------------------------------------

    private List<Box.Tile<Row>> tiles() {
        if (tiles != null) return tiles;
        List<Row> box = rows(STORAGE);
        Map<UUID, Integer> came = new HashMap<>();
        for (Row r : box) came.put(r.id(), came.size());
        return tiles = Box.tiles(box, r -> new Box.Card(kind(r), r.name(), r.marks().bond(), r.might(), came.get(r.id()), r.fresh(), r.star(), !r.alpha() && !r.recovers()), sort(),
                r -> (opened == null || kind(r).equals(opened)) && (good == null || goodAt(r, good)), opened == null && bunched());
    }

    private static Box.Sort sort() { return Box.Sort.of(PrimordiaClientConfig.BOX_SORT.get()); }

    private static boolean bunched() { return PrimordiaClientConfig.BOX_BUNCHED.get(); }

    private boolean goodAt(Row r, String at) {
        if (at.equals(ALPHAS)) return r.alpha();
        if (at.equals(SWIMS) || at.equals(GLIDES)) return can(r).contains(at.equals(SWIMS) ? Abilities.SWIM : Abilities.GLIDE);
        NestRoles.Rating rating = ratings(r).get(at);
        return rating != null && rating.pips() > 1;
    }

    private Set<String> can(Row r) {
        return able.computeIfAbsent(r.id(), id -> r.genome().map(g -> Set.copyOf(StatCalculator.profile(g, PartDataLoader.INSTANCE).abilities())).orElse(Set.of()));
    }

    private Map<String, NestRoles.Rating> ratings(Row r) {
        return rated.computeIfAbsent(r.id(), id -> r.ratings());
    }

    /** The box in another order: whoever was picked stays so. */
    private void again() {
        tiles = null;
        scroll = 0;
        follow();
    }

    private void openKind(@Nullable String kind) {
        opened = kind;
        again();
    }

    /** For the pictures ({@link CreaturesShots}). */
    void openFirstBunch() {
        tiles().stream().filter(Box.Tile::bunch).findFirst().ifPresent(t -> {
            pick(t.top());
            openKind(kind(t.top()));
        });
    }

    private int capacity(int of) {
        return switch (of) {
            case PACK -> view.packLimit();
            case NEST -> view.nestCapacity();
            default -> view.storageCapacity();
        };
    }

    @Nullable
    private Row picked() {
        for (Row r : view.rows()) if (r.id().equals(selected)) return r;
        return null;
    }

    private boolean isKin(Row r) {
        return r.place() == NEST && view.shell().kin().contains(r.id());
    }

    // ---- moving --------------------------------------------------------------------------------------------------

    private boolean releaseArmed() {
        return selected != null && selected.equals(releaseArmedFor) && System.currentTimeMillis() - releaseArmedAt < CONFIRM_MS;
    }

    /** Release can't be undone: the first press only arms it, the second lets the creature go. */
    private void pressRelease() {
        Row r = picked();
        if (r == null || !canRelease(r)) return;
        if (!releaseArmed()) {
            releaseArmedAt = System.currentTimeMillis();
            releaseArmedFor = selected;
            return;
        }
        if (!Touch.meant(System.currentTimeMillis() - releaseArmedAt)) return;
        releaseArmedFor = null;
        send(r, OpenCreaturesPayload.WILD, null);
    }

    /** One with a star is never let go: the star has to come off first. */
    private boolean canRelease(Row r) {
        return !view.shell().ship() && r.here() && !r.star() && !isKin(r) && (r.place() != NEST || view.owner());
    }

    private void send(Row r, int to, @Nullable UUID rests) {
        PacketDistributor.sendToServer(new CreatureMovePayload(view.pos(), r.id(), r.place(), to, Optional.ofNullable(rests)));
    }

    private boolean mayGo(Row r, int to) {
        if (!r.here() || r.recovers() || r.place() == to || isKin(r)) return false; // kin live at the camp for good
        return (to != NEST && r.place() != NEST) || view.owner();
    }

    private boolean canMove(Row r, int to) {
        return mayGo(r, to) && rows(to).size() < capacity(to);
    }

    /** Whether it could come along if another one of the party rested. */
    private boolean canSwap(Row r) {
        return mayGo(r, PACK) && !canMove(r, PACK) && rows(PACK).stream().anyMatch(Row::here);
    }

    private void move(Row r, int to) {
        if (canMove(r, to)) send(r, to, null);
    }

    /** The gold button: into the party, or out of it. */
    private void pressMain() {
        Row r = picked();
        if (r == null) return;
        if (r.place() == PACK) move(r, STORAGE);
        else if (canSwap(r)) swapping = !swapping;
        else move(r, PACK);
    }

    private void pressStar(Row r) {
        send(r, OpenCreaturesPayload.STAR, null);
    }

    // ---- layout --------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        w = Fine.from(width);
        h = Fine.from(height);
        NestFrame.camp = view.shell().camp();
        NestFrame.at(view.pos());
        pages.clear();
        for (FinePress b : view.shell().ship() ? shipWords(view.shell().inside()) : NestFrame.words(NestFrame.TAB_CREATURES, view.pos())) pages.add(addRenderableWidget(b));
        main = addRenderableWidget(FinePress.gold("", this::pressMain));
        toNest = addRenderableWidget(FinePress.word(Tidepool.tr(view.shell().ship() ? "creatures.to_ship" : "creatures.to_nest"), () -> withPicked(r -> move(r, NEST))));
        toBox = addRenderableWidget(FinePress.word(Tidepool.tr("creatures.to_storage"), () -> withPicked(r -> move(r, STORAGE))));
        hero = addRenderableWidget(FinePress.word("", () -> withPicked(r -> PacketDistributor.sendToServer(new HeroActionPayload(HeroActionPayload.Action.ASK, r.id(), "")))));
        grow = addRenderableWidget(FinePress.word(Tidepool.tr("creatures.grow"), () -> withPicked(r -> PacketDistributor.sendToServer(new dev.primordia.neoforge.network.GrowPartPayload(r.id(), "")))).colour(GOLD));
        release = addRenderableWidget(FinePress.word("", this::pressRelease));
        makeHome = addRenderableWidget(FinePress.word(Tidepool.tr("nest.make_home"), () -> PacketDistributor.sendToServer(new NestActionPayload(view.pos(), NestActionPayload.MAKE_HOME))));
        for (Box.Sort s : Box.Sort.values()) sorts.put(s, addRenderableWidget(FinePress.word(Tidepool.tr("creatures.sort." + s.id()), () -> {
            PrimordiaClientConfig.BOX_SORT.set(s.id());
            again();
        }).on(() -> sort() == s)));
        bunch = addRenderableWidget(FinePress.word(Tidepool.tr("creatures.bunch"), () -> {
            PrimordiaClientConfig.BOX_BUNCHED.set(!bunched());
            openKind(null);
        }));
        back = addRenderableWidget(FinePress.word(Tidepool.tr("creatures.all_kinds"), () -> openKind(null)).colour(GOLD));
        layout();
        follow();
    }

    /** At a ship the box has one other page, for who is inside: the crew at their jobs. */
    private static List<FinePress> shipWords(boolean inside) {
        List<FinePress> out = new ArrayList<>(List.of(FinePress.word(NestFrame.tabName(NestFrame.TAB_CREATURES), () -> {}).on(() -> true)));
        if (inside) out.add(FinePress.word(Tidepool.tr("voyage.mates.crew"), () -> PacketDistributor.sendToServer(new VoyagePayloads.MateAct("crew", new UUID(0, 0), "", 0))));
        return out;
    }

    private void withPicked(java.util.function.Consumer<Row> what) {
        Row r = picked();
        if (r != null) what.accept(r);
    }

    /** Where what is about the picked creature begins, under the row of the Nest's other pages. */
    private double top() { return 24; }

    /** How wide the left side is, which the picked creature has. */
    private double left() { return Math.clamp(w * 0.3, 128, 246); }

    /** Where the box begins, and how wide it is. */
    private double boxX() { return left() + 8; }

    private double boxWide() { return w - EDGE - boxX(); }

    private int cols() { return Math.max(2, (int) ((boxWide() + GAP) / (Math.clamp(h * 0.16, 40, 80) + GAP))); }

    private double tileWide() { return Math.floor(((boxWide() + GAP) / cols() - GAP) * 2) / 2; }

    private double tileHigh() { return Math.round(tileWide() * 0.92) + BeastTile.PLATE; }

    /** A bunch that is open says of each how close it is and how strong. */
    private double rowHigh() { return tileHigh() + 7 + (opened == null ? 0 : 22); }

    private boolean goodBeside() { return boxWide() >= sortsWide() + 14 + GOOD.size() * 15; }

    private double sortsWide() { return sorts.values().stream().mapToDouble(FinePress::wide).sum() + (sorts.size() - 1) * 9; }

    private double goodX(int i) { return (goodBeside() ? w - EDGE - GOOD.size() * 15 : boxX()) + i * 15 + 3; }

    private double goodY() { return top() + (goodBeside() ? 16 : 30); }

    private double gridY() { return goodY() + 18; }

    private double gridHigh() { return stripY() - 3 - gridY(); }

    private int allRows() { return (tiles().size() + cols() - 1) / cols(); }

    private int rowsShown() { return Math.max(1, (int) ((gridHigh() + 5) / rowHigh())); }

    private int maxScroll() { return Math.max(0, allRows() - rowsShown()); }

    private double tileX(int i) { return boxX() + i % cols() * (tileWide() + GAP); }

    private double tileY(int i) { return gridY() + (i / cols() - scroll) * rowHigh(); }

    private boolean shown(int i) { return i / cols() >= scroll && tileY(i) < stripY() - 14; }

    private int tileAt(double x, double y) {
        if (y >= gridY() - 2 && y < stripY() - 3) for (int i = 0; i < tiles().size(); i++) if (shown(i) && x >= tileX(i) - 1 && x < tileX(i) + tileWide() + 3 && y >= tileY(i) - 2 && y < tileY(i) + rowHigh() - 3) return i;
        return -1;
    }

    private int goodUnder(double x, double y) {
        for (int i = 0; i < GOOD.size(); i++) if (x >= goodX(i) - 3 && x < goodX(i) + 12 && y >= goodY() - 4 && y < goodY() + 12) return i;
        return -1;
    }

    // Along the bottom: the party, and those who live here.

    private int partyPlaces() { return Math.max(rows(PACK).size(), view.packLimit()); }

    private int homePlaces() {
        if (!view.owner()) return 0;
        int n = rows(NEST).size();
        return Math.max(n, view.shell().camp() || view.shell().ship() ? view.nestCapacity() : Math.max(NEST_PLACES, view.nestCapacity()));
    }

    /** How large the cards along the bottom are: as large as the window's height gives them, and small enough that all of them fit if they can. */
    private double small() {
        int n = partyPlaces() + homePlaces();
        return Math.floor(Math.clamp((w - 2 * EDGE - 14) / Math.max(1, n) - GAP, 26, Math.clamp(h * 0.17, 30, 84)));
    }

    private double stripY() { return h - small() - 22; }

    private double homeX() { return Math.max(EDGE + partyPlaces() * (small() + GAP) + 14, EDGE + Tidepool.font().width(Tidepool.title(Tidepool.tr("creatures.pack"))) + 50); }

    private int homeShown() { return Math.min(homePlaces(), (int) ((w - EDGE - homeX() + GAP) / (small() + GAP))); }

    private double smallX(int of, int i) { return of == PACK ? EDGE + i * (small() + GAP) : homeX() + (i - homeFrom) * (small() + GAP); }

    private double smallY() { return stripY() + 16; }

    private int smallAt(int of, double x, double y) {
        if (y < smallY() - 2 || y > h) return -1;
        int from = of == PACK ? 0 : homeFrom, to = of == PACK ? partyPlaces() : homeFrom + homeShown();
        for (int i = from; i < to; i++) if (x >= smallX(of, i) - 2 && x < smallX(of, i) + small() + 3) return i;
        return -1;
    }

    /** What stands on this spot, wherever it is. */
    @Nullable
    private Row rowAt(double x, double y) {
        int t = tileAt(x, y);
        if (t >= 0) return tiles().get(t).top();
        for (int p : new int[]{PACK, NEST}) {
            int i = smallAt(p, x, y);
            if (i >= 0 && i < rows(p).size()) return rows(p).get(i);
        }
        return null;
    }

    /** Which list a card dropped there would join, or -1. */
    private int listAt(double x, double y) {
        if (y >= stripY()) return x < homeX() - 7 ? PACK : NEST;
        return x >= boxX() - 4 && y > top() ? STORAGE : -1;
    }

    // At the left, from the bottom: what can be done, and over it the facts.

    private double wordsY;

    private double statsY() { return wordsY - (h < 230 ? 28 : 40); }

    /** Puts the words where they go: what can be done depends on the creature that is picked. */
    private void layout() {
        NestFrame.lay(pages, w);
        Row r = picked();
        main.visible = r != null && !isKin(r);
        if (r != null) {
            main.active = r.place() == PACK ? canMove(r, STORAGE) : canMove(r, PACK) || canSwap(r);
            main.setMessage(Component.literal(Tidepool.tr(swapping ? "creatures.never_mind" : r.place() == PACK ? "creatures.to_storage" : canSwap(r) ? "creatures.swap" : "creatures.to_pack")));
        }
        toNest.visible = main.visible && r.place() != NEST && view.owner();
        toNest.active = r != null && canMove(r, NEST);
        toBox.visible = main.visible && r.place() == NEST && view.owner();
        toBox.active = r != null && canMove(r, STORAGE);
        hero.visible = r != null && r.place() == PACK && r.here() && view.shell().town(); // only heroes go with a player to a battlefield, and any companion could be one
        if (hero.visible) hero.setMessage(Component.literal(Tidepool.tr(r.hero() ? "creatures.hero" : "hero.name")));
        grow.visible = r != null && r.grows() && r.here() && r.place() != STORAGE;
        release.visible = r != null && canRelease(r);
        release.setMessage(Component.literal(Tidepool.tr(releaseArmed() ? "creatures.release.confirm" : "creatures.release.word")));
        double x = EDGE + (main.visible ? main.wide() + 10 : 0), y = 0;
        List<double[]> at = new ArrayList<>();
        List<FinePress> words = java.util.stream.Stream.of(grow, toNest, toBox, hero, release).filter(b -> b.visible).toList();
        for (FinePress b : words) {
            if (x > EDGE && x + b.wide() > left()) {
                x = EDGE;
                y += y == 0 ? 18 : 13;
            }
            at.add(new double[] {x, y});
            x += b.wide() + 10;
        }
        wordsY = stripY() - 18 - y;
        main.at(EDGE, wordsY);
        for (int i = 0; i < words.size(); i++) words.get(i).at(at.get(i)[0], wordsY + at.get(i)[1] + (at.get(i)[1] == 0 ? 3.5 : 0));

        x = boxX();
        for (FinePress b : sorts.values()) x += b.at(x, top() + 16).wide() + 9;
        bunch.at(w - EDGE - 22 - bunch.wide(), top() + 1);
        back.visible = opened != null;
        back.at(w - EDGE - 30 - bunch.wide() - back.wide(), top() + 1);
        makeHome.visible = view.owner() && !view.shell().home();
        makeHome.at(w - EDGE - makeHome.wide(), stripY() + 4);
    }

    /** Scrolls so that the picked creature's card is on the screen. */
    private void follow() {
        for (int i = 0; i < tiles().size(); i++) for (Row r : tiles().get(i).of()) if (r.id().equals(selected)) scroll = Math.clamp(scroll, Math.max(0, i / cols() - rowsShown() + 1), i / cols());
        scroll = Math.clamp(scroll, 0, maxScroll());
        homeFrom = Math.clamp(homeFrom, 0, Math.max(0, homePlaces() - homeShown()));
    }

    // ---- input ---------------------------------------------------------------------------------------------------

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void busy(Places to) {
        for (int i = 0; i < tiles().size(); i++) if (shown(i)) to.fine(tileX(i), tileY(i), tileWide(), tileHigh());
        for (int i = 0; i < GOOD.size(); i++) to.fine(goodX(i) - 3, goodY() - 4, 15, 16);
        for (int i = 0; i < partyPlaces(); i++) to.fine(smallX(PACK, i), smallY(), small(), small());
        for (int i = homeFrom; i < homeFrom + homeShown(); i++) to.fine(smallX(NEST, i), smallY(), small(), small());
        if (picked() != null) to.fine(starX() - 4, top() - 4, 17, 17);
        to.fine(w - EDGE - 20, top() - 3, 20, 14);
    }

    /** The star stands after the picked one's name. */
    private double starX() {
        Row r = picked();
        return r == null ? 0 : EDGE + font.width(name(r)) + 5;
    }

    private Component name(Row r) {
        return Tidepool.title(Tidepool.fitTitle(font, r.name(), (int) left() - EDGE - 18));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        double x = Fine.from(mx), y = Fine.from(my);
        Row now = picked();
        if (now != null && x >= starX() - 4 && x < starX() + 13 && y >= top() - 4 && y < top() + 12) {
            pressStar(now);
            return clicked();
        }
        if (x >= w - EDGE - 22 && y >= top() - 3 && y < top() + 11) {
            bunch.onPress();
            return clicked();
        }
        int only = goodUnder(x, y);
        if (only >= 0) {
            good = GOOD.get(only).equals(good) ? null : GOOD.get(only);
            again();
            return clicked();
        }
        Row r = rowAt(x, y);
        if (r != null) {
            if (swapping && r.place() == PACK) {
                swapping = false;
                if (r.here() && now != null) send(now, PACK, r.id());
                return clicked();
            }
            int t = tileAt(x, y);
            pick(r);
            if (t >= 0 && tiles().get(t).bunch()) {
                openKind(kind(r));
                return clicked();
            }
            dragging = r; // it may also be the start of a drag to another list
            pressX = mx;
            pressY = my;
            dragged = false;
            return clicked();
        }
        turning = now != null && x < left() && y > top() + 24 && y < statsY();
        return turning;
    }

    private static boolean clicked() {
        Tidepool.click();
        return true;
    }

    @Override
    public Finger.Slide slide(double x, double y, double dx, double dy) {
        if (Slides.covered(this, x, y)) return Finger.Slide.WHEEL;
        double fx = Fine.from(x), fy = Fine.from(y);
        // Up and down goes through the box where there is more of it; sideways takes a card along.
        if (listAt(fx, fy) == STORAGE) return maxScroll() > 0 && Math.abs(dy) >= Math.abs(dx) || rowAt(fx, fy) == null ? Finger.Slide.WHEEL : Finger.Slide.DRAG;
        if (listAt(fx, fy) == NEST && homePlaces() > homeShown() && Math.abs(dx) >= Math.abs(dy)) return Finger.Slide.WHEEL;
        return Finger.Slide.DRAG;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging != null) {
            if (Math.abs(mx - pressX) + Math.abs(my - pressY) > 4) dragged = true;
            return true;
        }
        if (turning) {
            yaw += (float) (Fine.from(dx) * 1.4);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        turning = false;
        Row r = dragged ? dragging : null;
        dragging = null;
        dragged = false;
        if (r == null) return super.mouseReleased(mx, my, button);
        double x = Fine.from(mx), y = Fine.from(my);
        int to = listAt(x, y);
        if (to < 0 || to == r.place()) return true;
        if (to != PACK || !canSwap(r)) {
            move(r, to);
            return true;
        }
        // Dropped on one of a full party: that one rests. Dropped beside them: say who.
        Row on = rowAt(x, y);
        if (on != null && on.here()) send(r, PACK, on.id());
        else swapping = true;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int list = listAt(Fine.from(mx), Fine.from(my)), by = (int) Math.signum(dy != 0 ? dy : dx);
        if (list == STORAGE) scroll = Math.clamp(scroll - by, 0, maxScroll());
        else if (list == NEST) homeFrom = Math.clamp(homeFrom - by, 0, Math.max(0, homePlaces() - homeShown()));
        else return super.mouseScrolled(mx, my, dx, dy);
        return true;
    }

    /** Left and right go along the cards of the list the picked one is in, unless a button has them; Escape goes back a step first. */
    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && (swapping || opened != null)) {
            if (swapping) swapping = false;
            else openKind(null);
            return clicked();
        }
        int by = key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT ? 1 : key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT ? -1 : 0;
        Row now = picked();
        if (by == 0 || getFocused() != null || now == null) return super.keyPressed(key, scan, mods);
        List<Row> along = now.place() == STORAGE ? tiles().stream().map(Box.Tile::top).toList() : rows(now.place());
        if (along.isEmpty()) return true;
        pick(along.get(Math.floorMod(Math.max(0, along.indexOf(now)) + by, along.size())));
        follow();
        return clicked();
    }

    // ---- drawing -------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Drawn first in render: Screen.render would draw it again over everything drawn before it.
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        NestFrame.camp = view.shell().camp();
        NestFrame.at(view.pos());
        layout();
        Row r = picked();
        if (r != null && r.genome().isPresent()) onStage(g, r.genome().get(), r.place());
        else Tidepool.scrim(g, width, height);
        g.fillGradient(0, 0, width, (int) (height * 0.3), 0x8A120B08, 0x00120B08); // so that the words read over flowers and leaves
        BodyStills.frame();
        String tip = "";
        double x = Fine.from(mouseX), y = Fine.from(mouseY);
        try (Fine f = Fine.open(g)) {
            f.shade(0, statsY() - 30, left() + 1, stripY() - statsY() + 30, 0xB4120B08, true);
            f.box(left() + 1, top() - 5, w - left(), stripY() - top() + 5, 0xC0160F0B);
            f.box(0, stripY(), w, h - stripY(), 0xE0120B08);
            if (r != null) about(f, r);
            else f.say(Component.literal(Tidepool.tr("creatures.none")), EDGE, top(), SOFT, 0);
            boxHead(f, x, y);
        }
        g.enableScissor(0, 0, width, (int) (stripY() * height / h));
        try (Fine f = Fine.open(g)) {
            box(f, g, x, y);
        }
        g.disableScissor();
        try (Fine f = Fine.open(g)) {
            tip = strip(f, g, x, y);
        }
        super.render(g, mouseX, mouseY, partialTick);
        if (dragging != null && dragged) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            try (Fine f = Fine.open(g)) {
                BeastTile.draw(f, g, dragging, "", x - 16, y - 16, 32, 32, BeastTile.How.ON, 1, false, "");
            }
            g.pose().popPose();
            return;
        }
        int only = goodUnder(x, y);
        if (only >= 0) tip = goodName(GOOD.get(only));
        if (makeHome.visible && makeHome.isMouseOver(mouseX, mouseY)) Tidepool.tooltip(g, font, List.of(Tidepool.tr("nest.make_home"), Tidepool.tr("nest.make_home.tip"), Tidepool.tr("nest.make_home.tip2")), mouseX, mouseY, width, height);
        else if (!tip.isEmpty()) Tidepool.tooltip(g, font, List.of(tip), mouseX, mouseY, width, height);
    }

    private static String goodName(String at) {
        return at.equals(SWIMS) || at.equals(GLIDES) || at.equals(ALPHAS) ? Tidepool.tr("creatures.good." + at) : WorkPips.name(at);
    }

    /** The picked creature, dropped onto the ground as it is picked and breathing after that. */
    private void onStage(GuiGraphics g, Genome genome, int place) {
        EditorStage.Scene scene = place == NEST && !view.shell().ship() ? EditorStage.Scene.NEST : EditorStage.Scene.WIDE;
        if (stage == null || shown != scene) {
            if (stage != null) stage.close();
            stage = new EditorStage(minecraft.player, false).scene(scene);
            shown = scene;
        }
        var parts = PartDataLoader.INSTANCE;
        CreatureRig rig = rigs.computeIfAbsent(genome, k -> new CreatureRig(k, parts));
        double time = Util.getNanos() / 1e9, since = (Util.getMillis() - landed) / 1000.0;
        CreatureRig.Motion motion = new CreatureRig.Motion(0, time, 0, 0);
        var look = CreatureLooks.get(genome, rig);
        var boxes = BodyMesher.build(genome, parts, rig, rig.pose(motion, CreatureRig.FLAT, look.lift()), motion, 0, look.look(), new FaceInput(0, 0, genome.name().hashCode(), false, true));
        double size = rig.viewSize();
        float scale = (float) (Math.min((statsY() - top() - 26) * 0.8, left() * 0.8) * width / w / size);
        double drop = since < 0.16 ? Math.pow(1 - since / 0.16, 2) * 0.35 * size : 0, give = since < 0.16 || since > 1 ? 0 : Math.exp(-(since - 0.16) * 9) * Math.cos((since - 0.16) * 26) * 0.08;
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(left() * 0.5 * width / w, (statsY() - 10) * height / h, 150);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-9));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.scale(-1, 1, 1);
        Matrix4f at = new Matrix4f(ps.last().pose());
        ps.popPose();
        if (drop != 0 || give != 0) boxes = boxes.stream().map(b -> new dev.primordia.core.anim.OrientedBox(
                new dev.primordia.core.anim.Vec3(b.center().x(), b.center().y() * (1 - give) + drop, b.center().z()), b.ax(), b.ay(), b.az(), b.hx(), b.hy(), b.hz(), b.paint(), b.skin())).toList();
        stage.draw(g, width, height, at, scale, yaw, 9, size, false, 0, 0, Daylight.DAY, boxes, look, genome, Util.getMillis() / 1000.0, null);
        com.mojang.blaze3d.systems.RenderSystem.clear(256, Minecraft.ON_OSX);
    }

    private final Map<Genome, CreatureRig> rigs = new HashMap<>();

    /** Its name, where it comes from or what ails it, how close it is to you, its health and Might, and what it is good at. */
    private void about(Fine f, Row r) {
        double y = top();
        int room = (int) left() - EDGE;
        f.say(name(r), EDGE, y, WHITE, 0);
        BeastTile.star(f, starX(), y, r.star());
        y += 12;
        for (var line : font.getSplitter().splitLines(origin(r), room, net.minecraft.network.chat.Style.EMPTY)) {
            f.say(Component.literal(line.getString()), EDGE, y, r.recovers() ? Fine.THEM_TEXT : SOFT, 0);
            y += 10;
        }
        y = statsY();
        Bond.Tier tier = Bond.Tier.of(r.marks().bond());
        String close = Tidepool.tr("journal.pack.tier." + tier.id()), of = Tidepool.tr("creatures.bond_of", r.marks().bond(), Bond.MAX);
        f.icon("heart_social", EDGE, y);
        f.say(Component.literal(close), EDGE + 11, y, WHITE, 0);
        f.say(Component.literal(of), left(), y, SOFT, 1);
        double from = EDGE + 62, to = left() - font.width(of) - 6;
        if (to - from > 12) f.bar(4, from, y + 2, (int) (to - from), Fine.GOLD, r.marks().bond() / (double) Bond.MAX);
        y += 12;
        double half = EDGE + 62;
        f.icon("health", EDGE, y);
        if (r.health() >= 0 && r.health() < 0.99) f.bar(4, EDGE + 11, y + 2, 38, r.health() < 0.5 ? Fine.THEM : Fine.YOU, r.health());
        else f.say(Component.literal(Tidepool.tr("creatures.healthy")), EDGE + 11, y, WHITE, 0);
        if (r.might() > 0) {
            f.icon("attack", half, y);
            f.say(Component.literal(Tidepool.tr("creatures.might", r.might())), half + 11, y, WHITE, 0);
        }
        if (h < 230) return;
        y += 12;
        double x = EDGE;
        for (NestRoles.Rating best : NestRoles.shown(ratings(r))) {
            String does = WorkPips.name(best.role());
            int pips = Math.max(NestRoles.MAX_PIPS, best.pips()), wide = 11 + font.width(does) + 4 + pips * 5;
            if (x > EDGE && x + wide > left()) break;
            f.icon("role_" + best.role(), x, y);
            f.say(Component.literal(does), x + 11, y, WHITE, 0);
            f.pips(best.pips(), pips, Fine.GOLD, x + 15 + font.width(does), y + 1.5);
            x += wide + 9;
        }
    }

    /** "Calpid from the plains. With you for 23 days.", or what keeps it. */
    private String origin(Row r) {
        String kind = kind(r);
        if (view.shell().ship() && r.place() == NEST && !r.here()) return Tidepool.tr("creatures.ship.theirs", kind);
        if (r.recovers()) return Tidepool.tr(r.clock() < 0 ? "creatures.recovers_hungry" : "creatures.recovers", clock(r));
        if (!r.here()) return Tidepool.tr("creatures.far", kind);
        int days = r.marks().days();
        String from = r.marks().land().isEmpty() ? kind : Tidepool.tr("creatures.from", kind, Tidepool.tr("creatures.land." + r.marks().land()));
        if (r.alpha()) from = Tidepool.tr("creatures.alpha", from);
        if (view.shell().ship() && r.place() == NEST) from = Tidepool.tr("creatures.ship.job", Tidepool.tr("voyage.mates.job." + r.role()), from);
        return days < 0 ? from : from + ". " + (days == 0 ? Tidepool.tr("creatures.joined_today") : days == 1 ? Tidepool.tr("creatures.joined_yesterday") : Tidepool.tr("creatures.joined_days", days));
    }

    private void boxHead(Fine f, double mx, double my) {
        double y = top();
        int all = rows(STORAGE).size();
        String title = opened == null ? Tidepool.tr("creatures.storage") : opened;
        String count = opened == null ? Tidepool.tr("creatures.count", all, view.storageCapacity()) : Tidepool.tr("creatures.count_kind", rows(STORAGE).stream().filter(r -> kind(r).equals(opened)).count());
        double until = (back.visible ? back.left() : bunch.left()) - 6;
        Component said = Tidepool.title(Tidepool.fitTitle(font, title, (int) (until - boxX())));
        f.say(said, boxX(), y, WHITE, 0);
        double x = boxX() + font.width(said) + 7;
        if (x + font.width(count) < until) f.say(Component.literal(count), x, y + 1, SOFT, 0);
        x = w - EDGE - 18;
        boolean on = bunched();
        f.box(x - 0.5, y - 0.5, 19, 11, 0xFF1A110B);
        f.box(x, y, 18, 10, on ? 0xFF8FD08A : 0xFF5A4A36);
        f.box(on ? x + 9 : x + 1, y + 1, 8, 8, 0xFFF7EDD6);

        int hot = goodUnder(mx, my);
        for (int i = 0; i < GOOD.size(); i++) {
            String at = GOOD.get(i);
            boolean chosen = at.equals(good);
            f.box(goodX(i) - 2.5, goodY() - 2.5, 13, 13, chosen ? GOLD : i == hot ? 0xFFF7EDD6 : 0xFF3A2A1C);
            f.box(goodX(i) - 2, goodY() - 2, 12, 12, chosen ? 0xFF5A3E1E : 0xFF241A12);
            f.icon(at.equals(SWIMS) ? "moisture" : at.equals(GLIDES) ? "jump" : at.equals(ALPHAS) ? "crown" : "role_" + at, goodX(i), goodY());
        }
    }

    private void box(Fine f, GuiGraphics g, double mx, double my) {
        if (tiles().isEmpty()) {
            double y = gridY() + 4;
            for (var line : font.getSplitter().splitLines(Tidepool.tr(good != null ? "creatures.none_good" : "creatures.box_empty"), (int) boxWide(), net.minecraft.network.chat.Style.EMPTY)) {
                f.say(Component.literal(line.getString()), boxX(), y, SOFT, 0);
                y += 11;
            }
            return;
        }
        int hot = dragged ? -1 : tileAt(mx, my);
        for (int i = scroll * cols(); i < tiles().size() && shown(i); i++) {
            Box.Tile<Row> t = tiles().get(i);
            Row r = t.top();
            boolean on = t.of().stream().anyMatch(o -> o.id().equals(selected));
            double x = tileX(i), y = tileY(i);
            BeastTile.draw(f, g, r, t.bunch() ? kind(r) : r.name(), x, y, tileWide(), tileHigh(), on ? BeastTile.How.ON : i == hot ? BeastTile.How.HOT : BeastTile.How.PLAIN, t.of().size(), r.fresh(), r.recovers() ? clock(r) : "");
            if (opened == null) continue;
            Bond.Tier tier = Bond.Tier.of(r.marks().bond());
            y += tileHigh() + 2;
            f.icon("heart_social", x, y);
            f.say(Component.literal(Tidepool.tr("journal.pack.tier." + tier.id())), x + 10, y, tier == Bond.Tier.DEVOTED ? GOLD : SOFT, 0);
            f.icon("attack", x, y + 10);
            f.say(Component.literal(String.valueOf(r.might())), x + 10, y + 10, SOFT, 0);
        }
        if (maxScroll() > 0) { // how far down it is
            double tall = gridHigh() * rowsShown() / allRows(), at = gridY() + (gridHigh() - tall) * scroll / maxScroll();
            f.box(w - 5, gridY(), 2, gridHigh(), 0x60F7EDD6);
            f.box(w - 5, at, 2, tall, 0xFFC9B894);
        }
    }

    /** The party and those who live here. Returns the words for the place under the mouse, if it is a free one. */
    private String strip(Fine f, GuiGraphics g, double mx, double my) {
        String tip = "";
        double y = stripY() + 4;
        if (swapping) f.say(Tidepool.title(Tidepool.fitTitle(font, Tidepool.tr("creatures.who_rests"), (int) (w - 2 * EDGE))), EDGE, y, GOLD, 0);
        for (int p : new int[]{PACK, NEST}) {
            if (p == NEST && !view.owner()) break;
            List<Row> rows = rows(p);
            double x0 = p == PACK ? EDGE : homeX();
            if (!swapping) {
                Component title = Tidepool.title(p == PACK ? Tidepool.tr("creatures.pack") : view.shell().ship() ? Tidepool.fitTitle(font, Tidepool.tr("creatures.ship", view.shell().ownerName()), (int) (w - EDGE - x0 - 40)) : Tidepool.tr("creatures.nest"));
                f.say(title, x0, y, WHITE, 0);
                f.say(Component.literal(Tidepool.tr("creatures.count", rows.size(), capacity(p))), x0 + font.width(title) + 6, y + 1, SOFT, 0);
            }
            if (p == NEST && view.shell().ship() && homePlaces() == 0) {
                double under = smallY() + 2;
                for (var line : font.getSplitter().splitLines(Tidepool.tr("voyage.mates.no_bunks"), (int) Math.max(40, w - EDGE - x0), net.minecraft.network.chat.Style.EMPTY)) {
                    f.say(Component.literal(line.getString()), x0, under, SOFT, 0);
                    under += 10;
                }
            }
            int hot = dragged ? -1 : smallAt(p, mx, my), from = p == PACK ? 0 : homeFrom, to = p == PACK ? partyPlaces() : homeFrom + homeShown();
            for (int i = from; i < to; i++) {
                double x = smallX(p, i);
                if (i >= rows.size()) {
                    boolean locked = p == NEST && i >= view.nestCapacity();
                    BeastTile.free(f, x, smallY(), small(), small(), locked);
                    if (i == hot) tip = locked ? Tidepool.tr("creatures.locked", levelOpening(i)) : Tidepool.tr("creatures.free_place");
                    continue;
                }
                Row r = rows.get(i);
                boolean asked = swapping && p == PACK && r.here();
                BeastTile.draw(f, g, r, small() >= 42 ? r.name() : "", x, smallY(), small(), small(), asked ? BeastTile.How.ASKED : r.id().equals(selected) ? BeastTile.How.ON : i == hot ? BeastTile.How.HOT : BeastTile.How.PLAIN, 1, false,
                        r.recovers() ? clock(r) : "");
                if (i == hot && small() < 42) tip = r.name();
            }
        }
        return tip;
    }

    /** How long a recovering creature still needs: whole minutes, seconds at the end. */
    private static String clock(Row r) {
        int s = Math.abs(r.clock());
        return s >= 60 ? Tidepool.tr("creatures.minutes", (s + 59) / 60) : Tidepool.tr("seconds", s);
    }

    /** The Nest level that opens resident place {@code k} (0-based). */
    static int levelOpening(int k) {
        for (int level = 1; level <= NestLevels.MAX; level++) if (NestLevels.residents(level) > k) return level;
        return NestLevels.MAX;
    }

    @Override
    public void removed() {
        if (stage != null) stage.close();
        stage = null;
        super.removed();
    }
}
