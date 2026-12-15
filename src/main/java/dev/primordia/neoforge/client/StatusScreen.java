package dev.primordia.neoforge.client;

import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.progress.Diet;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/** The status screen (B): your species, stats, diet, abilities and progress. Read-only; you evolve at your Nest. */
public class StatusScreen extends Screen {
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
        int w = 220, x = (width - w) / 2, y = height / 2 - 95;
        g.fill(x - 8, y - 8, x + w + 8, y + 196, 0xC0101418);
        g.drawCenteredString(font, form.genome.name(), width / 2, y, 0xFFFFFF);
        y += 12;
        g.drawCenteredString(font, "Generation " + form.genome.generation() + "  ·  " + diet.id(), width / 2, y, 0xAAAAAA);
        y += 18;
        var s = p.stats();
        String[][] rows = {
                {"Health", String.format(Locale.ROOT, "%.0f", Math.max(8, Math.min(60, s.health())))},
                {"Speed", String.format(Locale.ROOT, "%+.0f%%", Math.max(-40, Math.min(60, (s.speed() / 0.22 - 1) * 100)))},
                {"Attack", String.format(Locale.ROOT, "%.1f", Math.max(1, s.attack()))},
                {"Armour", String.format(Locale.ROOT, "%.0f", s.defence())},
                {"Senses", String.format(Locale.ROOT, "%.0f", s.perception())},
                {"Jump", String.format(Locale.ROOT, "%.2f", s.jump())},
                {"Complexity", p.complexity() + "/100"}};
        for (String[] r : rows) {
            g.drawString(font, r[0], x, y, 0xCCCCCC, false);
            g.drawString(font, r[1], x + w - font.width(r[1]), y, 0xFFFFFF, false);
            y += 11;
        }
        y += 6;
        int lv = dev.primordia.core.progress.DnaRewards.level(ClientState.lifetimeDna());
        int next = dev.primordia.core.progress.DnaRewards.nextLevelDna(lv);
        g.drawString(font, "DNA " + ClientState.dna() + "   Level " + lv + (next > 0 ? " (" + ClientState.lifetimeDna() + "/" + next + ")" : "") + "   Parts " + ClientState.unlocked().size(), x, y, 0x7FE8FF, false);
        y += 14;
        var style = ClientState.style();
        int lvNow = dev.primordia.core.progress.DnaRewards.level(ClientState.lifetimeDna());
        if (style != dev.primordia.core.progress.StageGoals.Style.NONE) {
            g.drawString(font, "Play style: " + style.displayName + ". Ability: " + style.ability + " (" + style.effect + ")", x, y, 0xFFD27F, false);
        } else {
            var leaning = dev.primordia.core.progress.StageGoals.style(ClientState.socialActs(), ClientState.predatorActs());
            g.drawString(font, "Play style so far: " + leaning.displayName + " (friendly acts " + ClientState.socialActs()
                    + ", hunts " + ClientState.predatorActs() + "). Fixed at level " + dev.primordia.core.progress.DnaRewards.MAX_LEVEL + ".", x, y, 0xC0C0C0, false);
        }
        y += 14;
        if (dev.primordia.core.progress.StageGoals.complete(lvNow, ClientState.apexDealt())) {
            g.drawString(font, "Ready to found a tribe", x, y, 0x7FFF7F, false);
        } else {
            g.drawString(font, "Stage goal: level " + dev.primordia.core.progress.DnaRewards.MAX_LEVEL + (lvNow >= dev.primordia.core.progress.DnaRewards.MAX_LEVEL ? " (done)" : "")
                    + " and the badlands apex" + (ClientState.apexDealt() ? " (done)" : ""), x, y, 0xC0C0C0, false);
        }
        y += 14;
        g.drawString(font, "Abilities", x, y, 0xFFE080, false);
        y += 11;
        boolean any = false;
        for (int i = 0; i < 3; i++) {
            ActiveAbility a = ActiveAbility.slot(i).orElseThrow();
            if (!a.availableWith(p.abilities())) continue;
            any = true;
            g.drawString(font, "[" + PlayerFormClient.ABILITY[i].getTranslatedKeyMessage().getString() + "] " + a.displayName, x + 6, y, 0xFFFFFF, false);
            y += 10;
        }
        for (String passive : p.abilities()) {
            String text = passive.endsWith("glide") ? "Glide: fall slowly (hold sneak to drop)"
                    : passive.endsWith("swim") ? "Swim: fast in water, never drown"
                    : passive.endsWith("dig") ? "Dig: claws dig dirt and sand fast"
                    : null;
            if (text != null) {
                g.drawString(font, text, x + 6, y, 0xBBBBBB, false);
                y += 10;
                any = true;
            }
        }
        if (!any) g.drawString(font, "None yet. Add parts at your Nest.", x + 6, y, 0x888888, false);
    }
}
