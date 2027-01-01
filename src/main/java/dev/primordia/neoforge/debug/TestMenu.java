package dev.primordia.neoforge.debug;

import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.debug.TestGuides;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.core.voyage.Badges;
import dev.primordia.neoforge.apexmove.ApexPowers;
import dev.primordia.neoforge.arena.TestFights;
import dev.primordia.neoforge.civ.CivTests;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.TestMenuPayload;
import dev.primordia.neoforge.network.TestMenuPayload.Button;
import dev.primordia.neoforge.network.TestMenuPayload.Guide;
import dev.primordia.neoforge.network.TestMenuPayload.Kind;
import dev.primordia.neoforge.network.TestMenuPayload.Section;
import dev.primordia.neoforge.network.TestMenuPayload.Step;
import dev.primordia.neoforge.network.TestMenuPayload.Tab;
import dev.primordia.neoforge.voyage.SpaceTests;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What is on the Test menu. The server writes it and the client only draws it, so a new button is one line here: a system to
 * try is an entry in {@link TestGuides}, and the methods below are the tools under that list. Every button is a command that can be typed too.
 */
final class TestMenu {
    private TestMenu() {}

    static String open(ServerPlayer p, boolean refresh) {
        return Net.send(p, payload(p, refresh)) ? "" : SpaceTests.NO + "your game has no Primordia menu. Use /primordia test help";
    }

    private static Button go(String label, String command, String tip) { return new Button(label, "primordia " + command, tip, Kind.CLOSE, false); }

    private static Button stay(String label, String command, String tip) { return new Button(label, "primordia " + command, tip, Kind.STAY, false); }

    private static Button toggle(String label, String command, String tip, boolean on) { return new Button(label, "primordia " + command, tip, Kind.STAY, on); }

    private static Button sure(String label, String command, String tip) { return new Button(label, "primordia " + command, tip, Kind.CONFIRM, false); }

    /** Only types the start of a command, for the player to finish. */
    private static Button type(String label, String command, String tip) { return new Button(label, "primordia " + command + " ", tip, Kind.TYPE, false); }

    static TestMenuPayload payload(ServerPlayer p, boolean refresh) {
        return new TestMenuPayload(refresh, TestTools.trying(p).map(TestGuides.Guide::id).orElse(""), guides(p), tabs(p), always(p));
    }

    static List<Tab> tabs(ServerPlayer p) {
        return List.of(setUp(), fight(p), crown(p), travel(p), town(p), give(), time(), show(p));
    }

    /** What is wanted in any test, along the bottom of the menu. */
    static List<Button> always(ServerPlayer p) {
        return List.of(toggle("God mode", "test god", "Nothing hurts you or the ship you ride. Again to stop", TestTools.god(p)), stay("Heal all", "test heal", "You and your companions"),
                stay("Night", "test night", "Moves on to tonight. Meals and jobs all happen"), stay("Next dawn", "test dawn", "Moves on to tomorrow morning. Meals and jobs all happen"),
                stay("Finish builds", "finish", "Everything being built within 64 blocks"), stay("Clean up", "test clear", "Removes what this menu spawned and calls off every raid"));
    }

    /** Shortcuts with nothing to see behind the menu. */
    private static final Set<String> STAYS = Set.of("test god", "test egg", "test egg lightning", "test heal", "test town stock", "finish", "test clear", "dna add 1000", "test food 200", "test food 0",
            "stock food 500", "test clocks full", "test clocks empty", "test born land", "test born water", "test born underground", "space energy 99", "space unlock", "test apex companions", "space galaxy reveal 60");

    private static List<Guide> guides(ServerPlayer p) {
        List<Guide> out = new ArrayList<>();
        for (TestGuides.Guide g : TestGuides.ALL) {
            Button fresh = sure("Start as a new player", "test try " + g.id() + " fresh", "Forgets your progress, then sets it up. Items and buildings stay");
            // A test of a beginning that is behind the player can only be started that way.
            List<Button> buttons = new ArrayList<>(EarlyTests.needsFresh(p, g.id()) ? List.of(fresh) : List.of(go("Start this test", "test try " + g.id(), "Gives you all it needs and takes you there"), fresh));
            Set<String> below = always(p).stream().map(Button::label).collect(java.util.stream.Collectors.toSet()); // those are there anyway
            for (TestGuides.Shortcut s : g.shortcuts()) if (!below.contains(s.label())) buttons.add(STAYS.contains(s.command()) ? stay(s.label(), s.command(), s.tip()) : go(s.label(), s.command(), s.tip()));
            out.add(new Guide(g.id(), g.title(), g.group(), List.of(g.what(), g.setup()), g.steps().stream().map(x -> new Step(x.action(), x.expect())).toList(), buttons));
        }
        return out;
    }

