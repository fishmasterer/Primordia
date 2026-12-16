package dev.primordia.neoforge.client;

import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.companion.Order;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.SocialRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.HudStatePayload;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.Set;

/**
 * The Tidepool HUD while you are a creature, laid out so it never covers hearts, hunger or the hotbar:
 * <ul>
 *   <li>top left, the pack roster: a medallion portrait, name, order and health per member, a revive countdown
 *       when downed, and free slots up to your pack limit;</li>
 *   <li>left of the hotbar, the level badge (its ring fills toward the next level) and your DNA;</li>
 *   <li>right of the hotbar, the stance medallion and the ability (or display) slots with clockwise cooldowns;</li>
 *   <li>a diet glyph beside the hunger bar;</li>
 *   <li>top centre during an Impress, the rapport banner: what the creature wants, its rapport and the misses.</li>
 * </ul>
 * Pack and Impress state come from the server (HudStatePayload); the rest is known on the client.
 */
public final class Hud {
    private Hud() {}

    /** The bond line's colour. */
    static final int BOND = 0xFFE87AA8;
    static final int ROSTER_X = 4, ROSTER_Y = 6, ROW_H = 27, ROW_W = 102;

    /** Bottom of the vanilla boss bars this frame, so the rapport banner sits under them. */
    private static int bossBottom;

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
    public static final class Events {
        @SubscribeEvent
        public static void frameStart(RenderGuiEvent.Pre e) {
            bossBottom = 0;
        }

        @SubscribeEvent
        public static void bossBar(CustomizeGuiOverlayEvent.BossEventProgress e) {
            bossBottom = Math.max(bossBottom, e.getY() + e.getIncrement());
        }
    }

    static void render(GuiGraphics g, Minecraft mc) {
        if (mc.player == null || mc.player.isSpectator()) return;
        Font font = Tidepool.font();
        int w = g.guiWidth(), h = g.guiHeight();
        if (dev.primordia.neoforge.stage.Stages.isSpawnling(mc.player)) {
            // A Spawnling has no pack, abilities or goals yet: just the growth meter, DNA and diet.
            TidePoolHud.render(g, font);
            dna(g, font, mc, w, h);
            diet(g, mc, w, h);
            return;
        }
        roster(g, font, mc);
        dna(g, font, mc, w, h);
        strip(g, font, mc, w, h);
        diet(g, mc, w, h);
        rapport(g, font, mc, w);
        goals(g, font, w, h);
    }

    // ---- goal tracker --------------------------------------------------------------------------------------

    static final int GOALS_W = 150;

    /** Right edge, a third of the way down (clear of status effects): your next goals, with progress bars. */
    static void goals(GuiGraphics g, Font font, int w, int h) {
        // A light objective tracker (after WoW's and Skyrim's): no stone plate, so it reads apart from the pack
        // roster; long lines wrap to two; what doesn't fit points to the journal's Goals tab, which lists it all.
        int bottom = h - 64; // keep clear of chat, hearts and the hotbar
        int y = Math.max(28, h / 4);
        Counter hidden = new Counter();
        y = tracker(g, font, w, y, bottom, Tidepool.tr("hud.goals"), ClientState.hud.goals(), false, hidden);
        tracker(g, font, w, y + 6, bottom, Tidepool.tr("hud.today"), ClientState.hud.today(), true, hidden);
        if (hidden.n > 0) {
            String more = Tidepool.tr("hud.more", hidden.n, ClientJournal.keyName("journal"));
            g.drawString(font, more, w - GOALS_W - 2, Math.min(bottom, hidden.at) + 1, Tidepool.MUTED, true);
        }
    }

    private static final class Counter { int n, at; }

