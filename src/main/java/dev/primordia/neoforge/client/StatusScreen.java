package dev.primordia.neoforge.client;

import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The status screen (B), drawn as a Tidepool species card: a name banner, your creature idling on a floor disc,
 * stat bars in their fixed colours, ability slots and passive chips, the level badge, and DNA and the stage goal in
 * the footer. Read-only; you evolve at your Nest.
 */
public class StatusScreen extends Screen {
    static final String[] ABILITY_GLYPH = {"ability_lunge", "ability_roar", "ability_dash"};
    private static final String[] STAT_ICON = {"health", "speed", "attack", "armour", "senses", "jump"};
    private static final String[] STAT_NAME = {"Health", "Speed", "Attack", "Armour", "Senses", "Jump"};
    private static final int[] STAT_COLOUR = {Tidepool.HEALTH, Tidepool.SPEED, Tidepool.ATTACK, Tidepool.ARMOUR, Tidepool.SENSES, Tidepool.JUMP};

    public StatusScreen() {
        super(Component.literal("Status"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        var form = ClientForms.self().orElse(null);
        if (form == null) { onClose(); return; }
        CreatureProfile p = StatCalculator.profile(form.genome, PartDataLoader.INSTANCE);
        Diet diet = Diet.of(form.genome, PartDataLoader.INSTANCE);
        Tidepool.Rect f = Tidepool.frame(width, height, 320, 226);
        int x = f.x(), y = f.y(), w = f.w(), h = f.h();
        List<String> tip = null;
        Tidepool.panel(g, f);

        // Name banner across the top edge, lineage under it.
        int bw = Math.min(w - 60, Math.max(140, font.width(form.genome.name()) + 70));
        Tidepool.banner(g, f.cx() - bw / 2, y - 5, bw, 22);
        String name = Tidepool.fit(font, form.genome.name(), bw - 50);
        Tidepool.glowText(g, font, name, f.cx() - font.width(name) / 2, y + 2, Tidepool.GILT, Tidepool.GILT_SHADOW);
        String sub = "Generation " + form.genome.generation() + "  ·  " + cap(diet.id());
        int subW = font.width(sub) + 11;
        String dietIcon = dietIcon(diet);
        int sx0 = f.cx() - subW / 2;
        if (dietIcon != null) Tidepool.icon(g, dietIcon, sx0, y + 20);
        g.drawString(font, sub, sx0 + 11, y + 21, Tidepool.MUTED, false);

        // Portrait on the left, with the level badge under it.
        int px0 = x + 10, py0 = y + 33, pw = 112, ph = 104;
        Tidepool.card(g, px0, py0, pw, ph);
        double lookYaw = Math.max(-0.6, Math.min(0.6, (mouseX - (px0 + pw / 2.0)) / 150.0));
        double lookPitch = Math.max(-0.3, Math.min(0.3, (mouseY - (py0 + ph / 2.0)) / 200.0));
        CreaturePortrait.draw(g, form.genome, px0 + 4, py0 + 4, px0 + pw - 4, py0 + ph - 4, -35, 12, true,
                new FaceInput(lookYaw, lookPitch, form.genome.name().hashCode(), false, false));

        int lv = DnaRewards.level(ClientState.lifetimeDna());
        int next = DnaRewards.nextLevelDna(lv), prev = lv > 1 ? DnaRewards.LEVEL_DNA[lv - 1] : 0;
        double frac = next > 0 ? (ClientState.lifetimeDna() - prev) / (double) Math.max(1, next - prev) : 1;
        int ly = py0 + ph + 4;
        Tidepool.levelBadge(g, font, px0, ly, lv, frac);
        g.drawString(font, "Level " + lv, px0 + 28, ly + 2, Tidepool.SAND, false);
        Tidepool.right(g, font, next > 0 ? "of " + DnaRewards.MAX_LEVEL : "max", px0 + pw, ly + 2, Tidepool.MUTED, false);
        Tidepool.gauge(g, px0 + 26, ly + 13, pw - 26, frac, Tidepool.DNA, 4);
        if (mouseX >= px0 && mouseX < px0 + pw && mouseY >= ly && mouseY < ly + 24) {
            tip = next > 0
                    ? List.of("Level " + lv, Tidepool.number(ClientState.lifetimeDna()) + " / " + Tidepool.number(next) + " DNA earned",
                    "Level " + (lv + 1) + " gives a bigger pack and more parts.")
                    : List.of("Level " + lv, "Highest level reached.");
        }

        // Stats on the right.
        int rx = x + 132, rw = x + w - 10 - rx, ry = y + 34;
        Tidepool.heading(g, font, "Body", rx, ry);
        Tidepool.divider(g, rx + font.width("Body") + 6, ry + 3, rw - font.width("Body") - 6);
        ry += 13;
        var s = p.stats();
        double speedPct = (s.speed() / 0.22 - 1) * 100;
        double[] fracs = {s.health() / 60, (Math.max(-40, Math.min(60, speedPct)) + 40) / 100, s.attack() / 20, s.defence() / 20,
                s.perception() / 32, s.jump() / 1.5};
        String[] shown = {
                String.format(Locale.ROOT, "%.0f", Math.max(8, Math.min(60, s.health()))),
                String.format(Locale.ROOT, "%+.0f%%", Math.max(-40, Math.min(60, speedPct))),
                String.format(Locale.ROOT, "%.1f", Math.max(1, s.attack())),
                String.format(Locale.ROOT, "%.0f", s.defence()),
                String.format(Locale.ROOT, "%.0f", s.perception()),
                String.format(Locale.ROOT, "%.2f", s.jump())};
        int barX = rx + 52, barW = rw - 52 - 32;
        for (int i = 0; i < 6; i++) {
            Tidepool.icon(g, STAT_ICON[i], rx, ry);
            g.drawString(font, STAT_NAME[i], rx + 12, ry + 1, Tidepool.TEXT, false);
            Tidepool.bar(g, barX, ry + 2, barW, fracs[i], STAT_COLOUR[i]);
            Tidepool.right(g, font, shown[i], rx + rw, ry + 1, Tidepool.TEXT, false);
            ry += 12;
        }
        Tidepool.icon(g, "complexity", rx, ry);
        g.drawString(font, "Complex", rx + 12, ry + 1, Tidepool.TEXT, false);
        Tidepool.bar(g, barX, ry + 2, barW, p.complexity() / 100.0, Tidepool.SAND);
        Tidepool.right(g, font, p.complexity() + "%", rx + rw, ry + 1, Tidepool.TEXT, false);
        if (mouseX >= rx && mouseX < rx + rw && mouseY >= ry && mouseY < ry + 10) {
            tip = List.of("Complexity " + p.complexity() + "/100", "How much body you've built. Each part adds to it.");
        }
        ry += 16;

        // Abilities: slots for actives, chips for passives.
        Tidepool.heading(g, font, "Abilities", rx, ry);
        Tidepool.divider(g, rx + font.width("Abilities") + 6, ry + 3, rw - font.width("Abilities") - 6);
        ry += 13;
        int ax = rx;
        boolean any = false;
        for (int i = 0; i < 3; i++) {
            ActiveAbility a = ActiveAbility.slot(i).orElseThrow();
            if (!a.availableWith(p.abilities())) continue;
            any = true;
            Tidepool.slot(g, font, ax, ry, ABILITY_GLYPH[i], PlayerFormClient.ABILITY[i].getTranslatedKeyMessage().getString(), 0, true);
            if (mouseX >= ax && mouseX < ax + 22 && mouseY >= ry && mouseY < ry + 22) {
                tip = List.of(a.displayName, "Cooldown " + (a.cooldownTicks + 19) / 20 + " s",
                        "Key: " + PlayerFormClient.ABILITY[i].getTranslatedKeyMessage().getString());
            }
            ax += 25;
        }
        var style = ClientState.style();
        if (style != StageGoals.Style.NONE) {
            any = true;
            Tidepool.slot(g, font, ax, ry, "ability_style", PlayerFormClient.STYLE_ABILITY.getTranslatedKeyMessage().getString(), 0, true);
            if (mouseX >= ax && mouseX < ax + 22 && mouseY >= ry && mouseY < ry + 22) {
                tip = List.of(style.ability, style.effect, "Play style: " + style.displayName);
            }
            ax += 25;
        }
        int cx = ax, cy = ry + 5;
        for (String passive : p.abilities()) {
            String[] chip = passive.endsWith("glide") ? new String[]{"Glide", "Fall slowly. Hold sneak to drop."}
                    : passive.endsWith("swim") ? new String[]{"Swim", "Fast in water, never drown."}
                    : passive.endsWith("dig") ? new String[]{"Dig", "Claws dig dirt and sand fast."}
                    : null;
            if (chip == null) continue;
            any = true;
            int cw = font.width(chip[0]) + 8;
            if (cx + cw > rx + rw) { cx = rx; cy += 14; }
            Tidepool.chip(g, font, cx, cy, chip[0], Tidepool.TEXT);
            if (mouseX >= cx && mouseX < cx + cw && mouseY >= cy && mouseY < cy + 12) tip = List.of(chip[0], chip[1]);
            cx += cw + 4;
        }
        if (!any) g.drawString(font, "None yet. Add parts at your Nest.", rx, ry + 6, Tidepool.FAINT, false);

        // Footer: DNA, parts, play style and the stage goal.
        int fy = y + h - 31;
        Tidepool.divider(g, x + 10, fy, w - 20);
        fy += 7;
        Tidepool.icon(g, "dna", x + 10, fy - 1);
        String dna = Tidepool.number(ClientState.dna());
        Tidepool.glowText(g, font, dna, x + 22, fy, Tidepool.DNA_LIGHT, Tidepool.DNA_GLOW);
        int after = x + 22 + font.width(dna) + 6;
        g.drawString(font, "DNA", after, fy, Tidepool.MUTED, false);
        after += font.width("DNA") + 10;
        Tidepool.icon(g, "parts", after, fy - 1);
        String parts = ClientState.unlocked().size() + " parts";
        g.drawString(font, parts, after + 12, fy, Tidepool.TEXT, false);
        String styleText = style != StageGoals.Style.NONE ? style.displayName
                : StageGoals.style(ClientState.socialActs(), ClientState.predatorActs()).displayName + "?";
        int sw = Tidepool.chip(g, font, x + w - 10 - font.width(styleText) - 8, fy - 2, styleText, style != StageGoals.Style.NONE ? Tidepool.SAND : Tidepool.MUTED);
        if (mouseX >= x + w - 10 - sw && mouseX < x + w - 10 && mouseY >= fy - 2 && mouseY < fy + 10) {
            tip = style != StageGoals.Style.NONE
                    ? List.of("Play style: " + style.displayName, style.ability + ": " + style.effect)
                    : List.of("Play style so far", "Friendly acts " + ClientState.socialActs() + ", hunts " + ClientState.predatorActs(),
                    "Fixed at level " + DnaRewards.MAX_LEVEL + ".");
        }
        fy += 12;
        String goal;
        int goalColour;
        if (StageGoals.complete(lv, ClientState.apexDealt())) {
            goal = "Ready to found a tribe";
            goalColour = Tidepool.GOOD;
        } else {
            goal = "Stage goal: level " + DnaRewards.MAX_LEVEL + (lv >= DnaRewards.MAX_LEVEL ? " ✔" : "")
                    + " and the badlands apex" + (ClientState.apexDealt() ? " ✔" : "");
            goalColour = Tidepool.MUTED;
        }
        g.drawString(font, Tidepool.fit(font, goal, w - 20), x + 10, fy, goalColour, false);

        if (tip != null) Tidepool.tooltip(g, font, new ArrayList<>(tip), mouseX, mouseY, width, height);
    }

    static String dietIcon(Diet diet) {
        return switch (diet) {
            case HERBIVORE -> "diet_plant";
            case CARNIVORE -> "diet_meat";
            case OMNIVORE -> "diet_omni";
            case NONE -> null;
        };
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase(Locale.ROOT);
    }
}