    private static Tab setUp() {
        List<Button> jump = new ArrayList<>(), fresh = new ArrayList<>();
        String[][] all = {
                {"Tide Pool", "tide_pool", "A new Spawnling in the water"},
                {"Creature", "creature", "Hatched on land, with a Nest to place"},
                {"Nest", "nest", "A stocked level 3 Nest with creatures living in it"},
                {"Tribe", "tribe", "A tribe founded at a Totem beside you"},
                {"Town", "civilization", "A tribe and a town beside you"},
                {"Space", "space", "A town, a Launch Pad and a ship with a full tank"}};
        for (String[] s : all) {
            jump.add(go(s[0], "test stage " + s[1], s[2]));
            fresh.add(sure(s[0], "test stage " + s[1] + " fresh", "Starts you over, then: " + s[2].substring(0, 1).toLowerCase(java.util.Locale.ROOT) + s[2].substring(1)));
        }
        List<Button> level = new ArrayList<>();
        for (int i = 1; i <= 5; i++) level.add(stay("Level " + i, "test level " + i, "Raises your evolution level (it can't go down)"));
        List<Button> nests = new ArrayList<>();
        for (int i = 1; i <= 5; i++) nests.add(go("Level " + i, "test nest " + i, "Your nearest Nest, or a new one, at this level: food, beds and creatures"));
        return new Tab("Jump to a stage", List.of(new Section("From where you are, ahead", jump), new Section("As a new player (forgets your progress)", fresh), new Section("Evolution level", level),
                new Section("Ready Nest here", nests),
                new Section("Your species is born to", List.of(stay("Land", "test born land", "Lungs. Water is hard on it"), stay("Sea", "test born water", "Gills. Dry land is hard on it"),
                        stay("Caves", "test born underground", "Lungs, and eyes for the dark. Daylight is hard on it"))),
                new Section("Breath and wet", List.of(stay("Fill", "test clocks full", "You and your pack have all your time"), stay("Empty", "test clocks empty", "You and your pack have none left. It only shows where a clock runs"))),
                new Section("Its food", List.of(stay("Full", "test food 200", "200 food"), stay("Low", "test food 5", "5 food, so the next dawn is short"), stay("Empty", "test food 0", "No food"))),
                new Section("Back to the very start", List.of(sure("Start over", "test reset", "Forgets all progress and companions. Items and buildings stay")))));
    }

    private static Tab town(ServerPlayer p) {
        List<Button> sizes = new ArrayList<>(), cities = new ArrayList<>(), bars = new ArrayList<>();
        for (String s : CivTests.SIZES) sizes.add(go(title(s), "test town size " + s, "Your town, or a new one, at this size: level, buildings and citizens"));
        List<RivalCity> known = CivTests.cities(p, 4);
        for (RivalCity c : known) {
            cities.add(stay(c.name() + " +", "relation 50 " + c.name(), "Relation with " + c.name() + " to 50: friendly"));
            cities.add(stay(c.name() + " -", "relation -50 " + c.name(), "Relation with " + c.name() + " to -50: hostile"));
        }
        for (RivalCity c : known.subList(0, Math.min(1, known.size()))) for (Bar b : Bar.values()) {
            String id = b.displayName.toLowerCase(java.util.Locale.ROOT);
            bars.add(stay(b.displayName + " low", "bar " + id + " 10 " + c.name(), b.displayName + " of " + c.name() + " to 10"));
            bars.add(stay(b.displayName + " high", "bar " + id + " 90 " + c.name(), b.displayName + " of " + c.name() + " to 90"));
        }
        return new Tab("Change your town", List.of(
                new Section("Town size", sizes),
                new Section("Help it along", List.of(stay("Fill the stores", "test town stock", "Food, materials and money"),
                        stay("Newcomers arrive", "test town arrive", "Those the next dawn would bring come now"), stay("Camp ready", "test town camp", "Everything at your siege camp is finished"),
                        go("Visitors", "summon visitor", "Visitors come to your town"))),
                new Section("How cities see you", cities),
                new Section(known.isEmpty() ? "City bars" : "Bars of " + known.get(0).name(), bars)));
    }

