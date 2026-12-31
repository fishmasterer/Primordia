package dev.primordia.neoforge.test;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.errand.Errand;
import dev.primordia.core.voyage.errand.ErrandBook;
import dev.primordia.core.voyage.errand.ErrandRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.voyage.Cargo;
import dev.primordia.neoforge.voyage.EmpireFleets;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Errands;
import dev.primordia.neoforge.voyage.Galaxies;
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
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) deep.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, on);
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

        String place() { return Galaxies.STAR + to.address(); }

        int pays() { return Empires.pays(server, r.town.id(), place(), spice); }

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
            helper.assertTrue(t.actions().stream().map(a -> a.id()).toList().equals(List.of("buy", "bound", "news", "demand")), "It can be asked for its load, its way, news, and all it has: " + t.actions());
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
}
