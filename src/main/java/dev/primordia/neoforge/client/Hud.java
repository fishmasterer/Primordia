package dev.primordia.neoforge.client;

import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.SocialRules;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * The Tidepool HUD while you are a creature: DNA and level top left, your pack's portraits and health under it, the
 * ability (or social stance) strip beside the hotbar, and the rapport bar under the crosshair during an Impress.
 */
final class Hud {
    private Hud() {}

    private static final int ROSTER_MAX = 6;

    static void render(GuiGraphics g, Minecraft mc) {
        Font font = mc.font;
        int w = g.guiWidth(), h = g.guiHeight();
        int y = dnaPanel(g, font);
        roster(g, font, mc, y + 3);
        if (ClientState.socialStance) stanceStrip(g, font, w, h);
        else abilityStrip(g, font, mc, w, h);
        rapport(g, font, mc, w, h);
    }

    /** Level, DNA held and progress to the next level. Returns the panel's bottom edge. */
    private static int dnaPanel(GuiGraphics g, Font font) {
        int lv = DnaRewards.level(ClientState.lifetimeDna());
        int next = DnaRewards.nextLevelDna(lv), prev = lv > 0 ? Math.max(0, DnaRewards.nextLevelDna(lv - 1)) : 0;
        String dna = String.valueOf(ClientState.dna());
        int x = 4, y = 4, pw = 96;
        Tidepool.panel(g, x, y, pw, 22);
        Tidepool.icon(g, "level", x + 5, y + 4);
        g.drawString(font, "Lv " + lv, x + 16, y + 5, Tidepool.TEXT, false);
        Tidepool.icon(g, "dna", x + pw - 14 - font.width(dna), y + 4);
        g.drawString(font, dna, x + pw - 5 - font.width(dna), y + 5, Tidepool.DNA, false);
        double frac = next > 0 ? (ClientState.lifetimeDna() - prev) / (double) Math.max(1, next - prev) : 1;
        Tidepool.bar(g, x + 5, y + 14, pw - 10, frac, Tidepool.DNA);
        return y + 22;
    }

    /** Your companions in the loaded world, nearest first: portrait, name and health. */
    private static void roster(GuiGraphics g, Font font, Minecraft mc, int y) {
        if (mc.level == null || mc.player == null) return;
        var player = mc.player;
        List<CreatureEntity> pack = mc.level.getEntitiesOfClass(CreatureEntity.class, player.getBoundingBox().inflate(96),
                        c -> c.isAlive() && c.isTame() && c.isOwnedBy(player) && c.genome().isPresent())
                .stream().sorted(Comparator.comparingDouble(c -> c.distanceToSqr(player))).limit(ROSTER_MAX).toList();
        int x = 4;
        for (CreatureEntity c : pack) {
            boolean down = c.isDowned();
            Tidepool.card(g, x, y, 96, 24);
            g.blitSprite(Tidepool.sprite("portrait"), x + 2, y + 2, 20, 20);
            CreaturePortrait.draw(g, c.genome().get(), x + 3, y + 3, x + 21, y + 21, -35, 10, false,
                    new FaceInput(0, 0, c.getId(), down, false));
            String name = font.plainSubstrByWidth(c.getName().getString(), 68);
            g.drawString(font, name, x + 25, y + 4, down ? Tidepool.HEALTH : Tidepool.TEXT, false);
            double hp = c.getHealth() / Math.max(1, c.getMaxHealth());
            Tidepool.bar(g, x + 25, y + 15, 66, hp, down ? Tidepool.FAINT : hp < 0.3 ? Tidepool.HEALTH : Tidepool.GOOD);
            y += 26;
        }
    }

    /** Ability slots to the right of the hotbar, with cooldowns draining from the top. */
    private static void abilityStrip(GuiGraphics g, Font font, Minecraft mc, int w, int h) {
        Set<String> abilities = PlayerFormClient.selfAbilities();
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        int x = w / 2 + 91 + 6, y = h - 21;
        for (int i = 0; i < PlayerFormClient.ABILITY.length; i++) {
            ActiveAbility a = ActiveAbility.slot(i).orElseThrow();
            if (!a.availableWith(abilities)) continue;
            int left = a.cooldownLeft(PlayerFormClient.lastUsed[i], now);
            Tidepool.slot(g, font, x, y, StatusScreen.ABILITY_GLYPH[i], key(PlayerFormClient.ABILITY[i]),
                    left / (double) Math.max(1, a.cooldownTicks), true);
            if (left > 0) {
                String s = String.valueOf((left + 19) / 20);
                g.drawString(font, s, x + 9 - font.width(s) / 2, y - 9, Tidepool.MUTED, true);
            }
            x += 20;
        }
        if (ClientState.style() != StageGoals.Style.NONE) {
            Tidepool.slot(g, font, x, y, "ability_style", key(PlayerFormClient.STYLE_ABILITY), 0, true);
        }
    }

    /** In social stance: the four displays with their power pips, and how to leave. */
    private static void stanceStrip(GuiGraphics g, Font font, int w, int h) {
        var form = ClientForms.self().orElse(null);
        if (form == null) return;
        var powers = SocialRules.powers(form.genome, PartDataLoader.INSTANCE);
        KeyMapping[] keys = {PlayerFormClient.ABILITY[0], PlayerFormClient.ABILITY[1], PlayerFormClient.ABILITY[2], PlayerFormClient.GLOW};
        int x = w / 2 + 91 + 6, y = h - 21;
        String title = "Social stance  [" + key(PlayerFormClient.STANCE) + "] to leave";
        g.drawString(font, title, x, y - 22, Tidepool.SOCIAL, true);
        for (Display d : Display.values()) {
            int power = powers.get(d);
            Tidepool.slot(g, font, x, y, "stance_social", key(keys[d.ordinal()]), 0, power > 0);
            for (int p = 0; p < SocialRules.MAX_POWER; p++) {
                int px = x + 1 + p * 3;
                g.fill(px, y - 4, px + 2, y - 2, p < power ? Tidepool.SOCIAL : 0xFF2E4448);
            }
            g.drawString(font, d.displayName.substring(0, 1), x + 2, y + 2, Tidepool.TEXT, true);
            x += 22;
        }
    }

    /** During an Impress: the rapport of the creature under your crosshair. */
    private static void rapport(GuiGraphics g, Font font, Minecraft mc, int w, int h) {
        if (!(mc.crosshairPickEntity instanceof CreatureEntity c) || c.rapport() < 0) return;
        int bw = 90, x = (w - bw) / 2, y = h / 2 + 12;
        Tidepool.panel(g, x, y, bw, 20);
        Tidepool.glyph(g, "rapport", x + 2, y + 2);
        String name = font.plainSubstrByWidth(c.getName().getString(), bw - 24);
        g.drawString(font, name, x + 20, y + 3, Tidepool.TEXT, false);
        Tidepool.bar(g, x + 20, y + 12, bw - 25, c.rapport() / 100.0, Tidepool.RAPPORT);
    }

    private static String key(KeyMapping k) {
        return k.getTranslatedKeyMessage().getString();
    }
}
