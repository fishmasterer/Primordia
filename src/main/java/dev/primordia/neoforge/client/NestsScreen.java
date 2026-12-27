package dev.primordia.neoforge.client;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.diorama.Daylight;
import dev.primordia.core.diorama.NestBed;
import dev.primordia.core.diorama.Setting;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.nest.NestShots;
import dev.primordia.neoforge.client.editor.EditorStage;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.network.ChooseHomePayload;
import dev.primordia.neoforge.network.NestTravelPayload;
import dev.primordia.neoforge.network.OpenNestsPayload;
import dev.primordia.neoforge.network.OpenNestsPayload.Card;
import dev.primordia.neoforge.network.OpenNestsPayload.Travel;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * The Nests page: the Nest you pick, in the land it stands in, with those who live there round it (docs/nest.md, "The Nest screen"). The one you are
 * at is the real place. Your own come first, home before the others, then teammates' Nests you have stood at. Along the foot is a
 * picture of each one's land; Travel and Make Home are down the right side and work however far it is.
 */
public class NestsScreen extends NestSceneScreen {
    private OpenNestsPayload view;
    /** The Nest that is shown. */
    @Nullable private GlobalPos picked;
    private static final int THUMB = 40, THUMB_H = 27;
    @Nullable private NestView.Look look;

    public NestsScreen(OpenNestsPayload view) {
        super(Component.literal("Nests"), NestFrame.TAB_NESTS);
        this.view = view;
    }

