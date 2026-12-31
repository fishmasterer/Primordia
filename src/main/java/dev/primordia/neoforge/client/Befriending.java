package dev.primordia.neoforge.client;

import dev.primordia.core.anim.BodyTalk;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.social.SocialRules;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.client.ui.SideBody;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.BefriendPayload;
import dev.primordia.neoforge.network.WhoRestsPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.Arrays;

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
    static final int NAMED = 110, LEARNED = 3;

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
    /** A hungry alpha has looked through what you carry, and found nothing it eats. */
    private static boolean nothing;
    private static BefriendPayload trust;
    private static long trustAt;
    private static int[] learned;

    static void took(BefriendPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = mc.level.getGameTime();
        if (msg.what() == BefriendPayload.NO_FOOD) {
            nothing = true;
            return;
        }
        nothing = false;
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
                if (!msg.name().isEmpty()) {
                    unnamed = msg;
                    unnamedAt = now;
                }
                id = msg.creature();
                return;
            }
        }
    }

    /** A friend that a full party has no place for: who rests is asked once it has its name. */
    @Nullable private static WhoRestsPayload.Ask rests;
    private static long restsAt;

    /** A new friend that has yet to be named: the window waits for a quiet moment, since it comes only once. */
    @Nullable private static BefriendPayload unnamed;
    private static long unnamedAt;
    /** How long it waits in ticks. */
    private static final int NAME_WAITS = 1200;

    private static void askName(Minecraft mc, long now) {
        if (unnamed == null || now - unnamedAt < BodyTalk.TOUCH_TICKS + 32) return;
        if (now - unnamedAt > NAME_WAITS || !(mc.level.getEntity(unnamed.creature()) instanceof CreatureEntity c)) {
            unnamed = null;
            return;
        }
        if (mc.screen != null || mc.player.hurtTime > 0 || dev.primordia.neoforge.client.moment.MomentPlayer.holding() || RhythmClient.active()) return;
        String name = unnamed.name();
        unnamed = null;
        mc.setScreen(new NameFriendScreen(c, name));
    }

    static void asked(WhoRestsPayload.Ask msg) {
        rests = msg;
        restsAt = Minecraft.getInstance().level.getGameTime();
    }

    private static void askWho(Minecraft mc, long now) {
        // The touch and the name come first; both are told of just after the question. Then it is asked at the side ({@link FriendPopUp}).
        if (rests == null || unnamed != null || now - restsAt < 3 || trust != null && now - trustAt <= BodyTalk.TOUCH_TICKS + 34 || mc.screen != null) return;
        if (now - restsAt > dev.primordia.neoforge.nest.WhoRests.WAITS || !(mc.level.getEntity(rests.creature()) instanceof CreatureEntity c)) {
            rests = null;
            return;
        }
        trust = null;
        FriendPopUp.show(mc, rests, c.getName().getString());
        rests = null;
    }

    /** Once a client tick. */
    static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            clear();
            return;
        }
        long now = mc.level.getGameTime();
        askName(mc, now);
        askWho(mc, now);
        FriendPopUp.tick(mc);
        int with = ClientState.hud.impressId();
        if (trust != null) {
            if (now - trustAt > NAMED || now < trustAt) trust = null;
        }
        boolean touching = trust != null && now - trustAt < BodyTalk.TOUCH_TICKS + 36 || mc.screen instanceof NameFriendScreen;
        if (with >= 0 && with != id && !touching) {
            id = with;
            since = now;
            gone = 0;
            nothing = false;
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

    /** Whether its name is on the screen, or you are giving it one: chat keeps away. */
    static boolean naming() { return trust != null || Minecraft.getInstance().screen instanceof NameFriendScreen; }

    /** Whether the two bodies, or the name of the one that came to you, are on the screen. */
    public static boolean shows() { return id >= 0 || trust != null; }

    static void clear() {
        id = -1;
        trust = null;
        rests = null;
        unnamed = null;
        FriendPopUp.clear();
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
        if (trust != null && !(mc.screen instanceof NameFriendScreen)) named(g, font, w, h, now - trustAt);
        if (id < 0 || !(mc.level.getEntity(id) instanceof CreatureEntity c)) return;
        double in = Ease.out(0, 12, now - since) * (gone == 0 ? 1 : 1 - Ease.in(0, 10, now - gone));
        int y = (int) Math.round(Math.max(3, top + 2) - (1 - in) * (HIGH + 30)), ground = y + HIGH - 6;
        double close = Mth.lerp(pt, wasShare, share);
        shade(g, w / 2, y);
        line(g, w / 2, ground, close);
        pair(g, mc.player, c, w / 2, ground, close, pt);
        boolean touching = naming();
        // Its mood, or its kind while it shows none, and the slips that are left if you have made one.
        String word = mood == BodyTalk.NONE ? c.speciesName() : Tidepool.tr("befriend.mood." + key(mood));
        double flash = took >= 0 && now - tookAt < 16 ? 1 - (now - tookAt) / 16 : 0;
        boolean bad = took == BefriendPayload.WRONG;
        int ink = flash > 0 ? mix(Tidepool.GILT, bad ? Tidepool.BAD_LIGHT : Tidepool.GOOD, flash) : Tidepool.GILT;
        if (!touching) Tidepool.centred(g, font, word, w / 2, ground + 5, ink, true); // then its name stands large below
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
        else if (mood == BodyTalk.HUNGRY && food.isEmpty()) { // an alpha: it doesn't say what it eats
            text = Tidepool.tr(nothing ? "befriend.hint.alpha_hungry.none" : "befriend.hint.alpha_hungry");
            alpha = Ease.line(4, 12, age);
        } else {
            if (learned()[mood.ordinal()] >= LEARNED && !remind) return;
            String line = "befriend.hint." + key(mood);
            boolean now2 = mood.inTime(c.talkTicks()) && Language.getInstance().has("primordia.ui." + line + ".now");
            text = mood == BodyTalk.HUNGRY ? Tidepool.tr(line, food.getHoverName().getString()) : mood == BodyTalk.WATCH ? Tidepool.tr(line, c.speciesName()) : Tidepool.tr(now2 ? line + ".now" : line);
            alpha = Ease.line(4, 12, age);
        }
        int a = (int) (255 * alpha);
        if (a < 8) return;
        Tidepool.centred(g, font, text, w / 2, Hud.overLine(h - 99), a << 24 | Tidepool.TEXT & 0xFFFFFF, true);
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

    private static void pair(GuiGraphics g, Player me, CreatureEntity c, int cx, int ground, double close, float pt) {
        var form = ClientForms.get(me).orElse(null);
        var look = TroopLooks.of(c);
        if (form == null || look == null || look.rig() == null) return;
        SideBody.Reach mine = SideBody.reach(form.shown().genome(), form.shown().rig()), its = SideBody.reach(look.genome(), look.rig());
        double mySize = form.drawScale(me), itsSize = c.getScale() * c.getAgeScale() * look.body().size();
        // Each fits its half; between them the larger one stays the larger, if not by as much as it is.
        double rel = Math.sqrt(Mth.clamp(its.up() * itsSize / (mine.up() * mySize), 0.25, 4)), s1 = fit(mine) * Math.min(1, 1 / rel), s2 = fit(its) * Math.min(1, rel);
        double gap = 1 + APART * (1 - Ease.clamp(close)) + (close < 0 ? -10 * close : 0);
        g.enableScissor(cx - HALF - 20, 0, cx + HALF + 20, ground + 4);
        SideBody.draw(g, form.shown().genome(), form.shown().rig(), form.animator.motion(pt), CreatureRenderer.face(me, Mth.rotLerp(pt, me.yHeadRotO, me.yHeadRot), false),
                cx - gap / 2 - mine.front() * s1 * 0.95, ground, s1, -108, false);
        SideBody.draw(g, look.genome(), look.rig(), c.motion(pt), CreatureRenderer.face(c, Mth.rotLerp(pt, c.yHeadRotO, c.yHeadRot), c.isDowned()),
                cx + gap / 2 + its.front() * s2 * 0.95, ground, s2, 108, c.isDowned());
        g.disableScissor();
    }

    private static double fit(SideBody.Reach r) { return Math.min((HIGH - 18) / r.up(), (HALF - 24) / Math.max(0.1, r.back() + r.front())); }
}
