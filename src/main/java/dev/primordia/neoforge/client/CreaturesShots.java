package dev.primordia.neoforge.client;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.HudStatePayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biomes;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** {@code -Pshots=creatures}: the pack column and the Creatures screen with made-up creatures, at the usual size, half a splitscreen and the smallest window. */
final class CreaturesShots {
    private CreaturesShots() {}

    private static final String[] NAMES = {"Rusk", "Bram", "Moss", "Ember", "Old Gnarl", "Kestrel", "Dapple", "Barnacle", "Cinder", "Fen", "Tusk", "Soot", "Dune", "Flint"};
    private static volatile List<Genome> bodies = List.of();
    private static int wanted = 2;
    private static volatile List<Integer> pack = List.of();

    /** One client tick in the world. True once all of them are taken. */
    static boolean run(Minecraft mc, int tick) {
        if (tick == 20) mc.getSingleplayerServer().execute(() -> {
            ServerLevel level = mc.getSingleplayerServer().overworld();
            var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
            var lands = List.of(Biomes.SAVANNA, Biomes.FOREST, Biomes.BEACH, Biomes.DESERT, Biomes.TAIGA, Biomes.JUNGLE, Biomes.SWAMP);
            List<Genome> out = new ArrayList<>();
            for (int i = 0; i < NAMES.length; i++) out.add(RivalCities.people(level, biomes.getHolderOrThrow(lands.get(i % lands.size())), 7 + i * 13L));
            bodies = out;
            List<Integer> ids = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                CreatureEntity c = Primordia.CREATURE.get().create(level);
                c.moveTo(-3 + i * 2, -60, -6, 0, 0);
                c.setGenome(out.get(i));
                c.setNoAi(true);
                level.addFreshEntity(c);
                ids.add(c.getId());
            }
            pack = ids;
        });
        if (tick >= 60 && tick < 100 && pack.size() == 4) ClientState.hud = new HudStatePayload(List.of(
                new HudStatePayload.Member(pack.get(0), NAMES[0], 20, 20, 0, false, 0, true, 60, -1, true, 0),
                new HudStatePayload.Member(pack.get(1), NAMES[1], 4, 20, 1, false, 0, true, 60, -1, false, 0),
                new HudStatePayload.Member(pack.get(2), NAMES[2], 17, 20, 2, false, 0, true, 60, 1, false, 0),
                new HudStatePayload.Member(pack.get(3), NAMES[3], 0, 20, 0, true, 24, false, 60, -1, false, 0)), 5, -1, 0, 0, List.of(), List.of(), HudStatePayload.Goal.NONE);
        if (mc.options.guiScale().get() != wanted) { // a scale the window has no room for yet is turned down, so it is asked for until it takes
            mc.options.guiScale().set(wanted);
            mc.resizeDisplay();
        }
        switch (tick) {
            case 22 -> {
                mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                mc.player.connection.sendCommand("primordia hatch");
                mc.player.connection.sendCommand("gamemode survival");
                mc.player.connection.sendCommand("tp @s 0 -60 0 180 8");
            }
            case 25 -> size(mc, 1920, 1080, 4);
            case 80 -> {
                mc.getToasts().clear();
                DevShots.shot(mc, "creatures-1-pack");
            }
            case 85 -> size(mc, 960, 720, 3);
            case 98 -> DevShots.shot(mc, "creatures-2-pack-small");
            case 100 -> {
                size(mc, 1920, 1080, 4);
                open(mc, 9);
            }
            case 130 -> DevShots.shot(mc, "creatures-3-with-you");
            case 131 -> press(mc, "creatures.nest");
            case 150 -> DevShots.shot(mc, "creatures-4-nest");
            case 151 -> press(mc, "creatures.storage");
            case 152 -> hover(mc, 0.3, 0.93);
            case 170 -> DevShots.shot(mc, "creatures-5-resting");
            case 171 -> size(mc, 960, 1080, 3);
            case 185 -> DevShots.shot(mc, "creatures-6-split");
            case 186 -> size(mc, 1280, 960, 4);
            case 200 -> DevShots.shot(mc, "creatures-7-smallest");
            case 201 -> open(mc, 60);
            case 202 -> press(mc, "creatures.storage");
            case 220 -> DevShots.shot(mc, "creatures-8-many");
            case 221 -> size(mc, 960, 720, 3);
            case 235 -> DevShots.shot(mc, "creatures-9-many-scale-3");
            default -> {}
        }
        return tick > 250;
    }

    private static void open(Minecraft mc, int resting) {
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < 5 + resting; i++) {
            Row r = new Row(i < 3 ? 0 : i < 5 ? 1 : 2, new UUID(7, i), NAMES[i % NAMES.length], Optional.of(bodies.get(i % bodies.size())), i > 4 ? -1 : i == 1 ? 0.35f : i == 2 ? 0.9f : 1, i != 4, i == 3 ? "guard" : "");
            rows.add(i == 7 ? r.recovering(200) : r);
        }
        ClientState.hud = HudStatePayload.EMPTY;
        mc.setScreen(new CreaturesScreen(new OpenCreaturesPayload(BlockPos.ZERO, new OpenCreaturesPayload.Shell(true, "You", false, 2, 0, List.of()), 5, 4, 300, rows)));
    }

    /** Presses the word whose text begins with a language key's. */
    private static void press(Minecraft mc, String key) {
        String word = dev.primordia.neoforge.client.ui.Tidepool.tr(key);
        for (var c : mc.screen.children())
            if (c instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().startsWith(word)) {
                b.onPress();
                return;
            }
    }

    private static void size(Minecraft mc, int w, int h, int scale) {
        mc.getWindow().setWindowed(w, h);
        wanted = scale;
    }

    private static void hover(Minecraft mc, double x, double y) {
        org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), mc.getWindow().getScreenWidth() * x, mc.getWindow().getScreenHeight() * y);
    }
}
