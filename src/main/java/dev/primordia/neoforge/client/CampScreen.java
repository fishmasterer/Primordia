package dev.primordia.neoforge.client;

import dev.primordia.core.social.Reputation;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.tribe.CampShots.Page;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.core.tribe.TribeUpgrades;
import dev.primordia.core.tribe.Weapon;
import dev.primordia.core.work.Blueprint;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.FaceStills;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.goods.Goods;
import dev.primordia.neoforge.network.CampScenePayload;
import dev.primordia.neoforge.network.OpenTotemPayload;
import dev.primordia.neoforge.network.TotemActionPayload;
import dev.primordia.neoforge.network.TotemTabsPayload;
import dev.primordia.neoforge.network.TotemTabsPayload.Hut;
import dev.primordia.neoforge.network.TotemTabsPayload.Rival;
import dev.primordia.neoforge.network.TotemTabsPayload.Role;
import dev.primordia.neoforge.network.TotemTabsPayload.Worker;
import dev.primordia.neoforge.species.ClientGenomes;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.work.Blueprints;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Totem's screen (docs/tribe-screens.md): the camp itself, seen from another spot for each page ({@link CampView}), with small words over
 * it and no panel. Camp is the Totem and the fire, Kin has everyone standing by the fire, Work looks down on who does what, Huts shows a
 * hut where it would go, and Rivals has the other chiefs round your fire, the warmest nearest. A town's pages, and founding a tribe, are
 * {@link TotemScreen}'s. The server checks everything asked for and sends the screen's facts again.
 */
public class CampScreen extends Screen implements CampView.Shown {
    /** Where things are, sent just before the screen opens. */
    public static CampScenePayload scene = CampScenePayload.EMPTY;

    private static final int EDGE = 9, STEP = Fine.FRAME + 5, WHITE = 0xFFFFFAEA, SOFT = 0xFFCDBF9F, GOLD = 0xFFF0C766, GOOD = 0xFF8FD08A, BAD = 0xFFF09A7C;
    private static final Page[] PAGES = Page.values();

    private OpenTotemPayload totem;
    private Page page;
    /** The views worked out so far, by page and what is shown on it. */
    private final Map<String, Look> looks = new HashMap<>();
    private double w, h;

    @Nullable private UUID kin;
    private int kinPage;
    @Nullable private String job, rival;
    /** The hut last looked at, and the style of each, are kept while the game runs. */
    private static String hut = HutKind.DEN.id();
    private static final Map<String, Integer> STYLE = new HashMap<>();
    private int turns, spot;
    private boolean renaming, disbanding, howTo;
    @Nullable private EditBox name;

    CampScreen(OpenTotemPayload totem, Page page) {
        super(Component.translatable("primordia.ui.tribe_camp.title"));
        this.totem = totem;
        this.page = page;
    }

    /** Opens the screen, or brings it up to date where it is open for this Totem. */
    static void open(OpenTotemPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        int asked = NestFrame.takeAsked();
        if (mc.screen instanceof CampScreen s && s.totem.pos().equals(msg.pos())) {
            s.totem = msg;
            s.rebuildWidgets();
        } else mc.setScreen(new CampScreen(msg, asked >= NestFrame.TAB_TRIBE ? PAGES[asked - NestFrame.TAB_TRIBE] : TotemScreen.tabs.jobsFirst() ? Page.WORK : Page.CAMP));
    }

    private static TotemTabsPayload tabs() { return TotemScreen.tabs; }

    private static String tr(String key, Object... args) { return Tidepool.tr("tribe_camp." + key, args); }

    private void send(int action, String text) { PacketDistributor.sendToServer(new TotemActionPayload(totem.pos(), action, text)); }

    /** Turns to a page. */
    void show(Page to) {
        page = to;
        renaming = disbanding = false;
        rebuildWidgets();
    }

    /** Opens one kin's own page. */
    static void meet(OpenTotemPayload totem, UUID id) { Minecraft.getInstance().setScreen(new KinScreen(totem, id)); }

    /** For the pictures: opens the page of the first kin in sight. */
    void meetFirst() { tabs().workers().stream().filter(k -> bodies().containsKey(k.id())).findFirst().ifPresent(k -> meet(totem, k.id())); }

    // ---- where things are ------------------------------------------------------------------------------------------------

    private double[] foot() {
        BlockPos p = totem.pos();
        return new double[]{p.getX() + 0.5, p.getY(), p.getZ() + 0.5};
    }

    /** The fire's middle; where there is none, a spot before the Totem. */
    private double[] fire(double[] dir) {
        BlockPos f = scene.fire(), t = totem.pos();
        if (!f.equals(t) && f.closerThan(t, 24)) return new double[]{f.getX() + 0.5, f.getY(), f.getZ() + 0.5};
        double[] at = foot();
        return new double[]{at[0] + dir[0] * 2.5, at[1], at[2] + dir[1] * 2.5};
    }

    /** How a page is looked at: the way from the fire to the viewer, the middle that people stand round, and the view itself. */
    private record Look(double[] dir, double[] middle, CampShots.Shot shot) {}

    /** The best view of this page: from the fire's side and low if that shows enough, else from further round or higher up. */
    private Look look() {
        BlockPos at = page == Page.HUTS && tabs().building().isEmpty() ? chosenSpot() : null;
        String key = page + (at == null ? "" : at.toShortString()) + (page == Page.KIN ? "#" + shownKin().size() : "");
        Look was = looks.get(key);
        if (was != null) return was;
        BlockPos t = totem.pos(), lit = scene.fire().closerThan(t, 24) ? scene.fire() : t;
        double[] first = CampShots.dir(t.getX(), t.getZ(), lit.getX(), lit.getZ(), minecraft.player.getYRot());
        double reach = at == null ? reach() : Math.max(8, Math.sqrt(at.distSqr(t)) * 0.6 + 5), best = Double.NEGATIVE_INFINITY;
        for (int eighths : new int[]{0, 1, -1, 2, -2, 3, -3, 4}) {
            double[] dir = CampShots.turned(first, eighths), foot = foot();
            if (at != null) foot = new double[]{foot[0] + (at.getX() + 0.5 - foot[0]) * 0.6, foot[1], foot[2] + (at.getZ() + 0.5 - foot[2]) * 0.6};
            for (double out : page == Page.KIN ? new double[]{0, 4, 7} : new double[]{0}) {
                double[] fire = fire(dir), middle = {fire[0] + dir[0] * out, fire[1], fire[2] + dir[1] * out};
                List<Vec3> see = seen(dir, middle, at);
                CampShots.Shot low = CampShots.shot(page, foot, middle, dir, size(), reach);
                for (double lift : CampShots.LIFTS) {
                    CampShots.Shot whole = CampShots.lifted(low, lift);
                    for (CampShots.Shot s : new CampShots.Shot[]{whole, CampView.fit(whole)}) {
                        double good = CampView.shows(s, see) - CampShots.trouble(eighths, lift, out) - (s == whole ? 0 : 0.1);
                        if (good > best) {
                            best = good;
                            was = new Look(dir, middle, s);
                        }
                    }
                }
            }
        }
        looks.put(key, was);
        return was;
    }

