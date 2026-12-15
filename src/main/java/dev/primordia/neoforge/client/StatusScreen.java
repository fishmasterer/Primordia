package dev.primordia.neoforge.client;

import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;
import java.util.Locale;

/**
 * The status screen (B), drawn as a Tidepool species card: your creature idling on the left, stat bars on the right,
 * abilities and progress underneath. Read-only; you evolve at your Nest.
 */
public class StatusScreen extends Screen {
    static final String[] ABILITY_GLYPH = {"ability_lunge", "ability_roar", "ability_dash"};
    private static final String[] STAT_ICON = {"health", "speed", "attack", "armour", "senses", "jump"};
    private static final String[] STAT_NAME = {"Health", "Speed", "Attack", "Armour", "Senses", "Jump"};
    private static final double[] STAT_MAX = {60, 0.5, 20, 15, 24, 1.2};

    public StatusScreen() {
        super(Component.literal("Status"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        var form = ClientForms.self().orElse(null);
        if (form == null) { onClose(); return; }
        CreatureProfile p = StatCalculator.profile(form.genome, PartDataLoader.INSTANCE);
        Diet diet = Diet.of(form.genome, PartDataLoader.INSTANCE);
        int w = Math.min(width - 8, 300), h = Math.min(height - 8, 214);
        int x = (width - w) / 2, y = (height - h) / 2;
        Tidepool.panel(g, x, y, w, h);

        // Header: name and lineage.
        g.drawString(font, form.genome.name(), x + 8, y + 7, Tidepool.SAND, false);
        String sub = "Gen " + form.genome.generation() + "  ·  " + cap(diet.id());
        g.drawString(font, sub, x + w - 8 - font.width(sub), y + 7, Tidepool.MUTED, false);
        g.fill(x + 6, y + 18, x + w - 6, y + 19, 0xFF2E4448);

        // Portrait.
        int px0 = x + 6, py0 = y + 22, px1 = x + 112, py1 = y + 126;
        Tidepool.card(g, px0, py0, px1 - px0, py1 - py0);
        double lookYaw = Math.max(-0.6, Math.min(0.6, (mouseX - (px0 + px1) / 2.0) / 150.0));
        double lookPitch = Math.max(-0.3, Math.min(0.3, (mouseY - (py0 + py1) / 2.0) / 200.0));
        CreaturePortrait.draw(g, form.genome, px0 + 2, py0 + 2, px1 - 2, py1 - 2, -35, 12, true,
                new FaceInput(lookYaw, lookPitch, form.genome.name().hashCode(), false, false));

        // Stats.
        var s = p.stats();
        double[] value = {s.health(), s.speed(), s.attack(), s.defence(), s.perception(), s.jump()};
        String[] shown = {
                String.format(Locale.ROOT, "%.0f", Math.max(8, Math.min(60, s.health()))),
                String.format(Locale.ROOT, "%+.0f%%", Math.max(-40, Math.min(60, (s.speed() / 0.22 - 1) * 100))),
                String.format(Locale.ROOT, "%.1f", Math.max(1, s.attack())),
                String.format(Locale.ROOT, "%.0f", s.defence()),
                String.format(Locale.ROOT, "%.0f", s.perception()),
                String.format(Locale.ROOT, "%.2f", s.jump())};
        int sx = x + 118, sw = x + w - 8 - sx, ry = y + 24;
        int barX = sx + 50, barW = sw - 50 - 28;
        for (int i = 0; i < 6; i++) {
            Tidepool.icon(g, STAT_ICON[i], sx, ry);
            g.drawString(font, STAT_NAME[i], sx + 12, ry + 1, Tidepool.TEXT, false);
            Tidepool.bar(g, barX, ry + 2, barW, value[i] / STAT_MAX[i], i == 0 ? Tidepool.HEALTH : Tidepool.SAND);
            g.drawString(font, shown[i], sx + sw - font.width(shown[i]), ry + 1, Tidepool.TEXT, false);
            ry += 12;
        }
        Tidepool.icon(g, "complexity", sx, ry);
        g.drawString(font, "Complexity", sx + 12, ry + 1, Tidepool.TEXT, false);
        Tidepool.bar(g, barX + 10, ry + 2, barW - 10, p.complexity() / 100.0, Tidepool.MUTED);
        String cx = p.complexity() + "/100";
        g.drawString(font, cx, sx + sw - font.width(cx), ry + 1, Tidepool.TEXT, false);
        ry += 14;

        // DNA, level and parts.
        int lv = DnaRewards.level(ClientState.lifetimeDna());
        int next = DnaRewards.nextLevelDna(lv), prev = lv > 0 ? DnaRewards.nextLevelDna(lv - 1) : 0;
        Tidepool.icon(g, "level", sx, ry);
        g.drawString(font, "Level " + lv, sx + 12, ry + 1, Tidepool.DNA, false);
        if (next > 0) {
            double frac = (ClientState.lifetimeDna() - Math.max(0, prev)) / (double) Math.max(1, next - Math.max(0, prev));
            Tidepool.bar(g, barX, ry + 2, barW, frac, Tidepool.DNA);
            String t = ClientState.lifetimeDna() + "/" + next;
            g.drawString(font, t, sx + sw - font.width(t), ry + 1, Tidepool.MUTED, false);
        } else {
            g.drawString(font, "max", sx + sw - font.width("max"), ry + 1, Tidepool.MUTED, false);
        }
        ry += 13;
        Tidepool.icon(g, "dna", sx, ry);
        g.drawString(font, ClientState.dna() + " DNA", sx + 12, ry + 1, Tidepool.DNA, false);
        String parts = ClientState.unlocked().size() + " parts";
        Tidepool.icon(g, "parts", sx + sw - font.width(parts) - 12, ry);
        g.drawString(font, parts, sx + sw - font.width(parts), ry + 1, Tidepool.TEXT, false);

        // Abilities: slots for actives, chips for passives.
        int ay = y + 131;
        g.drawString(font, "Abilities", x + 8, ay, Tidepool.SAND, false);
        int ax = x + 8 + font.width("Abilities") + 8;
        boolean any = false;
        for (int i = 0; i < 3; i++) {
            ActiveAbility a = ActiveAbility.slot(i).orElseThrow();
            if (!a.availableWith(p.abilities())) continue;
            any = true;
            Tidepool.slot(g, font, ax, ay - 5, ABILITY_GLYPH[i], PlayerFormClient.ABILITY[i].getTranslatedKeyMessage().getString(), 0, true);
            g.drawString(font, a.displayName, ax + 21, ay, Tidepool.TEXT, false);
            ax += 21 + font.width(a.displayName) + 8;
        }
        int cy = ay + 16, cxp = x + 8;
        for (String passive : p.abilities()) {
            String text = passive.endsWith("glide") ? "Glide: fall slowly, sneak to drop"
                    : passive.endsWith("swim") ? "Swim: fast in water, never drown"
                    : passive.endsWith("dig") ? "Dig: claws dig dirt and sand fast"
                    : null;
            if (text == null) continue;
            any = true;
            int cw = font.width(text) + 8;
            if (cxp + cw > x + w - 8) { cxp = x + 8; cy += 14; }
            cxp += Tidepool.chip(g, font, cxp, cy, text, Tidepool.TEXT) + 4;
        }
        if (!any) g.drawString(font, "None yet. Add parts at your Nest.", ax, ay, Tidepool.FAINT, false);
        if (cxp > x + 8) cy += 14;
        else cy = ay + 16;

        // Play style and the stage goal, wrapped to the card.
        int ty = cy + 2;
        var style = ClientState.style();
        String styleText;
        int styleColour;
        if (style != StageGoals.Style.NONE) {
            styleText = "Play style: " + style.displayName + ". Ability: " + style.ability + " (" + style.effect + ")";
            styleColour = Tidepool.SAND;
        } else {
            var leaning = StageGoals.style(ClientState.socialActs(), ClientState.predatorActs());
            styleText = "Play style so far: " + leaning.displayName + " (friendly acts " + ClientState.socialActs()
                    + ", hunts " + ClientState.predatorActs() + "). Fixed at level " + DnaRewards.MAX_LEVEL + ".";
            styleColour = Tidepool.MUTED;
        }
        ty = wrapped(g, styleText, x + 8, ty, w - 16, styleColour);
        if (StageGoals.complete(lv, ClientState.apexDealt())) {
            g.drawString(font, "Ready to found a tribe", x + 8, ty + 2, Tidepool.GOOD, false);
        } else {
            wrapped(g, "Stage goal: level " + DnaRewards.MAX_LEVEL + (lv >= DnaRewards.MAX_LEVEL ? " (done)" : "")
                    + " and the badlands apex" + (ClientState.apexDealt() ? " (done)" : ""), x + 8, ty + 2, w - 16, Tidepool.MUTED);
        }
    }

    private int wrapped(GuiGraphics g, String text, int x, int y, int w, int colour) {
        List<FormattedCharSequence> lines = font.split(Component.literal(text), w);
        for (var line : lines) {
            g.drawString(font, line, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase(Locale.ROOT);
    }
}