    /** One tracker section; returns its bottom edge. Goals have gold diamonds, instincts green check boxes. */
    static int tracker(GuiGraphics g, Font font, int w, int y, int bottom, String title, java.util.List<HudStatePayload.Goal> goals,
                       boolean instincts, Counter hidden) {
        if (goals.isEmpty()) return y;
        int x = w - GOALS_W - 4, textW = GOALS_W - 14;
        int accent = instincts ? Tidepool.GOOD : Tidepool.SAND;
        if (y + 12 > bottom) { hidden.n += goals.size(); hidden.at = y; return y; }
        // Header: title over a short accent rule, on a soft shade that fades to the left.
        g.fillGradient(x - 6, y - 2, x + GOALS_W, y + 11, 0x00000000, 0x66000000);
        g.drawString(font, title, x, y, accent, true);
        g.fill(x, y + 10, x + font.width(title), y + 11, accent);
        int ty = y + 15;
        for (var goal : goals) {
            String[] lines = wrap2(font, goal.text(), textW);
            int n = lines[1].isEmpty() ? 1 : 2;
            boolean bar = goal.need() > 1 || !instincts && goal.need() > 0;
            int rowH = n * 10 + (bar ? 6 : 0) + 3;
            if (ty + rowH > bottom) { hidden.n++; hidden.at = ty; continue; }
            boolean done = instincts && goal.have() >= goal.need();
            g.fillGradient(x - 6, ty - 2, x + GOALS_W, ty + rowH - 2, 0x00000000, 0x55000000);
            if (instincts) { // a check box
                g.fill(x, ty + 1, x + 7, ty + 8, 0xFF0B1719);
                g.fill(x + 1, ty + 2, x + 6, ty + 7, done ? Tidepool.GOOD : 0xFF24363A);
            } else { // a gold diamond
                g.fill(x + 3, ty + 1, x + 4, ty + 8, Tidepool.GILT);
                g.fill(x + 1, ty + 3, x + 6, ty + 6, Tidepool.GILT);
                g.fill(x + 2, ty + 2, x + 5, ty + 7, Tidepool.GILT);
            }
            for (int i = 0; i < n; i++)
                g.drawString(font, lines[i], x + 11, ty + i * 10, done ? Tidepool.GOOD : Tidepool.TEXT, true);
            if (bar) {
                double frac = Math.min(1, goal.have() / (double) goal.need());
                String num = Math.min(goal.have(), goal.need()) + "/" + goal.need();
                int by = ty + n * 10;
                Tidepool.bar(g, x + 11, by, textW - font.width(num) - 4, frac, done ? Tidepool.GOOD : instincts ? Tidepool.GOOD : Tidepool.DNA);
                g.drawString(font, num, x + GOALS_W - font.width(num) - 2, by - 2, Tidepool.MUTED, true);
            }
            ty += rowH;
        }
        return ty;
    }

    /** Up to two lines at word breaks; the second ends in "..." if the text is longer still. */
    static String[] wrap2(Font font, String s, int width) {
        if (font.width(s) <= width) return new String[]{s, ""};
        String[] words = s.split(" ");
        StringBuilder first = new StringBuilder();
        int i = 0;
        while (i < words.length && font.width(first + (first.isEmpty() ? "" : " ") + words[i]) <= width) {
            if (!first.isEmpty()) first.append(' ');
            first.append(words[i++]);
        }
        if (first.isEmpty()) return new String[]{Tidepool.fit(font, s, width), ""};
        String rest = String.join(" ", java.util.Arrays.copyOfRange(words, i, words.length));
        return new String[]{first.toString(), Tidepool.fit(font, rest, width)};
    }

    // ---- pack roster ---------------------------------------------------------------------------------------

