package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.tribe.CampShots.Page;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutRules;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.core.tribe.Weapon;
import dev.primordia.core.work.Blueprint;
import dev.primordia.neoforge.civ.HallDoors;
import dev.primordia.neoforge.client.ui.FaceStills;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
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
import dev.primordia.neoforge.tribe.CampGround;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.work.Blueprints;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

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
 * hut where it would go, and Rivals has the other chiefs round your fire, the warmest nearest. A town's people and their work are
 * {@link TownLifeScreen}'s, and founding a tribe is {@link FoundScreen}'s. The server checks everything asked for and sends the screen's facts again.
 */
public class CampScreen extends SceneScreen implements Slides {
    /** Where things are, sent just before the screen opens. */
    public static CampScenePayload scene = CampScenePayload.EMPTY;

    private static final Page[] PAGES = Page.values();

    private Page page;
    /** The views worked out so far, by page and what is shown on it. */
    private final Map<String, Look> looks = new HashMap<>();

    @Nullable private UUID kin;
    private int kinPage;
    @Nullable private String job, rival;
    /** Whether the view is close to the chosen rival's chief, and not on all of them. */
    private boolean near;
    /** The hut last looked at, and the style of each, are kept while the game runs. */
    private static String hut = HutKind.DEN.id();
    private static final Map<String, Integer> STYLE = new HashMap<>();
    private int turns;
    private boolean renaming, disbanding, moving, levelling, howTo;
    @Nullable private EditBox name;

    CampScreen(OpenTotemPayload totem, Page page) {
        super(Component.translatable("primordia.ui.tribe_camp.title"), totem);
        this.page = page;
    }

    /** Opens the screen, or brings it up to date where it is open for this Totem. */
    static void open(OpenTotemPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        int asked = NestFrame.takeAsked();
        if (mc.screen instanceof CampScreen s && s.totem.pos().equals(msg.pos())) s.told(msg);
        else mc.setScreen(new CampScreen(msg, asked >= NestFrame.TAB_TRIBE ? PAGES[asked - NestFrame.TAB_TRIBE] : TotemScreen.tabs.jobsFirst() ? Page.WORK : Page.CAMP));
    }

    private static String tr(String key, Object... args) { return Tidepool.tr("tribe_camp." + key, args); }

    /** Turns to a page. */
    void show(Page to) {
        page = to;
        near = false;
        renaming = disbanding = moving = levelling = false;
        rebuildWidgets();
    }

    /** The first press of Move camp: what comes and what stays, and the question. Nothing is packed yet. */
    void askToMove() {
        moving = true;
        rebuildWidgets();
    }

    /** Opens one kin's own page. */
    static void meet(OpenTotemPayload totem, UUID id) { Minecraft.getInstance().setScreen(new KinScreen(totem, id)); }

    /** For the pictures: opens the page of the first kin in sight. */
    void meetFirst() { tabs().workers().stream().filter(k -> bodies().containsKey(k.id())).findFirst().ifPresent(k -> meet(totem, k.id())); }

    // ---- where things are ------------------------------------------------------------------------------------------------

    /** The fire's middle; where there is none, a spot before the Totem. */
    private double[] fire(double[] dir) {
        BlockPos f = scene.fire(), t = totem.pos();
        if (!f.equals(t) && f.closerThan(t, 24)) return new double[]{f.getX() + 0.5, f.getY(), f.getZ() + 0.5};
        double[] at = foot();
        return new double[]{at[0] + dir[0] * 2.5, at[1], at[2] + dir[1] * 2.5};
    }

    /** How a page is looked at: the way from the fire to the viewer, the middle that people stand round, and the view itself. */
    private record Look(double[] dir, double[] middle, CampShots.Shot shot) {}

    // ---- the rivals' chiefs ----------------------------------------------------------------------------------------------

    /** The chiefs round the fire: the view of all of them, and where each stands, or null for a player's tribe, which has no body here. */
    private record Ring(Look look, List<Vec3> feet) {}

    private String ringFor = "";
    @Nullable private Ring ring;
    private final Map<Integer, CampShots.Shot> closeTo = new HashMap<>();

    /** How large the chiefs are drawn. */
    private static final float CHIEF = 1.1f;

    /** The chiefs' bodies, in the order of the rivals, with null for those without one. */
    private List<CreatureEntity> chiefs() {
        List<CreatureEntity> out = new ArrayList<>();
        for (int i = 0; i < tabs().rivals().size(); i++) {
            long body = i < scene.rivals().size() ? scene.rivals().get(i).body() : 0;
            out.add(made("rival " + i, body == 0 ? null : ClientGenomes.get(body)));
        }
        return out;
    }

    private static double drawn(CreatureEntity c) { return CHIEF / Math.max(0.1f, c.getScale() * c.getAgeScale()); }

    /** The corners of somebody who stands there, whichever way they are turned. */
    private static List<double[]> corners(CreatureEntity c, Vec3 feet) {
        double tall = Math.max(0.6, c.getBbHeight() * drawn(c)), half = Math.max(tall, size(c) * drawn(c)) / 2;
        List<double[]> out = new ArrayList<>();
        for (double x : new double[]{-half, half}) for (double z : new double[]{-half, half}) for (double y : new double[]{0, tall}) out.add(new double[]{feet.x + x, feet.y + y, feet.z + z});
        return out;
    }

