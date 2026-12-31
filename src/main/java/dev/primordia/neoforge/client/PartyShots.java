package dev.primordia.neoforge.client;

import dev.primordia.neoforge.network.HeroPickPayload;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.weapon.CarvingRules;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.tribe.KinStory;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.network.HeroPayload;
import dev.primordia.neoforge.network.PartyPayload;
import dev.primordia.neoforge.network.RecruitsPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** {@code -Pshots=party}: the Party and Recruits screens with made-up troops in them, at the usual size and at the smallest. */
final class PartyShots {
    private PartyShots() {}

    private static volatile List<Genome> bodies;

    /** Works out the species the made-up troops are of. */
    static void bodies(Minecraft mc) {
        mc.getSingleplayerServer().execute(() -> {
            ServerLevel level = mc.getSingleplayerServer().overworld();
            bodies = List.of(people(level, Biomes.DESERT, 11), people(level, Biomes.SWAMP, 5), people(level, Biomes.SAVANNA, 23), people(level, Biomes.DESERT, 42), people(level, Biomes.DESERT, 77));
        });
    }

    /** The Party screen in a city the town holds: just taken, or some days later. */
    static PartyPayload held(boolean beaten) {
        Roster city = new Roster(List.of(stack(2, "grass_levy", 9, 3, 0.2), stack(2, Troop.byId("grass_levy").orElseThrow().next().getFirst().id(), 5, 1, 0.4)));
        PartyPayload m = party("", true);
        return new PartyPayload(true, m.town(), "", m.party(), city, m.state(), m.numbers(), true, true, m.steps(), m.bodies(), m.heroes(), List.of(), m.held(), Captives.NONE, "",
                new PartyPayload.Post("Frostgate", beaten, 600, beaten ? 7 : 16), dev.primordia.neoforge.network.PartyActionPayload.GARRISON, java.util.Optional.empty());
    }

