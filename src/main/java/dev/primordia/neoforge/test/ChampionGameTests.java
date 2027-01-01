package dev.primordia.neoforge.test;

import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.companion.ArenaRules;
import dev.primordia.core.companion.ChampionRules;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.tribe.MusicRules;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.vehicle.BoltThrowers;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.entity.Champion;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.tribe.RivalCamps;
import dev.primordia.neoforge.tribe.RivalMusic;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeGoals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Rival chiefs: ordinary to whoever comes in peace, champions from the first blow. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ChampionGameTests {
    private ChampionGameTests() {}

    /** What the running test does every tick, for steps added while a test's own ticks are being run. */
    private static final List<Runnable> EACH = new ArrayList<>();

    private static void ticks(GameTestHelper helper) {
        EACH.clear();
        helper.onEachTick(() -> List.copyOf(EACH).forEach(Runnable::run));
    }

    private static void eachTick(Runnable run) { EACH.add(run); }

    private static void later(int ticks, Runnable run) {
        int[] left = {ticks};
        EACH.add(() -> { if (--left[0] == 0) run.run(); });
    }

    // ---- a rival camp -----------------------------------------------------------------------------------------

    /** A rival's camp on open ground with a player in it who leads the tribe next door. */
    private record Camp(GameTestHelper helper, Tribe tribe, UUID rival, ServerPlayer p) {
        static Camp of(GameTestHelper helper) {
            ticks(helper);
            PackFightGameTests.field(helper, 20);
            ServerPlayer p = TestPlayers.mock(helper);
            p.setGameMode(GameType.SURVIVAL);
            Tribe t = RivalGameTests.tribe(helper, 1);
            t = new Tribe(t.id(), p.getUUID(), t.name(), t.totem(), t.copy(), t.food(), t.members(), 2, 0, 0, t.freeHatched(), t.nextFreeHatch(), 0, t.foundedDay(), 1);
            TribeSavedData.get(p.server).put(t);
            RivalTribe r = RivalGameTests.rivalAt(helper, t, new BlockPos(3, 1, 3));
            p.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 9.5)));
            return new Camp(helper, t, r.id(), p);
        }

        CreatureEntity chief() { return RivalCamps.chief(p.server, rival); }

        RivalTribe record() { return RivalSavedData.get(p.server).get(rival).orElseThrow(); }

        List<CreatureEntity> guards() {
            return helper.getLevel().getEntitiesOfClass(CreatureEntity.class, new AABB(helper.absolutePos(new BlockPos(3, 1, 3))).inflate(40),
                    c -> c.isAlive() && !RivalCamps.isChief(c) && RivalCamps.rivalOf(c).filter(rival::equals).isPresent());
        }

        /** Runs {@code then} once the camp's people are out. */
        void whenShown(Consumer<CreatureEntity> then) {
            boolean[] ran = {false};
            int[] waited = {0};
            eachTick(() -> {
                if (!ran[0] && ++waited[0] == 180) helper.fail("The camp isn't out: chief " + chief() + ", guards " + guards().stream().map(g -> g.blockPosition().toShortString()).toList() + " of " + record().members()
                        + ", " + record() + ", player at " + p.blockPosition().toShortString() + (p.isAlive() ? "" : ", dead"));
                if (ran[0] || chief() == null || guards().size() < 6) return;
                ran[0] = true;
                then.accept(chief());
            });
        }

        void strike(LivingEntity who, float amount) {
            who.invulnerableTime = 0;
            who.hurt(helper.getLevel().damageSources().playerAttack(p), amount);
        }

        /** A companion of the player's that stands its ground and lasts. */
        CreatureEntity friend(double x, double z) {
            CreatureEntity c = PackFightGameTests.companion(helper, p, x, z);
            c.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(900);
            c.setHealth(900);
            return c;
        }

        void done(CreatureEntity... more) {
            for (CreatureEntity c : more) c.discard();
            for (CreatureEntity c : guards()) c.discard();
            if (chief() != null) chief().discard();
            RivalSavedData.get(p.server).forgetTribe(tribe.id());
            TribeSavedData.get(p.server).remove(tribe.id());
            helper.succeed();
        }
    }

    private static void peaceful(GameTestHelper helper, CreatureEntity chief, String after) {
        helper.assertTrue(!chief.champion().on() && !chief.isChampion() && !chief.fightsAsBoss() && !chief.staggers(), "Still an ordinary chief after " + after);
        helper.assertTrue(chief.threat().scores().isEmpty() && !chief.recovery().fighting() && chief.getTarget() == null, "Nobody threatens it after " + after
                + ": scores " + chief.threat().scores() + ", fighting " + chief.recovery().fighting() + ", target " + chief.getTarget());
    }

    /** Whatever is done to a won chief, it stays an ordinary one. */
    private static void won(Camp c, CreatureEntity chief) {
        c.helper.assertTrue(c.record().won(), "The rival is won");
        c.helper.assertTrue(Champion.could(chief) == ChampionRules.Kind.NONE, "A won chief can't be a champion");
        c.strike(chief, 1);
        c.helper.assertFalse(chief.champion().on(), "Not even when it is struck");
        RivalCamps.forTestsShow(c.p.server, c.record());
        double body = chief.getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
        c.helper.assertTrue(Math.abs(chief.getMaxHealth() - Math.max(2 * body, RivalRules.WON_CHIEF_MIN_HEALTH)) < 0.1, "It has an ordinary chief's health again: " + chief.getMaxHealth());
    }

    /** A hostile camp that was just fed lets the chief stand among it, until someone on the chief's side strikes. */
    /**
     * Playtest, 25 Dec 2026: a rival camp's members keep a day with roles from their land, not standing about, and its
     * chief stands out: taller, a headdress, the staff and its name shown.
     */
    @GameTest(template = "floor", batch = "rival_routines", timeoutTicks = 400)
    public static void aRivalCampKeepsADayAndItsChiefStandsOut(GameTestHelper helper) {
        // Mid-morning: before work starts the members sit at the fire, and the hour here is whatever the last test left.
        var world = helper.getLevel().getServer().overworld();
        world.setDayTime(Math.floorDiv(world.getDayTime(), 24000L) * 24000L + 3000);
        Camp c = Camp.of(helper);
        c.p.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 28.5))); // in sight of the camp, but nobody stops to look at them
        c.whenShown(chief -> {
            helper.assertTrue(chief.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(dev.primordia.neoforge.tribe.Outfits.HEADDRESS.get()), "The chief wears a headdress");
            helper.assertTrue(chief.tribeTool().equals(dev.primordia.neoforge.tribe.RivalLife.CHIEF_STAFF), "The chief carries the staff: " + chief.tribeTool());
            helper.assertTrue(chief.isCustomNameVisible(), "The chief's name shows from afar");
            var scale = net.minecraft.world.entity.ai.attributes.Attributes.SCALE;
            helper.assertTrue(chief.getAttributeValue(scale) > chief.getAttributeBaseValue(scale) * 1.2, "The chief stands taller than its members");
            List<CreatureEntity> members = c.guards();
            int guards = 0;
            for (CreatureEntity m : members) {
                var role = dev.primordia.neoforge.tribe.RivalLife.roleOf(m);
                helper.assertTrue(role.isPresent() && m.tribeTool().equals(role.get().tool), "Each member has a role and its tool: " + m.tribeTool());
                if (role.get() == dev.primordia.core.tribe.RivalRoutineRules.Role.GUARD) guards++;
            }
            helper.assertTrue(guards >= 1, "The camp keeps a guard");
            List<Vec3> before = members.stream().map(CreatureEntity::position).toList();
            // Looked at every half second, not once at the end: one that has been out and is back, or is between two jobs just then, didn't stand still.
            java.util.Set<Integer> busy = new java.util.HashSet<>();
            for (int at = 10; at <= 200; at += 10) later(at, () -> {
                for (int i = 0; i < members.size(); i++) {
                    CreatureEntity m = members.get(i);
                    if (m.position().distanceTo(before.get(i)) > 1.0 || m.activity() != dev.primordia.core.anim.Activity.NONE) busy.add(i);
                }
            });
            later(201, () -> {
                helper.assertTrue(busy.size() >= members.size() / 2, "Members are about their day, not standing still: " + busy.size() + " of " + members.size());
                c.done();
            });
        });
    }

    @GameTest(template = "floor", batch = "champion_truce", timeoutTicks = 300)
    public static void aFedCampHoldsOffUntilStruck(GameTestHelper helper) {
        Camp c = Camp.of(helper);
        dev.primordia.neoforge.faction.Relations.change(c.p.server, dev.primordia.core.faction.Side.tribe(c.tribe.id()),
                dev.primordia.core.faction.Side.tribe(c.rival), -80 - dev.primordia.neoforge.tribe.Rivals.meter(c.p.server, c.record()));
        dev.primordia.neoforge.tribe.Rivals.giveGift(c.p.server, c.record(), RivalRules.METER_GIFT);
        c.whenShown(chief -> {
            helper.assertTrue(RivalCamps.holdsOff(c.p.server, c.rival), "Fed, the camp holds off");
            later(60, () -> {
                helper.assertTrue(c.guards().stream().allMatch(g -> g.getTarget() == null), "Nobody goes for the chief who fed them");
                CreatureEntity guard = c.guards().get(0);
                c.strike(guard, 1);
                helper.assertFalse(RivalCamps.holdsOff(c.p.server, c.rival), "A blow ends the peace");
                // The camp looks for someone to fight once a second, and a guard may drop a target between looks: wait for
                // a guard to have one, rather than look on one fixed tick. With none, the test runs out of time and fails.
                boolean[] fought = {false};
                eachTick(() -> {
                    if (fought[0] || c.guards().stream().noneMatch(g -> g.getTarget() != null)) return;
                    fought[0] = true;
                    c.done(chief);
                });
            });
        });
    }

    @GameTest(template = "floor", batch = "champion_music", timeoutTicks = 200)
    public static void musicWinsARivalWithNoFight(GameTestHelper helper) {
        Camp c = Camp.of(helper);
        c.whenShown(chief -> {
            // Half warm already: a day's three songs take it to 90, and it joins when the chief says yes.
            dev.primordia.neoforge.faction.Relations.change(c.p.server, dev.primordia.core.faction.Side.tribe(c.record().tribe()),
                    dev.primordia.core.faction.Side.tribe(c.rival), 45 - Rivals.meter(c.p.server, c.record()));
            for (int round = 0; round < dev.primordia.core.tribe.RivalWants.SONGS_IN_A_ROW && !c.record().offers(Rivals.meter(c.p.server, c.record())); round++) {
                RivalMusic.forTestsRested(c.p.server, c.rival);
                RivalMusic.forTestsRun(c.p.server, c.p.getUUID(), c.rival, 4);
                RivalMusic.forTestsBand(c.rival, MusicRules.BAND_FULL);
                for (int i = 0; i < 4; i++) {
                    RivalMusic.forTestsAnswer(c.p, true);
                    peaceful(helper, chief, "a tune");
                }
            }
            helper.assertFalse(c.record().won(), "It waits for a yes");
            helper.assertTrue(dev.primordia.neoforge.tribe.RivalMeetings.forTestsAccept(c.p.server, c.rival), "It offers to join");
            won(c, chief);
            c.done(chief);
        });
    }

    @GameTest(template = "floor", batch = "champion_gifts", timeoutTicks = 200)
    public static void giftsAndTalkNeverStartAFight(GameTestHelper helper) {
        Camp c = Camp.of(helper);
        c.whenShown(chief -> {
            c.p.moveTo(chief.position().add(1, 0, 0));
            Social.greet(c.p, chief);
            RivalCamps.chiefTalk(c.p, chief);
            peaceful(helper, chief, "a talk");
            int before = Rivals.meter(c.p.server, c.record());
            for (int i = 0; i < 4; i++) Rivals.giveGift(c.p.server, c.record(), 4);
            helper.assertTrue(Rivals.meter(c.p.server, c.record()) > before, "The gifts count as they did");
            peaceful(helper, chief, "gifts");
            later(60, () -> {
                peaceful(helper, chief, "standing beside it");
                c.done();
            });
        });
    }

    @GameTest(template = "floor", batch = "champion_friend", timeoutTicks = 200)
    public static void friendshipWinsARivalWithNoFight(GameTestHelper helper) {
        long was = helper.getLevel().getDayTime();
        helper.getLevel().setDayTime(was - was % 24000 + 18000);
        Camp c = Camp.of(helper);
        c.whenShown(chief -> {
            // At night a wild meat-eater goes for anyone this close; a camp at peace doesn't.
            c.p.moveTo(chief.getX() + 1, chief.getY(), chief.getZ());
            for (CreatureEntity e : c.guards()) helper.assertFalse(e.attacksOnSight(c.p), "Its guards don't hunt you");
            helper.assertFalse(chief.attacksOnSight(c.p), "Nor does it");
            for (int i = 0; i < 40 && !c.record().offers(Rivals.meter(c.p.server, c.record())); i++) {
                dev.primordia.neoforge.faction.Relations.change(c.p.server, dev.primordia.core.faction.Side.tribe(c.record().tribe()), dev.primordia.core.faction.Side.tribe(c.rival), 5);
                peaceful(helper, chief, "a warmer day");
            }
            helper.assertTrue(dev.primordia.neoforge.tribe.RivalMeetings.forTestsAccept(c.p.server, c.rival), "Warm enough, it offers to join");
            helper.assertTrue(c.record().wonBy().orElseThrow() == dev.primordia.core.tribe.RivalTribe.Route.TRIALS, "as a friend");
            won(c, chief);
            helper.getLevel().setDayTime(was);
            c.done(chief);
        });
    }

    // ---- the fight --------------------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "champion_blow", timeoutTicks = 200)
    public static void theFirstBlowMakesAChampion(GameTestHelper helper) {
        Camp c = Camp.of(helper);
        c.whenShown(chief -> {
            chief.setNoAi(true);
            chief.hurt(helper.getLevel().damageSources().generic(), 1);
            helper.assertFalse(chief.champion().on(), "A fall or a fire is nobody's blow");
            CreatureEntity guard = c.guards().get(0);
            c.strike(guard, 1);
            helper.assertFalse(guard.fightsAsBoss() || chief.champion().on(), "Striking a guard makes nobody a champion");
            c.strike(chief, 2);
            helper.assertTrue(chief.champion().kind() == ChampionRules.Kind.TRIBE && chief.isChampion(), "The first blow does");
            helper.assertTrue(chief.staggers() && chief.fightsAsBoss() && chief.recovery().fighting() && !chief.weakness().applies(), "With a stagger bar, and no tough hide");
            helper.assertTrue(chief.staggerFill() > 0 || chief.getHealth() < chief.getMaxHealth(), "And the blow lands");
            helper.assertTrue(chief.getMaxHealth() >= RivalRules.CHIEF_MIN_HEALTH && chief.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) >= RivalRules.CHIEF_MIN_ATTACK - 1e-6, "Tough, and it hits hard");
            helper.assertTrue(Champion.could(guard) == ChampionRules.Kind.NONE, "Its guards stay ordinary");
            c.done();
        });
    }

    @GameTest(template = "floor", batch = "champion_strikes", timeoutTicks = 200)
    public static void itsOwnBlowStartsTheFightToo(GameTestHelper helper) {
        Camp c = Camp.of(helper);
        c.whenShown(chief -> {
            chief.setNoAi(true);
            CreatureEntity friend = c.friend(3.5, 5);
            friend.setNoAi(true);
            friend.hurt(helper.getLevel().damageSources().mobAttack(chief), 3);
            helper.assertTrue(chief.champion().on(), "Its blow at a companion counts");
            c.done(friend);
        });
    }

    @GameTest(template = "floor", batch = "champion_rally", timeoutTicks = 300)
    public static void itRalliesTheGuardsAtHalfHealth(GameTestHelper helper) {
        Camp c = Camp.of(helper);
        c.whenShown(chief -> {
            chief.setNoAi(true);
            c.guards().forEach(g -> g.setNoAi(true));
            c.strike(chief, 2);
            int[] at = {0};
            eachTick(() -> {
                at[0]++;
                chief.setTarget(c.p);
                c.p.setHealth(c.p.getMaxHealth());
                if (at[0] == 45) {
                    helper.assertTrue(c.guards().stream().noneMatch(g -> g.getTarget() != null), "With no kin to fight they leave it to their chief");
                    chief.setHealth(chief.getMaxHealth() * 0.49f);
                    c.strike(chief, 0.1f);
                }
                if (at[0] < 70) return;
                helper.assertTrue(chief.phase().called() && chief.phase().now() == 1, "It rallies, and has no second phase");
                helper.assertTrue(c.guards().stream().allMatch(g -> g.getTarget() == c.p), "They come at its call");
                c.done();
            });
        });
    }

    @GameTest(template = "floor", batch = "champion_edge", timeoutTicks = 700)
    public static void itKeepsToItsCampAndRecovers(GameTestHelper helper) {
        Camp c = Camp.of(helper);
        c.whenShown(chief -> {
            chief.setNoAi(true);
            c.guards().forEach(LivingEntity::discard);
            c.strike(chief, 5);
            float hurt = chief.getHealth();
            int edge = ChampionRules.CAMP_RING + ArenaRules.PAST_RING;
            c.p.moveTo(helper.absoluteVec(new Vec3(3.5 + edge + 2, 1, 3.5)));
            c.strike(chief, 5);
            helper.assertTrue(chief.getHealth() == hurt, "Nobody outside the camp can hurt it");
            helper.assertFalse(chief.canAttack(c.p), "And it doesn't go after them");
            helper.succeedWhen(() -> {
                helper.assertTrue(chief.getHealth() == chief.getMaxHealth(), "Left alone it is whole again: " + chief.getHealth());
                helper.assertTrue(!chief.champion().on() && !chief.isChampion() && !chief.staggers(), "And an ordinary chief");
                c.strike(chief, 1);
                float left = chief.getHealth();
                c.strike(chief, 1);
                helper.assertTrue(chief.champion().on() && chief.getHealth() == left, "One blow from out here gets through, and no more");
                c.done();
            });
        });
    }

    // ---- a war party ------------------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "champion_party", timeoutTicks = 700)
    public static void aWarPartyFightsTheGuardsAndThreeTakeTheChampion(GameTestHelper helper) {
        Camp c = Camp.of(helper);
        c.whenShown(chief -> {
            var hp = chief.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            hp.setBaseValue(1000);
            chief.setHealth(chief.getMaxHealth());
            for (CreatureEntity g : c.guards()) {
                g.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(900);
                g.setHealth(g.getMaxHealth());
            }
            List<CreatureEntity> party = new ArrayList<>();
            for (int i = 0; i < 10; i++) party.add(c.friend(-1.5 + i, 10));
            c.strike(chief, 5);
            party.forEach(k -> k.setTarget(chief));
            int[] at = {0}, most = {0}, paired = {0}, close = {0};
            eachTick(() -> {
                at[0]++;
                c.p.setHealth(c.p.getMaxHealth());
                if (at[0] % 40 == 0) c.strike(chief, 1);
                // Sent at the champion again now and then, all but those a guard is on: else eight may settle on the six guards, and two are left for it.
                for (CreatureEntity k : party)
                    if (k.getTarget() == null || at[0] % 40 == 0 && c.guards().stream().noneMatch(g -> g.getTarget() == k)) k.setTarget(chief);
                if (at[0] < 60) return;
                most[0] = Math.max(most[0], chief.champion().placesTaken());
                close[0] = Math.max(close[0], (int) party.stream().filter(k -> k.getTarget() == chief && k.swinging && k.getLastHurtMob() == chief && k.tickCount - k.getLastHurtMobTimestamp() < 2).count());
                var on = new HashSet<LivingEntity>();
                long busy = c.guards().stream().map(CreatureEntity::getTarget).filter(t -> t != null && t != c.p).peek(on::add).count();
                if (busy >= 5 && on.size() >= busy - 1) paired[0]++; // one may be off after whoever just hit it
                helper.assertTrue(most[0] <= ChampionRules.KIN_PLACES && close[0] <= ChampionRules.KIN_PLACES, "Never more than three of the ten: " + most[0] + ", striking " + close[0]);
                boolean helps = party.stream().anyMatch(k -> k.getTarget() instanceof CreatureEntity g && g != chief && g.groupOwner().equals(chief.groupOwner()));
                if (at[0] == 580) helper.fail("Places taken " + most[0] + ", ticks with every guard on one of its own " + paired[0] + ", the others help " + helps);
                if (at[0] < 300 || most[0] < ChampionRules.KIN_PLACES || paired[0] <= 60 || !helps) return;
                c.done(party.toArray(CreatureEntity[]::new));
            });
        });
    }

    @GameTest(template = "floor", batch = "champion_kin", timeoutTicks = 200)
    public static void tribeMembersTakePlacesAndStepOut(GameTestHelper helper) {
        Camp c = Camp.of(helper);
        c.whenShown(chief -> {
            c.guards().forEach(LivingEntity::discard);
            chief.setNoAi(true);
            chief.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 6.5)));
            c.p.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 9)));
            CreatureEntity kin = PackFightGameTests.creature(helper, 4.5, 8.2);
            Tribe t = TribeSavedData.get(c.p.server).get(c.tribe.id()).orElseThrow().join(kin.getUUID(), TribeMember.Kind.KIN, 8);
            TribeSavedData.get(c.p.server).put(t);
            Ownership.assign(kin, Owner.settlement(t.id()));
            TribeGoals.toggleFollow(c.p, kin);
            helper.assertTrue(kin.packFight().bossForTest() == null, "Nothing to fight");
            kin.setTarget(chief);
            helper.assertTrue(kin.packFight().bossForTest() == null, "An ordinary chief has no places round it");
            c.strike(chief, 2);
            helper.assertTrue(kin.packFight().bossForTest() == chief, "A champion has, for a tribe's kin too");
            double before = chief.threat().scoreOf(c.p);
            chief.hurt(helper.getLevel().damageSources().mobAttack(kin), 4);
            chief.invulnerableTime = 0;
            double kins = chief.threat().scoreOf(kin), mine = chief.threat().scoreOf(c.p) - before;
            helper.assertTrue(kins > 0 && Math.abs(mine - kins * ChampionRules.LEADER_SHARE) < 0.01, "Half of its damage counts as its leader's: " + mine + " of " + kins);
            chief.setTarget(c.p);
            chief.startMoveForTest(MoveRules.Kind.STOMP);
            helper.assertTrue(kin.packFight().answers(), "It makes room for a move that isn't meant for it");
            c.done(kin);
        });
    }

    @GameTest(template = "floor", batch = "champion_rout", timeoutTicks = 300)
    public static void theGuardsRunWhenItFalls(GameTestHelper helper) {
        Camp c = Camp.of(helper);
        c.whenShown(chief -> {
            CreatureEntity friend = c.friend(3.5, 8);
            c.strike(chief, 1);
            CreatureEntity guard = c.guards().get(0);
            guard.setNoAi(true);
            guard.moveTo(chief.position().add(2, 0, 0));
            // Both blows from the front: a body's plates and shell make its sides differ.
            guard.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, c.p.getEyePosition());
            guard.setYBodyRot(guard.getYRot());
            float full = guard.getHealth();
            c.strike(guard, 4);
            float beside = full - guard.getHealth();
            guard.setHealth(full);
            guard.moveTo(chief.position().add(12, 0, 0));
            guard.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, c.p.getEyePosition());
            guard.setYBodyRot(guard.getYRot());
            c.strike(guard, 4);
            helper.assertTrue(beside < full - guard.getHealth(), "Beside its champion a guard takes less: " + beside);
            guard.setNoAi(false);
            // On their way into the fight, as most are when it falls.
            for (CreatureEntity g : c.guards()) {
                g.moveTo(chief.position().add(5, 0, 0));
                g.getNavigation().moveTo(c.p.getX(), c.p.getY(), c.p.getZ(), 1);
            }
            c.strike(chief, 100000);
            helper.assertFalse(chief.isAlive(), "Down it goes");
            var people = c.guards();
            helper.assertTrue(!people.isEmpty() && people.stream().allMatch(g -> g.getTarget() == null), "And its guards let go");
            later(60, () -> {
                helper.assertTrue(people.stream().allMatch(g -> g.getTarget() == null), "They start no fight");
                // How far they have got by now depends on how soon each found its way (31 Dec 2026: 9.6 away of the 10 on a busy machine),
                // so they are given a little longer to be seen running, and the test still fails if none gets away.
                int[] left = {80};
                boolean[] over = {false};
                eachTick(() -> {
                    if (over[0]) return;
                    boolean away = people.stream().anyMatch(g -> g.distanceTo(c.p) > 10);
                    if (!away && --left[0] > 0) return;
                    over[0] = true;
                    helper.assertTrue(away, "They run: " + people.stream().map(g -> String.format("%.1f away, %s, to %s, up %s, doing %s", g.distanceTo(c.p),
                        helper.relativeVec(g.position()), g.getNavigation().getTargetPos(), !g.isDowned(),
                        g.goalSelector.getAvailableGoals().stream().filter(w -> w.isRunning()).map(w -> w.getGoal().getClass().getSimpleName()).toList())).toList() + ", you at " + helper.relativeVec(c.p.position()));
                    c.done(friend);
                });
            });
        });
    }

    // ---- a city's chief ---------------------------------------------------------------------------------------

    /** The last stand by the bell: everyone but the chief and its honour guards is out of it. */
    private static void stand(GameTestHelper helper, int away, java.util.function.BiConsumer<SiegeGameTests.Field, CreatureEntity> then) {
        ticks(helper);
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, away);
        f.level().setDayTime(18000);
        later(5, () -> {
            f.p().moveTo(Vec3.atBottomCenterOf(f.centre().offset(5, 0, 0)));
            Sieges.forTestsInWar(f.server(), f.city()); // where a chief still makes a last stand by the bell
            f.night();
            f.night();
            Sieges.forTestsSetMeter(f.server(), f.city(), 0.9999);
            for (int i = 0; i < 8 && Sieges.on(f.server(), f.city()).orElseThrow().phase() == SiegeRules.Phase.OPEN; i++) {
                down(f);
                f.night();
            }
            helper.assertTrue(Sieges.on(f.server(), f.city()).orElseThrow().phase() == SiegeRules.Phase.CAPTAIN, "Its last stand");
            CreatureEntity chief = Sieges.forTestsChief(f.level(), f.city()).orElseThrow();
            chief.setNoAi(true);
            honour(f).forEach(g -> g.setNoAi(true));
            helper.assertTrue(Champion.could(chief) == ChampionRules.Kind.CITY && !chief.champion().on(), "It could be a champion, and isn't yet: " + Champion.could(chief) + " " + chief.champion().kind());
            then.accept(f, chief);
        });
    }

    /** Clears a level street this long from the chief, whatever the town has built round its bell, and returns the way it runs. */
    private static Vec3 open(SiegeGameTests.Field f, CreatureEntity chief, int blocks) {
        BlockPos from = chief.blockPosition();
        for (BlockPos at : BlockPos.betweenClosed(from.offset(-4, -1, -4), from.offset(blocks + 4, 7, 4)))
            f.level().setBlock(at, (at.getY() < from.getY() ? net.minecraft.world.level.block.Blocks.COBBLESTONE : net.minecraft.world.level.block.Blocks.AIR).defaultBlockState(), 2);
        return new Vec3(1, 0, 0);
    }

    private static void board(SiegeGameTests.Field f, VehicleEntity v) {
        if (!f.p().startRiding(v, true) || v.getFirstPassenger() != f.p()) throw new net.minecraft.gametest.framework.GameTestAssertException("Aboard: " + v + " " + v.getPassengers() + " " + f.p().getVehicle() + " " + f.p().isAlive() + " " + v.isRemoved());
    }

    private static void end(SiegeGameTests.Field f) {
        f.level().setDayTime(1000);
        f.done();
    }

    private static void down(SiegeGameTests.Field f) {
        for (CreatureEntity g : Sieges.forTestsDefenders(f.level(), f.city())) {
            g.invulnerableTime = 0;
            g.hurt(f.level().damageSources().playerAttack(f.p()), 100000);
        }
    }

    private static List<CreatureEntity> honour(SiegeGameTests.Field f) {
        return Sieges.forTestsDefenders(f.level(), f.city()).stream().filter(g -> g.getPersistentData().getString("PrimordiaCityRole").equals("honour")).toList();
    }

    private static void hit(SiegeGameTests.Field f, LivingEntity e, float amount) {
        e.invulnerableTime = 0;
        e.hurt(f.level().damageSources().playerAttack(f.p()), amount);
    }

    @GameTest(template = "floor", batch = "champion_city", timeoutTicks = 300)
    public static void aCityChiefHasTwoPhasesAndYields(GameTestHelper helper) {
        stand(helper, 12000, (f, chief) -> {
            hit(f, chief, 2);
            helper.assertTrue(chief.champion().kind() == ChampionRules.Kind.CITY && chief.phase().now() == 1, "The first blow makes it a champion");
            helper.assertTrue(chief.getMaxHealth() >= ChampionRules.CITY_HEALTH - 0.1 && chief.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) >= ChampionRules.CITY_ATTACK - 1e-6, "Tough, and it hits hard");
            chief.setNoAi(false);
            chief.setHealth(chief.getMaxHealth() * 0.59f);
            boolean[] yielded = {false};
            helper.succeedWhen(() -> {
                f.p().setHealth(f.p().getMaxHealth());
                helper.assertTrue(yielded[0] || chief.phase().now() == 2, "Its second phase starts under 60%: " + chief.champion().kind() + " " + chief.getHealth() + "/" + chief.getMaxHealth() + " target " + chief.getTarget() + " fighting " + chief.recovery().fighting() + " at " + chief.distanceTo(f.p()) + " " + chief.combatPhase() + " " + chief.brain().lastMove() + " goals " + chief.goalSelector.getAvailableGoals().stream().filter(g -> g.isRunning()).map(g -> g.getGoal().getClass().getSimpleName()).toList());
                if (!yielded[0]) {
                    yielded[0] = true;
                    hit(f, chief, 100000);
                }
                helper.assertTrue(chief.isAlive() && Math.abs(chief.getHealth() - chief.getMaxHealth() * SiegeRules.CHIEF_YIELDS) < 0.5, "It yields at a quarter: " + chief.getHealth());
                helper.assertTrue(!chief.champion().on(), "And fights no more");
                hit(f, chief, 5);
                helper.assertTrue(!chief.champion().on(), "Whatever is done to it");
                f.night();
                helper.assertTrue(Sieges.on(f.server(), f.city()).orElseThrow().phase() == SiegeRules.Phase.BELL, "The bell rope is next");
                end(f);
            });
        });
    }

    @GameTest(template = "floor", batch = "champion_vehicles", timeoutTicks = 300)
    public static void vehiclesShakeACityChampionAndNeverHurtIt(GameTestHelper helper) {
        stand(helper, 13000, (f, chief) -> {
            honour(f).forEach(g -> g.moveTo(chief.position().add(0, 0, -20)));
            Vec3 way = open(f, chief, 10), home = chief.position();
            float health = chief.getHealth();
            // A bolt.
            VehicleEntity thrower = f.vehicle(BlockPos.containing(home.add(way.scale(9))), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.BOLT_THROWER);
            board(f, thrower);
            f.p().lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, chief.getBoundingBox().getCenter());
            helper.assertTrue(BoltThrowers.forTestsShoot(f.level(), thrower), "The bolt thrower has the chief in sight");
            BoltThrowers.forTestsLand();
            helper.assertTrue(chief.champion().on() && chief.getHealth() == health, "A bolt starts the fight and takes nothing: " + chief.getHealth());
            f.p().stopRiding();
            thrower.discard();
            // A catapult's stone, by an honour guard as well.
            chief.clearStaggerForTest();
            CreatureEntity guard = honour(f).get(0);
            VehicleEntity catapult = f.vehicle(BlockPos.containing(home.add(way.scale(10))), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.CATAPULT);
            board(f, catapult);
            helper.assertFalse(Evade.allowed(f.p()), "A rider can't Evade");
            helper.assertTrue(Vehicles.throwCatapult(f.level(), catapult), "It lobs at the chief");
            helper.assertTrue(Math.abs(chief.staggerFill() - ChampionRules.LOB_STAGGER) < 1e-6 && chief.getHealth() == health, "A tenth of the bar, and no harm: " + chief.staggerFill());
            guard.moveTo(home.add(way.scale(-1)));
            helper.assertTrue(Vehicles.throwCatapult(f.level(), catapult), "And again");
            helper.assertTrue(Sieges.forTestsDucks(guard), "The honour guard beside it ducks");
            guard.moveTo(home.add(0, 0, -20));
            f.p().stopRiding();
            catapult.discard();
            // A ram.
            chief.clearStaggerForTest();
            VehicleEntity ram = f.vehicle(BlockPos.containing(home), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.RAM);
            ram.moveTo(home.add(way.scale(ram.getBbWidth() / 2 + chief.getBbWidth() / 2 + 0.2)));
            ram.setYRot((float) MoveRules.yawToward(-way.x, -way.z)); // its front to the chief
            board(f, ram);
            still(ram);
            helper.assertFalse(Vehicles.ramChampion(f.level(), ram), "Standing still does nothing");
            driven(ram, way);
            helper.assertTrue(Vehicles.ramChampion(f.level(), ram), "Driven into it, it shakes it");
            helper.assertTrue(Math.abs(chief.staggerFill() - ChampionRules.RAM_STAGGER) < 1e-6 && chief.getHealth() == health, "A quarter of the bar: " + chief.staggerFill());
            driven(ram, way);
            helper.assertFalse(Vehicles.ramChampion(f.level(), ram), "Once in six seconds");
            // It charges into the ram's front.
            ram.moveTo(home.add(way.scale(8)));
            chief.setNoAi(false);
            later(1, () -> chief.chargeForTest(f.p())); // once it has turned to them
            boolean[] stunned = {false};
            eachTick(() -> stunned[0] |= chief.combatPhase() == MoveRules.Phase.STUNNED);
            helper.succeedWhen(() -> {
                helper.assertTrue(stunned[0], "Its charge ends on the ram: " + chief.distanceTo(ram));
                f.p().stopRiding();
                ram.discard();
                end(f);
            });
        });
    }

    /** As if it had come this far along {@code way} in the last tick. */
    private static void driven(VehicleEntity v, Vec3 way) {
        v.xo = v.getX() + way.x * 0.2;
        v.zo = v.getZ() + way.z * 0.2;
    }

    private static void still(VehicleEntity v) {
        v.xo = v.getX();
        v.zo = v.getZ();
    }

    @GameTest(template = "floor", batch = "champion_catapult", timeoutTicks = 300)
    public static void itChargesACatapultThatHasLobbedTwice(GameTestHelper helper) {
        stand(helper, 14000, (f, chief) -> {
            honour(f).forEach(g -> g.moveTo(chief.position().add(0, 0, -20)));
            VehicleEntity catapult = f.vehicle(BlockPos.containing(chief.position().add(open(f, chief, 10).scale(9))), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.CATAPULT);
            board(f, catapult);
            chief.setNoAi(false);
            Vehicles.throwCatapult(f.level(), catapult);
            helper.assertTrue(chief.champion().on(), "The first lob starts the fight");
            boolean[] charged = {false};
            later(10, () -> Vehicles.throwCatapult(f.level(), catapult));
            eachTick(() -> {
                f.p().setHealth(f.p().getMaxHealth());
                catapult.setHealth(catapult.getMaxHealth());
                charged[0] |= chief.brain().lastWhy() == dev.primordia.core.companion.BossMoves.Why.SHOOTER;
            });
            helper.succeedWhen(() -> {
                helper.assertTrue(charged[0], "It answers whoever works the catapult: " + chief.brain().lastMove() + " " + chief.brain().lastWhy());
                f.p().stopRiding();
                catapult.discard();
                end(f);
            });
        });
    }

    @GameTest(template = "floor", batch = "champion_honour", timeoutTicks = 200)
    public static void honourGuardsDrawTheKinOffTheirChief(GameTestHelper helper) {
        stand(helper, 15000, (f, chief) -> {
            hit(f, chief, 2);
            CreatureEntity guard = honour(f).get(0);
            honour(f).stream().skip(1).forEach(LivingEntity::discard);
            guard.moveTo(chief.position().add(2, 0, 0));
            guard.setNoAi(false);
            CreatureEntity friend = PackFightGameTests.companion(helper, f.p(), 3, 3);
            friend.moveTo(chief.position().add(1, 0, 2));
            friend.setNoAi(true);
            friend.setTarget(chief);
            helper.succeedWhen(() -> {
                helper.assertTrue(friend.getTarget() == guard, "It turns to the guard: " + friend.getTarget());
                friend.discard();
                end(f);
            });
        });
    }
}
