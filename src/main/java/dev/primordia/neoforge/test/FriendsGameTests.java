package dev.primordia.neoforge.test;

import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.core.field.FieldLand;
import dev.primordia.core.battle.Plan;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.AfterBattle;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.civ.field.Meetings;
import dev.primordia.neoforge.civ.field.RideIn;
import dev.primordia.neoforge.civ.rival.CityTalk;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Captured;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.PartyOrders;
import dev.primordia.neoforge.civ.war.RivalArmies;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.network.FieldOrderPayload;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Two players of one town in each other's fights (docs/battlefields.md, "Friends"). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class FriendsGameTests {
    private FriendsGameTests() {}

    /** The ground is made on other threads while test ticks race on. */
    private static final int PATIENCE = 60000;

    /** Somebody of the same town beside the player, with so many troops of their own. */
    private static ServerPlayer friend(GameTestHelper helper, GarrisonGameTests.Place at, int troops) {
        ServerPlayer f = beside(helper, at);
        Teams.offer(at.p(), f);
        Teams.offer(f, at.p());
        helper.assertTrue(Teams.allied(at.p(), f), "They are one team, and so of one town");
        if (troops > 0) army(at, f, troops);
        return f;
    }

    private static ServerPlayer beside(GameTestHelper helper, GarrisonGameTests.Place at) {
        ServerPlayer f = TestPlayers.survival(helper);
        TestPlayers.ready(f);
        f.moveTo(at.p().getX() - 4, at.p().getY(), at.p().getZ());
        f.setOnGround(true);
        return f;
    }

    private static Party army(GarrisonGameTests.Place at, ServerPlayer f, int troops) {
        var body = Presets.ALL.get("starter").apply(at.p().getUUID());
        Garrisons.look(f.server, body);
        Squad s = Squad.levies(UUID.randomUUID(), troops, body.id(), new Claimant(Claimant.SETTLEMENT, at.town().id())).withTroop(GarrisonGameTests.FOOT);
        Party p = new Party(UUID.randomUUID(), at.town().id(), Party.Leader.player(f.getUUID()), new Roster(List.of(s)), Party.State.MARCH, f.level().dimension().location().toString(), f.getX(), f.getZ(), 100, 0,
                Armies.of(at.p()).orElseThrow().spirit(), Captives.NONE);
        Armies.forTestsPut(f.server, p);
        return p;
    }

    private static void fight(ServerPlayer p) {
        CityTalk.act(p, Meetings.forTestsSpeaker(p).orElseThrow(), "fight!");
    }

    private static int count(ServerPlayer p) {
        return Fields.forTestsReport(p).orElseThrow().groups().stream().mapToInt(r -> r.count()).sum();
    }

    private static int friends(ServerPlayer p) {
        return Fields.forTestsReport(p).orElseThrow().friends().stream().mapToInt(r -> r.count()).sum();
    }

    private static boolean says(ServerPlayer p) {
        return Fields.forTestsReport(p).orElseThrow().says();
    }

    /** A friend rides in with their own party before the horn, and leads it. Nobody of another town may. Whoever leaves can't come back, and their troops fight on. */
    @GameTest(template = "floor", batch = "friends_field", timeoutTicks = PATIENCE)
    public static void aFriendRidesIn(GameTestHelper helper) {
        var at = GarrisonGameTests.place(helper, "Friendfield", 0, 0);
        UUID foes = GarrisonGameTests.meet(helper, at, 30, 40, 14);
        ServerPlayer friend = friend(helper, at, 10), stranger = beside(helper, at);
        UUID theirs = Armies.of(friend).orElseThrow().id();
        var met = friend.position();
        String[] first = new String[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(Meetings.forTestsSpeaker(at.p()).isPresent(), "They talk")).thenExecute(() -> {
            helper.assertFalse(RideIn.ride(friend), "There is no battle to ride into yet");
            fight(at.p());
            helper.assertFalse(RideIn.ride(stranger), "Nobody of another town may come");
            helper.assertTrue(RideIn.ride(friend), "A friend may");
        }).thenWaitUntil(() -> helper.assertTrue(at.p().level() instanceof FieldLevel && friend.level() instanceof FieldLevel, "Both are there")).thenExecuteAfter(2, () -> {
            helper.assertTrue(count(at.p()) == 30 && friends(at.p()) == 10, "Thirty are the leader's, and ten a friend's: " + count(at.p()) + ", " + friends(at.p()));
            helper.assertTrue(count(friend) == 10 && friends(friend) == 30, "and the other way round: " + count(friend) + ", " + friends(friend));
            first[0] = dev.primordia.core.progress.CivFirsts.land(((FieldLevel) at.p().level()).land());
            helper.assertTrue(says(at.p()) && !says(friend), "Only the leader has the say");
            Fields.order(friend, FieldOrderPayload.of(FieldCommand.Say.HOLD, FieldCommand.ALL));
            helper.assertTrue(Fields.forTestsReport(friend).orElseThrow().groups().stream().allMatch(g -> g.told().isPresent()), "A friend orders their own");
            helper.assertTrue(Fields.forTestsReport(at.p()).orElseThrow().groups().stream().noneMatch(g -> g.told().isPresent()), "and nobody else's");
            Fields.soundHorn(friend);
        }).thenExecuteAfter(100, () -> {
            helper.assertTrue(Fields.phase(friend).orElseThrow() == Fields.Phase.FORMING, "The horn is the leader's");
            Fields.soundHorn(at.p());
        }).thenWaitUntil(() -> helper.assertTrue(Fields.phase(at.p()).orElseThrow() == Fields.Phase.FOUGHT, "It sounds")).thenExecuteAfter(5, () -> {
            helper.assertTrue(Fields.leave(friend) && friend.position().distanceTo(met) < 3, "A friend may leave, and is back where they were");
            helper.assertTrue(Fields.decided(at.p()) || Fields.fights(theirs) && Armies.with(friend).isEmpty() && !Armies.order(friend, Party.State.CAMP), "Their troops fight on, and can do nothing else");
            helper.assertFalse(RideIn.ride(friend), "Nobody comes back");
        }).thenWaitUntil(() -> helper.assertTrue(Fields.decided(at.p()), "It ends")).thenExecute(() -> {
            helper.assertFalse(Fields.fights(theirs), "They are free again");
            helper.assertTrue(Fields.leave(at.p()), "and all go home");
        }).thenWaitUntil(() -> helper.assertFalse(RivalArmies.held(foes), "The others may go on")).thenExecute(() -> {
            boolean won = AfterBattle.forTestsField(at.p().getUUID()).isPresent();
            helper.assertTrue(!won || dev.primordia.neoforge.data.Evolution.get(at.p()).growth().contains(first[0]), "A battle won with a friend is a first on this land too");
            helper.assertFalse(dev.primordia.neoforge.data.Evolution.get(friend).growth().contains(first[0]), "but not for one who left");
            AfterBattle.forTestsLeft(at.p());
            Teams.leave(friend);
            GarrisonGameTests.unmeet(helper, at);
        }).thenSucceed();
    }

    /** When the leader leaves, their friend fights on for both, and the foe is held until it is over. When nobody is left it is lost for both. */
    @GameTest(template = "floor", batch = "friends_leader_leaves", timeoutTicks = PATIENCE)
    public static void aFriendFightsOnAlone(GameTestHelper helper) {
        var at = GarrisonGameTests.place(helper, "Friendleft", 0, 0);
        UUID foes = GarrisonGameTests.meet(helper, at, 30, 40, 14);
        ServerPlayer friend = friend(helper, at, 10);
        var server = helper.getLevel().getServer();
        UUID ours = Armies.of(at.p()).orElseThrow().id(), theirs = Armies.of(friend).orElseThrow().id();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(Meetings.forTestsSpeaker(at.p()).isPresent(), "They talk")).thenExecute(() -> {
            fight(at.p());
            helper.assertTrue(RideIn.ride(friend), "A friend comes");
        }).thenWaitUntil(() -> helper.assertTrue(at.p().level() instanceof FieldLevel && friend.level() instanceof FieldLevel, "Both are there")).thenExecuteAfter(5, () -> {
            helper.assertTrue(Fields.leave(at.p()), "The leader leaves before the horn");
            helper.assertTrue(says(friend), "and a friend has the say now");
        }).thenExecuteAfter(30, () -> {
            helper.assertTrue(RivalArmies.held(foes) && Fields.phase(friend).isPresent() && Fields.fights(ours), "It goes on without them");
            helper.assertTrue(Armies.get(server, ours).orElseThrow().state() == Party.State.MARCH, "and isn't lost yet");
            helper.assertFalse(PartyOrders.settle(at.p(), at.town(), List.of(new dev.primordia.core.civ.war.PartyDraft.Step(dev.primordia.core.civ.war.PartyDraft.What.DISMISS, true,
                    Armies.get(server, ours).orElseThrow().roster().stacks().getFirst().species(), GarrisonGameTests.FOOT.id(), "", 1))), "Nobody is sent away in the middle of it");
            Fields.soundHorn(friend);
        }).thenWaitUntil(() -> helper.assertTrue(Fields.phase(friend).orElseThrow() == Fields.Phase.FOUGHT, "It sounds")).thenExecuteAfter(5, () -> {
            helper.assertFalse(Fields.decided(friend), "They fight");
            Fields.leave(friend);
        }).thenWaitUntil(() -> helper.assertTrue(!RivalArmies.held(foes) && !Fields.fights(ours), "It ends with nobody there")).thenExecute(() -> {
            for (UUID id : List.of(ours, theirs)) helper.assertTrue(Armies.get(server, id).map(a -> a.state() == Party.State.HOME).orElse(true), "Beaten, both go home");
            Teams.leave(friend);
            GarrisonGameTests.unmeet(helper, at);
        }).thenSucceed();
    }

    /** What friends won is dealt by what their troops were worth. Who came alone has the weapons of those they felled, and no more. */
    @GameTest(template = "floor", batch = "friends_loot", timeoutTicks = 200)
    public static void friendsShareWhatTheyWon(GameTestHelper helper) {
        var at = GarrisonGameTests.place(helper, "Friendloot", 0, 0);
        UUID army = GarrisonGameTests.meet(helper, at, 24, 40, 600);
        ServerPlayer friend = friend(helper, at, 8), alone = friend(helper, at, 0);
        var server = at.p().server;
        var body = Presets.ALL.get("starter").apply(UUID.randomUUID());
        for (String part : List.of("primordia:arm_claw", "primordia:detail_tail_club", "primordia:acid_sac")) body = dev.primordia.core.genome.GenomeEdits.addPart(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(part).orElseThrow());
        dev.primordia.neoforge.form.Forms.set(alone, java.util.Optional.of(body));
        FieldForce ours = FieldForce.of(at.p(), body, 0x3F6FD8).orElseThrow(), theirs = FieldForce.of(friend, body, 0x3F6FD8).orElseThrow(), foes = Meetings.forTestsFoes(server, army).orElseThrow();
        List<Captured.Down> down = new ArrayList<>();
        List<Integer> tiers = new ArrayList<>();
        for (FieldForce.Unit u : foes.units()) {
            for (int i = 0; i < u.count(); i++) {
                foes.ledger().fell(server, u, false);
                tiers.add(u.troop().tier());
            }
            down.add(new Captured.Down(foes, u, u.count()));
        }
        int all = tiers.size(), fund = dev.primordia.neoforge.money.Money.fund(server, at.town().id());
        helper.assertTrue(all >= 8, "Enough to share: " + all);
        AfterBattle.forTestsShared(server, ours, theirs, down, Map.of(at.p().getUUID(), 24.0, friend.getUUID(), 8.0), Map.of(alone.getUUID(), List.copyOf(tiers)));
        var one = AfterBattle.forTestsField(at.p().getUUID()).orElseThrow();
        var two = AfterBattle.forTestsField(friend.getUUID()).orElseThrow();
        int first = one.caught().stream().mapToInt(Squad::size).sum(), second = two.caught().stream().mapToInt(Squad::size).sum();
        helper.assertTrue(first + second == all && Math.abs(second - all / 4.0) <= 1, "A quarter of the strength, a quarter of the captives: " + second + " of " + all);
        helper.assertTrue(one.spoils().food() == 3 * two.spoils().food() || Math.abs(one.spoils().food() + two.spoils().food() - 2 * all) == 0, "and all the food between them: " + one.spoils().food() + ", " + two.spoils().food());
        helper.assertTrue(one.spoils().weapons().isEmpty() && two.spoils().weapons().isEmpty(), "Whoever felled them by hand has their weapons");
        helper.assertTrue(!dev.primordia.neoforge.weapon.Weapons.book(server, alone.getUUID()).weapons().isEmpty(), "and has them at once");
        helper.assertTrue(AfterBattle.forTestsField(alone.getUUID()).isEmpty() && dev.primordia.neoforge.money.Money.fund(server, at.town().id()) > fund, "but nothing else, and the money is the town's");
        AfterBattle.forTestsLeft(at.p());
        AfterBattle.forTestsLeft(friend);
        Teams.leave(friend);
        Teams.leave(alone);
        GarrisonGameTests.unmeet(helper, at);
        helper.succeed();
    }

    /** In a fight on the spot the foes leave a friend be until they strike one, and then go for them. Another town's players can do nothing there. */
    @GameTest(template = "floor", batch = "friends_small", timeoutTicks = 4800)
    public static void aFriendHasAPartInASmallFight(GameTestHelper helper) {
        var at = GarrisonGameTests.place(helper, "Friendsmall", 0, 0);
        UUID army = GarrisonGameTests.meet(helper, at, 5, 4, 14);
        ServerPlayer friend = friend(helper, at, 0), stranger = beside(helper, at);
        CreatureEntity[] foe = new CreatureEntity[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(Meetings.forTestsSpeaker(at.p()).isPresent(), "They talk")).thenExecute(() -> fight(at.p())).thenWaitUntil(() -> {
            foe[0] = helper.getLevel().getEntitiesOfClass(CreatureEntity.class, at.p().getBoundingBox().inflate(60), c -> c.isBattling() && c.isAlive() && Meetings.forTestsIn(at.p(), c) && !Meetings.forTestsOurs(at.p(), c)).stream().findFirst().orElse(null);
            helper.assertTrue(foe[0] != null, "They step out");
        }).thenExecuteAfter(12, () -> {
            helper.assertFalse(Meetings.forTestsIn(at.p(), friend) || Meetings.forTestsIn(at.p(), stranger), "Who only stands there is left alone");
            foe[0].invulnerableTime = 0;
            float health = foe[0].getHealth();
            helper.assertFalse(foe[0].hurt(helper.getLevel().damageSources().playerAttack(stranger), 1) || foe[0].getHealth() < health, "A stranger's blow does nothing");
            helper.assertFalse(stranger.hurt(helper.getLevel().damageSources().mobAttack(foe[0]), 1), "nor is one done to them");
            foe[0].setHealth(foe[0].getMaxHealth());
            foe[0].invulnerableTime = 0;
            helper.assertTrue(foe[0].hurt(helper.getLevel().damageSources().playerAttack(friend), 1), "A friend's does");
        }).thenWaitUntil(() -> helper.assertTrue(Meetings.forTestsIn(at.p(), friend), "and now they are in it")).thenExecute(() -> {
            helper.assertFalse(Meetings.forTestsIn(at.p(), stranger), "The stranger isn't");
            at.p().invulnerableTime = 0;
            helper.assertFalse(at.p().hurt(helper.getLevel().damageSources().playerAttack(friend), 1), "Friends don't hurt each other's side");
            friend.moveTo(at.p().getX() - 95, at.p().getY(), at.p().getZ());
        }).thenWaitUntil(() -> helper.assertTrue(!Meetings.forTestsFightsHere(at.p()) || !Meetings.forTestsIn(at.p(), friend), "Far away they are out of it"))
                .thenWaitUntil(() -> helper.assertFalse(Meetings.forTestsFightsHere(at.p()), "It ends")).thenExecuteAfter(40, () -> {
            helper.assertFalse(RivalArmies.held(army), "and the others may go on");
            AfterBattle.forTestsLeft(at.p());
            Teams.leave(friend);
            GarrisonGameTests.unmeet(helper, at);
        }).thenSucceed();
    }

    /** With both battlefields taken two big armies fight where they stand. */
    @GameTest(template = "floor", batch = "friends_no_room", timeoutTicks = PATIENCE)
    public static void withoutRoomTheyFightOnTheSpot(GameTestHelper helper) {
        var at = GarrisonGameTests.place(helper, "Friendfull", 0, 0);
        GarrisonGameTests.meet(helper, at, 30, 40, 14);
        ServerPlayer one = beside(helper, at), two = beside(helper, at);
        var body = Presets.ALL.get("starter").apply(UUID.randomUUID());
        for (var e : Map.of(one, FieldLand.DESERT, two, FieldLand.SNOW).entrySet())
            helper.assertTrue(Fields.fight(e.getKey(), e.getValue(), FieldForce.sample(body, 0x3F6FD8, Plan.Nature.city(3), 8, 1), FieldForce.sample(body, 0xC83A32, Plan.Nature.city(3), 8, 1)) == Fields.Answer.COMING, "Two battles are on");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(Meetings.forTestsSpeaker(at.p()).isPresent(), "They talk")).thenExecute(() -> {
            fight(at.p());
            helper.assertTrue(Fields.phase(at.p()).isEmpty() && Meetings.forTestsFightsHere(at.p()), "They fight here");
            Fields.leave(one);
            Fields.leave(two);
            at.p().moveTo(at.p().getX() + 200, at.p().getY(), at.p().getZ());
        }).thenWaitUntil(() -> helper.assertFalse(Meetings.forTestsFightsHere(at.p()), "It ends")).thenExecute(() -> GarrisonGameTests.unmeet(helper, at)).thenSucceed();
    }
}
