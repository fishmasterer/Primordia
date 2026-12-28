package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.editor.EditorScreen;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.dwell.PlayerElements;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.WildSpawns;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * {@code -Pshots=elements}: what water, dry land, the dark and the sun look like to a player (docs/elements.md), then the
 * editor's line, the Journal's pages and the Test menu's buttons. In Survival, as a creative player feels none of it.
 */
final class ElementsShots {
    private ElementsShots() {}

    private static final int Y = -60, EACH = 160;
    private static final String[] SCENES = {"dark", "lure-light", "glare", "drying-out", "gills", "no-gills", "echo", "waits-ashore", "open-sea-day", "open-sea-night"};
    private static CreatureEntity pet;

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        mc.getTutorial().setStep(TutorialSteps.NONE);
        mc.getToasts().clear();
        if (tick < 40) return;
        int n = (tick - 40) / EACH, t = (tick - 40) % EACH;
        var me = mc.player.getUUID();
        Consumer<Consumer<ServerPlayer>> onServer = job -> server.execute(() -> {
            try {
                job.accept(server.getPlayerList().getPlayer(me));
            } catch (RuntimeException e) {
                LogUtils.getLogger().error("Shots: the elements at tick {}", tick, e);
            }
        });
        if (n < SCENES.length) {
            String scene = SCENES[n];
            int x = n * 100;
            if (t == 0) {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                onServer.accept(p -> build(p, scene, x));
            }
            if (t == 40) onServer.accept(p -> start(p, scene, x));
            if (scene.equals("waits-ashore") && t == 80) onServer.accept(p -> { // it has stood ashore, and now its time in the water is all but up
                pet.moveTo(x + 0.5, Y + 4.5, 5.5, 180, 0);
                pet.elements().clock(0.99);
            });
            if (scene.equals("gills") && t == 60) mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            if (scene.equals("echo")) {
                if (t == 60) ElementsClient.echoSoon();
                if (t == 75) DevShots.shot(mc, "elements-7-echo");
            } else if (t == EACH - 10) {
                DevShots.shot(mc, "elements-" + (n + 1) + "-" + scene);
                LogUtils.getLogger().info("Shots: {}: sense {}, air {}, health {}, pet {}", scene, PlayerElements.sense(server.getPlayerList().getPlayer(me)), mc.player.getAirSupply(), mc.player.getHealth(), pet == null ? "none" : pet.position() + " waits " + pet.elements().waits());
            }
            return;
        }
        switch (tick - 40 - SCENES.length * EACH) {
            case 0 -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                Forms.genome(mc.player).ifPresent(g -> mc.setScreen(new EditorScreen(mc.player, g)));
            }
            case 60 -> DevShots.shot(mc, "elements-9-editor");
            case 62 -> {
                mc.setScreen(null);
                onServer.accept(p -> { // a species of these plains, met
                    var plains = p.serverLevel().getBiome(p.blockPosition());
                    String biome = plains.unwrapKey().orElseThrow().location().toString();
                    Evolution.set(p, Evolution.get(p).visit(biome));
                    Genome g = WildSpawns.designFor(p.server.overworld(), biome, plains, 0);
                    Journals.met(p, g.id().toString(), g.name());
                });
            }
            case 80 -> JournalScreen.requestLesson("elements");
            case 130 -> DevShots.shot(mc, "elements-10-journal");
            case 132 -> { if (mc.screen instanceof JournalScreen s) s.devSpecies(0); }
            case 160 -> DevShots.shot(mc, "elements-11-species");
            case 162 -> {
                mc.setScreen(null);
                mc.player.connection.sendCommand("primordia test");
            }
            case 190 -> { if (mc.screen instanceof TestMenuScreen s) s.search("born"); }
            case 200 -> DevShots.shot(mc, "elements-12-test-menu");
            case 210 -> mc.stop();
            default -> { }
        }
    }

    private static void fill(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (BlockPos b : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) level.setBlock(b, block.defaultBlockState(), 2);
    }

    private static Genome body(String... parts) {
        Genome g = Presets.ALL.get("starter").apply(new UUID(7, 7));
        for (String part : parts) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + part).orElseThrow());
        return g;
    }

    private static void build(ServerPlayer p, String scene, int x) {
        ServerLevel level = p.serverLevel();
        p.setGameMode(GameType.SURVIVAL);
        level.setDayTime(6000);
        p.setHealth(p.getMaxHealth());
        switch (scene) {
            case "dark", "lure-light" -> {
                fill(level, x - 6, Y, -6, x + 6, Y + 6, 14, Blocks.STONE);
                fill(level, x - 5, Y, -5, x + 5, Y + 5, 13, Blocks.AIR);
            }
            case "gills", "no-gills", "waits-ashore" -> {
                fill(level, x - 12, Y - 4, -12, x + 12, Y - 1, 12, Blocks.STONE);
                fill(level, x - 12, Y, -12, x + 12, Y + 5, 12, Blocks.STONE);
                fill(level, x - 11, Y, -11, x + 11, Y + 5, 6, Blocks.WATER);
                // Its owner stands on a rock, head just under, and looks up at the shore.
                if (scene.equals("waits-ashore")) fill(level, x, Y, 0, x, Y + 2, 0, Blocks.STONE);
            }
            case "open-sea-day", "open-sea-night" -> {
                level.setDayTime(scene.endsWith("night") ? 18000 : 6000);
                fill(level, x - 41, Y - 2, -41, x + 41, Y + 19, 41, Blocks.STONE);
                fill(level, x - 40, Y - 1, -40, x + 40, Y - 1, 40, Blocks.SAND);
                fill(level, x - 40, Y, -40, x + 40, Y + 19, 40, Blocks.WATER);
                for (int i = 0; i < 160; i++) {
                    int px = x - 36 + i * 37 % 73, pz = -36 + i * 53 % 73, tall = 4 + i % 9;
                    if (Math.abs(px - x) < 3 && Math.abs(pz) < 5) continue;
                    if (i % 3 > 0) level.setBlock(new BlockPos(px, Y, pz), Blocks.SEAGRASS.defaultBlockState(), 2);
                    else for (int y = 0; y <= tall; y++) level.setBlock(new BlockPos(px, Y + y, pz), (y == tall ? Blocks.KELP : Blocks.KELP_PLANT).defaultBlockState(), 2);
                }
            }
            case "echo" -> fill(level, x - 8, Y, 5, x + 8, Y + 6, 6, Blocks.STONE);
            default -> { }
        }
        p.teleportTo(level, x + 0.5, scene.equals("waits-ashore") ? Y + 3 : scene.startsWith("open-sea") ? Y + 4 : Y + 1, 0.5, Set.of(), 0, scene.equals("waits-ashore") ? -15 : scene.startsWith("open-sea") ? -8 : 10);
    }

    private static void start(ServerPlayer p, String scene, int x) {
        ServerLevel level = p.serverLevel();
        Forms.set(p, Optional.of(switch (scene) {
            case "lure-light" -> body("lure_light");
            case "gills", "open-sea-day", "open-sea-night" -> body("gill_slits", "fin_side");
            case "echo" -> body("antennae");
            default -> body();
        }));
        PlayerElements.bear(p, scene.equals("glare") ? Dwelling.UNDERGROUND : scene.equals("drying-out") ? Dwelling.WATER : Dwelling.LAND);
        PlayerElements.dry(p, scene.equals("drying-out") ? 0.5 : 0);
        p.setAirSupply(p.getMaxAirSupply());
        for (int i = 0; i < 3 && !scene.endsWith("gills") && !scene.startsWith("open-sea"); i++) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            c.setGenome(body(i == 1 ? "eyes_slit" : "mouth_fangs"));
            c.moveTo(x - 2.5 + i * 3, scene.equals("waits-ashore") ? Y + 6 : Y, scene.equals("waits-ashore") ? 8 : scene.equals("echo") ? 10 : i == 1 ? 4.5 : 11, 180, 0);
            if (!scene.equals("waits-ashore")) c.setNoAi(true);
            level.addFreshEntity(c);
            c.setPersistenceRequired();
            if (!scene.equals("waits-ashore")) continue;
            // One companion, ashore.
            c.tame(p);
            c.moveTo(x + 0.5, Y + 6, 8.5, 180, 0);
            pet = c;
            break;
        }
    }
}
