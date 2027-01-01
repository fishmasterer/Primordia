package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.civ.vehicle.SiegeHooks;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehicleMesh;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.CampGround;
import dev.primordia.core.civ.war.CampWork;
import dev.primordia.core.civ.war.YardRanks;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.war.SiegeCamp;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The siege at a War Banner (docs/sieges.md): the player stands in their camp and looks at the gate before it ({@link CampGround}). The walls,
 * the gate, those inside and each plot say how they stand, where they are. The ways to take the city are words along the bottom. A free plot
 * is looked at from nearer by, with what the camp can build there standing on it. In a war between towns the camp has three plots, and
 * the night opens the assault.
 */
public class SiegeCampScreen extends WordsScreen {
    private static final String PLOT = "plot", FREE = "free", BUILD = "build";
    /** The most that can be built that is named at once. */
    private static final int NAMED = 6;

    /** Something the camp can build: one of its own works, or a blueprint. */
    private record Choice(@Nullable CampWork work, @Nullable VehicleDesign design) {
        @Nullable
        VehicleDesign looks() { return design != null ? design : work.design(VehicleLooks.DEFAULT).orElse(null); }

        String name() { return design != null ? design.name() : Tidepool.tr("camp.work." + work.id); }

        int ticks() { return design != null ? VehicleRules.campTicks(design) : work.ticks(); }

        Map<String, Integer> items() { return design != null ? VehicleRules.cost(design) : work.items(); }

        CustomPacketPayload order(BlockPos banner, int plot) {
            return design != null ? new SiegeCamp.Assemble(banner, design.encode(), plot) : new SiegeCamp.Order(banner, work.id, plot);
        }
    }

    private SiegeCamp.Open msg;
    private List<Choice> choices = List.of();
    private long opened;
    private String picked = "";
    /** The plot something is being chosen for, or -1, and what. */
    private int plot = -1, choice;
    /** The view, and what it was found for. */
    @Nullable private CampShots.Shot shot;
    private String shotOf = "";
    /** What the words said about time when they were last laid out. */
    private String timed = "";

    public SiegeCampScreen(SiegeCamp.Open msg) {
        super(Component.translatable("primordia.ui.siege.title", msg.city()));
        take(msg);
        picked = msg.storm() ? "assault" : "dusk";
    }

    private void take(SiegeCamp.Open m) {
        msg = m;
        choices = new ArrayList<>();
        if (m.storm()) for (CampWork w : CampWork.offered()) choices.add(new Choice(w, null));
        for (String s : m.book()) VehicleDesign.decode(s).ifPresent(d -> choices.add(new Choice(null, d)));
        opened = net.minecraft.Util.getMillis();
    }

    BlockPos banner() { return msg.banner(); }

    /** The siege as it stands now, after an order. */
    void refresh(SiegeCamp.Open m) {
        if (plot >= 0) picked = msg.storm() ? "assault" : "dusk";
        plot = -1;
        take(m);
        rebuildWidgets();
    }

    // ---- what may be done --------------------------------------------------------------------------------------------

    /** The ticks since the server told how it stands. */
    private int gone() { return (int) ((net.minecraft.Util.getMillis() - opened) / 50); }

    private int left(SiegeCamp.Plot p) { return Math.max(0, p.left() - gone()); }

    private boolean full() {
        return msg.plots().size() >= (msg.storm() ? AssaultRules.PLOTS : SiegeHooks.WAR_PARTY_VEHICLES);
    }

    /** The plots that something can be built on now. A vehicle that went elsewhere still counts as one of the camp's. */
    private List<Integer> free() {
        int more = msg.ground().plots().size() - msg.plots().size();
        return more <= 0 ? List.of() : msg.ground().free().stream().limit(more).toList();
    }

    private boolean affords(Choice c) {
        var p = minecraft.player;
        return p.getAbilities().instabuild || (c.work() == null || msg.stock() >= c.work().materials())
                && c.items().entrySet().stream().allMatch(e -> Vehicles.count(p, e.getKey()) >= e.getValue());
    }

