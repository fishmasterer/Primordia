package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.arena.ArenaThing;
import dev.primordia.core.arena.Gathering;
import dev.primordia.core.arena.Gathering.Act;
import dev.primordia.core.arena.Gathering.Answer;
import dev.primordia.core.arena.Gathering.Beast;
import dev.primordia.core.arena.Gathering.Friend;
import dev.primordia.core.arena.Gathering.Guest;
import dev.primordia.core.arena.LairGround;
import dev.primordia.core.arena.LairStage;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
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
import java.util.function.Consumer;

/**
 * Before the fight with an apex (docs/arenas.md): everyone who goes in stands round a fire with the creatures they bring, on ground
 * laid for the picture alone ({@link LairStage}), and the apex waits behind the gate. What to do there, whom to bring and whom to ask are words along the bottom. The server decides all of it: this
 * shows a {@link Gathering} and hands back what is asked for.
 */
public class GateScreen extends WordsScreen {
    private static final String KIN = "kin", PAL = "pal", THING = "thing";
    /** The most of your creatures that are named at once. */
    private static final int NAMED = 16;
    /** Everyone's colour, for their names and the ring they stand in. */
    private static final int[] COLOURS = {0xFFF0C766, 0xFF7FDCF2, 0xFFF59BD0, 0xFFB4E56C};
    private static final Block[] RINGS = {Blocks.YELLOW_CONCRETE, Blocks.LIGHT_BLUE_CONCRETE, Blocks.PINK_CONCRETE, Blocks.LIME_CONCRETE};
    /** The tallest an apex is drawn, in blocks: a larger one would stand out of the picture. */
    private static final double TALLEST = 6.5;
    /** The widest ring round anybody. */
    private static final double WIDEST = 1.1;

    /** A ring on the ground round somebody. A player's is closed, that of a creature they bring is dotted. */
    private record Ring(Vec3 at, double wide, int colour, boolean closed) {}

    /** Where the fire is at the real lair. */
    private final BlockPos asked;
    @Nullable private LairStageView stage;
    /** Which of the places round their player each creature has, so that nobody moves when another comes or goes. */
    private final Map<UUID, UUID[]> places = new HashMap<>();
    /** Your creatures in the order they were first named. */
    private final List<UUID> known = new ArrayList<>();
    private final Consumer<Answer> answer;
    private Gathering now;
    private String picked;
    @Nullable private ArenaThing.Kind thing;
    private List<Ring> rings = List.of();
    private boolean left;

    /**
     * @param fire   where the fire is at the lair
     * @param answer sends the server what is asked for
     */
    public GateScreen(BlockPos fire, Gathering now, Consumer<Answer> answer) {
        super(Component.translatable("primordia.ui.gate.title"));
        asked = fire;
        this.now = now;
        this.answer = answer;
        picked = now.befriend() ? "befriend" : "fight";
    }

    /** How it stands now. */
    public void refresh(Gathering g) {
        if (now.befriend() != g.befriend() && (picked.equals("fight") || picked.equals("befriend"))) picked = g.befriend() ? "befriend" : "fight";
        now = g;
        rebuildWidgets();
    }

    private static String tr(String key, Object... with) { return Tidepool.tr("gate." + key, with); }

    private String where() { return Component.translatable("biome.primordia." + now.land().biome()).getString(); }

    private void ask(Act act, @Nullable UUID who) { answer.accept(new Answer(act, who)); }

    // ---- what may be done --------------------------------------------------------------------------------------------

    @Override
    List<String> ids() { return List.of("fight", "befriend", "pack", "ask", "know"); }

    @Override
    String chosen() { return picked; }

    @Override
    void press(String id) {
        if (id.startsWith(KIN)) {
            Beast b = now.yours().stream().filter(q -> id.equals(KIN + q.id())).findFirst().orElse(null);
            if (b == null) return;
            if (picked.equals("pack")) {
                Answer a = now.swap(b);
                if (a != null) answer.accept(a);
            }
            pick("pack");
        } else if (id.startsWith(PAL)) ask(Act.ASK, UUID.fromString(id.substring(PAL.length())));
        else if (id.startsWith(THING)) {
            thing = ArenaThing.Kind.valueOf(id.substring(THING.length()));
            rebuildWidgets();
        } else {
            pick(id);
            if (id.equals("fight") && now.befriend() && now.stops().fight().isEmpty()) ask(Act.FIGHT, null);
            if (id.equals("befriend") && !now.befriend() && now.stops().befriend().isEmpty()) ask(Act.BEFRIEND, null);
        }
    }