    /** What a page is there to show, as spots that should be in sight. A spot inside something counts as hidden. */
    private List<Vec3> seen(double[] dir, double[] middle, @Nullable BlockPos hut) {
        List<Vec3> out = new ArrayList<>();
        Vec3 pole = Vec3.atBottomCenterOf(totem.pos());
        double tall = Math.clamp(size(), 0.8, 3);
        switch (page) {
            case CAMP -> {
                for (double up : new double[]{0.3, 1, 1.9}) out.add(pole.add(dir[0] * 0.8, up, dir[1] * 0.8));
                if (!scene.fire().equals(totem.pos())) out.add(Vec3.atBottomCenterOf(scene.fire()).add(0, 0.9, 0));
            }
            case KIN, RIVALS -> {
                List<double[]> at = page == Page.KIN ? CampShots.rows(middle, dir, Math.max(1, shownKin().size()), size()) : CampShots.round(middle, dir, meters());
                for (double[] a : at) for (double up : new double[]{0.4, 0.85}) out.add(free(a, dir).add(0, tall * up, 0));
            }
            default -> {
                out.add(pole.add(dir[0] * 0.8, 1.6, dir[1] * 0.8));
                for (int x = -6; x <= 6; x += 4) for (int z = -6; z <= 6; z += 4) out.add(floor(new double[]{pole.x + x, pole.y, pole.z + z}).add(0, 0.8, 0));
                // The spot for the new hut matters as much as all the rest.
                if (hut != null) for (int i = 0; i < 16; i++) out.add(Vec3.atBottomCenterOf(hut).add(i % 4 - 1.5, 1.2 + i / 8, (i / 4) % 2 * 2 - 1));
            }
        }
        return out;
    }

    private static List<Integer> meters() { return tabs().rivals().stream().map(r -> r.won() ? 100 : r.meter()).toList(); }

    /** How large the kin are, in blocks. */
    private double size() {
        return bodies().values().stream().mapToDouble(c -> Math.max(c.getBbHeight(), c.genome().map(g -> g.spineLength() * c.getScale()).orElse(0.0))).average().orElse(1.2);
    }

    /** How far from the Totem the huts lie. */
    private double reach() {
        double far = 9;
        for (CampScenePayload.Hut q : scene.huts()) if (q.top().closerThan(totem.pos(), 24)) far = Math.max(far, Math.hypot(q.top().getX() - totem.pos().getX(), q.top().getZ() - totem.pos().getZ()) + 3);
        return far;
    }

    /** The tribe's people that this game can see, by id, looked up once a tick. */
    private Map<UUID, CreatureEntity> bodies = Map.of();
    private long looked = -1;

    private Map<UUID, CreatureEntity> bodies() {
        if (minecraft == null || minecraft.level == null) return Map.of();
        if (looked == minecraft.level.getGameTime()) return bodies;
        looked = minecraft.level.getGameTime();
        Set<UUID> ids = new HashSet<>();
        for (Worker k : tabs().workers()) ids.add(k.id());
        Map<UUID, CreatureEntity> out = new HashMap<>();
        for (Entity e : minecraft.level.entitiesForRendering()) if (e instanceof CreatureEntity c && ids.contains(c.getUUID()) && c.genome().isPresent()) out.put(c.getUUID(), c);
        return bodies = out;
    }