    /** What keeps the camp from building it: a key under {@code siege.stop}, or "". */
    private String stop(Choice c) {
        return c.work() != null && msg.refusal().equals("rank") ? "rank" : full() ? "full" : affords(c) ? "" : "cost";
    }

    private String cost(Choice c) {
        List<String> out = new ArrayList<>();
        if (c.work() != null) out.add(Tidepool.tr("siege.cost.stock", c.work().materials(), Tidepool.number(msg.stock())));
        c.items().forEach((k, n) -> out.add(n + " " + Vehicles.itemWords(k)));
        return out.isEmpty() ? "" : Tidepool.tr("siege.cost", String.join(", ", out));
    }

    /** Some time as words: whole minutes, and seconds for the last one. */
    private static String time(int ticks) {
        int s = (ticks + 19) / 20, m = (s + 59) / 60;
        return s < 60 ? Tidepool.tr("siege.time.seconds", s) : m == 1 ? Tidepool.tr("siege.time.minute") : Tidepool.tr("siege.time.minutes", m);
    }

    /** The plot that is chosen, if something is on it. */
    @Nullable
    private SiegeCamp.Plot on() {
        int i = picked.startsWith(PLOT) ? Integer.parseInt(picked.substring(PLOT.length())) : -1;
        return i >= 0 && i < msg.plots().size() ? msg.plots().get(i) : null;
    }

    @Override
    List<String> ids() {
        List<String> out = new ArrayList<>();
        if (plot >= 0) {
            for (int i = 0; i < choices.size(); i++) out.add(BUILD + i);
            return out;
        }
        out.addAll(msg.storm() ? List.of("assault", "send", "starve", "sally") : List.of("dusk"));
        if (msg.state().walled()) out.addAll(List.of("walls", "gate"));
        out.add("inside");
        for (int i = 0; i < msg.plots().size(); i++) out.add(PLOT + i);
        return out;
    }

    @Override
    String chosen() { return plot >= 0 ? BUILD + choice : picked; }

    @Override
    void press(String id) {
        if (id.startsWith(FREE)) build(Integer.parseInt(id.substring(FREE.length())));
        else if (id.startsWith(BUILD)) {
            int i = Integer.parseInt(id.substring(BUILD.length()));
            if (i == choice) order(); // a second click builds it
            else choose(i);
        } else if (id.equals("party")) PartyScreen.ask();
        else {
            picked = id;
            rebuildWidgets();
        }
    }

    @Override
    void step(int by) {
        List<String> all = ids();
        if (all.isEmpty()) return;
        int to = Math.floorMod(all.indexOf(chosen()) + by, all.size());
        if (plot >= 0) choose(to);
        else {
            picked = all.get(to);
            rebuildWidgets();
        }
    }

    private void choose(int i) {
        choice = i;
        rebuildWidgets();
    }

    /** Shows what can be built on a plot, or the whole camp again for -1. */
    private void build(int on) {
        plot = on;
        choice = 0;
        rebuildWidgets();
    }

    private void order() {
        if (choice >= choices.size() || !stop(choices.get(choice)).isEmpty()) return;
        PacketDistributor.sendToServer(choices.get(choice).order(msg.banner(), plot));
    }

    /** The key to leave goes back from a plot to the camp first. */
    @Override
    public void onClose() {
        if (plot >= 0 && minecraft.player != null && minecraft.player.isAlive() && minecraft.player.hurtTime <= 0) build(-1);
        else super.onClose();
    }

    private void leave() {
        plot = -1;
        onClose();
    }

    /** Enough of the camp's two minutes has passed since the screen opened: the assault may be sounded. */
    @Override
    public void tick() {
        super.tick();
        if (minecraft.screen != this) return;
        if (msg.storm() && msg.refusal().equals("wait") && msg.onFoot() > 0 && gone() > msg.onFoot() + 20) {
            long since = opened;
            take(new SiegeCamp.Open(msg.banner(), msg.city(), msg.holder(), msg.plots(), msg.engines(), msg.allEngines(), msg.book(), true, msg.stock(), "", 0, msg.pace(), msg.state(), msg.ground()));
            opened = since; // the work on the plots goes by it
            rebuildWidgets();
        } else if (!timed.equals(timed())) rebuildWidgets();
    }

