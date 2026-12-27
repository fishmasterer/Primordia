package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.journal.Chronicle;
import dev.primordia.core.journal.HomePage;
import dev.primordia.core.journal.JournalPages;
import dev.primordia.core.journal.PlanetPage;
import dev.primordia.neoforge.client.JournalScreen.Tab;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * The Journal as a player sees it ({@code -Pshots=journal}, and a part of the release scene): every kind of page with its picture and with its paper out, a
 * search, a controller's typing row, half a screen and a small window. Then keys and clicks land on it at random, and anything
 * that throws is in the log.
 */
final class JournalShots {
    private JournalShots() {}

    private static final int STEP = 26;
    private static volatile JournalPages.Snapshot told;
    private static int thrown;
    private static int[] before;

    /** One picture: its name, what to open, and whether the paper is out. */
    private record View(String name, Tab tab, int row, boolean paper) {}

    private static final List<View> VIEWS = List.of(
            new View("you", Tab.YOU, 0, false), new View("you-notes", Tab.YOU, 0, true),
            new View("companion", Tab.PACK, 0, false), new View("companion-notes", Tab.PACK, 0, true),
            new View("species", Tab.SPECIES, 0, false), new View("species-notes", Tab.SPECIES, 0, true), new View("species-unknown", Tab.SPECIES, 6, false),
            new View("part", Tab.PARTS, 3, false), new View("part-notes", Tab.PARTS, 3, true),
            new View("guide", Tab.GUIDE, 0, false), new View("guide-notes", Tab.GUIDE, 4, true),
            new View("story", Tab.LINEAGE, 0, false), new View("story-notes", Tab.LINEAGE, 0, true),
            new View("news-notes", Tab.NEWS, 0, true), new View("catalogue", Tab.CATALOGUE, 0, false),
            new View("town", Tab.HOME, 0, false), new View("town-notes", Tab.HOME, 0, true),
            new View("planet", Tab.PLANETS, 0, false), new View("planet-notes", Tab.PLANETS, 0, true),
            new View("relics", Tab.RELICS, 0, false), new View("deeds", Tab.DEEDS, 0, false), new View("deeds-notes", Tab.DEEDS, 1, true));

