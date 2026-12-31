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
                open(mc, 30, 3);
            }
            case 140 -> DevShots.shot(mc, "creatures-3-box");
            case 141 -> press(mc, "creatures.swap");
            case 150 -> DevShots.shot(mc, "creatures-4-swap");
            case 151 -> press(mc, "creatures.never_mind");
            case 152 -> bunch(mc);
            case 170 -> DevShots.shot(mc, "creatures-5-bunch");
            case 171 -> size(mc, 1708, 960, 2);
            case 172 -> open(mc, 30, 3);
            case 205 -> DevShots.shot(mc, "creatures-6-box-large");
            case 206 -> size(mc, 960, 1080, 3);
            case 225 -> DevShots.shot(mc, "creatures-7-split");
            case 226 -> size(mc, 1280, 960, 4);
            case 245 -> DevShots.shot(mc, "creatures-8-smallest");
            case 246 -> size(mc, 1600, 720, 4); // a phone held sideways
            case 265 -> DevShots.shot(mc, "creatures-9-phone");
            case 266 -> open(mc, 0, 2);
            case 285 -> DevShots.shot(mc, "creatures-10-empty-phone");
            case 286 -> mc.setScreen(new WhoRestsScreen(new dev.primordia.neoforge.network.WhoRestsPayload.Ask(pack.get(0), rows(8, 3).get(7), rows(1, 3).subList(0, 3)), "Juniper"));
            case 300 -> DevShots.shot(mc, "creatures-11-who-rests-phone");
            case 301 -> grow(mc);
            case 320 -> DevShots.shot(mc, "creatures-12-grow-phone");
            case 321 -> size(mc, 1920, 1080, 4);
            case 340 -> DevShots.shot(mc, "creatures-13-grow");
            case 341 -> mc.setScreen(new WhoRestsScreen(new dev.primordia.neoforge.network.WhoRestsPayload.Ask(pack.get(0), rows(8, 3).get(7), rows(1, 3).subList(0, 3)), "Juniper"));
            case 355 -> DevShots.shot(mc, "creatures-14-who-rests");
            case 356 -> {
                mc.setScreen(null);
                mc.getSingleplayerServer().execute(() -> {
                    ServerLevel level = mc.getSingleplayerServer().overworld();
                    for (int id : pack) if (level.getEntity(id) != null) level.getEntity(id).discard();
                    for (int k = 0; k < 6; k++) { // two alphas, each with two of its herd
                        CreatureEntity c = Primordia.CREATURE.get().create(level);
                        c.moveTo(-5 + k * 2, -60, k % 3 == 1 ? -7 : -5.5, 30, 0);
                        c.setGenome(bodies.get(k / 3 * 5 + 1));
                        if (k % 3 == 1) c.makeAlpha(dev.primordia.neoforge.progress.WildSpawns.nativeParts(level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.SAVANNA)));
                        c.setNoAi(true);
                        level.addFreshEntity(c);
                    }
                });
            }
            case 400 -> DevShots.shot(mc, "creatures-15-alphas");
            case 401 -> popUp(mc);
            case 440 -> DevShots.shot(mc, "creatures-16-pop-up");
            case 441 -> size(mc, 1600, 720, 4);
            case 450 -> DevShots.shot(mc, "creatures-17-pop-up-phone");
            case 451 -> ship(mc, 2);
            case 470 -> DevShots.shot(mc, "creatures-18-ship-phone");
            case 471 -> size(mc, 1920, 1080, 4);
            case 490 -> DevShots.shot(mc, "creatures-19-ship");
            case 491 -> ship(mc, 0);
            case 505 -> DevShots.shot(mc, "creatures-20-ship-no-bunks");
            default -> {}
        }
        return tick > 510;
    }

    private static void open(Minecraft mc, int resting, int party) {
        ClientState.hud = HudStatePayload.EMPTY;
        mc.setScreen(new CreaturesScreen(new OpenCreaturesPayload(BlockPos.ZERO, new OpenCreaturesPayload.Shell(true, "You", false, 2, 0, List.of()), 3, 4, 300, rows(resting, party))));
    }

    /** The box as it opens in a ship with so many bunks: two aboard, or nobody without any. */
    private static void ship(Minecraft mc, int bunks) {
        List<Row> rows = new ArrayList<>();
        for (Row r : rows(30, 3)) if (r.place() != OpenCreaturesPayload.NEST) rows.add(r);
        else if (bunks > 0) rows.add(r.role("engineer"));
        int flags = OpenCreaturesPayload.Shell.SHIP | OpenCreaturesPayload.Shell.INSIDE;
        mc.setScreen(new CreaturesScreen(new OpenCreaturesPayload(new BlockPos(1, -2048, 0), new OpenCreaturesPayload.Shell(true, "Curlew", true, 0, flags, List.of()), 3, bunks, 300, rows)));
    }

    /** {@code party} with the player, two at the Nest, and the rest in the box: newcomers, stars, alphas, hurt ones and many of a kind. */
    private static List<Row> rows(int resting, int party) {
        String[] lands = {"plains", "forest", "savanna", "jungle", "swamp", "desert", "snow", "peaks", "sea", "badlands"};
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < party + 2 + resting; i++) {
            int place = i < party ? 0 : i < party + 2 ? 1 : 2, body = i < 9 ? i : i * i % bodies.size();
            int flags = i == 1 ? OpenCreaturesPayload.Marks.STAR | OpenCreaturesPayload.Marks.GROWS : place < 2 ? 0 : i > party + resting - 1 ? OpenCreaturesPayload.Marks.NEW : i % 11 == 7 ? OpenCreaturesPayload.Marks.STAR : i % 13 == 8 ? OpenCreaturesPayload.Marks.ALPHA : 0;
            Row r = new Row(place, new UUID(7, i), NAMES[i % NAMES.length], Optional.of(bodies.get(body)), i % 6 == 1 ? 0.35f : i % 7 == 2 ? 0.8f : 1, true, place == 1 ? (i % 2 == 0 ? "guard" : "gatherer") : "")
                    .might(8 + i * 7 % 40).marks(new OpenCreaturesPayload.Marks(flags, i * 17 % 101, i % 5 == 0 ? -1 : i % 9, lands[body % lands.length]));
            rows.add(i == 14 ? r.recovering(200) : r);
        }
        return rows;
    }

    /** The pop-up of a new friend, who is whichever creature is nearest. */
    private static void popUp(Minecraft mc) {
        for (var e : mc.level.entitiesForRendering()) if (e instanceof CreatureEntity c) {
            FriendPopUp.show(mc, new dev.primordia.neoforge.network.WhoRestsPayload.Ask(c.getId(), rows(8, 3).get(7), rows(1, 3).subList(0, 3)), "Juniper");
            return;
        }
    }

    private static void grow(Minecraft mc) {
        Genome body = bodies.get(2);
        mc.setScreen(new GrowPartScreen(new dev.primordia.neoforge.network.GrowPartPayload.Offer(new UUID(7, 7), "Moss", 3, "forest", body,
                dev.primordia.core.companion.BondParts.offer(body, List.of(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE, 5))));
    }

    /** Opens the first bunch. */
    private static void bunch(Minecraft mc) {
        if (mc.screen instanceof CreaturesScreen s) s.openFirstBunch();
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
}
