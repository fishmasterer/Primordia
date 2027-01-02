package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.civ.hero.HeroHeart;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.rival.TownName;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.nest.Recovery;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.hero.ForHire;
import dev.primordia.neoforge.civ.hero.HeroDesk;
import dev.primordia.neoforge.civ.hero.HeroHearts;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.TownNames;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.HeldCities;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.nest.Fainting;
import dev.primordia.neoforge.network.HeroActionPayload;
import dev.primordia.neoforge.network.HeroPayload.About;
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

    static Town town(GameTestHelper helper, ServerPlayer p, String name) {
        Stages.completeCurrent(p);
        return Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
    }

    static CreatureEntity creature(GameTestHelper helper, ServerPlayer p) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
        c.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        c.setHealth(c.getMaxHealth());
        return c;
    }

    static CreatureEntity companion(GameTestHelper helper, ServerPlayer p) {
        CreatureEntity c = creature(helper, p);
        c.tame(p);
        return c;
    }

    /** One who lives in the player's town. */
    static CreatureEntity member(GameTestHelper helper, ServerPlayer p, TribeMember.Kind kind, boolean newcomer) {
        CreatureEntity c = creature(helper, p);
        Tribe t = tribe(p);
        Ownership.assign(c, Owner.settlement(t.id()));
        List<TribeMember> members = new ArrayList<>(t.members());
        members.add(new TribeMember(c.getUUID(), kind, Roles.IDLE, members.size() + 1, "", newcomer));
        TribeSavedData.get(p.server).put(new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), t.food(), members, t.dens(), t.larders(),
                t.claimRadius(), t.freeHatched(), t.nextFreeHatch(), t.starvingDays(), t.foundedDay(), t.joinCounter() + 1));
        return c;
    }

    static Tribe tribe(ServerPlayer p) {
        return TribeSavedData.get(p.server).ledBy(p.getUUID()).orElseThrow();
    }

    static void done(GameTestHelper helper, ServerPlayer p, CreatureEntity... bodies) {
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

    /** What a hero does teaches so much a day, 150 offers a choice of two to its own player, and a hero beside a party makes it bigger. */
    @GameTest(template = "floor", batch = "hero_learn", timeoutTicks = 100)
    public static void heroesLearnAndGive(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        Town t = town(helper, p, "Learnton");
        CreatureEntity c = companion(helper, p);
        helper.assertTrue(Heroes.name(p, c), "A hero");
        UUID id = c.getUUID();
        for (int i = 0; i < 5; i++) Heroes.learn(p.server, id, Skill.LEADING, 1_000);
        helper.assertTrue(Heroes.get(p.server, id).orElseThrow().sheet().today().of(Skill.LEADING, dev.primordia.neoforge.clock.WorldClock.playedDay(p.server)) == SkillRules.DAY, "No more than a day teaches");
        Growth g = Heroes.get(p.server, id).orElseThrow().sheet().growth();
        helper.assertTrue(g.spareFocus() == 0 && g.spareAttributes() == 0 && g.focus(Skill.LEADING) >= 2 && g.level() > 1, "They place their points themselves: " + g);
        HeroDesk.act(p, new HeroActionPayload(HeroActionPayload.Action.POINTS, id, ""));
        Heroes.forTestsPut(p.server, Heroes.get(p.server, id).map(h -> h.with(h.sheet().with(h.sheet().growth().withRaw(Growth.needs(g.level() + 1))))).orElseThrow());
        Heroes.learn(p.server, id, Skill.HEALING, 100);
        helper.assertTrue(Heroes.get(p.server, id).orElseThrow().sheet().growth().spareFocus() == 1, "Unless their player does");
        HeroDesk.act(TestPlayers.mock(helper), new HeroActionPayload(HeroActionPayload.Action.FOCUS, id, "healing"));
        helper.assertTrue(Heroes.get(p.server, id).orElseThrow().sheet().growth().spareFocus() == 1, "and no stranger");
        HeroDesk.act(p, new HeroActionPayload(HeroActionPayload.Action.FOCUS, id, "healing"));
        helper.assertTrue(Heroes.get(p.server, id).orElseThrow().sheet().growth().focus(Skill.HEALING) == g.focus(Skill.HEALING) + 1, "The player placed it");
        helper.assertTrue(!Heroes.choose(p, id, Talent.MORE_TENTS), "Nothing to choose yet");
        int alone = Armies.most(p.server, t.id());
        Heroes.forTestsPut(p.server, Heroes.get(p.server, id).orElseThrow().withSkill(Skill.LEADING, 150).withSkill(Skill.HEALING, 300));
        helper.assertTrue(!Heroes.choose(TestPlayers.mock(helper), id, Talent.MORE_TENTS), "Not a stranger's to choose");
        c.moveTo(p.position());
        helper.assertTrue(Armies.most(p, t.id()) == alone + 37, "Leading 150 is a troop more for each 4 points: " + Armies.most(p, t.id()));
        helper.assertTrue(Heroes.choose(p, id, Talent.MORE_TENTS) && !Heroes.choose(p, id, Talent.FIRST_IN_LINE), "One of the two");
        helper.assertTrue(Armies.most(p, t.id()) == alone + 45, "and eight for the talent: " + Armies.most(p, t.id()));
        float was = c.getMaxHealth();
        helper.assertTrue(Heroes.choose(p, id, Talent.GOOD_HEALTH) && Math.abs(c.getMaxHealth() / was - 1 - Talent.GOOD_HEALTH.amount) < 0.02, "A tougher body: " + was + " to " + c.getMaxHealth());
        c.moveTo(p.position().add(200, 0, 0));
        helper.assertTrue(Armies.most(p, t.id()) == alone, "Nothing from one who is far off");
        // The player's own talents count as a hero's do, and a town that nobody was given is its leader's to govern.
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        dev.primordia.neoforge.stage.Stages.markCompleted(p, dev.primordia.core.stage.Stage.CIVILIZATION);
        for (Skill s : List.of(Skill.LEADING, Skill.PROVIDING)) dev.primordia.neoforge.skill.Skills.set(p.server, p.getUUID(), s, 150);
        double before = Heroes.income(p.server, t, t.id());
        helper.assertTrue(dev.primordia.neoforge.skill.Talents.choose(p, Talent.MORE_TENTS) && Armies.most(p, t.id()) == alone + 45, "Their own Leading and tents: " + Armies.most(p, t.id()));
        helper.assertTrue(dev.primordia.neoforge.skill.Talents.choose(p, Talent.BOOKKEEPER) && Math.abs(Heroes.income(p.server, t, t.id()) - before - 0.10) < 1e-9 && before > 0, "and their own town: " + before);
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

    /** Somebody waits at a city's Playhouse: the town pays to hire them and pays them each dawn, and without it they leave. Nobody else comes that week. */
    @GameTest(template = "floor", batch = "hero_hire", timeoutTicks = 100)
    public static void aCompanionIsHiredAtThePlayhouse(GameTestHelper helper) {
        RecruitGameTests.Place at = RecruitGameTests.place(helper, "Stageton");
        ServerPlayer p = at.p();
        var c = at.city(45, 20);
        dev.primordia.neoforge.civ.war.Recruits.openCity(p, c, at.speaker());
        Money.forget(p.server, p.getUUID(), at.town().id());
        helper.assertTrue(HeroDesk.hire(p).isEmpty(), "Not without money");
        Money.earnFund(p.server, at.town().id(), 5_000, MoneyRules.WAGES);
        CreatureEntity h = HeroDesk.hire(p).orElseThrow();
        Hero is = Heroes.of(h).orElseThrow();
        int fund = Money.fund(p.server, at.town().id());
        helper.assertTrue(fund < 5_000 && h.isOwnedBy(p) && is.pay() == HeroRules.PAY && is.sheet().skills().size() == 2, "Paid for, with the player, and good at two things: " + is);
        helper.assertTrue(HeroDesk.hire(p).isEmpty() && Money.fund(p.server, at.town().id()) == fund, "Nobody else that week");
        helper.assertTrue(Heroes.forTestsAgain(p.server).equals(Heroes.book(p.server)), "Kept by a save");
        var view = HeroDesk.view(p, h.getUUID()).orElseThrow();
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
        dev.primordia.neoforge.network.HeroPayload.STREAM_CODEC.encode(buf, view);
        var got = dev.primordia.neoforge.network.HeroPayload.STREAM_CODEC.decode(buf);
        helper.assertTrue(got.knows().equals(view.knows()) && got.fights() == view.fights() && got.task().equals("with") && got.pay() == view.pay() && got.body().equals(view.body()) && !buf.isReadable(), "The page gets all of it");
        Heroes.payDawn(p.server, at.town());
        helper.assertTrue(view.pay() == fund - Money.fund(p.server, at.town().id()) && view.pay() == Math.round(HeroRules.PAY * dev.primordia.core.civ.war.SquadTuning.now().armyCost() * dev.primordia.core.civ.CivTuning.now().moneyScale()), "What the page says is what is paid: " + view.pay());
        helper.assertTrue(Money.fund(p.server, at.town().id()) < fund && Heroes.of(h).orElseThrow().unpaid() == 0, "Paid at dawn");
        Money.forget(p.server, p.getUUID(), at.town().id());
        Heroes.payDawn(p.server, at.town());
        Heroes.payDawn(p.server, at.town());
        helper.assertTrue(Heroes.of(h).orElseThrow().unpaid() == 2, "Two dawns without");
        Heroes.payDawn(p.server, at.town());
        helper.assertTrue(Heroes.get(p.server, is.id()).isEmpty() && h.isRemoved(), "gone after the third");
        RecruitGameTests.done(helper, at, c.id());
    }

    /** A land city offers nobody without legs or from the sea. The sea's own come with lungs, one hired before that gets them, and with a full pack they go to Storage. */
    @GameTest(template = "floor", batch = "hero_hire_home", timeoutTicks = 100)
    public static void whoIsForHireSuitsTheCity(GameTestHelper helper) {
        RecruitGameTests.Place at = RecruitGameTests.place(helper, "Shoreton");
        ServerPlayer p = at.p();
        var data = RivalCityData.get(p.server);
        var parts = dev.primordia.neoforge.data.PartDataLoader.INSTANCE;
        var walker = Presets.ALL.get("starter").apply(UUID.randomUUID());
        var eel = walker.withParts(walker.parts().stream().filter(x -> !parts.get(x.partId()).orElseThrow().slot().is(dev.primordia.core.part.PartSlot.LEG)).toList());
        var fish = new java.util.ArrayList<dev.primordia.core.genome.Genome>();
        for (int i = 0; i < 2; i++) {
            var g = Presets.ALL.get("starter").apply(UUID.randomUUID());
            fish.add(g.withParts(eel.parts()));
        }
        for (var g : fish) dev.primordia.neoforge.species.SpeciesRegistry.get(p.server).ensureWild(g, "Swimmer");
        var land = at.city(45, 20);
        var marsh = at.city(45, 20).withSpecies(fish.get(0).id());
        var by = at.city(45, 20);
        var sea = by.withSpecies(fish.get(1).id()).at(by.x(), dev.primordia.core.civ.rival.RivalCity.UNPLACED, by.z()).living(Dwelling.WATER).at(by.x(), by.y(), by.z()); // only before it is built
        data.put(marsh);
        data.put(sea);
        var here = ForHire.peoples(p.server, land);
        helper.assertTrue(!here.isEmpty() && here.stream().noneMatch(g -> g.id().equals(fish.get(0).id()) || g.id().equals(fish.get(1).id())), "On land only who has legs and comes from there");
        var there = ForHire.peoples(p.server, sea);
        helper.assertTrue(there.stream().anyMatch(g -> g.id().equals(fish.get(1).id())) && there.stream().noneMatch(g -> g.id().equals(at.species())), "In the sea its own");

        dev.primordia.neoforge.civ.war.Recruits.openCity(p, sea, at.speaker());
        Money.earnFund(p.server, at.town().id(), 5_000, MoneyRules.WAGES);
        var page = HeroDesk.forHire(p).orElseThrow();
        helper.assertTrue(page.why().isEmpty() && page.place().equals(sea.name()) && page.offer().orElseThrow().fund() == Money.fund(p.server, at.town().id()) && !page.offer().orElseThrow().stored(), "The page says where and what there is to pay with: " + page.why());
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
        dev.primordia.neoforge.network.HeroPayload.STREAM_CODEC.encode(buf, page);
        helper.assertTrue(dev.primordia.neoforge.network.HeroPayload.STREAM_CODEC.decode(buf).offer().equals(page.offer()) && !buf.isReadable(), "and all of it is sent");
        CreatureEntity h = HeroDesk.hire(p).orElseThrow();
        helper.assertTrue(h.dwelling() == Dwelling.WATER && h.elements().canStay(Dwelling.LAND) && h.elements().canStay(Dwelling.WATER), "At home in both");
        for (int s = 0; s < 200; s++) h.elements().secondForTest();
        helper.assertTrue(h.getHealth() == h.getMaxHealth(), "They don't dry out ashore");

        h.setGenome(fish.get(1));
        h.setDwelling(Dwelling.LAND);
        ForHire.settle(p.server, h);
        helper.assertTrue(h.dwelling() == Dwelling.WATER && h.elements().canStay(Dwelling.LAND) && h.elements().canStay(Dwelling.WATER), "Nor drown, if they were hired before");

        // With the pack full they go to Storage, and without a Nest nobody can be hired.
        List<CreatureEntity> pack = new java.util.ArrayList<>(List.of(h));
        while (CreatureEntity.packSize(p) < CreatureEntity.packLimit(p)) pack.add(companion(helper, p));
        dev.primordia.neoforge.civ.war.Recruits.openCity(p, land, at.speaker());
        p.setData(Primordia.HOME, List.of());
        helper.assertTrue(HeroDesk.forHire(p).orElseThrow().why().equals("no_nest") && HeroDesk.hire(p).isEmpty(), "No room and no Nest");
        p.setData(Primordia.HOME, List.of(net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(new BlockPos(1, 1, 1)))));
        page = HeroDesk.forHire(p).orElseThrow();
        helper.assertTrue(page.why().isEmpty() && page.offer().orElseThrow().stored(), "With one there is room in its Storage: " + page.why());
        CreatureEntity second = HeroDesk.hire(p).orElseThrow();
        var kept = HeroDesk.view(p, second.getUUID()).orElseThrow();
        helper.assertTrue(second.isRemoved() && kept.task().equals("stored") && kept.body().isPresent() && Heroes.get(p.server, second.getUUID()).orElseThrow().pay() == HeroRules.PAY, "They wait there, a hero with a page: " + kept.task());

        dev.primordia.neoforge.nest.CreatureStorage.get(p.server).take(p.getUUID(), second.getUUID());
        Heroes.dismiss(p.server, second.getUUID());
        Heroes.dismiss(p.server, h.getUUID());
        pack.forEach(CreatureEntity::discard);
        p.setData(Primordia.HOME, List.of());
        RecruitGameTests.done(helper, at, land.id(), marsh.id(), sea.id());
    }

    /** The page shows a player their own, and what could be made of a companion or kin; never anybody else's. */
    @GameTest(template = "floor", batch = "hero_page", timeoutTicks = 100)
    public static void thePageIsForOnesOwn(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        town(helper, p, "Pageton");
        CreatureEntity friend = companion(helper, p), kin = member(helper, p, TribeMember.Kind.KIN, false), came = member(helper, p, TribeMember.Kind.KIN, true);
        helper.assertTrue(HeroDesk.view(p, friend.getUUID()).orElseThrow().about() == About.NAME, "A companion can be made one");
        HeroDesk.act(p, new HeroActionPayload(HeroActionPayload.Action.NAME, friend.getUUID(), ""));
        helper.assertTrue(HeroDesk.view(p, friend.getUUID()).orElseThrow().about() == About.HERO, "and is");
        helper.assertTrue(HeroDesk.view(p, kin.getUUID()).orElseThrow().about() == About.RAISE && HeroDesk.view(p, came.getUUID()).orElseThrow().why().equals("newcomer"), "Kin can be raised, newcomers not");
        HeroDesk.act(p, new HeroActionPayload(HeroActionPayload.Action.RAISE, kin.getUUID(), ""));
        helper.assertTrue(Heroes.of(kin).isPresent() && HeroDesk.view(p, kin.getUUID()).orElseThrow().task().equals("home"), "Raised, and lives in the town");
        helper.assertTrue(HeroDesk.cards(p).size() == 2, "Both are on the Party screen");
        ServerPlayer other = TestPlayers.mock(helper);
        helper.assertTrue(HeroDesk.view(other, friend.getUUID()).isEmpty(), "Nobody else sees the page");
        HeroDesk.act(other, new HeroActionPayload(HeroActionPayload.Action.DISMISS, friend.getUUID(), ""));
        helper.assertTrue(Heroes.of(friend).isPresent(), "nor dismisses them");
        HeroDesk.act(p, new HeroActionPayload(HeroActionPayload.Action.DISMISS, friend.getUUID(), ""));
        helper.assertTrue(Heroes.of(friend).isEmpty() && friend.isAlive() && friend.isOwnedBy(p), "An ordinary companion again");
        done(helper, p, friend, kin, came);
    }

    /** A world saved before heroes had pay loads, and one who stopped being a hero while away keeps nothing of it. */
    @GameTest(template = "floor", batch = "hero_older", timeoutTicks = 100)
    public static void olderBooksLoadAndFormerHeroesAreOrdinary(GameTestHelper helper) throws Exception {
        var tag = SaveCorpus.read(SaveCorpus.root().resolve("0.40.1/world/primordia_heroes.snbt"));
        tag.remove("Hired");
        for (var x : tag.getList("Heroes", net.minecraft.nbt.Tag.TAG_COMPOUND)) for (String k : List.of("Pay", "Unpaid", "Day", "Today", "Duty", "SetOut")) ((net.minecraft.nbt.CompoundTag) x).remove(k);
        var book = Heroes.Data.FACTORY.deserializer().apply(tag, helper.getLevel().registryAccess()).get();
        helper.assertTrue(book.heroes().size() == 2 && book.hired().isEmpty() && book.heroes().values().stream().allMatch(h -> h.pay() == 0 && h.unpaid() == 0 && h.setOut() == 0 && h.duty().equals(dev.primordia.core.civ.hero.Duty.NONE) && (!h.sheet().skills().isEmpty() || h.fought() > 0)), "All of them, unpaid by nobody: " + book);
        // A duty that can't be read is none: the hero is never lost for it.
        tag = SaveCorpus.read(SaveCorpus.root().resolve("0.40.1/world/primordia_heroes.snbt"));
        var list = tag.getList("Heroes", net.minecraft.nbt.Tag.TAG_COMPOUND);
        list.getCompound(0).getCompound("Duty").putString("Kind", "JUGGLE");
        list.getCompound(1).putString("Duty", "torn");
        book = Heroes.Data.FACTORY.deserializer().apply(tag, helper.getLevel().registryAccess()).get();
        helper.assertTrue(book.heroes().size() == 2 && book.heroes().values().stream().allMatch(h -> h.duty().equals(dev.primordia.core.civ.hero.Duty.NONE) && (!h.sheet().skills().isEmpty() || h.fought() > 0)), "Both are still heroes, with no duty: " + book);

        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        town(helper, p, "Formerton");
        CreatureEntity c = companion(helper, p);
        float plain = c.getMaxHealth();
        helper.assertTrue(Heroes.name(p, c), "A hero");
        Heroes.forTestsPut(p.server, Heroes.of(c).orElseThrow().withSkill(Skill.HEALING, 300));
        helper.assertTrue(Heroes.choose(p, c.getUUID(), Talent.GOOD_HEALTH) && c.getMaxHealth() > plain, "Tougher");
        var away = new net.minecraft.nbt.CompoundTag();
        c.saveWithoutId(away);
        c.discard();
        Heroes.dismiss(p.server, c.getUUID());
        CreatureEntity back = Primordia.CREATURE.get().create(helper.getLevel());
        back.load(away);
        helper.assertTrue(helper.getLevel().addFreshEntity(back) && back.isOwnedBy(p) && back.getMaxHealth() == plain, "Back as an ordinary companion: " + plain + " and " + back.getMaxHealth());
        done(helper, p, back);
    }

    /** Deeds of the town upset whoever can't bear them: they say so, warn, and a hired one leaves at dawn. One's own stay and help with nothing. */
    @GameTest(template = "floor", batch = "hero_hearts", timeoutTicks = 100)
    public static void aHeroLeavesATownTheyCantBear(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        Town t = town(helper, p, "Hearton");
        CreatureEntity hired = companion(helper, p), own = companion(helper, p);
        helper.assertTrue(Heroes.name(p, hired) && Heroes.name(p, own), "Two heroes");
        UUID a = hired.getUUID(), b = own.getUUID();
        Heroes.forTestsPut(p.server, Heroes.get(p.server, a).orElseThrow().withPay(HeroRules.PAY, 0).with(HeroHeart.of(HeroHeart.Temper.KIND)));
        HeroHearts.forTestsPut(p.server, b, HeroHeart.of(HeroHeart.Temper.KIND));
        var minds = HeldCities.minds(p.server, t);
        helper.assertTrue(minds.get(0).bear().isEmpty() && minds.get(1).bear().size() == 2 && minds.get(2).enough().size() == 2 && minds.get(2).bear().isEmpty(), "Whoever takes a city is told who can't bear what: " + minds);
        TownNames.did(p.server, t.id(), TownName.Deed.PILLAGED);
        helper.assertTrue(Heroes.get(p.server, a).orElseThrow().heart().feels() == -30, "They mind what the town did: " + Heroes.get(p.server, a));
        helper.assertTrue(HeroDesk.view(p, a).orElseThrow().heart().says().equals("pillaged"), "and their page says so");
        helper.assertTrue(Heroes.forTestsAgain(p.server).equals(Heroes.book(p.server)), "Kept by a save");
        Heroes.forTestsStep(p);
        HeroDesk.act(p, new HeroActionPayload(HeroActionPayload.Action.PROMISE, a, ""));
        HeroHeart sworn = Heroes.get(p.server, a).orElseThrow().heart();
        helper.assertTrue(sworn.heard() && sworn.says().isEmpty() && sworn.feels() == -20, "Promised: " + sworn);
        TownNames.did(p.server, t.id(), TownName.Deed.PILLAGED);
        TownNames.did(p.server, t.id(), TownName.Deed.PILLAGED);
        Heroes.forTestsStep(p);
        helper.assertTrue(Heroes.get(p.server, a).orElseThrow().heart().level() == -2 && !Heroes.get(p.server, a).orElseThrow().heart().leaves(), "Warned, and still here");
        helper.assertTrue(Heroes.with(p).stream().map(Hero::id).toList().equals(List.of(a)), "The other one stays and helps with nothing");
        long tomorrow = Garrisons.day(p.server, t.id()) + 1; // the deed that is too much, on another day than the warning
        for (UUID id : List.of(a, b)) {
            Hero h = Heroes.get(p.server, id).orElseThrow();
            HeroHearts.forTestsPut(p.server, id, h.heart().did(TownName.Deed.RAIDED_TRIBE, tomorrow, h.hired()));
        }
        Heroes.townDawn(p.server, t.id());
        helper.assertTrue(Heroes.get(p.server, a).isPresent(), "Nobody goes before their player has heard it");
        Heroes.forTestsStep(p);
        Heroes.townDawn(p.server, t.id());
        helper.assertTrue(Heroes.get(p.server, a).isEmpty() && hired.isRemoved(), "Gone at dawn");
        helper.assertTrue(Heroes.get(p.server, b).isPresent() && own.isAlive(), "One of your own stays");
        done(helper, p, own);
    }
}