    static void roster(GuiGraphics g, Font font, Minecraft mc) {
        HudStatePayload hud = ClientState.hud;
        int limit = Math.max(hud.packLimit(), hud.pack().size());
        if (limit == 0) return;
        int x = ROSTER_X, y = ROSTER_Y;
        Tidepool.hudPanel(g, x, y, 64, 13);
        Tidepool.gem(g, "sand", x + 3, y + 3);
        g.drawString(font, Tidepool.tr("hud.pack"), x + 13, y + 3, Tidepool.SAND, false);
        Tidepool.right(g, font, hud.pack().size() + "/" + hud.packLimit(), x + 61, y + 3, Tidepool.TEXT, false);
        y += 17;
        for (HudStatePayload.Member m : hud.pack()) {
            member(g, font, mc, m, x, y);
            y += ROW_H;
        }
        for (int i = hud.pack().size(); i < hud.packLimit(); i++) {
            Tidepool.hudPanel(g, x + 10, y + 3, ROW_W - 10, 20);
            g.fill(x + 11, y + 4, x + ROW_W - 1, y + 22, 0x70070D10);
            Tidepool.medallion(g, x, y, false);
            Tidepool.medallionRim(g, x, y, false);
            g.drawString(font, "+", x + 10, y + 8, Tidepool.MUTED, false);
            g.drawString(font, Tidepool.tr("hud.free"), x + 28, y + 9, Tidepool.MUTED, false);
            y += ROW_H;
        }
    }

    private static void member(GuiGraphics g, Font font, Minecraft mc, HudStatePayload.Member m, int x, int y) {
        boolean down = m.downed();
        Tidepool.hudPanel(g, x + 10, y + 3, ROW_W - 10, 20);
        if (!m.near()) g.fill(x + 11, y + 4, x + ROW_W - 1, y + 22, 0x60070D10);
        Tidepool.medallion(g, x, y, down);
        var entity = mc.level == null ? null : mc.level.getEntity(m.entityId());
        if (entity instanceof CreatureEntity c && c.genome().isPresent() && !down) {
            CreaturePortrait.draw(g, c.genome().get(), x + 4, y + 4, x + 20, y + 20, CreaturePortrait.FRONT, 10, false,
                    new FaceInput(0, 0, c.getId(), false, false));
        } else if (!down) {
            Tidepool.glyph(g, "pack", x + 4, y + 4);
        }
        Tidepool.medallionRim(g, x, y, down);
        int nameW = ROW_W - 28 - 12;
        if (down) {
            Tidepool.icon(g, "downed", x + 8, y + 8);
            String secs = Tidepool.tr("seconds", m.downedSeconds());
            // The gem pulses while the timer runs.
            float pulse = 0.6f + 0.4f * (float) Math.abs(Math.sin(System.currentTimeMillis() / 250.0));
            g.setColor(1, 1, 1, pulse);
            Tidepool.gem(g, "coral", x + ROW_W - 5 - font.width(secs) - 9, y + 7);
            g.setColor(1, 1, 1, 1);
            Tidepool.right(g, font, secs, x + ROW_W - 4, y + 6, Tidepool.BAD_LIGHT, true);
            g.drawString(font, Tidepool.fit(font, m.name(), nameW - font.width(secs) - 10), x + 28, y + 6, Tidepool.BAD_LIGHT, true);
            // The server config isn't readable on every client; 30 s is its default, longer timers just start full.
            int total = Math.max(30, m.downedSeconds());
            Tidepool.gauge(g, x + 26, y + 14, ROW_W - 28, m.downedSeconds() / (double) Math.max(1, total), Tidepool.BAD, 6);
            return;
        }
        int nameColour = m.near() ? Tidepool.TEXT : Tidepool.MUTED;
        g.drawString(font, Tidepool.fit(font, m.name(), nameW - (m.want() >= 0 ? 11 : 0)), x + 28, y + 6, nameColour, true);
        Order o = Order.values()[Math.max(0, Math.min(Order.values().length - 1, m.order()))];
        Tidepool.icon(g, "order_" + o.name().toLowerCase(java.util.Locale.ROOT), x + ROW_W - 12, y + 6);
        if (m.want() >= 0) {
            // A care request: a pulsing heart beside the order icon.
            float pulse = 0.55f + 0.45f * (float) Math.abs(Math.sin(System.currentTimeMillis() / 300.0));
            g.setColor(1, 1, 1, pulse);
            Tidepool.icon(g, "heart_social", x + ROW_W - 23, y + 6);
            g.setColor(1, 1, 1, 1);
        }
        double hp = m.health() / Math.max(1f, m.maxHealth());
        Tidepool.gauge(g, x + 26, y + 14, ROW_W - 28, hp, hp < 0.3 ? Tidepool.BAD : Tidepool.HEALTH, 5);
        // The bond: a thin pink line under the health gauge.
        int bw = ROW_W - 36, bx = x + 30;
        g.fill(bx, y + 20, bx + bw, y + 21, 0x60070D10);
        int fill = (int) Math.round(bw * Math.max(0, Math.min(100, m.bond())) / 100.0);
        if (fill > 0) g.fill(bx, y + 20, bx + fill, y + 21, BOND);
    }