    private static Tab give() {
        List<Button> ranks = new ArrayList<>(), badges = new ArrayList<>();
        for (int i : new int[]{3, 6, 10}) ranks.add(stay("Rank " + i, "test rank " + i, "Raises your Voyage rank (it can't go down)"));
        for (int i = 1; i <= Badges.TIERS; i++) badges.add(stay("All, tier " + i, "test badge all " + i, "Earns every badge to this tier, with its DNA"));
        badges.add(type("One badge...", "test badge", "Type the badge, then a tier from 1 to 3"));
        return new Tab("Give me things", List.of(
                new Section("DNA and parts", List.of(stay("100 DNA", "dna add 100", "Spendable DNA"), stay("1,000 DNA", "dna add 1000", "Spendable DNA"), stay("All parts", "unlock all", "Unlocks every part"),
                        type("One part...", "unlock", "Type the part"), type("Grow a part...", "grow", "Adds a part to your body now"), go("Body editor", "edit", "Opens your editor anywhere"))),
                new Section("Money", List.of(stay("5,000", "money give 5000", "Into your purse"), stay("50,000", "money give 50000", "Into your purse"))),
                new Section("Companions", List.of(stay("Starter", "spawn starter", "A tame creature"), stay("Biped", "spawn biped", "A tame creature"), stay("Hexapod", "spawn hexapod", "A tame creature"),
                        stay("Crawler", "spawn crawler", "A tame creature"))),
                new Section("Stores", List.of(stay("Food", "stock food 500", "Tribe or town food"), stay("Materials", "stock materials 500", "Town materials"), stay("Wealth", "stock wealth 500", "Town money, 50 each"),
                        stay("Fuel", "stock fuel 500", "Town fuel"))),
                new Section("Ship", List.of(stay("Full tank", "space energy 99", "Fills your ship"), stay("All drives", "space unlock", "The Far and Deep drives, the Ark and the Ward shield"),
                        stay("Waymarks", "space waymarks", "Every planet's mark"), stay("Chart stars", "space galaxy reveal 60", "Every star within 60"),
                        type("Spice...", "space spice give", "Type the spice and how many"))),
                new Section("Voyage ranks", ranks), new Section("Voyage badges", badges),
                new Section("Any item", List.of(new Button("Item...", "give @s primordia:", "Type the item", Kind.TYPE, false)))));
    }

