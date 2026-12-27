package dev.primordia.neoforge.test;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.weapon.CarvingRules;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.WeaponActPayload.Act;
import dev.primordia.neoforge.tribe.RivalRaids;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.weapon.WeaponBlows;
import dev.primordia.neoforge.weapon.Weapons;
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
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.stage.Stages;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

import java.util.Optional;
import java.util.UUID;

/** Weapons of pieces (docs/weapon-parts.md): owning, making, wearing, fighting with and winning them. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class WeaponGameTests {
    private WeaponGameTests() {}

    private static Genome armed() {
        Genome g = Presets.ALL.get("starter").apply(UUID.randomUUID());
        return Weapons.hasArms(Optional.of(g)) ? g : GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:arm_claw").orElseThrow());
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
        p.setData(Primordia.FORM, Forms.get(p).withStage(Stage.TRIBE));
        Forms.set(p, Optional.of(armed()));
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
        helper.assertTrue(book(p).weapons().size() == 1 && book(p).stamina() < CarvingRules.maxStamina(CarvingRules.FIRST_SKILL), "One weapon, and tired");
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
        helper.assertTrue(p.getAttributeValue(Attributes.ATTACK_SPEED) == rate && p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) == reach, "All gone again");

        Weapons.act(p, Act.WEAR, w.id(), p.getUUID(), "");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        Forms.applyStats(p);
        helper.assertTrue(p.getAttributeValue(Attributes.ATTACK_SPEED) == rate, "Nothing while something is held");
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
        double spiked = 20 - z.getHealth(), hit = 5 * spike.stats().over(bare(p));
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
        Weapons.forTest(p.server, p.getUUID(), b -> new WeaponBook(java.util.Map.of(Piece.TWIN_SPUR, 160.0), b.skill(), b.stamina(), b.weapons(), b.designs()));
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
        var msg = new dev.primordia.neoforge.network.SyncFormPayload(7, Optional.of(armed()), false, Stage.TRIBE, 0, "water", Design.FIRST.code());
        var buf = io.netty.buffer.Unpooled.buffer();
        dev.primordia.neoforge.network.SyncFormPayload.STREAM_CODEC.encode(buf, msg);
        var back = dev.primordia.neoforge.network.SyncFormPayload.STREAM_CODEC.decode(buf);
        helper.assertTrue(back.born().equals("water") && back.weapon().equals(Design.FIRST.code()) && buf.readableBytes() == 0, "Each in its own place");
        helper.succeed();
    }
}