    private String timed() {
        SiegeCamp.Plot p = on();
        return plot >= 0 ? "" : p != null ? time(left(p)) : (picked.equals("assault") || picked.equals("send")) && msg.refusal().equals("wait") ? time(Math.max(0, msg.onFoot() - gone())) : "";
    }

    // ---- the camp ----------------------------------------------------------------------------------------------------

    @Override
    BlockPos place() { return msg.banner(); }

    @Override
    Set<UUID> people() { return Set.copyOf(msg.ground().party()); }

    private double[] gate() { return bottom(msg.ground().gate()); }

    private double[] dir() { return CampGround.dir(foot(), gate()); }

    private double[] spot(double... at) { return CampShots.spot(foot(), dir(), at[0], at[1]); }

    private double aspect() { return (double) width / Math.max(1, height); }

    private static Vec3 over(BlockPos p, double up) { return new Vec3(p.getX() + 0.5, p.getY() + up, p.getZ() + 0.5); }

    /** The first view that shows the gate and the plots, from higher up where something is in its way. It stays as it is until another is asked for. */
    private CampShots.Shot view() {
        String of = plot + " " + width + " " + height;
        if (shot != null && shotOf.equals(of)) return shot;
        shotOf = of;
        CampShots.Shot plain;
        List<Vec3> see = new ArrayList<>();
        if (plot >= 0) {
            BlockPos p = msg.ground().plots().get(plot);
            plain = CampGround.plot(bottom(p), dir(), aspect());
            see.add(over(p, 0.8));
            see.add(over(p, 2));
        } else {
            plain = CampGround.shot(foot(), gate(), msg.ground().plots().size(), aspect());
            for (BlockPos p : msg.ground().plots()) see.add(over(p, 1));
            see.add(over(msg.ground().gate(), CampGround.WALL + 0.6));
            see.add(over(msg.banner(), 2.4));
        }
        double most = Double.NEGATIVE_INFINITY;
        for (double lift : new double[]{0, 2, 4, 7, 11}) {
            CampShots.Shot s = CampShots.lifted(plain, plot >= 0 ? lift / 2 : lift);
            double good = CampView.shows(s, see) - 0.025 * lift;
            if (good <= most) continue;
            most = good;
            shot = s;
        }
        return shot;
    }

    @Override
    void gather() {
        CampShots.Shot s = view();
        CampView.to(s);
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Set<Integer> out = new HashSet<>();
        double[] dir = dir(), fire = spot(CampGround.FIRE);
        CreatureEntity you = made("siege:you", ClientForms.self().map(f -> f.genome).orElse(null));
        if (you != null) stand(cast, now, "party", you, CampView.free(spot(CampGround.YOU), dir), gate(), small(you));
        List<CreatureEntity> troops = msg.ground().party().stream().map(bodies()::get).filter(java.util.Objects::nonNull).toList();
        double size = troops.stream().mapToDouble(c -> Math.min(TroopYardScreen.tall(c), YardRanks.LARGEST)).max().orElse(1);
        List<double[]> round = CampGround.round(troops.size(), size);
        for (int i = 0; i < troops.size(); i++) {
            stand(cast, now, "party", troops.get(i), CampView.free(spot(round.get(i)), dir), fire, small(troops.get(i)));
            out.add(troops.get(i).getId());
        }
        for (Entity e : minecraft.level.entitiesForRendering())
            if (e instanceof CreatureEntity && now.stream().anyMatch(q -> e.position().closerThan(q.feet(), 1))) out.add(e.getId());
        cast(cast, now, out, s.eye());
        CampView.ghost(List.of());
        CampView.more(this::camp);
    }

    /** The scale somebody is drawn at, with giants as large as the camp has room for. */
    private static float small(CreatureEntity c) { return TroopYardScreen.whole(c) * (float) Math.min(1, YardRanks.LARGEST / TroopYardScreen.tall(c)); }

    @Override
    public void removed() {
        CampView.more(null);
        super.removed();
    }

    // What the camp has that is no block of the world: ropes round its plots, the fire and a tent.