    // ---- DNA and level -------------------------------------------------------------------------------------

    static void dna(GuiGraphics g, Font font, Minecraft mc, int w, int h) {
        int hx = w / 2 - 91;
        int x = hx - 8 - 86, y = h - 24;
        boolean offhandLeft = !mc.player.getOffhandItem().isEmpty() && mc.player.getMainArm() == HumanoidArm.RIGHT;
        if (offhandLeft) x -= 29;
        int lv = DnaRewards.level(ClientState.lifetimeDna());
        int next = DnaRewards.nextLevelDna(lv), prev = lv > 1 ? DnaRewards.LEVEL_DNA[lv - 1] : 0;
        double frac = next > 0 ? (ClientState.lifetimeDna() - prev) / (double) Math.max(1, next - prev) : 1;
        Tidepool.hudPanel(g, x + 14, y + 3, 72, 21);
        Tidepool.levelBadge(g, font, x, y, lv, frac);
        Tidepool.icon(g, "dna", x + 27, y + 6);
        Tidepool.glowText(g, font, Tidepool.number(ClientState.dna()), x + 38, y + 7, Tidepool.DNA_LIGHT, Tidepool.DNA_GLOW);
        Tidepool.gauge(g, x + 26, y + 16, 58, frac, Tidepool.DNA, 4);
    }

    // ---- stance and ability strip --------------------------------------------------------------------------

