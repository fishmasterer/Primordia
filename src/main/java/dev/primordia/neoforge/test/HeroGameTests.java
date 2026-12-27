package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroPerk;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.hero.HeroSkill;
import dev.primordia.core.nest.Recovery;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.nest.Fainting;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Heroes in the world ({@link Heroes}): who becomes one, what they learn and give, and what a knock-out does to them. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class HeroGameTests {
    private HeroGameTests() {}

    private static Town town(GameTestHelper helper, ServerPlayer p, String name) {
        Stages.completeCurrent(p);
        return Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
    }

    private static CreatureEntity creature(GameTestHelper helper, ServerPlayer p) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
        c.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        c.setHealth(c.getMaxHealth());
        return c;
    }

    private static CreatureEntity companion(GameTestHelper helper, ServerPlayer p) {
        CreatureEntity c = creature(helper, p);
        c.tame(p);
        return c;
    }

    /** One who lives in the player's town. */
    private static CreatureEntity member(GameTestHelper helper, ServerPlayer p, TribeMember.Kind kind, boolean newcomer) {
        CreatureEntity c = creature(helper, p);
        Tribe t = tribe(p);
        Ownership.assign(c, Owner.settlement(t.id()));
        List<TribeMember> members = new ArrayList<>(t.members());
        members.add(new TribeMember(c.getUUID(), kind, Roles.IDLE, members.size() + 1, "", newcomer));
        TribeSavedData.get(p.server).put(new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), t.food(), members, t.dens(), t.larders(),
                t.claimRadius(), t.freeHatched(), t.nextFreeHatch(), t.starvingDays(), t.foundedDay(), t.joinCounter() + 1));
        return c;
    }

    private static Tribe tribe(ServerPlayer p) {
        return TribeSavedData.get(p.server).ledBy(p.getUUID()).orElseThrow();
    }

    private static void done(GameTestHelper helper, ServerPlayer p, CreatureEntity... bodies) {
        for (CreatureEntity c : bodies) c.discard();
        for (Hero h : Heroes.owned(p.server, p.getUUID())) Heroes.dismiss(p.server, h.id());
        TownGameTests.cleanUp(helper, tribe(p));
        helper.succeed();
    }

    /** The companions of an older world become heroes once their player has a town: three of them, and only that one time. */
    @GameTest(template = "floor", batch = "hero_begin", timeoutTicks = 100)
    public static void companionsBecomeHeroesOnce(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        CreatureEntity[] pack = new CreatureEntity[4];
        for (int i = 0; i < 4; i++) pack[i] = companion(helper, p);
        Heroes.forTestsStep(p);
        helper.assertTrue(Heroes.owned(p.server, p.getUUID()).isEmpty(), "Nobody before there is a town");
        town(helper, p, "Heroton");
        Heroes.forTestsStep(p);
        List<Hero> now = Heroes.owned(p.server, p.getUUID());
        helper.assertTrue(now.size() == HeroRules.COMPANIONS && now.stream().allMatch(h -> h.kind() == Hero.Kind.COMPANION && !h.name().isEmpty()), "Three with a name: " + now);
        CreatureEntity left = java.util.Arrays.stream(pack).filter(c -> Heroes.of(c).isEmpty()).findFirst().orElseThrow();
        helper.assertTrue(left.isAlive() && left.isOwnedBy(p) && !Heroes.name(p, left), "The fourth stays an ordinary companion, for there is no room");
        helper.assertTrue(Heroes.forTestsAgain(p.server).equals(Heroes.book(p.server)), "Kept by a save");
        Heroes.dismiss(p.server, now.getFirst().id());
        Heroes.forTestsStep(p);
        helper.assertTrue(Heroes.owned(p.server, p.getUUID()).size() == 2, "A place left free is not filled by itself");
        helper.assertTrue(Heroes.name(p, left) && Heroes.owned(p.server, p.getUUID()).size() == 3, "but can be given");
        var book = Heroes.book(p.server);
        Heroes.forTestsStep(p);
        helper.assertTrue(Heroes.book(p.server) == book, "Nothing is written again while nothing changes");
        left.setOwnerUUID(UUID.randomUUID());
        Heroes.forTestsStep(p);
        helper.assertTrue(Heroes.of(left).isEmpty(), "One who was given away is a hero no more");
        done(helper, p, pack);
    }

    /** Kin hatched at the Totem can be raised for nothing, one of them; those who came by themselves can't. */
    @GameTest(template = "floor", batch = "hero_raise", timeoutTicks = 100)
    public static void kinAreRaised(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        town(helper, p, "Kinton");
        CreatureEntity came = member(helper, p, TribeMember.Kind.KIN, true), first = member(helper, p, TribeMember.Kind.KIN, false), second = member(helper, p, TribeMember.Kind.KIN, false);
        int people = tribe(p).population();
        helper.assertTrue(!Heroes.raise(p, came.getUUID()), "Not a newcomer");
        helper.assertTrue(Heroes.raise(p, first.getUUID()) && Heroes.of(first).orElseThrow().kind() == Hero.Kind.KIN, "One the player hatched");
        helper.assertTrue(tribe(p).population() == people && tribe(p).find(first.getUUID()).orElseThrow().kind() == TribeMember.Kind.COMPANION, "They still live in the town, as a companion does");
        helper.assertTrue(!Heroes.raise(p, second.getUUID()) && tribe(p).find(second.getUUID()).orElseThrow().kin(), "Only one");
        ServerPlayer other = TestPlayers.mock(helper);
        helper.assertTrue(!Heroes.raise(other, second.getUUID()), "Nobody else's");
        done(helper, p, came, first, second);
    }

    /** What a hero does teaches so much a day, 50 offers a choice of two to its own player, and a hero beside a party makes it bigger. */
    @GameTest(template = "floor", batch = "hero_learn", timeoutTicks = 100)
    public static void heroesLearnAndGive(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        Town t = town(helper, p, "Learnton");
        CreatureEntity c = companion(helper, p);
        helper.assertTrue(Heroes.name(p, c), "A hero");
        UUID id = c.getUUID();
        for (int i = 0; i < 5; i++) Heroes.learn(p.server, id, HeroSkill.LEADING, 1_000);
        helper.assertTrue(Heroes.get(p.server, id).orElseThrow().points(HeroSkill.LEADING) == HeroRules.MOST_A_DAY, "No more than a day teaches");
        helper.assertTrue(!Heroes.choose(p, id, HeroPerk.MORE_TENTS), "Nothing to choose yet");
        int alone = Armies.most(p.server, t.id());
        Heroes.forTestsPut(p.server, Heroes.get(p.server, id).orElseThrow().withPoints(HeroSkill.LEADING, HeroRules.pointsFor(50)).withPoints(HeroSkill.FIGHTING, HeroRules.pointsFor(50)));
        helper.assertTrue(!Heroes.choose(TestPlayers.mock(helper), id, HeroPerk.MORE_TENTS), "Not a stranger's to choose");
        c.moveTo(p.position());
        helper.assertTrue(Armies.most(p, t.id()) == alone + 5, "Leading 50 is five troops more: " + Armies.most(p, t.id()));
        helper.assertTrue(Heroes.choose(p, id, HeroPerk.MORE_TENTS) && !Heroes.choose(p, id, HeroPerk.DRILLMASTER), "One of the two");
        helper.assertTrue(Armies.most(p, t.id()) == alone + 9, "and four for the perk: " + Armies.most(p, t.id()));
        float was = c.getMaxHealth();
        helper.assertTrue(Heroes.choose(p, id, HeroPerk.THICK_HIDE) && Math.abs(c.getMaxHealth() / was - 1.15) < 0.02, "A tougher body: " + was + " to " + c.getMaxHealth());
        c.moveTo(p.position().add(200, 0, 0));
        helper.assertTrue(Armies.most(p, t.id()) == alone, "Nothing from one who is far off");
        done(helper, p, c);
    }

    /** A hero who lives in a town doesn't die there: a day later they are back in it. With death turned on they may. */
    @GameTest(template = "floor", batch = "hero_down", timeoutTicks = 100)
    public static void aHeroRecoversAndMovesBackIn(GameTestHelper helper) {
        recovers(helper, TestPlayers.mock(helper), false);
    }

    /** The same for one whose player has a home Nest, where they recover. */
    @GameTest(template = "floor", batch = "hero_down_nest", timeoutTicks = 100)
    public static void aHeroRecoversAtTheNestAndMovesBackIn(GameTestHelper helper) {
        recovers(helper, TestPlayers.mock(helper), true);
    }

    private static void recovers(GameTestHelper helper, ServerPlayer p, boolean nested) {
        TownGameTests.chief(helper, p);
        town(helper, p, "Hurton");
        if (nested) {
            BlockPos at = new BlockPos(6, 1, 6);
            helper.setBlock(at, Primordia.NEST.get());
            NestBlockEntity nest = (NestBlockEntity) helper.getBlockEntity(at);
            nest.claim(p);
            Nests.setHome(p, nest);
            nest.setFood(100);
        }
        CreatureEntity c = member(helper, p, TribeMember.Kind.COMPANION, false);
        UUID id = c.getUUID();
        helper.assertTrue(Heroes.name(p, c), "A hero");
        int people = tribe(p).population();
        c.die(c.damageSources().generic());
        helper.assertTrue(c.isDowned() && c.isAlive(), "Down, not dead");
        dev.primordia.neoforge.tribe.Tribes.storeFood(p.server, tribe(p).id(), 50); // a day at the Nest eats 20
        Fainting.faint(c);
        helper.assertTrue(c.isRemoved() && Heroes.get(p.server, id).isPresent() && Fainting.recovers(p.server, p.getUUID(), id), "Recovers, and is still a hero");
        helper.assertTrue(tribe(p).population() == people - 1, "Away from the town meanwhile");
        Fainting.pass(p.server, Recovery.TICKS - 100);
        helper.assertTrue(Fainting.recovers(p.server, p.getUUID(), id), "Not before a day is over");
        Fainting.pass(p.server, 200);
        boolean may = false;
        CreatureEntity other = companion(helper, p);
        helper.assertTrue(Heroes.name(p, other), "Another");
        for (int i = 0; i < 300; i++) may |= Heroes.dies(other);
        helper.assertTrue(!may, "Nobody dies while the server doesn't say so");
        PrimordiaConfig.HERO_DEATH.set(true);
        for (int i = 0; i < 300; i++) may |= Heroes.dies(other);
        PrimordiaConfig.HERO_DEATH.set(false);
        helper.assertTrue(may, "One in ten when it does");
        other.kill();
        helper.assertTrue(Heroes.get(p.server, other.getUUID()).isEmpty(), "The dead are in the book no more");
        helper.succeedWhen(() -> {
            Fainting.pass(p.server, 20);
            helper.assertTrue(helper.getLevel().getEntity(id) instanceof CreatureEntity, "Up again: recovering " + dev.primordia.neoforge.nest.CreatureStorage.get(p.server).recovering(p.getUUID()).stream().map(r -> r.nest() + " " + r.clock() + " " + r.left()).toList()
                    + ", stored " + dev.primordia.neoforge.nest.CreatureStorage.get(p.server).size(p.getUUID()));
            helper.assertTrue(tribe(p).has(id), "and a member of the town again");
            done(helper, p, (CreatureEntity) helper.getLevel().getEntity(id));
        });
    }
}