    private void camp(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers) {
        if (minecraft == null || minecraft.level == null) return;
        BlockState post = Blocks.DARK_OAK_LOG.defaultBlockState(), rope = Blocks.WHITE_WOOL.defaultBlockState();
        double r = CampGround.HALF;
        for (int i = 0; i < msg.ground().plots().size(); i++) {
            int light = begin(pose, cam, bottom(msg.ground().plots().get(i)));
            for (int a = -1; a <= 1; a += 2) {
                for (int b = -1; b <= 1; b += 2) block(pose, buffers, light, post, a * r - 0.1, -0.6, b * r - 0.1, 0.2, 1.5, 0.2);
                block(pose, buffers, light, rope, -r, 0.62, a * r - 0.03, 2 * r, 0.06, 0.06);
                block(pose, buffers, light, rope, a * r - 0.03, 0.62, -r, 0.06, 0.06, 2 * r);
            }
            if (i == plot && choice < choices.size()) standing(choices.get(choice), pose, buffers, light);
            pose.popPose();
        }
        int light = begin(pose, cam, vec(CampView.free(spot(CampGround.FIRE), dir())));
        block(pose, buffers, light, Blocks.CAMPFIRE.defaultBlockState(), -0.5, 0, -0.5, 1, 1, 1);
        pose.popPose();
        light = begin(pose, cam, vec(CampView.floor(spot(CampGround.TENT))));
        block(pose, buffers, light, post, -0.07, -0.3, 1.15, 0.14, 2.1, 0.14);
        for (int side = -1; side <= 1; side += 2) { // two sheets that lean on each other
            pose.pushPose();
            pose.translate(side * 1.35, -0.05, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(side < 0 ? 54 : 126));
            block(pose, buffers, light, rope, 0, side < 0 ? 0 : -0.08, -1.3, 2.3, 0.08, 2.6);
            pose.popPose();
        }
        pose.popPose();
    }

    private static double[] vec(Vec3 v) { return new double[]{v.x, v.y, v.z}; }