    private void pick(String id) {
        picked = id;
        rebuildWidgets();
    }

    @Override
    void step(int by) { pick(ids().get(Math.floorMod(ids().indexOf(picked) + by, ids().size()))); } // only looks: a click is what chooses

    /** Closing it is leaving the others. The server closes it by itself when they go in. */
    @Override
    public void onClose() {
        if (!left) ask(Act.LEAVE, null);
        left = true;
        super.onClose();
    }

    // ---- the lair ----------------------------------------------------------------------------------------------------

    /** The way from the gate to the viewer. */
    private static final double[] DIR = {0, 1};

    /** The ground they stand on, which is not that of the world: whatever grows at the lair can't get in the way. */
    private LairStageView stage() {
        if (stage == null) stage = new LairStageView(minecraft.level, asked, now.land());
        return stage;
    }

    @Override
    BlockPos place() { return BlockPos.containing(stage().fire()); }

    @Override
    double[] foot() {
        Vec3 f = stage().fire();
        return new double[]{f.x, f.y, f.z};
    }

    /** A place round the fire, as {@link LairGround} tells it. */
    private Vec3 spot(double[] of) { return vec(CampShots.spot(foot(), DIR, of[0], of[1])); }

    @Override
    Set<UUID> people() {
        Set<UUID> all = new HashSet<>();
        if (now.apex().body() != null) all.add(now.apex().body());
        for (Guest g : now.guests()) for (Beast b : g.pack()) all.add(b.id());
        return all;
    }

    /** The place of a creature beside its player: the one it has, or a free one. */
    private int slot(Guest g, UUID who, int of) {
        UUID[] has = places.computeIfAbsent(g.id(), q -> new UUID[ArenaPlan.PACK]);
        for (int k = 0; k < has.length; k++) {
            UUID in = has[k];
            if (k >= of || in != null && g.pack().stream().noneMatch(b -> b.id().equals(in))) has[k] = null;
        }
        for (int k = 0; k < of; k++) if (who.equals(has[k])) return k;
        for (int k = 0; k < of; k++) if (has[k] == null) {
            has[k] = who;
            return k;
        }
        return -1;
    }

    private static Vec3 vec(double[] v) { return new Vec3(v[0], v[1], v[2]); }

    /** The scale somebody is drawn at, with giants as large as there is room for. */
    private static float small(CreatureEntity c) { return TroopYardScreen.whole(c) * (float) Math.min(1, LairGround.LARGEST / TroopYardScreen.tall(c)); }

    /** The body of a player who is coming, or null while this game doesn't know it. */
    @Nullable
    private CreatureEntity body(Guest g) {
        Player p = g.id().equals(now.you()) ? minecraft.player : minecraft.level.getPlayerByUUID(g.id());
        return made("gate:" + g.id(), p == null ? g.design() : ClientForms.get(p).map(f -> f.genome).orElse(g.design()));
    }

    @Nullable
    private CreatureEntity body(String who, @Nullable UUID id, @Nullable Genome design) {
        CreatureEntity c = id == null ? null : bodies().get(id);
        return c != null ? c : made(who, design);
    }