    /** One client tick in the world. True once all of them are taken. */
    static boolean run(Minecraft mc, int tick) {
        if (tick == 20) bodies(mc);
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        mc.getToasts().clear();
        switch (tick) {
            case 40 -> size(mc, 1600, 960, 4);
            case 60 -> PartyScreen.forShots(party("", true));
            case 100 -> DevShots.shot(mc, "party-1-home");
            case 105 -> {
                hover(mc, 0.95, 0.18);
            }
            case 120 -> DevShots.shot(mc, "party-2-morale");
            case 125 -> hover(mc, 0.35, 0.55);
            case 140 -> DevShots.shot(mc, "party-3-row");
            case 145 -> PartyScreen.forShots(party("not_home", true));
            case 160 -> DevShots.shot(mc, "party-4-away");
            case 165 -> RecruitsScreen.forShots(recruits(), 0);
            case 185 -> DevShots.shot(mc, "recruits-1");
            case 190 -> RecruitsScreen.forShots(recruits(), 3);
            case 210 -> DevShots.shot(mc, "recruits-2-cart");
            case 215 -> hover(mc, 0.33, 0.27);
            case 230 -> DevShots.shot(mc, "recruits-3-hover");
            case 235 -> {
                size(mc, 1280, 960, 4);
                PartyScreen.forShots(party("", true));
            }
            case 260 -> DevShots.shot(mc, "party-5-small");
            case 265 -> RecruitsScreen.forShots(recruits(), 3);
            case 285 -> DevShots.shot(mc, "recruits-4-small");
            case 286 -> {
                PartyScreen.forShots(party("", true));
                HeroScreen.forShots(hero(HeroPayload.About.HERO), null);
            }
            case 288 -> DevShots.shot(mc, "hero-1-small");
            case 290 -> TroopScreen.open(Troop.byId("hornguard").orElseThrow(), bodies.get(0), 0xC4622D);
            case 310 -> DevShots.shot(mc, "troop-1-small");
            case 315 -> {
                size(mc, 1600, 960, 4);
                TroopScreen.open(Troop.byId("sun_gorer").orElseThrow(), bodies.get(0), 0xC4622D);
            }
            case 340 -> DevShots.shot(mc, "troop-2");
            case 345 -> PartyScreen.forShots(party("", true), true);
            case 365 -> DevShots.shot(mc, "captives-1-home");
            case 368 -> hover(mc, 0.62, 0.55);
            case 372 -> hover(mc, 0.65, 0.55);
            case 385 -> DevShots.shot(mc, "captives-2-row");
            case 388 -> PartyScreen.forShots(party("not_home", true), true);
            case 405 -> DevShots.shot(mc, "captives-3-away");
            case 408 -> PartyScreen.forShots(party("ransom", true), true);
            case 425 -> DevShots.shot(mc, "captives-4-sell");
            case 475 -> {
                size(mc, 1280, 960, 4);
                PartyScreen.forShots(party("", true), true);
            }
            case 495 -> DevShots.shot(mc, "captives-5-small");
            case 500 -> size(mc, 1600, 960, 4);
            case 505 -> {
                PartyScreen.forShots(party("", true));
                HeroScreen.forShots(hero(HeroPayload.About.HERO), null);
            }
            case 525 -> DevShots.shot(mc, "hero-2");
            case 530 -> HeroScreen.forShots(hero(HeroPayload.About.HERO), Skill.LEADING);
            case 550 -> DevShots.shot(mc, "hero-3-talents");
            case 555 -> hire(mc, true);
            case 575 -> DevShots.shot(mc, "hero-4-hire");
            case 580 -> {
                PartyScreen.forShots(party("", true));
                HeroScreen.forShotsStory(hero(HeroPayload.About.HERO));
            }
            case 600 -> DevShots.shot(mc, "hero-5-story");
            case 605 -> arm(mc);
            case 625 -> DevShots.shot(mc, "party-6-weapons");
            case 630 -> {
                size(mc, 1280, 960, 4);
                arm(mc);
            }
            case 650 -> DevShots.shot(mc, "party-7-weapons-small");
            case 655 -> pick(mc, false);
            case 690 -> DevShots.shot(mc, "pick-1-governor-small");
            case 695 -> pick(mc, true);
            case 730 -> DevShots.shot(mc, "pick-2-duty-small");
            case 735 -> {
                size(mc, 1600, 960, 4);
                pick(mc, false);
            }
            case 770 -> DevShots.shot(mc, "pick-3-governor");
            case 775 -> pick(mc, true);
            case 810 -> DevShots.shot(mc, "pick-4-duty");
            case 815 -> PartyGoodsScreen.forShots(goods(false), false);
            case 845 -> DevShots.shot(mc, "goods-1");
            case 850 -> PartyGoodsScreen.forShots(goods(false), true);
            case 851 -> hover(mc, 0.95, 0.09);
            case 870 -> DevShots.shot(mc, "goods-2-carriers");
            case 875 -> {
                size(mc, 1280, 960, 4);
                PartyGoodsScreen.forShots(goods(true), false);
            }
            case 895 -> DevShots.shot(mc, "goods-3-small-too-much");
            case 900 -> hire(mc, false);
            case 935 -> DevShots.shot(mc, "hero-6-hire-small");
            case 940 -> sending(mc);
            case 975 -> DevShots.shot(mc, "pick-5-send-small");
            case 980 -> {
                size(mc, 1600, 960, 4);
                sending(mc);
            }
            case 1015 -> DevShots.shot(mc, "pick-6-send");
            case 1020 -> settingOut(mc);
            case 1055 -> DevShots.shot(mc, "pick-7-party");
            case 1060 -> {
                size(mc, 1280, 960, 4);
                settingOut(mc);
            }
            case 1095 -> DevShots.shot(mc, "pick-8-party-small");
            default -> {}
        }
        return tick > 1110;
    }