    static void open(OpenNestsPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof NestsScreen s && s.view.pos().equals(msg.pos())) {
            s.view = msg;
            s.refresh();
        } else mc.setScreen(new NestsScreen(msg));
    }

    @Override
    BlockPos place() { return view.pos(); }

    @Override
    boolean camp() { return view.shell().camp(); }

    @Override
    Set<UUID> people() { return Set.of(); }

    // ---- which Nest ------------------------------------------------------------------------------------------------------

    /** The Nest this page is open at. */
    private boolean here(Card n) {
        var level = Minecraft.getInstance().level;
        return n.at().pos().equals(view.pos()) && level != null && n.at().dimension().equals(level.dimension());
    }

    /** The place of the shown one: the picked one, or at first the one the player is at. */
    private int at() {
        List<Card> all = view.nests();
        for (int i = 0; i < all.size(); i++) if (all.get(i).at().equals(picked)) return i;
        for (int i = 0; i < all.size(); i++) if (here(all.get(i))) return i;
        return 0;
    }

    @Nullable
    private Card shown() { return view.nests().isEmpty() ? null : view.nests().get(at()); }

    private void pick(int i) {
        picked = view.nests().get(i).at();
        rebuildWidgets();
    }

    private static boolean find(Card n) { return n.travel().team() == Travel.FIND; }

    private String name(Card n) {
        String biome = NestFrame.biomeName(n.biome());
        if (find(n)) return Tidepool.tr("nest.nests.empty_nest");
        if (!n.travel().own()) return Tidepool.tr("nest.title", n.travel().owner());
        if (n.home()) return Tidepool.tr("nest.is_home");
        return biome.isEmpty() ? Tidepool.tr("nest.title_none") : Tidepool.tr("nest.nests.name", biome);
    }

    @Override
    int tiles() { return view.nests().size(); }

    @Override
    double tileStep() { return Math.max(THUMB + 6, Math.min(92, (w - 2 * EDGE + 5) / Math.max(1, tiles()))); }

    @Override
    boolean roomy() { return false; }

    @Override
    double factsX() { return EDGE; }

    @Override
    double factsY() { return h - 62; }

    @Override
    List<String> ids() { return IntStream.range(0, tiles()).mapToObj(String::valueOf).toList(); }

    @Override
    String chosen() { return String.valueOf(at()); }

    @Override
    void press(String id) {
        Tidepool.click();
        pick(Integer.parseInt(id));
    }

    @Override
    void step(int by) { if (tiles() > 1) pick(Math.floorMod(at() + by, tiles())); }

    // ---- the buttons -----------------------------------------------------------------------------------------------------

    @Override
    void buttons() {
        Card n = shown();
        if (n == null) return;
        if (!here(n)) {
            // It stays there when it can't be used, and says why.
            boolean free = n.travel().refusal().isEmpty();
            down(tip(FinePress.gold(Tidepool.tr("nest.travel"), () -> {
                PacketDistributor.sendToServer(new NestTravelPayload(view.pos(), n.at(), NestTravelPayload.TRAVEL));
                onClose(); // to see yourself curl up; the page comes back if you can't go
            }), free ? Component.literal(Tidepool.tr("nest.travel.tip")) : Component.translatable("primordia.msg." + n.travel().refusal()))).active = free;
        }
        if (!n.home() && n.travel().own() && !find(n)) down(tip(FinePress.word(Tidepool.tr("nest.make_home"), () -> PacketDistributor.sendToServer(new ChooseHomePayload(view.pos(), n.at()))),
                Component.literal(Tidepool.tr("nest.make_home.tip") + "\n" + Tidepool.tr("nest.make_home.tip2"))));
        if (n.travel().team() == Travel.OPEN || n.travel().team() == Travel.CLOSED) {
            boolean open = n.travel().team() == Travel.OPEN;
            down(tip(FinePress.word(Tidepool.tr(open ? "nest.travel.open" : "nest.travel.closed"),
                    () -> PacketDistributor.sendToServer(new NestTravelPayload(view.pos(), n.at(), open ? NestTravelPayload.CLOSE : NestTravelPayload.OPEN))), Component.literal(Tidepool.tr("nest.travel.team.tip"))));
        }
    }

    // ---- the picture -----------------------------------------------------------------------------------------------------

    @Override
    void gather() {
        Card n = shown();
        if (n != null && !here(n)) {
            CampView.end();
            standing = List.of();
            return;
        }
        double[] foot = foot();
        if (look == null) look = NestView.look(place(), dir -> List.of(new NestView.Try(NestShots.home(foot, dir, 1.6), 0)), dir -> {
            List<Vec3> out = new ArrayList<>(List.of(Vec3.atBottomCenterOf(place()).add(0, 1.1, 0)));
            for (double[] a : NestShots.residents(foot, dir, 4, 1.6)) out.add(CampView.floor(a).add(0, 0.9, 0));
            return out;
        });
        CampView.to(look.shot());
        nobody(look.shot().eye());
    }

    /** One who lives there, in the scene: whose body, where it stands and how large it is. */
    private record Living(Genome genome, CreatureRig rig, double x, double z) {}

    @Nullable private EditorStage stage;
    /** What the scene was made for. */
    @Nullable private Card made;
    private List<Living> living = List.of();
    private double nestSize, reach;
    @Nullable private Matrix4f seen;
    private final Map<Genome, CreatureRig> rigs = new HashMap<>();
    /** How far the scene is turned. */
    private static final float YAW = 205;
    /** Where the others stand round the Nest: degrees from its right side towards the viewer. */
    private static final double[] ROUND = {12, 168, 48, 130, -40, 215};

    /** The land a Nest is in: the sea floor or a cave where that is how deep it lies. */
    private static Setting setting(Card n) {
        String dimension = n.at().dimension().location().toString(), land = NestFrame.land(dimension, n.biome());
        var level = Minecraft.getInstance().level;
        if (dimension.equals("minecraft:overworld") && level != null) {
            int y = n.at().pos().getY();
            if (land.equals("sea") && y < 60) return Setting.SEABED;
            if (y < 48) return Setting.CAVES;
        }
        return Setting.of(land);
    }

    private void make(Card n) {
        if (n.equals(made)) return;
        boolean same = made != null && made.at().equals(n.at()) && made.bodies().equals(n.bodies());
        made = n;
        if (same) return;
        close();
        var parts = PartDataLoader.INSTANCE;
        List<Living> who = new ArrayList<>();
        // The largest lies in the Nest.
        List<Genome> all = n.bodies().stream().flatMap(java.util.Optional::stream).limit(1 + ROUND.length)
                .sorted(Comparator.comparingDouble((Genome g) -> -rigs.computeIfAbsent(g, k -> new CreatureRig(k, parts)).viewSize())).toList();
        double size = all.isEmpty() ? 1.6 : rigs.get(all.get(0)).viewSize();
        // The viewer's right and near sides over the scene's ground, as the stage has them.
        Matrix4f m = view(new PoseStack(), 1);
        double k = Math.hypot(m.m00(), m.m20()), rx = m.m00() / k, rz = m.m20() / k, side = -rz * m.m02() + rx * m.m22() < 0 ? -1 : 1, nx = -rz * side, nz = rx * side;
        nestSize = Math.min(size, 5);
        double ring = NestBed.radius(nestSize);
        reach = ring + 1;
        for (int i = 0; i < all.size(); i++) {
            CreatureRig rig = rigs.get(all.get(i));
            if (i == 0) {
                who.add(new Living(all.get(0), rig, 0, 0));
                continue;
            }
            double a = Math.toRadians(ROUND[i - 1]), out = ring + 0.5 + rig.viewSize() * 0.55, right = Math.cos(a) * out, near = Math.sin(a) * out;
            who.add(new Living(all.get(i), rig, rx * right + nx * near, rz * right + nz * near));
            reach = Math.max(reach, out + rig.viewSize() * 0.5);
        }
        living = who;
        stage = new EditorStage(setting(n)).scene(EditorStage.Scene.NEST);
    }

    private void close() {
        if (stage != null) stage.close();
        stage = null;
        seen = null;
    }

    private static List<OrientedBox> moved(List<OrientedBox> boxes, double x, double z) {
        return x == 0 && z == 0 ? boxes : boxes.stream().map(b -> new OrientedBox(new dev.primordia.core.anim.Vec3(b.center().x() + x, b.center().y(), b.center().z() + z), b.ax(), b.ay(), b.az(), b.hx(), b.hy(), b.hz(), b.paint(), b.skin())).toList();
    }

    /** From the scene's own space to the screen, over whatever the pose has already. */
    private Matrix4f view(PoseStack ps, float scale) {
        ps.pushPose();
        ps.translate(width * 0.5f, height * 0.62f, 150);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-13));
        ps.mulPose(Axis.YP.rotationDegrees(YAW));
        ps.scale(-1, 1, 1);
        Matrix4f at = new Matrix4f(ps.last().pose());
        ps.popPose();
        return at;
    }

    private void scene(GuiGraphics g, Card n) {
        make(n);
        double time = Util.getNanos() / 1e9;
        List<EditorStage.Guest> cast = new ArrayList<>();
        for (Living l : living) {
            CreatureRig.Motion motion = new CreatureRig.Motion(0, time + (l.genome().hashCode() & 1023) / 100.0, 0, 0);
            var looks = CreatureLooks.get(l.genome(), l.rig());
            cast.add(new EditorStage.Guest(moved(BodyMesher.build(l.genome(), PartDataLoader.INSTANCE, l.rig(), l.rig().pose(motion, CreatureRig.FLAT, looks.lift()), motion, 0, looks.look(),
                    new FaceInput(0, 0, l.genome().name().hashCode(), false, true)), l.x(), l.z()), looks, l.genome()));
        }
        float scale = (float) Math.min(height * 0.3 / nestSize, Math.min(width * 0.8, height * 1.25) / (2 * reach));
        Matrix4f at = view(g.pose(), scale);
        EditorStage.Guest first = cast.isEmpty() ? null : cast.get(0);
        stage.guests(cast.isEmpty() ? List.of() : cast.subList(1, cast.size()), reach);
        stage.draw(g, width, height, at, scale, YAW, 13, nestSize, false, 0, 0, Daylight.DAY, first == null ? List.of() : first.boxes(), first == null ? null : first.look(), first == null ? null : first.genome(), Util.getMillis() / 1000.0, null);
        com.mojang.blaze3d.systems.RenderSystem.clear(256, Minecraft.ON_OSX);
        seen = at;
    }

    @Override
    double[] on(Vec3 spot) { return seen == null ? super.on(spot) : EditorStage.on(width, height, seen, spot.x, spot.y, spot.z); }

    @Override
    public void removed() {
        close();
        made = null;
        super.removed();
    }

    // ---- drawing ---------------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        Card n = shown();
        if (n != null && !here(n)) scene(g, n);
        else seen = null;
        super.render(g, mouseX, mouseY, pt);
    }

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        Card n = shown();
        if (n == null) {
            head(f, Tidepool.tr("nest.tab.nests"));
            return;
        }
        String dimension = n.at().dimension().location().toString(), biome = NestFrame.biomeName(n.biome());
        double y = head(f, find(n) ? name(n) : n.travel().own() && !n.home() ? name(n) : here(n) ? NestFrame.title(view.shell().ownerName()) : Tidepool.tr("nest.title", n.travel().own() ? minecraft.getUser().getName() : n.travel().owner()));
        String where = here(n) ? tr("here") : JournalScreen.whereFromHere(dimension, n.at().pos().getX(), n.at().pos().getZ());
        line(f, (n.home() ? tr("home_level", n.level()) + ". " : "") + (biome.isEmpty() ? where : Tidepool.tr("nest.nests.where", biome, where)), EDGE, y, headRoom(), SOFT);
        y += 14;
        if (find(n)) line(f, Tidepool.tr("nest.nests.empty_nest_note"), EDGE, y, headRoom(), SOFT);
        else {
            int lives = n.bodies().size();
            y = fact(f, "role_idle", lives == 0 ? tr("nobody") : lives == 1 ? tr("one_lives") : tr("live", lives), y, WHITE);
            if (lives > 0 || n.food() > 0) y = fact(f, "food", n.food() <= 0 ? tr("food_none") : n.days() < 1 ? tr("food_short") : tr(n.days() == 1 ? "food_day" : "food_days", n.days()), y, n.days() < 1 ? BAD : WHITE);
            if (!n.home() && n.travel().own() && (n.hauler() || n.waiting() > 0)) fact(f, "role_hauler", n.hauler() ? tr("hauler") : tr("no_hauler", n.waiting()), y, n.hauler() ? WHITE : BAD);
        }
        linesEnd = y + 12;
        if (seen != null) for (Living l : living) tag(new Vec3(l.x(), l.rig().viewSize() * 0.8 + 0.3, l.z()), l.genome().name(), WHITE, "", 0, false, "");
        for (int i = first(); i < Math.min(tiles(), first() + fits()); i++) thumb(f, i);
        int more = view.maxNests() - (int) view.nests().stream().filter(q -> q.travel().own() && !find(q)).count();
        line(f, more <= 0 ? tr("more_none") : more == 1 ? tr("more_one") : tr("more", more), EDGE, factsY(), w - 2 * EDGE, SOFT);
    }

    /** A picture of the land a Nest is in, with its name under it. */
    private void thumb(Fine f, int i) {
        Card n = view.nests().get(i);
        double x = tileX(i), y = h - 47;
        boolean on = i == at(), over = spot(x - 1, y - 1, tileStep() - 2, 46, String.valueOf(i));
        f.g.pose().pushPose();
        f.g.pose().translate(x, y, 0);
        f.g.pose().scale(THUMB / 52f, THUMB_H / 36f, 1);
        f.g.blitSprite(Tidepool.sprite("nest_land_" + NestFrame.land(n.at().dimension().location().toString(), n.biome())), 0, 0, 52, 36);
        f.g.pose().popPose();
        f.frame(on ? "on" : over ? "hot" : "", x, y, THUMB, THUMB_H);
        f.say(Component.literal(Tidepool.fit(font, name(n), (int) tileStep() - 6)), x, h - 14, on ? GOLD : over ? WHITE : SOFT, 0);
        if (over) tip = List.of(name(n));
    }
}
