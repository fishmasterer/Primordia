package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.core.tribe.CreatureDeeds;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.EarlyCities;
import dev.primordia.neoforge.civ.rival.Opinions;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalRoads;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.tribe.EarlyDeeds;
import dev.primordia.neoforge.tribe.EarlyHunters;
import dev.primordia.neoforge.tribe.RivalCamps;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A player at the Creature stage among the peoples of the young world (docs/early-peoples.md). Each test has a batch to itself, as {@link EarlyPeopleGameTests}'. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CreatureDeedGameTests {
    private CreatureDeedGameTests() {}

    private static ServerPlayer creature(GameTestHelper helper, Vec3 at) {
        ServerPlayer p = TestPlayers.survival(helper);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        dev.primordia.neoforge.stage.Stages.enter(p, dev.primordia.core.stage.Stage.CREATURE);
        p.moveTo(helper.absoluteVec(at));
        helper.assertTrue(EarlyDeeds.creature(p), "A player at the Creature stage");
        return p;
    }

    private static List<ItemStack> dropped(GameTestHelper helper, Vec3 at) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, AABB.ofSize(at, 12, 12, 12)).stream().map(ItemEntity::getItem).toList();
    }

    private static CreatureEntity member(GameTestHelper helper, UUID tribe) {
        return EarlyPeopleGameTests.folk(helper, tribe).stream().filter(c -> !RivalCamps.isChief(c)).findFirst().orElseThrow();
    }

    /** Food from the stores while nobody is near, once a day; a thief if one is, and no friend after that. */
    @GameTest(template = "floor", batch = "deeds_store")
    public static void aCreatureStealsFromACamp(GameTestHelper helper) {
        EarlyPeopleGameTests.clean(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            RivalTribe r = EarlyPeopleGameTests.free(helper, new BlockPos(3, 1, 3), 4);
            ServerPlayer p = creature(helper, new Vec3(1.5, 1, 1.5));
            helper.assertTrue(EarlyDeeds.sneak(p, r), "Nobody sees it");
            helper.assertTrue(dropped(helper, p.position()).stream().mapToInt(ItemStack::getCount).sum() == 2 * CreatureDeeds.FOOD, "A day's food");
            helper.assertFalse(EarlyDeeds.sneak(p, r), "Once a day");
            helper.assertFalse(EarlyDeeds.camp(server, p.getUUID(), r.id()).thief(), "and no thief");
            RivalCamps.forTestsShow(server, r);
            CreatureEntity guard = member(helper, r.id());
            guard.moveTo(p.position().add(2, 0, 0));
            helper.assertFalse(EarlyDeeds.sneak(p, r), "One of them sees it");
            helper.assertTrue(EarlyDeeds.camp(server, p.getUUID(), r.id()).thief() && guard.getTarget() == p, "A thief, and they are after it");
        });
    }

    /** One member a day; the third makes friends, who feed it and stay with their tribe. The tribe it founds is met kindly and left alone. */
    @GameTest(template = "floor", batch = "deeds_friend")
    public static void aCreatureMakesFriendsOfACamp(GameTestHelper helper) {
        EarlyPeopleGameTests.clean(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            RivalTribe r = EarlyPeopleGameTests.free(helper, new BlockPos(3, 1, 3), 4);
            ServerPlayer p = creature(helper, new Vec3(1.5, 1, 1.5));
            RivalCamps.forTestsShow(server, r);
            long day = server.overworld().getDayTime();
            try {
                for (int i = 1; i <= CreatureDeeds.FRIENDS; i++) {
                    CreatureEntity c = member(helper, r.id());
                    helper.assertTrue(EarlyDeeds.befriended(p, c) && !c.isTame(), "Won over, and still its tribe's");
                    helper.assertFalse(EarlyDeeds.mayBefriend(p, c), "One a day");
                    helper.assertTrue(EarlyDeeds.camp(server, p.getUUID(), r.id()).friends() == i, i + " won over");
                    server.overworld().setDayTime(server.overworld().getDayTime() + 24_000);
                }
                helper.assertTrue(EarlyDeeds.camp(server, p.getUUID(), r.id()).friend(), "Friends");
                helper.assertTrue(EarlyDeeds.forTestsUse(p, r, ItemStack.EMPTY) && EarlyDeeds.camp(server, p.getUUID(), r.id()).ateDay() == WorldClock.day(server), "It eats with them");
                helper.assertTrue(RivalSavedData.get(server).get(r.id()).orElseThrow().isFree(), "They are nobody's yet, and no win");

                Tribe t = RivalGameTests.tribe(helper, 3);
                t = new Tribe(t.id(), p.getUUID(), t.name(), t.totem(), t.copy(), t.food(), t.members(), 2, 0, 0, t.freeHatched(), t.nextFreeHatch(), 0, t.foundedDay(), 3);
                TribeSavedData.get(server).put(t);
                Rivals.appear(server, t);
                RivalTribe now = RivalSavedData.get(server).get(r.id()).orElseThrow();
                helper.assertTrue(now.tribe().equals(t.id()) && Rivals.meter(server, now) >= now.startMeter() + CreatureDeeds.FRIEND, "Met as an old friend: " + Rivals.meter(server, now));
                helper.assertTrue(EarlyDeeds.forTestsAtPeace(server, r.id()), "and left alone at first");
                server.overworld().setDayTime(server.overworld().getDayTime() + 24_000 * CreatureDeeds.LEFT_ALONE);
                helper.assertFalse(EarlyDeeds.forTestsAtPeace(server, r.id()), "but not for good");
                RivalSavedData.get(server).forgetTribe(t.id());
                TribeSavedData.get(server).remove(t.id());
            } finally {
                server.overworld().setDayTime(day);
            }
        });
    }

    /** Hunters at a camp: whoever strikes them has a share when the last falls, and a sample the first time. */
    @GameTest(template = "floor", batch = "deeds_hunt")
    public static void aCreatureHelpsACampAgainstHunters(GameTestHelper helper) {
        PackFightGameTests.field(helper, 24);
        EarlyPeopleGameTests.clean(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            RivalTribe r = EarlyPeopleGameTests.free(helper, new BlockPos(3, 1, 3), 4);
            ServerPlayer p = creature(helper, new Vec3(1.5, 1, 1.5));
            RivalCamps.forTestsShow(server, r);
            helper.assertTrue(EarlyHunters.come(helper.getLevel(), r, p.position(), p), "Hunters come");
            List<CreatureEntity> hunters = EarlyHunters.forTestsHunters(r.id());
            EarlyHunters.forTestsTick(server);
            helper.assertTrue(!hunters.isEmpty() && hunters.stream().allMatch(h -> h.getTarget() != null), "for the camp");
            hunters.forEach(h -> h.hurt(helper.getLevel().damageSources().playerAttack(p), 10_000));
            EarlyHunters.forTestsTick(server);
            helper.assertTrue(EarlyDeeds.camp(server, p.getUUID(), r.id()).helped() && EarlyHunters.forTestsHunters(r.id()).isEmpty(), "Thanked");
        });
    }

    /** A cart between the sleeping villages: robbed, it pays once a day and is held against the robber's town; saved from hunters, the other way. */
    @GameTest(template = "floor", batch = "deeds_cart", timeoutTicks = 200)
    public static void aCreatureAndACart(GameTestHelper helper) {
        PackFightGameTests.field(helper, 24);
        EarlyPeopleGameTests.clean(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            ServerPlayer p = creature(helper, new Vec3(4.5, 1, 6.5));
            RivalCity from = EarlyCities.forTestsCart(helper.getLevel(), helper.absolutePos(new BlockPos(4, 1, 1)));
            UUID people = Civilizations.of(server, from.id()).orElseThrow().id();
            RivalRoads.forTestsTick(server);
            var cart = RivalRoads.forTestsVehicle(RoadParties.Kind.TRADE, from.id()).orElseThrow();

            helper.assertTrue(RivalRoads.huntersFor(server, from.id(), p), "Hunters come for it");
            EarlyHunters.forTestsHunters(people).forEach(h -> h.hurt(helper.getLevel().damageSources().playerAttack(p), 10_000));
            EarlyHunters.forTestsTick(server);
            helper.assertTrue(EarlyDeeds.carts(server, p.getUUID(), people).standing() == CreatureDeeds.CART, "Its people remember who drove them off");

            Vec3 at = cart.position();
            for (var e : List.copyOf(cart.getPassengers())) if (e instanceof CreatureEntity c) c.hurt(helper.getLevel().damageSources().playerAttack(p), 10_000);
            RivalRoads.forTestsTick(server);
            helper.assertFalse(RivalRoads.forTestsOut(RoadParties.Kind.TRADE, from.id()), "Beaten, it is off the road");
            helper.assertTrue(EarlyDeeds.carts(server, p.getUUID(), people).equals(new CreatureDeeds.Carts(0, true)), "Robbing one is held against it: " + EarlyDeeds.carts(server, p.getUUID(), people));
            ItemStack crate = dropped(helper, at).stream().filter(EarlyDeeds::isCrate).findFirst().orElse(ItemStack.EMPTY);
            helper.assertTrue(crate.getCount() > 1 && dropped(helper, at).stream().anyMatch(s -> s.is(Items.BEEF)), "Food, and a crate of goods");
            helper.assertFalse(EarlyDeeds.cartPays(server, people), "The next one pays nothing today");
            RivalRoads.forTestsTick(server);
            helper.assertFalse(RivalRoads.forTestsOut(RoadParties.Kind.TRADE, from.id()), "and there is none until tomorrow");

            RivalTribe r = EarlyPeopleGameTests.free(helper, new BlockPos(1, 1, 1), 4);
            helper.assertTrue(EarlyDeeds.forTestsUse(p, r, crate) && crate.isEmpty() && EarlyDeeds.camp(server, p.getUUID(), r.id()).crate(), "A crate is a gift for a camp");

            // A second robbery, and the town it founds one day.
            EarlyDeeds.changeCarts(p, people, CreatureDeeds.Carts::robbed);
            Town town = new Town(UUID.randomUUID(), p.getUUID(), "Oakmere", new Town.Hall(from.dim(), from.x() + 400, 64, from.z()), TownStyle.MERCANTILE, 1, 0);
            TownSavedData.get(server).put(town);
            try {
                RivalCityData.get(server).addToAtlas(town.id(), from.id());
                Vec3 home = p.position();
                RivalCityData.get(server).put(from.at(from.x(), 79, from.z())); // it stands: nobody is met on bare ground
                p.moveTo(from.x(), 80, from.z());
                RivalCities.meet(p);
                helper.assertTrue(Opinions.of(server, from.id(), town.id()) == -CreatureDeeds.CART, "The town pays for it: " + Opinions.of(server, from.id(), town.id()));
                // Its partner is of the same civilization, which holds it against the town once.
                RivalCity other = Civilizations.of(server, from.id()).orElseThrow().cities().stream().filter(c -> !c.equals(from.id())).findFirst().flatMap(RivalCityData.get(server)::get).orElseThrow();
                RivalCityData.get(server).addToAtlas(town.id(), other.id());
                RivalCityData.get(server).put(other.at(other.x(), 79, other.z()));
                p.moveTo(other.x(), 80, other.z());
                RivalCities.meet(p);
                p.moveTo(home);
                helper.assertTrue(Opinions.of(server, from.id(), town.id()) == -CreatureDeeds.CART, "and only once: " + Opinions.of(server, from.id(), town.id()));
            } finally {
                RivalCityData.get(server).forgetTown(town.id());
                TownSavedData.get(server).remove(town.id());
            }
        });
    }
}
