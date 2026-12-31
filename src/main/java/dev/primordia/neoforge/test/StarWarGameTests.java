package dev.primordia.neoforge.test;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.PlanetFamily;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.people.Cities;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.CityRules;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.planetgen.PlanetRoller;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.StarMemory;
import dev.primordia.core.voyage.fight.StarWar;
import dev.primordia.core.voyage.talk.Calls;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.voyage.EmpireFleets;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.Standing;
import dev.primordia.neoforge.voyage.StarWars;
import dev.primordia.neoforge.voyage.Talks;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.voyage.people.EmpireCities;
import dev.primordia.neoforge.voyage.people.PlanetCities;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Taking a star by war: an empire's cities on the world it lives on, bombed, spared or destroyed; and what is left of a bought star's. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class StarWarGameTests {
    private StarWarGameTests() {}

    private static final int PATIENCE = 60000;

    /** The world an empire lives on at one of its stars, wooded and level, and a pilot of a town over it. */
    static final class War {
        final GameTestHelper helper;
        final MinecraftServer server;
        final ShipToolsGameTests.Rig r;
        final String empire;
        final int star;
        final PlanetId id;
        final PlanetLevel level;
        /** Who held what before: an empire that loses a star may give up all it has. */
        final java.util.Map<Integer, String> land;

        War(GameTestHelper helper, int skip) {
            this(helper, skip, ShipToolsGameTests.dart());
        }

        War(GameTestHelper helper, int skip, dev.primordia.core.voyage.ship.ShipLayout ship) {
            this.helper = helper;
            server = helper.getLevel().getServer();
            empire = EmpireRealms.realms(server).values().stream().filter(e -> e.id().startsWith(EmpireGen.ID) && !e.empire().temperament().fights()).skip(skip).findFirst().orElseThrow().id();
            star = EmpireRealms.forTestsBorderStar(server, empire);
            land = java.util.Map.copyOf(EmpireRealms.forTestsLand(server));
            id = StarPlanets.id(star, EmpireLand.raisedPlanet(Galaxies.galaxy(server).star(star).orElseThrow()));
            EmpireCities.forTestsClear();
            PlanetPeoples.forTestsForget(server, id.dimension());
            level = (PlanetLevel) RuntimePlanets.make(server, recipe());
            r = new ShipToolsGameTests.Rig(helper, ship);
            r.p.setGameMode(GameType.SURVIVAL);
        }

        private PlanetRecipe recipe() {
            for (int i = 0; i < PlanetRoller.looks(); i++) {
                var p = PlanetRoller.ofLook(i, 5);
                if (p.look().equals("Glow woods")) return p.recipe(id, "Hold", PlanetFamily.BARREN).withLife(PlanetRecipe.Life.NONE);
            }
            throw new IllegalStateException();
        }

        void stand(int meter, Stance stance) {
            Relations.restore(server, Side.town(r.town.id()), Empire.side(empire), new Relation(meter, stance, 0, 0, 0));
        }

        Cities cities() {
            return PlanetPeoples.of(server, id.dimension()).flatMap(PlanetPeople::cities).orElseThrow(() -> new IllegalStateException("No cities on " + id.dimension() + ", held by " + holder()
                    + ": " + StarWars.plan(server, id.dimension()) + ", built by " + StarWars.builder(server, id.dimension())));
        }

        City city(int i) {
            return cities().cities().get(i);
        }

        String holder() {
            return EmpireRealms.forTestsLand(server).get(star);
        }

        void force(int i, boolean on) {
            City c = city(i);
            for (int cx = (c.x() - 90) >> 4; cx <= (c.x() + 90) >> 4; cx++) for (int cz = (c.z() - 90) >> 4; cz <= (c.z() + 90) >> 4; cz++) {
                if (on) level.getChunk(cx, cz);
                level.setChunkForced(cx, cz, on);
            }
        }

        /** Over a city that is laid whole. */
        void over(int i) {
            force(i, true);
            PlanetCities.forTestsBuild(level, i);
            City c = city(i);
            r.flyTo(level, new BlockPos(c.x(), c.y() + 50, c.z()));
        }

        void bomb(int i, int times) {
            City c = city(i);
            for (int n = 0; n < times; n++) ShipTools.forTestsDetonate(r.p, r.ship, new Vec3(c.x() + 12, c.y() + 2, c.z() + 12));
        }

        void end(int cities) {
            for (int i = 0; i < cities; i++) force(i, false);
            EmpireCities.forTestsClear();
            r.cleanUp();
            land.forEach((a, holder) -> { if (holder.equals(empire)) EmpireRealms.forTestsLand(server).put(a, empire); });
            EmpireRealms.forTestsUnsettle(server, star, id.dimension());
            RuntimePlanets.drop(server, id);
            PlanetPeoples.forTestsForget(server, id.dimension());
        }
    }

    /** At peace a city can't be hurt; at war one is spared under its white flag and another destroyed, and the star is won. */
    @GameTest(template = "floor", batch = "star_war", timeoutTicks = PATIENCE)
    public static void aStarIsTakenByWar(GameTestHelper helper) {
        War w = new War(helper, 2);
        try {
            takeStar(helper, w);
        } finally {
            w.end(2);
        }
        helper.succeed();
    }

    private static void takeStar(GameTestHelper helper, War w) {
        w.stand(0, Stance.NEUTRAL);
        w.r.flyTo(w.level, new BlockPos(0, 200, 0));
        PlanetPeoples.forTestsTick(w.server);
        helper.assertTrue(w.cities().cities().size() == 2 && w.city(0).size() == CitySize.CITY && w.city(1).size() == CitySize.TOWN, "Two cities on a grown colony: " + w.cities().cities().size());
        w.over(0);
        helper.assertTrue(PlanetCities.forTestsGreet(w.level, 0, w.r.ship) == CityRules.Welcome.CROWD, "Its people come out to see a stranger's ship");
        w.bomb(0, 30);
        helper.assertTrue(!w.level.getBlockState(new BlockPos(w.city(0).x(), w.city(0).y() + 3, w.city(0).z())).is(Blocks.WHITE_BANNER) && w.holder().equals(w.empire), "No town is dragged into a war by its bombs");

        w.stand(-60, Stance.WAR);
        // Two others the town knows, one of them the loser's ally; one ship over the star was let go, and none sunk.
        var others = EmpireRealms.realms(w.server).values().stream().filter(e -> !e.id().equals(w.empire) && !e.empire().temperament().fights()).map(EmpireGen.Realm::id).limit(2).toList();
        String plain = others.get(0), ally = others.get(1);
        for (String o : others) {
            Relations.restore(w.server, Side.town(w.r.town.id()), Empire.side(o), new Relation(0, Stance.NEUTRAL, 0, 0, 0));
            Relations.restore(w.server, Empire.side(o), Empire.side(w.empire), new Relation(0, o.equals(ally) ? Stance.ALLIED : Stance.NEUTRAL, 0, 0, 0));
        }
        StarWars.forTestsShip(w.r.p, w.empire, StarMemory.SPARED);
        helper.assertTrue(PlanetCities.forTestsGreet(w.level, 0, w.r.ship) == CityRules.Welcome.GUNS, "At war its engines are ready: " + w.city(0).book());
        w.bomb(0, StarWar.bombs(CitySize.CITY, 1));
        helper.assertTrue(w.level.getBlockState(new BlockPos(w.city(0).x(), w.city(0).y() + 3, w.city(0).z())).is(Blocks.WHITE_BANNER), "The white flag goes up");
        helper.assertTrue(PlanetCities.forTestsGreet(w.level, 0, w.r.ship) != CityRules.Welcome.GUNS, "And nobody shoots from under it");
        EmpireCities.forTestsHold(w.level, 0);
        String team = Side.town(w.r.town.id()).key();
        helper.assertTrue(w.city(0).book().owner().equals(java.util.Optional.of(team)), "Spared, it is the town's");
        helper.assertTrue(w.holder().equals(w.empire), "The star isn't, while another city stands");
        helper.assertTrue(!Empires.chart(w.r.p).getCompound("Force").contains("" + w.star), "A star that isn't charted says nothing of its cities");
        dev.primordia.neoforge.voyage.Galaxies.forTestsReveal(w.r.p, w.star);
        var map = Empires.chart(w.r.p);
        helper.assertTrue(map.getCompound("Force").getInt("" + w.star) == 50 && map.getInt("Ships") >= 1, "The map's Force bar is half full: " + map.getCompound("Force") + ", ships " + map.getInt("Ships"));
        w.bomb(0, 40);
        helper.assertTrue(w.city(0).book().owner().equals(java.util.Optional.of(team)) && !w.city(0).book().ruin(), "Nobody's bombs hurt it now");

        w.over(1);
        w.bomb(1, StarWar.bombs(CitySize.TOWN, 1) + StarWar.razes(CitySize.TOWN));
        helper.assertTrue(w.city(1).book().ruin() && !w.city(1).built(), "Bombed on, the other is a ruin, still to fall");
        PlanetCities.forTestsBuild(w.level, 1);
        helper.assertTrue(!w.level.getBlockState(new BlockPos(w.city(1).x(), w.city(1).y() + 2, w.city(1).z())).is(Blocks.BELL), "Its bell is gone");
        helper.assertTrue(PlanetCities.cityAt(w.level, w.city(1).x(), w.city(1).z()).isEmpty() && PlanetCities.cityAt(w.level, w.city(0).x(), w.city(0).z()).isPresent(), "And its ground is free, the other's is not");
        helper.assertTrue(w.holder().equals(EmpireLand.TOWN + w.r.town.id()), "With no city left the star is won: " + w.holder());
        helper.assertTrue(StarWars.unrest(w.server, w.r.town.id(), w.star) == StarWar.UNREST_DAYS, "And pays half for three days");
        helper.assertTrue(StarWars.forTestsVowed(w.server, w.r.town.id(), w.star, w.empire) == (dev.primordia.core.voyage.EmpireRules.raidsColonies(Empires.get(w.empire).orElseThrow().trait())
                && EmpireRealms.forTestsLand(w.server).containsValue(w.empire)), "And its loser comes back for it, if it is one that raids and has a star left");
        helper.assertTrue(heard(w, plain) == -3 && heard(w, ally) == -6 && heard(w, w.empire) == 0, "The others remember it, the loser's ally twice over, and mercy halves both: " + heard(w, plain) + ", " + heard(w, ally));
        Relations.restore(w.server, Empire.side(ally), Empire.side(w.empire), new Relation(0, Stance.NEUTRAL, 0, 0, 0));
    }

    private static double heard(War w, String empire) {
        var m = Standing.forTestsMemories(w.server, w.r.town.id(), empire).get(EmpireDeeds.TOOK_THEIR_STAR);
        return m == null ? 0 : m.value();
    }

    /** What another town has with an empire stands: its pact, its open job there, its ally's home star; and that ally calls it. */
    @GameTest(template = "floor", batch = "star_kept", timeoutTicks = PATIENCE)
    public static void anotherTownsWorkKeepsAStar(GameTestHelper helper) {
        War w = new War(helper, 5);
        TownSavedData towns = TownSavedData.get(w.server);
        Town.Hall h = w.r.town.hall();
        ServerPlayer q = TestPlayers.mock(helper);
        Town other = new Town(UUID.randomUUID(), q.getUUID(), "Rivalton", new Town.Hall(h.dim(), h.x() + 400, h.y(), h.z()), TownStyle.MARTIAL, 1, 0);
        towns.put(other);
        try {
            keepStar(helper, w, q, other);
        } finally {
            Relations.forget(w.server, Side.town(other.id()));
            towns.remove(other.id());
            Voyage.forTestsForget(w.server, other.id(), List.of(q.getUUID()));
            w.end(1);
        }
        helper.succeed();
    }

    private static void keepStar(GameTestHelper helper, War w, ServerPlayer q, Town other) {
        w.stand(-60, Stance.WAR);
        w.r.flyTo(w.level, new BlockPos(0, 200, 0));
        PlanetPeoples.forTestsTick(w.server);
        w.over(0);
        BlockPos flag = new BlockPos(w.city(0).x(), w.city(0).y() + 3, w.city(0).z());
        String planet = w.id.dimension();
        int enough = StarWar.bombs(CitySize.CITY, 1);

        Empires.forTestsPactBar(w.server, other.id(), w.empire, 1);
        w.bomb(0, enough);
        helper.assertTrue(StarWars.barred(w.server, planet, w.r.town.id(), w.empire).equals(Optional.of("voyage.star_war.pact")) && w.level.isEmptyBlock(flag), "Another town's pact keeps their stars");
        Empires.forTestsPactBar(w.server, other.id(), w.empire, 0);

        EmpireJob job = new EmpireJob(EmpireJob.Kind.CURE, EmpireLand.STAR + w.star, 1, 10, 5);
        Jobs.forTestsPut(w.server, other.id(), w.empire, job);
        w.bomb(0, enough);
        helper.assertTrue(StarWars.barred(w.server, planet, w.r.town.id(), w.empire).equals(Optional.of("voyage.star_war.job")) && w.level.isEmptyBlock(flag), "So does its open job there");
        Jobs.forTestsPut(w.server, other.id(), w.empire, List.of());

        Relations.restore(w.server, Side.town(other.id()), Empire.side(w.empire), new Relation(80, Stance.ALLIED, 0, 0, 0));
        Star home = Galaxies.galaxy(w.server).star(EmpireRealms.realms(w.server).get(w.empire).home()).orElseThrow();
        String homeWorld = StarPlanets.id(home.address(), EmpireLand.raisedPlanet(home)).dimension();
        helper.assertTrue(StarWars.barred(w.server, homeWorld, w.r.town.id(), w.empire).equals(Optional.of("voyage.star_war.ally_home")), "An ally's home star is not taken from under it");
        helper.assertTrue(StarWars.barred(w.server, homeWorld, other.id(), w.empire).isEmpty(), "A town's own alliance is its own business");
        BlockState placed = Blocks.GOLD_BLOCK.defaultBlockState();
        w.level.setBlockAndUpdate(flag, placed);
        w.bomb(0, enough);
        helper.assertTrue(Talks.forTestsCalls(q).stream().anyMatch(c -> c.kind() == Calls.Kind.SIEGE && c.empire().equals(w.empire)), "Its other stars are, and it is called: " + Talks.forTestsCalls(q));
        helper.assertTrue(w.level.getBlockState(flag).equals(placed), "The flag takes no block's place");

        // A job another empire gave there goes when the star does, and nobody thinks worse of the town.
        String giver = EmpireRealms.realms(w.server).keySet().stream().filter(x -> !x.equals(w.empire)).findFirst().orElseThrow();
        Jobs.forTestsPut(w.server, other.id(), giver, job);
        Relations.restore(w.server, Side.town(other.id()), Empire.side(giver), new Relation(10, Stance.NEUTRAL, 0, 0, 0));
        EmpireRealms.forTestsBuy(w.server, w.star, w.r.town.id());
        helper.assertTrue(Jobs.forTestsOpen(w.server, other.id(), giver).stream().noneMatch(j -> j.target().equals(job.target())), "The job is withdrawn");
        helper.assertTrue(Relations.ledger(w.server).meter(Side.town(other.id()), Empire.side(giver)) == 10, "With no hard feelings");
    }

    /** A bought star keeps half its cities, seen before or not. */
    @GameTest(template = "floor", batch = "star_bought", timeoutTicks = PATIENCE)
    public static void aBoughtStarKeepsSomeOfItsCities(GameTestHelper helper) {
        War w = new War(helper, 3);
        try {
            buyStar(helper, w);
        } finally {
            w.end(0);
        }
        helper.succeed();
    }

    private static void buyStar(GameTestHelper helper, War w) {
        w.r.flyTo(w.level, new BlockPos(0, 200, 0));
        PlanetPeoples.forTestsTick(w.server);
        int all = w.cities().cities().size();
        EmpireRealms.forTestsBuy(w.server, w.star, w.r.town.id());
        String team = Side.town(w.r.town.id()).key();
        helper.assertTrue(w.cities().cities().stream().filter(c -> c.book().owner().equals(java.util.Optional.of(team))).count() == StarWar.kept(all)
                && w.cities().cities().stream().filter(c -> c.book().ruin()).count() == all - StarWar.kept(all), "Half stay, the rest leave with their empire");
        PlanetPeoples.forTestsForget(w.server, w.id.dimension());
        EmpireRealms.forTestsUnsettle(w.server, -1, w.id.dimension());
        PlanetPeoples.forTestsTick(w.server);
        helper.assertTrue(w.cities().cities().size() == StarWar.kept(all) && w.cities().cities().stream().allMatch(c -> c.book().owner().isPresent()), "One nobody had landed at has them all the same");
    }

    /** A raid of one empire on another, a paid ally's or not, is there to be seen, and fails if its ships are shot down. */
    @GameTest(template = "floor", batch = "star_raid", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aRaidOnAnEmpireIsSeenAndCanBeStopped(GameTestHelper helper) {
        War w = new War(helper, 4);
        BlockPos over = new BlockPos(488, 140, 488);
        w.level.setChunkForced(over.getX() >> 4, over.getZ() >> 4, true);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(w.level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(over)) && w.level.isPositionEntityTicking(over), "Waiting for the planet to load")).thenExecute(() -> {
            try {
                w.stand(0, Stance.NEUTRAL);
                w.r.flyTo(w.level, over);
                PlanetPeoples.forTestsTick(w.server);
                String raider = EmpireRealms.realms(w.server).keySet().stream().filter(x -> !x.equals(w.empire)).findFirst().orElseThrow();
                helper.assertTrue(dev.primordia.neoforge.voyage.EmpireMinds.raid(w.server, raider, w.star), "A raid is made");
                int raids = EmpireRealms.forTestsRaids(w.server);
                dev.primordia.neoforge.voyage.EmpireDeals.forTestsFails(w.server, w.r.town.id(), raider, w.star, true);
                EmpireFleets.forTestsSecond(w.r.p);
                var ships = EmpireFleets.forTestsRaiders(w.r.p);
                helper.assertTrue(ships.size() == dev.primordia.core.voyage.fight.FleetRules.RAIDERS && ships.stream().noneMatch(c -> c.hostileTo(w.r.p)), "Its ships are over the world, and leave a bystander alone: " + ships.size());
                ships.get(0).invulnerableTime = 0;
                ships.get(0).hurt(w.r.p.damageSources().playerAttack(w.r.p), 1);
                helper.assertTrue(ships.stream().allMatch(c -> c.hostileTo(w.r.p)) && EmpireFleets.forTestsGuards(w.r.p).stream().noneMatch(c -> c.hostileTo(w.r.p)), "Fired on they fight back, and the planet's own don't mind");
                ships.forEach(net.minecraft.world.entity.LivingEntity::kill);
                EmpireFleets.forTestsSecond(w.r.p);
                helper.assertTrue(EmpireRealms.forTestsRaids(w.server) == raids - 1, "With all of them down the raid has failed");
                helper.assertTrue(dev.primordia.neoforge.voyage.EmpireDeals.forTestsFails(w.server, w.r.town.id(), raider, w.star, false) == 1, "And the ally that was paid for it asks more next time");
            } finally {
                EmpireFleets.forTestsClear();
                w.end(0);
            }
        }).thenSucceed();
    }
}
