package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Development only: with {@code -Dprimordia.shots=true} the client makes a flat creative world, sets up a few
 * scenes (the starter beside a cow, wolf and camel; playing as the starter; the status screen; the editor on a sculpted body), saves
 * screenshots to run/screenshots and quits. Lets a build machine take real in-game screenshots unattended:
 * {@code xvfb-run -s "-screen 0 854x480x24" ./gradlew runClient -Pshots}. Does nothing otherwise.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class DevShots {
    private DevShots() {}

    static final boolean ENABLED = Boolean.getBoolean("primordia.shots");
    static boolean worldRequested;
    static int tick = -1;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        if (!worldRequested && mc.screen instanceof TitleScreen) {
            worldRequested = true;
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("primordia-shots",
                    new LevelSettings("primordia-shots", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(20261215L, false, false),
                    ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                    null);
            return;
        }
        if (mc.player == null || mc.level == null || mc.screen != null && !(mc.screen instanceof StatusScreen)
                && !(mc.screen instanceof dev.primordia.neoforge.client.editor.EditorScreen)) return;
        tick++;
        var c = mc.player.connection;
        switch (tick) {
            case 40 -> {
                mc.options.hideGui = true;
                c.sendCommand("time set 6000");
                c.sendCommand("tp @s 0 -60 0 180 0");
                c.sendCommand("kill @e[type=!player]");
            }
            case 60 -> {
                c.sendCommand("primordia spawn starter");
                c.sendCommand("summon cow -2.5 -60 0.5 {NoAI:1b,Rotation:[150f,0f]}");
                c.sendCommand("summon wolf 2.5 -60 0.5 {NoAI:1b,Rotation:[150f,0f]}");
                c.sendCommand("summon camel 5.5 -60 1.5 {NoAI:1b,Rotation:[150f,0f]}");
            }
            case 70 -> {
                c.sendCommand("data merge entity @e[type=primordia:creature,limit=1] {NoAI:1b}");
                c.sendCommand("tp @e[type=primordia:creature,limit=1] 0 -60 0 150 0");
                c.sendCommand("tp @s 0.5 -59.2 -4.2 facing 0.5 -59.6 0.3");
            }
            case 140 -> shot(mc, "after-1-starter-with-cow-wolf-camel");
            case 150 -> c.sendCommand("tp @s 2.6 -59.5 -1.6 facing 0 -59.55 0.2");
            case 200 -> shot(mc, "after-2-starter-close");
            case 210 -> c.sendCommand("tp @s -2.4 -59.3 1.6 facing 0 -59.6 0");
            case 260 -> shot(mc, "after-3-starter-side");
            case 270 -> {
                c.sendCommand("kill @e[type=!player]");
                c.sendCommand("primordia hatch");
                c.sendCommand("primordia dna add 115");
                c.sendCommand("tp @s 0 -60 4 180 10");
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
            case 340 -> shot(mc, "after-4-you-as-your-creature");
            case 350 -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.hideGui = false;
                mc.setScreen(new StatusScreen());
            }
            case 400 -> shot(mc, "after-5-status-screen");
            case 410 -> {
                var form = dev.primordia.neoforge.form.Forms.genome(mc.player).orElse(null);
                if (form == null) { mc.stop(); return; }
                mc.setScreen(new dev.primordia.neoforge.client.editor.EditorScreen(mc.player, form, sculpted(form)));
                editor().devShow(0, false, -1);
            }
            case 450 -> shot(mc, "editor-1-knee-handle");
            case 455 -> editor().devShow(0, true, -1);
            case 490 -> shot(mc, "editor-2-leg-shape");
            case 495 -> editor().devShow(2, true, -1);
            case 530 -> shot(mc, "editor-3-mouth-turn");
            case 535 -> editor().devShow(0, false, 2);
            case 570 -> shot(mc, "editor-4-vertebra");
            case 590 -> mc.stop();
            default -> { }
        }
    }

    static dev.primordia.neoforge.client.editor.EditorScreen editor() {
        return (dev.primordia.neoforge.client.editor.EditorScreen) Minecraft.getInstance().screen;
    }

    /** A Spore-style sculpt of the player's body: an extra vertebra bending the neck up, long backward knees, big mouth and eyes. */
    static dev.primordia.core.genome.Genome sculpted(dev.primordia.core.genome.Genome g) {
        g = dev.primordia.core.genome.GenomeEdits.addVertebra(g, 0.8);
        int neck = 0;
        for (int i = 0; i < g.segments().size(); i++) if (Math.abs(g.segments().get(i).t() - 0.8) < 1e-6) neck = i;
        g = dev.primordia.core.genome.GenomeEdits.bendVertebra(g, neck, 90);
        g = dev.primordia.core.genome.GenomeEdits.sizeVertebra(g, g.segments().size() - 1, 0.34);
        var ps = new java.util.ArrayList<>(g.parts());
        for (int i = 0; i < ps.size(); i++) {
            var p = ps.get(i);
            if (p.partId().contains("leg")) ps.set(i, p.withShape(dev.primordia.core.genome.PartShape.DEFAULT.withLength(1.3).withBend(-0.6)));
            if (p.partId().contains("mouth")) ps.set(i, dev.primordia.core.genome.GenomeEdits.withScale(p, 1.5));
            if (p.partId().contains("eyes")) ps.set(i, dev.primordia.core.genome.GenomeEdits.withScale(p, 1.5));
        }
        return g.withParts(ps);
    }

    static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), msg -> {});
    }
}