    @Override
    void gather() {
        int of = Math.clamp(now.guests().size(), 1, ArenaPlan.PLAYERS), each = of == 1 ? ArenaPlan.PACK : of == 2 ? 2 : 1;
        CampShots.Shot s = LairGround.shot(foot(), DIR, of, (double) width / Math.max(1, height));
        CampView.to(s);
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> stand = new ArrayList<>();
        List<Ring> round = new ArrayList<>();
        Set<Integer> out = new HashSet<>();
        double[] middle = foot(), gate = CampShots.spot(middle, DIR, LairGround.APEX[0], LairGround.APEX[1]);
        for (int i = 0; i < Math.min(of, now.guests().size()); i++) {
            Guest g = now.guests().get(i);
            CreatureEntity c = body(g);
            Vec3 at = spot(LairGround.player(i, of));
            if (c != null) stand(cast, stand, "you" + i, c, at, gate, small(c));
            round.add(new Ring(at, c == null ? 1 : wide(stand), i, true));
            List<double[]> beside = LairGround.pack(i, of, each);
            for (Beast b : g.pack()) {
                int k = slot(g, b.id(), beside.size());
                if (k < 0) continue;
                CreatureEntity q = body("gate:" + b.id(), b.id(), b.design());
                if (q == null) continue;
                Vec3 there = spot(beside.get(k));
                stand(cast, stand, i + " " + b.id(), q, there, middle, small(q));
                round.add(new Ring(there, wide(stand), i, false));
                out.add(q.getId());
            }
        }
        CreatureEntity apex = body("gate:apex", now.apex().body(), now.apex().design());
        if (apex != null) {
            float whole = now.apex().body() != null && bodies().containsKey(now.apex().body()) ? apex.getScale() * apex.getAgeScale() : (float) now.apex().size();
            double tall = apex.getBbHeight() * whole / Math.max(0.1f, apex.getScale() * apex.getAgeScale());
            stand(cast, stand, "apex", apex, vec(gate), middle, whole * (float) Math.min(1, TALLEST / Math.max(0.1, tall)));
            out.add(apex.getId());
        }
        rings = round;
        cast(cast, stand, out, s.eye());
        CampView.ghost(List.of());
        CampView.more(this::lair);
        CampView.light(stage()::light);
    }

    private static double wide(List<Standing> all) { return Math.clamp(all.getLast().wide() * 0.55, 0.8, WIDEST); }

    @Override
    public void removed() {
        CampView.more(null);
        CampView.light(null);
        if (stage != null) stage.close();
        stage = null;
        super.removed();
    }

    /** The light on the stage, not that of the world. */
    @Override
    int light(Vec3 at) { return stage().light(at); }

    // The stage, and what stands on it: the fire, the gate of tusks, torches and the rings.

    private void lair(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers) {
        if (minecraft == null || minecraft.level == null) return;
        double[] dir = DIR;
        buffers.endBatch();
        stage().drawFirm(cam);
        boolean wet = now.land() == ArenaLand.CITY;
        int bright = LightTexture.FULL_BRIGHT, light = begin(pose, cam, vec(foot()), dir);
        if (wet) block(pose, buffers, bright, Blocks.SEA_LANTERN.defaultBlockState(), -0.35, 0, -0.35, 0.7, 0.7, 0.7);
        else block(pose, buffers, bright, Blocks.CAMPFIRE.defaultBlockState(), -0.7, 0, -0.7, 1.4, 1.4, 1.4);
        for (int i = 0; i < 9; i++) {
            double a = Math.PI * 2 * i / 9;
            block(pose, buffers, light, Blocks.COBBLESTONE.defaultBlockState(), Math.cos(a) * 1.05 - 0.17, -0.06, Math.sin(a) * 1.05 - 0.17, 0.34, 0.3, 0.34);
        }
        pose.popPose();
        for (double[] t : LairGround.TUSKS) for (int side = -1; side <= 1; side += 2) tusk(pose, cam, buffers, spot(new double[]{t[0], side * t[1]}), dir, side);
        for (double[] t : LairGround.TORCHES) for (int side = -1; side <= 1; side += 2) {
            light = begin(pose, cam, spot(new double[]{t[0], side * t[1]}), dir);
            block(pose, buffers, light, Blocks.DARK_OAK_LOG.defaultBlockState(), -0.1, -0.4, -0.1, 0.2, 2.4, 0.2);
            block(pose, buffers, bright, (wet ? Blocks.SEA_LANTERN : Blocks.SHROOMLIGHT).defaultBlockState(), -0.21, 2, -0.21, 0.42, 0.42, 0.42);
            pose.popPose();
        }
        for (Ring r : rings) {
            begin(pose, cam, r.at(), dir);
            BlockState dye = RINGS[r.colour() % RINGS.length].defaultBlockState();
            int n = (int) Math.round(r.wide() * (r.closed() ? 34 : 12));
            for (int i = 0; i < n; i++) {
                double a = Math.PI * 2 * i / n;
                block(pose, buffers, bright, dye, Math.cos(a) * r.wide() - 0.1, 0.01, Math.sin(a) * r.wide() - 0.1, 0.2, 0.05, 0.2);
            }
            pose.popPose();
        }
        buffers.endBatch();
        stage().drawWater(cam);
    }

