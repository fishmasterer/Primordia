package dev.primordia.neoforge.client;

import dev.primordia.core.civ.Ending;
import dev.primordia.core.fx.EndingFx;
import dev.primordia.core.fx.FxPen;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.EndingChoicePayload;
import dev.primordia.neoforge.network.EndingChoicePayload.Press;
import dev.primordia.neoforge.network.EndingPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The three ways the Civilization stage can end, side by side before the Unity Spire, or the Hall where none stands: every city's flag, the bell
 * of the town's last act, and its allies (docs/city-moments.md). Working toward one only sets the goal line; the two that end the stage say so first.
 */
public final class EndingsScreen extends PlaceScreen {
    /** Below this width, in fine pixels, the words are fewer. */
    private static final int NARROW = 380;
    private static final int CARD = 27;

    private EndingChoicePayload m;
    private String picked;
    @Nullable private double[] foot, dir;

    private EndingsScreen(EndingChoicePayload m) {
        super(Component.translatable("primordia.ui.ending.choice.title"));
        this.m = m;
        picked = m.united() ? Ending.UNION.id : m.aim().isEmpty() ? Ending.LAST_ACT.id : m.aim();
    }

    /** From the server: opens it, or shows the open one anew. */
    public static void told(EndingChoicePayload m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || m.light() < 0 || m.light() > LightRing.Light.TRADE.ordinal()) return;
        if (mc.screen instanceof EndingsScreen s) {
            s.m = m;
            s.rebuildWidgets();
        } else mc.setScreen(new EndingsScreen(m));
    }

    private static String tr(String key, Object... args) { return Tidepool.tr("ending.choice." + key, args); }

    private static void send(String what) { PacketDistributor.sendToServer(new Press(what)); }

    private Ending ending() { return Ending.byId(picked).orElse(Ending.EVERY_CITY); }

    private String act() { return net.minecraft.client.resources.language.I18n.get("primordia.msg.civ.acts.name." + m.act()); }

    // ---- what there is ---------------------------------------------------------------------------------------------------

    @Override
    int tiles() { return 0; }

    @Override
    List<String> ids() { return Arrays.stream(Ending.values()).map(e -> e.id).toList(); }

    @Override
    String chosen() { return picked; }

    @Override
    void press(String id) {
        if (!ids().contains(id) || id.equals(picked)) return; // what ends the stage is done by its button alone
        picked = id;
        rebuildWidgets();
    }

    @Override
    void step(int by) { press(ids().get(Math.floorMod(ids().indexOf(picked) + by, 3))); }

    @Override
    BlockPos place() { return m.foot(); }

    @Override
    Set<UUID> people() { return Set.of(); }

    // ---- the picture -----------------------------------------------------------------------------------------------------

    /** Before the Spire on the side with most to see, or where the player stands when the Spire is far from here. */
    private void look() {
        if (dir != null) return;
        boolean here = minecraft.player.position().closerThan(Vec3.atCenterOf(m.foot()), 96) && minecraft.level.hasChunkAt(m.foot());
        Vec3 at = here ? Vec3.atBottomCenterOf(m.foot()) : CampView.under();
        foot = new double[]{at.x, at.y, at.z};
        double best = -9;
        for (int i = 0; i < 8; i++) {
            double[] d = CampShots.turned(new double[]{0, 1}, i);
            List<Vec3> spots = new ArrayList<>();
            for (double[] p : List.of(EndingFx.EVERY, EndingFx.ACT, EndingFx.UNION)) for (double up : new double[]{1.2, 3.6}) spots.add(spot(d, p[0], p[1], up));
            double good = CampView.shows(shot(d), spots) - 0.02 * i;
            if (good > best) {
                best = good;
                dir = d;
            }
        }
    }

    private static double[] side(double[] d) { return new double[]{d[1], -d[0]}; }

    private Vec3 spot(double[] d, double right, double out, double up) {
        double[] s = side(d);
        return new Vec3(foot[0] + s[0] * right + d[0] * out, foot[1] + up, foot[2] + s[1] * right + d[1] * out);
    }

    private CampShots.Shot shot(double[] d) {
        // The three of them fill the width of a wide window and of a phone's alike.
        double far = Math.clamp(12.5 / Math.max(0.9, Math.tan(Math.toRadians(29)) * width / Math.max(1.0, height)), 10, 19);
        Vec3 eye = spot(d, 0, 4.5 + far, 3.6), at = spot(d, 0, 0, 1.6);
        return new CampShots.Shot(new double[]{eye.x, eye.y, eye.z}, new double[]{at.x, at.y, at.z}, 58);
    }

    @Override
    void gather() {
        look();
        CampShots.Shot shot = shot(dir);
        CampView.to(shot);
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        for (int i = 0; i < m.rulers().size(); i++) {
            EndingPayload.Ruler r = m.rulers().get(i);
            CreatureEntity c = made("ending:" + i, r.genome());
            if (c == null) continue;
            if (r.dress() != 0) c.setDress(r.dress());
            double[] p = EndingFx.ally(i, m.rulers().size());
            stand(cast, now, Ending.UNION.id, c, spot(dir, p[0], p[1], 0), shot.eye(), TroopYardScreen.whole(c));
        }
        cast(cast, now, others(), shot.eye());
        CampView.ghost(List.of());
    }

    /** Whether the flags and the bell are to be drawn, for {@code ApexFxClient}. */
    public static boolean on() { return Minecraft.getInstance().screen instanceof EndingsScreen s && s.dir != null && CampView.on(); }

    private static EndingsScreen shown() { return (EndingsScreen) Minecraft.getInstance().screen; }

    public static int light() {
        Vec3 at = shown().spot(shown().dir, 0, 5, 3);
        return LevelRenderer.getLightColor(Minecraft.getInstance().level, BlockPos.containing(at));
    }

    public static void props(FxPen pen, Vec3 cam, float partial) {
        EndingsScreen s = shown();
        String way = switch (LightRing.Light.values()[s.m.light()]) {
            case FORCE -> "block/red_concrete";
            case INFLUENCE -> "block/lime_concrete";
            default -> "block/light_blue_concrete";
        };
        EndingFx.choice(pen, s.foot[0] - cam.x, s.foot[1] - cam.y, s.foot[2] - cam.z, side(s.dir), s.dir, s.m.held(), s.m.left().size(), s.m.dye(), way,
                s.m.rulers().stream().map(EndingPayload.Ruler::dye).toList(), (Minecraft.getInstance().level.getGameTime() % 24000 + partial) / 20);
    }

    // ---- the words -------------------------------------------------------------------------------------------------------

    private boolean narrow() { return w < NARROW; }

    private double cardsY() { return h - 40 - CARD - 6; }

    @Override
    double low() { return cardsY(); }

    @Override
    double factsY() { return h - 32; }

    @Override
    double shadeY() { return cardsY() - 26; }

    @Override
    void buttons() {
        List<FinePress> end = new ArrayList<>();
        Ending e = ending();
        boolean aimed = m.aim().equals(picked);
        boolean acts = e == Ending.LAST_ACT || e == Ending.UNION && m.united();
        if (m.lead() && !aimed) end.add(acts ? FinePress.word(tr("aim.only"), () -> send(Press.AIM + picked)) : FinePress.gold(tr("aim"), () -> send(Press.AIM + picked)));
        if (e == Ending.LAST_ACT) {
            FinePress call = FinePress.gold(tr("vote"), () -> {
                send(Press.CALL);
                onClose();
            });
            call.active = m.no().isEmpty();
            end.add(call);
        } else if (acts) {
            FinePress unite = FinePress.gold(tr(m.asked() ? "unite.sure" : "unite"), () -> send(Press.UNITE));
            unite.active = m.lead();
            end.add(unite);
        }
        addRenderableWidget(FinePress.word(Tidepool.tr("talk.leave"), this::onClose)).at(EDGE, h - 11);
        end(1, end);
        room[0] = narrow() ? w - EDGE : room[1];
    }

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        double y = head(f, tr("title"));
        int left = m.left().size();
        String held = left > 0 && left < 4 && !narrow() ? tr("held.left", m.held(), m.all(), String.join(", ", m.left())) : tr("held", m.held(), m.all());
        line(f, held, EDGE, y, headRoom(), SOFT);
        f.say(Tidepool.title(Tidepool.money(m.fund())), w - EDGE, titleY(), WHITE, 1);
        f.say(Component.literal(tr("fund")), w - EDGE, y, SOFT, 1);

        String many = Tidepool.number(m.price());
        name(EndingFx.EVERY, Ending.EVERY_CITY, tr("every"), left == 0 ? tr("every.done") : tr(narrow() ? "every.short" : "every.left", left));
        name(EndingFx.ACT, Ending.LAST_ACT, act(), narrow() || left == 0 ? many : left == 1 ? tr("act.one", many) : tr("act.price", many, left));
        name(EndingFx.UNION, Ending.UNION, tr("union"), left == 0 ? tr("union.none") : tr("union.count", m.allies(), left));

        double gap = 6, wide = (w - 2 * EDGE - 2 * gap) / 3;
        String[] keys = {"every", "act", "union"};
        for (int i = 0; i < 3; i++) {
            String id = Ending.values()[i].id;
            double x = EDGE + i * (wide + gap), top = cardsY();
            boolean on = id.equals(picked), over = spot(x, top, wide, CARD, id);
            f.box(x - 1, top - 1, wide + 2, CARD + 2, on ? GOLD : over ? 0xFFB99A5A : 0xFF6B5236);
            f.box(x, top, wide, CARD, 0xF0241A14);
            f.say(Component.literal(Tidepool.fit(font, tr(keys[i] + ".what"), (int) wide - 10)), x + 5, top + 4, on ? GOLD : WHITE, 0);
            boolean aim = m.aim().equals(id);
            f.say(Component.literal(Tidepool.fit(font, tr(aim ? "aimed" : keys[i] + ".more"), (int) wide - 10)), x + 5, top + 15, aim ? GOOD : SOFT, 0);
        }

        switch (ending()) {
            case EVERY_CITY -> facts(f, tr("every.first"), WHITE, tr("every.second"), SOFT);
            case LAST_ACT -> {
                String no = m.no().map(c -> act() + ": " + Tidepool.named(c.getString())).orElse("");
                facts(f, no.isEmpty() ? tr("act.first", act()) : no, no.isEmpty() ? WHITE : BAD, tr("act.second", Tidepool.number(m.each())), SOFT);
            }
            case UNION -> facts(f, tr(m.united() ? "union.ready" : "union.first"), WHITE, tr(m.united() ? "union.ready.second" : "union.second"), SOFT);
        }
    }

    private void name(double[] at, Ending e, String name, String under) {
        boolean on = e.id.equals(picked);
        tag(spot(dir, at[0], at[1], at[2]), name, on ? GOLD : WHITE, under, SOFT, on, e.id);
        thing(spot(dir, at[0], at[1], 2.4), 5, e.id);
    }
}