    /** From here on x is to the right and z to the viewer, from that spot. */
    private int begin(PoseStack pose, Vec3 cam, double[] at) {
        double[] dir = dir();
        pose.pushPose();
        pose.translate(at[0] - cam.x, at[1] - cam.y, at[2] - cam.z);
        pose.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(dir[0], dir[1]))));
        return LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(at[0], at[1] + 1.2, at[2]));
    }

    /** What is thought of for a plot, standing on it with its front to the gate. */
    private void standing(Choice c, PoseStack pose, MultiBufferSource buffers, int light) {
        VehicleDesign d = c.looks();
        if (d == null) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180));
        float size = (float) dev.primordia.core.civ.vehicle.FrameStats.size(d);
        pose.scale(size, size, size);
        double t = net.minecraft.Util.getMillis() / 50.0;
        if (d.frame() != null) VehicleRenderer.drawFrame(d.frame().layout(), pose, buffers, light, OverlayTexture.NO_OVERLAY);
        else VehicleRenderer.drawAll(d, VehicleMesh.pieces(d, t, false, 0), pose, buffers, light, OverlayTexture.NO_OVERLAY, t);
        pose.popPose();
    }

    // ---- the words ---------------------------------------------------------------------------------------------------

    private FinePress word(String id, String text) { return FinePress.word(text, () -> press(id)).on(() -> chosen().equals(id)); }

    private FinePress word(String id) { return word(id, Tidepool.tr("siege." + id)); }

    @Override
    void buttons() {
        timed = timed();
        if (plot >= 0) {
            choosing();
            return;
        }
        if (picked.startsWith(PLOT) && on() == null) picked = ids().getFirst();
        List<FinePress> words = new ArrayList<>();
        for (String id : msg.storm() ? List.of("assault", "send", "starve", "sally") : List.of("dusk")) words.add(word(id));
        words.add(FinePress.word(Tidepool.tr("siege.party"), PartyScreen::ask));
        List<FinePress> right = new ArrayList<>();
        if (!msg.refusal().equals("rank")) right.add(word("lift"));
        right.add(FinePress.word(Tidepool.tr("talk.leave"), this::leave));
        FinePress gold = null;
        if (picked.equals("assault")) {
            gold = FinePress.gold(Tidepool.tr("siege.assault"), () -> {
                PacketDistributor.sendToServer(new SiegeCamp.Sound(msg.banner()));
                leave();
            });
            gold.active = msg.refusal().isEmpty();
        } else if (picked.equals("send")) {
            gold = FinePress.gold(Tidepool.tr("siege.send"), () -> {
                PacketDistributor.sendToServer(new SiegeCamp.Send(msg.banner()));
                leave();
            });
            gold.active = msg.refusal().isEmpty() && msg.state().sent() != SiegeCamp.State.NOBODY;
        } else if (picked.equals("lift")) gold = FinePress.gold(Tidepool.tr("siege.lift"), () -> {
            PacketDistributor.sendToServer(new SiegeCamp.Lift(msg.banner()));
            leave();
        });
        lay(words, right, gold, says());
    }

    /** What the camp can build, as many of them as can be named at once. */
    private void choosing() {
        List<FinePress> words = new ArrayList<>(), right = List.of(FinePress.word(Tidepool.tr("siege.back"), () -> build(-1)));
        if (choices.isEmpty()) {
            lay(words, right, null, List.of(new Said(Tidepool.tr("camp.no_blueprints"), SOFT)));
            return;
        }
        choice = Math.clamp(choice, 0, choices.size() - 1);
        int first = Math.clamp(choice - NAMED / 2, 0, Math.max(0, choices.size() - NAMED)), last = Math.min(choices.size(), first + NAMED);
        if (first > 0) words.add(FinePress.word("<", () -> step(-1)));
        for (int i = first; i < last; i++) words.add(word(BUILD + i, Tidepool.fit(font, choices.get(i).name(), 100)));
        if (last < choices.size()) words.add(FinePress.word(">", () -> step(1)));
        Choice c = choices.get(choice);
        String stop = stop(c), time = time(c.ticks() * 100 / Math.max(1, msg.storm() ? msg.pace() : 100));
        FinePress gold = FinePress.gold(Tidepool.tr("siege.build"), this::order);
        gold.active = stop.isEmpty();
        List<Said> says = new ArrayList<>();
        says.add(new Said((c.work() != null ? Tidepool.tr("camp.work." + c.work().id + ".tip") + " " : "") + Tidepool.tr("siege.takes", time), WHITE));
        says.add(new Said(cost(c), stop.equals("cost") ? BAD : SOFT));
        if (!stop.isEmpty()) says.add(new Said(Tidepool.tr("siege.stop." + stop), BAD));
        lay(words, right, gold, says);
    }

    /** What the bodies of the party's troops are good for at this city. */
    private static String bodies(SiegeCamp.State s) {
        List<String> out = new ArrayList<>();
        if (s.climb() > 0) out.add(Tidepool.tr("siege.bodies.climb"));
        if (s.breaks() > 0) out.add(Tidepool.tr("siege.bodies.ram", time(s.breaks() * 20)));
        return out.isEmpty() ? Tidepool.tr("siege.bodies.none") : String.join(" ", out);
    }

    /** What each species of them does, and what a body needs for it. */
    private static List<String> kinds(SiegeCamp.State s) {
        List<String> out = new ArrayList<>();
        for (SiegeCamp.Kind k : s.kinds())
            out.add(Tidepool.tr("siege.kind." + (k.climb() > 0 && k.ram() > 0 ? "both" : k.climb() > 0 ? "climb" : k.ram() > 0 ? "ram" : "neither"), k.name(), k.many()) + (k.heavy() && k.climb() > 0 ? " " + Tidepool.tr("siege.kind.slow") : ""));
        out.add(Tidepool.tr("siege.bodies.tip"));
        return out;
    }

    /** What is said about whatever is chosen. */
    private List<Said> says() {
        SiegeCamp.State s = msg.state();
        SiegeCamp.Plot p = on();
        if (p != null) return List.of(new Said(p.name() + ". " + Tidepool.tr(left(p) > 0 ? "siege.making" : p.firing() ? "siege.firing.tip" : "siege.ready.tip", time(left(p))), WHITE));
        return switch (picked) {
            case "assault" -> {
                String how = !msg.refusal().isEmpty() ? msg.refusal() : !s.walled() ? "open" : s.walls() <= 0 ? "breach" : s.gate() <= 0 ? "gate_down" : s.gate() <= 40 ? "gate_nearly" : "ready";
                yield List.of(new Said(Tidepool.tr("siege.assault.how") + " " + String.join(" ", s.force()), WHITE),
                        new Said(Tidepool.tr("siege.storm." + how, time(Math.max(0, msg.onFoot() - gone()))), msg.refusal().isEmpty() ? SOFT : BAD),
                        s.walled() && s.troops() > 0 && !List.of("breach", "gate_down").contains(how) ? new Said(bodies(s), SOFT) : new Said(Tidepool.tr("siege.storm.banner"), SOFT));
            }
            case "send" -> {
                boolean nobody = s.sent() == SiegeCamp.State.NOBODY;
                List<Said> out = new ArrayList<>();
                out.add(new Said(Tidepool.tr("siege.send.how") + (nobody ? "" : " " + Tidepool.tr("siege.outlook." + s.sent()) + " " + Tidepool.tr("siege.send.fall", s.fall())), WHITE));
                if (!msg.refusal().isEmpty()) out.add(new Said(Tidepool.tr("siege.storm." + msg.refusal(), time(Math.max(0, msg.onFoot() - gone()))), BAD));
                else out.add(new Said(Tidepool.tr(nobody ? "siege.send.nobody" : "siege.send.then"), nobody ? BAD : SOFT));
                yield out;
            }
            case "starve" -> List.of(new Said(Tidepool.tr("siege.starve.how") + eats(s), WHITE), new Said((s.food() > 0 ? Tidepool.tr("siege.starve.left", s.food()) : Tidepool.tr("siege.starve.now")) + " " + Tidepool.tr("siege.starve.then"), SOFT));
            case "sally" -> List.of(new Said(Tidepool.tr("siege.sally.how") + " " + Tidepool.tr(s.sally() ? "siege.sally.sure" : "siege.sally.none") + (s.night() ? " " + Tidepool.tr("siege.sally.night") : ""), WHITE), new Said(Tidepool.tr("siege.sally.then"), SOFT));
            case "lift" -> List.of(new Said(Tidepool.tr("siege.lift.how"), WHITE), new Said(Tidepool.tr("siege.lift.then"), SOFT));
            case "dusk" -> List.of(new Said(Tidepool.tr("siege.dusk.what"), WHITE));
            default -> List.of(new Said(Tidepool.tr("siege." + picked + ".tip"), WHITE)); // the walls, the gate and those inside
        };
    }

    /** What the city lives on, where that changes how long it holds out. */
    private static String eats(SiegeCamp.State s) {
        var l = dev.primordia.core.civ.war.Larder.values()[Math.floorMod(s.eats(), dev.primordia.core.civ.war.Larder.values().length)];
        return switch (l) {
            case STORES -> "";
            case PASTURE -> " " + Tidepool.tr("siege.eats.pasture");
            case MEAT -> " " + Tidepool.tr("siege.eats.meat");
            case TUNNEL -> " " + Tidepool.tr(s.tunnel() ? "siege.eats.tunnel" : "siege.eats.tunnel_found");
        };
    }

    // ---- what is seen ------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        does(f);
        if (plot >= 0) {
            title(f, Tidepool.tr("siege.build.head"), false);
            if (choice < choices.size()) tag(over(msg.ground().plots().get(plot), 3.4), choices.get(choice).name(), WHITE, "", SOFT, true, "");
            return;
        }
        SiegeCamp.State s = msg.state();
        title(f, getTitle().getString(), false);
        f.say(Component.literal(Tidepool.tr("siege.day", s.day())), EDGE, titleY() + 15, SOFT, 0);
        line(f, msg.holder().isEmpty() ? Tidepool.tr("siege.free") : Tidepool.tr("siege.held", msg.holder()), EDGE, titleY() + 28, half(), SOFT);
        party(f, s);

        BlockPos gate = msg.ground().gate();
        double[] g = gate(), dir = dir();
        if (s.walled()) {
            tag(side(g, dir, -9, CampGround.WALL + 0.5), Tidepool.tr("siege.walls.now", s.walls()), WHITE, s.walls() <= 0 ? Tidepool.tr("siege.walls.broken") : "", GOOD, picked.equals("walls"), "walls");
            tag(over(gate, CampGround.WALL - 0.5), Tidepool.tr("siege.gate.now", s.gate()), WHITE, s.gate() <= 0 ? Tidepool.tr("siege.gate.down") : s.gate() <= 40 ? Tidepool.tr("siege.gate.nearly") : "", GOOD, picked.equals("gate"), "gate");
            thing(over(gate, 2), 4, "gate");
        }
        tag(side(g, dir, s.walled() ? 9 : 0, CampGround.WALL + 0.5), Tidepool.tr("siege.inside.now", s.inside(), s.militia()), WHITE, s.food() > 0 ? Tidepool.tr("siege.food.now", s.food()) : Tidepool.tr("siege.starve.now"),
                s.food() > 0 ? SOFT : GOOD, picked.equals("inside"), "inside");

        for (int i = 0; i < msg.plots().size(); i++) {
            SiegeCamp.Plot p = msg.plots().get(i);
            boolean on = picked.equals(PLOT + i);
            tag(over(p.at(), 2.9), p.name(), WHITE, left(p) > 0 ? Tidepool.tr("camp.left", time(left(p))) : Tidepool.tr(p.firing() ? "siege.firing" : "camp.ready"), left(p) > 0 ? GOLD : p.firing() ? SOFT : GOOD, on, PLOT + i);
            thing(over(p.at(), 1), 3.6, PLOT + i);
        }
        for (int i : free()) {
            tag(over(msg.ground().plots().get(i), 0.9), Tidepool.tr("siege.build"), WHITE, "", SOFT, false, FREE + i);
            thing(over(msg.ground().plots().get(i), 0.4), 4, FREE + i);
        }
        for (Standing q : standing) body(q, "party");
    }

    private static Vec3 side(double[] from, double[] dir, double by, double up) {
        double[] at = CampShots.spot(from, dir, 0, by);
        return new Vec3(at[0], at[1] + up, at[2]);
    }

    /** The player's own party, at the right. */
    private void party(Fine f, SiegeCamp.State s) {
        title(f, Tidepool.tr("party.yours"), true);
        double y = titleY() + 15;
        if (s.most() == 0) {
            say(f, Tidepool.tr("siege.stat.party.none"), w - EDGE, y, true, SOFT, List::of);
            return;
        }
        say(f, Tidepool.tr("siege.party.now", s.troops(), s.most()) + (s.hurt() > 0 ? ", " + Tidepool.tr("siege.party.hurt", s.hurt()) : ""), w - EDGE, y, true, SOFT,
                () -> List.of(Tidepool.tr("siege.stat.party.tip"), s.hurt() > 0 ? Tidepool.tr("siege.stat.hurt.tip") : ""));
        double x = say(f, Tidepool.tr("siege.party.morale", s.morale()), w - EDGE, y + 13, true, SOFT, () -> List.of(Tidepool.tr("party.morale", s.morale())));
        say(f, Tidepool.tr("siege.food.now", s.pack()), x, y + 13, true, s.pack() < 2 ? BAD : SOFT, List::of);
        if (msg.storm() && s.troops() > 0) say(f, Tidepool.tr("siege.bodies.now", s.climb(), s.ram(), s.neither()), w - EDGE, y + 26, true, SOFT, () -> kinds(s));
    }

    // ---- for pictures ------------------------------------------------------------------------------------------------

    /** Opens it, with what can be built on the first free plot or without. */
    static void forShots(SiegeCamp.Open msg, boolean building) {
        SiegeCampScreen s = new SiegeCampScreen(msg);
        if (building) {
            s.plot = msg.ground().free().getFirst();
            s.choice = CampWork.offered().indexOf(CampWork.CATAPULT);
        }
        Minecraft.getInstance().setScreen(s);
    }
}