    static void strip(GuiGraphics g, Font font, Minecraft mc, int w, int h) {
        int x = w / 2 + 91 + 6, y = h - 23;
        boolean offhandRight = !mc.player.getOffhandItem().isEmpty() && mc.player.getMainArm() == HumanoidArm.LEFT;
        if (offhandRight || mc.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR) x += 23;
        boolean social = ClientState.socialStance;
        int tint = social ? Tidepool.SOCIAL : Tidepool.COMBAT;
        Tidepool.medallion(g, x, y - 1, false);
        Tidepool.glyph(g, social ? "stance_social" : "stance_combat", x + 4, y + 3);
        Tidepool.medallionRim(g, x, y - 1, false);
        drawKey(g, font, key(PlayerFormClient.STANCE), x + 23, y + 14, Tidepool.TEXT);
        x += 27;
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        if (social) {
            var form = ClientForms.self().orElse(null);
            if (form == null) return;
            var powers = SocialRules.powers(form.genome, PartDataLoader.INSTANCE);
            KeyMapping[] keys = PlayerFormClient.ABILITY;
            for (Display d : Display.values()) {
                int power = powers.get(d);
                long left = Math.max(0, SocialRules.DISPLAY_COOLDOWN_TICKS - (now - PlayerFormClient.lastDisplay[d.ordinal()]));
                Tidepool.slot(g, font, x, y, "display_" + d.name().toLowerCase(java.util.Locale.ROOT), key(keys[d.ordinal()]),
                        left / (double) SocialRules.DISPLAY_COOLDOWN_TICKS, power > 0, tint);
                if (power > 0) {
                    for (int p = 0; p < SocialRules.MAX_POWER; p++) {
                        int px = x + 2 + p * 6;
                        g.fill(px, y - 4, px + 4, y - 1, Tidepool.INK);
                        g.fill(px + 1, y - 3, px + 3, y - 2, p < power ? Tidepool.SOCIAL : Tidepool.TRACK);
                    }
                }
                x += 22;
            }
            return;
        }
        Set<String> abilities = PlayerFormClient.selfAbilities();
        for (int i = 0; i < PlayerFormClient.ABILITY.length; i++) {
            ActiveAbility a = ActiveAbility.slot(i).orElse(null);
            if (a == null) continue;
            // The Spit slot only shows once you have something to spit with, so the bar stays at three for most.
            if (i == ActiveAbility.SPIT.key && !a.availableWith(abilities)) continue;
            boolean usable = a.availableWith(abilities);
            int left = usable ? a.cooldownLeft(PlayerFormClient.lastUsed[i], now) : 0;
            Tidepool.slot(g, font, x, y, StatusScreen.ABILITY_GLYPH[i], key(PlayerFormClient.ABILITY[i]),
                    left / (double) Math.max(1, a.cooldownTicks), usable, tint);
            if (left > 0) {
                String s = String.valueOf((left + 19) / 20);
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);
                g.drawString(font, s, x + 11 - font.width(s) / 2, y + 7, Tidepool.GILT, true);
                g.pose().popPose();
            }
            x += 22;
        }
        if (ClientState.style() != StageGoals.Style.NONE) {
            Tidepool.slot(g, font, x, y, "ability_style", key(PlayerFormClient.STYLE_ABILITY), 0, true, Tidepool.SAND);
        }
    }

    private static void drawKey(GuiGraphics g, Font font, String k, int right, int y, int colour) {
        if (k.length() > 2) k = k.substring(0, 1);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.drawString(font, k, right - font.width(k), y, colour, true);
        g.pose().popPose();
    }

    // ---- diet beside the hunger bar ------------------------------------------------------------------------

    static void diet(GuiGraphics g, Minecraft mc, int w, int h) {
        if (mc.gameMode == null || !mc.gameMode.canHurtPlayer()) return;
        var form = ClientForms.self().orElse(null);
        if (form == null) return;
        String icon = switch (Diet.of(form.genome, PartDataLoader.INSTANCE)) {
            case HERBIVORE -> "diet_plant";
            case CARNIVORE -> "diet_meat";
            case OMNIVORE -> "diet_omni";
            case NONE -> null;
        };
        if (icon != null) Tidepool.icon(g, icon, w / 2 + 91 + 2, h - 39);
    }

    // ---- Impress rapport banner ----------------------------------------------------------------------------

    static void rapport(GuiGraphics g, Font font, Minecraft mc, int w) {
        HudStatePayload hud = ClientState.hud;
        if (hud.impressId() < 0 || mc.level == null) return;
        if (!(mc.level.getEntity(hud.impressId()) instanceof CreatureEntity c)) return;
        int bw = 200, x = w / 2 - bw / 2, y = Math.max(3, bossBottom + 2);
        Tidepool.banner(g, x, y, bw, 30);
        String title = Tidepool.fit(font, c.getName().getString(), bw - 90);
        Tidepool.glowText(g, font, title, w / 2 - font.width(title) / 2 + 6, y + 5, Tidepool.GILT, Tidepool.GILT_SHADOW);
        int rapport = Math.max(0, c.rapport() >= 0 ? c.rapport() : hud.rapport());
        Tidepool.gauge(g, x + 40, y + 17, bw - 88, rapport / (double) SocialRules.RAPPORT_GOAL, Tidepool.RAPPORT, 10);
        for (int m = 0; m < SocialRules.MAX_MISSES; m++) {
            Tidepool.icon(g, m < hud.misses() ? "miss" : "miss_empty", x + bw - 46 + m * 9, y + 16);
        }
        // What it wants, in a medallion on the left.
        Tidepool.medallion(g, x + 14, y + 2, false);
        var wish = c.wishIcon();
        if (!wish.isEmpty()) g.renderItem(wish, x + 18, y + 6);
        Tidepool.medallionRim(g, x + 14, y + 2, false);
    }

    private static String key(KeyMapping k) {
        return k.getTranslatedKeyMessage().getString();
    }
}