    private static Tab fight(ServerPlayer p) {
        List<Button> bosses = new ArrayList<>(), war = new ArrayList<>(), ships = new ArrayList<>();
        for (String b : TestTools.bosses().keySet())
            bosses.add(go(title(b), "test boss " + b, b.equals("alpha") ? "A herd's leader from this biome" : b.equals("giant") ? "A roaming giant, a drifting one if you swim, or a burrowing one in a cave" : b.equals("reef") ? "The apex of the open sea: be in deep water" : b.equals("caves") ? "The apex of the caves: be in a high hall" : "The apex of " + title(b)));
        int n = 0;
        for (Map.Entry<String, String> e : SpaceTests.empires(p.server).entrySet()) {
            if (n++ >= 12) break;
            // Without "the" the longer names fit their button; the tip has the whole name.
            String name = e.getValue().replaceFirst("^the ", "");
            war.add(go(name, "test war " + e.getKey(), "War with " + e.getValue() + ", and their war party now"));
            ships.add(go(name, "space empire ship \"" + e.getKey() + "\"", "A ship of " + e.getValue() + " flies with you"));
        }
        List<Button> apexes = new ArrayList<>(), with = new ArrayList<>(), asked = new ArrayList<>();
        for (dev.primordia.neoforge.progress.ApexDesigns.Lair l : dev.primordia.neoforge.progress.ApexDesigns.Lair.values())
            apexes.add(go(title(l.name().toLowerCase(java.util.Locale.ROOT)), "test apex " + l.name().toLowerCase(java.util.Locale.ROOT), "Fight " + TestFights.name(p, l) + ". Nothing counts, and you come back as you went"));
        with.add(toggle("Companions", "test apex companions", "Those near each player come, or some are lent. Off: no companions", TestFights.pack(p)));
        p.server.getPlayerList().getPlayers().stream().filter(o -> o != p).limit(60).forEach(o -> with.add(toggle(o.getGameProfile().getName(), "test apex invite " + o.getGameProfile().getName(),
                "Asked along when you pick an apex. Up to three players", TestFights.asks(p, o))));
        if (TestFights.waiting(p)) {
            asked.add(go("Start now", "test apex now", "Goes with those who said yes"));
            asked.add(stay("Call it off", "test apex off", "Nobody goes"));
        }
        return new Tab("Bosses and raids", List.of(
                new Section("Fight an apex in its own arena", apexes), new Section("Who comes with you there (none lit: alone)", with), new Section("Waiting for answers", asked),
                new Section("Bosses, right here", bosses),
                new Section("Places below", EarlyTests.FINDS.stream().map(f -> go(title(f.replace('_', ' ')), "test find " + f,
                        dev.primordia.core.home.HomeFinds.Kind.of(f).filter(k -> k.layer == dev.primordia.core.home.HomeFinds.Layer.SEA).isPresent() ? "Be over deep water" : "In the rock under you")).toList()),
                new Section("Raids on you", List.of(go("Nest raid", "test raid nest", "Wild creatures come for your Nest's food"), go("Tribe raid", "test raid tribe", "A rival tribe comes to your village"),
                        go("Prowlers", "test raid prowlers", "Three wild creatures are after your Totem's food"), go("Town raid", "test raid town", "A rival city comes by night"),
                        go("Colony raid", "space climate threat raid", "Stand by your colony"), go("Colony blight", "space climate threat blight", "Stand by your colony"))),
                new Section("In space", List.of(go("Two Corsairs", "space corsairs 2", "Be in your ship"), go("Five Corsairs", "space corsairs 5", "Be in your ship"), go("Gloam cordon", "space empire cordon", "Needs a town"))),
                new Section("War with an empire, and its war party here", war), new Section("An empire's ship at your side", ships)));
    }

    private static Tab crown(ServerPlayer p) {
        List<Button> friend = new ArrayList<>(), beaten = new ArrayList<>();
        List<ApexMove> has = ApexPowers.earned(p);
        for (ApexMove m : ApexMove.values())
            (m.helpful ? friend : beaten).add(toggle(title(m.id()), "test moves " + m.id(), ApexTests.land(m) + " apex. " + net.minecraft.network.chat.Component.translatable("primordia.ui.apex_move." + m.id() + ".does").getString(), has.contains(m)));
        return new Tab("King and apex moves", List.of(
                new Section("King of creatures", List.of(
                        toggle("By friendship", "test king friend", "King, and any apex you haven't met is befriended", ApexTests.wears(p, "friend")),
                        toggle("By force", "test king beaten", "King, and any apex you haven't met is defeated", ApexTests.wears(p, "beaten")),
                        toggle("By both", "test king both", "King, and apexes you haven't met are half and half", ApexTests.wears(p, "both")),
                        stay("Not king", "test king off", "Takes the crown away. Your moves stay"))),
                new Section("All moves at once", List.of(stay("All befriended", "test moves friend", "Every apex befriended, instead of what you have"),
                        stay("All defeated", "test moves beaten", "Every apex defeated, instead of what you have"), stay("No moves", "test moves none", "Takes every move away"))),
                new Section("From an apex befriended", friend), new Section("From an apex defeated", beaten)));
    }

