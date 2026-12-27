package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.BodyTalk;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.WeaponLook;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.social.SocialRules;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.BefriendPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a player sees while a wild creature makes up its mind about them ({@code docs/befriending.md}): the two of them at the top
 * of the screen, as they stand and move, closer together the more it trusts you; one line that says what its body means, which
 * stays away once you have learned it; and its name when it has come to you. The picture is there because a hill or a tree can
 * stand between you.
 */
public final class Befriending {
    private Befriending() {}

    /** The picture's height, half its width, and how far apart the two stand in it before it trusts you at all. */
    static final int HIGH = 60, HALF = 112, APART = 58;
    /** Ticks its name stays, and how many right answers teach you a mood. */
    static final int NAMED = 100, LEARNED = 3;

    private static final PartLookup PARTS = WeaponLook.with(PartDataLoader.INSTANCE);

    /** The creature in the picture, since when, and when it went. */
    private static int id = -1;
    private static long since, gone;
    private static double share, wasShare;
    private static BodyTalk mood = BodyTalk.NONE;
    private static long moodSince;
    /** What it made of the last answer ({@link BefriendPayload}), or -1, and when. */
    private static int took = -1;
    private static long tookAt;
    /** The mood it last showed that can be answered, and whether its line shows although you know it: you have just got it wrong. */
    private static BodyTalk asked = BodyTalk.NONE;
    private static boolean remind;
    private static BefriendPayload trust;
    private static long trustAt;
    private static int[] learned;

    static void took(BefriendPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = mc.level.getGameTime();
        took = msg.what();
        tookAt = now;
        CreatureEntity c = mc.level.getEntity(msg.creature()) instanceof CreatureEntity e ? e : null;
        switch (msg.what()) {
            case BefriendPayload.RIGHT, BefriendPayload.SETTLED -> {
                learn(asked);
                remind = false;
            }
            case BefriendPayload.EARLY, BefriendPayload.WRONG -> remind = true;
            default -> {
                trust = msg;
                trustAt = now;
                id = msg.creature();
                if (c != null) BefriendView.touch(c);
                return;
            }
        }
        if (msg.what() != BefriendPayload.SETTLED && c != null) BefriendView.show(c);
    }

