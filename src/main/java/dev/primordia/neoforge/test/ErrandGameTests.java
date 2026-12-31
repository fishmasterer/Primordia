package dev.primordia.neoforge.test;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.errand.Errand;
import dev.primordia.core.voyage.errand.ErrandBook;
import dev.primordia.core.voyage.errand.ErrandRules;
import dev.primordia.core.voyage.mind.EmpireMind;
import dev.primordia.core.voyage.mind.EmpireTurns;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.voyage.Cargo;
import dev.primordia.neoforge.voyage.EmpireFleets;
import dev.primordia.neoforge.voyage.EmpireMinds;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Errands;
import dev.primordia.neoforge.voyage.Escorts;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.voyage.ShipHails;
import dev.primordia.neoforge.voyage.Voids.CorsairEntity;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/** The empires' freighters: what landing and losing one does to a price, hailing one, robbing it, and saving it from raiders. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ErrandGameTests {
    private ErrandGameTests() {}

    private static final int PATIENCE = 60000;

    /** An empire's freighter in flight, with a pilot beside it: from its border star on its way to its home, {@code along} its first leg. */
    private static final class Scene {
        final GameTestHelper helper;
        final MinecraftServer server;
        final ServerLevel deep;
        final String empire;
        final Star from, to;
        final Spice spice;
        final BlockPos at;
        final ShipToolsGameTests.Rig r;
        final boolean had;

        Scene(GameTestHelper helper, boolean trouble) {
            this.helper = helper;
            server = helper.getLevel().getServer();
            deep = Deep.level(server);
            EmpireGen.Realm realm = EmpireRealms.realms(server).values().stream().filter(e -> e.id().startsWith(EmpireGen.ID) && !e.empire().temperament().fights()).findFirst().orElseThrow();
            empire = realm.id();
            from = Galaxies.galaxy(server).star(EmpireRealms.forTestsBorderStar(server, empire)).orElseThrow();
            to = Galaxies.galaxy(server).star(realm.home()).orElseThrow();
            spice = Empires.wants(server, Galaxies.STAR + to.address()).iterator().next();
            Errand e = new Errand(0, empire, from.address(), to.address(), spice.id, ErrandRules.LOTS, 0, trouble);
            Errands.forTestsSet(server, ErrandBook.EMPTY.pass(ErrandRules.LEG / 2, java.util.Set.of()).start(e));
            at = BlockPos.containing(Errands.forTestsAt(server, 1).orElseThrow()).offset(24, 0, 0);
            r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
            r.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            had = deep.getForcedChunks().contains(ChunkPos.asLong(at));
            force(true);
        }

        private void force(boolean on) {
            for (int x = -2; x <= 1; x++) for (int z = -1; z <= 1; z++) deep.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, on);
        }

        void run(Consumer<Scene> what) {
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(deep.areEntitiesLoaded(ChunkPos.asLong(at)) && deep.isPositionEntityTicking(at)
                    && deep.isPositionEntityTicking(at.offset(-24, 0, 0)), "Waiting for the place to load")).thenExecute(() -> {
                try {
                    EmpireFleets.forTestsClear();
                    Empires.forTestsClearGlut(server, place());
                    r.flyTo(deep, at);
                    stand(0, Stance.NEUTRAL);
                    what.accept(this);
                } finally {
                    Errands.forTestsSet(server, ErrandBook.EMPTY);
                    EmpireFleets.forTestsClear();
                    Empires.forTestsClearGlut(server, place());
                    r.cleanUp();
                    Empires.forTestsForget(server, r.town.id(), r.p.getUUID());
                    if (!had) force(false);
                }
            }).thenSucceed();
        }

        void stand(int meter, Stance stance) {
            Relations.restore(server, Side.town(r.town.id()), Empire.side(empire), new Relation(meter, stance, 0, 0, 0));
        }

        int meter() { return Empires.relation(server, r.town.id(), empire).meter(); }

        /** In the freighter's place, a ship of theirs that is out for something else. */
        void out(Errand.Kind kind, String other) {
            Errands.forTestsSet(server, ErrandBook.EMPTY.pass(ErrandRules.LEG / 2, java.util.Set.of()).start(Errand.of(kind, empire, from.address(), to.address(), other, 0, false)));
        }

        String place() { return Galaxies.STAR + to.address(); }

        int pays() { return Empires.pays(server, r.town.id(), place(), spice); }

        /** To the star it is bound for, as a jump would. */
        void toOther() {
            var sun = Deep.bodies(server, to).get(0);
            r.flyTo(deep, BlockPos.containing(sun.x() + sun.radius() + 60, sun.y(), sun.z()));
        }

        void second() { Errands.forTestsSecond(server, r.p); }

        CorsairEntity ship() {
            second();
            CorsairEntity c = Errands.forTestsShip(1);
            helper.assertTrue(c != null && c.isAlive(), "A pilot near its way meets the freighter");
            return c;
        }

        boolean flying() { return Errands.forTestsBook(server).errand(1).isPresent(); }
    }

    /** Where a load lands its price falls, where one is lost it rises, and a book saved in flight reads back the same. */
    @GameTest(template = "floor", batch = "errands_land", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aLoadMovesThePrice(GameTestHelper helper) {
        new Scene(helper, false).run(s -> {
            int usual = s.pays();
            helper.assertTrue(usual > 0, "The post buys it today");
            ErrandBook flying = Errands.forTestsBook(s.server);
            helper.assertTrue(Errands.forTestsReload(s.server).get().equals(flying), "A trip under way is read back as it was saved");
            Errands.forTestsSet(s.server, flying.pass(ErrandRules.TRIP, java.util.Set.of()));
            s.second();
            int after = s.pays();
            helper.assertTrue(!s.flying() && after < usual && after >= usual * 0.7, "It lands, and the price falls a fifth or so: " + usual + " to " + after);
            Empires.forTestsClearGlut(s.server, s.place());

            Errands.forTestsSet(s.server, flying.lose(1));
            int shortOf = s.pays();
            helper.assertTrue(shortOf >= usual * 1.2, "One that never comes leaves the post short, and it pays more: " + usual + " to " + shortOf);
            helper.assertTrue(Errands.forTestsReload(s.server).get().isShort(s.to.address(), s.spice.id), "That is saved too");
        });
    }

    /** A freighter is hailed: it sells what it carries, says where to, and marks the star on the map. */
    @GameTest(template = "floor", batch = "errands_hail", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aFreighterAnswersAHail(GameTestHelper helper) {
        new Scene(helper, false).run(s -> {
            CorsairEntity c = s.ship();
            helper.assertTrue(c.empire().equals(s.empire) && !c.hostileTo(s.r.p) && c.carry() == ErrandRules.LOTS * SpiceRules.LOT, "It is the empire's, at peace, with its load aboard");
            int[] seen = Errands.marks(s.r.p).stream().mapToInt(Integer::intValue).toArray();
            helper.assertTrue(seen.length == 4 && seen[3] == 2, "It is on the pilot's strip");
            ShipHails.Talk t = ShipHails.forTestsTalk(s.r.p, c);
            helper.assertTrue(t.actions().stream().map(a -> a.id()).toList().equals(List.of("buy", "bound", "escort", "news", "demand")), "It can be asked for its load, its way, news, and all it has: " + t.actions());
            dev.primordia.neoforge.money.Money.earn(s.r.p, 5000, "test");
            int had = dev.primordia.neoforge.money.Money.balance(s.r.p);
            ShipHails.forTestsAct(s.r.p, c, "buy");
            helper.assertTrue(Cargo.count(s.r.ship, Empires.item(s.spice)) == SpiceRules.LOT, "A lot goes into the pilot's hold");
            helper.assertTrue(dev.primordia.neoforge.money.Money.balance(s.r.p) < had, "And is paid for");
            helper.assertTrue(Errands.forTestsBook(s.server).errand(1).orElseThrow().lots() == ErrandRules.LOTS - 1 && c.carry() == (ErrandRules.LOTS - 1) * SpiceRules.LOT, "The ship has one less");
            ShipHails.forTestsAct(s.r.p, c, "bound");
            helper.assertTrue(Galaxies.forTestsStars(s.r.p).containsKey(s.to.address()), "Its star is on the town's map");
            ShipHails.forTestsAct(s.r.p, c, "news");

            s.r.p.teleportTo(s.deep, s.at.getX() + 200, s.at.getY(), s.at.getZ(), 0, 0);
            ShipHails.forTestsAct(s.r.p, c, "buy");
            helper.assertTrue(Errands.forTestsBook(s.server).errand(1).orElseThrow().lots() == ErrandRules.LOTS - 1, "From too far off nothing is done");
        });
    }

    /** It refuses a demand while it is whole; beaten it hands over half, its empire remembers, and its post goes short. */
    @GameTest(template = "floor", batch = "errands_rob", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aBeatenFreighterPays(GameTestHelper helper) {
        new Scene(helper, false).run(s -> {
            CorsairEntity c = s.ship();
            ShipHails.forTestsAct(s.r.p, c, "news"); // the day's first talk is remembered kindly
            int before = s.meter();
            ShipHails.forTestsAct(s.r.p, c, "demand");
            helper.assertTrue(s.flying() && !c.leaving() && s.meter() == before, "Whole, it refuses, and words alone cost nothing: " + s.flying() + c.leaving() + before + " to " + s.meter());
            c.setWard(false); // knocked down, so it doesn't fill again in the quiet between two lines of a test
            dev.primordia.neoforge.voyage.Voids.forTestsEmptyShield(c);
            c.setHealth(c.getMaxHealth() * 0.3f);
            for (int i = 0; i < 80 && !c.struck(); i++) {
                c.tickCount++;
                dev.primordia.neoforge.voyage.Voids.forTestsSecond(c);
            }
            helper.assertTrue(c.struck(), "Alone and beaten, it strikes");
            ShipHails.forTestsAct(s.r.p, c, "demand");
            helper.assertTrue(c.leaving() && !s.flying(), "Then it pays, and its trip is over");
            helper.assertTrue(s.meter() < before, "Its empire remembers the town: " + before + " to " + s.meter());
            helper.assertTrue(Errands.forTestsBook(s.server).isShort(s.to.address(), s.spice.id), "Its post goes short");
            int once = s.meter();
            s.second();
            helper.assertTrue(s.meter() == once, "It is remembered once");
        });
    }

    /** Raiders find one while a pilot is there. Beaten, its empire remembers the help; left alone long enough, it is settled without them. */
    @GameTest(template = "floor", batch = "errands_help", timeoutTicks = PATIENCE, skyAccess = true)
    public static void helpIsRemembered(GameTestHelper helper) {
        new Scene(helper, true).run(s -> {
                CorsairEntity c = s.ship();
                s.second();
                List<CorsairEntity> raiders = Errands.forTestsRaiders(1);
                helper.assertTrue(raiders.size() == 1 && raiders.get(0).corsair(), "One raider is after it, for a new pilot: " + raiders.size());
                helper.assertTrue(dev.primordia.neoforge.voyage.Voids.forTestsTarget(raiders.get(0)) == c, "The ship is what it wants: " + dev.primordia.neoforge.voyage.Voids.forTestsTarget(raiders.get(0)) + ", not " + c);
                long leaves = Errands.forTestsBook(s.server).errand(1).orElseThrow().leaves();
                s.second();
                helper.assertTrue(Errands.forTestsBook(s.server).errand(1).orElseThrow().leaves() == leaves + 20, "It waits where it is meanwhile");
                int before = s.meter();
                for (int i = 0; i < 40 && raiders.get(0).isAlive(); i++) {
                    raiders.get(0).invulnerableTime = 0;
                    raiders.get(0).hurt(s.r.p.damageSources().playerAttack(s.r.p), 500);
                }
                s.second();
                helper.assertTrue(s.meter() > before, "Saved, its empire remembers: " + before + " to " + s.meter());
                helper.assertTrue(Cargo.count(s.r.ship, Empires.item(s.spice)) == SpiceRules.LOT && s.flying() && !Errands.forTestsBook(s.server).errand(1).orElseThrow().trouble(),
                        "It thanks them with a lot, and flies on");
        });
    }

    /** The town's jobs from this empire about its freighters. */
    private static List<EmpireJob> jobs(Scene s) {
        return Jobs.forTestsOpen(s.server, s.r.town.id(), s.empire).stream().filter(j -> ErrandRules.trip(j.target()).isPresent()).toList();
    }

    /** A freighter taken along: it waits once promised, flies beside the pilot, and its load lands when it is seen in; the job is then done. */
    @GameTest(template = "floor", batch = "errands_escort", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aFreighterIsSeenIn(GameTestHelper helper) {
        new Scene(helper, true).run(s -> {
            Errands.forTestsSet(s.server, Errands.forTestsBook(s.server).change(1, Errand::calm)); // no raiders but the escort's own
            Jobs.forTestsPut(s.server, s.r.town.id(), s.empire, List.of());
            CorsairEntity c = s.ship();
            try {
                ShipHails.forTestsAct(s.r.p, c, "escort");
                List<EmpireJob> open = jobs(s);
                helper.assertTrue(open.size() == 1 && open.get(0).kind() == EmpireJob.Kind.ESCORT && !open.get(0).text().isEmpty(), "Its empire opens the job, and says why: " + open);
                Errand before = Errands.forTestsBook(s.server).errand(1).orElseThrow();
                s.second();
                Errand waits = Errands.forTestsBook(s.server).errand(1).orElseThrow();
                helper.assertTrue(waits.leaves() == before.leaves() + 20 && waits.waited() == before.waited() + 20, "It waits for them");
                Escorts.forTestsSecond(s.r.p);
                var convoy = Escorts.forTestsShip(s.r.p);
                helper.assertTrue(convoy != null && convoy.isAlive() && c.isRemoved(), "It comes alongside, one ship and not two");
                s.second();
                helper.assertTrue(Errands.forTestsShip(1) == null && Errands.marks(s.r.p).isEmpty(), "And is not also on its own way");
                int usual = s.pays();
                s.toOther();
                Escorts.forTestsSecond(s.r.p);
                var ambush = Escorts.forTestsAmbush(s.r.p);
                helper.assertTrue(ambush.size() == 1, "One Corsair comes for it, for a new pilot: " + ambush.size());
                ambush.forEach(a -> a.discard());
                Escorts.forTestsSecond(s.r.p);
                helper.assertTrue(!s.flying() && s.pays() < usual, "Seen in, its load lands: " + usual + " to " + s.pays());
                s.second();
                helper.assertTrue(jobs(s).size() == 1 && jobs(s).get(0).done() == 1, "The job is done, and stays to be handed in: " + jobs(s));
            } finally {
                Escorts.forTestsForget(s.r.p);
            }
        });
    }

    /** Shot down beside its pilot: its post goes short, and the job is gone. */
    @GameTest(template = "floor", batch = "errands_escort_lost", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aFreighterLostOnEscortNeverLands(GameTestHelper helper) {
        new Scene(helper, false).run(s -> {
            Jobs.forTestsPut(s.server, s.r.town.id(), s.empire, List.of());
            try {
                ShipHails.forTestsAct(s.r.p, s.ship(), "escort");
                Escorts.forTestsSecond(s.r.p);
                int before = s.meter();
                Escorts.forTestsShip(s.r.p).kill();
                helper.assertTrue(!s.flying() && Errands.forTestsBook(s.server).isShort(s.to.address(), s.spice.id) && s.meter() < before, "Lost, its post goes short and they mind");
                helper.assertTrue(jobs(s).isEmpty(), "There is nothing left to escort: " + jobs(s));
            } finally {
                Escorts.forTestsForget(s.r.p);
            }
        });
    }

    /** A freighter calls a pilot from one jump away, once a day, if their radio lets it. Saved, the job is done; over without them, the job goes and nobody minds. */
    @GameTest(template = "floor", batch = "errands_distress", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aCallFromAnotherStar(GameTestHelper helper) {
        new Scene(helper, false).run(s -> {
            Jobs.forTestsPut(s.server, s.r.town.id(), s.empire, List.of());
            ErrandBook flying = Errands.forTestsBook(s.server);
            s.toOther();
            Errands.forTestsRadio(s.r.p, ErrandRules.Radio.MINE);
            helper.assertTrue(!Errands.forTestsDistress(s.r.p, 1000), "A radio set to jobs only hears nothing");
            Errands.forTestsRadio(s.r.p, ErrandRules.Radio.HELP);
            helper.assertTrue(!Errands.forTestsDistress(s.r.p, 1), "Nothing calls from further than a jump");
            helper.assertTrue(Errands.forTestsDistress(s.r.p, 1000), "Else it calls");
            helper.assertTrue(!Errands.forTestsDistress(s.r.p, 1000), "Once");
            List<EmpireJob> open = jobs(s);
            helper.assertTrue(open.stream().anyMatch(j -> j.kind() == EmpireJob.Kind.DISTRESS && j.target().equals(ErrandRules.target(s.from.address(), 1))), "It is among their jobs: " + open);

            s.r.flyTo(s.deep, s.at);
            s.second();
            s.second();
            List<CorsairEntity> raiders = Errands.forTestsRaiders(1);
            helper.assertTrue(raiders.size() == 1, "The raiders are there when the pilot is: " + raiders.size());
            for (int i = 0; i < 40 && raiders.get(0).isAlive(); i++) {
                raiders.get(0).invulnerableTime = 0;
                raiders.get(0).hurt(s.r.p.damageSources().playerAttack(s.r.p), 500);
            }
            s.second();
            helper.assertTrue(jobs(s).stream().anyMatch(j -> j.kind() == EmpireJob.Kind.DISTRESS && j.done() == 1), "Saved, the job is done: " + jobs(s));

            Errands.forTestsSet(s.server, flying);
            Jobs.forTestsPut(s.server, s.r.town.id(), s.empire, List.of());
            s.toOther();
            helper.assertTrue(Errands.forTestsDistress(s.r.p, 1000), "Another day it calls again");
            int before = s.meter();
            Errands.forTestsSet(s.server, flying.land(1));
            s.second();
            helper.assertTrue(jobs(s).isEmpty() && s.meter() == before, "Over without them, the job goes and nobody minds: " + jobs(s));
        });
    }

    /** One that ran is between stars, not made again whole beside the pilot who beat it. */
    @GameTest(template = "floor", batch = "errands_run", timeoutTicks = PATIENCE, skyAccess = true)
    public static void oneThatRanIsGone(GameTestHelper helper) {
        new Scene(helper, false).run(s -> {
            s.ship().discard();
            s.second();
            s.second();
            helper.assertTrue(s.flying() && Errands.forTestsShip(1) == null && Errands.forTestsAt(s.server, 1).isEmpty(), "Its trip goes on, out of sight");
        });
    }

    // ---- what empires do on their turns -----------------------------------------------------------------------

    private static final String THEM = "primordia:vashti", FOE = "primordia:tessellate";

    /** The trip under way is over by the clock. */
    private static void arrive(MinecraftServer server) {
        ErrandBook b = Errands.forTestsBook(server);
        Errands.forTestsSet(server, b.pass(ErrandRules.TRIP + ErrandRules.LOOK, java.util.Set.of()));
        Errands.forTestsSecond(server);
    }

    /** Settlers hold a star once they land and not before; lost, it stays free, and the third ship isn't sent alone. Builders raise it the same way. */
    @GameTest(template = "floor", batch = "errands_settle", timeoutTicks = 200)
    public static void aStarIsSettledWhenTheShipLands(GameTestHelper helper) {
        TestPlayers.mock(helper);
        MinecraftServer server = helper.getLevel().getServer();
        EmpireTurns.World w = EmpireMinds.forTestsWorld(server);
        Galaxy g = Galaxies.galaxy(server);
        Star home = g.star(EmpireRealms.realms(server).get(THEM).home()).orElseThrow();
        int star = g.stars().stream().filter(s -> EmpireMind.settleable(g, s.address()) && w.holder(s.address()) == null && !w.closed(s.address()) && !w.playerAt(s.address())
                && Deep.bodies(server, s).stream().anyMatch(dev.primordia.core.galaxy.SystemLayout.Body::planet))
                .min(java.util.Comparator.comparingDouble(s -> s.distance(home))).orElseThrow().address();
        EmpireMind.Choice settle = new EmpireMind.Choice(EmpireMind.Act.SETTLE, star, THEM, 1);
        try {
            Errands.forTestsSet(server, ErrandBook.EMPTY);
            helper.assertTrue(Errands.forTestsCarries(server, THEM, settle), "They send a ship");
            Errand e = Errands.forTestsBook(server).out().get(0);
            helper.assertTrue(e.kind() == Errand.Kind.SETTLERS && e.to() == star && THEM.equals(EmpireRealms.forTestsLand(server).get(e.from())), "From a star of theirs: " + e);
            helper.assertTrue(Errands.forTestsReload(server).get().equals(Errands.forTestsBook(server)), "It is read back as it was saved");
            helper.assertTrue(Errands.forTestsCarries(server, THEM, settle) && Errands.forTestsBook(server).out().size() == 1, "One, and not another each day");
            Errands.forTestsSecond(server);
            helper.assertTrue(!EmpireRealms.forTestsLand(server).containsKey(star), "On its way the star is free");
            Errands.forTestsSet(server, Errands.forTestsBook(server).lose(e.id()));
            helper.assertTrue(!EmpireRealms.forTestsLand(server).containsKey(star), "Lost, it stays so");
            Errands.forTestsCarries(server, THEM, settle);
            Errands.forTestsSet(server, Errands.forTestsBook(server).lose(Errands.forTestsBook(server).out().get(0).id()));
            Errands.forTestsCarries(server, THEM, settle);
            ErrandBook third = Errands.forTestsBook(server);
            helper.assertTrue(third.ships(third.out().get(0)) == 1 + ErrandRules.GUARDS && !third.out().get(0).trouble(), "The third time two that fight fly with it");
            helper.assertTrue(Errands.forTestsReload(server).get().equals(third), "And what was lost is saved");
            ErrandBook lost = third.lose(third.out().get(0).id());
            Errands.forTestsSet(server, lost);
            helper.assertTrue(!Errands.forTestsCarries(server, THEM, settle) && Errands.forTestsBook(server).losses().isEmpty(), "With three lost the next is done with no ship to stop, and they begin again");
            Errands.forTestsSet(server, third);
            arrive(server);
            helper.assertTrue(Errands.forTestsBook(server).losses().isEmpty(), "One that made it ends the count");
            helper.assertTrue(THEM.equals(EmpireRealms.forTestsLand(server).get(star)) && EmpireMinds.forTestsWorld(server).raw(star), "They land, and it is theirs, a raw colony");

            Errands.forTestsCarries(server, THEM, new EmpireMind.Choice(EmpireMind.Act.DEVELOP, star, THEM, 1));
            helper.assertTrue(EmpireMinds.forTestsWorld(server).raw(star), "Builders on their way have built nothing");
            arrive(server);
            helper.assertTrue(!EmpireMinds.forTestsWorld(server).raw(star), "Landed, they raise it");
        } finally {
            Errands.forTestsSet(server, ErrandBook.EMPTY);
            EmpireRealms.forTestsLand(server).remove(star);
            EmpireMinds.forTestsWorld(server).raw.remove(star);
        }
        helper.succeed();
    }

    /** A war fleet begins its raid when it gets there, and an envoy's words are heard when they arrive. */
    @GameTest(template = "floor", batch = "errands_war", timeoutTicks = 200)
    public static void aRaidBeginsWhenTheFleetArrives(GameTestHelper helper) {
        TestPlayers.mock(helper);
        MinecraftServer server = helper.getLevel().getServer();
        Side a = Empire.side(THEM), b = Empire.side(FOE);
        Relation was = Relations.get(server, a, b);
        int star = EmpireRealms.forTestsBorderStar(server, FOE);
        boolean raw = EmpireMinds.forTestsWorld(server).raw.remove(star); // a raid won in another test leaves it so, and nobody raids a raw star
        try {
            Errands.forTestsSet(server, ErrandBook.EMPTY);
            Relations.restore(server, a, b, new Relation(0, Stance.NEUTRAL, 0, 0, 0));
            helper.assertTrue(Errands.forTestsCarries(server, THEM, new EmpireMind.Choice(EmpireMind.Act.ALLY, star, FOE, 1)), "An envoy sets out");
            helper.assertTrue(EmpireTurns.bond(EmpireMinds.forTestsWorld(server), THEM, FOE).memories.get(dev.primordia.core.voyage.EmpireDeeds.BE_NICE) == null, "Nobody has heard them yet");
            arrive(server);
            helper.assertTrue(EmpireTurns.bond(EmpireMinds.forTestsWorld(server), THEM, FOE).memories.get(dev.primordia.core.voyage.EmpireDeeds.BE_NICE) != null, "Then both remember it");

            Relations.restore(server, a, b, new Relation(-60, Stance.WAR, 0, 0, 0));
            EmpireMind.Choice raid = new EmpireMind.Choice(EmpireMind.Act.RAID, star, FOE, 1);
            helper.assertTrue(Errands.forTestsCarries(server, THEM, raid) && EmpireMinds.forTestsWorld(server).raids.isEmpty(), "A fleet sets out, and there is no raid yet");
            Errands.forTestsSet(server, Errands.forTestsBook(server).lose(Errands.forTestsBook(server).out().stream().filter(e -> e.kind() == Errand.Kind.FLEET).findFirst().orElseThrow().id()));
            arrive(server);
            helper.assertTrue(EmpireMinds.forTestsWorld(server).raids.isEmpty(), "Beaten on the way, there never is");
            Errands.forTestsCarries(server, THEM, raid);
            arrive(server);
            helper.assertTrue(EmpireMinds.forTestsWorld(server).raids.stream().anyMatch(r -> r.star() == star && r.raider().equals(THEM)), "Arrived, it raids");
        } finally {
            Errands.forTestsSet(server, ErrandBook.EMPTY);
            EmpireMinds.forTestsWorld(server).raids.removeIf(r -> r.star() == star);
            if (raw) EmpireMinds.forTestsWorld(server).raw.add(star);
            EmpireMinds.forTestsWorld(server).minds.keySet().removeIf(k -> k.contains(THEM) && k.contains(FOE));
            Relations.restore(server, a, b, was);
        }
        helper.succeed();
    }

    /** A war fleet minds its own business until it is fired on. The empire it was sent against pays whoever beats it. */
    @GameTest(template = "floor", batch = "errands_fleet", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aFleetIsBeatenOnItsWay(GameTestHelper helper) {
        new Scene(helper, false).run(s -> {
            String foe = s.empire.equals(FOE) ? THEM : FOE;
            UUID town = s.r.town.id();
            s.out(Errand.Kind.FLEET, foe);
            Relations.restore(s.server, Side.town(town), Empire.side(foe), new Relation(0, Stance.NEUTRAL, 0, 0, 0));
            try {
                CorsairEntity lead = s.ship();
                List<CorsairEntity> all = new java.util.ArrayList<>(Errands.forTestsWings(1));
                helper.assertTrue(all.size() == 2 && all.stream().noneMatch(c -> c.hostileTo(s.r.p)) && !lead.hostileTo(s.r.p), "Three ships, and they leave a stranger be: " + all.size());
                helper.assertTrue(ShipHails.forTestsTalk(s.r.p, lead).actions().stream().map(x -> x.id()).toList().equals(List.of("bound", "escort", "news")), "They have nothing to sell and nothing to hand over");
                List<EmpireJob> asks = Errands.forTestsAsks(s.server, town, foe);
                helper.assertTrue(asks.stream().anyMatch(j -> j.kind() == EmpireJob.Kind.HINDER && j.target().equals(ErrandRules.target(s.to.address(), 1)) && !j.text().isEmpty()), "Whom it is sent against asks for help: " + asks);
                Jobs.forTestsPut(s.server, town, foe, asks);
                all.add(lead);
                for (CorsairEntity c : all) {
                    for (int i = 0; i < 40 && c.isAlive(); i++) {
                        c.invulnerableTime = 0;
                        c.hurt(s.r.p.damageSources().playerAttack(s.r.p), 500);
                    }
                    if (c == all.get(0)) helper.assertTrue(lead.hostileTo(s.r.p), "Fired on, the others fight");
                    s.second();
                }
                helper.assertTrue(!s.flying(), "All three beaten, it never gets there");
                helper.assertTrue(Jobs.forTestsOpen(s.server, town, foe).stream().anyMatch(j -> j.kind() == EmpireJob.Kind.HINDER && j.done() == 1), "And the job is done: " + Jobs.forTestsOpen(s.server, town, foe));
            } finally {
                Empires.forTestsForget(s.server, town, s.r.p.getUUID());
            }
        });
    }

    /** Settlers beaten into it turn back, unharmed. Their captain has a name, and remembers. */
    @GameTest(template = "floor", batch = "errands_captain", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aCaptainRemembers(GameTestHelper helper) {
        new Scene(helper, false).run(s -> {
            s.deep.getEntitiesOfClass(CorsairEntity.class, s.r.p.getBoundingBox().inflate(400)).forEach(net.minecraft.world.entity.Entity::discard); // another test's: with a friend near, nobody strikes
            s.out(Errand.Kind.SETTLERS, "");
            CorsairEntity c = s.ship();
            ShipHails.Talk first = ShipHails.forTestsTalk(s.r.p, c);
            helper.assertTrue(first.actions().stream().map(x -> x.id()).toList().equals(List.of("bound", "escort", "news", "turn_back")), "They can be asked to turn back: " + first.actions());
            c.setWard(false);
            dev.primordia.neoforge.voyage.Voids.forTestsEmptyShield(c);
            c.setHealth(c.getMaxHealth() * 0.3f);
            for (int i = 0; i < 80 && !c.struck(); i++) {
                c.tickCount++;
                dev.primordia.neoforge.voyage.Voids.forTestsSecond(c);
            }
            ShipHails.forTestsAct(s.r.p, c, "turn_back");
            helper.assertTrue(c.isAlive() && !s.flying() && Errands.forTestsBook(s.server).losses(s.empire, Errand.Kind.SETTLERS) == 1, "Beaten, they do, and the star stays free");
            ErrandBook after = Errands.forTestsBook(s.server);
            helper.assertTrue(Errands.forTestsReload(s.server).get().equals(after) && !after.words().isEmpty(), "It is saved: " + after.words());
            c.discard(); // it would jump away in a while
            // The same captain, on another trip from the same planet.
            int id = 1 + dev.primordia.core.voyage.errand.Captains.EACH * (int) Deep.bodies(s.server, s.from).stream().filter(dev.primordia.core.galaxy.SystemLayout.Body::planet).count();
            Errand again = Errand.of(Errand.Kind.ENVOY, s.empire, s.from.address(), s.to.address(), FOE, after.clock() - ErrandRules.LEG / 2, false);
            Errands.forTestsSet(s.server, new ErrandBook(after.clock(), id, List.of(), List.of(), List.of(), List.of(), after.words(), List.of(), List.of(), List.of()).start(again));
            s.stand(0, Stance.NEUTRAL);
            s.second();
            CorsairEntity next = Errands.forTestsShip(id);
            helper.assertTrue(next != null, "They meet again");
            ShipHails.Talk talk = ShipHails.forTestsTalk(s.r.p, next);
            helper.assertTrue(talk.notes().get(0).equals(first.notes().get(0)), "It is the same captain: " + talk.notes().get(0).getString());
            helper.assertTrue(talk.said().toString().contains("again.robbed"), "Who hasn't forgotten: " + talk.said());
        });
    }

    /** Where a patrol flies, Corsairs find nobody. */
    @GameTest(template = "floor", batch = "errands_patrol", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aPatrolFliesInPairs(GameTestHelper helper) {
        new Scene(helper, false).run(s -> {
            s.out(Errand.Kind.PATROL, "");
            s.ship();
            helper.assertTrue(Errands.forTestsWings(1).size() == 1, "Two of them");
            helper.assertTrue(ErrandRules.patrolled(Errands.forTestsBook(s.server), Galaxies.at(s.r.p).address()), "And the pilot's star is kept");
        });
    }

    /** What a route sells to an empire its town has a pact with goes aboard its freighter: the town is paid the same, when it lands. */
    @GameTest(template = "floor", batch = "errands_pact", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aPactsFreighterPaysWhenItLands(GameTestHelper helper) {
        new Scene(helper, false).run(s -> {
            java.util.UUID town = s.r.town.id();
            String colony = dev.primordia.core.galaxy.StarPlanets.id(s.from.address(), 0).dimension();
            var plain = dev.primordia.core.voyage.Outpost.found(town, colony, s.spice.planet, 0, 100, 0, 0).withSells(s.place());
            List<Integer> sales = new java.util.ArrayList<>();
            Consumer<dev.primordia.api.event.SpiceRouteEvent> hear = e -> { if (e.getTown().equals(town)) sales.add(e.getPaid()); };
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(hear);
            var money = dev.primordia.neoforge.money.Money.fund(s.server, town);
            java.util.function.IntSupplier earned = () -> dev.primordia.neoforge.money.Money.fund(s.server, town) - money;
            java.util.function.BooleanSupplier ships = () -> Errands.forTestsShips(s.server, plain, s.place(), s.spice, 3, 777);
            try {
                dev.primordia.neoforge.voyage.EmpireHails.forTestsPact(s.server, town, s.empire, true);
                Errands.forTestsOnline = false;
                Errands.forTestsSet(s.server, ErrandBook.EMPTY);
                helper.assertTrue(!ships.getAsBoolean(), "With nobody of the town on, it is paid at once");
                Errands.forTestsOnline = true;
                dev.primordia.neoforge.voyage.EmpireHails.forTestsPact(s.server, town, s.empire, false);
                helper.assertTrue(!ships.getAsBoolean(), "And so it is without a pact");
                dev.primordia.neoforge.voyage.EmpireHails.forTestsPact(s.server, town, s.empire, true);
                helper.assertTrue(ships.getAsBoolean() && s.flying() && earned.getAsInt() == 0 && !ships.getAsBoolean(), "With one it goes aboard, one load at a time");
                ErrandBook flying = Errands.forTestsBook(s.server);
                helper.assertTrue(Errands.forTestsReload(s.server).get().equals(flying), "A load is read back as it was saved");
                Empires.forTestsClearGlut(s.server, s.place());
                int usual = s.pays();

                s.second();
                helper.assertTrue(earned.getAsInt() == 0 && sales.isEmpty(), "Nothing while it flies");
                Errands.forTestsSet(s.server, flying.pass(ErrandRules.TRIP + ErrandRules.LOOK, java.util.Set.of()));
                s.second();
                helper.assertTrue(!s.flying() && earned.getAsInt() == 777 && sales.equals(List.of(777)), "Paid in full as it lands, once: " + earned.getAsInt() + ", " + sales);
                helper.assertTrue(s.pays() == usual, "The price fell when it was sold, not again");
                s.second();
                helper.assertTrue(earned.getAsInt() == 777, "And no more after");

                Errands.forTestsSet(s.server, flying);
                Errands.forTestsOnline = false;
                s.second();
                helper.assertTrue(earned.getAsInt() == 2 * 777 && Errands.forTestsBook(s.server).loads().isEmpty() && Errands.forTestsBook(s.server).errand(1).filter(e -> e.lots() > 0).isEmpty(), "With the last of the town gone it is paid there and then");

                Errands.forTestsOnline = true;
                Errands.forTestsSet(s.server, flying);
                Errands.forTestsSunk(s.server, 1);
                s.second();
                helper.assertTrue(earned.getAsInt() == 2 * 777 && Errands.forTestsBook(s.server).loads().isEmpty() && Errands.forTestsBook(s.server).shorts().isEmpty(), "One that pirates took pays nothing");
            } finally {
                Errands.forTestsOnline = null;
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(hear);
                dev.primordia.neoforge.voyage.EmpireHails.forTestsPact(s.server, town, s.empire, false);
                dev.primordia.neoforge.money.Money.forget(s.server, town, town);
            }
        });
    }

    /** A patrol asks a pilot for what was stolen from its empire: they give it back, pay for it, or are fired on. */
    @GameTest(template = "floor", batch = "errands_stolen", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aPatrolAsksForStolenSpice(GameTestHelper helper) {
        new Scene(helper, false).run(s -> {
            String town = s.r.town.id().toString();
            CorsairEntity freighter = s.ship();
            Errands.struck(freighter, s.r.town.id());
            Errands.forTestsLost(s.server, 1);
            freighter.discard();
            int took = Errands.forTestsBook(s.server).taken(town, s.empire).stream().mapToInt(ErrandBook.Taken::count).sum();
            helper.assertTrue(took == ErrandRules.LOTS * SpiceRules.LOT / 2, "Robbing a freighter is written down: " + took);
            ErrandBook wanted = Errands.forTestsBook(s.server);
            Runnable patrol = () -> {
                s.out(Errand.Kind.PATROL, "");
                Errands.forTestsSet(s.server, new ErrandBook(Errands.forTestsBook(s.server).clock(), 2, Errands.forTestsBook(s.server).out(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), wanted.taken()));
            };
            Function<CorsairEntity, List<String>> asks = c -> ShipHails.forTestsTalk(s.r.p, c).actions().stream().map(a -> a.id()).filter(a -> a.endsWith("_back")).toList();

            patrol.run();
            CorsairEntity c = s.ship();
            helper.assertTrue(asks.apply(c).isEmpty(), "With none of it in the hold there is nothing to ask");
            Cargo.put(s.r.ship, Empires.item(s.spice), took + 3);
            s.second();
            helper.assertTrue(asks.apply(c).equals(List.of("give_back", "pay_back")) && !Errands.fights(c, s.r.town.id()), "It asks before it fires: " + asks.apply(c));
            ShipHails.forTestsAct(s.r.p, c, "give_back");
            helper.assertTrue(Cargo.count(s.r.ship, Empires.item(s.spice)) == 3 && Errands.forTestsBook(s.server).taken().isEmpty() && asks.apply(c).isEmpty(), "Given back, what is the pilot's own stays, and it asks no more");

            patrol.run();
            c = s.ship();
            Cargo.put(s.r.ship, Empires.item(s.spice), took);
            dev.primordia.neoforge.money.Money.earn(s.r.p, 100000, "test");
            int had = dev.primordia.neoforge.money.Money.balance(s.r.p);
            ShipHails.forTestsAct(s.r.p, c, "pay_back");
            helper.assertTrue(had - dev.primordia.neoforge.money.Money.balance(s.r.p) == ErrandRules.fine(s.spice.base, took) && Cargo.count(s.r.ship, Empires.item(s.spice)) == took + 3
                    && Errands.forTestsBook(s.server).taken().isEmpty(), "Or paid for, and kept");

            patrol.run();
            s.ship();
            ErrandBook b = Errands.forTestsBook(s.server);
            helper.assertTrue(Errands.forTestsReload(s.server).get().equals(b), "What was taken is saved");
            for (int i = 0; i < ErrandRules.ANSWERS / 20 + 1; i++) s.second();
            c = Errands.forTestsShip(1);
            helper.assertTrue(c != null && Errands.fights(c, s.r.town.id()), "Whoever stays and says nothing is fired on");
            ShipHails.forTestsAct(s.r.p, c, "give_back");
            helper.assertTrue(!Errands.fights(c, s.r.town.id()), "And may still give it back");
        });
    }
}
