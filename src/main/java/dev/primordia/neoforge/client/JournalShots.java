package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.journal.Chronicle;
import dev.primordia.core.journal.HomePage;
import dev.primordia.core.journal.JournalPages;
import dev.primordia.core.journal.LifeStats;
import dev.primordia.core.journal.RulersPage;
import dev.primordia.core.lineage.LineageRules.Mark;
import dev.primordia.core.lineage.YourPast;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.stage.Stage;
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
 * The Journal as a player sees it ({@code -Pshots=journal}, and a part of the release scene): every kind of page some with one of their groups open, a
 * search, a controller's typing row, half a screen and a small window. Then keys and clicks land on it at random, and anything
 * that throws is in the log.
 */
final class JournalShots {
    private JournalShots() {}

    private static final int STEP = 26;
    private static volatile JournalPages.Snapshot told;
    private static int thrown;
    private static int[] before;

    /** One picture: its name, what to open, and which of its groups is open. */
    private record View(String name, Tab tab, int row, String group) {}

    private static final List<View> VIEWS = List.of(
            new View("you", Tab.YOU, 0, null), new View("you-dna", Tab.YOU, 0, "dna"), new View("you-road", Tab.YOU, 0, "road"), new View("you-body", Tab.YOU, 0, "body"),
            new View("pack", Tab.PACK, 0, null), new View("companion", Tab.PACK, 1, null), new View("companion-can", Tab.PACK, 1, "can"),
            new View("species", Tab.SPECIES, 0, null), new View("species-notes", Tab.SPECIES, 0, "notes"), new View("species-seen", Tab.SPECIES, 6, null),
            new View("part", Tab.PARTS, 3, null), new View("part-locked", Tab.PARTS, 9999, null),
            new View("guide", Tab.GUIDE, 0, null), new View("guide-read", Tab.GUIDE, 4, "read"),
            new View("guide-creature", Tab.GUIDE, JournalScreen.devLesson("social"), null), new View("guide-tribe", Tab.GUIDE, JournalScreen.devLesson("rivals"), null),
            new View("past", Tab.LINEAGE, 0, null), new View("story", Tab.LINEAGE, 1, null), new View("body", Tab.LINEAGE, 2, null), new View("records", Tab.LINEAGE, 9999, null), new View("records-civ", Tab.LINEAGE, 9999, "civilization"), new View("news", Tab.NEWS, 0, null), new View("catalogue", Tab.CATALOGUE, 0, null),
            new View("town", Tab.HOME, 0, null), new View("rival", Tab.HOME, 1, null), new View("realm", Tab.RULERS, 0, null), new View("ruler", Tab.RULERS, 1, null), new View("lord", Tab.RULERS, 2, "who"), new View("realm-unmet", Tab.RULERS, 3, null),
            new View("planet", Tab.PLANETS, 0, null), new View("relics", Tab.RELICS, 0, null), new View("rank", Tab.DEEDS, 0, null), new View("badge", Tab.DEEDS, 1, null), new View("badges", Tab.BADGES, 0, null), new View("crown", Tab.CROWN, 0, null));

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
            ClientJournal.devRulers(rulers());
            ClientJournal.devStats(stats());
            var tag = dev.primordia.neoforge.voyage.PlanetLife.write(new PlanetPage(List.of(
                    new PlanetPage.Entry("primordia:hush", "Hush", "A cold, quiet world of blue moss.", "", 42, List.of()),
                    new PlanetPage.Entry("primordia:ember", "Ember", "Hot rock and slow rivers of fire.", "", 10, List.of())), 1, 3));
            var relics = new net.minecraft.nbt.CompoundTag();
            relics.putString("star_maps.1", "Hush");
            tag.put("Relics", relics);
            ShipClient.planetPages(new dev.primordia.neoforge.voyage.VoyagePayloads.PlanetPages(tag));
            var counts = new java.util.ArrayList<>(java.util.Collections.nCopies(dev.primordia.core.voyage.Badges.ALL.size(), 2));
            var path = dev.primordia.core.lineage.Path.PEACEFUL;
            ShipClient.deedPage(new dev.primordia.core.journal.DeedPage("scholar", List.of(path, path, path, path), true, 24, counts, java.util.Collections.nCopies(dev.primordia.core.progress.StageBadges.ALL.size(), 4)));
            var lands = dev.primordia.core.crown.Crown.Land.values();
            var states = dev.primordia.core.crown.Crown.State.values();
            ClientJournal.devCrown(new dev.primordia.core.crown.Crown.Page(java.util.Arrays.stream(lands).map(l -> new dev.primordia.core.crown.Crown.Row(l,
                    l.ordinal() < 5 ? states[1 + l.ordinal() % 3] : states[0], l != dev.primordia.core.crown.Crown.Land.REEF, l == dev.primordia.core.crown.Crown.Land.DESERT, l.ordinal() == 1)).toList(),
                    true, "", true, dev.primordia.neoforge.progress.Crowns.GILLS, 100, "Oakmere",
                    List.of(new dev.primordia.core.crown.Crown.King("Fern", "KINDRED", 41), new dev.primordia.core.crown.Crown.King("Ash", "HUNTER", 63)), true));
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
                guarded(v.name, () -> s.devOpen(v.tab, v.row, v.group));
            }
            name = String.format("%02d-%s", n + 1, v.name);
        } else switch (n - VIEWS.size()) {
            case 0 -> { if (at == 0) guarded("search", () -> { s.devOpen(Tab.YOU, 0, null); for (char c : "nest".toCharArray()) s.charTyped(c, 0); }); name = "36-search"; }
            case 1 -> { if (at == 0) { s.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0); size(mc, 960, 1080, 3); s.devOpen(Tab.YOU, 0, null); } name = "37-half-screen"; }
            case 2 -> { if (at == 0) { size(mc, 640, 480, 2); s.devOpen(Tab.YOU, 0, null); } name = "38-320x240"; }
            case 3 -> { if (at == 0) s.devOpen(Tab.SPECIES, 0, null); name = "39-320x240-species"; }
            case 4 -> { if (at == 0) s.devOpen(Tab.GUIDE, 2, null); name = "40-320x240-guide"; }
            case 5 -> { if (at == 0) { size(mc, 1708, 960, 3); s.devOpen(Tab.SPECIES, 1, null); } name = "41-scale-3"; }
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
                    .withLineage(lives(kin), "")
                    .withLessonsDone(Set.of("journal", "nest", "tidepool_grow"));
        });
    }

    /** Something in every group, for a player from before some of it was counted. */
    private static LifeStats stats() {
        var b = new LifeStats.Builder();
        for (var s : LifeStats.Stat.values()) switch (s.form) {
            case COUNT -> b.put(s, 3 + s.ordinal() * 7L);
            case TIME -> b.put(s, 2_870_000);
            case WAY -> b.put(s, 4_830_000L * (1 + s.ordinal()));
            case SKILL -> b.put(s, 64, false, "claws");
            case NAME -> b.put(s, 60, false, "Bramble");
        }
        return b.put(LifeStats.Stat.STARS, 100, true, "").build(41);
    }

    /** Two civilizations at war, one whose ruler nobody has met, with a ruler, a lord and one who stands alone. */
    private static RulersPage rulers() {
        var war = new RulersPage.Wars(List.of(new RulersPage.Foe("Aurmark", "b", false), new RulersPage.Foe("Oakmere", "", true)), 1);
        List<RulersPage.Place> hers = List.of(new RulersPage.Place("Fernhaven", RulersPage.Kind.CAPITAL, "a1"), new RulersPage.Place("Tradekeep", RulersPage.Kind.CASTLE, "a1")), his = List.of(new RulersPage.Place("Redfen", RulersPage.Kind.CITY, "a2"));
        var all = new java.util.ArrayList<>(hers);
        all.addAll(his);
        return new RulersPage(List.of(new RulersPage.Realm("a", "Loreth", 0x4A8FD0, false, "a1", all, 2, List.of("Holt"), war, List.of("Stonewake"), List.of("Stonewake"), "A treaty stands."),
                new RulersPage.Realm("b", "Aurmark", 0xC8463C, false, "", List.of(new RulersPage.Place("Oldmoor", RulersPage.Kind.CITY, "")), 1, List.of(), new RulersPage.Wars(List.of(new RulersPage.Foe("Loreth", "a", false)), 0), List.of(), List.of(), "")),
                List.of(leader("a1", "Wainee", "Loreth", "Fernhaven", "a", 0x4A8FD0, 42, hers, war), leader("a2", "Bruk", "", "Redfen", "a", 0x4A8FD0, -35, his, war),
                        leader("c", "Osk", "", "Stonewake", "", 0x5FB04A, 5, List.of(new RulersPage.Place("Stonewake", RulersPage.Kind.CITY, "c")), RulersPage.Wars.NONE)));
    }

    private static RulersPage.Leader leader(String id, String name, String rules, String city, String realm, int colour, int relation, List<RulersPage.Place> holds, RulersPage.Wars wars) {
        var trait = dev.primordia.core.civ.rival.RivalTrait.MERCHANT;
        return new RulersPage.Leader(id, name, rules, city, realm, trait.displayName, trait.description, "Reed skitter", Optional.of(EditorShots.sample()),
                dev.primordia.core.look.Dress.pack(rules.isEmpty() ? dev.primordia.core.look.Dress.Job.LORD : dev.primordia.core.look.Dress.Job.RULER, colour, dev.primordia.core.look.Dress.leader(id.hashCode())),
                relation, List.of("+5 Merchant", (relation - 5) + " gifts, deliveries and deeds (fades 1 a day)"), rules.isEmpty() ? List.of() : List.of("A treaty stands between Fernhaven and Oakmere."),
                holds, wars, rules.isEmpty() ? RulersPage.Whereabouts.ROADS : RulersPage.Whereabouts.HOME, rules.isEmpty() ? 40 : -1, rules.isEmpty(), new RulersPage.House(false, 140));
    }

    /** Four lives behind somebody in Space, of all three paths. */
    private static List<JournalPages.LineageRow> lives(Optional<Genome> pool) {
        var now = new YourPast.Now(Stage.VOYAGE, StageGoals.Style.NONE, Optional.empty(), Diet.OMNIVORE, false, true);
        var mine = Optional.of(EditorShots.sample());
        return List.of(life(Stage.TIDE_POOL, Mark.FORAGER, "44 plants, 38 meat", 1, pool, now), life(Stage.CREATURE, Mark.KINDRED, "31 friendly acts, 9 hunts", 11, mine, now),
                life(Stage.TRIBE, Mark.AGGRESSIVE, "Won every rival tribe, aggressive", 26, mine, now), life(Stage.CIVILIZATION, Mark.BROKER, "9 cities, most won by trade", 50, mine, now));
    }

    private static JournalPages.LineageRow life(String stage, Mark mark, String detail, long day, Optional<Genome> body, YourPast.Now now) {
        return new JournalPages.LineageRow(stage, Stage.byId(stage).orElseThrow().title(), mark.displayName, mark.effect, detail, day, 4, body, YourPast.gifts(stage, mark, Skill.CLAWS, now));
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