    /** The floor at a spot, near the height it was laid out at. */
    private Vec3 floor(double[] at) {
        Vec3 up = new Vec3(at[0], at[1] + 2.6, at[2]);
        BlockHitResult hit = minecraft.level.clip(new ClipContext(up, up.subtract(0, 6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, minecraft.player));
        return hit.getType() == HitResult.Type.MISS || hit.isInside() ? new Vec3(at[0], at[1], at[2]) : hit.getLocation();
    }

    /** The steps aside that somebody takes whose place is taken by a wall or a drum, to the side and to the back. */
    private static final double[][] ASIDE = {{0, 0}, {0.9, 0}, {-0.9, 0}, {0, 1.2}, {1.6, 0.6}, {-1.6, 0.6}, {0, 2.4}, {2.4, 0}, {-2.4, 0}};

    /** The floor at a spot, or at the first one beside it that has room to stand on. */
    private Vec3 free(double[] at, double[] dir) {
        for (double[] by : ASIDE) {
            Vec3 to = floor(new double[]{at[0] + dir[1] * by[0] - dir[0] * by[1], at[1], at[2] - dir[0] * by[0] - dir[1] * by[1]});
            if (to.y - at[1] <= 1.6 && at[1] - to.y <= 3.2 && open(to.add(0, 0.5, 0)) && open(to.add(0, 1.3, 0))) return to;
        }
        return floor(at);
    }

    private boolean open(Vec3 at) {
        BlockPos p = BlockPos.containing(at);
        return minecraft.level.getBlockState(p).getCollisionShape(minecraft.level, p).isEmpty();
    }

    // ---- who stands in the picture ---------------------------------------------------------------------------------------

    private record Standing(String id, Vec3 feet, double tall, boolean front) {}

    private List<Standing> standing = List.of();

    /** The kin on this page of them. */
    private List<Worker> shownKin() {
        List<Worker> here = tabs().workers().stream().filter(k -> bodies().containsKey(k.id())).toList();
        int per = CampShots.ROW * CampShots.ROWS, pages = kinPages();
        kinPage = Math.floorMod(kinPage, pages);
        return here.subList(Math.min(here.size(), kinPage * per), Math.min(here.size(), kinPage * per + per));
    }

    private int kinPages() { return Math.max(1, Math.ceilDiv((int) tabs().workers().stream().filter(k -> bodies().containsKey(k.id())).count(), CampShots.ROW * CampShots.ROWS)); }

    private void gather() {
        Look look = look();
        CampView.to(look.shot());
        double[] dir = look.dir(), fire = look.middle(), eye = look.shot().eye();
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Set<Integer> out = new HashSet<>();
        if (page == Page.KIN || page == Page.RIVALS) bodies().values().forEach(c -> out.add(c.getId()));
        if (page == Page.KIN) {
            List<Worker> who = shownKin();
            List<double[]> at = CampShots.rows(fire, dir, who.size(), size());
            for (int i = 0; i < who.size(); i++) {
                CreatureEntity c = bodies().get(who.get(i).id());
                stand(cast, now, who.get(i).id().toString(), c, free(at.get(i), dir), eye, c.getScale() * c.getAgeScale(), i < CampShots.ROW);
            }
        }
        if (page == Page.RIVALS) {
            List<Rival> all = tabs().rivals();
            List<double[]> at = CampShots.round(fire, dir, meters());
            for (int i = 0; i < all.size(); i++) {
                CreatureEntity c = i < scene.rivals().size() ? chief(i, scene.rivals().get(i).body()) : null;
                if (c != null) stand(cast, now, all.get(i).name(), c, free(at.get(i), dir), new double[]{(fire[0] + eye[0]) / 2, 0, (fire[2] + eye[2]) / 2}, 1.1f, false);
            }
        }
        // Nobody walks through the picture right before the viewer.
        Vec3 from = new Vec3(eye[0], eye[1], eye[2]);
        for (Entity e : minecraft.level.entitiesForRendering()) if (e instanceof CreatureEntity && e.getBoundingBox().inflate(2.5).contains(from)) out.add(e.getId());
        standing = now;
        CampView.cast(cast, out);
        CampView.ghost(page == Page.HUTS ? ghost() : List.of());
    }

    private void stand(List<CampView.Stands> cast, List<Standing> now, String id, CreatureEntity c, Vec3 feet, double[] to, float scale, boolean front) {
        cast.add(new CampView.Stands(c, feet, (float) CampShots.facing(new double[]{feet.x, feet.y, feet.z}, to), scale));
        now.add(new Standing(id, feet, Math.max(c.getBbHeight() * scale / Math.max(0.1f, c.getScale() * c.getAgeScale()), 0.6), front));
    }

    /** Bodies made only for the picture, one for each rival's design. They are in no world's list and have ids no other has. */
    private static final Map<Long, CreatureEntity> CHIEFS = new HashMap<>();

    @Nullable
    private CreatureEntity chief(int i, long key) {
        CreatureEntity was = CHIEFS.get(key);
        if (was != null && was.level() == minecraft.level) return was;
        var body = key == 0 ? null : ClientGenomes.get(key);
        CreatureEntity c = body == null ? null : Primordia.CREATURE.get().create(minecraft.level);
        if (c == null) return null;
        c.setGenome(body);
        c.setId(-7100 - i);
        c.setPos(totem.pos().getX(), totem.pos().getY(), totem.pos().getZ());
        CHIEFS.values().removeIf(q -> q.level() != minecraft.level);
        CHIEFS.put(key, c);
        return c;
    }

    // ---- a hut where it would go -----------------------------------------------------------------------------------------

    private static int styleOf(Hut q) { return Math.floorMod(STYLE.getOrDefault(q.hut(), 0), Math.max(1, q.styles().size())); }

    @Nullable
    private Hut hut() {
        for (Hut q : tabs().huts()) if (q.hut().equals(hut)) return q;
        return tabs().huts().isEmpty() ? null : tabs().huts().get(0);
    }

    @Nullable
    private static Blueprint blueprint(@Nullable Hut q) {
        return q == null ? null : HutKind.parse(q.hut()).flatMap(k -> Blueprints.get(k.style(styleOf(q)).blueprint())).orElse(null);
    }

    private List<BlockPos> spots = List.of();
    private String spotsFor = "";
    private long spotsAt;

    /** The spots the tribe would pick for the chosen hut, nearest first; looked for again every second. */
    private List<BlockPos> spots() {
        Hut q = hut();
        Blueprint bp = blueprint(q);
        if (bp == null || !totem.chief()) return List.of();
        String key = q.hut() + "#" + styleOf(q) + "#" + turns;
        long now = minecraft.level.getGameTime();
        if (key.equals(spotsFor) && now - spotsAt < 20) return spots;
        spotsFor = key;
        spotsAt = now;
        List<BlockPos> taken = new ArrayList<>();
        for (var site : ClientTribes.view().sites()) taken.add(site.origin());
        return spots = TribeHuts.suggestions(minecraft.level, totem.pos(), bp, turns, taken);
    }

    @Nullable
    private BlockPos chosenSpot() { return spots().isEmpty() ? null : spots().get(Math.floorMod(spot, spots().size())); }

    private List<GhostBlocks.Ghost> ghosts = List.of();
    private String ghostsFor = "";

    private List<GhostBlocks.Ghost> ghost() {
        BlockPos at = chosenSpot();
        Hut q = hut();
        if (at == null || !tabs().building().isEmpty()) return List.of();
        String key = spotsFor + at;
        if (!key.equals(ghostsFor)) {
            ghostsFor = key;
            ghosts = HutStakePreview.ghosts(blueprint(q), at, turns, minecraft, false);
        }
        return ghosts;
    }

    /** What stands for a hut on the shelf. */
    private static ItemStack picture(String kind) {
        return switch (HutKind.parse(kind).orElse(HutKind.DEN)) {
            case DEN -> new ItemStack(Items.RED_BED);
            case LARDER -> new ItemStack(Items.BARREL);
            case WATCH_POST -> new ItemStack(Items.LADDER);
            case MENDER -> new ItemStack(Items.WHITE_WOOL);
            case DRUM_CIRCLE -> new ItemStack(Items.NOTE_BLOCK);
            case RACK_CLUB -> new ItemStack(TribeHuts.tool("tribe_club"));
            case ARMOURY, RACK_AXE -> new ItemStack(TribeHuts.tool("tribe_axe"));
            case RACK_SPEAR -> new ItemStack(TribeHuts.tool("tribe_war_spear"));
            case STAND_DRUM -> new ItemStack(Goods.HIDE_DRUM.get());
            case STAND_FLUTE -> new ItemStack(Goods.REED_FLUTE.get());
            case STAND_HORN -> new ItemStack(Goods.TUSK_HORN.get());
            case SMOKE_RACK -> new ItemStack(Items.SMOKER);
        };
    }

    // ---- the buttons -----------------------------------------------------------------------------------------------------

    private double wordsY() { return h - 57; }

    private int tiles() {
        return switch (page) {
            case WORK -> tabs().roles().size();
            case HUTS -> tabs().huts().size();
            case RIVALS -> tabs().rivals().size();
            default -> 0;
        };
    }

    /** Whether what is chosen is described beside the shelf, and not over the words in a narrow window. */
    private boolean roomy() { return tiles() == 0 || w - EDGE - shelfEnd() >= 300; }

    private double shelfEnd() { return EDGE + Math.min(tiles(), fits()) * STEP + 8; }

    /** The first place shown of a shelf that is longer than the window: the chosen one stays near the middle. */
    private int first() {
        List<String> all = ids();
        return Math.max(0, Math.min(all.size() - fits(), all.indexOf(chosen()) - fits() / 2));
    }

    private int fits() { return Math.max(1, (int) ((w - 2 * EDGE + 5) / STEP)); }

    private double factsX() { return roomy() && tiles() > 0 ? shelfEnd() : EDGE; }

    private double factsY() { return roomy() ? h - 40 : h - 88; }

    /** How far right the two lines of facts may run before the buttons at their end. */
    private final double[] room = new double[2];

    @Override
    protected void init() {
        this.font = Tidepool.font();
        w = Fine.from(width);
        h = Fine.from(height);
        room[0] = room[1] = w - EDGE;
        String typed = name == null ? totem.name() : name.getValue();
        name = null;
        double x = EDGE, y = wordsY();
        String[] words = {"camp", "kin", "work", "huts", "rivals", "stores", "nest"};
        List<FinePress> row = new ArrayList<>();
        for (int i = 0; i < words.length; i++) {
            int n = i;
            row.add(addRenderableWidget(FinePress.word(tr("page." + words[i]), () -> {
                if (n < PAGES.length) show(PAGES[n]);
                else {
                    NestFrame.totem = totem.pos();
                    send(n == PAGES.length ? TotemActionPayload.STORES : TotemActionPayload.NEST, "");
                }
            }).on(() -> n == page.ordinal())));
        }
        double gap = Math.min(13, (w - 2 * EDGE - row.stream().mapToInt(FinePress::wide).sum()) / (row.size() - 1));
        for (FinePress b : row) x += b.at(x, y).wide() + gap;
        switch (page) {
            case CAMP -> campButtons(typed);
            case KIN -> kinButtons();
            case WORK -> workButtons();
            case HUTS -> hutButtons();
            case RIVALS -> rivalButtons();
        }
        gather();
    }

    /** Puts buttons at the end of a line of facts, the last one furthest right. */
    private void end(int line, FinePress... all) {
        double x = w - EDGE;
        for (int i = all.length - 1; i >= 0; i--) {
            x -= all[i].wide();
            addRenderableWidget(all[i]).at(x, factsY() + line * 14 - (all[i].bone() ? 3 : 0));
            x -= 9;
        }
        room[line] = Math.min(room[line], x);
    }

    private FinePress tip(FinePress b, Component text) {
        b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(text));
        return b;
    }