    /** A party's goods, with more than it can carry or a little less. */
    private static dev.primordia.neoforge.network.PartyGoodsPayload goods(boolean over) {
        var what = new Object[][]{{"cobblestone", 704, 64}, {"oak_log", 320, 64}, {"wheat", 320, 64}, {"raw_copper", 288, 64}, {"iron_ingot", over ? 2256 : 256, 64}, {"coal", 192, 64}, {"brick", 160, 64}, {"cooked_beef", 128, 64},
                {"arrow", 128, 64}, {"white_wool", 96, 64}, {"leather", 64, 64}, {"glass", 64, 64}, {"amethyst_shard", 48, 64}, {"string", 40, 64}, {"emerald", 22, 64}, {"torch", 12, 64}, {"diamond", 9, 64}, {"ender_pearl", 5, 16}, {"iron_pickaxe", 1, 1}, {"bow", 1, 1}};
        List<dev.primordia.neoforge.network.PartyGoodsPayload.Row> rows = new ArrayList<>();
        long load = 0;
        for (Object[] w : what) {
            long n = (int) w[1], each = dev.primordia.core.civ.war.CarryRules.weight(1, (int) w[2]);
            load += n * each;
            rows.add(new dev.primordia.neoforge.network.PartyGoodsPayload.Row(rows.size() + 1, new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                    net.minecraft.resources.ResourceLocation.withDefaultNamespace((String) w[0]))), n, rows.size() % 5 == 4, each, 0));
        }
        long one = dev.primordia.core.civ.war.CarryRules.STACK;
        var lines = List.of(new dev.primordia.neoforge.civ.war.PartyGoods.Line("troops", "", 38, false, 38 * one, 0), new dev.primordia.neoforge.civ.war.PartyGoods.Line("minecraft:donkey", "", 2, true, 10 * one, 0),
                new dev.primordia.neoforge.civ.war.PartyGoods.Line("hero", "Grum", 1, true, 5 * one, 0), new dev.primordia.neoforge.civ.war.PartyGoods.Line("hero", "Vessa", 1, false, one, 0),
                new dev.primordia.neoforge.civ.war.PartyGoods.Line("you", "", 1, false, one, 0));
        double pace = dev.primordia.core.civ.war.CarryRules.pace(load, 55 * one, 0);
        return new dev.primordia.neoforge.network.PartyGoodsPayload(0, true, rows, List.of(), new dev.primordia.neoforge.network.PartyGoodsPayload.Head(dev.primordia.neoforge.civ.war.PartyGoods.Where.WITH,
                load, 55 * one, 112, (int) Math.round(1000 * pace), lines, 1), bodies);
    }

    /** A duty for a hero, with several roads to patrol, or who governs the town: one does, one can't and two could. */
    private static void pick(Minecraft mc, boolean talk) {
        mc.setScreen(null);
        List<HeroPickPayload.Who> who = new ArrayList<>();
        List<HeroPickPayload.Row> rows = new ArrayList<>();
        String[] names = {"Vessa", "Loox", "Yuk", "Dop"};
        for (int i = 0; i < (talk ? 1 : 4); i++) who.add(new HeroPickPayload.Who(new UUID(7, i), names[i], java.util.Optional.of(bodies.get(i + 1)), true));
        UUID hero = who.getFirst().id();
        if (talk) {
            rows.add(row(hero, "follow", "follow", "follow", "", "follow.more", true, true));
            rows.add(row(hero, "place", "place", "place", "", "place.more", true, false));
            for (String town : List.of("Redcrag", "Brabo", "Dunhollow")) rows.add(row(hero, "patrol:" + town, "patrol", "patrol", town, "patrol.more", true, false));
            rows.add(row(hero, "troops", "troops", "troops", "", "stop.too_far", false, false));
            rows.add(row(hero, "home", "home", "home", "", "home.more", true, false));
        } else for (int i = 0; i < 4; i++) {
            Component name = Component.literal(names[i]), stop = Notify.text("civ.heroes.duty.stop.caravan");
            rows.add(i == 1 ? new HeroPickPayload.Row(who.get(i).id(), "relieve", "relieve", name, Notify.text("civ.heroes.duty.governs_now"), Notify.text("civ.heroes.duty.relieve"), true, true)
                    : new HeroPickPayload.Row(who.get(i).id(), "govern", "govern", name, i == 2 ? stop : Notify.text("civ.heroes.duty.governs_town", 3 + i, 12), i == 2 ? stop : Notify.text("civ.heroes.duty.governs_town.more", 170, 3 + i, 12), i != 2, false));
        }
        HeroPickScreen.forShots(new HeroPickPayload(talk, talk ? Notify.text("civ.heroes.duty.title", names[0]) : Notify.text("civ.heroes.duty.governor", "Mossback"),
                talk ? Component.translatable("primordia.ui.hero.task.with") : Notify.text("civ.heroes.duty.governor.how"), rows, who, java.util.Optional.empty(), 0xC4622D));
        if (talk && mc.screen instanceof HeroDutyScreen s) s.press("patrol:Brabo");
    }

    /** A hero who sets out with soldiers from home, with several places to go. */
    private static void settingOut(Minecraft mc) {
        mc.setScreen(null);
        UUID hero = new UUID(7, 0);
        List<HeroPickPayload.Row> rows = new ArrayList<>();
        rows.add(row(hero, "send:" + new UUID(1, 1), "send", "send", "Fenwick", "send.more", true, false));
        rows.add(row(hero, "lead", "lead", "lead", "", "lead.more", true, false));
        rows.add(row(hero, "lead:0:guard:1,1", "lead", "guard_town", "Fenwick", "guard_town.more", true, false));
        rows.add(row(hero, "lead:0:place", "lead", "place", "", "place.more", true, false));
        for (String town : List.of("Holm", "Brabo", "Dunhollow")) rows.add(row(hero, "lead:0:patrol:" + town, "lead", "patrol", town, "patrol.more", true, false));
        rows.add(row(hero, "route", "route", "route", "", "route.more", false, false));
        HeroPickScreen.forShots(new HeroPickPayload(true, Notify.text("civ.heroes.duty.title", "Vessa"), Component.translatable("primordia.ui.hero.task.with"), rows,
                List.of(new HeroPickPayload.Who(hero, "Vessa", java.util.Optional.of(bodies.get(1)), true)), java.util.Optional.empty(), 0xC4622D, java.util.Optional.empty(), java.util.Optional.of(new HeroPickPayload.Home(24, 16, 300, List.of(bodies.get(0), bodies.get(2))))));
        if (mc.screen instanceof HeroDutyScreen s) s.press("lead:0:guard:1,1");
    }

    /** Who goes to a city the town holds that a rival is buying: two could, one is hurt and one governs. */
    private static void sending(Minecraft mc) {
        mc.setScreen(null);
        List<HeroPickPayload.Who> who = new ArrayList<>();
        List<HeroPickPayload.Row> rows = new ArrayList<>();
        String[] names = {"Vessa", "Loox", "Yuk", "Dop"}, ways = {"trade", "perform", "keep", "govern"}, bars = {"Trade", "Influence", "", ""};
        for (int i = 0; i < 4; i++) who.add(new HeroPickPayload.Who(new UUID(7, i), names[i], java.util.Optional.of(bodies.get(i + 1)), true));
        List<HeroPickPayload.Way> cards = new ArrayList<>();
        for (int k = 0; k < 4; k++) {
            boolean lead = k != 1;
            cards.add(new HeroPickPayload.Way(ways[k], lead ? Notify.text("civ.heroes.send." + ways[k] + ".under", 3) : Notify.text("civ.heroes.duty.stop.no_lead")));
            for (int i = 0; i < 4; i++) {
                String stop = i == 2 ? "hurt" : i == 3 ? "governs" : lead ? "" : "no_lead";
                Component why = Notify.text("civ.heroes.duty.stop." + stop), brief = k == 0 ? Notify.text("civ.heroes.send.less", bars[k], 14 - 4 * i) : k == 2 ? Notify.text("civ.heroes.send.keep.brief", 5 + i) : Notify.text("civ.heroes.duty.governs", 2, 12);
                Component more = Component.empty().append(Notify.text("civ.heroes.send.trade.back", names[i], 3, "Redcrag", 70, 28 + 12 * i)).append("\n").append(Notify.text("civ.heroes.send.uses", 16, "Wheat", "100"));
                rows.add(new HeroPickPayload.Row(who.get(i).id(), ways[k] + ":" + new UUID(1, 1), ways[k], Component.literal(names[i]), stop.isEmpty() ? brief : why, stop.isEmpty() ? more : why, stop.isEmpty(), false));
            }
        }
        var leads = List.of(new dev.primordia.core.civ.rival.AtlasRace.Lead(dev.primordia.core.civ.rival.Bar.TRADE, 70, "Redcrag", 0xD85A9C, false));
        HeroPickScreen.forShots(new HeroPickPayload(false, Notify.text("civ.heroes.duty.helper", "Fenwick"), Notify.text("civ.heroes.send.back", "Redcrag"), rows, who, java.util.Optional.empty(), 0xE0B030, java.util.Optional.of(new HeroPickPayload.City(cards, leads)), java.util.Optional.empty()));
    }

    private static HeroPickPayload.Row row(UUID hero, String duty, String group, String label, String place, String more, boolean can, boolean now) {
        return new HeroPickPayload.Row(hero, duty, group, Notify.text("civ.heroes.duty." + label, place), Component.literal(place), Notify.text("civ.heroes.duty." + more), can, now);
    }

    /** What to give a stack to learn from: a weapon of each kind, and more than fit. */
    private static void arm(Minecraft mc) {
        var random = new java.util.Random(4);
        List<Weapon> weapons = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            var design = CarvingRules.prize(Piece.Family.values()[i % Piece.Family.values().length], 1 + i / 2, java.util.Set.of(), random);
            weapons.add(new Weapon(new UUID(0, i), design, Quality.values()[i % Quality.values().length], "Redcrag", true, java.util.Optional.empty()));
        }
        PartyScreen.forShots(party("", true));
        mc.setScreen(new ArmScreen(mc.screen, stack(0, "grass_levy", 9, 0, 0.2), weapons, w -> {}));
    }

    static void size(Minecraft mc, int w, int h, int scale) {
        mc.getWindow().setWindowed(w, h);
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
    }

    static void hover(Minecraft mc, double x, double y) {
        org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), mc.getWindow().getScreenWidth() * x, mc.getWindow().getScreenHeight() * y);
    }

    static Genome people(ServerLevel level, ResourceKey<Biome> biome, long seed) {
        return RivalCities.people(level, level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(biome), seed);
    }

    private static Squad stack(int species, String troop, int size, int hurt, double learnt) {
        Troop t = Troop.byId(troop).orElseThrow();
        Squad.Rank rank = Squad.Rank.at(t.tier());
        return new Squad(UUID.randomUUID(), rank, java.util.Optional.of(t), size, Collections.nCopies(hurt, 99L), bodies.get(species).id(), new Claimant(Claimant.SETTLEMENT, UUID.randomUUID()), (int) (rank.lesson() * learnt), 0);
    }

    private static final UUID FOES = UUID.randomUUID();

    private static Squad foes(int species, String troop, int size) {
        Squad s = stack(species, troop, size, 0, 0);
        return new Squad(s.id(), s.rank(), s.troop(), size, List.of(), s.species(), new Claimant(Claimant.CITY, species == 2 ? FOES : UUID.randomUUID()), 0, 0);
    }

    private static PartyPayload party(String apart, boolean marshal) {
        Troop levy = Troop.byId("sand_levy").orElseThrow(), better = levy.next().getFirst(), other = levy.next().getLast(), best = better.next().getFirst();
        Roster mine = new Roster(List.of(stack(0, best.id(), 6, 1, 0.5), stack(0, better.id(), 5, 0, 2.2), stack(0, other.id(), 4, 2, 0.7), stack(1, "marsh_levy", 3, 0, 1.3), stack(2, "grass_levy", 3, 0, 0.2)));
        Roster town = new Roster(List.of(stack(0, other.next().getFirst().id(), 8, 1, 0.3), stack(0, better.id(), 12, 0, 0.6), stack(1, "spitter", 4, 0, 0.1), stack(0, "sand_levy", 7, 0, 3.4)));
        List<PartyPayload.Up> ups = new ArrayList<>();
        for (Roster r : List.of(mine, town)) for (Squad s : r.stacks()) for (Troop to : s.troop().orElseThrow().next())
            ups.add(new PartyPayload.Up(s.species(), s.troop().orElseThrow().id(), to.id(), 50 * to.tier(), to == other ? List.of("barracks") : List.of()));
        var n = new PartyPayload.Numbers(marshal ? 24 : 16, 48, 0, 12, 0, 12, 0, 140, 31, 1240, 5, 0xC4622D, marshal, 2, 0, 0, 16, 1200, 0, 0, 3, 0, 0);
        Captives held = new Captives(new Roster(List.of(foes(2, "grass_levy", 4), foes(1, "spitter", 2))), new Roster(List.of(foes(2, "grass_levy", 2)))),
                jail = new Captives(new Roster(List.of(foes(1, "marsh_levy", 5))), new Roster(List.of(foes(1, "marsh_levy", 1))));
        boolean sells = apart.equals("ransom");
        return new PartyPayload(true, "Saltmere", apart, mine, town, "MARCH", n, true, true, ups, bodies,
                List.of(new PartyPayload.Hero(UUID.randomUUID(), "Rook", bodies.get(0), 0), new PartyPayload.Hero(UUID.randomUUID(), "Vessa", bodies.get(3), 3, "companion", "with", "healing", 183, true)),
                List.of(new PartyPayload.Hero(UUID.randomUUID(), "Orrin", bodies.get(4), 4)), held, apart.isEmpty() ? jail : Captives.NONE, sells ? "Stonewick" : "", PartyPayload.Post.NONE,
                dev.primordia.neoforge.network.PartyActionPayload.GARRISON, java.util.Optional.empty());
    }

    /** Somebody for hire: with room in Storage only, or for more than the fund holds. */
    private static void hire(Minecraft mc, boolean can) {
        mc.setScreen(null);
        Sheet knows = new Sheet(java.util.Map.of(Skill.HEALING, 64.0, Skill.LEADING, 41.0), Sheet.Today.NONE);
        mc.setScreen(new HireScreen(new HeroPayload(new UUID(0, 0), "Vessa", false, HeroPayload.About.HIRE, can ? "" : "poor", java.util.Optional.of(bodies.get(3)), 0xC4622D, "", "Redcrag", 0, 20, 375, knows, Skill.CLAWS,
                List.of(), List.of(), java.util.Optional.of(new HeroPayload.Offer(4, can ? 1240 : 210, can)), new HeroPayload.Heart("kind", 0, "", false)), null));
    }

    private static HeroPayload hero(HeroPayload.About about) {
        Sheet knows = new Sheet(java.util.Map.of(Skill.LEADING, 156.4, Skill.CLAWS, 102.3, Skill.TRADING, 24.8, Skill.HEALING, 183.2, Skill.SCOUTING, 123.6), Sheet.Today.NONE);
        knows = knows.with(java.util.Set.of(dev.primordia.core.skill.Talent.CLEAN_BANDAGES, dev.primordia.core.skill.Talent.WOUND_BINDER));
        return new HeroPayload(UUID.randomUUID(), "Vessa", false, about, "", java.util.Optional.of(bodies.get(3)), 0xC4622D, "with", "", 0, 20, 0, knows, Skill.CLAWS,
                List.of(net.minecraft.world.item.ItemStack.EMPTY, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_CHESTPLATE), net.minecraft.world.item.ItemStack.EMPTY, net.minecraft.world.item.ItemStack.EMPTY),
                List.of(new KinStory.Deed(KinStory.Kind.BEAT_CHIEF, "Ashen Loox Tribe", 41), new KinStory.Deed(KinStory.Kind.WON_BATTLE, "", 58), new KinStory.Deed(KinStory.Kind.GOVERNED, "Saltmere", 63)), java.util.Optional.empty(), about == HeroPayload.About.HERO ? new HeroPayload.Heart("kind", -22, "", false) : HeroPayload.Heart.NONE);
    }

    private static RecruitsPayload recruits() {
        Troop levy = Troop.byId("sand_levy").orElseThrow(), a = levy.next().getFirst(), b = levy.next().getLast(), up = a.next().getFirst();
        UUID s = bodies.get(3).id();
        RecruitsPayload.Slot dawn = new RecruitsPayload.Slot("", s, 0, 0), ten = new RecruitsPayload.Slot("", s, 0, 10), thirty = new RecruitsPayload.Slot("", s, 0, 30);
        return new RecruitsPayload(true, "Dunhollow", "desert", List.of(
                new RecruitsPayload.Voice("0", "Hesta", "elder", bodies.get(3), 34, List.of(offer(levy, s, 25), offer(a, s, 50), offer(levy, s, 25))),
                new RecruitsPayload.Voice("1", "Marro", "captain", bodies.get(4), 12, List.of(offer(up, s, 125), offer(b, s, 50), thirty)),
                new RecruitsPayload.Voice("2", "Illi", "merchant", bodies.get(3), 6, List.of(offer(levy, s, 25), ten, thirty)),
                new RecruitsPayload.Voice("3", "Dov", "priest", bodies.get(4), 41, List.of(dawn, offer(b, s, 50), offer(levy, s, 25)))),
                bodies, party("", true).party(), "Saltmere", new RecruitsPayload.Numbers(24, 0, 1240, 0xC4622D, 0), "", false);
    }

    private static RecruitsPayload.Slot offer(Troop t, UUID species, int price) {
        return new RecruitsPayload.Slot(t.id(), species, price, 0);
    }
}