    private static Tab travel(ServerPlayer p) {
        List<Button> planets = new ArrayList<>(List.of(go("Home", "space tp home", "Your Launch Pad's world")));
        SpaceTests.planets().forEach((id, name) -> planets.add(go(name, "space tp " + id, "Brings your ship if you are piloting it")));
        List<Button> made = new ArrayList<>(), stars = new ArrayList<>();
        for (Star s : SpaceTests.near(p, 12)) {
            int worlds = dev.primordia.core.galaxy.StarSystem.of(s).worlds().size();
            stars.add(go(s.name(), "test star " + s.address(), "Takes the ship you pilot there: " + s.kind().id + ", planets and moons " + worlds));
            for (int i = 0; i < Math.min(2, worlds); i++)
                made.add(go(StarPlanets.name(s, i), "test land " + (i + 1) + " " + s.address(), "Planet " + (i + 1) + " of " + worlds + ". The first visit takes a few seconds"));
        }
        made.add(type("Any planet...", "test land", "Type the planet's number, then the star's name or number"));
        stars.add(type("Any star...", "test star", "Type the star's name or number"));
        List<Button> events = new ArrayList<>();
        for (var v : dev.primordia.core.voyage.VoidRules.Event.values()) events.add(go(title(v.id), "space event " + v.id, "Starts where you are"));
        List<Button> own = List.of(go("My town", "test go hall", "Your Town Hall"), go("My ship", "test go ship", "Your Launch Pad, with your ship on it and a full tank"),
                go("Nearest city", "test go city", "It is built whole if it isn't yet, which takes a while"), go("Another city", "test go sister", "One under the ruler of another city"),
                go("War Banner", "test go banner", "Your siege camp"), go("Atlas", "test town atlas", "Opens your map of cities"),
                go("Start valley", "test go valley", "The ledge this world began on, before dawn. Only in a world made since start valleys"), go("Hail an empire", "test go empire", "The first empire on the line"));
        return new Tab("Go somewhere", List.of(new Section("On your own world", own),
                new Section("An empire's headquarters (with your ship)", List.of(go("A station", "test go hq_station", "Beside the nearest one, at the helm. That empire likes you after"),
                        go("A city", "test go hq_city", "Over the nearest one, at the helm. That empire likes you after"))),
                new Section("Story planets", planets), new Section("Generated planets near you", made), new Section("Stars near you (in your ship)", stars),
                new Section("Space events", events)));
    }

    private static Tab time() {
        List<Button> climate = new ArrayList<>();
        String[] names = {"Barren", "Sheltered", "Settled", "Living"};
        for (int i = 0; i < 4; i++) climate.add(stay(names[i], "test climate " + i, "Brings the planet you are on to level " + i));
        return new Tab("Time and weather", List.of(
                new Section("Move time on (dawns, meals and jobs all happen)", List.of(stay("5 days", "days 5", "Five dawns"), stay("20 days", "days 20", "Twenty dawns"))),
                new Section("Weather", List.of(new Button("Clear", "weather clear", "", Kind.STAY, false), new Button("Rain", "weather rain", "", Kind.STAY, false), new Button("Thunder", "weather thunder", "", Kind.STAY, false))),
                new Section("Climate of the planet you are on", climate),
                new Section("Its days", List.of(stay("1 dawn", "space climate dawn 1", "For this planet and its colonies only"), stay("5 dawns", "space climate dawn 5", "For this planet and its colonies only"),
                        stay("Read it", "space climate show", "In chat")))));
    }

    private static Tab show(ServerPlayer p) {
        Set<String> on = DebugTools.showing(p);
        return new Tab("Numbers on screen", List.of(
                new Section("Top right, while you play", List.of(
                        toggle("Bosses", "test show boss", "Health, who it is after, who is fighting it and the damage they did", on.contains(TestOverlay.BOSS)),
                        toggle("Companions", "test show pack", "Health, attack, armour, bond and skill", on.contains(TestOverlay.PACK)),
                        toggle("Nest needs", "test show nest", "Food, beds, safety, roles and the next level's goals", on.contains(TestOverlay.NEST)),
                        toggle("World", "test show world", "Stage, tribe, town, and what you look at", on.contains(TestOverlay.WORLD)),
                        stay("All off", "test show off", "Hides the overlay"))),
                new Section("Your test", List.of(toggle("Its step", "test show guide", "What to do now, top right", on.contains(TestOverlay.GUIDE)))),
                new Section("In chat", List.of(go("Inspect", "inspect", "Everything about what you look at"), go("Bug report", "report", "Writes a file with what you marked as broken, and everything about where you are"), go("Space tests", "space help", "Every space test command"),
                        go("All commands", "help", "Every test command")))));
    }

    /** soul_sand to Soul Sand. */
    private static String title(String id) {
        StringBuilder b = new StringBuilder();
        for (String w : id.split("_")) b.append(b.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return b.toString();
    }
}