    private void campButtons(String typed) {
        if (renaming) {
            double unit = 1 / Fine.from(1);
            int wide = (int) (Math.min(150, w / 2) * unit);
            name = addRenderableWidget(new EditBox(font, (int) (EDGE * unit), (int) ((factsY() - 2) * unit), wide, 16, Component.literal(Tidepool.tr("tribe.name"))));
            name.setMaxLength(TotemActionPayload.MAX_NAME);
            name.setValue(typed);
            setInitialFocus(name);
            end(0, FinePress.word(Tidepool.tr(disbanding ? "tribe.disband_confirm" : "tribe.disband"), () -> { // two presses, as it can't be undone
                if (disbanding) send(TotemActionPayload.DISBAND, "");
                else { disbanding = true; rebuildWidgets(); }
            }));
            end(1, FinePress.word(tr("cancel"), () -> { renaming = disbanding = false; rebuildWidgets(); }), FinePress.gold(tr("save_name"), () -> {
                send(TotemActionPayload.RENAME, name.getValue());
                renaming = false;
            }));
            return;
        }
        List<FinePress> low = new ArrayList<>();
        if (totem.chief() && totem.card().held()) {
            FinePress use = tip(FinePress.gold(totem.card().ability(), () -> send(TotemActionPayload.ABILITY, "")), Component.literal(totem.card().name() + ": " + totem.card().effect()));
            use.active = totem.card().ready();
            low.add(use);
        }
        low.add(FinePress.plaque(Tidepool.tr("tribe.take_meal"), () -> send(TotemActionPayload.TAKE_MEAL, "")));
        List<FinePress> high = new ArrayList<>();
        if (totem.chief() && ClientContest.open() != null) high.add(FinePress.word(Tidepool.tr("contest.title"), () -> minecraft.setScreen(new ContestScreen(totem.pos(), this))));
        if (totem.chief()) high.add(FinePress.word(Tidepool.tr("tribe.rename"), () -> { renaming = true; rebuildWidgets(); }));
        end(1, low.toArray(FinePress[]::new));
        end(0, high.toArray(FinePress[]::new));
    }

    private void kinButtons() {
        FinePress hatch = tip(FinePress.plaque(Tidepool.tr("tribe.hatch"), () -> send(TotemActionPayload.HATCH, "")),
                Component.literal(totem.refusal().isEmpty() ? tr("egg", totem.hatchFood(), totem.hatchDna(), ClientState.dna()) : totem.refusal()));
        hatch.active = totem.refusal().isEmpty();
        Worker k = kin();
        if (k == null) end(1, hatch);
        else end(1, FinePress.gold(tr("meet", Tidepool.fit(font, k.name(), 70)), () -> meet(totem, k.id())), hatch);
        List<FinePress> high = new ArrayList<>();
        if (kinPages() > 1) high.add(FinePress.word(tr("more_kin", kinPage + 1, kinPages()), () -> { kinPage++; rebuildWidgets(); }));
        if (totem.chief() && tabs().command()) high.add(training());
        end(0, high.toArray(FinePress[]::new));
    }

    /** DNA for better kin. */
    private FinePress training() {
        int cost = tabs().nextKinDna(), next = tabs().kinTier() + 1;
        FinePress b = FinePress.word(cost == TribeUpgrades.NEEDS_TOWN ? Tidepool.tr("tribe.kin_needs_town") : cost < 0 ? Tidepool.tr("tribe.kin_trained")
                : Tidepool.tr("tribe.train_kin", next, cost), () -> send(TotemActionPayload.UPGRADE, "kin"));
        b.active = cost >= 0 && ClientState.dna() >= cost;
        if (next <= TribeUpgrades.KIN_TRAINING_BONUS.length) {
            long more = Math.round((TribeUpgrades.KIN_TRAINING_BONUS[next - 1] - (next > 1 ? TribeUpgrades.KIN_TRAINING_BONUS[next - 2] : 0)) * 100);
            tip(b, TribeUpgrades.KinMark.of(next).map(m -> Component.translatable("primordia.ui.tribe.train_kin.tip_mark", more, Component.translatable("primordia.ui.tribe.kin_mark." + m.name().toLowerCase(Locale.ROOT))))
                    .orElseGet(() -> Component.translatable("primordia.ui.tribe.train_kin.tip", more)));
        }
        return b;
    }

    private void workButtons() {
        Role r = role();
        boolean may = tabs().command();
        if (may) {
            FinePress auto = tip(FinePress.word(tr(tabs().auto() ? "auto_on" : "auto_off"), () -> send(TotemActionPayload.AUTO, tabs().auto() ? "off" : "on")), Component.translatable("primordia.ui.jobs.auto_tip"));
            addRenderableWidget(auto).at(w - EDGE - auto.wide(), 9);
        }
        if (r == null || !may) return;
        List<FinePress> high = new ArrayList<>(), low = new ArrayList<>();
        if (r.unlocked()) {
            FinePress less = FinePress.word("-", () -> send(TotemActionPayload.ROLE, r.role() + ":" + (r.target() - 1)));
            less.active = r.target() > 0;
            high.add(less);
            high.add(FinePress.word("+", () -> send(TotemActionPayload.ROLE, r.role() + ":" + (r.target() + 1))));
            if (tabs().auto() && r.locked()) low.add(tip(FinePress.word(tr("hand_back"), () -> send(TotemActionPayload.UNLOCK_JOB, r.role())), Component.translatable("primordia.ui.jobs.lock_tip")));
        }
        var weapon = Weapon.parse(r.weapon());
        if (r.unlocked() && weapon.isPresent()) { // which of the Armoury's weapons the job takes; a click takes the next
            String next = Weapon.values()[(weapon.get().ordinal() + 1) % Weapon.values().length].id();
            low.add(tip(FinePress.word(Tidepool.tr("jobs.weapon", Component.translatable("primordia.msg.tribe.tools.weapon." + weapon.get().id()).getString()), () -> send(TotemActionPayload.WEAPON, r.role() + "|" + next)),
                    Component.translatable("primordia.ui.jobs.weapon_tip." + weapon.get().id())));
        }
        int at = tabs().roles().indexOf(r);
        if (at > 0) low.add(tip(FinePress.word(tr("sooner"), () -> send(TotemActionPayload.MOVE_JOB, r.role() + "|-1")), Component.literal(tr("order_tip"))));
        if (at < tabs().roles().size() - 1) low.add(tip(FinePress.word(tr("later"), () -> send(TotemActionPayload.MOVE_JOB, r.role() + "|1")), Component.literal(tr("order_tip"))));
        if (r.unlocked() && totem.chief()) {
            int cost = r.nextMasteryDna();
            FinePress better = FinePress.word(cost == TribeUpgrades.NEEDS_TOWN ? Tidepool.tr("tribe.needs_town") : cost < 0 ? Tidepool.tr("tribe.mastered") : Tidepool.tr("tribe.master", cost),
                    () -> send(TotemActionPayload.UPGRADE, "mastery:" + r.role()));
            better.active = cost >= 0 && ClientState.dna() >= cost;
            if (cost >= 0) tip(better, Component.translatable("primordia.ui.tribe.master.tip", Math.round(TribeUpgrades.MASTERY_SKILL * 100), cost, ClientState.dna()));
            high.add(0, better);
        }
        end(0, high.toArray(FinePress[]::new));
        end(1, low.toArray(FinePress[]::new));
    }