    /** A tusk out of the ground, in pieces that each lean further in over the way. */
    private void tusk(PoseStack pose, Vec3 cam, MultiBufferSource buffers, Vec3 at, double[] dir, int side) {
        int light = begin(pose, cam, at, dir);
        pose.translate(0, -0.4, 0);
        for (int i = 0; i < 7; i++) {
            double thick = 0.62 - i * 0.075;
            pose.mulPose(Axis.ZP.rotationDegrees(side * (i == 0 ? -14 : 7)));
            block(pose, buffers, light, Blocks.BONE_BLOCK.defaultBlockState(), -thick / 2, 0, -thick / 2, thick, 0.78, thick);
            pose.translate(0, 0.72, 0);
        }
        pose.popPose();
    }

    // ---- the words ---------------------------------------------------------------------------------------------------

    @Override
    void buttons() {
        List<FinePress> words = new ArrayList<>();
        for (String id : ids()) words.add(FinePress.word(tr(id), () -> press(id)).on(() -> picked.equals(id)));
        List<FinePress> right = new ArrayList<>();
        if (now.ready()) right.add(FinePress.word(tr("unready"), () -> ask(Act.WAIT, null)));
        right.add(FinePress.word(tr("leave"), this::onClose));
        lay(words, right, gold(), says(), more());
    }

    private FinePress gold() {
        List<Guest> late = now.guests().stream().filter(g -> !g.ready() && !g.id().equals(now.you())).toList();
        if (now.ready()) {
            FinePress b = FinePress.gold(late.isEmpty() ? tr("go.starting") : late.size() == 1 ? tr("go.wait", Tidepool.fit(font, late.getFirst().name(), 80)) : tr("go.waits", late.size()), () -> {});
            b.active = false;
            return b;
        }
        FinePress b = FinePress.gold(tr(late.isEmpty() ? "go" : "go.ready"), () -> ask(Act.READY, null));
        b.active = now.stops().ready().isEmpty();
        return b;
    }

    private static String number(double v) { return Math.abs(v - Math.rint(v)) < 0.05 ? String.valueOf(Math.round(v)) : String.format(java.util.Locale.ROOT, "%.1f", v); }

    private static String stop(String why) { return why.isEmpty() ? "" : tr("stop." + why); }

    /** What is said about whatever is chosen, and what keeps you from going in. */
    private List<Said> says() {
        List<Said> out = new ArrayList<>();
        switch (picked) {
            case "fight" -> {
                out.add(new Said(tr("fight.how", where()), WHITE));
                var w = now.worth();
                String gear = w.gearAttack() + w.gearDefence() < 0.05 ? tr("fight.no_gear") : tr("fight.gear", number(w.gearAttack()), number(w.gearDefence()));
                out.add(new Said(tr("fight.body", number(w.attack()), number(w.defence())) + " " + gear, SOFT));
                out.add(new Said(stop(now.stops().fight()), BAD));
            }
            case "befriend" -> {
                out.add(new Said(tr("befriend.how", where()), WHITE));
                String all = String.join(", ", now.kin().stream().map(k -> k.allied() ? tr("befriend.ally", k.name()) : k.name()).toList());
                boolean stranger = now.stops().befriend().equals("stranger");
                if (!stranger) out.add(new Said(stop(now.stops().befriend()), BAD));
                if (!all.isEmpty()) out.add(new Said(now.needs() == now.kin().size() ? tr("befriend.needs_all", all) : tr("befriend.needs", now.needs(), all), stranger ? BAD : SOFT));
            }
            case "pack" -> {
                int each = now.strength().each(), of = now.guests().size();
                if (now.yours().isEmpty()) out.add(new Said(tr("pack.none"), SOFT));
                else {
                    String how = each == 1 ? tr("pack.how.one") : tr("pack.how.more", each);
                    out.add(new Said(how + (of > 1 ? " " + tr("pack.group", of, each) : ""), WHITE));
                    if (now.coming() >= each && now.yours().size() > each) out.add(new Said(tr("pack.full"), SOFT));
                }
            }
            case "ask" -> {
                out.add(new Said(tr("ask.how"), WHITE));
                if (now.guests().size() >= ArenaPlan.PLAYERS) out.add(new Said(tr("ask.full"), SOFT));
                else if (now.friends().isEmpty()) out.add(new Said(tr("ask.none"), SOFT));
            }
            default -> out.add(new Said(thing == null ? tr("know.how", where()) : Component.translatable(key(thing) + ".tip").getString(), WHITE));
        }
        if (!now.stops().ready().isEmpty()) out.add(new Said(stop(now.stops().ready()), BAD));
        return out;
    }