    /** Once a client tick. */
    static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            clear();
            return;
        }
        long now = mc.level.getGameTime();
        int with = ClientState.hud.impressId();
        if (trust != null) {
            if (now - trustAt == BodyTalk.TOUCH_TICKS + 16 && !trust.name().isEmpty() && mc.screen == null && mc.player.hurtTime == 0
                    && mc.level.getEntity(trust.creature()) instanceof CreatureEntity c) mc.setScreen(new NameFriendScreen(c, trust.name()));
            if (now - trustAt > NAMED || now < trustAt) trust = null;
        }
        boolean touching = trust != null && now - trustAt < BodyTalk.TOUCH_TICKS;
        if (with >= 0 && with != id && !touching) {
            id = with;
            since = now;
            gone = 0;
            took = -1;
            mood = asked = BodyTalk.NONE;
            share = wasShare = 0;
        } else if (with < 0 && !touching && id >= 0) {
            if (gone == 0) gone = now;
            if (now - gone > 10) id = -1;
        } else gone = 0;
        wasShare = share;
        if (id < 0) return;
        if (!(mc.level.getEntity(id) instanceof CreatureEntity c)) return;
        double to = touching ? 1 : c.rapport() < 0 ? share : 0.92 * Mth.clamp(c.rapport() / (double) SocialRules.RAPPORT_GOAL, 0, 1) - 0.1 * ClientState.hud.misses();
        share += (to - share) * 0.12;
        if (c.talk() != mood) {
            mood = c.talk();
            moodSince = now;
            if (mood != BodyTalk.NONE) asked = mood;
        }
    }

    static void clear() {
        id = -1;
        trust = null;
        took = -1;
    }

    // ---- what the player knows ---------------------------------------------------------------------------------

    private static int[] learned() {
        if (learned == null) {
            learned = new int[BodyTalk.values().length];
            String saved;
            try { saved = PrimordiaClientConfig.MOODS_LEARNED.get(); } catch (RuntimeException e) { saved = ""; }
            String[] parts = saved.split(",");
            for (int i = 0; i < learned.length && i < parts.length; i++)
                try { learned[i] = Mth.clamp(Integer.parseInt(parts[i].trim()), 0, LEARNED); } catch (NumberFormatException ignored) { }
        }
        return learned;
    }

    private static void learn(BodyTalk what) {
        int[] l = learned();
        if (l[what.ordinal()] >= LEARNED) return;
        l[what.ordinal()]++;
        try {
            PrimordiaClientConfig.MOODS_LEARNED.set(String.join(",", Arrays.stream(l).mapToObj(String::valueOf).toList()));
        } catch (RuntimeException e) {
            // Config not loaded (a dev run): it counts for this session only.
        }
    }

    // ---- the screen --------------------------------------------------------------------------------------------

    static void render(GuiGraphics g, Font font, Minecraft mc, int w, int h, int top) {
        if (mc.level == null || mc.player == null) return;
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        double now = mc.level.getGameTime() + pt;
        if (trust != null) named(g, font, w, h, now - trustAt);
        if (id < 0 || !(mc.level.getEntity(id) instanceof CreatureEntity c)) return;
        double in = Ease.out(0, 12, now - since) * (gone == 0 ? 1 : 1 - Ease.in(0, 10, now - gone));
        int y = (int) Math.round(Math.max(3, top + 2) - (1 - in) * (HIGH + 30)), ground = y + HIGH - 6;
        double close = Mth.lerp(pt, wasShare, share);
        shade(g, w / 2, y);
        line(g, w / 2, ground, close);
        pair(g, mc.player, c, w / 2, ground, close, pt);
        boolean touching = trust != null;
        // Its mood, or its name while it shows none, and the slips that are left if you have made one.
        String word = touching || mood == BodyTalk.NONE ? c.speciesName() : Tidepool.tr("befriend.mood." + key(mood));
        double flash = took >= 0 && now - tookAt < 16 ? 1 - (now - tookAt) / 16 : 0;
        boolean bad = took == BefriendPayload.WRONG;
        int ink = flash > 0 ? mix(Tidepool.GILT, bad ? Tidepool.BAD_LIGHT : Tidepool.GOOD, flash) : Tidepool.GILT;
        Tidepool.centred(g, font, word, w / 2, ground + 5, ink, true);
        int right = w / 2 + font.width(word) / 2 + 5;
        ItemStack food = c.wishIcon();
        if (mood == BodyTalk.HUNGRY && !food.isEmpty()) {
            g.renderItem(food, right, ground + 1);
            right += 19;
        }
        int slips = ClientState.hud.misses();
        if (!touching && slips > 0) for (int m = 0; m < SocialRules.MAX_MISSES; m++) Tidepool.icon(g, m < slips ? "miss" : "miss_empty", right + m * 9, ground + 4);
        if (!touching) hint(g, font, c, w, h, now, food);
    }

    /** One line over the hotbar: what its body means and what to do back. It stays away once you know the mood, unless you slip. */
    private static void hint(GuiGraphics g, Font font, CreatureEntity c, int w, int h, double now, ItemStack food) {
        String text;
        double age = now - moodSince, alpha;
        if (took == BefriendPayload.EARLY && now - tookAt < 40) {
            text = Tidepool.tr("befriend.early." + key(asked));
            alpha = 1 - Ease.line(30, 40, now - tookAt);
        } else if (took == BefriendPayload.WRONG && now - tookAt < 40) {
            text = Tidepool.tr("befriend.wrong");
            alpha = 1 - Ease.line(30, 40, now - tookAt);
        } else if (mood == BodyTalk.NONE) return;
        else {
            if (learned()[mood.ordinal()] >= LEARNED && !remind) return;
            String line = "befriend.hint." + key(mood);
            boolean now2 = mood.inTime(c.talkTicks()) && Language.getInstance().has("primordia.ui." + line + ".now");
            text = mood == BodyTalk.HUNGRY ? Tidepool.tr(line, food.getHoverName().getString()) : mood == BodyTalk.WATCH ? Tidepool.tr(line, c.speciesName()) : Tidepool.tr(now2 ? line + ".now" : line);
            alpha = Ease.line(4, 12, age);
        }
        int a = (int) (255 * alpha);
        if (a < 8) return;
        Tidepool.centred(g, font, text, w / 2, h - 99, a << 24 | Tidepool.TEXT & 0xFFFFFF, true);
    }

    /** Its name, large, as it comes to you. */
    private static void named(GuiGraphics g, Font font, int w, int h, double age) {
        double alpha = Ease.line(8, 20, age) * (1 - Ease.line(NAMED - 15, NAMED, age));
        int a = (int) (255 * alpha);
        if (a < 8) return;
        String name = trust.species();
        g.pose().pushPose();
        g.pose().translate(w / 2.0, h * 0.7, 0);
        g.pose().scale(2, 2, 1);
        g.drawString(font, name, -font.width(name) / 2, 0, a << 24 | Tidepool.GILT & 0xFFFFFF, true);
        g.pose().popPose();
        String land = trust.place();
        String line = land.isEmpty() || !Language.getInstance().has(land) ? Tidepool.tr("befriend.trust.plain", name)
                : Tidepool.tr("befriend.trust", name, Component.translatable(land).getString());
        Tidepool.centred(g, font, line, w / 2, (int) (h * 0.7) + 21, a << 24 | Tidepool.TEXT & 0xFFFFFF, true);
    }

    static String key(BodyTalk b) { return b.name().toLowerCase(java.util.Locale.ROOT); }

    private static int mix(int from, int to, double k) {
        int out = 0xFF;
        for (int s = 16; s >= 0; s -= 8) out = out << 8 | (int) Math.round(Mth.lerp(k, from >> s & 255, to >> s & 255));
        return out;
    }

    /** Soft dark behind the two, with no edge: they stand before leaves and sky alike. */
    private static void shade(GuiGraphics g, int cx, int y) {
        int step = 6, wide = HALF + 24;
        for (int x = -wide; x < wide; x += step) {
            double k = 1 - Mth.square((x + step / 2.0) / wide);
            int a = (int) (130 * k * k);
            g.fillGradient(cx + x, 0, cx + x + step, y + HIGH / 2, a * 2 / 3 << 24 | 0x0E0B09, a << 24 | 0x0E0B09);
            g.fillGradient(cx + x, y + HIGH / 2, cx + x + step, y + HIGH + 26, a << 24 | 0x0E0B09, 0x0E0B09);
        }
    }

    /** The ground under them, fading out to both sides, and warm where trust has grown. */
    private static void line(GuiGraphics g, int cx, int y, double close) {
        int rgb = mix(0xFFC9C0AC, Tidepool.GILT, Ease.clamp(close)) & 0xFFFFFF;
        for (int x = -HALF; x < HALF; x += 4) {
            double k = 1 - Mth.square((x + 2.0) / HALF);
            g.fill(cx + x, y, cx + x + 4, y + 1, (int) (200 * k) << 24 | rgb);
        }
    }

    // ---- the two bodies ----------------------------------------------------------------------------------------

    /** How far a body reaches at rest: behind, ahead and up, in its own blocks. */
    private record Reach(double back, double front, double up) {}

    private static final Map<Genome, Reach> REACH = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Genome, Reach> e) { return size() > 12; }
    };

    private static Reach reach(Genome genome, CreatureRig rig) {
        return REACH.computeIfAbsent(genome, k -> {
            var rest = new CreatureRig.Motion(0, 0, 0, 0);
            double back = 0, front = 0, up = 0.1;
            for (OrientedBox b : BodyMesher.build(genome, PARTS, rig, rig.pose(rest, CreatureRig.FLAT), rest, 0, CreatureLooks.get(genome, rig).look(), FaceInput.NONE))
                for (int i = 0; i < 8; i++) {
                    Vec3 p = b.corner(i);
                    back = Math.max(back, -p.z());
                    front = Math.max(front, p.z());
                    up = Math.max(up, p.y());
                }
            return new Reach(back, front, up);
        });
    }

    private static void pair(GuiGraphics g, Player me, CreatureEntity c, int cx, int ground, double close, float pt) {
        var form = ClientForms.get(me).orElse(null);
        var look = TroopLooks.of(c);
        if (form == null || look == null || look.rig() == null) return;
        Reach mine = reach(form.shown().genome(), form.shown().rig()), its = reach(look.genome(), look.rig());
        double mySize = form.drawScale(me), itsSize = c.getScale() * c.getAgeScale() * look.body().size();
        // Each fits its half; between them the larger one stays the larger, if not by as much as it is.
        double rel = Math.sqrt(Mth.clamp(its.up * itsSize / (mine.up * mySize), 0.25, 4)), s1 = fit(mine) * Math.min(1, 1 / rel), s2 = fit(its) * Math.min(1, rel);
        double gap = 1 + APART * (1 - Ease.clamp(close)) + (close < 0 ? -10 * close : 0);
        g.enableScissor(cx - HALF - 20, 0, cx + HALF + 20, ground + 4);
        body(g, form.shown().genome(), form.shown().rig(), form.animator.motion(pt), CreatureRenderer.face(me, Mth.rotLerp(pt, me.yHeadRotO, me.yHeadRot), false),
                cx - gap / 2 - mine.front * s1 * 0.95, ground, s1, false, false);
        body(g, look.genome(), look.rig(), c.motion(pt), CreatureRenderer.face(c, Mth.rotLerp(pt, c.yHeadRotO, c.yHeadRot), c.isDowned()),
                cx + gap / 2 + its.front * s2 * 0.95, ground, s2, true, c.isDowned());
        g.disableScissor();
    }

    private static double fit(Reach r) { return Math.min((HIGH - 18) / r.up, (HALF - 24) / Math.max(0.1, r.back + r.front)); }

    private static void body(GuiGraphics g, Genome genome, CreatureRig rig, CreatureRig.Motion motion, FaceInput face, double x, double y, double scale, boolean left, boolean lies) {
        var look = CreatureLooks.get(genome, rig);
        List<OrientedBox> boxes = BodyMesher.build(genome, PARTS, rig, rig.pose(motion, CreatureRig.FLAT), motion, 0, look.look(), face);
        float s = (float) scale;
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(x, y, 120);
        ps.scale(s, s, -s);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-6));
        ps.mulPose(Axis.YP.rotationDegrees(left ? 108 : -108)); // side on, turned a little to whoever looks
        if (lies) {
            ps.translate(0, genome.maxRadius(), 0);
            ps.mulPose(Axis.ZP.rotationDegrees(80));
        }
        ps.scale(-1, 1, 1);
        Lighting.setupForEntityInInventory();
        CreatureRenderer.drawLook(boxes, genome, look, ps.last(), g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        g.flush();
        Lighting.setupFor3DItems();
        ps.popPose();
    }
}