    private void hutButtons() {
        Hut q = hut();
        if (q == null || !totem.chief()) return;
        if (!tabs().building().isEmpty()) {
            end(1, FinePress.word(tr("stop_building"), () -> send(TotemActionPayload.CANCEL_HUT, "")));
            return;
        }
        List<FinePress> high = new ArrayList<>();
        if (q.styles().size() > 1) high.add(FinePress.word(tr("style", q.styles().get(styleOf(q)).name()), () -> { STYLE.put(q.hut(), styleOf(q) + 1); rebuildWidgets(); }));
        high.add(FinePress.word(tr("turn"), () -> { turns = Blueprint.orientation((turns & Blueprint.MIRROR) | (Blueprint.quarterTurns(turns) + 1) % 4); rebuildWidgets(); }));
        high.add(FinePress.word(tr("flip"), () -> { turns = Blueprint.orientation(turns ^ Blueprint.MIRROR); rebuildWidgets(); }));
        if (spots().size() > 1) high.add(FinePress.word(tr("elsewhere"), () -> { spot++; rebuildWidgets(); }));
        FinePress carry = tip(FinePress.word(tr("carry"), () -> send(TotemActionPayload.PLAN_HUT, q.hut() + "#" + styleOf(q))), Component.literal(tr("carry_tip")));
        FinePress build = FinePress.gold(tr("build_here"), () -> {
            BlockPos at = chosenSpot();
            if (at != null) send(TotemActionPayload.BUILD_HUT, q.hut() + "#" + styleOf(q) + "#" + turns + "#" + at.getX() + "#" + at.getY() + "#" + at.getZ());
        });
        carry.active = q.refusal().isEmpty();
        build.active = q.refusal().isEmpty() && chosenSpot() != null;
        end(0, high.toArray(FinePress[]::new));
        end(1, carry, build);
    }

    private void rivalButtons() {
        FinePress how = FinePress.word(tr("how"), () -> howTo = !howTo).on(() -> howTo);
        Rival r = rival();
        if (r == null) {
            end(1, how);
            return;
        }
        List<FinePress> low = new ArrayList<>(List.of(how));
        int i = tabs().rivals().indexOf(r);
        if (i < scene.rivals().size()) {
            var at = scene.rivals().get(i);
            low.add(tip(FinePress.gold(tr(WayMark.on(r.name()) ? "unmark" : "mark"), () -> { WayMark.toggle(r.name(), at.dim(), at.camp()); rebuildWidgets(); }), Component.literal(tr("mark_tip"))));
        }
        end(1, low.toArray(FinePress[]::new));
        // A met player's tribe: what its chief can be asked.
        List<FinePress> high = new ArrayList<>();
        if (totem.chief()) for (String act : r.acts().isEmpty() ? new String[0] : r.acts().split(","))
            high.add(FinePress.word(Tidepool.tr("tribe.act." + act), () -> {
                minecraft.player.connection.sendCommand("tribe " + act + (act.equals("friend") || act.equals("challenge") ? " " + r.name() : ""));
                onClose();
            }));
        end(0, high.toArray(FinePress[]::new));
    }

    // ---- what is chosen --------------------------------------------------------------------------------------------------

    @Nullable
    private Worker kin() {
        for (Worker k : tabs().workers()) if (k.id().equals(kin)) return k;
        return null;
    }

    @Nullable
    private Role role() {
        for (Role r : tabs().roles()) if (r.role().equals(job)) return r;
        return tabs().roles().isEmpty() ? null : tabs().roles().get(0);
    }

    @Nullable
    private Rival rival() {
        for (Rival r : tabs().rivals()) if (r.name().equals(rival)) return r;
        return nextRival();
    }

    /** The rival furthest on the way to being won. */
    @Nullable
    private static Rival nextRival() {
        return tabs().rivals().stream().filter(r -> !r.won() && !r.mood().equals("player"))
                .max(Comparator.comparingDouble((Rival r) -> r.target() <= 0 ? 0 : r.progress() / (double) r.target()).thenComparingInt(Rival::meter)).orElse(null);
    }

    private void choose(String id) {
        Tidepool.click();
        switch (page) {
            case KIN -> kin = UUID.fromString(id);
            case RIVALS -> rival = id;
            case HUTS -> { hut = id; spot = turns = 0; }
            case WORK -> job = id;
            default -> { return; }
        }
        rebuildWidgets();
    }

    /** The ids that can be stepped through on this page, in order. */
    private List<String> ids() {
        return switch (page) {
            case KIN -> tabs().workers().stream().map(k -> k.id().toString()).toList();
            case WORK -> tabs().roles().stream().map(Role::role).toList();
            case HUTS -> tabs().huts().stream().map(Hut::hut).toList();
            case RIVALS -> tabs().rivals().stream().map(Rival::name).toList();
            default -> List.of();
        };
    }

    private String chosen() {
        return switch (page) {
            case KIN -> kin == null ? "" : kin.toString();
            case WORK -> role() == null ? "" : role().role();
            case HUTS -> hut() == null ? "" : hut().hut();
            default -> rival() == null ? "" : rival().name();
        };
    }

    private void step(int by) {
        List<String> all = ids();
        if (all.isEmpty()) return;
        int at = all.indexOf(chosen());
        String to = all.get(at < 0 ? 0 : Math.floorMod(at + by, all.size()));
        if (page == Page.KIN) { // over the page it stands on
            List<String> here = tabs().workers().stream().map(Worker::id).filter(bodies()::containsKey).map(UUID::toString).toList();
            if (here.contains(to)) kinPage = here.indexOf(to) / (CampShots.ROW * CampShots.ROWS);
        }
        choose(to);
    }

    // ---- the mouse and the keys ------------------------------------------------------------------------------------------

