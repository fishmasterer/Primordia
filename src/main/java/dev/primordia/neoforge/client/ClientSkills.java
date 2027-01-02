package dev.primordia.neoforge.client;

import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.skill.TalentRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.Toasts;
import dev.primordia.neoforge.skill.MinecraftActs;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.util.ArrayList;
import java.util.List;

/** What this player has learnt, as the server last told, and a quiet line on the HUD for each point gained. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ClientSkills {
    private ClientSkills() {}

    private static Sheet sheet = Sheet.NONE;

    public static Sheet sheet() { return sheet; }

    /** How long a line stays, in milliseconds, and how many there are at once. */
    private static final long SHOWN = 4_000;
    private static final int MOST = 3;

    private record Gain(Skill skill, long at) {}

    /** The newest last. */
    private static final List<Gain> GAINS = new ArrayList<>();
    /** The first sheet after joining tells what is known, not what was just learnt. */
    private static boolean told;

    static void set(Sheet now) {
        if (told) for (Skill s : Skill.values()) if (now.level(s) > sheet.level(s)) {
            GAINS.removeIf(g -> g.skill == s);
            GAINS.add(new Gain(s, Util.getMillis()));
        }
        told = true;
        sheet = now;
        MinecraftActs.onClient(SkillRules.mining(now.value(Skill.BUILDING)) + TalentRules.gives(now.talents(), Boon.DIG));
    }

    static void clear() {
        sheet = Sheet.NONE;
        told = false;
        MinecraftActs.onClient(0);
        GAINS.clear();
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent e) {
        e.registerAbove(VanillaGuiLayers.HOTBAR, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "skills"), ClientSkills::hud);
    }

    private static void hud(GuiGraphics g, DeltaTracker dt) {
        long now = Util.getMillis();
        GAINS.removeIf(x -> now - x.at > SHOWN);
        if (GAINS.isEmpty() || Minecraft.getInstance().options.hideGui) return;
        Font font = Tidepool.font();
        int y = g.guiHeight() * 2 / 3 - 4, most = Math.min(MOST, GAINS.size()), high = most * 11;
        for (Gain x : GAINS.subList(GAINS.size() - most, GAINS.size())) if (sheet.level(x.skill) == 1) high += 11;
        y = Math.min(Math.max(y, Toasts.sideBottom() + 2 + high), Math.max(y, g.guiHeight() - 40)); // under the pop-ups on that side
        for (int i = GAINS.size() - 1; i >= Math.max(0, GAINS.size() - MOST); i--) {
            Gain x = GAINS.get(i);
            y -= 11;
            int fade = (int) Math.max(8, 255 * Math.min(1, (SHOWN - (now - x.at)) / 800.0)); // text fainter than that is drawn solid
            if (sheet.level(x.skill) == 1) {
                Tidepool.right(g, font, Tidepool.tr("skill.look", PlayerFormClient.SKILLS.getTranslatedKeyMessage().getString()), g.guiWidth() - 8, y, fade << 24 | 0xCDBF9F, true);
                y -= 11;
            }
            Tidepool.right(g, font, Tidepool.tr("skill.gained", Tidepool.tr("skill." + x.skill.id()), sheet.level(x.skill)), g.guiWidth() - 8, y, fade << 24 | Tidepool.TEXT & 0xFFFFFF, true);
        }
    }
}