    private static String key(ArenaThing.Kind k) { return "primordia.arena.thing." + k.name().toLowerCase(Locale.ROOT); }

    /** Your creatures in an order that stays: the server tells of the nearest first, and they walk about. */
    private List<Beast> named() {
        for (Beast b : now.yours()) if (!known.contains(b.id())) known.add(b.id());
        return now.yours().stream().sorted(Comparator.comparingInt(b -> known.indexOf(b.id()))).toList();
    }

    /** Your creatures, those who can be asked, or what is in the arena. */
    private List<FinePress> more() {
        List<FinePress> out = new ArrayList<>();
        switch (picked) {
            case "pack" -> named().stream().sorted(Comparator.comparing((Beast b) -> !b.coming()).thenComparing(b -> !b.stop().isEmpty())).limit(NAMED).forEach(b -> {
                FinePress w = FinePress.word(Tidepool.fit(font, b.name(), 90), () -> press(KIN + b.id())).on(b::coming);
                w.active = now.swap(b) != null;
                out.add(b.stop().isEmpty() ? w : tip(w, Component.literal(stop(b.stop()))));
            });
            case "ask" -> {
                if (now.guests().size() < ArenaPlan.PLAYERS) for (Friend f : now.friends()) {
                    FinePress w = FinePress.word(f.asked() ? tr("ask.asked", f.name()) : f.name(), () -> press(PAL + f.id()));
                    w.active = !f.asked() && f.stop().isEmpty();
                    out.add(f.stop().isEmpty() ? w : tip(w, Component.literal(stop(f.stop()))));
                }
            }
            case "know" -> {
                for (ArenaThing.Kind k : now.land().kinds) out.add(FinePress.word(Component.translatable(key(k)).getString(), () -> press(THING + k)).on(() -> thing == k));
            }
            default -> {}
        }
        return out;
    }

    // ---- what is seen ------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        does(f);
        title(f, now.apex().name(), false);
        int of = now.guests().size();
        double y = titleY() + 15;
        List<String> about = new ArrayList<>(List.of(tr("of." + now.land().name().toLowerCase(Locale.ROOT)), tr("step." + Math.clamp(now.strength().step(), 1, 4))));
        if (of > 1) about.addAll(List.of(tr("health." + Math.min(of, 4), now.strength().health()), tr("hits")));
        for (String s : about) {
            line(f, s, EDGE, y, half(), SOFT);
            y += 13;
        }
        title(f, tr("crown"), true);
        f.say(Component.literal(tr("crowns", now.crowns(), now.all())), w - EDGE, titleY() + 15, SOFT, 1);
        if (of > 1) f.say(Component.literal(tr("readied", now.readied(), of)), w - EDGE, titleY() + 28, now.readied() == of ? GOOD : SOFT, 1);

        for (Standing q : standing) {
            Vec3 over = q.feet().add(0, q.tall() + 0.35, 0);
            if (q.id().equals("apex")) tag(over, now.apex().name(), WHITE, tr(now.befriend() ? "befriend" : "fight"), now.befriend() ? GOOD : GOLD, false, "");
            else if (q.id().startsWith("you")) {
                int i = Integer.parseInt(q.id().substring(3));
                if (i >= of) continue;
                Guest g = now.guests().get(i);
                tag(over, g.id().equals(now.you()) ? tr("you") : g.name(), COLOURS[i % COLOURS.length], of == 1 ? "" : tr(g.ready() ? "ready" : "choosing"), g.ready() ? GOOD : SOFT, false, "");
            } else {
                int i = Integer.parseInt(q.id().substring(0, 1));
                if (i >= of) continue;
                String id = q.id().substring(2);
                boolean mine = now.guests().get(i).id().equals(now.you());
                for (Beast b : now.guests().get(i).pack())
                    if (b.id().toString().equals(id)) tag(over, b.name(), COLOURS[i % COLOURS.length], "", SOFT, false, mine ? KIN + id : "");
                if (mine) body(q, KIN + id);
            }
        }
    }
}