    private record Spot(double x, double y, double w, double h, String id) {
        boolean has(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Spot> pressable = new ArrayList<>();
    private double mx, my;

    @Nullable
    private String under() {
        for (Spot s : pressable) if (s.has(mx, my)) return s.id();
        return null;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        mx = Fine.from(x);
        my = Fine.from(y);
        String id = button == 0 ? under() : null;
        if (id == null) return false;
        if (page == Page.WORK && id.startsWith("kin:")) giveJob(UUID.fromString(id.substring(4)));
        else choose(id);
        return true;
    }

    /** Gives somebody the chosen job for good, or takes that back. */
    private void giveJob(UUID id) {
        Role r = role();
        if (r == null || !r.unlocked() || !tabs().command()) return;
        Tidepool.click();
        boolean has = tabs().workers().stream().anyMatch(k -> k.id().equals(id) && k.pinned() && k.job().equals(r.role()));
        send(TotemActionPayload.PIN, id + "|" + (has ? "" : r.role()));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (dy == 0 || renaming) return false;
        step(dy < 0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (super.keyPressed(key, scan, mods)) return true;
        if (name == null && minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        return false;
    }

    // ---- drawing ---------------------------------------------------------------------------------------------------------

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void removed() { if (!(minecraft.screen instanceof CampView.Shown)) CampView.end(); }

    /** Struck while they look round the camp, the player is back in their own eyes at once. */
    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.player.hurtTime > 0 || !minecraft.player.isAlive()) onClose();
        else gather();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float pt) {}

    @Nullable private List<String> tip;
    private final List<Tag> tags = new ArrayList<>();

    /** A name over something in the world: where, up to two lines, and what a click on it chooses ("" for nothing). */
    private record Tag(double x, double y, String line, int colour, String under, int underColour, boolean chosen, String id) {
        int high() { return under.isEmpty() ? 12 : 22; }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        mx = Fine.from(mouseX);
        my = Fine.from(mouseY);
        tip = null;
        tags.clear();
        String hot = under();
        pressable.clear();
        try (Fine f = Fine.open(g)) {
            g.fillGradient(0, 0, (int) Math.ceil(w), 60, 0x8A120B08, 0x00120B08);
            f.shade(0, factsY() - 34, w, h - factsY() + 34, 0xC8120B08, true);
            switch (page) {
                case CAMP -> drawCamp(f);
                case KIN -> drawKin(f, hot);
                case WORK -> drawWork(f, pt, hot);
                case HUTS -> drawHuts(f);
                case RIVALS -> drawRivals(f, hot);
            }
            drawTags(f);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, pt);
        if (tip != null) Theme.TRIBE.tooltip(g, font, tip, mouseX, mouseY, width, height);
    }

    /** The name of the page, and the lines under it. */
    private double head(Fine f, String title) {
        f.say(Tidepool.title(Tidepool.fitTitle(font, title, (int) (w * 0.6))), EDGE, 9, WHITE, 0);
        return 24;
    }

    /** A line that is cut off where it has no more room; the mouse over it says all of it. */
    private void line(Fine f, String text, double x, double y, double room, int colour) {
        String fit = Tidepool.fit(font, text, (int) Math.max(20, room));
        f.say(Component.literal(fit), x, y, colour, 0);
        if (fit.equals(text) || mx < x || mx > x + room || my < y - 1 || my > y + 10) return;
        tip = font.getSplitter().splitLines(text, 200, net.minecraft.network.chat.Style.EMPTY).stream().map(q -> q.getString().strip()).toList();
    }

    /** The lines under the page's name have the whole of a narrow window. */
    private double headRoom() { return w < 300 ? w - 2 * EDGE : w * 0.6; }

    private double fact(Fine f, String icon, String text, double y, int colour) {
        f.icon(icon, EDGE, y);
        line(f, text, EDGE + 12, y, headRoom(), colour);
        return y + 12;
    }

    /** The two lines about what is chosen, as far as the buttons at their end. */
    private void facts(Fine f, String first, int colour, String second, int under) {
        line(f, first, factsX(), factsY(), room[0] - factsX(), colour);
        line(f, second, factsX(), factsY() + 13, room[1] - factsX(), under);
    }

    private void drawTags(Fine f) {
        tags.sort(Comparator.comparing((Tag t) -> !t.chosen()).thenComparing(Comparator.comparingDouble((Tag t) -> t.y()).reversed())); // the chosen one and then the lowest stay put, and others make way upward
        List<Spot> laid = new ArrayList<>();
        for (Tag t : tags) {
            double tw = Math.max(font.width(t.line()), font.width(t.under())) + 8, x = Math.clamp(t.x() - tw / 2, EDGE, Math.max(EDGE, w - EDGE - tw)), y = Math.min(t.y() - t.high(), factsY() - 22 - t.high());
            for (int tries = 0; tries < 12; tries++) {
                double low = y;
                Spot over = null;
                for (Spot s : laid) if (x < s.x() + s.w() + 2 && s.x() < x + tw + 2 && low < s.y() + s.h() + 1 && s.y() < low + t.high() + 1) over = s;
                if (over == null) break;
                y = over.y() - t.high() - 2;
            }
            if (y < 38 && x < w * 0.5 || y < 4) continue; // it would lie on the page's own lines
            Spot s = new Spot(x, y, tw, t.high(), t.id());
            laid.add(s);
            boolean hot = !t.id().isEmpty() && s.has(mx, my);
            f.box(x, y, tw, t.high(), hot ? 0xC0281A12 : 0x96160F0B);
            if (t.chosen()) f.box(x, y + t.high(), tw, 1, GOLD);
            f.say(Component.literal(t.line()), x + tw / 2, y + 2, hot ? GOLD : t.colour(), 0.5);
            if (!t.under().isEmpty()) f.say(Component.literal(t.under()), x + tw / 2, y + 12, t.underColour(), 0.5);
            if (!t.id().isEmpty()) pressable.add(s);
        }
    }

    /** A name over a spot in the world, if it is in sight. */
    private void tag(Vec3 at, String line, int colour, String under, int underColour, boolean chosen, String id) {
        double[] s = CampView.on(at);
        if (s == null) return;
        if (chosen) s[1] = Math.max(s[1], 62 / h); // what is chosen keeps its name, also with its top out of the picture
        if (s[0] < -0.02 || s[0] > 1.02 || s[1] < 0 || s[1] > 1) return;
        tags.add(new Tag(s[0] * w, s[1] * h, line, colour, under, underColour, chosen, id));
    }

    private double tileX(int i) { return EDGE + (i - first()) * STEP; }

    /** One place on the shelf, if it is in the window. */
    private boolean tile(Fine f, int i, boolean on, String id) {
        if (i < first() || i >= first() + fits()) return false;
        double x = tileX(i), y = h - 38;
        Spot s = new Spot(x - 1, y - 1, STEP - 2, Fine.FRAME + 3, id);
        f.box(x + 1, y + 1, Fine.FRAME - 2, Fine.FRAME - 2, 0xC02F231C);
        pressable.add(s);
        f.frame(on ? "on" : s.has(mx, my) ? "hot" : "", x, y);
        return true;
    }

    private void item(Fine f, ItemStack what, double x, double y) {
        f.g.pose().pushPose();
        f.g.pose().translate(x + 2.5, y + 2.5, 0);
        f.g.renderItem(what, 0, 0);
        f.g.pose().popPose();
    }

    private void drawCamp(Fine f) {
        double y = head(f, totem.name());
        int eats = Math.max(1, TribeRules.upkeep(totem.population())), days = totem.food() / eats;
        y = fact(f, "heart_social", tr("kin_room", totem.population(), totem.cap()), y, WHITE);
        y = fact(f, "food", totem.starving() ? Tidepool.tr("tribe.hungry") : days == 0 ? tr("food_none", totem.food(), totem.foodCap()) : tr(days == 1 ? "food_day" : "food_days", days, totem.food(), totem.foodCap()), y,
                totem.starving() || days == 0 ? BAD : WHITE);
        if (totem.troops() > 0) y = fact(f, "role_guard", Tidepool.tr("tribe.upkeep_troops", totem.troops()), y, SOFT);
        if (totem.freeLeft() > 0) y = fact(f, "dna", Tidepool.tr("tribe.free_left", totem.freeLeft()), y, GOOD);
        line(f, tr("trait", totem.style(), totem.ability()), EDGE, y + 2, w * 0.55, SOFT);
        y += 14;
        line(f, tr("since", totem.foundedDay() + 1, String.format(Locale.ROOT, "%.1f", totem.show() / 10.0)), EDGE, y, w * 0.55, SOFT);
        poleLines(f);
        if (renaming) return;
        var contest = totem.chief() ? ClientContest.open() : null;
        var powers = totem.powers();
        if (contest != null) line(f, Tidepool.tr("contest.prize_is", dev.primordia.neoforge.client.editor.WeaponDrawing.title(contest.prize(), contest.quality())), EDGE, wordsY() - 16, w * 0.7, GOLD);
        else if (tabs().total() > 0 && tabs().won() >= tabs().total() && totem.population() >= TribeRules.TOWN_MEMBERS) line(f, Tidepool.tr("tribe.ready_town"), EDGE, wordsY() - 16, w - 2 * EDGE, GOOD);
        if (!powers.held()) {
            facts(f, tr("feed"), WHITE, tr("feed_sneak"), SOFT);
            return;
        }
        double half = (Math.min(room[0], room[1]) - EDGE) / 2;
        boolean one = half < 120;
        power(f, powers.diet(), powers.dietReady(), EDGE, factsY(), one ? half * 2 : half - 8, one);
        power(f, powers.path(), powers.pathReady(), one ? EDGE : EDGE + half, one ? factsY() + 13 : factsY(), one ? half * 2 : half - 8, one);
    }

    /** One of the chief's two powers, used from the order wheel: its name, and what it does or that it is spent for today. */
    private void power(Fine f, String id, boolean ready, double x, double y, double room, boolean one) {
        String name = Tidepool.tr("chief_power." + id), does = Tidepool.tr(ready ? "chief_power." + id + ".effect" : "chief_power.used");
        if (one) {
            line(f, name + ": " + does, x, y, room, ready ? WHITE : SOFT);
            return;
        }
        line(f, name, x, y, room, ready ? WHITE : SOFT);
        line(f, does, x, y + 13, room, SOFT);
    }

    /** Lines from the Totem to the rivals it has won, and who may be next. */
    private void poleLines(Fine f) {
        double[] dir = look().dir();
        Vec3 pole = Vec3.atBottomCenterOf(totem.pos()).add(dir[1] * 0.45, 0, -dir[0] * 0.45);
        List<String> says = new ArrayList<>();
        for (Rival r : tabs().rivals()) if (r.won() && says.size() < 5) says.add(tr(r.route().isEmpty() ? "won" : "won_" + r.route(), r.name()));
        int won = says.size();
        Rival next = nextRival();
        if (next != null) says.add(tr("next", next.name(), Reputation.band(next.meter()).displayName.toLowerCase(Locale.ROOT)));
        if (tabs().total() > tabs().won()) says.add(tr("heads", tabs().total()));
        double last = Double.MAX_VALUE;
        for (int i = 0; i < says.size(); i++) {
            double[] s = CampView.on(pole.add(0, 0.35 + 1.45 * i / Math.max(1, says.size() - 1), 0));
            if (s == null) return;
            double px = s[0] * w, py = Math.min(s[1] * h, last - 14), x = px + 34;
            last = py;
            if (px < 0 || x > w - 60) return;
            boolean on = i == won && next != null;
            f.box(px, py, 31, 0.5, on ? GOLD : SOFT);
            String t = Tidepool.fit(font, says.get(i), (int) (w - EDGE - x - 4));
            f.box(x - 3, py - 5, font.width(t) + 7, 11, 0x96160F0B);
            f.say(Component.literal(t), x, py - 3, on ? GOLD : i < won ? WHITE : SOFT, 0);
        }
    }

    private void drawKin(Fine f, @Nullable String hot) {
        double y = head(f, tr("page.kin"));
        line(f, tr("kin_of", totem.population(), totem.cap()), EDGE, y, headRoom(), SOFT);
        if (totem.freeLeft() > 0) line(f, Tidepool.tr("tribe.free_left", totem.freeLeft()), EDGE, y += 12, headRoom(), GOOD);
        List<String> away = tabs().workers().stream().filter(k -> !bodies().containsKey(k.id())).map(Worker::name).toList();
        if (!away.isEmpty()) line(f, tr("away", String.join(", ", away)), EDGE, y + 12, headRoom(), SOFT);
        for (Standing s : standing) {
            Worker k = tabs().workers().stream().filter(q -> q.id().toString().equals(s.id())).findFirst().orElse(null);
            if (k == null) continue;
            boolean on = k.id().equals(kin);
            Vec3 at = s.feet().add(0, s.tall() + 0.45, 0);
            tag(at, k.name(), on ? GOLD : k.health() < k.maxHealth() * 0.5f ? BAD : WHITE, on || s.id().equals(hot) ? TotemScreen.activityText(k) : "", k.reason().isEmpty() ? SOFT : BAD, on, s.id());
        }
        Worker k = kin();
        if (tabs().workers().isEmpty()) facts(f, Tidepool.tr("tribe.no_members"), WHITE, "", SOFT);
        else if (k == null) facts(f, tr("pick_kin"), WHITE, totem.refusal().isEmpty() ? tr("egg", totem.hatchFood(), totem.hatchDna(), ClientState.dna()) : totem.refusal(), totem.refusal().isEmpty() ? SOFT : BAD);
        else {
            String health = k.health() < k.maxHealth() - 0.5f ? tr("hurt", Math.round(k.health()), Math.round(k.maxHealth())) : "";
            String job = TotemScreen.jobName(k.job().isEmpty() ? dev.primordia.core.sim.Roles.IDLE : k.job());
            facts(f, k.name() + (k.kin() ? "" : ", " + Tidepool.tr("tribe.companion").toLowerCase(Locale.ROOT)) + (k.weapon().isEmpty() ? "" : ", " + k.weapon()), GOLD,
                    job + ". " + TotemScreen.activityText(k) + (health.isEmpty() ? "" : ". " + health), k.reason().isEmpty() ? SOFT : BAD);
        }
    }

    private void drawWork(Fine f, float pt, @Nullable String hot) {
        double y = head(f, tr("page.work"));
        var n = tabs().needs();
        line(f, n.pulling().isEmpty() ? tr("no_need") : Tidepool.tr("jobs.pulling." + n.pulling(), n.hands()), EDGE, y, headRoom(), n.pulling().isEmpty() ? SOFT : GOLD);
        if (tabs().idle() > 0) line(f, Tidepool.tr("tribe.idle", tabs().idle()), EDGE, y += 12, headRoom(), SOFT);
        if (!tabs().command()) line(f, Tidepool.tr("tribe.no_command"), EDGE, y + 12, headRoom(), SOFT);
        else if (tabs().boards() > 0) line(f, Tidepool.tr("jobs.boards", tabs().boards()), EDGE, y + 12, headRoom(), SOFT);
        Role r = role();
        for (Worker k : tabs().workers()) {
            CreatureEntity c = bodies().get(k.id());
            if (c == null) continue;
            boolean in = r != null && k.job().equals(r.role()), over = ("kin:" + k.id()).equals(hot);
            String does = TotemScreen.activityText(k);
            int colour = k.reason().isEmpty() ? SOFT : BAD;
            Vec3 at = c.getPosition(pt).add(0, c.getBbHeight() + 0.5, 0);
            if (in || over) tag(at, k.name() + (k.pinned() ? " \u2691" : ""), in ? GOLD : WHITE, does, colour, in, "kin:" + k.id());
            else tag(at, does, colour, "", 0, false, "kin:" + k.id());
        }
        for (int i = 0; i < tabs().roles().size(); i++) {
            Role q = tabs().roles().get(i);
            if (!tile(f, i, q == r, q.role())) continue;
            double x = tileX(i), ty = h - 38;
            item(f, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(q.icon()))), x, ty);
            if (!q.unlocked()) f.box(x + 1, ty + 1, Fine.FRAME - 2, Fine.FRAME - 2, 0xA0140D0B);
            else f.say(Component.literal(String.valueOf(q.count())), x + Fine.FRAME / 2.0 + 0.5, ty + 24, q.count() < q.target() ? GOLD : q.count() == 0 ? SOFT : WHITE, 0.5);
        }
        if (r == null) return;
        String title = TotemScreen.jobName(r.role()) + (r.mastery() > 0 ? " " + "\u2605".repeat(r.mastery()) : "") + (r.unlocked() ? "  " + tr("of", r.count(), r.target()) : "");
        String today = r.today() > 0 ? TotemScreen.today(r) : "";
        facts(f, title + (today.isEmpty() ? "" : "  " + today), GOLD, !r.unlocked() ? r.hint() : Character.toUpperCase(TotemScreen.does(r.role()).charAt(0)) + TotemScreen.does(r.role()).substring(1) + (tabs().command() ? " " + tr("click_kin") : ""), SOFT);
    }