    /** What of somebody should be in sight. */
    private static List<Vec3> parts(CreatureEntity c, Vec3 feet) {
        double tall = Math.max(0.6, c.getBbHeight() * drawn(c));
        return List.of(feet.add(0, tall * 0.4, 0), feet.add(0, tall * 0.85, 0));
    }

    /** The view of all these spots, clear of the page's words. */
    private CampShots.Shot whole(List<double[]> spots, double[] dir, double down, double fov) {
        return CampShots.whole(spots, dir, down, fov, w / h, Math.min(0.2, 62 / h), Math.min(0.36, (h - low() + 4) / h));
    }

    /** The view that shows the most of all the chiefs. Each is wholly in it, so it is as far off as that takes. */
    private Ring ring(List<CreatureEntity> chiefs) {
        String key = meters() + "#" + chiefs.stream().map(c -> c == null ? 0 : c.getId()).toList() + "#" + w + "#" + h;
        if (ring != null && key.equals(ringFor)) return ring;
        ringFor = key;
        closeTo.clear();
        BlockPos t = totem.pos(), lit = scene.fire().closerThan(t, 24) ? scene.fire() : t;
        double[] first = CampShots.dir(t.getX(), t.getZ(), lit.getX(), lit.getZ(), minecraft.player.getYRot());
        double wide = CampShots.spread(chiefs.stream().filter(c -> c != null).mapToDouble(c -> size(c) * drawn(c)).max().orElse(1)), best = Double.NEGATIVE_INFINITY;
        for (int eighths : new int[]{0, 1, -1, 2, -2, 3, -3, 4}) for (double closer : new double[]{1, 0.75}) {
            double[] dir = CampShots.turned(first, eighths), fire = fire(dir);
            List<double[]> at = CampShots.round(fire, dir, meters(), wide * closer), spots = new ArrayList<>();
            List<Vec3> feet = new ArrayList<>(), see = new ArrayList<>();
            spots.add(fire);
            for (int i = 0; i < chiefs.size(); i++) {
                CreatureEntity c = chiefs.get(i);
                Vec3 to = c == null ? null : free(at.get(i), dir);
                feet.add(to);
                if (c == null) continue;
                spots.addAll(corners(c, to));
                see.addAll(parts(c, to));
            }
            for (double down : new double[]{16, 26, 38, 52}) for (double fov : new double[]{55, 70}) {
                CampShots.Shot s = whole(spots, dir, down, fov);
                double good = CampView.shows(s, see) - CampShots.trouble(eighths, (down - 16) / 12, 0) - (closer < 1 ? 0.1 : 0) - (fov > 55 ? 0.08 : 0);
                if (good > best) {
                    best = good;
                    ring = new Ring(new Look(dir, fire, s), feet);
                }
            }
        }
        return ring;
    }

    /** The best view of one chief, from the side of the fire if that shows them. */
    private CampShots.Shot close(int i, List<CreatureEntity> chiefs, Ring all) {
        return closeTo.computeIfAbsent(i, z -> {
            CreatureEntity c = chiefs.get(i);
            Vec3 feet = all.feet().get(i);
            double[] fire = all.look().middle(), f = {feet.x, feet.y, feet.z}, first = CampShots.dir(f[0], f[2], fire[0], fire[2], 0);
            double best = Double.NEGATIVE_INFINITY;
            CampShots.Shot found = all.look().shot();
            for (int eighths : new int[]{0, 1, -1, 2, -2, 3, -3, 4}) for (double down : new double[]{10, 20, 32, 46}) {
                CampShots.Shot s = whole(corners(c, feet), CampShots.turned(first, eighths), down, 50);
                double good = CampView.shows(s, parts(c, feet)) - CampShots.trouble(eighths, (down - 10) / 12, 0) - 0.15 * CampShots.smoke(s.eye(), f, fire);
                for (int k = 0; k < chiefs.size(); k++) {
                    CreatureEntity o = chiefs.get(k);
                    if (k == i || o == null) continue;
                    Vec3 mid = all.feet().get(k).add(0, o.getBbHeight() * drawn(o) / 2, 0);
                    if (CampShots.inTheWay(s.eye(), s.at(), s.fov(), new double[]{mid.x, mid.y, mid.z}, size(o) * drawn(o) / 2)) good -= 0.5;
                }
                if (good > best) {
                    best = good;
                    found = s;
                }
            }
            return found;
        });
    }

    /** For the pictures: goes close to one rival's chief. */
    void near(int i) {
        rival = ids().get(i);
        near = true;
        rebuildWidgets();
    }

