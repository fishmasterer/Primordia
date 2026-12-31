package dev.primordia.neoforge.test;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Rival tribes in the world: appearing as the tribe grows, saving, and the rival Totem. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RivalGameTests {
    private RivalGameTests() {}

    static Tribe tribe(GameTestHelper helper, int members) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        Tribe t = Tribe.found(UUID.randomUUID(), UUID.randomUUID(), "Test Tribe",
                new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 0, 0, 0);
        List<TribeMember> list = new java.util.ArrayList<>();
        for (int i = 0; i < members; i++) list.add(new TribeMember(UUID.randomUUID(), TribeMember.Kind.KIN, "idle", i));
        // Two Dens' worth of room, so a test tribe can reach the 8 that releases the later rivals.
        t = new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), t.food(), list, 2, 0, 0, t.freeHatched(),
                t.nextFreeHatch(), 0, t.foundedDay(), members);
        TribeSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    @GameTest(template = "floor", batch = "rivals")
    public static void rivalsAllSettleAtFounding(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe big = tribe(helper, 3);
        List<RivalTribe> all = Rivals.appear(server, big);
        helper.assertTrue(all.size() == 5 && all.get(0).members() == 6 && !all.get(0).placed(), "five rivals at founding, the first of 6, camps not built yet");
        helper.assertTrue(all.get(2).size() == 8 && all.get(4).size() == 12, "the last of 12");
        helper.assertTrue(Rivals.appear(server, big).size() == 5, "no extra rivals on a second check");
        double d = Math.hypot(all.get(1).camp().x() - big.totem().x(), all.get(1).camp().z() - big.totem().z());
        helper.assertTrue(d >= 150 && d <= 400, "camp 150 to 400 blocks away, was " + d);
        helper.assertTrue(Rivals.board(server, big.id()).total() == 5 && Rivals.board(server, big.id()).needed() == 5
                && Rivals.board(server, big.id()).won() == 0, "board 0 of 5 needed, 5 nearby");
        // The game itself never waits for the land to be read, and finds the same places.
        Rivals.forget(server, big.id());
        var appearing = Rivals.forTestsAppearing(server, big);
        int turns = 1;
        for (long limit = System.nanoTime() + 60_000_000_000L; !appearing.getAsBoolean(); turns++) {
            helper.assertTrue(System.nanoTime() < limit, "The search comes to an end");
            java.util.concurrent.locks.LockSupport.parkNanos(200_000);
        }
        helper.assertTrue(turns > 1 && Rivals.of(server, big.id()).stream().map(r -> r.name() + r.camp()).toList().equals(all.stream().map(r -> r.name() + r.camp()).toList()), "The same five in " + turns + " turns");
        helper.succeed();
    }

    /** Two rivals of one species used to share its name, and nothing could tell them apart (Sky, 28 Dec 2026). */
    @GameTest(template = "floor", batch = "rivals")
    public static void noTwoRivalsShareAName(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, 3);
        List<RivalTribe> all = Rivals.appear(server, t);
        helper.assertTrue(all.stream().map(RivalTribe::name).distinct().count() == 5, "Five names: " + all.stream().map(RivalTribe::name).toList());
        helper.assertTrue(all.equals(RivalSavedData.get(server).of(t.id())), "What settles is what is kept");
        // An older world that has two of one name: the first keeps it, and the other's new one stays.
        var reg = helper.getLevel().registryAccess();
        var saved = RivalSavedData.get(server).save(new net.minecraft.nbt.CompoundTag(), reg);
        for (var r : saved.getList("Rivals", net.minecraft.nbt.Tag.TAG_COMPOUND))
            if (((net.minecraft.nbt.CompoundTag) r).getUUID("Tribe").equals(t.id())) ((net.minecraft.nbt.CompoundTag) r).putString("Name", "Belnok Tribe");
        saved.putInt(dev.primordia.neoforge.save.Versioned.TAG, 5);
        RivalSavedData old = RivalSavedData.load(saved, reg);
        List<String> names = old.of(t.id()).stream().map(RivalTribe::name).toList();
        helper.assertTrue(names.get(0).equals("Belnok Tribe") && names.stream().distinct().count() == 5, "Each has its own: " + names);
        List<String> again = RivalSavedData.load(old.save(new net.minecraft.nbt.CompoundTag(), reg), reg).of(t.id()).stream().map(RivalTribe::name).toList();
        helper.assertTrue(again.equals(names), "And keeps it: " + again);
        cleanUp(server, t);
        helper.succeed();
    }

    /** A tribe of three led by {@code p}, with a Totem that stands and food in it. */
    private static Tribe led(GameTestHelper helper, net.minecraft.server.level.ServerPlayer p, int food) {
        Tribe t = tribe(helper, 3);
        t = new Tribe(t.id(), p.getUUID(), t.name(), t.totem(), t.copy(), food, t.members(), 2, 0, 0, t.freeHatched(), t.nextFreeHatch(), 0, t.foundedDay(), 3);
        TribeSavedData.get(p.server).put(t);
        BlockPos at = new BlockPos(1, 1, 1);
        helper.setBlock(at, Primordia.TOTEM.get());
        ((dev.primordia.neoforge.tribe.TotemBlockEntity) helper.getBlockEntity(at)).setTribe(t.id());
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(5.5, 1, 5.5)));
        return t;
    }

    private static void meter(net.minecraft.server.MinecraftServer server, RivalTribe r, int to) {
        dev.primordia.neoforge.faction.Relations.change(server, dev.primordia.core.faction.Side.tribe(r.tribe()),
                dev.primordia.core.faction.Side.tribe(r.id()), to - Rivals.meter(server, r));
    }

    /** A cold rival's thief comes once a day and only to a chief at home; a blow turns it, and it drops what it took. */
    @GameTest(template = "floor", batch = "rival_thieves", timeoutTicks = 200)
    public static void aFoodThiefStealsRunsAndDropsIt(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var spawning = server.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING);
        boolean spawned = spawning.get(); // a test world has it off, which keeps thieves home as well
        spawning.set(true, server);
        try {
            foodThief(helper, server);
        } finally {
            spawning.set(spawned, server);
        }
        helper.succeed();
    }

    private static void foodThief(GameTestHelper helper, net.minecraft.server.MinecraftServer server) {
        var p = TestPlayers.mock(helper);
        Tribe t = led(helper, p, 50);
        RivalTribe r = rivalAt(helper, t, new BlockPos(5, 1, 1));
        for (RivalTribe x : Rivals.of(server, t.id())) meter(server, x, x.id().equals(r.id()) ? -30 : 0);
        long morning = 24_000L * 40 + 3_000;
        var home = p.position();
        p.moveTo(home.add(200, 0, 0));
        dev.primordia.neoforge.tribe.FoodThieves.dayRoll(server, 1, morning);
        helper.assertTrue(dev.primordia.neoforge.tribe.FoodThieves.forTestsThief(t.id()) == null, "None with the chief away");
        p.moveTo(home);
        // It sets out from beyond the arena: load that ground first, as a chief at home would have.
        BlockPos far = helper.absolutePos(new BlockPos(1, 1, 1));
        for (int x = 0; x <= 32; x += 16) helper.getLevel().getChunkAt(far.offset(x, 0, 0));
        dev.primordia.neoforge.tribe.FoodThieves.dayRoll(server, 1, morning + 2_000);
        var thief = dev.primordia.neoforge.tribe.FoodThieves.forTestsThief(t.id());
        helper.assertTrue(thief != null && dev.primordia.neoforge.tribe.RivalCamps.rivalOf(thief).isEmpty(), "One when the chief is back, and no member of the camp");
        thief.setTarget(p);
        helper.assertTrue(thief.getTarget() == null, "It fights nobody");
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        thief.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        dev.primordia.neoforge.tribe.FoodThieves.check(server);
        int store = RivalSavedData.get(server).get(r.id()).orElseThrow().food();
        helper.assertTrue(TribeSavedData.get(server).get(t.id()).orElseThrow().food() == 30 && store == r.food() + 20, "It takes 20 food to its own store");
        helper.assertFalse(dev.primordia.neoforge.tribe.NightProwlers.isProwler(thief), "and the tribe lets it run");
        thief.invulnerableTime = 0;
        thief.hurt(helper.getLevel().damageSources().playerAttack(p), 1);
        helper.assertTrue(TribeSavedData.get(server).get(t.id()).orElseThrow().food() == 50
                && RivalSavedData.get(server).get(r.id()).orElseThrow().food() == r.food(), "Struck, it drops the food");
        helper.assertTrue(Rivals.meter(server, r) == -30 && RivalSavedData.get(server).get(r.id()).orElseThrow().members() == r.members(), "and nobody holds it against anyone");
        thief.discard();
        dev.primordia.neoforge.tribe.FoodThieves.check(server);
        RivalSavedData again = RivalSavedData.load(RivalSavedData.get(server).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()), server.registryAccess());
        helper.assertTrue(again.lastThiefDay(t.id()) == 40, "The day is saved");
        dev.primordia.neoforge.tribe.FoodThieves.dayRoll(server, 1, morning + 4_000);
        helper.assertTrue(dev.primordia.neoforge.tribe.FoodThieves.forTestsThief(t.id()) == null, "One a day");
        RivalSavedData.get(server).forgetTribe(t.id());
        TribeSavedData.get(server).remove(t.id());
    }

    /** A won rival hands its chief a paid stake and a beaded piece, once; what an absent chief is owed waits and is saved. */
    @GameTest(template = "floor", batch = "rival_spoils")
    public static void aWonRivalHandsOverItsCraft(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        Tribe t = led(helper, p, 50);
        RivalTribe r = rivalAt(helper, t, new BlockPos(5, 1, 1));
        var away = new Tribe(t.id(), UUID.randomUUID(), t.name(), t.totem(), t.copy(), t.food(), t.members(), 2, 0, 0, t.freeHatched(), t.nextFreeHatch(), 0, t.foundedDay(), 3);
        TribeSavedData.get(server).put(away);
        meter(server, r, 90);
        RivalSavedData.get(server).put(new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(), r.camp(),
                r.members(), r.size(), r.food(), true, 0, 0, null, null, new RivalTribe.Trials(2, -1), null));
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalMeetings.forTestsAccept(server, r.id()), "At 90 it joins");
        helper.assertTrue(RivalSavedData.get(server).get(r.id()).orElseThrow().won(), "Won with the chief away");
        RivalSavedData again = RivalSavedData.load(RivalSavedData.get(server).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()), server.registryAccess());
        helper.assertTrue(again.spoilsOwed().contains(r.id()), "What it owes is saved");
        TribeSavedData.get(server).put(t); // the chief is back
        for (int i = 0; i < 2; i++) dev.primordia.neoforge.tribe.Spoils.check(server);
        var items = p.getInventory().items;
        var stakes = items.stream().filter(s -> s.has(dev.primordia.neoforge.tribe.TribeHuts.STAKE.get())).toList();
        helper.assertTrue(stakes.size() == 1 && stakes.get(0).get(dev.primordia.neoforge.tribe.TribeHuts.STAKE.get()).paid()
                && stakes.get(0).get(dev.primordia.neoforge.tribe.TribeHuts.STAKE.get()).tribe().equals(t.id()), "One stake, paid for");
        helper.assertTrue(items.stream().filter(s -> dev.primordia.neoforge.tribe.Outfits.bead(s).isPresent()).count() == 1, "One beaded piece");
        helper.assertTrue(RivalSavedData.get(server).spoilsOwed().isEmpty() || !RivalSavedData.get(server).spoilsOwed().contains(r.id()), "and nothing more is owed");
        // A second win before that stake is placed: the first counts as a hut, so a kind at its limit is not handed over twice.
        var kind = dev.primordia.core.tribe.HutKind.parse(stakes.get(0).get(dev.primordia.neoforge.tribe.TribeHuts.STAKE.get()).hut()).orElseThrow();
        if (kind.limit() == 1) helper.assertTrue(dev.primordia.neoforge.tribe.Spoils.hut(server, r).orElseThrow() != kind, "Not the same hut again: " + kind);
        RivalSavedData.get(server).forgetTribe(t.id());
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    /** The mark over a rival's Totem: its mood, near it only, to its own tribe's side; anyone else sees whose rival it is. */
    @GameTest(template = "floor", batch = "rivals")
    public static void aRivalsMoodShowsNearItsTotem(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        var stranger = TestPlayers.mock(helper);
        Tribe t = led(helper, p, 0);
        stranger.moveTo(p.position());
        RivalTribe r = rivalAt(helper, t, new BlockPos(5, 1, 1));
        meter(server, r, -70);
        // Other tests' rivals stand in the arenas next door and now show as someone else's, so look at this Totem's mark only.
        BlockPos totem = helper.absolutePos(new BlockPos(5, 1, 1));
        var marks = dev.primordia.neoforge.tribe.RivalMoods.build(p).marks().stream().filter(m -> m.totem().equals(totem)).toList();
        helper.assertTrue(marks.size() == 1 && marks.get(0).mood() == dev.primordia.core.tribe.RivalRules.Mood.HOSTILE && !marks.get(0).won()
                && marks.get(0).owner().isEmpty(), "One hostile mark: " + marks);
        var theirs = dev.primordia.neoforge.tribe.RivalMoods.build(stranger).marks().stream().filter(m -> m.totem().equals(totem)).toList();
        helper.assertTrue(theirs.size() == 1 && !theirs.get(0).owner().isEmpty(), "Someone else sees whose rival it is, not its mood: " + theirs);
        p.moveTo(p.position().add(60, 0, 0));
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalMoods.build(p).marks().stream().noneMatch(m -> m.totem().equals(totem)), "None from 60 blocks off");
        RivalSavedData.get(server).forgetTribe(t.id());
        TribeSavedData.get(server).remove(t.id());
        helper.succeed();
    }

    /** At 90 a rival offers to join, and its chief's yes at the Totem, with an empty hand, wins it. Below that the same use only asks. */
    @GameTest(template = "floor", batch = "rivals")
    public static void aRivalJoinsAtNinety(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        Tribe t = led(helper, p, 0);
        BlockPos camp = new BlockPos(5, 1, 1);
        RivalTribe r = rivalAt(helper, t, camp);
        meter(server, r, 89);
        Rivals.use(p, helper.absolutePos(camp), net.minecraft.world.item.ItemStack.EMPTY);
        helper.assertFalse(RivalSavedData.get(server).get(r.id()).orElseThrow().won(), "Not at 89");
        meter(server, r, 90);
        Rivals.use(p, helper.absolutePos(camp), net.minecraft.world.item.ItemStack.EMPTY);
        helper.assertTrue(RivalSavedData.get(server).get(r.id()).orElseThrow().won(), "At 90 it joins");
        cleanUp(server, t);
        helper.succeed();
    }

    /** The first rival's want: two loads of its food in one day. The first bite of a load too small is a gift. */
    @GameTest(template = "floor", batch = "rivals")
    public static void theHungryOneWantsTwoLoads(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        Tribe t = led(helper, p, 0);
        BlockPos camp = new BlockPos(5, 1, 1);
        RivalTribe r = rivalAt(helper, t, camp);
        helper.assertTrue(r.kind() == dev.primordia.core.tribe.RivalKind.HUNGRY, "The first is hungry");
        meter(server, r, 0);
        var item = java.util.stream.Stream.of(net.minecraft.world.item.Items.BEEF, net.minecraft.world.item.Items.COD, net.minecraft.world.item.Items.SWEET_BERRIES, net.minecraft.world.item.Items.CARROT)
                .filter(i -> Rivals.isAsk(r.wantAsk(), new net.minecraft.world.item.ItemStack(i))).findFirst().orElseThrow();
        p.getInventory().add(new net.minecraft.world.item.ItemStack(item, 40));
        var held = p.getInventory().items.stream().filter(s -> s.is(item)).findFirst().orElseThrow();
        Rivals.use(p, helper.absolutePos(camp), held);
        helper.assertTrue(held.getCount() == 24 && Rivals.meter(server, r) == 0, "One load: " + held.getCount() + ", " + Rivals.meter(server, r));
        Rivals.use(p, helper.absolutePos(camp), held);
        RivalTribe now = RivalSavedData.get(server).get(r.id()).orElseThrow();
        helper.assertTrue(held.getCount() == 8 && now.meeting().met() && Rivals.meter(server, r) == 50, "Two meet its want: " + Rivals.meter(server, r));
        helper.assertTrue(RivalSavedData.forTestsRoundTrip(now).equals(now), "and the save remembers it");
        cleanUp(server, t);
        helper.succeed();
    }

    private static RivalTribe kind(GameTestHelper helper, Tribe t, BlockPos camp, int index) {
        RivalTribe r = rivalAt(helper, t, camp);
        r = new RivalTribe(r.id(), r.tribe(), index, r.name(), r.seed(), r.species(), r.diet(), r.colour(), r.camp(), r.members(), r.size(), r.food(),
                true, 0, 0, null, null, null, null);
        RivalSavedData.get(helper.getLevel().getServer()).put(r);
        return r;
    }

    private static void cleanUp(net.minecraft.server.MinecraftServer server, Tribe t) {
        dev.primordia.neoforge.tribe.RivalMeetings.reset();
        RivalSavedData.get(server).forgetTribe(t.id());
        TribeSavedData.get(server).remove(t.id());
    }

    /** The second rival's: a bout with its best fighter. Only the two can hurt each other, nobody dies, and winning is its want. */
    @GameTest(template = "floor", batch = "rival_bout", timeoutTicks = 1500)
    public static void theProudOneWantsABout(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var level = helper.getLevel();
        var p = TestPlayers.mock(helper);
        Tribe t = led(helper, p, 0);
        RivalTribe r = kind(helper, t, new BlockPos(5, 1, 1), 1);
        meter(server, r, -30);
        var kin = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 4));
        kin.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID()));
        dev.primordia.neoforge.ownership.Ownership.assign(kin, dev.primordia.core.ownership.Owner.settlement(t.id()));
        TribeSavedData.get(server).put(TribeSavedData.get(server).get(t.id()).orElseThrow().join(kin.getUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, 12));
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalMeetings.forTestsBegin(level, r.id(), kin), "The bout begins");
        var foe = dev.primordia.neoforge.tribe.RivalMeetings.forTestsChampion(r.id()).orElseThrow();
        foe.setNoAi(true);
        kin.setNoAi(true);
        float had = foe.getHealth();
        foe.hurt(p.damageSources().playerAttack(p), 5);
        helper.assertTrue(foe.getHealth() == had, "Nobody else can touch it");
        for (int i = 0; i < 60 && dev.primordia.neoforge.tribe.RivalMeetings.forTestsChampion(r.id()).isPresent(); i++) {
            foe.invulnerableTime = 0;
            kin.doHurtTarget(foe);
            if (i % 4 == 3) dev.primordia.neoforge.tribe.RivalMeetings.forTestsTick(server);
        }
        helper.assertTrue(foe.isRemoved() && kin.isAlive(), "It yields and goes, and nobody dies");
        helper.assertTrue(Rivals.meter(server, r) == 20, "The want is worth 50: " + Rivals.meter(server, r));
        helper.assertFalse(RivalSavedData.get(server).get(r.id()).orElseThrow().fights(dev.primordia.neoforge.clock.WorldClock.day(server)), "No more bouts until it has had a song");
        // A chief who walks off gives the bout up, and the kin is as hurt as it was.
        RivalTribe again = kind(helper, t, new BlockPos(5, 1, 1), 1);
        kin.setHealth(4);
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalMeetings.forTestsBegin(level, again.id(), kin), "Another begins");
        helper.assertTrue(kin.getHealth() == kin.getMaxHealth(), "rested");
        p.teleportTo(p.getX() + 100, p.getY(), p.getZ());
        dev.primordia.neoforge.tribe.RivalMeetings.forTestsTick(server);
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalMeetings.forTestsChampion(again.id()).isEmpty() && kin.getHealth() == 4, "It is over: " + kin.getHealth());
        helper.assertTrue(RivalSavedData.get(server).get(again.id()).orElseThrow().fights(dev.primordia.neoforge.clock.WorldClock.day(server)), "and can be fought again at once");
        cleanUp(server, t);
        helper.succeed();
    }

    /** The fourth's: a beast comes while the chief is about, and driving it off is its want and as good as a meal. */
    @GameTest(template = "floor", batch = "rival_beast")
    public static void theFrightenedOneWantsItsBeastGone(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        Tribe t = led(helper, p, 0);
        RivalTribe r = kind(helper, t, new BlockPos(5, 1, 1), 3);
        meter(server, r, -60);
        dev.primordia.neoforge.tribe.RivalMeetings.reset();
        var spawns = server.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING);
        boolean had = spawns.get();
        spawns.set(true, server); // no beast comes where monsters are switched off
        try {
            dev.primordia.neoforge.tribe.RivalMeetings.forTestsTick(server);
        } finally {
            spawns.set(had, server);
        }
        var beast = dev.primordia.neoforge.tribe.RivalMeetings.forTestsBeast(r.id()).orElseThrow();
        helper.assertFalse(Rivals.forTestsFedToday(server, r), "Not fed yet");
        beast.hurt(p.damageSources().playerAttack(p), 10_000);
        if (beast.isAlive()) beast.kill();
        RivalTribe now = RivalSavedData.get(server).get(r.id()).orElseThrow();
        helper.assertTrue(now.meeting().met() && Rivals.meter(server, r) == -10, "Driven off, worth 50: " + Rivals.meter(server, r));
        helper.assertTrue(Rivals.forTestsFedToday(server, now), "and it listens today");
        cleanUp(server, t);
        helper.succeed();
    }

    /** The third's: a full band and not a note missed. The fifth's: its raid beaten back. */
    @GameTest(template = "floor", batch = "rivals")
    public static void aFlawlessSongAndABeatenRaidAreWants(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        Tribe t = led(helper, p, 0);
        RivalTribe r = kind(helper, t, new BlockPos(5, 1, 1), 2);
        meter(server, r, -30);
        p.teleportTo(helper.absolutePos(new BlockPos(4, 1, 2)).getX() + 0.5, p.getY(), helper.absolutePos(new BlockPos(4, 1, 2)).getZ() + 0.5);
        dev.primordia.neoforge.tribe.RivalMusic.reset();
        dev.primordia.neoforge.tribe.RivalMusic.forTestsRun(server, p.getUUID(), r.id(), 4);
        dev.primordia.neoforge.tribe.RivalMusic.forTestsBand(r.id(), dev.primordia.core.tribe.MusicRules.BAND_FULL);
        for (int i = 0; i < 4; i++) dev.primordia.neoforge.tribe.RivalMusic.forTestsAnswer(p, true);
        int song = r.personality().songMeter(dev.primordia.core.tribe.RivalWants.SONG_FULL);
        helper.assertTrue(Rivals.meter(server, r) == -30 + song + 50, "Song and want in one: " + Rivals.meter(server, r));
        RivalTribe war = kind(helper, t, new BlockPos(5, 1, 1), 4);
        meter(server, war, -60);
        var raid = dev.primordia.neoforge.tribe.RivalRaids.start(server, t, war, 600);
        dev.primordia.neoforge.tribe.RivalRaids.endForTests(server, raid, dev.primordia.neoforge.tribe.RivalRaids.Outcome.DEFENDED);
        helper.assertTrue(Rivals.meter(server, war) == -10, "Its raid beaten back: " + Rivals.meter(server, war));
        cleanUp(server, t);
        helper.succeed();
    }

    /** The fifth's raid waits on no night: the chief dares it at its Totem, and it sets out once they are home. */
    @GameTest(template = "floor", batch = "rival_dare")
    public static void aDareBringsTheWarlikeOne(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        Tribe t = led(helper, p, dev.primordia.core.tribe.NightRules.MIN_MEMBERS);
        RivalTribe r = kind(helper, t, new BlockPos(5, 1, 1), 4);
        meter(server, r, -60);
        dev.primordia.neoforge.tribe.RivalMeetings.reset();
        var spawns = server.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING);
        boolean had = spawns.get(), on = dev.primordia.neoforge.tribe.RivalRaids.enabled;
        spawns.set(true, server);
        dev.primordia.neoforge.tribe.RivalRaids.enabled = true;
        try {
            BlockPos totem = helper.absolutePos(new BlockPos(5, 1, 1));
            helper.assertTrue(Rivals.use(p, totem, net.minecraft.world.item.ItemStack.EMPTY), "The first use asks");
            dev.primordia.neoforge.tribe.RivalMeetings.forTestsTick(server);
            helper.assertTrue(dev.primordia.neoforge.tribe.RivalRaids.raidOn(t.id()).isEmpty(), "and brings nobody");
            helper.assertTrue(Rivals.use(p, totem, net.minecraft.world.item.ItemStack.EMPTY), "The second dares");
            double x = p.getX();
            p.teleportTo(x + 200, p.getY(), p.getZ());
            dev.primordia.neoforge.tribe.RivalMeetings.forTestsTick(server);
            helper.assertTrue(dev.primordia.neoforge.tribe.RivalRaids.raidOn(t.id()).isEmpty(), "They wait for the chief to be home");
            p.teleportTo(x, p.getY(), p.getZ());
            dev.primordia.neoforge.tribe.RivalMeetings.forTestsTick(server);
            var raid = dev.primordia.neoforge.tribe.RivalRaids.raidOn(t.id());
            helper.assertTrue(raid.isPresent(), "and then they come");
            dev.primordia.neoforge.tribe.RivalRaids.endForTests(server, raid.get(), dev.primordia.neoforge.tribe.RivalRaids.Outcome.DEFENDED);
            helper.assertTrue(Rivals.meter(server, r) == -10, "Beaten back, its want is met: " + Rivals.meter(server, r));
        } finally {
            spawns.set(had, server);
            dev.primordia.neoforge.tribe.RivalRaids.enabled = on;
        }
        cleanUp(server, t);
        helper.succeed();
    }

    /** A world from before 30 Dec 2026 keeps all it had with a rival, and is held by no rest from then. */
    @GameTest(template = "floor", batch = "rivals")
    public static void anOlderRivalKeepsItsProgress(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        long day = dev.primordia.neoforge.clock.WorldClock.day(server);
        Tribe t = tribe(helper, 1);
        RivalTribe r = rivalAt(helper, t, new BlockPos(3, 1, 3)).trialPassed(0, day, 3).rival();
        RivalSavedData.get(server).put(r);
        meter(server, r, 40);
        var file = RivalSavedData.get(server).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess());
        for (var x : file.getList("Rivals", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            var c = (net.minecraft.nbt.CompoundTag) x;
            if (!c.getUUID("Id").equals(r.id())) continue;
            c.putLong("TrialRetryAt", Long.MAX_VALUE / 2); // its last try of the day was spent
            for (String key : List.of("Deed", "Row", "DeedDay", "Again")) c.getCompound("Meeting").remove(key);
        }
        RivalTribe old = RivalSavedData.load(file, server.registryAccess()).get(r.id()).orElseThrow();
        helper.assertTrue(old.trials().passed() == 1 && old.meeting().met() == r.meeting().met() && old.meeting().songs() == r.meeting().songs() && old.camp().equals(r.camp()), "What passed between them is kept: " + old.meeting());
        helper.assertTrue(old.trialOpen(server.overworld().getGameTime()) && Rivals.meter(server, old) == 40, "and it listens now, as warm as it was");
        TribeSavedData.get(server).remove(t.id());
        RivalSavedData.get(server).forgetTribe(t.id());
        helper.succeed();
    }

    /** Rivals v3 -> v4: songs and route points of an unwon rival are owed to it as meter, and it is paid once. */
    @GameTest(template = "floor", batch = "rivals")
    public static void oldSongsAndLoadsStillCount(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, 1);
        RivalTribe r = rivalAt(helper, t, new BlockPos(3, 1, 3));
        r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(), r.camp(), r.members(), r.size(), r.food(),
                true, 0, 0, null, null, new RivalTribe.Trials(2, -1), null);
        RivalSavedData.get(server).put(r);
        var file = RivalSavedData.get(server).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess());
        file.putInt(dev.primordia.neoforge.save.Versioned.TAG, 3);
        for (var x : file.getList("Rivals", net.minecraft.nbt.Tag.TAG_COMPOUND)) { // as it was saved then
            var trade = new net.minecraft.nbt.CompoundTag();
            trade.putInt("Deliveries", 12);
            trade.putBoolean("Started", true);
            ((net.minecraft.nbt.CompoundTag) x).put("Trade", trade);
        }
        RivalTribe old = RivalSavedData.load(file, server.registryAccess()).get(r.id()).orElseThrow();
        helper.assertTrue(old.meeting().owed() == 60 && old.trade().settle() == RivalTribe.Settle.PACT && old.trials().passed() == 2, "Two songs of three, and twelve points: " + old.meeting());
        RivalSavedData.get(server).put(old);
        meter(server, old, 12);
        Rivals.forTestsPayOwed(server, old);
        helper.assertTrue(Rivals.meter(server, old) == 60 && RivalSavedData.get(server).get(r.id()).orElseThrow().meeting().owed() == 0, "Raised to 60: " + Rivals.meter(server, old));
        meter(server, old, 5);
        Rivals.forTestsPayOwed(server, RivalSavedData.get(server).get(r.id()).orElseThrow());
        helper.assertTrue(Rivals.meter(server, old) == 5, "Once");
        cleanUp(server, t);
        helper.succeed();
    }

    /** Two visits, and the grass on the way there wears to a path that everyone of the tribe is faster on. */
    @GameTest(template = "floor", batch = "rival_trail", skyAccess = true)
    public static void aTrailShowsAfterTwoVisits(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var level = helper.getLevel();
        var p = TestPlayers.mock(helper);
        // Alone in its batch: camps that finished tests left near here would keep their grass.
        for (RivalTribe left : java.util.List.copyOf(RivalSavedData.get(server).all())) RivalSavedData.get(server).forgetTribe(left.tribe());
        Tribe t = led(helper, p, 0);
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
        RivalTribe r = rivalAt(helper, t, new BlockPos(5, 1, 1));
        // A camp far off on paper, with the way there through this floor.
        r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(),
                new Tribe.Totem(t.totem().dim(), at.getX() + 100, at.getY(), at.getZ()), r.members(), r.size(), r.food(), true, 0, 0, null, null, null, null);
        t = new Tribe(t.id(), t.chief(), t.name(), new Tribe.Totem(t.totem().dim(), at.getX() - 100, at.getY(), at.getZ()), t.copy(), t.food(), t.members(), 2, 0, 0,
                t.freeHatched(), t.nextFreeHatch(), 0, t.foundedDay(), 1);
        TribeSavedData.get(server).put(t);
        helper.assertFalse(r.visited().hasTrail(), "One visit shows none");
        r = r.visited().visited();
        helper.assertTrue(r.hasTrail(), "Two do");
        RivalSavedData.get(server).put(r);
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) helper.setBlock(new BlockPos(x, 1, z), net.minecraft.world.level.block.Blocks.GRASS_BLOCK);
        int worn = dev.primordia.neoforge.tribe.RivalMeetings.forTestsPaint(level, t, r, at);
        helper.assertTrue(worn > 6, "The grass wears down: " + worn + ", land of " + dev.primordia.neoforge.claim.Claims.ownerAt(server, level.dimension(), at) + ", top " + level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) + " at " + at);
        p.teleportTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
        double plain = p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        dev.primordia.neoforge.tribe.RivalMeetings.forTestsTick(server);
        double quick = p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        helper.assertTrue(quick > plain * 1.2, "Faster on it: " + plain + " -> " + quick);
        RivalSavedData.get(server).put(new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(), r.camp(), r.members(), r.size(),
                r.food(), true, 0, 0, null, null, null, null));
        dev.primordia.neoforge.tribe.RivalMeetings.forTestsTick(server);
        helper.assertTrue(Math.abs(p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) - plain) < 1e-6, "and as before off it");
        cleanUp(server, t);
        helper.succeed();
    }

    /** Gifts count three a day, and never carry the relation to an alliance on their own. */
    @GameTest(template = "floor", batch = "rivals")
    public static void giftsAreLimited(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        RivalTribe r = Rivals.appear(server, tribe(helper, 1)).get(0);
        int before = Rivals.meter(server, r);
        int counted = 0;
        for (int i = 0; i < 6; i++)
            if (Rivals.giveGift(server, RivalSavedData.get(server).get(r.id()).orElseThrow(), 4) != dev.primordia.core.tribe.RivalRules.GiftTaken.TOO_MANY) counted++;
        helper.assertTrue(counted == dev.primordia.core.tribe.RivalRules.GIFTS_IN_A_ROW, "three in a row, counted " + counted);
        helper.assertTrue(Rivals.giftsLeft(server, r) == 0, "none left until something else is done for it");
        int after = Rivals.meter(server, r);
        helper.assertTrue(after <= Math.max(before, dev.primordia.core.tribe.RivalRules.GIFT_METER_CAP), "meter " + before + " -> " + after);
        helper.succeed();
    }

    /** A rival tribe's members (its chief too) are won with the tribe, never befriended one by one. */
    @GameTest(template = "floor", batch = "rivals")
    public static void rivalMembersCantBeBefriended(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        RivalTribe r = Rivals.appear(server, tribe(helper, 1)).get(0);
        var c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID()));
        c.getPersistentData().putUUID("PrimordiaRival", r.id());
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalCamps.unwonMember(c), "a member of a rival not yet won");
        @SuppressWarnings("removal") var p = TestPlayers.mock(helper);
        c.befriendBy(p);
        helper.assertFalse(c.isTame(), "won't join the player one by one");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rivals")
    public static void rivalSavesAndLoads(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        RivalTribe r = Rivals.appear(server, tribe(helper, 1)).get(0).gift(3).rival()
                .traded(dev.primordia.core.tribe.TribeMarket.fresh(java.util.List.of("minecraft:wheat"), java.util.List.of("minecraft:oak_log"), 3));
        CompoundTag tag = new RivalSavedData().save(new CompoundTag(), server.registryAccess());
        RivalSavedData d = new RivalSavedData();
        d.put(r);
        CompoundTag saved = d.save(new CompoundTag(), server.registryAccess());
        RivalSavedData back = RivalSavedData.load(saved, server.registryAccess());
        helper.assertTrue(back.get(r.id()).orElseThrow().equals(r), "rival round-trips through NBT");
        helper.assertTrue(tag.getList("Rivals", 10).isEmpty(), "empty data saves empty");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rivals")
    public static void breakingTheTotemAndDefeatingTheChiefConquers(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, 1);
        BlockPos camp = new BlockPos(3, 1, 3);
        BlockPos abs = helper.absolutePos(camp);
        RivalTribe r = Rivals.appear(server, t).get(0);
        r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(),
                new Tribe.Totem(t.totem().dim(), abs.getX(), abs.getY(), abs.getZ()), r.members(), r.size(), r.food(),
                true, 0, 0, null, null, null, null);
        RivalSavedData.get(server).put(r);
        helper.setBlock(camp, Primordia.RIVAL_TOTEM.get());
        Rivals.totemBroken(helper.getLevel(), abs, null);
        helper.setBlock(camp, Blocks.AIR);
        UUID id = r.id();
        helper.assertTrue(!RivalSavedData.get(server).get(id).orElseThrow().totemStanding(), "Totem down");
        helper.assertFalse(RivalSavedData.get(server).get(id).orElseThrow().won(), "not won with the chief home");
        Rivals.chiefDefeated(server, id);
        RivalTribe won = RivalSavedData.get(server).get(id).orElseThrow();
        helper.assertTrue(won.wonBy().orElseThrow() == RivalTribe.Route.RAID, "conquered by raid");
        helper.assertTrue(RivalSavedData.get(server).takeOwed(t.chief()) == 150, "offline chief is owed 150 DNA");
        helper.succeed();
    }

    /** The rival Totem stands two blocks tall, and either half going takes the other. */
    @GameTest(template = "floor")
    public static void rivalTotemHasTwoHalves(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        dev.primordia.neoforge.tribe.RivalTotemBlock.place(helper.getLevel(), at);
        // This failed in CI on main (0.26) with something already above the Totem, most likely a rival camp that the
        // background planner built beside another test's tribe; the planner no longer runs on the test server.
        helper.assertTrue(helper.getLevel().getBlockState(at.above()).is(Primordia.RIVAL_TOTEM.get()),
                "upper half placed, found " + helper.getLevel().getBlockState(at.above()));
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalTotemBlock.base(helper.getLevel().getBlockState(at.above()), at.above()).equals(at),
                "the upper half points at the lower");
        helper.getLevel().destroyBlock(at.above(), false);
        helper.assertTrue(helper.getLevel().getBlockState(at).isAir(), "breaking the top takes the Totem down");
        helper.succeed();
    }

    /** Every block every camp kit, mood and turn asks for is a real block with real states. */
    @GameTest(template = "floor")
    public static void campPlansUseRealBlocks(GameTestHelper helper) {
        java.util.Set<String> bad = new java.util.TreeSet<>();
        for (var b : dev.primordia.core.tribe.CampPlan.ALL)
            for (var m : dev.primordia.core.tribe.CampPlan.Mood.values())
                for (int k = 0; k < 4; k++)
                    for (String block : dev.primordia.core.tribe.CampPlan.turned(dev.primordia.core.tribe.CampPlan.camp(b, "light_blue", 3, m), k).values())
                        if (dev.primordia.neoforge.work.Building.stateOf(block).isEmpty()) bad.add(block);
        java.util.List<dev.primordia.core.tribe.CampPlan.Biome> lands = new java.util.ArrayList<>(dev.primordia.core.tribe.CampPlan.ALL);
        dev.primordia.core.tribe.CampPlan.NETHER.forEach(n -> lands.add(n.kit()));
        for (var b : lands) {
            if (dev.primordia.neoforge.work.Building.stateOf(dev.primordia.core.tribe.CampPlan.gate(b)).isEmpty()) bad.add(dev.primordia.core.tribe.CampPlan.gate(b));
            for (var kind : dev.primordia.core.tribe.RivalKind.values())
                for (String block : dev.primordia.core.tribe.CampPlan.turned(dev.primordia.core.tribe.CampPlan.camp(b, "lime", 3, dev.primordia.core.tribe.CampPlan.Mood.CURIOUS, kind), 1).values())
                    if (dev.primordia.neoforge.work.Building.stateOf(block).isEmpty()) bad.add(block);
        }
        helper.assertTrue(bad.isEmpty(), "unknown blocks: " + bad);
        helper.assertTrue(dev.primordia.neoforge.work.Building.stateOf(dev.primordia.core.tribe.CampPlan.TOTEM_UPPER)
                .map(s -> s.is(Primordia.RIVAL_TOTEM.get())).orElse(false), "the Totem's halves resolve");
        helper.succeed();
    }

    /** Each kind of camp stands as it was planned once it is in the world: nothing of it drops off, and its fences join. */
    @GameTest(template = "floor", batch = "wholeCamps", timeoutTicks = 200) // by itself: it stands over the other arenas
    public static void theFiveCampsStandAsPlanned(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos fire = helper.absolutePos(new BlockPos(3, 1, 3)).above(70); // clear of the other tests
        int reach = dev.primordia.core.tribe.CampPlan.REACH + 2;
        for (int x = -reach; x <= reach; x += 8) for (int z = -reach; z <= reach; z += 8) level.getChunk(fire.offset(x, 0, z));
        java.util.Set<String> gone = new java.util.TreeSet<>();
        var dirt = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
        for (var kind : dev.primordia.core.tribe.RivalKind.values()) {
            var plan = dev.primordia.core.tribe.CampPlan.turned(dev.primordia.core.tribe.CampPlan.camp(dev.primordia.core.tribe.CampPlan.TAIGA, "lime", 3,
                    dev.primordia.core.tribe.CampPlan.Mood.CURIOUS, kind), kind.ordinal() % 4);
            dev.primordia.neoforge.tribe.RivalCampBuilder.buildPlan(level, fire, plan, dirt, dirt);
            for (var e : plan.entrySet()) {
                var want = dev.primordia.neoforge.work.Building.stateOf(e.getValue()).orElseThrow();
                var is = level.getBlockState(fire.offset(e.getKey().x(), e.getKey().y(), e.getKey().z()));
                if (!is.is(want.getBlock())) gone.add(kind + " " + e.getKey() + ": " + e.getValue() + " is " + is);
            }
            for (BlockPos p : BlockPos.betweenClosed(fire.offset(-reach - 4, -14, -reach - 4), fire.offset(reach + 4, 20, reach + 4)))
                if (!level.getBlockState(p).isAir()) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        // Its bank of dirt reaches down to the other tests' ground, and would shade what is grown there.
        for (BlockPos p : BlockPos.betweenClosed(fire.offset(-reach - 4, -70, -reach - 4), fire.offset(reach + 4, -15, reach + 4)))
            if (level.getBlockState(p) == dirt) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(fire).inflate(40)).forEach(net.minecraft.world.entity.Entity::discard);
        helper.assertTrue(gone.isEmpty(), gone.size() + " blocks are not as planned: " + gone.stream().limit(6).toList());
        helper.succeed();
    }

    /** An angry camp shuts its gate and opens it once it isn't, and a friendly one flies its guest's colour. */
    @GameTest(template = "floor", batch = "rivals")
    public static void aCampShowsItsMoodAtTheGate(GameTestHelper helper) {
        var level = helper.getLevel();
        Tribe t = tribe(helper, 1);
        for (var m : t.members()) if (level.getEntity(m.id()) != null) level.getEntity(m.id()).discard(); // kin at the gate would have it opened
        RivalTribe r = rivalAt(helper, t, new BlockPos(3, 1, 3));
        int turns = Math.floorMod(r.id().hashCode(), 4);
        var totem = dev.primordia.core.tribe.CampPlan.totem(turns);
        BlockPos fire = helper.absolutePos(new BlockPos(3, 1, 3)).offset(-totem.x(), -totem.y(), -totem.z());
        java.util.function.Function<dev.primordia.core.tribe.CampPlan.Pos, BlockPos> at = p -> {
            var q = dev.primordia.core.tribe.CampPlan.turned(p, turns);
            return fire.offset(q.x(), q.y(), q.z());
        };
        var gap = dev.primordia.core.tribe.CampPlan.GAP.stream().map(at).toList();
        BlockPos flag = at.apply(dev.primordia.core.tribe.CampPlan.GUEST_FLAG);
        gap.forEach(p -> level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2));
        String own = dev.primordia.core.tribe.CampPlan.colour(r.index());
        level.setBlock(flag, dev.primordia.neoforge.work.Building.stateOf(dev.primordia.core.tribe.CampPlan.turn("minecraft:" + own + "_wall_banner[facing=south]", turns)).orElseThrow(), 2);
        var hung = level.getBlockState(flag);

        dev.primordia.neoforge.tribe.RivalCamps.forTestsSigns(level, r, dev.primordia.core.tribe.RivalRules.Mood.HOSTILE);
        helper.assertTrue(gap.stream().allMatch(p -> level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock), "an angry camp's gate is shut");
        helper.assertTrue(level.getBlockState(flag) == hung, "and it flies its own colour");
        dev.primordia.neoforge.tribe.RivalCamps.forTestsSigns(level, r, dev.primordia.core.tribe.RivalRules.Mood.FRIENDLY);
        helper.assertTrue(gap.stream().allMatch(p -> level.getBlockState(p).isAir()), "a friendly camp stands open");
        helper.assertTrue(level.getBlockState(flag).getBlock() instanceof net.minecraft.world.level.block.WallBannerBlock, "with a flag for its guest");
        helper.assertTrue(level.getBlockEntity(flag) instanceof net.minecraft.world.level.block.entity.BannerBlockEntity b && b.getPatterns().layers().size() == 1, "that has the guest's mark on it");
        var old = helper.getBlockState(new BlockPos(3, 1, 3)); // it was put up plain, as in a world saved before the heads
        helper.assertTrue(old.getValue(dev.primordia.neoforge.tribe.RivalTotemBlock.CARVING) == dev.primordia.core.tribe.RivalKind.ofIndex(r.index()).ordinal() + 1, "its Totem has the head of its kind");
        level.setBlock(flag, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        dev.primordia.neoforge.tribe.RivalCamps.forTestsSigns(level, r, dev.primordia.core.tribe.RivalRules.Mood.WARY);
        helper.assertTrue(level.getBlockState(flag).isAir(), "a flag that was taken stays gone");
        RivalSavedData.get(level.getServer()).remove(r.id());
        TribeSavedData.get(level.getServer()).remove(t.id());
        helper.succeed();
    }

    /** A rival with its camp at {@code camp} in the test area, wild species registered. */
    static RivalTribe rivalAt(GameTestHelper helper, Tribe t, BlockPos camp) {
        var server = helper.getLevel().getServer();
        BlockPos abs = helper.absolutePos(camp);
        RivalTribe r = Rivals.appear(server, t).get(0);
        r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(),
                new Tribe.Totem(t.totem().dim(), abs.getX(), abs.getY(), abs.getZ()), r.members(), r.size(), r.food(),
                true, 0, 0, null, null, null, null);
        RivalSavedData.get(server).put(r);
        helper.setBlock(camp, Primordia.RIVAL_TOTEM.get());
        return r;
    }

    @GameTest(template = "floor", batch = "rivals", timeoutTicks = 200)
    public static void campShowsChiefAndGuardsNearAPlayer(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        RivalTribe r = rivalAt(helper, tribe(helper, 1), new BlockPos(3, 1, 3));
        var p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1, 1, 1)));
        helper.succeedWhen(() -> {
            var near = helper.getLevel().getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class,
                    new net.minecraft.world.phys.AABB(helper.absolutePos(new BlockPos(3, 1, 3))).inflate(8),
                    c -> dev.primordia.neoforge.tribe.RivalCamps.rivalOf(c).filter(r.id()::equals).isPresent());
            helper.assertTrue(near.size() == 1 + Math.min(6, r.members()), "chief and guards shown, saw " + near.size());
            helper.assertTrue(near.stream().filter(dev.primordia.neoforge.tribe.RivalCamps::isChief).count() == 1, "one chief");
            helper.assertTrue(near.stream().allMatch(c -> c.groupOwner().isPresent()), "group owned, so Spawnlings are safe");
        });
    }

    @GameTest(template = "floor", batch = "rivals")
    public static void raidAnnouncesAndCanBeCalledOff(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, 1);
        RivalTribe r = rivalAt(helper, t, new BlockPos(3, 1, 3));
        dev.primordia.neoforge.tribe.RivalRaids.reset();
        dev.primordia.neoforge.tribe.RivalRaids.start(server, t, r, 600);
        var view = dev.primordia.neoforge.tribe.RivalRaids.view(server, t.id());
        helper.assertTrue(view.incoming() && view.secondsLeft() > 0 && view.rival().equals(r.name()), "raid banner shows");
        helper.runAfterDelay(20, () -> {
            // the chief is offline, so the raid is called off
            helper.assertTrue(dev.primordia.neoforge.tribe.RivalRaids.raidOn(t.id()).isEmpty(), "called off without the chief");
            helper.succeed();
        });
    }

    /** A performance: the rival chief plays a bar, the chief plays it back, and a good one counts, once a day. */
    @GameTest(template = "floor", batch = "rivals")
    public static void playingTheCalledInstrumentsPassesAPerformance(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, 1);
        RivalTribe r = rivalAt(helper, t, new BlockPos(3, 1, 3));
        var p = TestPlayers.mock(helper);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        var D = dev.primordia.core.tribe.MusicRules.Instrument.DRUM;
        dev.primordia.neoforge.tribe.RivalMusic.reset();
        helper.assertFalse(dev.primordia.neoforge.tribe.RivalMusic.played(p, D), "No performance: the drum is just a drum");
        dev.primordia.neoforge.tribe.RivalMusic.forTestsRun(server, p.getUUID(), r.id(), 4);
        // One failed call is forgiven; the other three are good.
        for (boolean good : List.of(false, true, true, true)) {
            helper.assertTrue(dev.primordia.neoforge.tribe.RivalMusic.forTestsRunning(r.id()), "Still playing");
            dev.primordia.neoforge.tribe.RivalMusic.forTestsAnswer(p, good);
        }
        helper.assertFalse(dev.primordia.neoforge.tribe.RivalMusic.forTestsRunning(r.id()), "The performance is over");
        helper.assertTrue(RivalSavedData.get(server).get(r.id()).orElseThrow().trials().passed() == 1, "and it counts");
        helper.assertTrue(RivalSavedData.get(server).get(r.id()).orElseThrow().trialOpen(server.overworld().getGameTime() + 1), "It would hear another today");
        int once = Rivals.meter(server, r);
        // A stale result (from before a pause) is ignored.
        dev.primordia.neoforge.tribe.RivalMusic.forTestsRested(server, r.id());
        dev.primordia.neoforge.tribe.RivalMusic.forTestsRun(server, p.getUUID(), r.id(), 4);
        long start = dev.primordia.neoforge.tribe.RivalMusic.forTestsAnswer(p, true);
        dev.primordia.neoforge.tribe.RivalMusic.answered(p, start, 0, 0);
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalMusic.forTestsRunning(r.id()), "An old call's result counts for nothing");
        // Two failed calls lose the audience.
        dev.primordia.neoforge.tribe.RivalMusic.forTestsAnswer(p, false);
        dev.primordia.neoforge.tribe.RivalMusic.forTestsAnswer(p, false);
        helper.assertFalse(dev.primordia.neoforge.tribe.RivalMusic.forTestsRunning(r.id()), "Two failed calls end it");
        helper.assertTrue(RivalSavedData.get(server).get(r.id()).orElseThrow().trials().passed() == 1, "and nothing more counts");
        // A full band's song, the second good one today, is worth a third of its thirty.
        dev.primordia.neoforge.tribe.RivalMusic.forTestsRested(server, r.id());
        dev.primordia.neoforge.tribe.RivalMusic.forTestsRun(server, p.getUUID(), r.id(), 4);
        dev.primordia.neoforge.tribe.RivalMusic.forTestsBand(r.id(), dev.primordia.core.tribe.MusicRules.BAND_FULL);
        for (int i = 0; i < 4; i++) dev.primordia.neoforge.tribe.RivalMusic.forTestsAnswer(p, true);
        helper.assertTrue(Rivals.meter(server, r) - once == r.personality().songMeter(10), "A third the second time: " + (Rivals.meter(server, r) - once));
        for (int song = 0; song < 3; song++) {
            dev.primordia.neoforge.tribe.RivalMusic.forTestsRested(server, r.id());
            dev.primordia.neoforge.tribe.RivalMusic.forTestsRun(server, p.getUUID(), r.id(), 4);
            dev.primordia.neoforge.tribe.RivalMusic.forTestsBand(r.id(), dev.primordia.core.tribe.MusicRules.BAND_FULL);
            for (int i = 0; i < 4; i++) dev.primordia.neoforge.tribe.RivalMusic.forTestsAnswer(p, true);
        }
        RivalTribe full = RivalSavedData.get(server).get(r.id()).orElseThrow();
        helper.assertTrue(Rivals.meter(server, r) - once == 2 * r.personality().songMeter(10), "Nothing after the third: " + (Rivals.meter(server, r) - once));
        helper.assertTrue(full.heardEnough(dev.primordia.neoforge.clock.WorldClock.day(server)) && RivalSavedData.forTestsRoundTrip(full).equals(full),
                "It has heard enough today, also after a load: " + full.meeting());
        helper.succeed();
    }

    /** Practice at your own Totem: three good songs of four make the chief Rehearsed, and the tribe gathers faster. */
    @GameTest(template = "floor", batch = "rivals")
    public static void practiceAtHomeRehearsesTheTribe(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        Tribe t = tribe(helper, 1);
        t = new Tribe(t.id(), p.getUUID(), t.name(), t.totem(), t.copy(), t.food(), t.members(), 2, 0, 0, t.freeHatched(),
                t.nextFreeHatch(), 0, t.foundedDay(), 1);
        TribeSavedData.get(server).put(t);
        dev.primordia.neoforge.tribe.RivalMusic.reset();
        dev.primordia.neoforge.tribe.RivalMusic.setLessonsDone(p, true);
        p.getInventory().add(new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.goods.Goods.HIDE_DRUM.get()));
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalMusic.practice(p, t, helper.absolutePos(new BlockPos(3, 1, 3))), "Practice starts");
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalMusic.forTestsCalls(p.getUUID()) == dev.primordia.core.tribe.RhythmRules.PRACTICE_CALLS, "Four songs");
        helper.assertFalse(dev.primordia.neoforge.tribe.RivalMusic.rehearsedToday(server, t.id()), "Not rehearsed yet");
        for (int i = 0; i < 4; i++) dev.primordia.neoforge.tribe.RivalMusic.forTestsAnswer(p, i != 1);
        helper.assertFalse(dev.primordia.neoforge.tribe.RivalMusic.forTestsPlaying(p.getUUID()), "Practice is over");
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalMusic.rehearsedToday(server, t.id()), "Rehearsed for the day");
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalMusic.rehearsedPace(server, t.id(), 100) == 75, "The tribe gathers faster");
        dev.primordia.neoforge.tribe.RivalMusic.reset();
        helper.succeed();
    }

    /** Each rival won makes room for one more member, and the rivals left come back stronger. */
    @GameTest(template = "floor", batch = "rivals")
    public static void aWinMakesRoomAndToughensTheOthers(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, 1);
        List<RivalTribe> all = Rivals.appear(server, t);
        int room = dev.primordia.neoforge.tribe.Tribes.maxMembers(server, t.id());
        RivalTribe won = all.get(0).chiefDefeated(1).rival().totemBroken(2).rival();
        helper.assertTrue(won.won(), "conquered");
        RivalSavedData.get(server).put(won);
        helper.assertTrue(Rivals.wonCount(server, t.id()) == 1, "one rival won");
        helper.assertTrue(dev.primordia.neoforge.tribe.Tribes.maxMembers(server, t.id()) == room + 1, "room for one more member");
        var c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID()));
        float before = c.getMaxHealth();
        dev.primordia.neoforge.tribe.Rivals.forTestsToughen(server, all.get(1), c);
        helper.assertTrue(Math.abs(c.getMaxHealth() - before * 1.10f) < 0.01f, "an unwon rival's member has 10% more health: " + before + " -> " + c.getMaxHealth());
        helper.succeed();
    }

    /** The chief needs every instrument the rival wants before it will listen; the Hide Drum alone suits a small tribe. */
    @GameTest(template = "floor", batch = "rivals")
    public static void aRivalListensOnlyToAChiefWithItsInstruments(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var p = TestPlayers.mock(helper);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        Tribe t = tribe(helper, 1);
        t = new Tribe(t.id(), p.getUUID(), t.name(), t.totem(), t.copy(), t.food(), t.members(), 2, 0, 0, t.freeHatched(),
                t.nextFreeHatch(), 0, t.foundedDay(), 1);
        TribeSavedData.get(server).put(t);
        RivalTribe r = rivalAt(helper, t, new BlockPos(3, 1, 3));
        // A big rival (12) wants all three instruments.
        r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(), r.camp(), 12, 12, r.food(),
                true, 0, 0, null, null, null, null);
        RivalSavedData.get(server).put(r);
        dev.primordia.neoforge.tribe.RivalMusic.reset();
        // The one in the inventory is a copy: adding a stack to an inventory empties the stack handed over.
        var drum = new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.goods.Goods.HIDE_DRUM.get());
        p.getInventory().add(drum.copy());
        // A hostile tribe wants food first; being turned away costs nothing.
        meter(server, r, -60);
        var before = RivalSavedData.get(server).get(r.id()).orElseThrow();
        helper.assertTrue(Rivals.use(p, helper.absolutePos(new BlockPos(3, 1, 3)), drum), "The drum is taken as an offer to play");
        helper.assertTrue(!dev.primordia.neoforge.tribe.RivalMusic.forTestsRunning(r.id()) && RivalSavedData.get(server).get(r.id()).orElseThrow().equals(before),
                "Unfed, it turns away and nothing is lost");
        Rivals.use(p, helper.absolutePos(new BlockPos(3, 1, 3)), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SWEET_BERRIES));
        helper.assertTrue(Rivals.giftsLeft(server, r) == dev.primordia.core.tribe.RivalRules.GIFTS_IN_A_ROW - 1, "It takes a berry");
        helper.assertTrue(Rivals.use(p, helper.absolutePos(new BlockPos(3, 1, 3)), drum), "The drum is taken as an offer to play");
        helper.assertFalse(dev.primordia.neoforge.tribe.RivalMusic.forTestsRunning(r.id()), "but a big tribe wants the flute and horn too");
        p.getInventory().add(new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.goods.Goods.REED_FLUTE.get()));
        p.getInventory().add(new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.goods.Goods.TUSK_HORN.get()));
        Rivals.use(p, helper.absolutePos(new BlockPos(3, 1, 3)), drum);
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalMusic.forTestsRunning(r.id()), "With all three it listens");
        // The first performance a player gives opens with three slow lessons that can't fail.
        if (!dev.primordia.neoforge.tribe.RivalMusic.lessonsDone(p)) {
            helper.assertTrue(dev.primordia.neoforge.tribe.RivalMusic.forTestsCalls(p.getUUID()) == 3 + dev.primordia.core.tribe.RhythmRules.callsFor(0), "Three lessons, then four calls");
            for (int i = 1; i <= 3; i++) {
                helper.assertTrue(dev.primordia.neoforge.tribe.RivalMusic.forTestsLesson(p.getUUID()) == i, "Lesson " + i);
                dev.primordia.neoforge.tribe.RivalMusic.forTestsAnswer(p, false);
            }
            helper.assertTrue(dev.primordia.neoforge.tribe.RivalMusic.forTestsRunning(r.id()) && dev.primordia.neoforge.tribe.RivalMusic.lessonsDone(p), "Lessons can't fail, and are done once");
        }
        // A hit pauses the song: the call starts again later and isn't a slip.
        dev.primordia.neoforge.tribe.RivalMusic.forTestsStartNow(server, p.getUUID());
        long before2 = dev.primordia.neoforge.tribe.RivalMusic.forTestsStart(p.getUUID());
        dev.primordia.neoforge.tribe.RivalMusic.forTestsHurt(p);
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalMusic.forTestsStart(p.getUUID()) > before2, "The call waits after a hit");
        for (int i = 0; i < 4; i++) dev.primordia.neoforge.tribe.RivalMusic.forTestsAnswer(p, true);
        helper.assertTrue(!dev.primordia.neoforge.tribe.RivalMusic.forTestsRunning(r.id()) && RivalSavedData.get(server).get(r.id()).orElseThrow().trials().passed() == 1, "Four good calls pass");
        dev.primordia.neoforge.tribe.RivalMusic.reset();
        cleanUp(server, t); // left standing, the next test here would find this rival and not its own
        helper.succeed();
    }

    /** Closing the world takes the chief away, which calls a rival raid off. */
    @GameTest(template = "floor", batch = "restart_rival_raid")
    public static void aRivalRaidIsCalledOffWhenTheWorldCloses(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, 1);
        RivalTribe r = rivalAt(helper, t, new BlockPos(3, 1, 3));
        dev.primordia.neoforge.tribe.RivalRaids.reset();
        dev.primordia.neoforge.tribe.RivalRaids.start(server, t, r, 600);
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalRaids.raidOn(t.id()).isPresent(), "A raid is on its way");
        dev.primordia.neoforge.tribe.RivalRaids.stopping(server);
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalRaids.raidOn(t.id()).isEmpty(), "Called off");
        helper.succeed();
    }

    /** Closing the world takes the player away, which cancels a performance with no penalty. */
    @GameTest(template = "floor", batch = "restart_rival_trial")
    public static void aRivalTrialIsCancelledWhenTheWorldCloses(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        Tribe t = tribe(helper, 1);
        RivalTribe r = rivalAt(helper, t, new BlockPos(3, 1, 3));
        long retry = r.trials().retryAt();
        dev.primordia.neoforge.tribe.RivalMusic.forTestsRun(server, t.chief(), r.id(), 1);
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalMusic.forTestsRunning(r.id()), "A performance is under way");
        dev.primordia.neoforge.tribe.RivalMusic.stopping(server);
        helper.assertTrue(!dev.primordia.neoforge.tribe.RivalMusic.forTestsRunning(r.id()), "Cancelled");
        helper.assertTrue(RivalSavedData.get(server).get(r.id()).orElseThrow().trials().retryAt() == retry, "Not counted as failed");
        helper.succeed();
    }

}