    private void drawHuts(Fine f) {
        double y = head(f, tr("page.huts"));
        line(f, tabs().building().isEmpty() ? tr("huts_stand", scene.huts().size()) : tabs().building(), EDGE, y, headRoom(), tabs().building().isEmpty() ? SOFT : GOLD);
        if (!tabs().camp().isEmpty()) line(f, tabs().camp(), EDGE, y + 12, headRoom(), SOFT);
        Hut q = hut();
        for (var s : scene.huts()) {
            HutKind kind = HutKind.parse(s.kind()).orElse(null);
            if (kind == null) continue;
            String under = kind == HutKind.LARDER ? tr("food_of", totem.food(), totem.foodCap()) : kind == HutKind.DEN && totem.cap() > totem.population() ? tr("room_for", totem.cap() - totem.population()) : "";
            tag(Vec3.atBottomCenterOf(s.top()).add(0, 0.6, 0), kind.title(), WHITE, under, SOFT, false, kind.id());
        }
        Blueprint bp = blueprint(q);
        BlockPos at = tabs().building().isEmpty() ? chosenSpot() : null;
        if (at != null && bp != null) tag(Vec3.atBottomCenterOf(at).add(0, bp.sizeY() + 0.6, 0), tr("here", q.title()), GOLD, "", 0, true, "");
        for (int i = 0; i < tabs().huts().size(); i++) {
            Hut t = tabs().huts().get(i);
            if (!tile(f, i, t == q, t.hut())) continue;
            double x = tileX(i);
            item(f, picture(t.hut()), x, h - 38);
            f.say(Component.literal(t.built() + "/" + t.limit()), x + Fine.FRAME / 2.0 + 0.5, h - 14, t.built() >= t.limit() ? GOOD : SOFT, 0.5);
        }
        if (q == null) return;
        String missing = q.styles().isEmpty() ? q.missing() : q.styles().get(styleOf(q)).missing();
        // Builders gather their own wood and stone, so what the stores lack only takes longer.
        String cost = tr("costs", q.food()) + " " + (missing.isEmpty() ? Tidepool.tr("tribe.hut_stocked") + "." : tr("gather", missing));
        boolean building = !tabs().building().isEmpty();
        facts(f, q.title() + ": " + q.effect(), GOLD, building ? tabs().building() : !q.refusal().isEmpty() ? q.refusal() : totem.chief() && at == null ? tr("no_spot") : cost,
                building ? SOFT : !q.refusal().isEmpty() || totem.chief() && at == null ? BAD : missing.isEmpty() ? GOOD : SOFT);
        if (!q.styles().isEmpty() && mx >= factsX() && mx < room[1] && my >= factsY() + 12 && my < factsY() + 23) {
            List<String> all = new ArrayList<>(List.of(cost));
            for (var m : q.styles().get(styleOf(q)).mats())
                all.add(Math.min(m.have(), m.need()) + " / " + m.need() + "  " + Component.translatable(BuiltInRegistries.ITEM.get(ResourceLocation.parse(m.item())).getDescriptionId()).getString());
            tip = all;
        }
    }