    private void gatherRivals() {
        List<CreatureEntity> chiefs = chiefs();
        Ring all = ring(chiefs);
        int on = near ? ids().indexOf(chosen()) : -1;
        boolean close = on >= 0 && chiefs.get(on) != null;
        CampShots.Shot shot = close ? close(on, chiefs, all) : all.look().shot();
        CampView.to(shot);
        double[] fire = all.look().middle(), eye = all.look().shot().eye(), between = {(fire[0] + eye[0]) / 2, 0, (fire[2] + eye[2]) / 2};
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Set<Integer> out = new HashSet<>();
        bodies().values().forEach(c -> out.add(c.getId()));
        for (int i = 0; i < chiefs.size(); i++)
            if (chiefs.get(i) != null) stand(cast, now, ids().get(i), chiefs.get(i), all.feet().get(i), close && i == on ? shot.eye() : between, CHIEF);
        cast(cast, now, out, shot.eye());
    }

    /** The best view of this page: from the fire's side and low if that shows enough, else from further round or higher up. */
    private Look look() {
        String key = page + (page == Page.KIN ? "#" + shownKin().size() : "");
        Look was = looks.get(key);
        if (was != null) return was;
        BlockPos t = totem.pos(), lit = scene.fire().closerThan(t, 24) ? scene.fire() : t;
        double[] first = CampShots.dir(t.getX(), t.getZ(), lit.getX(), lit.getZ(), minecraft.player.getYRot());
        double reach = reach(), best = Double.NEGATIVE_INFINITY;
        for (int eighths : new int[]{0, 1, -1, 2, -2, 3, -3, 4}) {
            double[] dir = CampShots.turned(first, eighths), foot = foot();
            for (double out : page == Page.KIN ? new double[]{0, 4, 7} : new double[]{0}) {
                double[] fire = fire(dir), middle = {fire[0] + dir[0] * out, fire[1], fire[2] + dir[1] * out};
                List<Vec3> see = seen(dir, middle);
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
    private List<Vec3> seen(double[] dir, double[] middle) {
        List<Vec3> out = new ArrayList<>();
        Vec3 pole = Vec3.atBottomCenterOf(totem.pos());
        double tall = Math.clamp(size(), 0.8, 3);
        switch (page) {
            case CAMP -> {
                for (double up : new double[]{0.3, 1, 1.9}) out.add(pole.add(dir[0] * 0.8, up, dir[1] * 0.8));
                if (!scene.fire().equals(totem.pos())) out.add(Vec3.atBottomCenterOf(scene.fire()).add(0, 0.9, 0));
            }
            case KIN -> {
                List<double[]> at = CampShots.rows(middle, dir, Math.max(1, shownKin().size()), size());
                for (double[] a : at) for (double up : new double[]{0.4, 0.85}) out.add(free(a, dir).add(0, tall * up, 0));
            }
            default -> {
                out.add(pole.add(dir[0] * 0.8, 1.6, dir[1] * 0.8));
                for (int x = -6; x <= 6; x += 4) for (int z = -6; z <= 6; z += 4) out.add(floor(new double[]{pole.x + x, pole.y, pole.z + z}).add(0, 0.8, 0));
            }
        }
        return out;
    }

    private static List<Integer> meters() { return tabs().rivals().stream().map(r -> r.won() ? 100 : r.meter()).toList(); }

    /** How large the kin are, in blocks. */
    private double size() {
        return bodies().values().stream().mapToDouble(SceneScreen::size).average().orElse(1.2);
    }

    /** How far from the Totem the huts lie. */
    private double reach() {
        double far = 9;
        for (CampScenePayload.Hut q : scene.huts()) if (q.top().closerThan(totem.pos(), 24)) far = Math.max(far, Math.hypot(q.top().getX() - totem.pos().getX(), q.top().getZ() - totem.pos().getZ()) + 3);
        return far;
    }

    private static Vec3 floor(double[] at) { return CampView.floor(at); }

    private static Vec3 free(double[] at, double[] dir) { return CampView.free(at, dir); }

    // ---- who stands in the picture ---------------------------------------------------------------------------------------

    /** The kin on this page of them. */
    private List<Worker> shownKin() {
        List<Worker> here = tabs().workers().stream().filter(k -> bodies().containsKey(k.id())).toList();
        int per = CampShots.ROW * CampShots.ROWS, pages = kinPages();
        kinPage = Math.floorMod(kinPage, pages);
        return here.subList(Math.min(here.size(), kinPage * per), Math.min(here.size(), kinPage * per + per));
    }

    private int kinPages() { return Math.max(1, Math.ceilDiv((int) tabs().workers().stream().filter(k -> bodies().containsKey(k.id())).count(), CampShots.ROW * CampShots.ROWS)); }

    @Override
    void gather() {
        CampView.withoutBeam(page == Page.HUTS); // it would hang right before the ground this page is about
        CampView.withoutSmoke(page == Page.KIN || page == Page.RIVALS);
        CampView.more(placing() ? this::plot : null);
        if (page == Page.RIVALS) gatherRivals();
        else gatherCamp();
        showGhost();
    }

    private void gatherCamp() {
        Look look = look();
        CampView.to(page == Page.HUTS ? moved(look.shot()) : look.shot());
        double[] dir = look.dir(), fire = look.middle(), eye = look.shot().eye();
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Set<Integer> out = new HashSet<>();
        if (page == Page.KIN) bodies().values().forEach(c -> out.add(c.getId()));
        if (page == Page.KIN) {
            List<Worker> who = shownKin();
            List<double[]> at = CampShots.rows(fire, dir, who.size(), size());
            for (int i = 0; i < who.size(); i++) {
                CreatureEntity c = bodies().get(who.get(i).id());
                stand(cast, now, who.get(i).id().toString(), c, free(at.get(i), dir), eye, c.getScale() * c.getAgeScale());
            }
        }
        cast(cast, now, out, eye);
    }

    // ---- a hut where it would go -----------------------------------------------------------------------------------------

    private int styleOf(Hut q) {
        if (CampGround.wet(minecraft.level, totem.pos())) return HutKind.REEF;
        return Math.floorMod(STYLE.getOrDefault(q.hut(), 0), Math.max(1, q.styles().size()));
    }

    @Nullable
    private Hut hut() {
        for (Hut q : tabs().huts()) if (q.hut().equals(hut)) return q;
        return tabs().huts().isEmpty() ? null : tabs().huts().get(0);
    }

    @Nullable
    private Blueprint blueprint(@Nullable Hut q) {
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

    /** The block the mouse was last over, or null before it was over any. */
    @Nullable private BlockPos pointed;
    /** How far the ground was dragged. */
    private double panX, panZ;
    /** A click on the ground that is held: where it began, where the mouse is, and whether it became a drag. */
    private boolean held, dragged;
    private double heldX, heldY;
    /** The place that was sent to the server, until it answers; and one it said no to. */
    @Nullable private BlockPos asked, refused;

    /** The furthest the view goes from the Totem, in blocks. */
    private static final double FAR = 28;

    /** Whether a place for a hut is being chosen. */
    private boolean placing() { return page == Page.HUTS && totem.chief() && tabs().building().isEmpty() && blueprint(hut()) != null; }

    /** Where the hut would go: under the mouse, or before that at the first place the tribe would pick. */
    @Nullable
    private BlockPos chosenSpot() {
        if (pointed != null) return TribeHuts.under(minecraft.level, blueprint(hut()), pointed, turns);
        return spots().isEmpty() ? null : spots().get(0);
    }

    /** The view with the ground dragged, never lower than the land it stands over. */
    private CampShots.Shot moved(CampShots.Shot s) {
        if (panX == 0 && panZ == 0) return s;
        double[] e = s.eye(), a = s.at();
        double x = e[0] + panX, z = e[2] + panZ, y = e[1];
        BlockPos below = BlockPos.containing(x, y, z);
        if (CampGround.wet(minecraft.level, totem.pos())) y += CampGround.rise(minecraft.level, below, 4);
        else if (!CampGround.covered(minecraft.level, totem.pos()) && minecraft.level.hasChunkAt(below))
            y = Math.max(y, minecraft.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, below.getX(), below.getZ()) + 4);
        return new CampShots.Shot(new double[]{x, y, z}, new double[]{a[0] + panX, a[1], a[2] + panZ}, s.fov());
    }

    /** Whether the mouse is over the ground and not over the words along the bottom. */
    private boolean overGround() { return my > 4 && my < Math.min(wordsY(), factsY()) - 3; }

    /** The hut goes where the mouse points. */
    private void aim() {
        if (!placing() || dragged || asked != null || !overGround() || CampView.gone() < 1) return;
        double[] eye = moved(look().shot()).eye(), ray = CampShots.ray(moved(look().shot()), mx / w, my / h, w / h);
        Vec3 from = new Vec3(eye[0], eye[1], eye[2]);
        boolean sea = CampGround.wet(minecraft.level, totem.pos()); // the bottom is pointed at there, and the water elsewhere
        var hit = minecraft.level.clip(new net.minecraft.world.level.ClipContext(from, from.add(new Vec3(ray[0], ray[1], ray[2]).scale(120)),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, sea ? net.minecraft.world.level.ClipContext.Fluid.NONE : net.minecraft.world.level.ClipContext.Fluid.ANY, minecraft.player));
        if (hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK || hit.getBlockPos().equals(pointed)) return;
        pointed = hit.getBlockPos();
        refused = null;
        showGhost();
    }

    private List<GhostBlocks.Ghost> ghosts = List.of();
    private String ghostsFor = "";
    @Nullable private TribeHuts.Trouble trouble;
    private static final int NO = 0xFF7A66;

    private void showGhost() {
        BlockPos at = placing() ? chosenSpot() : null;
        if (at == null) {
            CampView.ghost(List.of());
            return;
        }
        Hut q = hut();
        Blueprint bp = blueprint(q);
        trouble = TribeHuts.trouble(minecraft.level, bp, at, turns, this::ours).orElse(null);
        String key = q.hut() + "#" + styleOf(q) + "#" + turns + at;
        if (!key.equals(ghostsFor)) {
            ghostsFor = key;
            ghosts = HutStakePreview.ghosts(bp, at, turns, minecraft, false);
        }
        CampView.ghost(ghosts, fits(at) ? 0xFFFFFF : NO);
    }

    private boolean fits(BlockPos at) { return trouble == null && !at.equals(refused); }

    /** Whether a block is on the tribe's land, as far as this game knows. */
    private boolean ours(BlockPos p) {
        BlockPos t = totem.pos();
        int out = ClientTribes.totemAt(t).map(l -> l.reach() / 16 - 1).orElse(1);
        return Math.abs((p.getX() >> 4) - (t.getX() >> 4)) <= out && Math.abs((p.getZ() >> 4) - (t.getZ() >> 4)) <= out;
    }

    /** The edge of the hut's floor, gold where it fits and red where not, and a red box round everything built that is in its way. */
    private void plot(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers) {
        BlockPos at = placing() ? chosenSpot() : null;
        if (at == null) return;
        var lines = buffers.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        AABB floor = null;
        for (BlockPos p : TribeHuts.footprint(blueprint(hut()), at, turns)) {
            floor = floor == null ? new AABB(p) : floor.minmax(new AABB(p));
            if (!TribeHuts.clearable(minecraft.level.getBlockState(p))) LevelRenderer.renderLineBox(pose, lines, new AABB(p).inflate(0.02), 1, 0.3f, 0.2f, 1);
        }
        boolean ok = fits(at);
        if (floor != null) LevelRenderer.renderLineBox(pose, lines, floor.setMaxY(at.getY() + 0.08).setMinY(at.getY() + 0.02), 1, ok ? 0.82f : 0.3f, ok ? 0.25f : 0.2f, 1);
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    private void turn(int by) {
        turns = Blueprint.orientation((turns & Blueprint.MIRROR) | Math.floorMod(Blueprint.quarterTurns(turns) + by, 4));
        refused = null;
        showGhost();
    }

    /** Has the hut built where it is shown. */
    private void build() {
        BlockPos at = placing() ? chosenSpot() : null;
        Hut q = hut();
        if (at == null || asked != null || !fits(at) || !q.refusal().isEmpty()) return;
        Tidepool.click();
        asked = at;
        send(TotemActionPayload.BUILD_HUT, q.hut() + "#" + styleOf(q) + "#" + turns + "#" + at.getX() + "#" + at.getY() + "#" + at.getZ());
    }

    @Override
    void told(OpenTotemPayload msg) {
        if (asked != null && tabs().building().isEmpty()) refused = asked; // the server knows of something this game doesn't
        asked = null;
        super.told(msg);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        if (!placing() || !overGround()) return false;
        held = true;
        dragged = false;
        heldX = mx;
        heldY = my;
        return true;
    }

    /** How far the mouse goes before a click is a drag, in fine pixels. */
    private static final double SLIP = 4;

    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        double at = Fine.from(y);
        return placing() && !Slides.covered(this, x, y) && at > 4 && at < Math.min(wordsY(), factsY()) - 3 ? dev.primordia.core.phone.Finger.Slide.DRAG : dev.primordia.core.phone.Finger.Slide.WHEEL;
    }

    @Override
    public boolean keepsPointer() { return placing(); }

    /** Where a finger last put the hut. */
    @Nullable private BlockPos touched;


    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!held) return super.mouseDragged(x, y, button, dx, dy);
        double nx = Fine.from(x), ny = Fine.from(y);
        if (!dragged && Math.hypot(nx - heldX, ny - heldY) < SLIP || CampView.gone() < 1) return true;
        dragged = true;
        CampShots.Shot s = moved(look().shot());
        double[] by = CampShots.dragged(s, heldX / w, heldY / h, nx / w, ny / h, w / h);
        panX = Math.clamp(panX + by[0], -FAR, FAR);
        panZ = Math.clamp(panZ + by[1], -FAR, FAR);
        heldX = nx;
        heldY = ny;
        CampView.jump(moved(look().shot()));
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (!held) return super.mouseReleased(x, y, button);
        held = false;
        boolean put = !dragged && button == 0;
        dragged = false;
        if (put) {
            aim();
            BlockPos at = chosenSpot();
            if (Touch.on() && at != null && (touched == null || touched.distManhattan(at) > 4)) touched = at; // it shows there first, and a second tap builds it
            else {
                touched = null;
                build();
            }
        }
        return true;
    }

    private double rolled;
    private long turnedAt;

    /** Over the ground the wheel turns the hut, a quarter for each notch; a controller's stick no faster than can be followed. */
    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (!placing() || !overGround()) return super.mouseScrolled(x, y, dx, dy);
        rolled += dy;
        long now = net.minecraft.Util.getMillis();
        if (Math.abs(rolled) < 1 || now - turnedAt < 120) return true;
        turn(rolled < 0 ? 1 : -1);
        rolled = 0;
        turnedAt = now;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_R && placing() && !typing()) {
            turn(1);
            return true;
        }
        return super.keyPressed(key, scan, mods);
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

