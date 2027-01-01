package dev.primordia.neoforge.debug;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.Town;
import dev.primordia.core.debug.TestGuides;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.voyage.Badges;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.TestFights;
import dev.primordia.neoforge.civ.CivTests;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.NestKeeping;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.nest.NestFeatures;
import dev.primordia.neoforge.nest.NestJobs;
import dev.primordia.neoforge.nest.NestLedger;
import dev.primordia.neoforge.nest.NestProgress;
import dev.primordia.neoforge.nest.Raids;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.stage.StageSkip;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tidepool.SpawnlingData;
import dev.primordia.neoforge.tribe.NightProwlers;
import dev.primordia.neoforge.tribe.RivalRaids;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribePaint;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.SpaceTests;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Test menu's commands, {@code /primordia test ...} (permission level 2): ready setups, bosses and raids on
 * demand, going anywhere, moving time, god mode and starting over. {@link TestMenu} puts these and the older test
 * commands ({@link DebugTools}) on buttons. {@code docs/test-tools.md} lists them all: add a line there, in
 * {@link #HELP} and in the menu when adding one. Plain English on purpose, like the rest of the debug tools.
 */
public final class TestTools {
    private TestTools() {}

    /** Entity tag on everything these tools bring in, so {@code test clear} can take it away. */
    public static final String TAG = "primordia_test";
    static final String NEST_STAGE = "nest", SPACE = "space";
    static final List<String> STAGES = List.of(Stage.TIDE_POOL, Stage.CREATURE, NEST_STAGE, Stage.TRIBE, Stage.CIVILIZATION, SPACE);
    static final List<String> RAIDS = List.of("nest", "eggs", "tribe", "learnt", "prowlers", "town");
    static final int RAID_WARNING = 100;
    /** The lands whose apex has an arena. */
    static final List<String> APEXES = java.util.Arrays.stream(ApexDesigns.Lair.values()).map(l -> l.name().toLowerCase(Locale.ROOT)).toList();

    static final List<String[]> HELP = List.of(
            new String[]{"test", "open the Test menu (the U key does the same)"},
            new String[]{"test try <system> [fresh]", "set up a system to try and show its steps; fresh starts you over first"},
            new String[]{"test mark <system> <step> <works|broken>", "note a step for the bug report, as the menu's marks do"},
            new String[]{"test herd", "three wild creatures of one kind in front of you"},
            new String[]{"test work <jaws, mower or tall>", "a body whose moves work on blocks, and a tree, stone and wheat in front of it"},
            new String[]{"test blocks", "dirt, logs, stone, iron ore and gold ore in front of you, to break with your body"},
            new String[]{"test monster <" + String.join("|", EarlyTests.MONSTERS) + ">", "one of Minecraft's monsters ahead of you, or three zombies"},
            new String[]{"test villagers [allied]", "villagers, their bell and an iron golem ahead of you, or the villagers near you Allied with you"},
            new String[]{"test villagers ask <" + String.join("|", EarlyTests.VILLAGER_ASKS) + ">", "villagers who ask you for that"},
            new String[]{"test villagers dusk", "twenty seconds before dusk"},
            new String[]{"test pillagers [allied]", "a captain and three pillagers ahead of you, or pillagers Allied with you"},
            new String[]{"test egg [lightning]", "the nearest egg is a third further along, or lightning strikes beside it"},
            new String[]{"test find <" + String.join("|", EarlyTests.FINDS) + ">", "a find on the sea floor or in the rock under you, or the cave apex's hall"},
            new String[]{"test event <" + String.join("|", EarlyTests.EVENTS) + ">", "one of the wild's events, if the land suits it"},
            new String[]{"test go <hall|city|sister|market|banner|valley|ship|empire|hq_station|hq_city>", "go to your Town Hall, the nearest rival city, another city under its ruler, one that trades, your War Banner, the ledge this world began on or your ship, hail an empire, or fly to the headquarters of one"},
            new String[]{"test born <land|water|underground>", "your species is born to that element"},
            new String[]{"test clocks <full|empty>", "you and your pack have all your breath and wet, or none left"},
            new String[]{"test town size <village|town|city|great_city>", "bring your town, or a new one, to a size: level, buildings and citizens"},
            new String[]{"test hero <make|skill 150|skill 300|down|heal|ask>", "bring a hero to your side, set every skill of your first hero, hurt them for a day, make your hurt companions well, or have your troops ask you something"},
            new String[]{"test town stock", "fill your town's stores and its fund"},
            new String[]{"test town arrive", "families on the road reach your town now"},
            new String[]{"test town atlas", "open your map of cities"},
            new String[]{"test town war_map", "open the war map"},
            new String[]{"test town camp", "finish everything at your siege camp"},
            new String[]{"test stage <stage> [fresh]", "jump to tide_pool, creature, nest, tribe, civilization or space, set up to play; fresh starts you over first"},
            new String[]{"test nest <1-5>", "a stocked Nest of that level here, with beds and creatures living in it"},
            new String[]{"test food <0-200>", "set your nearest Nest's food"},
            new String[]{"test level <1-5>", "raise your evolution level"},
            new String[]{"test rank <1-10>", "raise your Voyage rank"},
            new String[]{"test badge <badge|all> [tier]", "earn a badge (tier 1 to 3)"},
            new String[]{"test boss <boss>", "alpha, giant, or any apex by where it lives"},
            new String[]{"test apex <" + String.join("|", APEXES) + ">", "fight that land's apex in its own arena. Nothing in it counts, and you come back as you went"},
            new String[]{"test apex <companions|invite name|now|off>", "whether companions come to those fights, who else is asked along, start without waiting for answers, or call it off"},
            new String[]{"test moves <friend|beaten|none|move>", "every move an apex teaches when befriended, or when defeated, or none; or one by its name, such as grass_fire (again to take it away)"},
            new String[]{"test king <" + String.join("|", ApexTests.kingWords()) + ">", "be King of creatures with every apex befriended, defeated or half of each, or not be king"},
            new String[]{"test raid <nest|eggs|tribe|learnt|prowlers|town>", "that raid comes now; eggs is a Nest raid with a thief; learnt is a rival tribe beaten twice at a drum"},
            new String[]{"test roam <ally|lord|robbers|caravan|cart|scores|war|peace|enemy|siege|storm|fall|army|join|townwar|offer|hideout|robbed|cleared>", "the nearest city's lord or caravan sets out before you, robbers hide by its road, what the nearest lord weighs, its side goes to war, makes peace, an enemy lord comes, the nearest lord falls, or the nearest city is robbed near or its roads are cleared"},
            new String[]{"test war <empire>", "go to war with an empire and meet its war party now"},
            new String[]{"test land <planet> <star>", "land on a star's generated planet, by its number and the star's name or number"},
            new String[]{"test star <star>", "take the ship you pilot to a star"},
            new String[]{"test climate <0-3>", "bring the planet you are on to a level"},
            new String[]{"test night", "move on to nightfall"},
            new String[]{"test dawn", "move on to the next morning"},
            new String[]{"test god", "take no damage and never get hungry, nor any ship you ride (again to stop)"},
            new String[]{"test heal", "heal, feed and revive you and your companions"},
            new String[]{"test show <guide|boss|pack|nest|world|off>", "turn a part of the overlay on or off"},
            new String[]{"test clear", "remove what these tools spawned and call off every raid and war party"},
            new String[]{"test reset", "start over as a new player; items and buildings stay"},
            new String[]{"test help", "this list"});

    /** Players nothing hurts. */
    private static final ServerScoped<Set<UUID>> GODS = ServerScoped.perPlayer(ConcurrentHashMap::newKeySet); // memory-only: god mode ends when they log out

    /** The system each player is trying, by the id of its guide. */
    private static final ServerScoped<Map<UUID, String>> TRYING = ServerScoped.perPlayer(ConcurrentHashMap::new); // memory-only: the guide on screen

    static void register() {
        TestOverlay.register();
        NeoForge.EVENT_BUS.addListener(TestTools::commands);
        NeoForge.EVENT_BUS.addListener((EntityInvulnerabilityCheckEvent e) -> {
            if (GODS.get().isEmpty() || e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return; // /kill still works
            Entity hurt = e.getEntity();
            if (hurt instanceof ServerPlayer p ? god(p) : hurt.isVehicle() && hurt.getPassengers().stream().anyMatch(r -> r instanceof ServerPlayer p && god(p))) e.setInvulnerable(true);
        });
        WorldClock.everyPlayer(20, p -> {
            if (!god(p)) return;
            if (!p.hasPermissions(2)) GODS.get().remove(p.getUUID()); // lost op
            else p.getFoodData().eat(20, 1);
        });
    }

    static boolean god(ServerPlayer p) {
        return GODS.get().contains(p.getUUID());
    }

    // ---- systems to try -----------------------------------------------------------------------------------------

    static Optional<TestGuides.Guide> trying(ServerPlayer p) {
        return Optional.ofNullable(TRYING.get().get(p.getUUID())).flatMap(TestGuides::byId);
    }

    /** Sets a system up and puts its steps on screen. */
    static String tryOut(ServerPlayer p, String id, boolean fresh) {
        Optional<TestGuides.Guide> g = TestGuides.byId(id);
        if (g.isEmpty()) return SpaceTests.NO + "use one of " + String.join(", ", TestGuides.ALL.stream().map(TestGuides.Guide::id).toList());
        if (fresh) reset(p);
        long from = System.nanoTime();
        dev.primordia.neoforge.civ.field.Fields.leave(p);
        TestFights.leave(p);
        SpaceTests.goHome(p);
        clear(p); // the last test's bosses and raids would join in
        String said = CivTests.setUp(p, id).or(() -> EarlyTests.setUp(p, id)).or(() -> SpaceTests.setUp(p, id)).orElse(SpaceTests.NO + "nothing sets this up yet");
        com.mojang.logging.LogUtils.getLogger().info("Test setup {} at {}: {} ({} ms)", id, p.blockPosition().toShortString(), said, (System.nanoTime() - from) / 1_000_000);
        if (said.startsWith(SpaceTests.NO)) return said;
        TRYING.get().put(p.getUUID(), id);
        if (!DebugTools.showing(p).contains(TestOverlay.GUIDE)) DebugTools.show(p, TestOverlay.GUIDE);
        else DebugTools.overlayTick(p);
        return said + ". What to do is at the top right";
    }

    /** The steps each player marked as broken, for their next bug report. The marks themselves are kept by the player's game. */
    private static final ServerScoped<Map<UUID, java.util.SortedSet<String>>> BROKEN = ServerScoped.perPlayer(ConcurrentHashMap::new); // memory-only: the menu sends them again before a report

    /** Notes a step as broken, or takes the note away. Says nothing when it worked, so the chat stays clear. */
    static String mark(ServerPlayer p, String id, int step, boolean broken) {
        TestGuides.Guide g = TestGuides.byId(id).orElse(null);
        if (g == null || step < 1 || step > g.steps().size()) return SpaceTests.NO + "no such step";
        TestGuides.Step s = g.steps().get(step - 1);
        String line = g.title() + " " + step + ". Did: " + s.action() + " Should happen: " + s.expect();
        var mine = BROKEN.get().computeIfAbsent(p.getUUID(), k -> new java.util.concurrent.ConcurrentSkipListSet<>());
        if (broken) mine.add(line);
        else mine.remove(line);
        return "";
    }

    static List<String> broken(ServerPlayer p) {
        return List.copyOf(BROKEN.get().getOrDefault(p.getUUID(), java.util.Collections.emptySortedSet()));
    }

    // ---- commands -----------------------------------------------------------------------------------------------

    /** What a command does; the answer is shown in chat, in red if it starts with {@link SpaceTests#NO}. */
    private interface Act {
        String run(ServerPlayer p, com.mojang.brigadier.context.CommandContext<CommandSourceStack> c) throws CommandSyntaxException;
    }

    private static com.mojang.brigadier.Command<CommandSourceStack> act(Act a) {
        return c -> {
            String said = a.run(c.getSource().getPlayerOrException(), c);
            if (said.startsWith(SpaceTests.NO)) {
                c.getSource().sendFailure(Component.literal(said));
                return 0;
            }
            if (!said.isEmpty()) c.getSource().sendSuccess(() -> Component.literal(said), false);
            return 1;
        };
    }

    private static LiteralArgumentBuilder<CommandSourceStack> number(String name, int from, int to, java.util.function.BiFunction<ServerPlayer, Integer, String> f) {
        return Commands.literal(name).then(Commands.argument("n", IntegerArgumentType.integer(from, to))
                .executes(act((p, c) -> f.apply(p, IntegerArgumentType.getInteger(c, "n")))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> word(String name, java.util.function.Function<CommandSourceStack, Iterable<String>> options, java.util.function.BiFunction<ServerPlayer, String, String> f) {
        return Commands.literal(name).then(Commands.argument("what", StringArgumentType.greedyString())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(options.apply(c.getSource()), b))
                .executes(act((p, c) -> f.apply(p, StringArgumentType.getString(c, "what").trim()))));
    }

    private static void commands(RegisterCommandsEvent e) {
        var stage = Commands.argument("stage", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(STAGES, b))
                .executes(act((p, c) -> stage(p, StringArgumentType.getString(c, "stage"), false)))
                .then(Commands.literal("fresh").executes(act((p, c) -> stage(p, StringArgumentType.getString(c, "stage"), true))));
        var tryIt = Commands.argument("system", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(TestGuides.ALL.stream().map(TestGuides.Guide::id), b))
                .executes(act((p, c) -> tryOut(p, StringArgumentType.getString(c, "system"), false)))
                .then(Commands.literal("fresh").executes(act((p, c) -> tryOut(p, StringArgumentType.getString(c, "system"), true))));
        var town = Commands.literal("town").then(word("size", s -> CivTests.SIZES, CivTests::size));
        for (String a : CivTests.ACTS) town.then(Commands.literal(a).executes(act((p, c) -> CivTests.act(p, a))));
        var badge = Commands.argument("badge", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.stream.Stream.concat(java.util.stream.Stream.of("all"), Badges.ALL.stream().map(Badges.Badge::id)), b))
                .executes(act((p, c) -> SpaceTests.badge(p, StringArgumentType.getString(c, "badge"), 1)))
                .then(Commands.argument("tier", IntegerArgumentType.integer(1, Badges.TIERS))
                        .executes(act((p, c) -> SpaceTests.badge(p, StringArgumentType.getString(c, "badge"), IntegerArgumentType.getInteger(c, "tier")))));
        var land = Commands.argument("planet", IntegerArgumentType.integer(1, 20)).then(Commands.argument("star", StringArgumentType.greedyString())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(SpaceTests.near(c.getSource().getPlayerOrException(), 20).stream().map(s -> s.name()), b))
                .executes(act((p, c) -> SpaceTests.star(p.server, StringArgumentType.getString(c, "star"))
                        .map(s -> SpaceTests.land(p, s, IntegerArgumentType.getInteger(c, "planet"))).orElse(SpaceTests.NO + "no such star"))));
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2)).then(Commands.literal("test")
                .executes(act((p, c) -> TestMenu.open(p, false)))
                .then(Commands.literal("refresh").executes(act((p, c) -> TestMenu.open(p, true))))
                .then(Commands.literal("help").executes(act((p, c) -> {
                    for (String[] h : HELP) c.getSource().sendSuccess(() -> Component.literal("/primordia " + h[0] + "  " + h[1]), false);
                    return "";
                })))
                .then(Commands.literal("try").then(tryIt))
                .then(Commands.literal("mark").then(Commands.argument("system", StringArgumentType.word()).then(Commands.argument("step", IntegerArgumentType.integer(1, 9))
                        .then(Commands.literal("works").executes(act((p, c) -> mark(p, StringArgumentType.getString(c, "system"), IntegerArgumentType.getInteger(c, "step"), false))))
                        .then(Commands.literal("broken").executes(act((p, c) -> mark(p, StringArgumentType.getString(c, "system"), IntegerArgumentType.getInteger(c, "step"), true)))))))
                .then(Commands.literal("herd").executes(act((p, c) -> EarlyTests.herd(p))))
                .then(Commands.literal("badges").executes(act((p, c) -> EarlyTests.badges(p, 0))))
                .then(Commands.literal("blocks").executes(act((p, c) -> EarlyTests.blocks(p))))
                .then(word("work", s -> EarlyTests.WORKERS, EarlyTests::worker))
                .then(Commands.literal("finds").executes(act((p, c) -> EarlyTests.finds(p))))
                .then(Commands.literal("egg").executes(act((p, c) -> EarlyTests.egg(p, false)))
                        .then(Commands.literal("lightning").executes(act((p, c) -> EarlyTests.egg(p, true)))))
                .then(word("monster", s -> EarlyTests.MONSTERS, EarlyTests::monster))
                .then(Commands.literal("villagers").executes(act((p, c) -> EarlyTests.villagers(p)))
                        .then(Commands.literal("allied").executes(act((p, c) -> EarlyTests.villagersAllied(p))))
                        .then(Commands.literal("dusk").executes(act((p, c) -> EarlyTests.villagersDusk(p))))
                        .then(word("ask", s -> EarlyTests.VILLAGER_ASKS, EarlyTests::villagersAsk)))
                .then(Commands.literal("pillagers").executes(act((p, c) -> EarlyTests.pillagers(p)))
                        .then(Commands.literal("allied").executes(act((p, c) -> EarlyTests.pillagersAllied(p)))))
                .then(word("find", s -> EarlyTests.FINDS, EarlyTests::find))
                .then(word("event", s -> EarlyTests.EVENTS, EarlyTests::event))
                .then(word("go", s -> CivTests.PLACES, CivTests::go))
                .then(town)
                .then(word("skill", s -> dev.primordia.neoforge.skill.SkillTools.WHAT, dev.primordia.neoforge.skill.SkillTools::act))
                .then(word("hero", s -> dev.primordia.neoforge.civ.hero.HeroTools.WHAT, dev.primordia.neoforge.civ.hero.HeroTools::act))
                .then(Commands.literal("stage").then(stage))
                .then(number("nest", 1, NestLevels.MAX, TestTools::nest))
                .then(number("food", 0, NestBlockEntity.FOOD_CAPACITY, (p, n) -> TestOverlay.nearest(p).map(nest -> {
                    nest.setFood(n);
                    return "Your nearest Nest holds " + n + " food";
                }).orElse(SpaceTests.NO + "no Nest of yours is loaded here")))
                .then(number("level", 1, DnaRewards.MAX_LEVEL, TestTools::level))
                .then(number("rank", 1, dev.primordia.core.voyage.Ranks.MAX, SpaceTests::rank))
                .then(Commands.literal("badge").then(badge))
                .then(word("born", s -> List.of("land", "water", "underground"), TestTools::born))
                .then(word("clocks", s -> List.of("full", "empty"), TestTools::clocks))
                .then(word("boss", s -> bosses().keySet(), TestTools::boss))
                .then(word("apex", TestTools::apexWords, TestTools::apex))
                .then(word("moves", s -> ApexTests.moveWords(), ApexTests::moves))
                .then(word("king", s -> ApexTests.kingWords(), ApexTests::king))
                .then(Commands.literal("powers").executes(act((p, c) -> EarlyTests.powers(p))))
                .then(word("raid", s -> RAIDS, TestTools::raid))
                .then(word("roam", s -> CivTests.ROAMS, CivTests::roam))
                .then(word("dealing", s -> dev.primordia.neoforge.civ.rival.Demands.SITUATIONS, TestTools::dealing))
                .then(word("war", s -> SpaceTests.empires(s.getServer()).keySet(), SpaceTests::war))
                .then(Commands.literal("land").then(land))
                .then(word("star", s -> s.getPlayer() == null ? List.of() : SpaceTests.near(s.getPlayer(), 20).stream().map(x -> x.name()).toList(),
                        (p, what) -> SpaceTests.star(p.server, what).map(s -> SpaceTests.orbit(p, s)).orElse(SpaceTests.NO + "no such star")))
                .then(number("climate", 0, 3, SpaceTests::climate))
                .then(Commands.literal("friend").executes(act((p, c) -> friend(p))))
                .then(Commands.literal("night").executes(act((p, c) -> WorldClock.skipToNight(p.server) ? "Night falls" : SpaceTests.NO + "it is night already")))
                .then(Commands.literal("dawn").executes(act((p, c) -> "Morning of day " + WorldClock.skipDays(p.server, 1))))
                .then(Commands.literal("god").executes(act((p, c) -> {
                    boolean on = GODS.get().add(p.getUUID());
                    if (!on) GODS.get().remove(p.getUUID());
                    return "God mode " + (on ? "on" : "off");
                })))
                .then(Commands.literal("heal").executes(act((p, c) -> heal(p))))
                .then(word("show", s -> java.util.stream.Stream.concat(TestOverlay.SECTIONS.stream(), java.util.stream.Stream.of("off")).toList(), TestTools::show))
                .then(Commands.literal("clear").executes(act((p, c) -> clear(p))))
                .then(Commands.literal("reset").executes(act((p, c) -> reset(p))))));
    }

    // ---- stages -------------------------------------------------------------------------------------------------

    static String stage(ServerPlayer p, String to, boolean fresh) {
        if (!STAGES.contains(to)) return SpaceTests.NO + "use one of " + String.join(", ", STAGES);
        if (fresh) reset(p);
        if (to.equals(NEST_STAGE)) return nest(p, 3);
        if (to.equals(SPACE)) return SpaceTests.ready(p) == 1 ? "" : SpaceTests.NO + "space could not be set up here (see above)";
        return StageSkip.run(p, to) == 1 ? "" : SpaceTests.NO + "see the message above your hotbar. To go back a stage, add fresh (or use Start over)";
    }

    /** Raises the evolution level by giving the lifetime DNA it takes. */
    static String level(ServerPlayer p, int level) {
        EvolutionData d = Evolution.get(p);
        if (d.level() > level) return SpaceTests.NO + "you are level " + d.level() + " already. Start over to lower it";
        Evolution.set(p, d.addDna(Math.max(0, DnaRewards.LEVEL_DNA[level - 1] - d.lifetimeDna())));
        return "Evolution level " + Evolution.get(p).level() + ", DNA " + Evolution.get(p).dna();
    }

    /** Your nearest Nest, or a new one, brought to a level: full of food, a bed for each resident, and every place filled. */
    static String nest(ServerPlayer p, int level) {
        ServerLevel here = p.serverLevel();
        if (!Forms.isEvolved(p) || Stages.isSpawnling(p))
            if (StageSkip.run(p, Stage.CREATURE) == 0) return SpaceTests.NO + "the Creature stage could not be reached here";
        if (Evolution.get(p).level() < level) level(p, level);
        NestBlockEntity nest = TestOverlay.nearest(p).filter(n -> n.getBlockPos().closerThan(p.blockPosition(), 48)).orElse(null);
        if (nest == null) {
            BlockPos at = here.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.blockPosition().offset(3, 0, 0));
            String no = NestLedger.placeRefusal(p, here, at);
            if (!no.isEmpty()) return SpaceTests.NO + Component.translatable("primordia.msg." + no).getString();
            here.setBlockAndUpdate(at, Primordia.NEST.get().defaultBlockState());
            if (!(here.getBlockEntity(at) instanceof NestBlockEntity made)) return SpaceTests.NO + "no Nest could be placed here";
            made.claim(p);
            if (!Nests.hasHome(p)) Nests.setHome(p, made);
            nest = made;
        }
        nest.setNestLevel(level);
        nest.setFood(NestBlockEntity.FOOD_CAPACITY);
        if (nest.isCamp()) return "Your camp's Nest is level " + level + " and full of food. Its creatures are the tribe's, so none were added";
        int beds = beds(here, nest);
        int living = 0;
        List<String> bodies = List.of("starter", "biped", "hexapod");
        for (int i = nest.residentCount(); i < nest.residentCapacity(); i++) {
            CreatureEntity c = Primordia.CREATURE.get().create(here);
            if (c == null) break;
            BlockPos at = here.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, nest.getBlockPos().offset(2 - i % 5, 0, 2));
            c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, p.getYRot(), 0);
            c.setGenome(worker(p.getUUID(), bodies.get(i % bodies.size())));
            c.tame(p);
            c.setHealth(c.getMaxHealth());
            c.addTag(TAG);
            if (!here.addFreshEntity(c)) break;
            if (NestKeeping.settle(nest, c) != null) {
                c.discard();
                break;
            }
            living++;
        }
        NestJobs.assign(nest);
        return "Nest at " + nest.getBlockPos().toShortString() + ": level " + level + ", full of food, " + beds + " beds added, " + living + " creatures added";
    }

    /** Two of the town's cities as they have to be for a dealing that is offered only now and then. */
    private static String dealing(ServerPlayer p, String what) {
        var town = dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID());
        if (town.isEmpty()) return SpaceTests.NO + "you have no town";
        if (!dev.primordia.neoforge.civ.rival.Demands.SITUATIONS.contains(what)) return SpaceTests.NO + "no such dealing";
        return dev.primordia.neoforge.civ.rival.Demands.arrange(p.server, town.get(), what).map(at -> "Talk to the governor of " + at)
                .orElse(SpaceTests.NO + "your town needs to be stronger, or to have more cities near it");
    }

    /** A preset body with grasping arms, so it can do every Nest role. */
    public static Genome worker(UUID author, String preset) {
        Genome g = Presets.ALL.get(preset).apply(author);
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.add(new PartPlacement("primordia:arm_grasper", 0.8, 90, Vec3.ZERO, 1.0, true));
        return new Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), parts, g.paint(), 1, 0);
    }

    /** Straw Beds on open ground round a Nest until there is one for each place. How many were set down. */
    private static int beds(ServerLevel level, NestBlockEntity nest) {
        int want = nest.residentCapacity() - dev.primordia.neoforge.nest.NestCare.look(nest).beds(), made = 0;
        for (int r = 3; r <= 8 && made < want; r++)
            for (int x = -r; x <= r && made < want; x += 2)
                for (int z = -r; z <= r && made < want; z += 2) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
                    BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, nest.getBlockPos().offset(x, 0, z));
                    if (Math.abs(at.getY() - nest.getBlockPos().getY()) > 4 || !level.getBlockState(at).isAir()
                            || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)) continue;
                    if (level.setBlockAndUpdate(at, TribePaint.STRAW_BED.get().defaultBlockState())) made++;
                }
        if (made > 0) NestJobs.lookAgain(level, nest.getBlockPos());
        return made;
    }

    // ---- fights -------------------------------------------------------------------------------------------------

    /** Every boss by the name it is asked for with; an empty design is one worked out where it stands. */
    static Map<String, Optional<ResourceLocation>> bosses() {
        Map<String, Optional<ResourceLocation>> out = new LinkedHashMap<>();
        out.put("alpha", Optional.empty());
        out.put("giant", Optional.empty());
        for (ApexDesigns.Lair l : ApexDesigns.Lair.values()) out.put(l.name().toLowerCase(Locale.ROOT), Optional.of(l.design));
        out.put("soul_sand", Optional.of(ApexDesigns.SOUL_SAND));
        SpaceTests.bosses().forEach((planet, design) -> out.put(planet.substring(planet.indexOf(':') + 1), Optional.of(design)));
        return out;
    }

    static String boss(ServerPlayer p, String what) {
        Optional<ResourceLocation> design = bosses().get(what);
        if (design == null) return SpaceTests.NO + "use one of " + String.join(", ", bosses().keySet());
        ServerLevel level = p.serverLevel();
        BlockPos at = DebugTools.inFront(p, 12);
        CreatureEntity c;
        if (what.equals("giant")) c = level.getFluidState(p.blockPosition()).is(net.minecraft.tags.FluidTags.WATER) ? dev.primordia.neoforge.progress.Giants.spawnInSea(level, at)
                : dev.primordia.neoforge.wild.spawn.SpawnProbe.inCave(level, p.blockPosition()) ? dev.primordia.neoforge.progress.Giants.spawnInCave(level, at)
                : dev.primordia.neoforge.progress.Giants.spawnAt(level, at);
        else {
            c = Primordia.CREATURE.get().create(level);
            if (c == null) return SpaceTests.NO + "it could not be made";
            if (design.isPresent()) {
                c.setGenome(ApexDesigns.load(level, design.get()));
                c.setRank(StageGoals.Rank.APEX);
            } else {
                c.setGenome(WildSpawns.designFor(level, at, level.getRandom().nextLong()));
                c.makeAlpha(WildSpawns.nativeParts(level.getBiome(at)));
            }
            c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, p.getYRot() + 180, 0);
            if (!level.addFreshEntity(c)) c = null;
        }
        if (c == null) return SpaceTests.NO + "there is no room for it here";
        c.addTag(TAG);
        return c.getName().getString() + " at " + c.blockPosition().toShortString()
                + (level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL ? ". The world is on Peaceful: it may not fight" : "");
    }

    private static List<String> apexWords(CommandSourceStack s) {
        List<String> out = new ArrayList<>(APEXES);
        out.addAll(List.of("companions", "now", "off"));
        for (String name : s.getServer().getPlayerNames()) out.add("invite " + name);
        return out;
    }

    /** A fight in an apex's own arena, and who comes along to it. */
    static String apex(ServerPlayer p, String what) {
        if (what.startsWith("invite ")) return TestFights.toggleGuest(p, what.substring(7).trim());
        return switch (what) {
            case "companions" -> TestFights.togglePack(p);
            case "now" -> TestFights.now(p);
            case "off" -> TestFights.cancel(p) ? "Called off" : SpaceTests.NO + "nobody is being asked along";
            default -> TestFights.start(p, what);
        };
    }

    public static String raid(ServerPlayer p, String what) {
        MinecraftServer server = p.server;
        if (!RAIDS.contains(what)) return SpaceTests.NO + "use one of " + String.join(", ", RAIDS);
        boolean home = what.equals("nest") || what.equals("eggs");
        if (!home) { // whoever has none yet gets the tribe or town that is raided
            Optional<String> no = what.equals("town") ? Towns.ledBy(p).isPresent() ? Optional.empty() : CivTests.need(p, Stage.CIVILIZATION) : CivTests.need(p, Stage.TRIBE);
            if (no.isPresent()) return no.get();
        }
        ServerLevel level = p.serverLevel();
        Optional<Tribe> tribe = Tribes.ledBy(p);
        switch (what) {
            case "nest", "eggs" -> {
                if (TestOverlay.nearest(p).isEmpty()) {
                    String said = nest(p, 3);
                    if (said.startsWith(SpaceTests.NO)) return said;
                }
                NestBlockEntity nest = TestOverlay.nearest(p).orElseThrow();
                Genome g = WildSpawns.designFor(level, nest.getBlockPos(), level.getRandom().nextLong());
                boolean eggs = what.equals("eggs");
                if (eggs) EarlyTests.eggBy(p, nest.getBlockPos());
                var raid = Raids.start(p, nest, g.id().toString(), g.name(), g, RAID_WARNING);
                if (raid == null) return SpaceTests.NO + "something called the raid off";
                raid.wantsEggs |= eggs;
                return eggs ? "A raid comes in a few seconds, and one of them wants an egg. Stay near your Nest" : "A raid comes in a few seconds. Stay near your Nest";
            }
            case "learnt" -> {
                Rivals.appearAll(server, tribe.get());
                Optional<RivalTribe> r = Rivals.of(server, tribe.get().id()).stream().filter(x -> !x.won() && x.dwelling() == dev.primordia.core.dwell.Dwelling.LAND && x.kind() != dev.primordia.core.tribe.RivalKind.PROUD).findFirst();
                if (r.isEmpty()) return SpaceTests.NO + "no rival tribe is left that would try another way in";
                dev.primordia.neoforge.tribe.RivalSavedData.get(server).beatenAtDrum(r.get().id(), dev.primordia.core.tribe.RaidWays.BEATEN);
                RivalRaids.start(server, tribe.get(), r.get(), RAID_WARNING);
                return r.get().name() + " raid you in a minute, by another way than their own side. Stay near your Totem";
            }
            case "tribe" -> {
                Rivals.appearAll(server, tribe.get());
                Optional<RivalTribe> r = Rivals.of(server, tribe.get().id()).stream().filter(x -> !x.won() && !x.nether()).findFirst();
                if (r.isEmpty()) return SpaceTests.NO + "no rival tribe is left to raid you";
                RivalRaids.start(server, tribe.get(), r.get(), RAID_WARNING);
                return r.get().name() + " raid you in a few seconds. Stay near your Totem";
            }
            case "prowlers" -> {
                ServerLevel camp = Tribes.levelOf(server, tribe.get());
                int n = camp == null ? 0 : NightProwlers.spawn(camp, tribe.get(), 3, new Random());
                return n == 0 ? SpaceTests.NO + "none could come. Stand near your Totem" : n + " prowlers are after your Totem's food";
            }
            case "town" -> {
                Optional<Town> town = Towns.ledBy(p);
                RivalCityData cities = RivalCityData.get(server);
                var city = TownRaids.raider(server, town.get()).or(() -> RivalCities.ensureRing(server, town.get()).stream().map(cities::get).flatMap(Optional::stream).findFirst());
                if (city.isEmpty()) return SpaceTests.NO + "no rival city is near enough to raid you";
                WorldClock.skipToNight(server); // a town raid ends at daybreak
                return TownRaids.start(server, town.get(), city.get()).isPresent() ? city.get().name() + " raids your town"
                        : SpaceTests.NO + "the raiders found nobody home. Stand in your town";
            }
            default -> {
                return SpaceTests.NO + "use one of " + String.join(", ", RAIDS);
            }
        }
    }

    // ---- helpers ------------------------------------------------------------------------------------------------

    /** A player's creatures nearby, in the pack or not, nearest first. */
    static List<CreatureEntity> pack(ServerPlayer p) {
        List<CreatureEntity> out = p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(TestOverlay.RANGE),
                c -> c.isAlive() && c.isTame() && c.isOwnedBy(p));
        out.sort(Comparator.comparingInt((CreatureEntity c) -> c.order().inPack() ? 0 : 1).thenComparingDouble(c -> c.distanceToSqr(p)));
        return out;
    }

    /** What the Sea, land and deep guide needs: a Nest to change a body at, the parts and the DNA for them. */
    public static String elements(ServerPlayer p) {
        String nest = nest(p, 3);
        if (nest.startsWith(SpaceTests.NO)) return nest;
        for (String part : List.of("gill_slits", "lung_sac", "slime_skin", "side_line", "eyes_lidded", "lure_light", "fin_side", "antennae"))
            dev.primordia.neoforge.progress.Progression.unlockPart(p, "primordia:" + part);
        Evolution.set(p, Evolution.get(p).addDna(1000));
        return "A Nest beside you, the parts for sea, land and caves, and 1,000 DNA";
    }

    /** A full party with one that can grow a part, and a box with newcomers, two of a kind and more. */
    public static String box(ServerPlayer p) {
        String nest = nest(p, 3);
        if (nest.startsWith(SpaceTests.NO)) return nest;
        ServerLevel level = p.serverLevel();
        BlockPos at = p.blockPosition();
        Optional<dev.primordia.core.genome.Genome> twin = Optional.empty();
        for (int i = 0; i < 8 || CreatureEntity.packSize(p) < CreatureEntity.packLimit(p); i++) {
            if (i > 24) break;
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) return SpaceTests.NO + "it could not be made";
            c.setGenome(i % 4 == 1 && twin.isPresent() ? twin.get() : WildSpawns.designFor(level, at, level.getRandom().nextLong()));
            if (i == 0) twin = c.genome();
            c.moveTo(at.getX() + 1.5, at.getY(), at.getZ() + 1.5, p.getYRot(), 0);
            c.tame(p);
            c.addTag(TAG);
            dev.primordia.neoforge.nest.BoxMarks.joined(c);
            if (i < 8) {
                if (i > 5) dev.primordia.neoforge.nest.BoxMarks.fresh(c);
                dev.primordia.neoforge.nest.CreatureStorage.store(p, c, true);
            } else level.addFreshEntity(c);
        }
        pack(p).stream().findFirst().ifPresent(c -> c.bond.add(25));
        return "A Nest beside you, a full party and creatures in your box. One of your party can grow a part";
    }

    /** A full party of different bodies that trust their owner enough to take their own places in a stalk. */
    public static String stalk(ServerPlayer p) {
        String nest = nest(p, 3);
        if (nest.startsWith(SpaceTests.NO)) return nest;
        ServerLevel level = p.serverLevel();
        for (int i = 0; i < 24 && CreatureEntity.packSize(p) < CreatureEntity.packLimit(p); i++) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) return SpaceTests.NO + "it could not be made";
            c.setGenome(WildSpawns.designFor(level, p.blockPosition(), level.getRandom().nextLong()));
            c.moveTo(p.getX() + 1.5, p.getY(), p.getZ() + 1.5, p.getYRot(), 0);
            c.tame(p);
            c.addTag(TAG);
            level.addFreshEntity(c);
        }
        for (CreatureEntity c : pack(p)) c.bond.add(dev.primordia.core.companion.Bond.Tier.FAMILIAR.from);
        return "A Nest beside you and a full party that trusts you";
    }

    /** One that has just come to trust a player whose party is full: it asks to come along. */
    static String friend(ServerPlayer p) {
        if (CreatureEntity.packSize(p) < CreatureEntity.packLimit(p)) return SpaceTests.NO + "your party still has room. Set the box test up first";
        ServerLevel level = p.serverLevel();
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return SpaceTests.NO + "it could not be made";
        c.setGenome(WildSpawns.designFor(level, p.blockPosition(), level.getRandom().nextLong()));
        c.moveTo(p.getX() + 1.5, p.getY(), p.getZ() + 1.5, p.getYRot(), 0);
        c.tame(p);
        c.addTag(TAG);
        dev.primordia.neoforge.nest.BoxMarks.joined(c);
        level.addFreshEntity(c);
        dev.primordia.neoforge.nest.WhoRests.ask(p, c);
        return "A new friend wants to come with you";
    }

    static String born(ServerPlayer p, String to) {
        if (!Forms.isEvolved(p) || Stages.isSpawnling(p)) return SpaceTests.NO + "you have no creature body yet";
        var at = dev.primordia.core.dwell.Dwelling.byId(to);
        if (!at.id().equals(to)) return SpaceTests.NO + "use land, water or underground";
        dev.primordia.neoforge.dwell.PlayerElements.bear(p, at);
        return "Your species is born to: " + to;
    }

    static String clocks(ServerPlayer p, String how) {
        if (!how.equals("full") && !how.equals("empty")) return SpaceTests.NO + "use full or empty";
        boolean full = how.equals("full");
        p.setAirSupply(full ? p.getMaxAirSupply() : 0);
        dev.primordia.neoforge.dwell.PlayerElements.dry(p, full ? 0 : 1);
        List<CreatureEntity> pack = pack(p);
        for (CreatureEntity c : pack) {
            c.setAirSupply(full ? c.getMaxAirSupply() : 0);
            c.elements().clock(full ? 0 : 1);
        }
        return (full ? "All the time there is" : "No time left") + " for you and " + pack.size() + " creatures";
    }

    static String heal(ServerPlayer p) {
        if (Forms.isDowned(p)) Forms.revive(p, p);
        p.setHealth(p.getMaxHealth());
        p.getFoodData().eat(20, 1);
        p.clearFire();
        p.setAirSupply(p.getMaxAirSupply());
        for (var e : List.copyOf(p.getActiveEffects())) if (e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) p.removeEffect(e.getEffect());
        List<CreatureEntity> pack = pack(p);
        for (CreatureEntity c : pack) {
            if (c.isDowned()) c.getUp(1);
            c.setHealth(c.getMaxHealth());
        }
        return "Healed you and " + pack.size() + " creatures";
    }

    static String show(ServerPlayer p, String what) {
        if (what.equals("off")) {
            DebugTools.hideOverlay(p);
            return "Overlay off";
        }
        if (!TestOverlay.SECTIONS.contains(what)) return SpaceTests.NO + "use one of " + String.join(", ", TestOverlay.SECTIONS) + ", off";
        return "Overlay " + what + (DebugTools.show(p, what) ? " on" : " off");
    }

    static String clear(ServerPlayer p) {
        MinecraftServer server = p.server;
        Raids.stopping(server);
        RivalRaids.stopping(server);
        NightProwlers.dawn(server);
        Towns.ledBy(p).ifPresent(t -> TownRaids.forTestsForget(server, t.id()));
        CivTests.clear(p);
        int n = SpaceTests.clear(p);
        List<Entity> made = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels())
            for (Entity e : level.getAllEntities()) if (e.getTags().contains(TAG)) made.add(e);
        for (Entity e : made) {
            if (e instanceof CreatureEntity c && c.keptAt() != null && e.level().isLoaded(c.keptAt()) && e.level().getBlockEntity(c.keptAt()) instanceof NestBlockEntity nest)
                nest.removeResident(c.getUUID());
            e.discard();
        }
        return "Cleared " + (n + made.size()) + " things and called off every raid";
    }

    /** Starts a player over as if they had just joined. Their items, and what they built, stay; other players' things aren't touched. */
    static String reset(ServerPlayer p) {
        MinecraftServer server = p.server;
        clear(p);
        TRYING.get().remove(p.getUUID());
        SpaceTests.goHome(p);
        Optional<Town> town = Towns.ledBy(p);
        SpaceTests.forget(p, town);
        town.ifPresent(t -> {
            RivalCityData.get(server).forgetTown(t.id());
            dev.primordia.neoforge.civ.rival.WarMaps.forget(server, t.id());
            dev.primordia.neoforge.civ.act.GrandActs.forget(server, t.id());
            TownSavedData.get(server).remove(t.id());
        });
        TribeSavedData.get(server).ledBy(p.getUUID()).ifPresent(t -> Tribes.disband(server, t));
        pack(p).forEach(Entity::discard);
        for (GlobalPos at : NestLedger.ownedBy(server, p.getUUID())) {
            ServerLevel level = server.getLevel(at.dimension());
            if (level == null) continue; // on a planet that is closed: it stays
            level.getChunkAt(at.pos());
            if (level.getBlockEntity(at.pos()) instanceof NestBlockEntity nest && nest.isOwner(p)) {
                nest.setFood(0); // or it spills as bread
                level.setBlockAndUpdate(at.pos(), Blocks.AIR.defaultBlockState());
            }
        }
        dev.primordia.neoforge.claim.Claims.releaseAll(server, dev.primordia.core.claim.Claimant.player(p.getUUID()));
        p.setData(Primordia.HOME, List.<GlobalPos>of());
        p.setData(Primordia.TIDE_POOL, SpawnlingData.NONE);
        dev.primordia.neoforge.tidepool.TidePool.removeStats(p);
        NestFeatures.set(p, NestProgress.NEW);
        Evolution.set(p, EvolutionData.forNewPlayer());
        Forms.set(p, Optional.empty());
        p.setData(Primordia.FORM, dev.primordia.neoforge.form.PlayerForm.HUMAN);
        Forms.sync(p);
        p.setData(Primordia.JOURNAL, dev.primordia.core.journal.Journal.EMPTY);
        p.setHealth(p.getMaxHealth());
        return "You are a new player again. Your items and buildings stayed";
    }
}
