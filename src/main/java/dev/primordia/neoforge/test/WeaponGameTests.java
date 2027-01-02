package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.companion.HeavyMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.weapon.CarvingRules;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.GiantBone;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import dev.primordia.neoforge.form.PlayerHeavy;
import dev.primordia.neoforge.form.PlayerShots;
import dev.primordia.neoforge.network.WeaponActPayload.Act;
import dev.primordia.neoforge.skill.Skills;
import dev.primordia.neoforge.skill.SkillsData;
import dev.primordia.neoforge.skill.Talents;
import dev.primordia.neoforge.stage.Stages;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

import dev.primordia.neoforge.tribe.RivalRaids;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.weapon.GiantBones;
import dev.primordia.neoforge.weapon.TailBlows;
import dev.primordia.neoforge.weapon.WeaponBlows;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.world.effect.MobEffects;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Weapons of pieces (docs/weapon-parts.md): owning, making, wearing, fighting with and winning them. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class WeaponGameTests {
    private WeaponGameTests() {}

    private static Genome armed() {
        Genome g = Presets.ALL.get("starter").apply(UUID.randomUUID());
        return Weapons.fits(Optional.of(g), Piece.Family.CLAW) ? g : GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:arm_claw").orElseThrow());
    }

    /** Someone who has finished the creature stage, at their Nest. */
    private static ServerPlayer carver(GameTestHelper helper) {
        helper.setBlock(new BlockPos(1, 1, 1), Primordia.NEST.get());
        ServerPlayer p = TestPlayers.survival(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3, 1, 3)));
        var d = Evolution.get(p);
        var done = new HashSet<>(d.stages().completed());
        done.add(Stage.TIDE_POOL);
        done.add(Stage.CREATURE);
        Evolution.set(p, d.withStages(d.stages().withCompleted(done)));
        p.getInventory().clearContent(); // the hand is empty
        Forms.set(p, Optional.of(armed()));
        p.setData(Primordia.FORM, Forms.get(p).withStage(Stage.TRIBE));
        helper.assertTrue(Weapons.openTier(p) == CarvingRules.TRIBE_TIER, "May carve");
        return p;
    }

    private static WeaponBook book(ServerPlayer p) { return Weapons.book(p.server, p.getUUID()); }

    private static Weapon give(ServerPlayer p, Piece blade) {
        Weapon w = new Weapon(UUID.randomUUID(), Design.FIRST.with(blade), Quality.PLAIN, "test", true, Optional.empty());
        Weapons.forTest(p.server, p.getUUID(), b -> b.with(w));
        return w;
    }

    private static CreatureEntity companion(GameTestHelper helper, ServerPlayer p) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
        c.setGenome(armed());
        c.tame(p);
        c.setNoAi(true);
        return c;
    }

    /** A city's smith lets a player work at their forge, for as long as they stand by it. */
    @GameTest(template = "floor", batch = "weapon_forge")
    public static void aSmithsForgeServesLikeANest(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        p.getInventory().add(new ItemStack(Items.BONE, 20));
        p.getInventory().add(new ItemStack(Items.CHARCOAL, 2));
        p.moveTo(p.getX(), p.getY() + 150, p.getZ()); // away from every Nest
        String first = Design.FIRST.code();
        helper.assertFalse(Weapons.act(p, Act.MAKE, Util.NIL_UUID, Util.NIL_UUID, first), "Not out here");
        var smith = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
        helper.getLevel().addFreshEntity(smith);
        helper.assertTrue(Weapons.atForge(p, smith), "The smith makes room");
        helper.assertTrue(Weapons.act(p, Act.MAKE, Util.NIL_UUID, Util.NIL_UUID, first), "Made at the forge");
        helper.assertTrue(Weapons.act(p, Act.WEAR, book(p).weapons().getFirst().id(), p.getUUID(), ""), "and put on");
        smith.discard();
        helper.assertFalse(Weapons.act(p, Act.SALVAGE, book(p).weapons().getFirst().id(), Util.NIL_UUID, ""), "Not once the smith is gone");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_make")
    public static void makingTakesTheMaterialsAndGivesOneWeapon(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        String first = Design.FIRST.code();
        helper.assertFalse(Weapons.act(p, Act.MAKE, Util.NIL_UUID, Util.NIL_UUID, first), "Not without bones");
        helper.assertTrue(book(p).weapons().isEmpty(), "Nothing made");
        p.getInventory().add(new ItemStack(Items.BONE, 20));
        p.getInventory().add(new ItemStack(Items.CHARCOAL, 2));
        helper.assertTrue(Weapons.act(p, Act.MAKE, Util.NIL_UUID, Util.NIL_UUID, first), "Made");
        int bones = CarvingRules.cost(Design.FIRST).values().stream().mapToInt(i -> i).sum();
        helper.assertTrue(p.getInventory().countItem(Items.BONE) == 20 - bones && p.getInventory().countItem(Items.CHARCOAL) == 1, "It took " + bones + " bones and a charcoal");
        helper.assertTrue(book(p).weapons().size() == 1 && book(p).stamina() < CarvingRules.maxStamina(CarvingRules.FIRST_HAND), "One weapon, and tired");
        helper.assertTrue(Skills.value(p.server, p.getUUID(), Skill.CARVING) > 0 && SkillsData.of(p.server).equals(SkillsData.again(p.server)), "It taught them to carve, and a save keeps that");
        helper.assertFalse(Weapons.act(p, Act.MAKE, Util.NIL_UUID, Util.NIL_UUID, Design.FIRST.with(Piece.LONG_HOOK).code()), "Not a piece nobody taught");
        helper.assertFalse(Weapons.act(p, Act.MAKE, Util.NIL_UUID, Util.NIL_UUID, "nonsense"), "Nor nonsense");

        UUID id = book(p).weapons().get(0).id();
        helper.assertTrue(Weapons.act(p, Act.WEAR, id, p.getUUID(), ""), "Worn");
        helper.assertFalse(Weapons.act(p, Act.SALVAGE, id, Util.NIL_UUID, ""), "Not taken apart while worn");
        p.moveTo(p.getX(), p.getY() + 100, p.getZ()); // up, since another test's Nest may stand to the side
        helper.assertTrue(Weapons.act(p, Act.TAKE_OFF, id, Util.NIL_UUID, ""), "Off anywhere");
        helper.assertFalse(Weapons.act(p, Act.SALVAGE, id, Util.NIL_UUID, ""), "Taken apart only at a Nest");
        p.moveTo(p.getX(), p.getY() - 100, p.getZ());
        int had = p.getInventory().countItem(Items.BONE);
        helper.assertTrue(Weapons.act(p, Act.SALVAGE, id, Util.NIL_UUID, ""), "Taken apart");
        helper.assertFalse(Weapons.act(p, Act.SALVAGE, id, Util.NIL_UUID, ""), "Once");
        helper.assertTrue(book(p).weapons().isEmpty() && p.getInventory().countItem(Items.BONE) == had + 2 && !book(p).points().isEmpty(), "Two bones and something learned");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_minerals")
    public static void mineralsStandInForNetherite(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        var d = Design.FIRST.with(Piece.CLEAVER);
        int scrap = CarvingRules.cost(d).get(dev.primordia.core.weapon.Material.SCRAP);
        var pearl = dev.primordia.neoforge.voyage.Minerals.set(dev.primordia.core.galaxy.PlanetMinerals.Mineral.MOONPEARL).piece().get();
        var rime = dev.primordia.neoforge.voyage.Minerals.set(dev.primordia.core.galaxy.PlanetMinerals.Mineral.RIMEGLASS).piece().get();
        var bars = dev.primordia.core.weapon.Material.SCRAP;
        p.getInventory().add(new ItemStack(Items.NETHERITE_SCRAP, 1));
        p.getInventory().add(new ItemStack(pearl, 2 * scrap - 3));
        helper.assertTrue(Weapons.has(p, bars) == scrap - 1, "An odd mineral is no scrap: " + Weapons.has(p, bars));
        p.getInventory().add(new ItemStack(rime, 2));
        helper.assertTrue(Weapons.has(p, bars) == scrap, "Two of any kinds are one");
        p.getInventory().add(new ItemStack(Items.BONE, 20));
        p.getInventory().add(new ItemStack(Items.CHARCOAL, 1));
        String no = Weapons.forTestsPay(p, d);
        helper.assertTrue(no.isEmpty(), "It is paid for: " + no);
        helper.assertTrue(p.getInventory().countItem(Items.NETHERITE_SCRAP) == 0 && dev.primordia.neoforge.voyage.Minerals.count(p) == 1, "The scrap goes first, then two minerals for each that lacks");
        helper.assertTrue(Weapons.forTestsPay(p, d).equals("materials"), "Not twice");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_wear")
    public static void aWeaponChangesOnlyTheBarePlainBlow(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        double attack = p.getAttributeValue(Attributes.ATTACK_DAMAGE), reach = p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE), rate = p.getAttributeValue(Attributes.ATTACK_SPEED);
        Weapon w = give(p, Piece.LONG_HOOK);
        helper.assertTrue(Weapons.act(p, Act.WEAR, w.id(), p.getUUID(), ""), "Worn");
        helper.assertTrue(p.getAttributeValue(Attributes.ATTACK_DAMAGE) == attack, "The body's other moves hit as before");
        helper.assertTrue(Math.abs(p.getAttributeValue(Attributes.ATTACK_SPEED) - w.stats().rate()) < 1e-6, "Its own pace");
        helper.assertTrue(Math.abs(p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) - reach - w.stats().reach()) < 1e-6 && w.stats().reach() > 0, "And reach");

        double worn = struck(helper, p), over = w.stats().over(bare(p));
        Weapons.act(p, Act.TAKE_OFF, w.id(), Util.NIL_UUID, "");
        double bare = struck(helper, p);
        helper.assertTrue(Math.abs(worn / bare - over) < .02, "It hits " + worn / bare + " times as hard, not " + over);
        Skills.set(p.server, p.getUUID(), Skill.CARVING, 250);
        helper.assertTrue(Talents.choose(p, Talent.KEEN_EDGES) && Math.abs(struck(helper, p) / bare - 1) < .01, "A talent for weapons does nothing without one");
        Weapons.act(p, Act.WEAR, w.id(), p.getUUID(), "");
        double keen = struck(helper, p);
        helper.assertTrue(Math.abs(keen / worn - 1.05) < .01, "and with one a twentieth more: " + keen / worn);
        Weapons.act(p, Act.TAKE_OFF, w.id(), Util.NIL_UUID, "");
        helper.assertTrue(p.getAttributeValue(Attributes.ATTACK_SPEED) == rate && p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) == reach, "All gone again");

        Weapons.act(p, Act.WEAR, w.id(), p.getUUID(), "");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        Forms.applyStats(p);
        helper.assertTrue(Math.abs(p.getAttributeValue(Attributes.ATTACK_SPEED) - w.stats().rate()) < 1e-6, "The same whatever is held");
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Forms.set(p, Optional.of(armed().withParts(armed().parts().stream().filter(x -> !x.partId().contains("arm_")).toList())));
        helper.assertTrue(Weapons.worn(p).isEmpty() && p.getAttributeValue(Attributes.ATTACK_SPEED) == rate && book(p).weapon(w.id()).isPresent(), "Nor on a body with no arms, and it is still theirs");
        helper.succeed();
    }

    private static double bare(ServerPlayer p) {
        return dev.primordia.core.part.StatCalculator.profile(Forms.genome(p).orElseThrow(), PartDataLoader.INSTANCE).stats().attack() - 1;
    }

    /** What a full plain blow takes from a big animal. */
    private static double struck(GameTestHelper helper, ServerPlayer p) {
        LivingEntity cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(4, 1, 3));
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        cow.setHealth(100);
        cow.hurt(p.damageSources().playerAttack(p), (float) p.getAttributeValue(Attributes.ATTACK_DAMAGE));
        double took = 100 - cow.getHealth();
        cow.discard();
        return took;
    }

    @GameTest(template = "floor", batch = "weapon_kinds")
    public static void spikesGoThroughArmourAndAHeavyWeaponDelaysADodge(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        Weapon spike = give(p, Piece.FANG_SPIKE);
        Weapons.act(p, Act.WEAR, spike.id(), p.getUUID(), "");
        LivingEntity z = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(4, 1, 3));
        z.getAttribute(Attributes.ARMOR).setBaseValue(20);
        z.setHealth(20);
        z.hurt(p.damageSources().playerAttack(p), 5);
        double spiked = 20 - z.getHealth(), hit = 5 * (1 + SkillRules.PRACTISED) * spike.stats().over(bare(p));
        double plain = net.minecraft.world.damagesource.CombatRules.getDamageAfterAbsorb(z, (float) hit, z.damageSources().playerAttack(p), 20, 0);
        helper.assertTrue(Math.abs((hit - spiked) - (hit - plain) * .8) < .02, "A fifth of the armour is ignored: " + spiked + " against " + plain);
        z.discard();

        helper.assertTrue(WeaponBlows.recovering(p) > 0, "Still coming back from the blow");
        p.setOnGround(true);
        double left = Evade.stamina(p);
        Evade.step(p, 1, 0);
        helper.assertTrue(Evade.stamina(p) == left, "No sidestep yet");
        long from = helper.getLevel().getGameTime();
        helper.succeedWhen(() -> {
            p.setOnGround(true);
            helper.assertTrue(helper.getLevel().getGameTime() > from + 3, "Waiting");
            Evade.tick(p, helper.getLevel().getGameTime());
            helper.assertTrue(Evade.stamina(p) < left, "It comes by itself once the arm is back");
        });
    }

    @GameTest(template = "floor", batch = "weapon_companion")
    public static void aCompanionsWeaponGoesBackWhenItDiesOrChangesHands(GameTestHelper helper) {
        ServerPlayer p = carver(helper), other = TestPlayers.mock(helper);
        CreatureEntity c = companion(helper, p);
        Weapon w = give(p, Piece.LONG_HOOK);
        helper.assertFalse(Weapons.act(other, Act.WEAR, w.id(), c.getUUID(), ""), "Not someone else's weapon");
        helper.assertTrue(Weapons.act(p, Act.WEAR, w.id(), c.getUUID(), ""), "Worn by a companion");
        helper.assertTrue(c.weapon().isPresent() && c.weaponDesign().equals(w.design().code()), "It shows");
        CreatureEntity foe = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 1, 4));
        foe.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        foe.setNoAi(true);
        c.doHurtTarget(foe);
        helper.assertTrue(foe.getHealth() < foe.getMaxHealth(), "And bites");

        c.setOwnerUUID(other.getUUID());
        Weapons.refresh(c);
        helper.assertTrue(c.weapon().isEmpty() && c.weaponDesign().isEmpty() && book(p).weapon(w.id()).orElseThrow().wearer().isEmpty(), "Changing hands takes it off");
        helper.assertTrue(Weapons.book(p.server, other.getUUID()).weapons().isEmpty(), "And gives nobody anything");
        c.setOwnerUUID(p.getUUID());
        helper.assertTrue(Weapons.act(p, Act.WEAR, w.id(), c.getUUID(), ""), "On again");
        c.hurt(c.damageSources().genericKill(), Float.MAX_VALUE);
        helper.assertTrue(book(p).weapon(w.id()).orElseThrow().wearer().isEmpty(), "Its death leaves the weapon with its owner");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_prizes")
    public static void raidsAndChiefsGiveAWeaponEach(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var tribe = RivalGameTests.tribe(helper, 1);
        var rival = Rivals.appear(server, tribe).get(0);
        RivalRaids.reset();
        var raid = RivalRaids.start(server, tribe, rival, 0);
        RivalRaids.endForTests(server, raid, RivalRaids.Outcome.GAVE_UP);
        helper.assertTrue(Weapons.book(server, tribe.chief()).weapons().isEmpty(), "Nothing for raiders who left");
        RivalRaids.endForTests(server, raid, RivalRaids.Outcome.DEFENDED);
        var won = Weapons.book(server, tribe.chief()).weapons();
        helper.assertTrue(won.size() == 1 && won.get(0).won() && won.get(0).design().topTier() == 1 && won.get(0).from().equals(rival.name()), "One of tier I, for a chief who is away: " + won);
        Weapons.chiefBeaten(server, rival.id(), tribe.chief(), rival.name());
        Weapons.chiefBeaten(server, rival.id(), tribe.chief(), rival.name());
        won = Weapons.book(server, tribe.chief()).weapons();
        helper.assertTrue(won.size() == 2 && won.get(1).design().topTier() == 2, "The chief's of tier II, once: " + won);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_town")
    public static void aTownOpensTierThreeAndACityWonTierFour(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        helper.assertTrue(Weapons.openTier(p) == CarvingRules.TRIBE_TIER, "A tribe has two tiers");
        Stages.completeCurrent(p);
        Town t = Towns.found(p, TownGameTests.hall(helper, p), "Edgeton").orElseThrow();
        helper.assertTrue(Weapons.openTier(p) == CarvingRules.TOWN_TIER, "A town opens tier III, not " + Weapons.openTier(p));
        RivalCities.ensureRing(p.server, t);
        var cities = RivalCityData.get(p.server);
        RivalCities.join(p.server, cities.atlas(t.id()).get(1), t.id(), HeldKind.PARTNER, 100);
        helper.assertTrue(Weapons.openTier(p) == CarvingRules.CITY_WON_TIER, "A city won opens tier IV");
        cities.put(cities.existing(cities.atlas(t.id()).get(1), t.id()).orElseThrow().withHeld(Optional.empty()));
        helper.assertTrue(Weapons.openTier(p) == CarvingRules.TOWN_TIER, "Lost before anything was learned, it closes");
        Weapons.forTest(p.server, p.getUUID(), b -> new WeaponBook(java.util.Map.of(Piece.TWIN_SPUR, 160.0), b.stamina(), b.weapons(), b.designs()));
        helper.assertTrue(Weapons.openTier(p) == CarvingRules.CITY_WON_TIER, "But what was learned stays");
        // Its cities would be on the ring of the next test's town.
        for (UUID c : java.util.List.copyOf(cities.atlas(t.id()))) RivalCityWorld.forget(p.server, c);
        cities.forgetTown(t.id());
        helper.succeed();
    }

    /** Between players tier III strikes and reaches as tier II does. */
    @GameTest(template = "floor", batch = "weapon_players")
    public static void anotherPlayerMeetsATierTwoWeapon(GameTestHelper helper) {
        ServerPlayer p = carver(helper), other = TestPlayers.survival(helper);
        Weapon w = new Weapon(UUID.randomUUID(), new Design(Piece.TWIN_SICKLE, Piece.CROSS_SPURS, Piece.LONG_BONE, Piece.WEIGHT_SPUR), Quality.PLAIN, "test", true, Optional.empty());
        Weapons.forTest(p.server, p.getUUID(), b -> b.with(w));
        helper.assertTrue(Weapons.act(p, Act.WEAR, w.id(), p.getUUID(), ""), "Worn");
        double less = WeaponBlows.tooFar(w, other);
        helper.assertTrue(less > 0 && less == w.stats().reach() - w.heldStats().reach(), "Some of its reach doesn't count: " + less);
        helper.assertTrue(WeaponBlows.tooFar(w, companion(helper, p)) == 0, "All of it does against anything else");

        double box = other.getBbWidth() / 2, reach = p.entityInteractionRange();
        for (boolean near : new boolean[]{true, false}) {
            other.moveTo(p.getX() + box + reach - less + 1 + (near ? -.1 : .1), p.getEyeY() - .5, p.getZ());
            var blow = new AttackEntityEvent(p, other);
            NeoForge.EVENT_BUS.post(blow);
            helper.assertTrue(blow.isCanceled() != near, near ? "Lands with a slow connection's block to spare" : "Misses past it");
        }
        helper.succeed();
    }

    /** One who stands in for a companion on a battlefield fights with its weapon, and falls without taking it off the companion. */
    @GameTest(template = "floor", batch = "weapon_companion")
    public static void aCopyOfACompanionHasItsWeapon(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        CreatureEntity c = companion(helper, p), copy = helper.spawn(Primordia.CREATURE.get(), new BlockPos(5, 1, 4));
        copy.setGenome(c.genome().orElseThrow());
        copy.setNoAi(true);
        Weapon w = give(p, Piece.LONG_HOOK);
        helper.assertTrue(Weapons.act(p, Act.WEAR, w.id(), c.getUUID(), ""), "Worn");
        helper.assertTrue(copy.weapon().isEmpty() && copy.knownAs().equals(copy.getUUID()), "Nothing on just any creature");
        copy.standFor(c.getUUID(), p.getUUID());
        Weapons.refresh(copy);
        helper.assertTrue(copy.weapon().filter(x -> x.id().equals(w.id())).isPresent() && copy.weaponDesign().equals(w.design().code()) && copy.knownAs().equals(c.getUUID()), "The copy has it");
        helper.assertTrue(c.weapon().isPresent(), "And so does the original");
        copy.hurt(copy.damageSources().genericKill(), Float.MAX_VALUE);
        Weapons.refresh(c);
        helper.assertTrue(c.weapon().isPresent() && book(p).weapon(w.id()).orElseThrow().wearer().equals(Optional.of(c.getUUID())), "The copy's end takes nothing off the original");
        helper.succeed();
    }

    /** A chief's power and a ship's gun are not the arms' doing. */
    @GameTest(template = "floor", batch = "weapon_kinds")
    public static void onlyThePlainBlowIsTheWeapons(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        helper.assertTrue(Weapons.act(p, Act.WEAR, give(p, Piece.LONG_HOOK).id(), p.getUUID(), ""), "Worn");
        var plain = p.damageSources().playerAttack(p);
        helper.assertTrue(dev.primordia.neoforge.weapon.WeaponBlows.of(plain).isPresent(), "A plain blow");
        helper.assertTrue(dev.primordia.neoforge.weapon.WeaponBlows.of(new dev.primordia.neoforge.weapon.WeaponBlows.ByOtherMeans(plain)).isEmpty(), "Not a chief's power");
        helper.assertTrue(dev.primordia.neoforge.weapon.WeaponBlows.of(new dev.primordia.neoforge.entity.BossWeakness.Ranged(plain)).isEmpty(), "Nor a ship's gun");
        helper.succeed();
    }

    /** A list of what players own says when it had to leave something out, so that the file is backed up first. */
    @GameTest(template = "floor", batch = "weapon_make")
    public static void aListSaysWhatItLeftOut(GameTestHelper helper) {
        int[] told = {0};
        var codec = dev.primordia.neoforge.save.WorldCodecs.list(com.mojang.serialization.Codec.INT, () -> told[0]++);
        var ops = net.minecraft.nbt.NbtOps.INSTANCE;
        var tag = codec.encodeStart(ops, java.util.List.of(1, 2)).getOrThrow();
        helper.assertTrue(codec.parse(ops, tag).getOrThrow().size() == 2 && told[0] == 0, "All read, and nothing said");
        var mixed = new net.minecraft.nbt.ListTag();
        mixed.add(net.minecraft.nbt.StringTag.valueOf("long_claw_of_tomorrow"));
        helper.assertTrue(codec.parse(ops, mixed).getOrThrow().isEmpty() && told[0] == 1, "One left out, and told once");
        helper.succeed();
    }

    /** One broken book takes no other with it, and a piece nobody knows only itself. */
    @GameTest(template = "floor", batch = "weapon_make")
    public static void oneBrokenBookIsLeftOutAlone(GameTestHelper helper) {
        var codec = dev.primordia.neoforge.weapon.WeaponsData.CODEC;
        var ops = net.minecraft.nbt.NbtOps.INSTANCE;
        UUID a = new UUID(1, 1), b = new UUID(1, 2);
        Weapon w = new Weapon(new UUID(2, 1), Design.FIRST, Quality.PLAIN, "me", false, Optional.empty());
        var all = dev.primordia.core.weapon.Armoury.EMPTY.with(a, x -> x.with(w)).with(b, x -> x.with(w));
        var tag = (net.minecraft.nbt.CompoundTag) codec.encodeStart(ops, all).getOrThrow();
        var books = tag.getCompound("Books");
        var points = new net.minecraft.nbt.CompoundTag();
        points.putDouble("piece_of_tomorrow", 4);
        points.putDouble(Piece.LONG_HOOK.id(), 3);
        books.getCompound(a.toString()).put("Points", points);
        books.putString(b.toString(), "broken");
        var read = codec.parse(ops, tag).getOrThrow();
        helper.assertTrue(read.books().size() == 1 && read.of(a).weapons().equals(java.util.List.of(w)), "The whole book is read");
        helper.assertTrue(read.of(a).points().equals(java.util.Map.of(Piece.LONG_HOOK, 3.0)), "And what is known of it: " + read.of(a).points());
        int[] told = {0};
        var map = dev.primordia.neoforge.save.WorldCodecs.map(dev.primordia.neoforge.save.WorldCodecs.UUID_TEXT, dev.primordia.neoforge.weapon.WeaponsData.BOOK, () -> told[0]++);
        helper.assertTrue(map.parse(ops, books).getOrThrow().size() == 1 && told[0] == 1, "It says that one was left out");
        helper.succeed();
    }

    /** What others are told of a body arrives as it was sent: the element born to and the weapon are both text. */
    @GameTest(template = "floor", batch = "weapon_wear")
    public static void othersAreToldTheWeapon(GameTestHelper helper) {
        var msg = new dev.primordia.neoforge.network.SyncFormPayload(7, Optional.of(armed()), false, Stage.TRIBE, 0, "water", Design.FIRST.code(), 0x1234);
        var buf = io.netty.buffer.Unpooled.buffer();
        dev.primordia.neoforge.network.SyncFormPayload.STREAM_CODEC.encode(buf, msg);
        var back = dev.primordia.neoforge.network.SyncFormPayload.STREAM_CODEC.decode(buf);
        helper.assertTrue(back.born().equals("water") && back.weapon().equals(Design.FIRST.code()) && back.bearing() == 0x1234 && buf.readableBytes() == 0, "Each in its own place");
        helper.succeed();
    }

    // ---- tails ----------------------------------------------------------------------------------------------------------

    /** {@link #carver}, with a tail club of its own, facing south in the middle of the floor and wearing a crafted tail with this tip. */
    private static ServerPlayer slammer(GameTestHelper helper, Piece tip, String... parts) {
        ServerPlayer p = carver(helper);
        Genome g = armed();
        g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:detail_tail_club").orElseThrow());
        for (String part : parts) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + part).orElseThrow());
        Forms.set(p, Optional.of(g));
        PlayerHeavy.resetForTest(p);
        PlayerShots.resetForTest(p);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(4, 1, 5));
        p.moveTo(at.x, at.y, at.z, 0, 0);
        Weapon w = new Weapon(UUID.randomUUID(), Design.first(Piece.Family.TAIL).with(tip), Quality.PLAIN, "test", true, Optional.empty());
        Weapons.forTest(p.server, p.getUUID(), b -> b.with(w));
        helper.assertTrue(Weapons.act(p, Act.WEAR, w.id(), p.getUUID(), ""), "Worn");
        return p;
    }

    private static LivingEntity target(GameTestHelper helper, double x, double z) {
        LivingEntity e = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(0, 1, 0));
        e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        e.setHealth(100);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(x, 1, z));
        e.moveTo(at.x, at.y, at.z, 0, 0);
        return e;
    }

    private static void slam(GameTestHelper helper, ServerPlayer p) {
        long now = helper.getLevel().getGameTime();
        helper.assertTrue(PlayerHeavy.use(p), "The slam started");
        PlayerHeavy.tick(p, now + HeavyMoves.WINDUP_TICKS);
    }

    /** A tail of a giant's bone (docs/giant-bone.md): an ordinary slam until three good deeds, then one all round, then an ordinary one. */
    @GameTest(template = "floor", batch = "weapon_tail")
    public static void aGiantsBoneWakesAndMakesOneGiantMove(GameTestHelper helper) {
        ServerPlayer p = slammer(helper, Piece.GIANT_KNUCKLE);
        helper.assertTrue(!GiantBones.awake(p), "It sleeps");
        LivingEntity back = target(helper, 4, 3.2), front = target(helper, 4, 6.8);
        slam(helper, p);
        double plain = 100 - back.getHealth();
        helper.assertTrue(plain > 0 && front.getHealth() == 100, "Asleep, only what is behind is hit: " + plain);

        CreatureEntity foe = helper.spawn(Primordia.CREATURE.get(), new BlockPos(7, 1, 7));
        foe.setGenome(armed());
        foe.setNoAi(true);
        dev.primordia.neoforge.skill.BodySkills.evaded(p, foe, SkillRules.BRACED);
        for (int i = 0; i < 2; i++) dev.primordia.neoforge.skill.BodySkills.evaded(p, foe, SkillRules.PARRIED);
        helper.assertTrue(!GiantBones.awake(p), "Two parries are not enough, and holding a blow is none");
        dev.primordia.neoforge.skill.BodySkills.evaded(p, foe, SkillRules.SIDESTEPPED);
        helper.assertTrue(GiantBones.awake(p), "A sidestep more wakes it");
        foe.discard();

        ServerPlayer other = TestPlayers.survival(helper);
        var by = helper.absoluteVec(new net.minecraft.world.phys.Vec3(5.8, 1, 5));
        other.moveTo(by.x, by.y, by.z, 0, 0);
        back.discard();
        front.discard();
        LivingEntity behind = target(helper, 4, 3.2), before = target(helper, 4, 6.8);
        PlayerHeavy.resetForTest(p);
        slam(helper, p);
        double giant = 100 - behind.getHealth();
        helper.assertTrue(Math.abs(giant / plain - GiantBone.DAMAGE) < .02 && before.getHealth() < 100, "Awake, it hits all round and harder: " + giant + " against " + plain + ", " + before.getHealth());
        helper.assertTrue(before.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "And knocks down");
        helper.assertTrue(other.getHealth() == other.getMaxHealth(), "A player beside it meets the plain one, which is behind");
        helper.assertTrue(!GiantBones.awake(p), "Then it sleeps");

        behind.discard();
        before.discard();
        LivingEntity again = target(helper, 4, 6.8), tailed = target(helper, 4, 3.2); // one behind, or the body swipes in front instead
        PlayerHeavy.resetForTest(p);
        slam(helper, p);
        helper.assertTrue(again.getHealth() == 100 && tailed.getHealth() < 100, "And the next is an ordinary one");
        again.discard();
        tailed.discard();
        other.discard();
        helper.succeed();
    }

    /** What it costs is the bone, which comes back when it is taken apart. */
    @GameTest(template = "floor", batch = "weapon_tail")
    public static void aGiantsBoneIsMadeAndGivenBack(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        Design d = Design.FIRST.with(Piece.GIANT_CLAWS);
        p.getInventory().add(new ItemStack(Items.BONE, 32));
        p.getInventory().add(new ItemStack(Items.CHARCOAL, 8));
        helper.assertTrue(!Weapons.act(p, Act.MAKE, Util.NIL_UUID, Util.NIL_UUID, d.code()), "Not without the bone");
        GiantBones.give(p, "Old Grumble");
        helper.assertTrue(Weapons.act(p, Act.MAKE, Util.NIL_UUID, Util.NIL_UUID, d.code()), "Made with it");
        helper.assertTrue(p.getInventory().countItem(GiantBones.ITEM.get()) == 0, "The bone is in it");
        Weapon w = book(p).weapons().get(0);
        helper.assertTrue(Weapons.act(p, Act.WEAR, w.id(), p.getUUID(), "") && GiantBones.wears(p), "Worn");
        Weapons.act(p, Act.TAKE_OFF, w.id(), Util.NIL_UUID, "");
        helper.assertTrue(Weapons.act(p, Act.SALVAGE, w.id(), Util.NIL_UUID, ""), "Taken apart");
        helper.assertTrue(p.getInventory().countItem(GiantBones.ITEM.get()) == 1, "And the bone is back");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_tail")
    public static void aTailChangesTheSlamAndNothingElse(GameTestHelper helper) {
        ServerPlayer p = slammer(helper, Piece.FIN_BLADE);
        double rate = p.getAttributeValue(Attributes.ATTACK_SPEED);
        Weapon tail = TailBlows.of(p).orElseThrow(), claw = give(p, Piece.LONG_HOOK);
        helper.assertTrue(Weapons.inUse(p).isEmpty(), "The plain blow is still the body's");
        helper.assertTrue(Weapons.act(p, Act.WEAR, claw.id(), p.getUUID(), ""), "Claws go on as well");
        helper.assertTrue(TailBlows.of(p).isPresent() && Weapons.inUse(p).orElseThrow().id().equals(claw.id()) && Weapons.worn(p).size() == 2, "Both are worn");
        helper.assertTrue(p.getAttributeValue(Attributes.ATTACK_SPEED) != rate, "And the claws set the plain blow");

        LivingEntity back = target(helper, 4, 3.2), front = target(helper, 4, 6.8);
        slam(helper, p);
        double took = 100 - back.getHealth();
        helper.assertTrue(front.getHealth() == 100, "Nothing in front is hit");
        helper.assertTrue(PlayerHeavy.cooldownLeft(p) == tail.tail().recharge(), "Its own recharge: " + PlayerHeavy.cooldownLeft(p));

        back.discard();
        Weapons.act(p, Act.TAKE_OFF, tail.id(), Util.NIL_UUID, "");
        PlayerHeavy.resetForTest(p);
        LivingEntity again = target(helper, 4, 3.2);
        slam(helper, p);
        double bare = 100 - again.getHealth(), over = tail.tail().damage();
        helper.assertTrue(Math.abs(took / bare - over) < .02, "It hits " + took / bare + " times as hard as the body's own, not " + over);
        helper.assertTrue(PlayerHeavy.cooldownLeft(p) == HeavyMoves.COOLDOWN_TICKS, "And that recharges as ever");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_tail")
    public static void aTailNeedsATail(GameTestHelper helper) {
        ServerPlayer p = slammer(helper, Piece.FIN_BLADE);
        Forms.set(p, Optional.of(armed()));
        helper.assertTrue(TailBlows.of(p).isEmpty() && book(p).weapons().size() == 1, "A body without one wears nothing there, and the weapon is still theirs");
        Weapon w = book(p).weapons().get(0);
        Weapons.act(p, Act.TAKE_OFF, w.id(), Util.NIL_UUID, "");
        helper.assertFalse(Weapons.act(p, Act.WEAR, w.id(), p.getUUID(), ""), "It can't be put on");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_tail")
    public static void aPiercingSlamSlowsButNotForSomeoneWhoShoots(GameTestHelper helper) {
        ServerPlayer p = slammer(helper, Piece.STING, "mouth_spitter");
        LivingEntity a = target(helper, 4, 3.2);
        slam(helper, p);
        helper.assertTrue(a.getHealth() < 100 && a.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "It slows");
        helper.assertTrue(PlayerShots.strain(p).at(helper.getLevel().getGameTime()) == 0, "And costs no heat");
        a.discard();

        PlayerHeavy.resetForTest(p);
        PlayerShots.trigger(p, true, true, false);
        PlayerShots.trigger(p, false, false, false);
        PlayerShots.fireForTest(p);
        long now = helper.getLevel().getGameTime();
        double hot = PlayerShots.strain(p).at(now);
        helper.assertTrue(hot > 0, "Setup: it has shot");
        LivingEntity b = target(helper, 4, 3.2);
        slam(helper, p);
        helper.assertTrue(b.getHealth() < 100 && !b.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "No slow while the mouth is warm");
        helper.assertTrue(Math.abs(PlayerShots.strain(p).at(now) - hot - .25) < .02, "A quarter of full heat: " + hot + " to " + PlayerShots.strain(p).at(now));
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_tail")
    public static void aBluntSlamKnocksOutOneOnly(GameTestHelper helper) {
        ServerPlayer p = slammer(helper, Piece.TAIL_KNOT);
        List<CreatureEntity> troops = new java.util.ArrayList<>();
        for (double x : new double[]{3.4, 4.6, 4}) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 3));
            c.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
            c.setNoAi(true);
            c.enterBattle(1, false, false);
            c.setHealth(1);
            var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(x, 1, x == 4 ? 3.5 : 3.1));
            c.moveTo(at.x, at.y, at.z, 0, 0);
            troops.add(c);
        }
        slam(helper, p);
        helper.assertTrue(troops.get(2).isKnockedOut(), "The nearest is knocked out");
        helper.assertTrue(troops.stream().filter(CreatureEntity::isKnockedOut).count() == 1 && troops.stream().allMatch(CreatureEntity::isAlive), "The others stay up, on their last legs");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_tail")
    public static void aCompanionWearsOneWeaponAndSlamsWithATail(GameTestHelper helper) {
        ServerPlayer p = slammer(helper, Piece.FIN_BLADE);
        Weapon tail = book(p).weapons().get(0), claw = give(p, Piece.LONG_HOOK);
        CreatureEntity c = companion(helper, p);
        c.setGenome(Forms.genome(p).orElseThrow());
        helper.assertTrue(Weapons.act(p, Act.WEAR, claw.id(), c.getUUID(), "") && c.claw().isPresent(), "Claws on");
        helper.assertTrue(Weapons.act(p, Act.WEAR, tail.id(), c.getUUID(), ""), "Then the tail, off its chief");
        helper.assertTrue(c.tail().isPresent() && c.claw().isEmpty() && TailBlows.of(p).isEmpty(), "One weapon at a time");
        helper.assertTrue(book(p).weapon(claw.id()).orElseThrow().wearer().isEmpty(), "The claws are free again");
        CreatureEntity foe = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 2));
        foe.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        foe.setNoAi(true);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(4, 1, 4));
        c.moveTo(at.x, at.y, at.z, 0, 0);
        var there = helper.absoluteVec(new net.minecraft.world.phys.Vec3(4, 1, 2.4));
        foe.moveTo(there.x, there.y, there.z, 0, 0);
        c.setTarget(foe);
        float before = foe.getHealth();
        c.landForTest(MoveRules.Kind.TAIL_SLAM);
        helper.assertTrue(foe.getHealth() < before, "It slams with it");
        helper.succeed();
    }

    // ---- jaws -----------------------------------------------------------------------------------------------------------

    private static Weapon jaws(ServerPlayer p, Piece teeth) {
        Weapon w = new Weapon(UUID.randomUUID(), Design.first(Piece.Family.JAW).with(teeth), Quality.PLAIN, "test", true, Optional.empty());
        Weapons.forTest(p.server, p.getUUID(), b -> b.with(w));
        return w;
    }

    /** {@code Player.attack} as the game calls it, with the blow as ready as it can be, or not at all. */
    private static void bite(ServerPlayer p, LivingEntity at, boolean ready) {
        try { // a mock player isn't ticked, which is what readies a blow
            var f = LivingEntity.class.getDeclaredField("attackStrengthTicker");
            f.setAccessible(true);
            f.setInt(p, ready ? 40 : 0);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        at.invulnerableTime = 0;
        p.attack(at);
    }

    @GameTest(template = "floor", batch = "weapon_jaw")
    public static void jawsTakeTheClawsPlaceAndBiteHarder(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        double reach = p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE), bare = struck(helper, p);
        Weapon claw = give(p, Piece.LONG_HOOK), jaw = jaws(p, Piece.NIPPERS);
        helper.assertTrue(Weapons.act(p, Act.WEAR, claw.id(), p.getUUID(), "") && Weapons.act(p, Act.WEAR, jaw.id(), p.getUUID(), ""), "Worn one after the other");
        helper.assertTrue(Weapons.worn(p).size() == 1 && Weapons.inUse(p).orElseThrow().id().equals(jaw.id()) && book(p).weapon(claw.id()).orElseThrow().wearer().isEmpty(), "The claws came off");
        helper.assertTrue(Math.abs(p.getAttributeValue(Attributes.ATTACK_SPEED) - jaw.stats().rate()) < 1e-6 && p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) == reach, "Their own pace, and no more reach");
        double worn = struck(helper, p), over = jaw.stats().over(bare(p));
        helper.assertTrue(over > 1 && Math.abs(worn / bare - over) < .02, "They hit " + worn / bare + " times as hard, not " + over);

        Genome spits = GenomeEdits.addPart(armed().withParts(armed().parts().stream().filter(x -> !x.partId().contains("mouth_")).toList()), PartDataLoader.INSTANCE.get("primordia:mouth_spitter").orElseThrow());
        Forms.set(p, Optional.of(spits));
        helper.assertTrue(Weapons.worn(p).isEmpty(), "A mouth that shoots wears none");
        helper.assertFalse(Weapons.act(p, Act.WEAR, jaw.id(), p.getUUID(), ""), "And can't put them on");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_jaw")
    public static void onlyAFullBiteHoldsAndNotAgainForAWhile(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        Weapon jaw = jaws(p, Piece.FANGS);
        Weapons.act(p, Act.WEAR, jaw.id(), p.getUUID(), "");
        LivingEntity a = target(helper, 4, 3);
        bite(p, a, false);
        helper.assertFalse(a.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "A hasty bite holds nothing");
        bite(p, a, true);
        var held = a.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        helper.assertTrue(held != null && held.getDuration() <= 10 && a.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0, "A full one holds it still: " + held);
        a.removeAllEffects();
        bite(p, a, true);
        helper.assertFalse(a.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "But not again at once");

        ServerPlayer other = TestPlayers.survival(helper);
        other.moveTo(a.position());
        bite(p, other, true);
        helper.assertFalse(other.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Nor another player, with no war on");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_jaw")
    public static void aCompanionsJawsHold(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        CreatureEntity c = companion(helper, p);
        Weapon jaw = jaws(p, Piece.GRINDERS);
        helper.assertTrue(Weapons.act(p, Act.WEAR, jaw.id(), c.getUUID(), "") && c.claw().isPresent(), "Worn");
        LivingEntity foe = target(helper, 5, 4);
        c.doHurtTarget(foe);
        helper.assertTrue(foe.getHealth() < 100 && foe.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Its bite holds");
        helper.succeed();
    }

    // ---- shooters -------------------------------------------------------------------------------------------------------

    /** Facing south from the north side, with a body that shoots from {@code part}, wearing a crafted shooter with this dart. */
    private static ServerPlayer shooter(GameTestHelper helper, Piece dart, String part) {
        CreatureGameTests.clearArena(helper);
        ServerPlayer p = carver(helper);
        Forms.set(p, Optional.of(shoots(part)));
        PlayerShots.resetForTest(p);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 1.5));
        p.moveTo(at.x, at.y, at.z, 0, 0);
        Weapon w = new Weapon(UUID.randomUUID(), Design.first(Piece.Family.SHOOTER).with(dart), Quality.PLAIN, "test", true, Optional.empty());
        Weapons.forTest(p.server, p.getUUID(), b -> b.with(w));
        helper.assertTrue(Weapons.act(p, Act.WEAR, w.id(), p.getUUID(), ""), "Worn");
        return p;
    }

    private static Genome shoots(String part) {
        Genome g = armed();
        if (part.contains("mouth")) g = g.withParts(g.parts().stream().filter(x -> !x.partId().contains("mouth_")).toList());
        return GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + part).orElseThrow());
    }

    private static void shoot(GameTestHelper helper, ServerPlayer p, LivingEntity at) {
        p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at.position().add(0, at.getBbHeight() * .5, 0));
        PlayerShots.trigger(p, false, true, true);
        helper.assertTrue(PlayerShots.busy(p), "It fired");
    }

    private static double shotFor(ServerPlayer p) { return (1 + SkillRules.PRACTISED) * PlayerShots.made(p).orElseThrow().shooter().worth() * p.getAttributeValue(Attributes.ATTACK_DAMAGE); }

    @GameTest(template = "floor", batch = "weapon_shooter")
    public static void splintersAllLandUpCloseAndHeatThePart(GameTestHelper helper) {
        ServerPlayer p = shooter(helper, Piece.SPLINTERS, "mouth_spitter");
        LivingEntity cow = target(helper, 3.5, 4);
        shoot(helper, p, cow);
        double heat = PlayerShots.strain(p).heat(), want = 1.0 / PlayerShots.made(p).orElseThrow().shooter().rule().shots();
        helper.assertTrue(Math.abs(heat - want) < 1e-6, "It heats by its own shots: " + heat + " of " + want);
        helper.succeedWhen(() -> {
            helper.assertTrue(Math.abs(100 - cow.getHealth() - shotFor(p)) < .05, "All three land: " + (100 - cow.getHealth()) + " of " + shotFor(p));
            helper.assertFalse(cow.hasEffect(MobEffects.POISON), "And it is no spit any more");
        });
    }

    @GameTest(template = "floor", batch = "weapon_shooter")
    public static void aDartGoesThroughArmour(GameTestHelper helper) {
        ServerPlayer p = shooter(helper, Piece.THORN_DART, "quill_back");
        LivingEntity cow = target(helper, 3.5, 4.5);
        cow.getAttribute(Attributes.ARMOR).setBaseValue(15);
        shoot(helper, p, cow);
        double hit = shotFor(p), want = hit - (hit - net.minecraft.world.damagesource.CombatRules.getDamageAfterAbsorb(cow, (float) hit, p.damageSources().mobAttack(p), 15, 0)) * .8;
        helper.succeedWhen(() -> helper.assertTrue(Math.abs(100 - cow.getHealth() - want) < .06, "A fifth of the armour is ignored: " + (100 - cow.getHealth()) + " of " + want + ", bare " + hit));
    }

    @GameTest(template = "floor", batch = "weapon_shooter")
    public static void aLumpSplashesAndKnocksOneOut(GameTestHelper helper) {
        ServerPlayer p = shooter(helper, Piece.PELLET, "acid_sac");
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) for (int y = 4; y < 11; y++) helper.setBlock(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR);
        List<CreatureEntity> troops = new java.util.ArrayList<>();
        for (double x : new double[]{3.5, 4.7}) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 5));
            c.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
            c.setNoAi(true);
            c.enterBattle(1, false, false);
            c.setHealth(.3f);
            var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(x, 1, 5));
            c.moveTo(at.x, at.y, at.z, 0, 0);
            troops.add(c);
        }
        LivingEntity far = target(helper, 6, 1);
        shoot(helper, p, troops.getFirst());
        helper.runAfterDelay(35, () -> {
            helper.assertTrue(troops.stream().filter(CreatureEntity::isKnockedOut).count() == 1 && troops.stream().allMatch(CreatureEntity::isAlive), "One is out cold and the other on its last legs: "
                    + troops.stream().map(c -> c.isKnockedOut() + " " + c.getHealth()).toList());
            helper.assertTrue(troops.stream().allMatch(c -> c.isKnockedOut() || Math.abs(c.getHealth() - .3f) > 1e-4 || c.getHealth() <= 1), "Both were hit");
            helper.assertTrue(far.getHealth() == 100, "Not what stands far off");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "weapon_shooter")
    public static void aShooterNeedsAnOlderPartToShootFrom(GameTestHelper helper) {
        ServerPlayer p = shooter(helper, Piece.SPLINTERS, "acid_sac");
        Weapon w = PlayerShots.made(p).orElseThrow(), claw = give(p, Piece.LONG_HOOK);
        helper.assertTrue(Weapons.act(p, Act.WEAR, claw.id(), p.getUUID(), "") && Weapons.worn(p).size() == 2, "Claws go on as well");
        for (Genome g : List.of(armed(), shoots("beam_organ"))) {
            Forms.set(p, Optional.of(g));
            helper.assertTrue(PlayerShots.made(p).isEmpty(), "A body with nothing to shoot from, or a beam, shoots without it");
            Weapons.act(p, Act.TAKE_OFF, w.id(), Util.NIL_UUID, "");
            helper.assertFalse(Weapons.act(p, Act.WEAR, w.id(), p.getUUID(), ""), "And can't put it on");
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_shooter")
    public static void aCompanionShootsWithIt(GameTestHelper helper) {
        ServerPlayer p = shooter(helper, Piece.THORN_DART, "acid_sac");
        CreatureEntity c = companion(helper, p);
        c.setGenome(shoots("acid_sac"));
        c.setNoAi(true);
        Weapon w = book(p).weapons().getFirst();
        helper.assertTrue(Weapons.act(p, Act.WEAR, w.id(), c.getUUID(), "") && c.shooter().isPresent() && PlayerShots.made(p).isEmpty(), "Off its chief and on the companion");
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 1.5));
        c.moveTo(at.x, at.y, at.z, 0, 0);
        LivingEntity cow = target(helper, 3.5, 5.5);
        double want = c.getAttributeValue(Attributes.ATTACK_DAMAGE) * w.shooter().creature(dev.primordia.core.companion.Shot.ACID);
        c.looseForTest(cow);
        helper.succeedWhen(() -> helper.assertTrue(Math.abs(100 - cow.getHealth() - want) < .05, "One dart at its sac's pace: " + (100 - cow.getHealth()) + " of " + want));
    }

    // ---- the body's blow and what is held --------------------------------------------------------------------------------

    /** Takes something in hand, as the game would notice it: a mock player isn't ticked. */
    private static void take(ServerPlayer p, ItemStack s) {
        p.setItemInHand(InteractionHand.MAIN_HAND, s);
        try {
            var m = LivingEntity.class.getDeclaredMethod("detectEquipmentUpdates");
            m.setAccessible(true);
            m.invoke(p);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ItemStack enchanted(ServerPlayer p, ItemStack s, net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> e, int level) {
        s.enchant(p.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(e), level);
        return s;
    }

    private static ItemStack enchantedBook(ServerPlayer p, net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> e, int level) {
        return net.minecraft.world.item.EnchantedBookItem.createForEnchantment(new net.minecraft.world.item.enchantment.EnchantmentInstance(
                p.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(e), level));
    }

    /** What a full blow of theirs takes off something without armour. */
    private static double blow(GameTestHelper helper, ServerPlayer p) {
        LivingEntity cow = target(helper, 4, 6);
        p.fallDistance = 0;
        bite(p, cow, true);
        double took = 100 - cow.getHealth();
        cow.discard();
        return took;
    }

    @GameTest(template = "floor", batch = "weapon_held")
    public static void aHeldSwordAddsALittle(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        double body = blow(helper, p), pace = p.getAttributeValue(Attributes.ATTACK_SPEED), half = .5 * (1 + SkillRules.PRACTISED);
        take(p, new ItemStack(Items.IRON_SWORD));
        double sword = blow(helper, p);
        helper.assertTrue(Math.abs(sword - body - half) < .02, "An iron sword adds half a point: " + body + ", " + sword);
        helper.assertTrue(Math.abs(p.getAttributeValue(Attributes.ATTACK_SPEED) - pace) < 1e-6, "At the body's own pace");
        take(p, enchanted(p, new ItemStack(Items.NETHERITE_SWORD), net.minecraft.world.item.enchantment.Enchantments.SHARPNESS, 5));
        helper.assertTrue(Math.abs(blow(helper, p) - body - half) < .02, "And the best there is no more: " + blow(helper, p));
        take(p, enchanted(p, new ItemStack(Items.WOODEN_HOE), net.minecraft.world.item.enchantment.Enchantments.SHARPNESS, 1));
        helper.assertTrue(Math.abs(blow(helper, p) - body - .1) < .02, "A tenth of what an enchantment adds: " + blow(helper, p));
        take(p, new ItemStack(Items.MACE));
        LivingEntity under = target(helper, 4, 6);
        p.setOnGround(false);
        p.fallDistance = 20;
        bite(p, under, true);
        double fell = 100 - under.getHealth();
        p.setOnGround(true);
        p.fallDistance = 0;
        under.discard();
        helper.assertTrue(fell < (body + half) * 1.5 + .1, "A fall with a mace is a critical hit, no more: " + fell);

        take(p, ItemStack.EMPTY);
        helper.assertTrue(Math.abs(blow(helper, p) - body) < .02, "All as it was with the hand empty");
        Weapon claw = give(p, Piece.LONG_HOOK);
        helper.assertTrue(Weapons.act(p, Act.WEAR, claw.id(), p.getUUID(), ""), "Worn");
        double made = blow(helper, p), rate = p.getAttributeValue(Attributes.ATTACK_SPEED);
        helper.assertTrue(made > body, "A made weapon hits harder");
        take(p, enchanted(p, new ItemStack(Items.DIAMOND_SWORD), net.minecraft.world.item.enchantment.Enchantments.SHARPNESS, 5));
        helper.assertTrue(Weapons.inUse(p).isPresent() && Math.abs(blow(helper, p) - made) < .02, "And just as hard with a sword in hand: " + made + ", " + blow(helper, p));
        helper.assertTrue(Math.abs(p.getAttributeValue(Attributes.ATTACK_SPEED) - rate) < 1e-6, "As often");
        helper.succeed();
    }

    /** Whoever has no body yet fights as in Minecraft. */
    @GameTest(template = "floor", batch = "weapon_held")
    public static void withoutABodyASwordIsASword(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.survival(helper);
        p.getInventory().clearContent();
        Forms.set(p, Optional.empty());
        take(p, new ItemStack(Items.IRON_SWORD));
        helper.assertTrue(p.getAttributeValue(Attributes.ATTACK_DAMAGE) == 6 && Math.abs(p.getAttributeValue(Attributes.ATTACK_SPEED) - 1.6) < 1e-6, "Six, 1.6 times a second");
        helper.assertTrue(Weapons.openTier(p) == 0, "And shapes no weapons");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_held")
    public static void aCreatureShapesBone(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        var d = Evolution.get(p);
        Evolution.set(p, d.withStages(d.stages().withCompleted(new HashSet<>(List.of(Stage.TIDE_POOL)))));
        p.setData(Primordia.FORM, Forms.get(p).withStage(Stage.CREATURE));
        helper.assertTrue(Weapons.openTier(p) == CarvingRules.CREATURE_TIER, "Bone, not " + Weapons.openTier(p));
        p.getInventory().add(new ItemStack(Items.BONE, 20));
        p.getInventory().add(new ItemStack(Items.CHARCOAL, 2));
        helper.assertTrue(Weapons.act(p, Act.MAKE, Util.NIL_UUID, Util.NIL_UUID, Design.FIRST.code()), "Made");
        UUID id = book(p).weapons().get(0).id();
        helper.assertTrue(Weapons.act(p, Act.WEAR, id, p.getUUID(), "") && Weapons.inUse(p).isPresent(), "And worn");
        helper.assertTrue(book(p).canMake(Design.of(Piece.LONG_HOOK), Weapons.openTier(p)) == WeaponBook.Bar.TIER_CLOSED, "Iron waits for a tribe");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "weapon_held")
    public static void booksGoOnAtAnAnvil(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        BlockPos anvil = helper.absolutePos(new BlockPos(2, 1, 1));
        helper.setBlock(new BlockPos(2, 1, 1), net.minecraft.world.level.block.Blocks.ANVIL);
        ItemStack sharp = enchantedBook(p, net.minecraft.world.item.enchantment.Enchantments.SHARPNESS, 5);
        p.giveExperienceLevels(20);
        helper.assertFalse(dev.primordia.neoforge.weapon.WeaponBooks.use(p, sharp, anvil), "Not with no weapon on");
        Weapon claw = give(p, Piece.LONG_HOOK);
        Weapons.act(p, Act.WEAR, claw.id(), p.getUUID(), "");
        double plain = blow(helper, p);
        helper.assertTrue(dev.primordia.neoforge.weapon.WeaponBooks.use(p, sharp, anvil), "On it goes");
        helper.assertTrue(sharp.isEmpty() && p.experienceLevel == 5, "For the book and 15 levels, leaving " + p.experienceLevel);
        Weapon has = Weapons.inUse(p).orElseThrow();
        helper.assertTrue(has.enchants().equals(java.util.Map.of(dev.primordia.core.weapon.Enchant.SHARPNESS, 3)), "Level III is the most: " + has.enchants());
        helper.assertTrue(Math.abs(blow(helper, p) / plain - 1.06) < .01, "6% harder: " + blow(helper, p) / plain);
        ItemStack smite = enchantedBook(p, net.minecraft.world.item.enchantment.Enchantments.SMITE, 1), fire = enchantedBook(p, net.minecraft.world.item.enchantment.Enchantments.FIRE_ASPECT, 2);
        helper.assertFalse(dev.primordia.neoforge.weapon.WeaponBooks.use(p, smite, anvil), "Only one that adds damage");
        helper.assertTrue(!smite.isEmpty() && p.experienceLevel == 5, "And a no costs nothing");
        helper.assertTrue(dev.primordia.neoforge.weapon.WeaponBooks.use(p, fire, anvil), "Fire as well");
        LivingEntity cow = target(helper, 4, 6);
        bite(p, cow, true);
        helper.assertTrue(cow.getRemainingFireTicks() > 40 && cow.getRemainingFireTicks() <= 60, "It burns for three seconds: " + cow.getRemainingFireTicks());
        var codec = dev.primordia.neoforge.weapon.WeaponsData.BOOK;
        var ops = p.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        var kept = codec.encodeStart(ops, book(p)).getOrThrow();
        helper.assertTrue(codec.parse(ops, kept).getOrThrow().equals(book(p)), "And a save keeps it");
        ServerPlayer other = TestPlayers.survival(helper);
        Forms.set(other, Optional.of(armed()));
        other.setHealth(other.getMaxHealth());
        other.invulnerableTime = 0;
        other.setRemainingFireTicks(0);
        bite(p, other, true);
        helper.assertTrue(other.getRemainingFireTicks() <= 0, "Another player is not set alight in peace");
        helper.succeed();
    }

    /** Skill, talents, outfit and books together come to 60% at a boss, and an arrow gets half and topples nobody. */
    @GameTest(template = "floor", batch = "weapon_held")
    public static void aBossHoldsDownWhatIsLearntAndArrows(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(4, 1, 3));
        p.moveTo(at.x, at.y, at.z, 0, 0);
        CreatureEntity apex = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 6));
        apex.setGenome(armed());
        apex.setNoAi(true);
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        LivingEntity cow = target(helper, 6, 6);
        Skills.set(p.server, p.getUUID(), Skill.CLAWS, 300);
        double gain = raised(p, cow, 1), more = raised(p, cow, 1.5), boss = raised(p, apex, 1), held = raised(p, apex, 1.5), made = 1 + dev.primordia.core.skill.SkillRules.PRACTISED;
        helper.assertTrue(Math.abs(gain - made) < .01 && Math.abs(more - 1.5 * made) < .02, "All of it on a cow: " + gain + ", " + more);
        helper.assertTrue(Math.abs(boss - made) < .01 && Math.abs(held - 1.6) < .01, "At a boss no more than 60%: " + boss + ", " + held);
        double bar = apex.staggerFill();
        var arrow = new net.minecraft.world.entity.projectile.Arrow(helper.getLevel(), p, new ItemStack(Items.ARROW), null);
        apex.invulnerableTime = 0;
        apex.hurt(helper.getLevel().damageSources().arrow(arrow, p), 20);
        helper.assertTrue(apex.staggerFill() == bar, "An arrow fills no stagger bar");
        helper.succeed();
    }

    /** What a hit is raised to by the time everything a player has learnt is on it, with {@code besides} more from elsewhere. */
    private static double raised(ServerPlayer p, LivingEntity at, double besides) {
        double[] amount = {0};
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent> first = e -> { if (e.getEntity() == at) dev.primordia.neoforge.skill.Learnt.raise(e, besides); };
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent> last = e -> { if (e.getEntity() == at) { amount[0] = e.getAmount(); e.setCanceled(true); } };
        double[] before = {0};
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent> start = e -> { if (e.getEntity() == at) before[0] = e.getAmount(); };
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent.class, start);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent.class, first);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent.class, last);
        try {
            at.invulnerableTime = 0;
            at.hurt(p.damageSources().playerAttack(p), 10);
        } finally {
            NeoForge.EVENT_BUS.unregister(start);
            NeoForge.EVENT_BUS.unregister(first);
            NeoForge.EVENT_BUS.unregister(last);
        }
        return amount[0] / before[0];
    }

    @GameTest(template = "floor", batch = "weapon_held")
    public static void theChangeIsToldOnce(GameTestHelper helper) {
        ServerPlayer p = carver(helper);
        p.getPersistentData().remove(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
        take(p, new ItemStack(Items.APPLE));
        helper.assertFalse(told(p), "An apple is no news");
        take(p, new ItemStack(Items.STONE_SWORD));
        helper.assertTrue(told(p), "A sword is");
        helper.succeed();
    }

    private static boolean told(ServerPlayer p) { return p.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG).getBoolean("primordia_body_blow"); }
}