    @Override
    int tiles() {
        return switch (page) {
            case WORK -> tabs().roles().size();
            case HUTS -> tabs().huts().size();
            case RIVALS -> tabs().rivals().size();
            default -> 0;
        };
    }

    @Override
    void buttons() {
        String typed = name == null ? totem.name() : name.getValue();
        name = null;
        if (TownTabs.on()) townWords(HallDoors.TRIBE);
        else {
            String[] words = {"camp", "kin", "work", "huts", "rivals", "stores", "nest"};
            List<FinePress> row = new ArrayList<>();
            for (int i = 0; i < words.length; i++) {
                int n = i;
                row.add(FinePress.word(tr("page." + words[i]), () -> {
                    if (n < PAGES.length) show(PAGES[n]);
                    else {
                        NestFrame.totem = totem.pos();
                        send(n == PAGES.length ? TotemActionPayload.STORES : TotemActionPayload.NEST, "");
                    }
                }).on(() -> n == page.ordinal()));
            }
            words(row, w - EDGE);
        }
        switch (page) {
            case CAMP -> campButtons(typed);
            case KIN -> kinButtons();
            case WORK -> workButtons();
            case HUTS -> hutButtons();
            case RIVALS -> rivalButtons();
        }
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
        if (levelling && totem.levels()) { // whether kin may level the camp: what they do is in the words below
            end(1, FinePress.word(Tidepool.tr("town.reshape.no"), () -> { levelling = false; send(TotemActionPayload.LEVEL_CAMP, "no"); }),
                    FinePress.gold(Tidepool.tr("town.reshape.yes"), () -> { levelling = false; send(TotemActionPayload.LEVEL_CAMP, "yes"); }));
        } else if (moving) { // says what comes and what stays, then asks once more
            end(1, FinePress.word(tr("cancel"), () -> { moving = false; rebuildWidgets(); }), FinePress.gold(tr("move_confirm"), () -> send(TotemActionPayload.MOVE_CAMP, "")));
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
        high.add(FinePress.word(Tidepool.tr("trophies.title"), () -> minecraft.setScreen(new TrophiesScreen(this))));
        if (totem.levels()) high.add(tip(FinePress.word(tr("level"), () -> { levelling = true; rebuildWidgets(); }), Component.literal(tr("level_tip"))));
        if (totem.chief() && !TownTabs.on()) high.add(FinePress.word(Tidepool.tr("tribe.rename"), () -> { renaming = true; rebuildWidgets(); }));
        if (totem.chief() && !TownTabs.on()) high.add(tip(FinePress.word(tr("move"), this::askToMove), Component.literal(tr("move_tip"))));
        end(1, low);
        end(0, high);
    }

    private void kinButtons() {
        FinePress hatch = tip(FinePress.plaque(Tidepool.tr("tribe.hatch"), () -> send(TotemActionPayload.HATCH, "")),
                Component.literal(totem.refusal().isEmpty() ? tr("egg", totem.hatchFood()) : totem.refusal()));
        hatch.active = totem.refusal().isEmpty();
        Worker k = kin();
        if (k == null) end(1, hatch);
        else end(1, FinePress.gold(tr("meet", Tidepool.fit(font, k.name(), 70)), () -> meet(totem, k.id())), hatch);
        List<FinePress> high = new ArrayList<>();
        if (kinPages() > 1) high.add(FinePress.word(tr("more_kin", kinPage + 1, kinPages()), () -> { kinPage++; rebuildWidgets(); }));
        if (totem.chief()) high.addAll(shapes());
        end(0, high);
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
            high.add(0, shape(r));
        }
        end(0, high);
        end(1, low);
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
        high.add(FinePress.word(tr("turn"), () -> turn(1)));
        high.add(FinePress.word(tr("flip"), () -> { turns = Blueprint.orientation(turns ^ Blueprint.MIRROR); refused = null; showGhost(); }));
        end(0, high);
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
            low.add(tip(FinePress.gold(tr(WayMark.on(r.name(), at.camp()) ? "unmark" : "mark"), () -> { WayMark.toggle(r.name(), at.dim(), at.camp()); rebuildWidgets(); }), Component.literal(tr("mark_tip"))));
        }
        end(1, low);
        // A met player's tribe: what its chief can be asked.
        List<FinePress> high = new ArrayList<>();
        if (near) high.add(FinePress.word(tr("all_rivals"), () -> { near = false; rebuildWidgets(); }));
        if (totem.chief()) for (String act : r.acts().isEmpty() ? new String[0] : r.acts().split(","))
            high.add(FinePress.word(Tidepool.tr("tribe.act." + act), () -> {
                minecraft.player.connection.sendCommand("tribe " + (act.equals("challenge") ? "ask" : act) + (act.equals("friend") || act.equals("challenge") ? " " + r.name() : ""));
                onClose();
            }));
        end(0, high);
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
        int i = rivalIds().indexOf(rival);
        return i < 0 ? nextRival() : tabs().rivals().get(i);
    }

    /** What each rival is known by here: its name, and a number where two players' tribes have the same one. */
    private static List<String> rivalIds() {
        List<String> out = new ArrayList<>();
        for (Rival r : tabs().rivals()) {
            String id = r.name();
            for (int n = 2; out.contains(id); n++) id = r.name() + "#" + n;
            out.add(id);
        }
        return out;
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
            case RIVALS -> { // a second click on the same one goes back to all of them
                near = !near || !id.equals(chosen());
                rival = id;
            }
            case HUTS -> { hut = id; turns = 0; }
            case WORK -> job = id;
            default -> { return; }
        }
        rebuildWidgets();
    }

    @Override
    List<String> ids() {
        return switch (page) {
            case KIN -> tabs().workers().stream().map(k -> k.id().toString()).toList();
            case WORK -> tabs().roles().stream().map(Role::role).toList();
            case HUTS -> tabs().huts().stream().map(Hut::hut).toList();
            case RIVALS -> rivalIds();
            default -> List.of();
        };
    }

    @Override
    String chosen() {
        return switch (page) {
            case KIN -> kin == null ? "" : kin.toString();
            case WORK -> role() == null ? "" : role().role();
            case HUTS -> hut() == null ? "" : hut().hut();
            default -> rival() == null ? "" : rivalIds().get(tabs().rivals().indexOf(rival()));
        };
    }

    @Override
    void step(int by) {
        if (renaming) return;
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

    @Override
    void press(String id) {
        if (page == Page.WORK && id.startsWith("kin:")) giveJob(UUID.fromString(id.substring(4)));
        else if (page == Page.CAMP && id.startsWith("kin:")) meet(totem, UUID.fromString(id.substring(4)));
        else choose(id);
    }

    @Override
    boolean typing() { return name != null; }

    /** Gives somebody the chosen job for good, or takes that back. */
    private void giveJob(UUID id) {
        Role r = role();
        if (r == null || !r.unlocked() || !tabs().command()) return;
        Tidepool.click();
        boolean has = tabs().workers().stream().anyMatch(k -> k.id().equals(id) && k.pinned() && k.job().equals(r.role()));
        send(TotemActionPayload.PIN, id + "|" + (has ? "" : r.role()));
    }

    // ---- drawing ---------------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        switch (page) {
            case CAMP -> drawCamp(f, pt, hot);
            case KIN -> drawKin(f, hot);
            case WORK -> drawWork(f, pt, hot);
            case HUTS -> drawHuts(f);
            case RIVALS -> drawRivals(f, hot);
        }
    }

    private void drawCamp(Fine f, float pt, @Nullable String hot) {
        if (!renaming) for (Worker k : tabs().workers()) {
            CreatureEntity c = bodies().get(k.id());
            if (c == null) continue;
            String id = "kin:" + k.id();
            body(c, pt, id);
            if (id.equals(hot)) tag(CampView.where(c, pt).add(0, c.getBbHeight() + 0.5, 0), k.name(), WHITE, TotemScreen.activityText(k), k.reason().isEmpty() ? SOFT : BAD, false, id);
        }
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
        if (levelling && totem.levels()) {
            facts(f, tr("level_says"), WHITE, tr("level_stays"), SOFT);
        } else if (moving) {
            facts(f, tr("move_comes"), WHITE, tr("move_stays"), SOFT);
            return;
        }
        var contest = totem.chief() ? ClientContest.open() : null;
        var powers = totem.powers();
        if (contest != null) line(f, Tidepool.tr("contest.prize_is", dev.primordia.neoforge.client.editor.WeaponDrawing.title(contest.prize(), contest.quality())), EDGE, wordsY() - 16, w * 0.7, GOLD);
        else if (!TownTabs.on() && tabs().total() > 0 && tabs().won() >= tabs().total() && totem.population() >= TribeRules.TOWN_MEMBERS) line(f, Tidepool.tr("tribe.ready_town"), EDGE, wordsY() - 16, w - 2 * EDGE, GOOD);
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
        if (!TownTabs.on() && tabs().total() > tabs().won()) says.add(tr("heads", tabs().total()));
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
            body(s, s.id());
            Vec3 at = s.feet().add(0, s.tall() + 0.45, 0);
            tag(at, k.name(), on ? GOLD : k.health() < k.maxHealth() * 0.5f ? BAD : WHITE, on || s.id().equals(hot) ? TotemScreen.activityText(k) : "", k.reason().isEmpty() ? SOFT : BAD, on, s.id());
        }
        Worker k = kin();
        if (tabs().workers().isEmpty()) facts(f, Tidepool.tr("tribe.no_members"), WHITE, "", SOFT);
        else if (k == null) facts(f, tr("pick_kin"), WHITE, totem.refusal().isEmpty() ? tr("egg", totem.hatchFood()) : totem.refusal(), totem.refusal().isEmpty() ? SOFT : BAD);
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
            Vec3 at = CampView.where(c, pt).add(0, c.getBbHeight() + 0.5, 0);
            body(c, pt, "kin:" + k.id());
            if (in || over) tag(at, k.name() + (k.pinned() ? " \u2691" : ""), in ? GOLD : WHITE, does, colour, in, "kin:" + k.id());
            else tag(at, does, colour, "", 0, false, "kin:" + k.id());
        }
        for (int i = 0; i < tabs().roles().size(); i++) jobTile(f, i, tabs().roles().get(i), tabs().roles().get(i) == r);
        if (r == null) return;
        String title = TotemScreen.jobName(r.role()) + (r.unlocked() ? "  " + tr("of", r.count(), r.target()) : "");
        String today = r.today() > 0 ? TotemScreen.today(r) : "";
        facts(f, title + (today.isEmpty() ? "" : "  " + today), GOLD, !r.unlocked() ? r.hint() : (tabs().command() ? tr("click_kin") + " " : "") + Character.toUpperCase(TotemScreen.does(r.role()).charAt(0)) + TotemScreen.does(r.role()).substring(1), SOFT);
    }

    private void drawHuts(Fine f) {
        double y = head(f, tr("page.huts"));
        line(f, tabs().building().isEmpty() ? tr("huts_stand", scene.huts().size()) : tabs().building(), EDGE, y, headRoom(), tabs().building().isEmpty() ? SOFT : GOLD);
        if (!tabs().camp().isEmpty()) line(f, tabs().camp(), EDGE, y += 12, headRoom(), SOFT);
        aim();
        if (placing()) line(f, tr("place_how"), EDGE, y + 12, headRoom(), SOFT);
        Hut q = hut();
        for (var s : scene.huts()) {
            HutKind kind = HutKind.parse(s.kind()).orElse(null);
            if (kind == null) continue;
            String under = kind == HutKind.LARDER ? tr("food_of", totem.food(), totem.foodCap()) : kind == HutKind.DEN && totem.cap() > totem.population() ? tr("room_for", totem.cap() - totem.population()) : "";
            tag(Vec3.atBottomCenterOf(s.top()).add(0, 0.6, 0), kind.title(), WHITE, under, SOFT, false, kind.id());
        }
        Blueprint bp = blueprint(q);
        BlockPos at = placing() ? chosenSpot() : null;
        if (at != null) {
            boolean ok = fits(at) && q.refusal().isEmpty();
            String says = !q.refusal().isEmpty() ? q.refusal() : trouble != null ? tr("trouble." + (trouble == TribeHuts.Trouble.WATER && CampGround.wet(minecraft.level, totem.pos()) ? "dry" : trouble.id())) : at.equals(refused) ? tr("trouble.other") : tr(TribeHuts.onHallGround(totem.pos(), bp, at, turns) ? "fits_hall" : "fits");
            // The price line below can be cut short, so what a click takes from the stores is said by the hut itself too.
            if (ok && q.helped() != 0) says = TribeHuts.onHallGround(totem.pos(), bp, at, turns) ? says + ". " + tr("takes", q.takes()) : tr("takes", q.takes());
            tag(Vec3.atBottomCenterOf(at).add(0, bp.sizeY() + 0.6, 0), tr("here", q.title()), ok ? GOLD : BAD, says, ok ? GOOD : BAD, true, "");
        }
        for (int i = 0; i < tabs().huts().size(); i++) {
            Hut t = tabs().huts().get(i);
            if (!tile(f, i, t == q, t.hut())) continue;
            double x = tileX(i);
            item(f, picture(t.hut()), x, h - 38);
            f.say(Component.literal(t.built() + "/" + t.limit()), x + Fine.FRAME / 2.0 + 0.5, h - 14, t.built() >= t.limit() ? GOOD : SOFT, 0.5);
        }
        if (q == null) return;
        // Builders gather their own wood and stone. What the chief brings of it takes food off the price.
        HutKind kind = HutKind.parse(q.hut()).orElse(null);
        String cost = q.food() == 0 || kind == null ? tr("costs_none") : tr("costs_with." + q.helped(), q.food(), q.helped() == 0 ? HutRules.helpItems(kind) : q.takes(), HutRules.helpItems(kind), HutRules.helpFood(kind));
        boolean dear = q.food() > totem.food() && q.built() < q.limit();
        boolean building = !tabs().building().isEmpty();
        facts(f, q.title() + ": " + q.effect(), GOLD, building ? tabs().building() : dear ? tr("too_dear", totem.food()) + " " + cost : !q.refusal().isEmpty() ? q.refusal() : totem.chief() && at == null ? tr("no_spot") : cost,
                building ? SOFT : !q.refusal().isEmpty() || totem.chief() && at == null ? BAD : GOOD);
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
            for (String route : new String[]{"raid", "trials"})
                for (var part : font.getSplitter().splitLines(Tidepool.tr("tribe.how." + route), wide, net.minecraft.network.chat.Style.EMPTY)) lines.add(part.getString().strip());
            f.box(EDGE - 4, y + 12, wide + 8, lines.size() * 11 + 5, 0xB0160F0B);
            for (String s : lines) f.say(Component.literal(s), EDGE, y += 11 + (y < 30 ? 4 : 0), WHITE, 0);
        }
        Rival r = rival();
        List<String> ids = rivalIds();
        for (Standing s : standing) {
            int at = ids.indexOf(s.id());
            if (at < 0 || howTo && tabs().rivals().get(at) != r) continue;
            Rival q = tabs().rivals().get(at);
            body(s, s.id());
            tag(s.feet().add(0, s.tall() + 0.6, 0), q.name(), q == r ? GOLD : WHITE, mood(q), Reputation.band(q.won() ? 100 : q.meter()).colour, q == r, s.id());
        }
        for (int i = 0; i < tabs().rivals().size(); i++) {
            Rival q = tabs().rivals().get(i);
            if (!tile(f, i, q == r, ids.get(i))) continue;
            double x = tileX(i), ty = h - 38;
            var body = i < scene.rivals().size() && scene.rivals().get(i).body() != 0 ? ClientGenomes.get(scene.rivals().get(i).body()) : null;
            if (body != null) f.framed(FaceStills.Who.of(body), q == r ? "on" : ids.get(i).equals(hot) ? "hot" : "", x, ty);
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