    static boolean run(Minecraft mc, int t) {
        if (t == 20) {
            before = new int[]{mc.getWindow().getScreenWidth(), mc.getWindow().getScreenHeight(), mc.options.guiScale().get()};
            size(mc, 1708, 960, 4);
            server(mc, false);
        }
        if (t == 45) server(mc, true);
        if (t < 80) return false;
        if (t == 80) {
            if (told == null) {
                LogUtils.getLogger().error("JOURNAL: the server never made the pages");
                return true;
            }
            ClientJournal.devHome(new HomePage("town", "Oakmere", "Village", List.of(new HomePage.Fact("citizens", "14"), new HomePage.Fact("food", "220")),
                    List.of(new HomePage.Rival("Redfen", 35, "met", "Trade route: 2 of 4"), new HomePage.Rival("Stonewake", -40, "", ""))));
            var tag = dev.primordia.neoforge.voyage.PlanetLife.write(new PlanetPage(List.of(
                    new PlanetPage.Entry("primordia:hush", "Hush", "A cold, quiet world of blue moss.", "", 42, List.of()),
                    new PlanetPage.Entry("primordia:ember", "Ember", "Hot rock and slow rivers of fire.", "", 10, List.of())), 1, 3));
            var relics = new net.minecraft.nbt.CompoundTag();
            relics.putString("star_maps.1", "Hush");
            tag.put("Relics", relics);
            ShipClient.planetPages(new dev.primordia.neoforge.voyage.VoyagePayloads.PlanetPages(tag));
            var counts = new java.util.ArrayList<>(java.util.Collections.nCopies(dev.primordia.core.voyage.Badges.ALL.size(), 2));
            var path = dev.primordia.core.lineage.Path.PEACEFUL;
            ShipClient.deedPage(new dev.primordia.core.journal.DeedPage("scholar", List.of(path, path, path, path), true, 24, counts));
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.setScreen(new JournalScreen(told));
        }
        int n = (t - 80) / STEP, at = (t - 80) % STEP;
        if (at == 0) mc.getToasts().clear();
        if (!(mc.screen instanceof JournalScreen s)) {
            LogUtils.getLogger().error("JOURNAL: closed at step {}", n);
            return true;
        }
        String name = null;
        if (n < VIEWS.size()) {
            View v = VIEWS.get(n);
            if (at == 0) {
                DevShots.mouse(mc, s.width / 2.0, s.height * 0.45);
                guarded(v.name, () -> s.devOpen(v.tab, v.row, v.paper));
            }
            name = String.format("%02d-%s", n + 1, v.name);
        } else switch (n - VIEWS.size()) {
            case 0 -> { if (at == 0) guarded("search", () -> { s.devOpen(Tab.YOU, 0, false); for (char c : "nest".toCharArray()) s.charTyped(c, 0); }); name = "30-search"; }
            case 1 -> { if (at == 0) { s.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0); size(mc, 960, 1080, 3); s.devOpen(Tab.YOU, 0, false); } name = "31-half-screen"; }
            case 2 -> { if (at == 0) { size(mc, 640, 480, 2); s.devOpen(Tab.YOU, 0, false); } name = "32-320x240"; }
            case 3 -> { if (at == 0) s.devOpen(Tab.SPECIES, 0, false); name = "33-320x240-species"; }
            case 4 -> { if (at == 0) s.devOpen(Tab.GUIDE, 2, true); name = "34-320x240-notes"; }
            case 5 -> { if (at == 0) { size(mc, 1708, 960, 3); s.devOpen(Tab.SPECIES, 1, false); } name = "35-scale-3"; }
            case 6, 7, 8, 9, 10, 11 -> {
                if (at == 0) size(mc, n % 2 == 0 ? 1708 : 640, n % 2 == 0 ? 960 : 480, n % 2 == 0 ? 4 : 2);
                poke(s, new Random(t));
            }
            default -> {
                LogUtils.getLogger().info("JOURNAL: {} errors", thrown);
                size(mc, before[0], before[1], before[2]);
                return true;
            }
        }
        if (name != null && at == STEP - 2) DevShots.shot(mc, "journal-" + name);
        return false;
    }

    /** First a body, DNA and parts; then species met and seen, and the pages as the server writes them. */
    private static void server(Minecraft mc, boolean pages) {
        var server = mc.getSingleplayerServer();
        var me = mc.player.getUUID();
        server.execute(() -> {
            var p = server.getPlayerList().getPlayer(me);
            if (!pages) {
                dev.primordia.neoforge.form.Forms.set(p, Optional.of(EditorShots.sample()));
                dev.primordia.neoforge.data.Evolution.set(p, dev.primordia.neoforge.data.Evolution.get(p).addDna(640));
                int i = 0;
                for (String id : PartDataLoader.INSTANCE.all().keySet().stream().sorted().toList()) if (i++ % 3 != 1) dev.primordia.neoforge.progress.Progression.unlockPart(p, id);
                return;
            }
            // Nine species of our own, as a new world may have none near: five met, two only seen, two unknown.
            var kinds = dev.primordia.neoforge.entity.Presets.ALL.keySet().stream().sorted().toList();
            List<JournalPages.CatalogueEntry> all = new java.util.ArrayList<>();
            String[] biomes = {"Plains", "Forest", "Savanna", "Swamp", "Desert"};
            for (int i = 0; i < 9; i++) {
                String id = "primordia:shot_" + i, name = i < 5 ? "Species " + (i + 1) : "";
                int x = p.getBlockX() + 80 * i, z = p.getBlockZ() - 60;
                if (i < 5) Journals.met(p, id, name);
                if (i < 2) Journals.befriended(p, id, name);
                if (i < 7) Journals.update(p, j -> j.sighted(id, 3, x, z, "minecraft:overworld"));
                var body = i < 7 ? Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get(kinds.get(i % kinds.size())).apply(new java.util.UUID(5, i))) : Optional.<Genome>empty();
                all.add(new JournalPages.CatalogueEntry(id, name, biomes[i % 5], i < 5 ? JournalPages.Known.MET : i < 7 ? JournalPages.Known.SEEN : JournalPages.Known.UNKNOWN, body, ""));
            }
            Journals.update(p, j -> j.wore(EditorShots.sample(), 2).note(Chronicle.Kind.FELL, "Wolf", "", 3));
            var snap = Journals.snapshot(p);
            Optional<Genome> kin = Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(new java.util.UUID(3, 9)));
            String here = p.level().dimension().location().toString();
            var home = p.blockPosition();
            told = snap.withCatalogue(all).withStage(dev.primordia.core.stage.Stage.VOYAGE, JournalPages.YouCard.NONE)
                    .withCompanions(List.of(
                            new JournalPages.CompanionRow("a", "Bramble", kin, "follow", "", 18, 24, false, 60, "", 0, "", here, home.getX(), home.getY(), home.getZ(), true),
                            new JournalPages.CompanionRow("b", "Moss", Optional.of(EditorShots.sample()), "stay", "", 9, 24, false, 20, "", 0, "", here, home.getX() + 30, home.getY(), home.getZ(), true)))
                    .withNests(List.of(new JournalPages.NestRow(here, home.getX(), home.getY(), home.getZ(), true, 40, 100, 2, 24, List.of("Moss"), 4)))
                    .withLineage(List.of(new JournalPages.LineageRow("Creature", "Kindred", "Wild creatures trust you sooner.", "3 species befriended", 12, 4, Optional.of(EditorShots.sample()))), "")
                    .withLessonsDone(Set.of("journal", "nest", "tidepool_grow"));
        });
    }

    private static void size(Minecraft mc, int w, int h, int scale) {
        mc.getWindow().setWindowed(w, h);
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
    }

    private static void guarded(String what, Runnable run) {
        try {
            run.run();
        } catch (RuntimeException e) {
            thrown++;
            LogUtils.getLogger().error("JOURNAL: {}", what, e);
        }
    }

    /** Random clicks, scrolls and keys, anywhere but on Close. */
    private static void poke(JournalScreen s, Random r) {
        for (int k = 0; k < 5; k++) {
            double x = r.nextInt(s.width), y = r.nextInt(s.height);
            if (y < 40 && x > s.width * 0.6) continue;
            int what = r.nextInt(10);
            guarded("at " + x + " " + y + " doing " + what, () -> {
                if (what < 5) {
                    s.mouseClicked(x, y, 0);
                    s.mouseDragged(x + 9, y - 11, 0, 9, -11);
                    s.mouseReleased(x, y, 0);
                } else if (what < 7) s.mouseScrolled(x, y, 0, r.nextBoolean() ? 1 : -1);
                else if (what < 8) s.charTyped((char) ('a' + r.nextInt(26)), 0);
                else s.keyPressed(new int[]{GLFW.GLFW_KEY_TAB, GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_PAGE_DOWN, GLFW.GLFW_KEY_BACKSPACE}[r.nextInt(7)], 0, 0);
            });
            if (Minecraft.getInstance().screen != s) return;
        }
    }
}
