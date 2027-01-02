package dev.primordia.neoforge.test;

import dev.primordia.core.anim.BodyTalk;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityDealings;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.people.Chain;
import dev.primordia.core.people.People;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.Taste;
import dev.primordia.core.tribe.JobBodies;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.field.LordMeetings;
import dev.primordia.neoforge.civ.rival.Atlas;
import dev.primordia.neoforge.civ.rival.Bargains;
import dev.primordia.neoforge.civ.rival.CityChain;
import dev.primordia.neoforge.civ.rival.CityPeople;
import dev.primordia.neoforge.civ.rival.CitySheets;
import dev.primordia.neoforge.civ.rival.CityTalk;
import dev.primordia.neoforge.civ.rival.Greetings;
import dev.primordia.neoforge.civ.rival.Opinions;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.tribe.JobBodyData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** What peoples are to each other in the food chain, and what comes of it with cities and their lords ({@code docs/peoples.md}, "What goes by it"). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ChainGameTests {
    private ChainGameTests() {}

    // ---- bodies -----------------------------------------------------------------------------------------------------

    /** The starter body with a mouth of this diet, and these parts besides. */
    private static Genome body(Diet diet, List<String> more) {
        Genome g = Presets.ALL.get("starter").apply(UUID.randomUUID());
        String mouth = mouth(diet == Diet.OMNIVORE ? Diet.HERBIVORE : diet);
        List<PartPlacement> parts = new ArrayList<>();
        for (PartPlacement p : g.parts()) {
            boolean m = PartDataLoader.INSTANCE.get(p.partId()).filter(d -> d.slot().is(PartSlot.MOUTH)).isPresent();
            parts.add(m ? new PartPlacement(mouth, p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror()) : p);
        }
        if (diet == Diet.OMNIVORE) parts.add(new PartPlacement(mouth(Diet.CARNIVORE), 0.9, 0, Vec3.ZERO, 1, false));
        for (String id : more) parts.add(new PartPlacement(id, 0.5, 0, Vec3.ZERO, 1, false));
        return g.withParts(parts);
    }

    private static String mouth(Diet diet) {
        return PartDataLoader.INSTANCE.all().values().stream().filter(d -> d.slot().is(PartSlot.MOUTH) && d.diet() == diet && d.display().isNone()).map(d -> d.id()).sorted().findFirst().orElseThrow();
    }

    /** Parts that show a display with about so much power. */
    private static List<String> shows(Display d, int power) {
        if (d == Display.CALL && power <= 1) return List.of();
        var all = PartDataLoader.INSTANCE.all().values().stream().filter(x -> !x.display().isNone() && Display.of(x.display().type()).filter(d::equals).isPresent() && !x.slot().is(PartSlot.MOUTH)).sorted(Comparator.comparing(x -> x.id())).toList();
        var one = (power <= 1 ? all.stream().min(Comparator.comparingInt(x -> x.display().power())) : all.stream().max(Comparator.comparingInt(x -> x.display().power()))).orElseThrow();
        List<String> out = new ArrayList<>();
        for (int n = 0; n < Math.max(1, power); n += one.display().power()) out.add(one.id());
        return out;
    }

    /** A city of a people of this body, whose body counts. */
    private static RivalCity city(GameTestHelper helper, Town t, String name, int x, Genome body) {
        MinecraftServer server = helper.getLevel().getServer();
        RivalCity c = CivilizationGameTests.city(helper, t, name, x, 20);
        SpeciesRegistry.get(server).player(UUID.randomUUID(), c.species(), body, body, name, "civilization");
        CityChain.forTestsLive(c.id());
        return c;
    }

    private static Taste taste(MinecraftServer server, RivalCity c) {
        return CityPeople.of(server, c).orElseThrow().taste();
    }

    private static int relation(ServerPlayer p, RivalCity c, Town t) {
        return RivalCities.relation(p.server, c, t);
    }

    private static boolean gives(ServerPlayer p, RivalCity c, Town t, int by) {
        return RivalCities.standing(p.server, c, t).stream().anyMatch(m -> m.amount() == by);
    }

    private static boolean says(ServerPlayer p, RivalCity c, Town t, String words) {
        return RivalCities.standing(p.server, c, t).stream().anyMatch(m -> m.text().equals(words));
    }

    // ---- the chain ---------------------------------------------------------------------------------------------------

    /** What a city's people thinks of a town's goes by their bodies, is shown with the other reasons, and is never written into the standing. */
    @GameTest(template = "floor", batch = "food_chain")
    public static void foodChainMovesAStandingAndIsNeverSaved(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = CivilizationGameTests.town(helper, p.getUUID(), 64000);
        try {
            RivalCity grazers = city(helper, t, "Fernhaven", 0, body(Diet.HERBIVORE, List.of()));
            int before = Opinions.of(server, grazers.id(), t.id());
            Forms.set(p, Optional.empty());
            CityChain.forTestsForget(t.id());
            helper.assertTrue(CityChain.link(server, grazers, t) == Chain.Link.NONE, "Nothing is known of a town whose leader has no body");
            int plain = relation(p, grazers, t);

            Forms.set(p, Optional.of(body(Diet.CARNIVORE, List.of())));
            helper.assertTrue(CityChain.link(server, grazers, t) == Chain.Link.NONE, "A new body counts from the next dawn");
            CityChain.forTestsForget(t.id());
            helper.assertTrue(CityChain.link(server, grazers, t) == Chain.Link.HUNTED, "Who lives off others is feared by grazers: " + CityChain.of(server, grazers) + " and " + CityChain.of(server, t));
            helper.assertTrue(relation(p, grazers, t) == plain - 20 && says(p, grazers, t, "They fear your kind"), "It costs 20, and the reason is shown: " + RivalCities.standing(server, grazers, t));
            helper.assertTrue(Opinions.of(server, grazers.id(), t.id()) == before && RivalCityData.get(server).existing(grazers.id(), t.id()).orElseThrow().events().stream().noneMatch(e -> e.amount() == -20), "Nothing of it is written down");
            var folk = CitySheets.view(p, t, grazers.id()).orElseThrow().getCompound("Folk");
            helper.assertTrue(folk.getString("Chain").equals("hunted"), "The city sheet tells it: " + folk);

            // The fighter body speaks for the town, if there is one.
            JobBodyData.get(server).forTestsPut(t.id(), JobBodies.NONE.with(JobBodies.Plan.FIGHTER, body(Diet.HERBIVORE, List.of()).withId(Forms.genome(p).orElseThrow().id())));
            CityChain.forTestsForget(t.id());
            helper.assertTrue(CityChain.of(server, t).orElseThrow().diet() == Diet.HERBIVORE && CityChain.link(server, grazers, t) == Chain.Link.RIVALS, "Its fighters eat plants: they want the same land");
            helper.assertTrue(relation(p, grazers, t) == plain - 10 && says(p, grazers, t, "You want the same land"), "That costs 10");
            JobBodyData.forget(server, t.id());
            CityChain.forTestsForget(t.id());

            RivalCity hunters = city(helper, t, "Oldmoor", 300, body(Diet.CARNIVORE, List.of()));
            Forms.set(p, Optional.of(body(Diet.HERBIVORE, List.of())));
            CityChain.forTestsForget(t.id());
            helper.assertTrue(CityChain.link(server, hunters, t) == Chain.Link.HUNTS && gives(p, hunters, t, -10) && says(p, hunters, t, "They see your kind as prey"), "Hunters see prey: " + RivalCities.standing(server, hunters, t));
            helper.assertTrue(CityChain.link(server, hunters, grazers) == Chain.Link.HUNTS && CityChain.link(server, grazers, hunters) == Chain.Link.HUNTED, "And so do two cities");
            RivalCities.join(server, hunters.id(), t.id(), HeldKind.JOINED, 60);
            helper.assertTrue(!says(p, hunters, t, "They see your kind as prey"), "A city the town holds has got over it");
        } finally {
            JobBodyData.forget(server, t.id());
            CivilizationGameTests.cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** At dawn a herd leaves everybody be until somebody strikes it, and the war map says what each people is like in war. */
    @GameTest(template = "floor", batch = "food_chain")
    public static void foodChainDecidesWhoBeginsAWar(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = CivilizationGameTests.town(helper, p.getUUID(), 66000);
        Set<UUID> all = new java.util.HashSet<>();
        try {
            RivalCity herd = city(helper, t, "Fernhaven", 6000, body(Diet.HERBIVORE, List.of())), other = city(helper, t, "Oldmoor", 6300, body(Diet.OMNIVORE, List.of()));
            all.addAll(List.of(herd.id(), other.id()));
            helper.assertTrue(CityChain.way(server, herd) == WayOfLife.HERD, "Grazers are a herd: " + CityChain.of(server, herd));
            other = other.withGarrison(List.of());
            RivalCityData.get(server).put(other);
            double[] weighed = RealmWars.forTestsWeigh(server, herd.id(), other.id()).orElseThrow();
            helper.assertTrue(weighed[0] >= weighed[1], "By the sum alone it would be worth a war: " + java.util.Arrays.toString(weighed));
            RealmWars.forTestsDawn(server, all, () -> 0);
            helper.assertTrue(RealmWars.state(server).of(herd.id()).stream().noneMatch(w -> w.a().equals(herd.id())), "A herd begins none all the same");
            RealmWars.forTestsForget(server, all);
            RealmWars.count(server, herd.id(), other.id(), 0, 0, 1);
            RealmWars.forTestsDawn(server, all, () -> 0);
            helper.assertTrue(RealmWars.state(server).war(herd.id(), other.id()).filter(w -> w.a().equals(herd.id())).isPresent(), "Until it was raided: " + RealmWars.state(server).of(herd.id()));
        } finally {
            RealmWars.forTestsForget(server, all);
            CivilizationGameTests.cleanUp(helper, t);
        }
        helper.succeed();
    }

    // ---- a greeting --------------------------------------------------------------------------------------------------

    /** A ruler is greeted with a display before the talk: liked, weak, disliked or none, once in three days. */
    @GameTest(template = "floor", batch = "food_chain")
    public static void bodyGreetingOfARuler(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = CivilizationGameTests.town(helper, p.getUUID(), 68000);
        CreatureEntity chief = null;
        try {
            List<String> strong = new ArrayList<>(shows(Display.FLARE, 6));
            strong.addAll(shows(Display.DANCE, 6));
            RivalCity c = city(helper, t, "Fernhaven", 12000, body(Diet.OMNIVORE, strong));
            Taste taste = taste(server, c);
            helper.assertTrue(taste.power() == 6, "A people that is hard to impress: " + taste);
            Display liked = taste.likes().getFirst();
            var at = net.minecraft.core.BlockPos.containing(p.position()).offset(1, 0, 1);
            chief = RivalCityWorld.spawn(helper.getLevel(), c, "chief", at);
            helper.assertTrue(chief != null && chief.distanceTo(p) < 8, "He stands there");

            Forms.set(p, Optional.of(body(Diet.OMNIVORE, shows(liked, 6))));
            CityChain.forTestsForget(t.id());
            helper.assertTrue(Greetings.due(p, c, Greetings.CITY), "He waits to be greeted");
            CityTalkPayload page = Greetings.page(p, c, chief.getId(), net.minecraft.network.chat.Component.literal("Him"));
            helper.assertTrue(page.actions().stream().anyMatch(a -> a.id().equals(act(liked))) && page.actions().getLast().id().equals("greet:none")
                    && page.actions().size() == 1 + java.util.Arrays.stream(Display.values()).filter(d -> dev.primordia.neoforge.social.Social.power(p, d) > 0).count(), "Every display the body has, and nothing: " + page.actions());
            int was = relation(p, c, t);
            CityTalk.act(p, chief.getId(), act(liked));
            helper.assertTrue(relation(p, c, t) == was + 3 && chief.talk() == BodyTalk.doing(liked), "He likes it and does it back: " + was + " -> " + relation(p, c, t) + ", " + chief.talk());
            helper.assertTrue(RivalCityData.get(server).existing(c.id(), t.id()).orElseThrow().events().stream().anyMatch(e -> e.amount() == 3 && e.what().contains(liked.displayName)), "The standing names it");
            helper.assertTrue(!Greetings.due(p, c, Greetings.CITY), "Once is enough");
            CityTalk.act(p, chief.getId(), act(liked));
            helper.assertTrue(relation(p, c, t) == was + 3, "A second one changes nothing");

            days(server, t, 2);
            helper.assertTrue(!Greetings.due(p, c, Greetings.CITY), "Nor on the third day");
            days(server, t, 1);
            Forms.set(p, Optional.of(body(Diet.OMNIVORE, shows(liked, 1))));
            was = relation(p, c, t);
            CityTalk.act(p, chief.getId(), act(liked));
            helper.assertTrue(relation(p, c, t) == was + 1, "A weak one is worth 1: " + was + " -> " + relation(p, c, t));

            days(server, t, 3);
            Display bad = taste.dislike();
            Forms.set(p, Optional.of(body(Diet.OMNIVORE, shows(bad, 6))));
            was = relation(p, c, t);
            CityTalk.act(p, chief.getId(), act(bad));
            helper.assertTrue(relation(p, c, t) == was - 3, "One he can't stand costs 3: " + was + " -> " + relation(p, c, t));

            days(server, t, 3);
            Forms.set(p, Optional.empty());
            was = relation(p, c, t);
            CityTalk.act(p, chief.getId(), act(Display.GLOW));
            helper.assertTrue(relation(p, c, t) == was && Greetings.due(p, c, Greetings.CITY), "A display the body doesn't have is no answer");
            helper.assertTrue(Greetings.page(p, c, chief.getId(), net.minecraft.network.chat.Component.empty()).actions().stream().map(CityTalkPayload.Action::id).toList().equals(List.of("greet:none")), "A body with none can still say nothing");
            CityTalk.act(p, chief.getId(), "greet:none");
            helper.assertTrue(relation(p, c, t) == was && !Greetings.due(p, c, Greetings.CITY), "which costs nothing, and is done with");
        } finally {
            if (chief != null) chief.discard();
            CivilizationGameTests.cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** The same with a lord met on the road, each for himself. */
    @GameTest(template = "floor", batch = "food_chain_lord", timeoutTicks = 400)
    public static void bodyGreetingOfALordOnTheRoad(GameTestHelper helper) {
        var at = GarrisonGameTests.place(helper, "Greetwall", 0, 0);
        var server = at.p().server;
        RivalCity c = GarrisonGameTests.foeholm(helper, at, 4, 4);
        Set<UUID> all = Set.of(c.id(), at.town().id());
        try {
            CityChain.forTestsLive(c.id());
            Taste taste = taste(server, c);
            Display liked = taste.likes().getFirst();
            Forms.set(at.p(), Optional.of(body(Diet.OMNIVORE, shows(liked, 6))));
            CityChain.forTestsForget(at.town().id());
            var lord = Roamers.forTestsLord(server, c.id(), at.p().getX() + 4, at.p().getZ());
            Roamers.forTestsPut(server, lord);
            Roamers.forTestsTick(server);
            var bearer = Roamers.bearer(lord.id()).orElseThrow();
            helper.assertTrue(LordMeetings.open(at.p(), lord, bearer), "He speaks");
            String who = Greetings.lord(lord.city());
            helper.assertTrue(Greetings.due(at.p(), c, who) && Greetings.due(at.p(), c, Greetings.CITY), "He waits to be greeted, and so does his city");
            int was = relation(at.p(), c, at.town());
            CityTalk.act(at.p(), bearer.getId(), act(liked));
            helper.assertTrue(relation(at.p(), c, at.town()) == was + 3 && bearer.talk() == BodyTalk.doing(liked), "He likes it: " + was + " -> " + relation(at.p(), c, at.town()));
            helper.assertTrue(!Greetings.due(at.p(), c, who) && Greetings.due(at.p(), c, Greetings.CITY), "He is greeted, his city not yet");
            CityTalk.act(at.p(), bearer.getId(), act(liked));
            helper.assertTrue(relation(at.p(), c, at.town()) == was + 3, "The second time there is no page before the talk");
            days(server, at.town(), 3);
            Forms.set(at.p(), Optional.of(body(Diet.OMNIVORE, shows(taste.dislike(), 6))));
            was = relation(at.p(), c, at.town());
            CityTalk.act(at.p(), bearer.getId(), act(taste.dislike()));
            helper.assertTrue(relation(at.p(), c, at.town()) == was - 3, "One he can't stand costs 3");
            helper.assertTrue(LordMeetings.forTestsSpeaker(at.p()).isPresent(), "The talk goes on");
        } finally {
            Roamers.forTestsForget(server, all);
            GarrisonGameTests.unmeet(helper, at);
        }
        helper.succeed();
    }

    private static String act(Display d) {
        return "greet:" + d.name().toLowerCase(java.util.Locale.ROOT);
    }

    private static void days(MinecraftServer server, Town t, int n) {
        for (int i = 0; i < n; i++) TownSavedData.get(server).tickOnlineDay(t.id());
    }

    // ---- a gift ------------------------------------------------------------------------------------------------------

    /** At the table a gift of their favourite food counts double, and one they can't eat for nothing, which is said before. */
    @GameTest(template = "floor", batch = "food_chain")
    public static void bodyGiftOfFood(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = CivilizationGameTests.town(helper, p.getUUID(), 70000);
        try {
            RivalCity c = city(helper, t, "Fernhaven", 18000, body(Diet.CARNIVORE, List.of()));
            helper.assertTrue(CityPeople.of(server, c).orElseThrow().way() != WayOfLife.HERD, "Hunters");
            String favourite = taste(server, c).food();
            ItemStack food = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(favourite)), 64);
            for (int i = 0; i < 8; i++) p.getInventory().add(food.copy());
            for (int i = 0; i < 4; i++) p.getInventory().add(new ItemStack(net.minecraft.world.item.Items.WHEAT, 64));
            RivalCities.addRelation(server, c.id(), t.id(), 10 - relation(p, c, t), "test");

            var row = row(p, c, t, favourite);
            helper.assertTrue(row.gift() == 1, "A town that hardly knows the city isn't told: " + row);
            days(server, t, 1);
            RivalCityData data = RivalCityData.get(server);
            RivalCities.addRelation(server, c.id(), t.id(), 60 - relation(p, c, t), "test");
            row = row(p, c, t, favourite);
            helper.assertTrue(row.gift() == 2 && row.mine() == 32 && row(p, c, t, "minecraft:wheat").gift() == 0, "One that is friendly is, and wheat counts for nothing: " + row);
            helper.assertTrue(CitySheets.view(p, t, c.id()).orElseThrow().getCompound("Folk").getString("Food").equals(favourite), "As the city sheet says");

            // What eight crates are worth to them, as a gift and at twice that.
            double worth = row.given() ? 32.0 * row.usual() : goods(p, c, t, favourite, 32);
            int once = CityDealings.giftRelation(worth * 0.4, false), twice = CityDealings.giftRelation(worth * 0.8, false);
            helper.assertTrue(twice > once, "Enough to tell: " + once + " and " + twice);
            int was = relation(p, c, t);
            helper.assertTrue(Bargains.forTestsDeal(p, c, t, 0, 0, Map.of(favourite, -32), List.of()) && relation(p, c, t) == was + twice, "Their favourite counts double: " + was + " + " + twice + " -> " + relation(p, c, t));
            helper.assertTrue(p.getInventory().countItem(food.getItem()) == 0, "and is given");

            days(server, t, 1);
            was = relation(p, c, t);
            helper.assertTrue(Bargains.forTestsDeal(p, c, t, 0, 0, Map.of("minecraft:wheat", -16), List.of()) && relation(p, c, t) == was, "Wheat is nothing to hunters: " + was + " -> " + relation(p, c, t));

            // What no market deals in can be given, and not traded.
            days(server, t, 4);
            p.getInventory().add(new ItemStack(net.minecraft.world.item.Items.APPLE, 64));
            var apples = row(p, c, t, "minecraft:apple");
            helper.assertTrue(apples.given() && apples.mine() == 4 && apples.gift() == 0, "Apples: " + apples);
            helper.assertTrue(!Bargains.forTestsDeal(p, c, t, 0, 10, Map.of("minecraft:apple", -4), List.of()) && p.getInventory().countItem(net.minecraft.world.item.Items.APPLE) == 64, "Not for money");
            helper.assertTrue(!Bargains.forTestsDeal(p, c, t, 0, 0, Map.of("minecraft:apple", -5), List.of()), "Nor more than there are");
            helper.assertTrue(data.existing(c.id(), t.id()).isPresent(), "The city still stands");
        } finally {
            CivilizationGameTests.cleanUp(helper, t);
        }
        helper.succeed();
    }

    private static dev.primordia.neoforge.network.BargainPayload.Row row(ServerPlayer p, RivalCity c, Town t, String item) {
        return Bargains.forTestsLook(p, c, t).rows().stream().filter(r -> r.item().equals(item)).findFirst().orElseThrow();
    }

    private static double goods(ServerPlayer p, RivalCity c, Town t, String item, int crates) {
        return dev.primordia.neoforge.civ.rival.CityMarket.of(p.server, c, t.id()).good(item).paysFor(crates);
    }
}
