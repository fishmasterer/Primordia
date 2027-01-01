package dev.primordia.neoforge.test;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals.Style;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.ChiefPower;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.WhistleOrderPayload;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.tribe.CampStores;
import dev.primordia.neoforge.tribe.ChiefPowers;
import dev.primordia.neoforge.tribe.RivalCamps;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.RivalTotemBlock;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeCards;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeTools;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The chief's two powers ({@link ChiefPowers}): what each does, when it is refused, and whom it leaves alone. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ChiefPowersGameTests {
    private ChiefPowersGameTests() {}

    private static final ChiefPower.Kind DIET = ChiefPower.Kind.DIET, PATH = ChiefPower.Kind.PATH;

    /** A chief in the Tribe stage, whistle in hand, with a tribe of one that eats and plays so. Its Totem spot is 1,1,1. */
    private static Tribe led(GameTestHelper helper, ServerPlayer p, Diet diet, Style style) {
        for (int x = 0; x < 8; x++) for (int y = 1; y < 5; y++) for (int z = 0; z < 8; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        UUID id = UUID.randomUUID();
        CreatureEntity c = creature(helper, new BlockPos(1, 1, 5));
        Ownership.assign(c, Owner.settlement(id));
        Tribe t = new Tribe(id, p.getUUID(), "Power Tribe", new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, diet, Set.of(), style), 10, List.of(new TribeMember(c.getUUID(), TribeMember.Kind.KIN, Roles.IDLE, 1)), 0, 0, 0,
                TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, 1);
        TribeSavedData.get(p.server).put(t);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        p.setData(Primordia.FORM, Forms.get(p).withStage(Stage.TRIBE));
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Primordia.BONE_WHISTLE.get()));
        p.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 3.5)));
        return t;
    }

    private static CreatureEntity creature(GameTestHelper helper, BlockPos at) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), at);
        c.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        c.setNoAi(true);
        return c;
    }

    private static RivalTribe rival(GameTestHelper helper, Tribe t, BlockPos camp) {
        BlockPos abs = helper.absolutePos(camp);
        RivalTribe r = RivalTribe.appear(UUID.randomUUID(), t.id(), 0, "Ash", 3, UUID.randomUUID(), Diet.OMNIVORE, 0,
                new Tribe.Totem(t.totem().dim(), abs.getX(), abs.getY(), abs.getZ()), 6);
        RivalSavedData.get(helper.getLevel().getServer()).put(r);
        RivalTotemBlock.place(helper.getLevel(), abs);
        return r;
    }

    private static CreatureEntity guard(GameTestHelper helper, UUID rival, BlockPos at) {
        CreatureEntity c = creature(helper, at);
        c.getPersistentData().putUUID(RivalCamps.TAG_RIVAL, rival);
        return c;
    }

    private static Tribe now(ServerPlayer p, Tribe t) { return TribeSavedData.get(p.server).get(t.id()).orElseThrow(); }

    private static RivalTribe now(ServerPlayer p, RivalTribe r) { return RivalSavedData.get(p.server).get(r.id()).orElseThrow(); }

    private static void done(GameTestHelper helper, Tribe... tribes) {
        var server = helper.getLevel().getServer();
        for (Tribe t : tribes) {
            RivalSavedData.get(server).forgetTribe(t.id());
            TribeSavedData.get(server).remove(t.id());
        }
        helper.getLevel().getEntitiesOfClass(CreatureEntity.class, helper.getBounds().inflate(4)).forEach(CreatureEntity::discard);
        helper.succeed();
    }

    /** The same with its Totem spot and chief well above the arena, so the search round it finds no other test's crops or water. */
    private static Tribe ledAloft(GameTestHelper helper, ServerPlayer p, Diet diet) {
        Tribe t = led(helper, p, diet, Style.KINDRED);
        BlockPos at = helper.absolutePos(new BlockPos(1, ALOFT, 1));
        t = new Tribe(t.id(), t.chief(), t.name(), new Tribe.Totem(t.totem().dim(), at.getX(), at.getY(), at.getZ()), t.copy(), t.food(), t.members(), 0, 0, 0,
                t.freeHatched(), t.nextFreeHatch(), 0, 0, 1);
        TribeSavedData.get(p.server).put(t);
        p.moveTo(helper.absoluteVec(new Vec3(3.5, ALOFT, 3.5)));
        return t;
    }

    private static final int ALOFT = 40;

    /** Unripe crops ripen once a day; with none the day is not spent, and founding again refreshes nothing. */
    @GameTest(template = "floor", batch = "chief_rain")
    public static void ripeningRainRipensOnceADay(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe t = ledAloft(helper, p, Diet.HERBIVORE);
        helper.assertFalse(ChiefPowers.use(p, DIET), "Nothing to ripen");
        helper.assertTrue(ChiefPowers.view(p).dietReady() && ChiefPowers.view(p).diet().equals("ripening_rain"), "so it is not spent: " + ChiefPowers.view(p));
        BlockPos crop = new BlockPos(2, ALOFT, 1);
        helper.setBlock(crop.below(), Blocks.FARMLAND);
        helper.setBlock(crop, Blocks.WHEAT);
        WhistleOrderPayload.give(p, dev.primordia.core.companion.OrderWheel.Entry.DIET_POWER);
        helper.assertTrue(((CropBlock) Blocks.WHEAT).isMaxAge(helper.getBlockState(crop)), "The wheel's wedge ripens the wheat");
        helper.setBlock(crop, Blocks.WHEAT);
        helper.assertFalse(ChiefPowers.use(p, DIET), "Once a day");
        helper.assertTrue(!ChiefPowers.view(p).dietReady() && ChiefPowers.view(p).pathReady(), "The other is still there");
        CompoundTag saved = TribeCards.get(p.server).save(new CompoundTag(), p.server.registryAccess());
        helper.assertTrue(saved.getList("Powers", 10).stream().map(x -> (CompoundTag) x).anyMatch(x -> x.getUUID("Player").equals(p.getUUID())
                && x.getLong("Diet") == dev.primordia.neoforge.clock.WorldClock.day(p.server) && x.getLong("Path") == -1), "The days are saved by player: " + saved);
        helper.setBlock(crop, Blocks.AIR);
        helper.setBlock(crop.below(), Blocks.AIR);
        done(helper, t);
    }

    /** On a phone a chief's compass strip leads to the nearest rival not yet won, and home to the Totem. */
    @GameTest(template = "floor", batch = "chief_compass")
    public static void phoneCompassLeadsToTheNextRival(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe t = led(helper, p, Diet.HERBIVORE, Style.NONE);
        RivalTribe r = rival(helper, t, new BlockPos(6, 1, 6));
        dev.primordia.neoforge.phone.PhoneCompass.here(p, true);
        var marks = dev.primordia.neoforge.voyage.PlanetCompass.forTestsMarks(p).entries();
        helper.assertTrue(marks.stream().anyMatch(e -> e.mark() == dev.primordia.core.voyage.Bearings.Mark.GOAL.ordinal() && e.name().equals(r.name()) && e.x() == r.camp().x() && e.z() == r.camp().z()), "The rival is the goal: " + marks);
        helper.assertTrue(marks.stream().anyMatch(e -> e.mark() == dev.primordia.core.voyage.Bearings.Mark.HOME.ordinal() && e.name().equals(t.name()) && e.x() == t.totem().x()), "The Totem is home: " + marks);
        dev.primordia.neoforge.phone.PhoneCompass.here(p, false);
        helper.setBlock(new BlockPos(6, 1, 6), Blocks.AIR);
        done(helper, t);
    }

    /** What keeps the sky off a place: the lowest blocks over it, and the light that has come down so far. */
    private static String sky(net.minecraft.server.level.ServerLevel level, BlockPos at) {
        StringBuilder over = new StringBuilder();
        for (int y = at.getY(), many = 0; y < level.getMaxBuildHeight() && many < 3; y++) {
            var b = level.getBlockState(at.atY(y));
            if (b.isAir()) continue;
            over.append(b.getBlock()).append(" at ").append(y - at.getY()).append(" up, ");
            many++;
        }
        return at.toShortString() + ", sky light " + level.getBrightness(net.minecraft.world.level.LightLayer.SKY, at) + ", over it " + (over.isEmpty() ? "nothing" : over);
    }

    /** The sea needs open water, and brings fish and food. */
    @GameTest(template = "floor", batch = "chief_sea")
    public static void seasBountyNeedsWater(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe t = ledAloft(helper, p, Diet.OMNIVORE);
        helper.assertFalse(ChiefPowers.use(p, DIET), "No water, no fish");
        for (int x = 2; x < 6; x++) for (int z = 2; z < 5; z++) helper.setBlock(new BlockPos(x, ALOFT - 1, z), Blocks.WATER);
        // The light is worked out beside the game's own thread, so the sky over new water may take a moment to show.
        helper.startSequence().thenWaitUntil(() -> {
            for (int x = 2; x < 6; x++) for (int z = 2; z < 5; z++)
                helper.assertTrue(helper.getLevel().canSeeSky(helper.absolutePos(new BlockPos(x, ALOFT, z))), "The water is not under the open sky yet: " + sky(helper.getLevel(), helper.absolutePos(new BlockPos(x, ALOFT, z))));
        }).thenExecute(() -> {
            helper.assertTrue(ChiefPowers.use(p, DIET), "Twelve open sources will do");
            int fish = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(p.blockPosition()).inflate(8), e -> e.getItem().is(Items.COD) || e.getItem().is(Items.SALMON))
                    .stream().mapToInt(e -> e.getItem().getCount()).sum();
            helper.assertTrue(fish == 8 && now(p, t).food() == 50, "8 fish ashore and 40 food stored: " + fish + ", " + now(p, t).food());
            for (int x = 2; x < 6; x++) for (int z = 2; z < 5; z++) helper.setBlock(new BlockPos(x, ALOFT - 1, z), Blocks.AIR);
            done(helper, t);
        });
    }

    /** The snare holds and hurts wild creatures, kills a giant for no DNA, and leaves pets, kin and players alone. */
    @GameTest(template = "floor", batch = "chief_snare")
    public static void pitSnareTakesOnlyTheWild(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe t = led(helper, p, Diet.CARNIVORE, Style.KINDRED);
        helper.assertTrue(ChiefPowers.use(p, DIET), "Laid at the chief's feet");
        CreatureEntity wild = creature(helper, new BlockPos(4, 1, 3)), pet = creature(helper, new BlockPos(3, 1, 4));
        pet.setTame(true, false);
        pet.setOwnerUUID(UUID.randomUUID());
        CreatureEntity kin = (CreatureEntity) helper.getLevel().getEntity(t.members().get(0).id());
        float was = wild.getHealth(), petWas = pet.getHealth(), kinWas = kin.getHealth(), mine = p.getHealth();
        ChiefPowers.forTestsTick(p.server);
        helper.assertTrue(wild.getHealth() < was && (!wild.isAlive() || wild.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN)), "The wild one is caught");
        helper.assertTrue(pet.getHealth() == petWas && kin.getHealth() == kinWas && p.getHealth() == mine, "A pet, kin and the chief are not");
        CreatureEntity giant = dev.primordia.neoforge.progress.Giants.spawnAt(helper.getLevel(), helper.absolutePos(new BlockPos(4, 1, 4)));
        giant.setNoAi(true);
        int dna = Evolution.get(p).dna();
        ChiefPowers.forTestsTick(p.server);
        helper.assertFalse(giant.isAlive(), "A giant falls at one blow");
        helper.assertTrue(Evolution.get(p).dna() == dna, "and pays no DNA: " + (Evolution.get(p).dna() - dna));
        helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, giant.getBoundingBox().inflate(4), e -> e.getItem().is(Items.BONE)).size() > 0, "but leaves its bones");
        done(helper, t);
    }

    /** Fireworks warm a rival and count as the day's food; not with no rival near. */
    @GameTest(template = "floor", batch = "chief_blossoms")
    public static void skyBlossomsWarmARival(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe t = led(helper, p, Diet.OMNIVORE, Style.KINDRED);
        helper.assertFalse(ChiefPowers.use(p, PATH), "No rival's Totem near");
        RivalTribe r = rival(helper, t, new BlockPos(5, 1, 5));
        int before = Rivals.meter(p.server, r);
        helper.assertTrue(ChiefPowers.use(p, PATH), "Over their Totem");
        helper.assertTrue(Rivals.meter(p.server, r) == before + 20, "They warm by 20: " + before + " to " + Rivals.meter(p.server, r));
        helper.assertTrue(RivalCamps.holdsOff(p.server, r.id()) && Rivals.forTestsFedToday(p.server, r), "They keep the peace, and will listen today");
        ServerPlayer outsider = TestPlayers.mock(helper);
        CreatureEntity guard = guard(helper, r.id(), new BlockPos(4, 1, 5));
        guard.hurt(helper.getLevel().damageSources().playerAttack(outsider), 1);
        helper.assertTrue(RivalCamps.holdsOff(p.server, r.id()), "An outsider's blow does not break the chief's peace");
        guard.invulnerableTime = 0;
        guard.hurt(helper.getLevel().damageSources().playerAttack(p), 1);
        helper.assertFalse(RivalCamps.holdsOff(p.server, r.id()), "The chief's own does");
        Rivals.giveGift(p.server, now(p, r), 1);
        helper.assertTrue(RivalCamps.holdsOff(p.server, r.id()), "Food buys it back");
        Rivals.forTestsSteal(p.server, now(p, r));
        helper.assertFalse(RivalCamps.holdsOff(p.server, r.id()), "and robbing them ends it");
        done(helper, t);
    }

    /**
     * A rival camp is closed to players it doesn't face (25 Dec 2026): they can't break its blocks or Totem, open its
     * stores or hurt its people, unless one has turned on them, and each is told why in its own words.
     */
    @GameTest(template = "floor", batch = "chief_camp_peace")
    public static void aRivalCampIsClosedToOutsiders(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), outsider = TestPlayers.mock(helper);
        Tribe t = led(helper, p, Diet.OMNIVORE, Style.KINDRED);
        RivalTribe r = rival(helper, t, new BlockPos(5, 1, 5));
        helper.assertTrue(Rivals.keptOut(outsider, r) && !Rivals.keptOut(p, r), "Closed to the outsider, open to its own chief");
        BlockPos barrel = new BlockPos(6, 1, 4), abs = helper.absolutePos(barrel), totem = helper.absolutePos(new BlockPos(5, 1, 5));
        helper.setBlock(barrel, Blocks.BARREL);
        var level = helper.getLevel();
        helper.assertTrue(dev.primordia.neoforge.tribe.CampPeace.closedCamp(outsider, level, abs).isPresent()
                && dev.primordia.neoforge.tribe.CampPeace.closedCamp(p, level, abs).isEmpty(), "The camp's ground is closed to the outsider only");
        helper.assertTrue(!outsider.gameMode.destroyBlock(abs) && level.getBlockState(abs).is(Blocks.BARREL), "An outsider can't break its barrel");
        helper.assertTrue(!outsider.gameMode.destroyBlock(totem) && level.getBlockState(totem).is(dev.primordia.neoforge.Primordia.RIVAL_TOTEM.get()), "nor its Totem");
        CreatureEntity guard = guard(helper, r.id(), new BlockPos(4, 1, 5));
        float health = guard.getHealth();
        guard.hurt(level.damageSources().playerAttack(outsider), 2);
        helper.assertTrue(guard.getHealth() == health, "An outsider's blow does nothing");
        guard.setTarget(outsider);
        guard.hurt(level.damageSources().playerAttack(outsider), 2);
        helper.assertTrue(guard.getHealth() < health, "but they may strike back at one that has turned on them");
        guard.setTarget(null);
        guard.invulnerableTime = 0;
        health = guard.getHealth();
        guard.hurt(level.damageSources().playerAttack(p), 2);
        helper.assertTrue(guard.getHealth() < health, "The chief's own blow lands as ever");
        helper.assertTrue(key(Rivals.whyNoDeal(outsider, r)).startsWith("primordia.msg.tribe.rivals.not_your_rival"), "The outsider is told whose rival it is: " + key(Rivals.whyNoDeal(outsider, r)));
        helper.assertTrue(key(Rivals.whyNoTopple(outsider, totem)).startsWith("primordia.msg.tribe.rivals.not_your_totem"), "and so at the Totem: " + key(Rivals.whyNoTopple(outsider, totem)));
        // 0.39.0 playtest: an ally of that tribe was still called its rival.
        dev.primordia.neoforge.faction.Relations.setStance(p.server, dev.primordia.core.faction.Side.tribe(t.id()), dev.primordia.core.faction.Side.tribe(r.id()), dev.primordia.core.faction.Stance.ALLIED, true);
        RivalTribe won = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(), r.camp(), r.members(), r.size(), r.food(), r.totemStanding(),
                r.chiefDownUntil(), r.goodwill(), r.raid(), r.trade(), r.trials(), java.util.Optional.of(RivalTribe.Route.TRIALS));
        helper.assertTrue(key(Rivals.whyNoDeal(outsider, won)).startsWith("primordia.msg.tribe.rivals.not_your_rival_ally"), "Allied, it is called an ally: " + key(Rivals.whyNoDeal(outsider, won)));
        helper.assertTrue(p.gameMode.destroyBlock(abs), "The chief may break the barrel");
        // Once the tribe it faced is gone, the camp is nobody's story and is closed to no one.
        TribeSavedData.get(p.server).remove(t.id());
        helper.assertFalse(Rivals.keptOut(outsider, r), "Open once its tribe is gone");
        done(helper, t);
    }

    private static String key(net.minecraft.network.chat.Component c) {
        return c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc ? tc.getKey() : "";
    }

    /** Raiding a rival camp's barrel by hand is theft: the chief's tribe pays in standing and the peace ends; an outsider is only chased. */
    @GameTest(template = "floor", batch = "chief_stores")
    public static void campStoresAreTheft(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe t = led(helper, p, Diet.OMNIVORE, Style.KINDRED);
        RivalTribe r = rival(helper, t, new BlockPos(5, 1, 5));
        Rivals.giveGift(p.server, now(p, r), 1);
        helper.assertTrue(RivalCamps.holdsOff(p.server, r.id()), "Fed, they keep the peace");
        int before = Rivals.meter(p.server, r);
        CampStores.forTestsRobbed(p, now(p, r), RivalRules.STORE_FULL_THEFT);
        int want = before + now(p, r).personality().attack(RivalRules.METER_THEFT);
        helper.assertTrue(Rivals.meter(p.server, r) == want, "A full haul costs a theft: " + before + " to " + Rivals.meter(p.server, r) + ", wanted " + want);
        helper.assertFalse(RivalCamps.holdsOff(p.server, r.id()), "and robbing their barrel ends the peace");
        ServerPlayer outsider = TestPlayers.mock(helper);
        int mid = Rivals.meter(p.server, r);
        CampStores.forTestsRobbed(outsider, now(p, r), 3);
        helper.assertTrue(Rivals.meter(p.server, r) == mid, "An outsider's theft is not held against the chief's tribe");
        BlockPos barrel = new BlockPos(6, 1, 4);
        helper.setBlock(barrel, Blocks.BARREL);
        if (helper.getBlockEntity(barrel) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity b) b.setItem(0, new ItemStack(Items.BREAD, 5));
        helper.assertTrue(helper.getBlockEntity(barrel) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity b && CampStores.forTestsCount(b) == 5, "Five loaves in the store");
        done(helper, t);
    }

    /** Wild creatures come to the chief's side; a tame one does not, and no player's own is ever a foe. */
    @GameTest(template = "floor", batch = "chief_kin")
    public static void wildKinComeToHelp(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe t = led(helper, p, Diet.OMNIVORE, Style.ADAPTIVE);
        CreatureEntity pet = creature(helper, new BlockPos(5, 1, 3));
        pet.setTame(true, false);
        pet.setOwnerUUID(UUID.randomUUID());
        helper.assertFalse(ChiefPowers.use(p, PATH), "A pet and kin are not wild");
        CreatureEntity wild = creature(helper, new BlockPos(4, 1, 2));
        helper.assertTrue(ChiefPowers.use(p, PATH) && wild.isHelping() && !pet.isHelping(), "The wild one helps");
        Tribe other = new Tribe(UUID.randomUUID(), UUID.randomUUID(), "Other", t.totem(), t.copy(), 0, List.of(), 0, 0, 0, TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, 1);
        TribeSavedData.get(p.server).put(other);
        RivalTribe r = rival(helper, t, new BlockPos(5, 1, 5)), theirs = rival(helper, other, new BlockPos(5, 1, 1));
        helper.assertTrue(RivalCamps.fairGame(p, guard(helper, r.id(), new BlockPos(6, 1, 5))) && !RivalCamps.fairGame(p, guard(helper, theirs.id(), new BlockPos(6, 1, 1)))
                && wild.helped() == p, "It fights the chief's rival, not another tribe's");
        done(helper, t, other);
    }

    /** Ember Pots burn the chief's own rival, its Totem and store, no blocks, and nobody else's rival. */
    @GameTest(template = "floor", batch = "chief_embers")
    public static void emberPotsBurnOnlyTheChiefsRivals(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe t = led(helper, p, Diet.OMNIVORE, Style.HUNTER);
        p.setXRot(90);
        helper.assertFalse(ChiefPowers.use(p, PATH), "Nothing of theirs here");
        Tribe other = new Tribe(UUID.randomUUID(), UUID.randomUUID(), "Other", t.totem(), t.copy(), 0, List.of(), 0, 0, 0, TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, 1);
        TribeSavedData.get(p.server).put(other);
        RivalTribe r = rival(helper, t, new BlockPos(5, 1, 5)), theirs = rival(helper, other, new BlockPos(5, 1, 1));
        CreatureEntity guard = guard(helper, r.id(), new BlockPos(4, 1, 5)), foreign = guard(helper, theirs.id(), new BlockPos(5, 1, 3));
        helper.setBlock(new BlockPos(2, 1, 5), Blocks.OAK_PLANKS);
        float was = guard.getHealth(), foreignWas = foreign.getHealth();
        int meter = Rivals.meter(p.server, r), theirMeter = Rivals.meter(p.server, theirs), food = r.food();
        helper.assertTrue(ChiefPowers.use(p, PATH), "Thrown at the chief's feet");
        helper.assertTrue(guard.getHealth() < was, "Their guard burns");
        helper.assertTrue(TribeTools.blows(r.id()) == ChiefPower.EMBER_TOTEM && now(p, r).food() == Math.max(0, food - ChiefPower.EMBER_FOOD), "Their Totem and store too");
        helper.assertTrue(Rivals.meter(p.server, r) == meter + ChiefPower.EMBER_METER, "They take it badly, once: " + meter + " to " + Rivals.meter(p.server, r));
        helper.assertTrue(foreign.getHealth() == foreignWas && !foreign.isOnFire() && TribeTools.blows(theirs.id()) == 0
                && Rivals.meter(p.server, theirs) == theirMeter, "Another tribe's rival is untouched");
        helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(2, 1, 5));
        helper.assertTrue(BlockPos.betweenClosedStream(new AABB(p.blockPosition()).inflate(8)).noneMatch(b -> helper.getLevel().getBlockState(b).is(Blocks.FIRE)), "No fire is left");
        done(helper, t, other);
    }

    /** Only the chief has them, only in the Tribe stage, and only until the tribe is a town. */
    @GameTest(template = "floor", batch = "chief_who")
    public static void onlyAChiefHasPowers(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), mate = TestPlayers.mock(helper);
        Tribe t = led(helper, p, Diet.CARNIVORE, Style.ADAPTIVE);
        mate.setData(Primordia.FORM, Forms.get(mate).withStage(Stage.TRIBE));
        mate.moveTo(p.position());
        helper.assertTrue(!ChiefPowers.view(mate).held() && !ChiefPowers.use(mate, DIET), "Not a teammate");
        helper.assertTrue(ChiefPowers.view(p).held(), "The chief");
        p.setData(Primordia.FORM, Forms.get(p).withStage(Stage.CIVILIZATION));
        helper.assertTrue(!ChiefPowers.view(p).held() && !ChiefPowers.use(p, DIET), "Not past the Tribe stage");
        done(helper, t);
    }
}