    private void drawRivals(Fine f, @Nullable String hot) {
        double y = head(f, tr("page.rivals"));
        line(f, tr("won_of", tabs().won(), tabs().total()), EDGE, y, w * 0.7, SOFT);
        if (howTo) {
            int wide = (int) Math.min(300, w * 0.75);
            List<String> lines = new ArrayList<>();
            for (String route : new String[]{"raid", "trade", "trials"})
                for (var part : font.getSplitter().splitLines(Tidepool.tr("tribe.how." + route), wide, net.minecraft.network.chat.Style.EMPTY)) lines.add(part.getString().strip());
            f.box(EDGE - 4, y + 12, wide + 8, lines.size() * 11 + 5, 0xB0160F0B);
            for (String s : lines) f.say(Component.literal(s), EDGE, y += 11 + (y < 30 ? 4 : 0), WHITE, 0);
        }
        Rival r = rival();
        for (Standing s : standing) for (Rival q : tabs().rivals()) if (q.name().equals(s.id()) && (!howTo || q == r))
            tag(s.feet().add(0, s.tall() + 0.6, 0), q.name(), q == r ? GOLD : WHITE, mood(q), Reputation.band(q.won() ? 100 : q.meter()).colour, q == r, q.name());
        for (int i = 0; i < tabs().rivals().size(); i++) {
            Rival q = tabs().rivals().get(i);
            if (!tile(f, i, q == r, q.name())) continue;
            double x = tileX(i), ty = h - 38;
            var body = i < scene.rivals().size() && scene.rivals().get(i).body() != 0 ? ClientGenomes.get(scene.rivals().get(i).body()) : null;
            if (body != null) f.framed(FaceStills.Who.of(body), q == r ? "on" : q.name().equals(hot) ? "hot" : "", x, ty);
            else f.box(x + 6, ty + 6, 9, 9, 0xFF000000 | q.colour());
            f.box(x + 1, ty + 23, Fine.FRAME - 2, 2, Reputation.band(q.won() ? 100 : q.meter()).colour);
        }
        if (r == null) {
            facts(f, tabs().rivals().isEmpty() ? Tidepool.tr("tribe.no_rivals") : tr("all_won"), WHITE, "", SOFT);
            return;
        }
        String way = r.route().isEmpty() || r.target() <= 0 || r.won() ? "" : ". " + (!r.route().equals("raid") && r.progress() >= r.target() ? tr("offers") : tr("way", Tidepool.tr("tribe.route." + r.route()), r.progress(), r.target()));
        String prize = r.prize().isEmpty() ? "" : ". " + Tidepool.tr("tribe.rival_prize", r.prize());
        String who = Tidepool.tr("tribe.rival_line", r.members(), r.trait() + (r.hidden().isEmpty() ? "" : ", " + r.hidden())) + (r.bonds().isEmpty() ? "" : ". " + r.bonds());
        facts(f, r.name() + ": " + mood(r) + way + prize, GOLD, (r.where().isEmpty() ? "" : r.where() + ". ") + who, SOFT);
    }

    private static String mood(Rival r) { return r.won() ? Tidepool.tr("tribe.rival_won") : Tidepool.bandName(r.meter()); }
}
