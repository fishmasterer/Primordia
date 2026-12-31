package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.BuildingLevels;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownDraft;
import dev.primordia.core.civ.crew.CrewGoals;
import dev.primordia.core.civ.crew.HouseNames;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.CityTroubles;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.Atlas;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.Storm;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.stage.StageSkip;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.voyage.SpaceTests;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.HugeMushroomBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.Tags;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The Civilization stage's half of the Test menu ({@code debug.TestTools}), as {@link SpaceTests} is the Space stage's:
 * a town of any size, a rival city standing at once, and what each system needs to be tried. Ops only. Everything goes
 * through the game's own rules (buildings are ordered and finished, people housed), so a setup can't be in a
 * state play can't reach. Every method answers in plain English; one starting with {@link SpaceTests#NO} is a refusal.
 */
public final class CivTests {
    private CivTests() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private static final String NO = SpaceTests.NO, NO_TOWN = NO + "you lead no town. Set up a town first";
    /** Blocks out from the banner to a gate, so the camp's plots have room. */
    private static final int CAMP = 30;
    /** The relation from which a city counts as the town's friend here. */
    private static final int FRIEND = 30;
    /** How far over the Hall's ground a plot is cleared, and how far under it filled. */
    private static final int LEVEL_UP = 24, LEVEL_DOWN = 16;
    private static final int MATERIALS = 1_000_000, MONEY = 50_000, FOOD = 2000;

    /** A setup that can't go on, with the answer for the player. */
    private static final class Refused extends RuntimeException {
        Refused(String why) { super(NO + why, null, false, false); }
    }

    /** The setups by the id of their guide in {@code core.debug.TestGuides}. Empty for an id that has none here. */
    public static Optional<String> setUp(ServerPlayer p, String id) {
        // Every setup begins with empty roads and no war between rivals: a lord left at war by the setup before raids a city this one needs.
        dev.primordia.neoforge.civ.war.Roamers.forTestsClear(p.server);
        dev.primordia.neoforge.civ.war.Hideouts.forTestsClear(p.server);
        dev.primordia.neoforge.civ.war.RealmWars.forTestsPeaceAll(p.server);
        try {
            return Optional.ofNullable(switch (id) {
                case "claws" -> claws(p);
                case "colosseum" -> colosseum(p);
                case "diamond" -> diamond(p);
                case "body_blow" -> bodyBlow(p);
                case "tails" -> tails(p);
                case "jaws" -> jaws(p);
                case "shooters" -> shooters(p);
                case "founding" -> founding(p);
                case "planner", "drafts", "wards", "offices" -> hall(p, town(p, CitySize.TOWN));
                case "town_ground" -> roughTown(p);
                case "grand_town", "own_wards" -> grandTown(p);
                case "great_city" -> greatCity(p);
                case "capital" -> capital(p);
                case "townsfolk" -> townsfolk(p);
                case "crews" -> crews(p);
                case "town_sheet" -> townSheet(p);
                case "city_sheet" -> citySheet(p);
                case "crowds" -> crowds(p);
                case "hall_lords" -> {
                    String at = crowds(p);
                    Town t = anyTown(p);
                    relation(p.server, t, city(p.server, t, true, CitySize.CITY), 50); // its guards let friends in
                    yield at;
                }
                case "tavern" -> {
                    String at = crowds(p);
                    Money.earnFund(p.server, town(p, CitySize.TOWN).id(), MONEY, MoneyRules.DEBUG);
                    yield at;
                }
                case "hall_guards" -> hallGuards(p);
                case "city_jail" -> {
                    String at = crowds(p);
                    Town t = town(p, CitySize.TOWN);
                    Money.earnFund(p.server, t.id(), MONEY, MoneyRules.DEBUG);
                    dev.primordia.neoforge.civ.war.CityCaptives.forTestsHold(p.server, city(p.server, t, true, CitySize.CITY), t, 6);
                    yield at;
                }
                case "gang" -> {
                    for (var i : java.util.List.of(net.minecraft.world.item.Items.LEATHER, net.minecraft.world.item.Items.GUNPOWDER, net.minecraft.world.item.Items.COOKED_BEEF, net.minecraft.world.item.Items.IRON_INGOT, net.minecraft.world.item.Items.EMERALD))
                        p.getInventory().placeItemBackInInventory(new net.minecraft.world.item.ItemStack(i, 16));
                    yield crowds(p);
                }
                case "town_name" -> {
                    String at = crowds(p);
                    dev.primordia.neoforge.civ.rival.TownNames.forTestsPut(p.server, town(p, CitySize.TOWN).id(), dev.primordia.core.civ.rival.TownName.NONE);
                    yield at;
                }
                case "city_folk" -> {
                    p.getInventory().placeItemBackInInventory(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CANDLE, 4));
                    yield crowds(p) + ", and you have 4 candles";
                }
                case "city_prices", "weapon_orders" -> cityPrices(p);
                case "bargain" -> bargain(p);
                case "buy_city" -> buyCity(p);
                case "trade_agreement" -> tradeAgreement(p);
                case "own_caravan" -> {
                    String at = cityPrices(p);
                    String made = dev.primordia.neoforge.civ.hero.HeroTools.make(p);
                    yield made.startsWith(NO) ? made : at + ", and a hero is beside you";
                }
                case "workshops" -> {
                    String at = cityPrices(p);
                    dev.primordia.neoforge.civ.rival.Workshops.forTestsNone(p);
                    yield at;
                }
                case "civilizations" -> civilization(p);
                case "war_map" -> warMap(p);
                case "lords" -> lords(p);
                case "wars", "alliances", "lord_sieges", "lord_armies", "tribe_raids" -> wars(p);
                case "leaders", "city_security", "city_troubles", "road_thanks", "deserters", "unrest" -> lords(p);
                case "town_wars" -> townWars(p);
                case "conquest" -> conquest(p);
                case "caravans" -> caravans(p);
                case "city_tribes" -> cityTribes(p);
                case "tribe_carts" -> tribeCarts(p);
                case "siege" -> siege(p);
                case "siege_orders" -> siegeOrders(p);
                case "castle" -> castle(p);
                case "low_cities" -> lowCity(p);
                case "dawn_raid" -> dawnRaid(p);
                case "city_taken" -> cityTaken(p);
                case "heroes" -> heroes(p);
                case "hero_hearts" -> {
                    String at = heroes(p);
                    if (at.startsWith(dev.primordia.neoforge.voyage.SpaceTests.NO)) yield at;
                    Money.earnFund(p.server, town(p, CitySize.TOWN).id(), MONEY, MoneyRules.DEBUG);
                    dev.primordia.neoforge.civ.hero.HeroTools.kind(p);
                    yield at + ". That hero is Kind and hired";
                }
                case "skills" -> heroes(p);
                case "captains" -> {
                    String had = heroes(p);
                    yield had.startsWith(dev.primordia.neoforge.voyage.SpaceTests.NO) ? had : party(p) + ", and a hero is beside you";
                }
                case "party", "soldiers_eat", "march_events" -> party(p);
                case "party_goods" -> {
                    String at = party(p);
                    for (var x : List.of(net.minecraft.world.item.Items.COBBLESTONE, net.minecraft.world.item.Items.IRON_INGOT, net.minecraft.world.item.Items.BREAD, net.minecraft.world.item.Items.COOKED_BEEF, net.minecraft.world.item.Items.COOKIE)) p.getInventory().add(new net.minecraft.world.item.ItemStack(x, 64));
                    yield at + ". You have stone, iron, bread, cooked beef and cookies to hand over";
                }
                case "arm_troops" -> {
                    String at = party(p);
                    for (int tier : new int[] {1, 1, 2, 2, 3}) dev.primordia.neoforge.weapon.Weapons.win(p.server, p.getUUID(), tier, "Redcrag");
                    yield at + ". You have 5 won weapons";
                }
                case "recruits" -> recruits(p);
                case "captives" -> captives(p);
                case "loot" -> loot(p);
                case "hideouts" -> hideouts(p);
                case "raid" -> raid(p);
                case "battle" -> battle(p);
                case "vehicles" -> vehicles(p);
                case "vehicle_wrecks" -> vehicleWrecks(p);
                case "own_vehicles" -> ownVehicles(p);
                case "hauling" -> hauling(p);
                case "farm_vehicles" -> farmVehicles(p);
                case "road_vehicles" -> roadVehicles(p);
                case "stalk" -> dev.primordia.neoforge.debug.TestTools.stalk(p);
                case "box" -> dev.primordia.neoforge.debug.TestTools.box(p);
                case "elements", "keeping_up" -> dev.primordia.neoforge.debug.TestTools.elements(p);
                default -> null;
            });
        } catch (Refused r) {
            return Optional.of(r.getMessage());
        }
    }

    /** Sees that the player leads a tribe or a town, for a tool that needs one. Empty if they do now, else why not. */
    public static Optional<String> need(ServerPlayer p, String stage) {
        try {
            if (stage.equals(Stage.CIVILIZATION)) anyTown(p);
            else if (!Stages.leadsTribe(p)) foundOn(p, Stage.TRIBE, "tribe");
            return Optional.empty();
        } catch (Refused r) {
            return Optional.of(r.getMessage());
        }
    }

    // ---- a town ------------------------------------------------------------------------------------------------------

    /** The player's town, or a new one on level land, and them in its world. */
    private static Town anyTown(ServerPlayer p) {
        Optional<Town> led = Towns.ledBy(p);
        if (led.isEmpty()) {
            foundOn(p, Stage.CIVILIZATION, "town");
            led = Towns.ledBy(p);
        }
        Town t = led.orElseThrow();
        ServerLevel level = Towns.levelOf(p.server, t);
        if (level == null) throw new Refused("your town's world isn't open");
        BlockPos hall = Towns.hallOf(t);
        load(level, hall, CityPlan.edge(CitySize.GREAT_CITY.rings) + 16);
        if (p.level() != level || !p.blockPosition().closerThan(hall, 48)) toHall(p, t);
        return t;
    }

    private static void load(ServerLevel level, BlockPos at, int reach) {
        for (int x = at.getX() - reach >> 4; x <= at.getX() + reach >> 4; x++) for (int z = at.getZ() - reach >> 4; z <= at.getZ() + reach >> 4; z++) level.getChunk(x, z);
    }

    /** Back to their tribe's Totem, if they lead a tribe and are far from it. */
    private static void toTotem(ServerPlayer p) {
        Tribes.ledBy(p).ifPresent(t -> {
            ServerLevel home = Tribes.levelOf(p.server, t);
            BlockPos totem = Tribes.totemPos(t);
            if (home != null && (p.level() != home || !p.blockPosition().closerThan(totem, 24))) to(p, home, totem.offset(0, 0, 3));
        });
    }

    /** Skips the player on to a stage. Without a tribe that founds one, so it tries the best spots round about in turn. */
    private static void foundOn(ServerPlayer p, String stage, String what) {
        toTotem(p); // a tribe's town goes on its own land, wherever the player has wandered off to
        ServerLevel level = p.serverLevel();
        List<BlockPos> spots = Stages.leadsTribe(p) ? List.of(p.blockPosition()) : openLand(level, p.blockPosition());
        for (BlockPos at : spots) {
            if (!at.equals(p.blockPosition())) to(p, level, at);
            load(level, p.blockPosition(), 48);
            if (StageSkip.run(p, stage) == 1) return;
            if (Stages.leadsTribe(p)) break; // the tribe is there now, so its town has to be too
        }
        throw new Refused("no " + what + " could be founded here (see the message above your hotbar). Try open land, or Start as a new player");
    }

    /** Takes a player who stands in a wood, in water or on a steep slope to open land near, where what a test brings in has room. */
    public static void toOpen(ServerPlayer p) {
        if (!crowded(p)) return;
        ServerLevel level = p.serverLevel();
        BlockPos from = p.blockPosition();
        for (BlockPos at : openLand(level, from)) {
            load(level, new BlockPos(at.getX(), 0, at.getZ()), 32);
            to(p, level, at);
            if (!crowded(p)) return;
        }
    }

    private static boolean crowded(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        int bad = 0;
        for (int dx = -12; dx <= 12; dx += 4) for (int dz = -12; dz <= 12; dz += 4) {
            BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.blockPosition().offset(dx, 0, dz));
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, ground.getX(), ground.getZ()) > ground.getY() || !level.getFluidState(ground.below()).isEmpty()
                    || level.getBlockState(ground.below()).is(BlockTags.LOGS) || Math.abs(ground.getY() - p.getBlockY()) > 5) bad++;
        }
        return bad > 8; // of 49
    }

    /**
     * The most level, open and dry spots for a town within some 900 blocks, best first. Read from the world's noise, so
     * no ground is made on the way: a rough look at many, then a close one at the best of them.
     */
    private static List<BlockPos> openLand(ServerLevel level, BlockPos from) {
        var source = level.getChunkSource();
        var land = RivalCities.land(source.getGenerator(), source.randomState(), level);
        record Spot(int x, int z, int bad) {}
        List<Spot> rough = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            double a = i * 2.39996, d = 80 * Math.sqrt(i);
            int x = from.getX() + (int) (Math.cos(a) * d), z = from.getZ() + (int) (Math.sin(a) * d);
            rough.add(new Spot(x, z, bad(level, land, x, z, 48)));
        }
        rough.sort(Comparator.comparingInt(Spot::bad)); // stable, so the nearest of equals comes first
        List<Spot> close = new ArrayList<>();
        for (Spot s : rough.subList(0, 8)) close.add(new Spot(s.x, s.z, bad(level, land, s.x, s.z, 16)));
        close.sort(Comparator.comparingInt(Spot::bad));
        return close.stream().limit(5).map(s -> new BlockPos(s.x, 0, s.z)).toList();
    }

    /** How much of the ground a town would grow over is in the way: too high, too low, under water or wooded, looked at every {@code step} blocks. */
    private static int bad(ServerLevel level, dev.primordia.core.civ.rival.CoastRules.Land land, int x, int z, int step) {
        int middle = land.ground(x, z), bad = 0;
        for (int dx = -48; dx <= 48; dx += step) for (int dz = -48; dz <= 48; dz += step) {
            int y = land.ground(x + dx, z + dz);
            var biome = level.getUncachedNoiseBiome(x + dx >> 2, y >> 2, z + dz >> 2);
            if (y < land.seaLevel()) bad += 3;
            else if (Math.abs(y - middle) > 3) bad += 2;
            else if (biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_JUNGLE) || biome.is(BiomeTags.IS_TAIGA) || biome.is(BiomeTags.IS_RIVER) || biome.is(Tags.Biomes.IS_SWAMP)) bad++;
        }
        return bad;
    }

    private static void to(ServerPlayer p, ServerLevel level, BlockPos at) {
        level.getChunk(at.getX() >> 4, at.getZ() >> 4);
        BlockPos g = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
        p.stopRiding();
        p.teleportTo(level, g.getX() + 0.5, g.getY(), g.getZ() + 0.5, p.getYRot(), 0);
    }

    private static void toHall(ServerPlayer p, Town t) {
        to(p, Towns.levelOf(p.server, t), Towns.hallOf(t).offset(0, 0, 3));
        p.setYRot(180);
    }

    private static String hall(ServerPlayer p, Town t) {
        toHall(p, t);
        return ready(p, t) + ". You stand at its Hall";
    }

    private static String ready(ServerPlayer p, Town t) {
        CitySize.State s = Towns.sizeState(p.server, t);
        return t.name() + " is a " + Towns.size(p.server, t).displayName + ": level " + s.level() + ", " + s.citizens() + " citizens, "
                + TownSavedData.get(p.server).buildings(t.id()).size() + " buildings";
    }

    /** Fills the town's stores and its fund. */
    private static void stock(MinecraftServer server, Town t) {
        TownSavedData data = TownSavedData.get(server);
        data.putLedger(t.id(), data.ledger(t.id()).receive(Resource.MATERIALS, MATERIALS));
        int fund = Money.fund(server, t.id());
        if (fund < MONEY) Money.earnFund(server, t.id(), MONEY - fund, MoneyRules.DEBUG);
        Tribes.storeFood(server, t.id(), FOOD);
    }

    /** The player's town brought to at least this size: its level, buildings, citizens and finished wall. Stops short where the land won't take the buildings. */
    private static Town town(ServerPlayer p, CitySize want, TownBuilding... also) {
        MinecraftServer server = p.server;
        Town t = anyTown(p);
        TownSavedData data = TownSavedData.get(server);
        if (t.level() < want.level) data.put(t = t.withLevel(want.level));
        stock(server, t);
        List<TownBuilding> list = new ArrayList<>(List.of(TownBuilding.HOUSE, TownBuilding.MARKET, TownBuilding.WORKSHOP, TownBuilding.PLAYHOUSE));
        for (int i = 0; i < want.landmarks; i++) list.add(TownBuilding.TEMPLE);
        list.addAll(List.of(also));
        for (TownBuilding kind : EnumSet.copyOf(list)) {
            long have = data.buildings(t.id()).stream().filter(b -> b.kind() == kind).count();
            for (long i = have; i < list.stream().filter(k -> k == kind).count(); i++) raise(server, t, kind);
        }
        fill(server, t, want.citizens);
        while (Towns.sizeState(server, t).citizens() < want.citizens && raise(server, t, TownBuilding.HOUSE).isPresent()) fill(server, t, want.citizens);
        List<String> short_ = want.ownOnly() ? List.of() : want.blockers(Towns.sizeState(server, t));
        if (!short_.isEmpty()) throw new Refused("the land round " + t.name() + " has no room for a " + want.displayName + ". Still short: " + String.join(", ", short_) + ". Try Start as a new player, which looks for flatter land");
        stock(server, t);
        t = data.get(t.id()).orElseThrow();
        TownGroundLayer.finish(server, t); // the wall stands on it
        TownWallLayer.finish(server, t);
        TownDressLayer.finish(server, t);
        TownLeaves.finish(server, t);
        return t;
    }

    /** A town as one from before citizens levelled the ground, by day: bumps and holes round its square, and the Hall yet to ask. */
    private static String roughTown(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.VILLAGE);
        TownGroundLayer.forTestsStart(server, t, false);
        ServerLevel level = Towns.levelOf(server, t);
        BlockPos hall = Towns.hallOf(t);
        int made = 0;
        for (int i = 0; i < ROUGH.length; i++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            int x = hall.getX() + ROUGH[i][0] + dx, z = hall.getZ() + ROUGH[i][1] + dz, high = 3 - Math.max(Math.abs(dx), Math.abs(dz));
            BlockPos top = new BlockPos(x, TownGroundLayer.forTestsLand(level, x, z), z);
            if (!level.getBlockState(top).is(net.minecraft.tags.BlockTags.DIRT) || !level.getBlockState(top.above()).canBeReplaced()) continue;
            made++;
            var grass = net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
            for (int n = 0; n < high; n++)
                level.setBlockAndUpdate(i % 2 == 0 ? top.above(n + 1) : top.below(n), i % 2 == 0 ? grass : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
        LOG.debug("{} columns made rough round {}", made, t.name());
        return hall(p, t);
    }

    /** Where {@link #roughTown} puts a bump and a hole by turns, from the Hall. */
    private static final int[][] ROUGH = {{7, 6}, {-7, 6}, {14, 3}, {-14, 4}, {13, 14}, {-13, 14}, {5, 15}, {-5, 16}};

    /** Orders a building as the town's drafts do, on the first plot that takes it, and finishes it. A quarter without a building comes first, so each gets a district of its own. */
    private static Optional<TownBuilding.Placed> raise(MinecraftServer server, Town t, TownBuilding kind) {
        ServerLevel level = Towns.levelOf(server, t);
        TownSavedData data = TownSavedData.get(server);
        List<TownBuilding.Placed> built = data.buildings(t.id());
        Set<CityPlan.Plot> taken = new HashSet<>();
        Set<Object> named = new HashSet<>();
        for (TownBuilding.Placed b : built) {
            taken.addAll(b.plots());
            named.add(b.plot().quarter());
        }
        boolean names = kind.district != null && built.stream().noneMatch(b -> b.kind().district == kind.district);
        List<CityPlan.Plot> plots = new ArrayList<>(CityPlan.plots(Towns.size(server, t).rings));
        plots.sort(Comparator.comparing((CityPlan.Plot q) -> names && named.contains(q.quarter())).thenComparingInt(CityPlan.Plot::ring));
        for (CityPlan.Plot q : plots) {
            if (taken.contains(q)) continue;
            stock(server, t);
            TownDraft.Entry e = new TownDraft.Entry(kind, q, false);
            Optional<Component> no = TownBuildings.raise(server, level, t, e, true);
            if (no.isPresent() && level(level, t, q)) no = TownBuildings.raise(server, level, t, e, true);
            if (no.isPresent()) {
                LOG.debug("Test setup: no {} on plot {}: {}", kind.displayName, q.key(), no.get().getString());
                continue;
            }
            TownBuilding.Placed b = data.buildings(t.id()).stream().filter(x -> x.plot().equals(q)).findFirst().orElseThrow();
            WorkData.get(server).board().get(b.order()).ifPresent(o -> Building.finishNow(level, o));
            WorkData.get(server).setDirty();
            TownBuildings.checkFinished(server);
            return data.buildings(t.id()).stream().filter(x -> x.plot().equals(q) && x.done()).findFirst();
        }
        return Optional.empty();
    }

    /**
     * Levels a free plot to the Hall's ground, as a tester would with a shovel before building there. Only what the world
     * itself made is dug away: a plot with anything built on it is left alone. Whether it is level now.
     */
    private static boolean level(ServerLevel level, Town t, CityPlan.Plot q) {
        BlockPos hall = Towns.hallOf(t);
        BlockPos from = hall.offset(q.minX(), 0, q.minZ()), to = from.offset(CityPlan.PLOT - 1, LEVEL_UP, CityPlan.PLOT - 1);
        for (BlockPos b : BlockPos.betweenClosed(from, to)) if (!natural(level.getBlockState(b))) {
            LOG.debug("Test setup: {} at {} is left alone", level.getBlockState(b), b.toShortString());
            return false;
        }
        for (BlockPos b : BlockPos.betweenClosed(from, to)) if (!level.getBlockState(b).isAir()) level.setBlock(b, Blocks.AIR.defaultBlockState(), 2);
        for (int x = 0; x < CityPlan.PLOT; x++) for (int z = 0; z < CityPlan.PLOT; z++)
            for (int y = 1; y <= LEVEL_DOWN; y++) {
                BlockPos b = from.offset(x, -y, z);
                if (y > 1 && level.getBlockState(b).isFaceSturdy(level, b, net.minecraft.core.Direction.UP)) break;
                level.setBlock(b, (y == 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2);
            }
        return true;
    }

    /** The middle of a free plot of the town, levelled, for something that isn't one of its buildings. */
    public static Optional<BlockPos> openPlot(MinecraftServer server, Town t) {
        ServerLevel level = Towns.levelOf(server, t);
        if (level == null) return Optional.empty();
        BlockPos hall = Towns.hallOf(t);
        load(level, hall, CityPlan.edge(Towns.size(server, t).rings) + 16);
        Set<CityPlan.Plot> taken = new HashSet<>();
        TownSavedData.get(server).buildings(t.id()).forEach(b -> taken.addAll(b.plots()));
        Optional<CityPlan.Plot> open = CityPlan.plots(Towns.size(server, t).rings).stream().filter(q -> !taken.contains(q) && level(level, t, q)).findFirst();
        TownLeaves.finish(server, t); // a trunk dug away with the plot leaves the crown that hung past it
        return open
                .map(q -> hall.offset(q.minX() + CityPlan.PLOT / 2, 0, q.minZ() + CityPlan.PLOT / 2));
    }

    private static boolean natural(BlockState s) {
        return s.isAir() || s.canBeReplaced() || !s.getFluidState().isEmpty() || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND)
                || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.TERRACOTTA) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SNOW) || s.is(BlockTags.OVERWORLD_CARVER_REPLACEABLES)
                || s.getBlock() instanceof BushBlock || s.getBlock() instanceof HugeMushroomBlock || s.is(Blocks.MANGROVE_ROOTS) || s.is(Blocks.MUDDY_MANGROVE_ROOTS)
                || s.is(Blocks.BEE_NEST) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.BAMBOO) || s.is(Blocks.CACTUS) || s.is(Blocks.PUMPKIN) || s.is(Blocks.MELON) || s.is(Blocks.COCOA)
                || dev.primordia.neoforge.tribe.TribeHuts.clearable(s);
    }

    /** Brings citizens in until there are {@code want}: into the Houses first, then to the camp. */
    private static void fill(MinecraftServer server, Town t, int want) {
        while (population(server, t) < want) {
            Optional<Homes.House> h = Homes.of(server, t.id()).stream().filter(x -> x.free() > 0).findFirst();
            BlockPos hall = Towns.hallOf(t).offset(0, 0, 2);
            if (h.isPresent() && (Tribes.moveIn(server, t.id(), h.get().plot(), Arrivals.door(server, t, h.get().building())).isPresent() || Tribes.moveIn(server, t.id(), h.get().plot(), hall).isPresent())) continue;
            if (!Tribes.migrant(server, t.id())) return;
        }
    }

    private static int population(MinecraftServer server, Town t) {
        return TribeSavedData.get(server).get(t.id()).map(Tribe::population).orElse(0);
    }

    private static void give(ServerPlayer p, ItemLike item, int n) {
        if (p.getInventory().countItem(item.asItem()) < n) p.getInventory().placeItemBackInInventory(new ItemStack(item, n));
    }

    /** Morning, for what is only done by day. */
    private static void byDay(MinecraftServer server) {
        long time = Math.floorMod(WorldClock.dayTime(server), 24000L);
        if (time > 9000) WorldClock.skipDays(server, 1);
    }

    /** Tame creatures of the player's beside them, tagged so that {@code test clear} takes them away. */
    public static List<CreatureEntity> friends(ServerPlayer p, int n) {
        return friends(p, n, "starter", "biped", "hexapod");
    }

    /** The same, of these bodies in turn. */
    public static List<CreatureEntity> friends(ServerPlayer p, int n, String... kinds) {
        List<CreatureEntity> out = new ArrayList<>();
        List<String> bodies = List.of(kinds);
        for (int i = 0; i < n; i++) {
            CreatureEntity c = Primordia.CREATURE.get().create(p.serverLevel());
            if (c == null) break;
            BlockPos at = p.serverLevel().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.blockPosition().offset(i - 1, 0, 2));
            c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, p.getYRot(), 0);
            c.setGenome(dev.primordia.neoforge.debug.TestTools.worker(p.getUUID(), bodies.get(i % bodies.size())));
            c.tame(p);
            c.setHealth(c.getMaxHealth());
            c.addTag(dev.primordia.neoforge.debug.TestTools.TAG);
            if (p.serverLevel().addFreshEntity(c)) out.add(c);
        }
        return out;
    }

    // ---- a rival city --------------------------------------------------------------------------------------------------

    /** The {@code nth} city near the town that nobody holds: friends first or last, then those that stand already, then the nearest. */
    private static RivalCity near(MinecraftServer server, Town t, boolean friend, int nth) {
        RivalCityData data = RivalCityData.get(server);
        return RivalCities.ensureRing(server, t).stream().map(data::get).flatMap(Optional::stream)
                .filter(c -> c.dim().equals(t.hall().dim()) && RivalCities.holder(server, c.id()).isEmpty())
                .filter(c -> friend || !dev.primordia.neoforge.civ.rival.Dealings.treaty(server, c.id(), t.id())) // or it asks twice before a siege
                .sorted(Comparator.comparing((RivalCity c) -> RivalCities.relation(server, c, t) >= FRIEND != friend)
                        .thenComparing(c -> RivalCityWorld.builtSize(data.shown(c.id())).isEmpty()).thenComparingDouble(c -> c.distanceTo(t.hall().x(), t.hall().z()))).skip(nth).findFirst()
                .orElseThrow(() -> new Refused("no free rival city is left near " + t.name()));
    }

    /** The nearest cities the player's town could deal with, for the menu's buttons. Makes none. */
    public static List<RivalCity> cities(ServerPlayer p, int most) {
        Optional<Town> t = Towns.ledBy(p);
        if (t.isEmpty()) return List.of();
        return RivalCityData.get(p.server).all().stream().filter(c -> c.dim().equals(t.get().hall().dim()) && !c.name().isBlank())
                .sorted(Comparator.comparingDouble(c -> c.distanceTo(t.get().hall().x(), t.get().hall().z()))).limit(most).toList();
    }

    /** A friendly city, or one that is not, or the next that finds ground for itself, grown to a size if it is smaller and standing whole. */
    private static RivalCity city(MinecraftServer server, Town t, boolean friend, CitySize size) {
        for (int i = 0; i < 3; i++) {
            Optional<RivalCity> c = built(server, t, near(server, t, friend, i), size);
            if (c.isPresent()) return c.get();
        }
        throw new Refused("no city near found ground to stand on. Try Start as a new player");
    }

    private static Optional<RivalCity> built(MinecraftServer server, Town t, RivalCity c, CitySize size) {
        if (!c.size().atLeast(size)) {
            Set<TownBuilding> stands = EnumSet.of(TownBuilding.HOUSE, TownBuilding.MARKET, TownBuilding.WORKSHOP, TownBuilding.TEMPLE);
            stands.addAll(c.buildings());
            RivalCityData.get(server).put(c = c.grown(Math.max(c.level(), size.level), Math.max(c.citizens(), size.citizens), List.copyOf(stands), c.stock()).mustered());
        }
        return RivalCityWorld.buildNow(Towns.levelOf(server, t), c.id());
    }

    private static void toCity(ServerPlayer p, Town t, RivalCity c) {
        to(p, Towns.levelOf(p.server, t), new BlockPos(c.x(), c.y(), c.z() + 5));
        p.setYRot(180);
    }

    private static void relation(MinecraftServer server, Town t, RivalCity c, int want) {
        int now = RivalCities.relation(server, c, t);
        if (now < want) RivalCities.addRelation(server, c.id(), t.id(), want - now, "debug");
    }

    // ---- the setups ----------------------------------------------------------------------------------------------------

    private static String founding(ServerPlayer p) {
        if (Towns.ledBy(p).isPresent()) throw new Refused("you lead a town already. Use Start as a new player");
        if (!Stages.leadsTribe(p)) {
            foundOn(p, Stage.TRIBE, "tribe");
        }
        toTotem(p);
        if (Stage.TRIBE.equals(Stages.current(p))) Stages.completeCurrent(p);
        if (!Towns.readyToFound(p)) throw new Refused("the Tribe stage could not be finished");
        give(p, Primordia.TOWN_HALL_ITEM.get(), 1);
        return "Your tribe is ready, and you carry a Town Hall";
    }

    /** By the keeper of a city's colosseum, with a hero and what a fighter of a town would wear. */
    private static String colosseum(ServerPlayer p) {
        Town t = town(p, CitySize.TOWN);
        byDay(p.server);
        RivalCity c = city(p.server, t, true, CitySize.CITY);
        relation(p.server, t, c, 50);
        claws(p);
        toCity(p, t, c);
        ServerLevel level = p.serverLevel();
        c = RivalCityData.get(p.server).get(c.id()).orElseThrow();
        var arena = dev.primordia.neoforge.civ.rival.Colosseums.buildNow(level, c).orElseThrow(() -> new Refused("no ground by this city takes a colosseum. Try again in another world"));
        dev.primordia.neoforge.contest.ColosseumFights.openNow(p.server, c);
        int[] by = arena.spot().building().gate();
        double[] mid = arena.spot().building().middle();
        to(p, level, arena.at(by[0] + (int) Math.signum(by[0] - mid[0]) * 3, 1, by[1] + (int) Math.signum(by[1] - mid[1]) * 3));
        dev.primordia.neoforge.civ.hero.HeroTools.make(p);
        dev.primordia.neoforge.money.Money.earn(p, 500, dev.primordia.core.money.MoneyRules.GAMES);
        return "At the colosseum of " + c.name() + ". Its keeper stands by the gate";
    }

    private static String diamond(ServerPlayer p) {
        Town t = anyTown(p);
        claws(p);
        give(p, net.minecraft.world.item.Items.DIAMOND, 8);
        won(p, dev.primordia.core.weapon.Piece.Family.CLAW, dev.primordia.core.weapon.CarvingRules.TOWN_TIER);
        return ready(p, t) + ". One of your three won weapons is of diamond";
    }

    private static String bodyBlow(ServerPlayer p) {
        String ready = claws(p);
        give(p, net.minecraft.world.item.Items.ANVIL, 1);
        give(p, net.minecraft.world.item.Items.IRON_SWORD, 1);
        give(p, net.minecraft.world.item.Items.DIAMOND_SWORD, 1);
        var all = p.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        for (var e : java.util.List.of(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS, net.minecraft.world.item.enchantment.Enchantments.SMITE))
            p.getInventory().placeItemBackInInventory(net.minecraft.world.item.EnchantedBookItem.createForEnchantment(new net.minecraft.world.item.enchantment.EnchantmentInstance(all.getOrThrow(e), 3)));
        p.giveExperienceLevels(30);
        return ready;
    }

    private static String claws(ServerPlayer p) {
        if (!Stages.leadsTribe(p)) foundOn(p, Stage.TRIBE, "tribe");
        if (dev.primordia.neoforge.weapon.Weapons.openTier(p) == 0) throw new Refused("finish the Creature stage first");
        var body = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow(() -> new Refused("you need a body first"));
        if (!dev.primordia.neoforge.weapon.Weapons.fits(Optional.of(body), dev.primordia.core.weapon.Piece.Family.CLAW))
            dev.primordia.neoforge.form.Forms.set(p, Optional.of(dev.primordia.core.genome.GenomeEdits.addPart(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get("primordia:arm_claw").orElseThrow())));
        if (!dev.primordia.neoforge.entity.NestBlock.nestNear(p.level(), p.blockPosition())) give(p, Primordia.NEST_ITEM.get(), 1);
        give(p, net.minecraft.world.item.Items.BONE, 16);
        give(p, net.minecraft.world.item.Items.IRON_INGOT, 8);
        give(p, net.minecraft.world.item.Items.CHARCOAL, 4);
        for (int tier = 1; tier <= 2; tier++) won(p, dev.primordia.core.weapon.Piece.Family.CLAW, tier);
        return "You have two won weapons and what two more take";
    }

    /** A won weapon of the family the entry is about; a real prize is now and then of another. */
    private static void won(ServerPlayer p, dev.primordia.core.weapon.Piece.Family family, int tier) {
        var random = java.util.random.RandomGenerator.of("L64X128MixRandom");
        var design = dev.primordia.core.weapon.CarvingRules.prize(family, tier, dev.primordia.neoforge.weapon.Weapons.book(p.server, p.getUUID()).known(), random);
        dev.primordia.neoforge.weapon.Weapons.win(p.server, p.getUUID(), design, dev.primordia.core.weapon.CarvingRules.prizeQuality(design, random), "Redcrag");
    }

    private static String jaws(ServerPlayer p) {
        claws(p);
        if (!dev.primordia.neoforge.weapon.Weapons.fits(dev.primordia.neoforge.form.Forms.genome(p), dev.primordia.core.weapon.Piece.Family.JAW)) throw new Refused("your body needs a mouth that doesn't shoot");
        won(p, dev.primordia.core.weapon.Piece.Family.JAW, 2);
        return "You have a won pair of jaws and two won pairs of claws";
    }

    private static String shooters(ServerPlayer p) {
        claws(p);
        give(p, net.minecraft.world.item.Items.BONE, 32);
        var body = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow();
        if (!dev.primordia.neoforge.weapon.Weapons.fits(Optional.of(body), dev.primordia.core.weapon.Piece.Family.SHOOTER)) {
            var with = Optional.of(dev.primordia.core.genome.GenomeEdits.addPart(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get("primordia:acid_sac").orElseThrow()));
            if (!dev.primordia.neoforge.weapon.Weapons.fits(with, dev.primordia.core.weapon.Piece.Family.SHOOTER)) throw new Refused("take the Space part your body shoots from off first");
            dev.primordia.neoforge.form.Forms.set(p, with);
        }
        won(p, dev.primordia.core.weapon.Piece.Family.SHOOTER, 2);
        return "You have a won shooter and two won pairs of claws";
    }

    private static String tails(ServerPlayer p) {
        claws(p);
        var body = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow();
        if (!dev.primordia.neoforge.weapon.Weapons.fits(Optional.of(body), dev.primordia.core.weapon.Piece.Family.TAIL))
            dev.primordia.neoforge.form.Forms.set(p, Optional.of(dev.primordia.core.genome.GenomeEdits.addPart(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get("primordia:detail_tail_club").orElseThrow())));
        won(p, dev.primordia.core.weapon.Piece.Family.TAIL, 2);
        return "You have a won tail and two won pairs of claws";
    }

    private static String battle(ServerPlayer p) {
        if (dev.primordia.neoforge.civ.field.FieldGuard.fight(p, 24, 2, null) == 0) throw new Refused("no battlefield could be made now (see the message above your hotbar)");
        return "The field is being made. You go there in a few seconds";
    }

    private static String vehicles(ServerPlayer p) {
        Town t = town(p, CitySize.TOWN);
        toHall(p, t);
        give(p, dev.primordia.neoforge.civ.vehicle.Vehicles.WORKSHOP_ITEM.get(), 1);
        give(p, Items.OAK_PLANKS, 64);
        give(p, Items.STICK, 32);
        give(p, Items.IRON_INGOT, 32);
        give(p, Items.COPPER_INGOT, 16);
        give(p, Items.CHEST, 4);
        give(p, Items.WHITE_WOOL, 16);
        give(p, Primordia.BONE_WHISTLE.get(), 1);
        return ready(p, t) + ". You carry a Vehicle Workshop";
    }

    /** A farm wagon before a ripe field, a stock wagon by two cows and a logging wagon before an oak, all the player's own. */
    private static String farmVehicles(ServerPlayer p) {
        Town t = town(p, CitySize.TOWN);
        ServerLevel level = Towns.levelOf(p.server, t);
        BlockPos at = outside(p, level, t, -20);
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-14, -1, -8), at.offset(14, 9, 18)))
            level.setBlock(b, b.getY() < at.getY() ? net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState() : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-13, 0, 2), at.offset(-7, 0, 16))) {
            level.setBlock(b.below(), net.minecraft.world.level.block.Blocks.FARMLAND.defaultBlockState(), 2);
            level.setBlock(b, ((net.minecraft.world.level.block.CropBlock) net.minecraft.world.level.block.Blocks.WHEAT).getStateForAge(7), 2);
        }
        own(p, level, at.offset(-10, 0, -4), dev.primordia.core.civ.vehicle.VehicleStarter.FARM_WAGON).hold().setItem(0, new ItemStack(Items.WHEAT_SEEDS, 32));
        own(p, level, at.offset(0, 0, -4), dev.primordia.core.civ.vehicle.VehicleStarter.STOCK_WAGON);
        own(p, level, at.offset(9, 0, -4), dev.primordia.core.civ.vehicle.VehicleStarter.LOGGING_WAGON);
        for (int x : new int[]{-3, 3}) net.minecraft.world.entity.EntityType.COW.spawn(level, at.offset(x, 0, 1), net.minecraft.world.entity.MobSpawnType.COMMAND);
        level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE).getHolderOrThrow(net.minecraft.data.worldgen.features.TreeFeatures.OAK).value()
                .place(level, level.getChunkSource().getGenerator(), level.random, at.offset(9, 0, 9));
        to(p, level, at.offset(0, 0, -7));
        p.setYRot(0);
        return ready(p, t) + ". Three wagons of your own stand before you";
    }

    /** A caravan, and a loaded road wagon before a ditch, both the player's own, as night falls. */
    private static String roadVehicles(ServerPlayer p) {
        Town t = town(p, CitySize.TOWN);
        ServerLevel level = Towns.levelOf(p.server, t);
        BlockPos at = outside(p, level, t, 25);
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-8, -4, -8), at.offset(12, 9, 30))) {
            boolean ditch = b.getZ() >= at.getZ() + 10 && b.getZ() < at.getZ() + 16 && b.getY() >= at.getY() - 3;
            level.setBlock(b, b.getY() < at.getY() && !ditch ? net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState() : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        }
        var pans = own(p, level, at.offset(-3, 0, -2), dev.primordia.core.civ.vehicle.VehicleStarter.CARAVAN).galley().slots();
        pans.setItem(0, new ItemStack(Items.RAW_IRON, 64));
        pans.setItem(1, new ItemStack(Items.COAL, 8));
        var road = own(p, level, at.offset(6, 0, -2), dev.primordia.core.civ.vehicle.VehicleStarter.ROAD_WAGON);
        road.hold().setItem(0, new ItemStack(Items.STONE_BRICKS, 64));
        road.hold().setItem(1, new ItemStack(Items.STONE_BRICKS, 64));
        road.hold().setItem(2, new ItemStack(Items.OAK_PLANKS, 64));
        level.setDayTime(level.getDayTime() / 24_000 * 24_000 + 12_600);
        to(p, level, at.offset(0, 0, -7));
        p.setYRot(0);
        return ready(p, t) + ". A caravan and a road wagon of your own stand before you";
    }

    private static dev.primordia.neoforge.civ.vehicle.VehicleEntity own(ServerPlayer p, ServerLevel level, BlockPos at, dev.primordia.core.civ.vehicle.VehicleStarter of) {
        var design = dev.primordia.core.civ.vehicle.VehicleDesign.framed(of.layout(dev.primordia.neoforge.civ.vehicle.Vehicles.speciesLooks(p))).withName(of.title);
        var v = dev.primordia.neoforge.civ.vehicle.Vehicles.spawn(level, at, design, null, 0);
        if (v == null) throw new Refused("there is no room for a wagon by your Hall");
        v.setOwner(p.getUUID());
        var data = dev.primordia.neoforge.civ.vehicle.VehicleSavedData.get(p.server);
        data.keepsOwn(p.getUUID());
        data.addVehicle(p.getUUID(), v.getUUID(), of.title);
        return v;
    }

    /** A crewed cart by a loading post with a full chest, and another post 40 blocks off. */
    private static String hauling(ServerPlayer p) {
        Town t = town(p, CitySize.TOWN);
        ServerLevel level = Towns.levelOf(p.server, t);
        BlockPos hall = Towns.hallOf(t);
        var design = dev.primordia.core.civ.vehicle.VehicleDesign.framed(dev.primordia.core.civ.vehicle.VehicleStarter.CART_STARTER.layout(dev.primordia.neoforge.civ.vehicle.Vehicles.speciesLooks(p))).withName("Hauler");
        var cart = dev.primordia.neoforge.civ.vehicle.Vehicles.spawn(level, hall.offset(5, 0, 5), design, t.id(), 0);
        if (cart == null) throw new Refused("there is no room for a cart by your Hall");
        dev.primordia.neoforge.civ.vehicle.VehicleSavedData.get(p.server).addVehicle(t.id(), cart.getUUID(), "Hauler");
        BlockPos near = onGround(level, hall.offset(9, 0, 5)), far = onGround(level, hall.offset(45, 0, 5));
        for (BlockPos at : List.of(near, far)) {
            level.setBlockAndUpdate(at.east(), net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
            dev.primordia.neoforge.civ.vehicle.LoadingPosts.put(p, level, at, at == near);
        }
        if (level.getBlockEntity(near.east()) instanceof net.minecraft.world.Container chest) for (int i = 0; i < 27; i++) chest.setItem(i, new ItemStack(Items.WHEAT, 64));
        toHall(p, t);
        if (dev.primordia.neoforge.civ.vehicle.Vehicles.boardGuards(p, cart) > 0) cart.setCrew(dev.primordia.core.civ.vehicle.CrewOrders.Mode.WORK, p.getUUID());
        give(p, dev.primordia.neoforge.Primordia.BONE_WHISTLE.get(), 1);
        give(p, Items.WHEAT, 1);
        return ready(p, t) + ". A cart stands here by a loading post, and another post is 45 blocks east";
    }

    /** Level enough land east of the town's last street, where it builds nothing. */
    private static BlockPos outside(ServerPlayer p, ServerLevel level, Town t, int south) {
        return onGround(level, Towns.hallOf(t).offset(CityPlan.edge(Towns.size(p.server, t).rings) + 30, 0, south));
    }

    private static BlockPos onGround(ServerLevel level, BlockPos at) {
        level.getChunk(at);
        return level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
    }

    private static String ownVehicles(ServerPlayer p) {
        Town t = town(p, CitySize.TOWN);
        ServerLevel level = Towns.levelOf(p.server, t);
        var design = dev.primordia.core.civ.vehicle.VehicleDesign.framed(dev.primordia.core.civ.vehicle.VehicleStarter.CART_STARTER.layout(dev.primordia.neoforge.civ.vehicle.Vehicles.speciesLooks(p))).withName("Rover");
        var rover = dev.primordia.neoforge.civ.vehicle.Vehicles.spawn(level, Towns.hallOf(t).offset(5, 0, 5), design, null, 0);
        if (rover == null) throw new Refused("there is no room for a cart by your Hall");
        rover.setOwner(p.getUUID());
        var data = dev.primordia.neoforge.civ.vehicle.VehicleSavedData.get(p.server);
        data.keepsOwn(p.getUUID());
        data.addVehicle(p.getUUID(), rover.getUUID(), "Rover");
        toHall(p, t);
        give(p, dev.primordia.neoforge.civ.vehicle.Vehicles.FIELD_WORKSHOP_ITEM.get(), 1);
        give(p, Items.OAK_PLANKS, 64);
        give(p, Items.OAK_LOG, 32);
        give(p, Items.STICK, 32);
        give(p, Items.IRON_INGOT, 32);
        give(p, Items.CHEST, 4);
        return ready(p, t) + ". A rover of your own stands here";
    }

    /** Two wagons: one lies wrecked 40 blocks from the Hall with a load in it, and one stands by the Hall, half broken. */
    private static String vehicleWrecks(ServerPlayer p) {
        Town t = town(p, CitySize.TOWN);
        ServerLevel level = Towns.levelOf(p.server, t);
        BlockPos hall = Towns.hallOf(t);
        var design = dev.primordia.core.civ.vehicle.VehicleDesign.framed(dev.primordia.core.civ.vehicle.VehicleStarter.WAGON_STARTER.layout(dev.primordia.neoforge.civ.vehicle.Vehicles.speciesLooks(p)));
        level.getChunk(hall.offset(40, 0, 0));
        var lost = dev.primordia.neoforge.civ.vehicle.Vehicles.spawn(level, hall.offset(40, 0, 0), design.withName("Old Reliable"), t.id(), 0);
        var hurt = dev.primordia.neoforge.civ.vehicle.Vehicles.spawn(level, hall.offset(5, 0, 5), design, t.id(), 0);
        if (lost == null || hurt == null) throw new Refused("there is no room for a wagon by your Hall");
        var data = dev.primordia.neoforge.civ.vehicle.VehicleSavedData.get(p.server);
        data.addVehicle(t.id(), lost.getUUID(), "Old Reliable");
        data.addVehicle(t.id(), hurt.getUUID(), design.name());
        lost.hold().setItem(0, new ItemStack(Items.WHEAT, 40));
        lost.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
        hurt.setHealth(hurt.getMaxHealth() / 2);
        toHall(p, t);
        give(p, dev.primordia.neoforge.tribe.TribeHuts.tool("tribe_mallet"), 1);
        give(p, Items.COMPASS, 1);
        give(p, Items.OAK_PLANKS, 64);
        give(p, Items.OAK_LOG, 32);
        give(p, Items.IRON_INGOT, 32);
        p.getInventory().add(dev.primordia.neoforge.civ.rival.Atlas.stack());
        return ready(p, t) + ". A wagon of yours lies wrecked 40 blocks east, and a damaged one stands here";
    }

    /** A City of the highest level, all it has raised as far as it goes. */
    private static String grandTown(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.CITY);
        TownSavedData data = TownSavedData.get(server);
        data.put(t = t.withLevel(dev.primordia.core.civ.TownLevel.MAX));
        ServerLevel level = Towns.levelOf(server, t);
        load(level, Towns.hallOf(t), CityPlan.edge(Towns.size(server, t).rings) + 16);
        for (TownBuilding.Placed b : List.copyOf(data.buildings(t.id()))) {
            if (!b.done() || b.refitting() || !BuildingLevels.has(b.kind()) || b.level() >= BuildingLevels.MAX) continue;
            var board = WorkData.get(server).board();
            String stands = board.get(b.order()).map(o -> o.blueprint()).orElse("");
            if (!TownRefits.start(server, t, b, BuildingLevels.id(stands, BuildingLevels.MAX, b.plot()))) continue;
            for (TownBuilding.Placed now : data.buildings(t.id()))
                if (now.plot().equals(b.plot())) board.get(now.order()).ifPresent(o -> Building.finishNow(level, o));
        }
        TownBuildings.checkFinished(server);
        TownWallLayer.finish(server, t);
        TownDressLayer.finish(server, t);
        for (int i = 0; i < 50 && TownGardenLayer.plantFor(server, t, Integer.MAX_VALUE) > 0; i++);
        toHall(p, t);
        return ready(p, t) + ". Everything in it is raised to level " + BuildingLevels.MAX;
    }

    private static String greatCity(ServerPlayer p) {
        Town t = town(p, CitySize.GREAT_CITY);
        toHall(p, t);
        if (t.great()) return t.name() + " is a Great City already";
        List<String> missing = CitySize.GREAT_CITY.blockers(Towns.sizeState(p.server, t));
        if (!missing.isEmpty()) throw new Refused("the land has no room for all of it. Still short: " + String.join(", ", missing) + ". Try Start as a new player on flatter land");
        return ready(p, t) + ". It grows into a Great City within 5 seconds";
    }

    /** A Capital with all its citizens lay out by themselves standing already. */
    private static String capital(ServerPlayer p) {
        MinecraftServer server = p.server;
        TownSavedData data = TownSavedData.get(server);
        Town t = town(p, CitySize.GREAT_CITY);
        ServerLevel level = Towns.levelOf(server, t);
        load(level, Towns.hallOf(t), CityPlan.edge(CitySize.CAPITAL.rings) + 16);
        GreatCities.grow(server, t);
        if (!data.get(t.id()).orElseThrow().capital()) {
            t = town(p, CitySize.CAPITAL); // the outer wards have room for the rest
            load(level, Towns.hallOf(t), CityPlan.edge(CitySize.CAPITAL.rings) + 16);
            GreatCities.grow(server, t);
        }
        t = data.get(t.id()).orElseThrow();
        if (!t.capital()) throw new Refused("the land has no room for all of it. Still short: " + String.join(", ", CitySize.CAPITAL.blockers(Towns.sizeState(server, t))) + ". Try Start as a new player on flatter land");
        TownWallLayer.finish(server, t);
        TownDressLayer.finish(server, t);
        TownPlaceLayer.finish(server, t);
        for (int i = 0; i < 50 && TownGardenLayer.plantFor(server, t, Integer.MAX_VALUE) > 0; i++);
        toHall(p, t);
        return ready(p, t) + ". It is a Capital, 183 blocks across";
    }

    private static String townsfolk(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN);
        for (int i = (int) Homes.of(server, t.id()).stream().filter(h -> h.living().isEmpty()).count(); i < 3; i++)
            if (raise(server, t, TownBuilding.HOUSE).isEmpty()) break;
        raise(server, t, TownBuilding.GARDEN);
        stock(server, t);
        byDay(server);
        to(p, Towns.levelOf(server, t), Towns.hallOf(t).offset(0, 0, 4));
        return "You are at your Hall. " + Arrivals.stop(server, t).map(s -> "Nobody comes: " + s.id()).orElse(Arrivals.expected(server, t) + " newcomers come at the next dawn") + ", and there are " + Arrivals.places(server, t) + " empty places";
    }

    private static String crews(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN);
        toHall(p, t);
        Tribe tribe = TribeSavedData.get(server).get(t.id()).orElseThrow();
        int led = (int) tribe.members().stream().filter(m -> !m.kin()).count();
        if (led < 3) {
            if (raise(server, t, TownBuilding.HOUSE).isEmpty() && !Tribes.hasRoom(p)) throw new Refused(t.name() + " has no room for friends who could lead");
            for (CreatureEntity c : friends(p, 3 - led)) {
                c.removeTag(dev.primordia.neoforge.debug.TestTools.TAG); // theirs to keep: clearing up leaves them
                Tribes.adopt(p, c);
            }
        }
        byDay(server);
        Crews.forTestsGoals(server, t.id(), Roles.BUILDER, Math.max(CrewGoals.FULL - 1, Crews.of(server, t.id()).standing(Roles.BUILDER).goals()));
        plan(server, t, TownBuilding.GARDEN);
        give(p, Primordia.BONE_WHISTLE.get(), 1);
        return ready(p, t) + ". The builders have a " + TownBuilding.GARDEN.displayName + " to finish";
    }

    /** Orders a building and leaves it to the builders, unless they have one to finish. */
    private static void plan(MinecraftServer server, Town t, TownBuilding kind) {
        TownSavedData data = TownSavedData.get(server);
        if (data.buildings(t.id()).stream().anyMatch(b -> !b.done() && !b.repairing())) return;
        Set<CityPlan.Plot> taken = new HashSet<>();
        data.buildings(t.id()).forEach(b -> taken.addAll(b.plots()));
        for (CityPlan.Plot q : CityPlan.plots(Towns.size(server, t).rings))
            if (!taken.contains(q) && TownBuildings.raise(server, Towns.levelOf(server, t), t, new TownDraft.Entry(kind, q, false), true).isEmpty()) return;
    }

    private static String townSheet(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN);
        TribeSavedData tribes = TribeSavedData.get(server);
        // Somebody has to be a builder with nothing to build, whatever the crews made of the newcomers.
        Tribe tribe = tribes.get(t.id()).orElseThrow();
        if (tribe.members().stream().noneMatch(m -> m.role().equals(Roles.BUILDER)))
            tribe.members().stream().filter(m -> m.kin() && m.role().equals(Roles.IDLE)).findFirst().ifPresent(m -> tribes.put(tribe.withRole(m.id(), Roles.BUILDER)));
        RivalCityData data = RivalCityData.get(server);
        if (dev.primordia.neoforge.civ.rival.Governors.ledger(server, t).isEmpty()) {
            RivalCity won = near(server, t, true, 0);
            meet(server, t, won);
            long today = TownSavedData.get(server).onlineDays(t.id());
            data.put(data.standing(won.id(), t.id(), today).withLoyalty(60).withHeld(Optional.of(new CityStanding.Held(dev.primordia.core.civ.rival.HeldKind.KINDRED, today, false, true))));
        }
        RivalCity seen = near(server, t, false, 0);
        meet(server, t, seen);
        toHall(p, t);
        return ready(p, t) + ". You stand at its Hall, and have seen " + seen.name() + " from outside";
    }

    private static String citySheet(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = anyTown(p);
        stock(server, t);
        RivalCity known = near(server, t, true, 0);
        relation(server, t, known, 50);
        RivalCity seen = near(server, t, false, 0);
        meet(server, t, known);
        meet(server, t, seen);
        toHall(p, t);
        give(p, Atlas.ATLAS.get(), 1);
        Atlas.open(p);
        return known.name() + " is friendly, and " + seen.name() + " you have only seen from outside";
    }

    private static String crowds(ServerPlayer p) {
        Town t = anyTown(p);
        byDay(p.server);
        RivalCity c = city(p.server, t, true, CitySize.CITY);
        toCity(p, t, c);
        return "You are in " + c.name() + ". Its people come out over the next half a minute";
    }

    private static String hallGuards(ServerPlayer p) {
        Town t = anyTown(p);
        byDay(p.server);
        RivalCity c = city(p.server, t, true, CitySize.CITY);
        int now = RivalCities.relation(p.server, c, t);
        if (now != 0) RivalCities.addRelation(p.server, c.id(), t.id(), -now, "debug");
        Money.earn(p, MONEY, MoneyRules.DEBUG);
        toCity(p, t, c);
        var hall = dev.primordia.neoforge.civ.rival.HallCourt.place(p.server, c);
        if (hall.isEmpty()) return "You are in " + c.name() + ". Its great hall isn't built yet: set this up again in a minute";
        to(p, Towns.levelOf(p.server, t), dev.primordia.neoforge.civ.rival.HallCourt.at(c, hall.get(), dev.primordia.core.civ.GreatHall.DOORSTEP));
        return "You are before the great hall of " + c.name() + ". Its guards come out in a few seconds";
    }

    private static String cityPrices(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN);
        byDay(server);
        RivalCity c = city(server, t, true, CitySize.CITY);
        relation(server, t, c, 50);
        if (!TradeRoutes.isOpen(server, c.id(), t.id())) {
            Optional<String> no = TradeRoutes.open(server, c, t);
            if (no.isPresent()) throw new Refused(no.get());
        }
        Money.earn(p, MONEY, MoneyRules.DEBUG);
        toCity(p, t, c);
        Item want = BuiltInRegistries.ITEM.get(ResourceLocation.parse(c.wants().get(0)));
        give(p, want, 4 * TradeRoute.CRATE);
        var orders = dev.primordia.neoforge.civ.rival.Markets.orders(server, c);
        if (!orders.isEmpty()) dev.primordia.neoforge.weapon.Weapons.win(server, p.getUUID(), orders.get(0).likely(), dev.primordia.core.weapon.Quality.FINE, "Redcrag");
        for (int tier = 1; tier <= 2; tier++) dev.primordia.neoforge.weapon.Weapons.win(server, p.getUUID(), tier, "Redcrag");
        return "You are in " + c.name() + " with " + (orders.isEmpty() ? "2 won weapons" : "3 won weapons, one of which the city ordered,") + " and 4 crates of " + new ItemStack(want).getHoverName().getString();
    }

    /** A capital whose ruler can be bargained with: it stands somewhere, nobody holds it, and it doesn't keep to itself. */
    /**
     * By the bell of the nearest capital that will do. Which rulers there are, and what the setups before this one left them, is chance, so
     * each is asked in turn. {@code no} makes one ready and says why it still won't do, if it won't.
     */
    private static String capital(ServerPlayer p, java.util.function.Function<RivalCity, Optional<String>> no) {
        MinecraftServer server = p.server;
        Town t = anyTown(p);
        byDay(server);
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> ring = RivalCities.ensureRing(server, t).stream().map(data::get).flatMap(Optional::stream).toList();
        Civilizations.ensure(server, ring);
        String why = "no capital found ground to stand on.";
        for (RivalCity x : ring.stream().sorted(Comparator.comparingDouble(c -> c.distanceTo(t.hall().x(), t.hall().z()))).toList()) {
            if (!x.dim().equals(t.hall().dim()) || x.trait() == dev.primordia.core.civ.rival.RivalTrait.HERMIT || !Civilizations.isSeat(server, x.id()) || RivalCities.holder(server, x.id()).isPresent()) continue;
            Optional<RivalCity> c = built(server, t, x, CitySize.CITY);
            if (c.isEmpty()) continue;
            meet(server, t, c.get());
            relation(server, t, c.get(), 80);
            Optional<String> not = no.apply(data.get(c.get().id()).orElseThrow());
            if (not.isPresent()) {
                why = not.get();
                continue;
            }
            Money.earnFund(server, t.id(), MONEY, MoneyRules.DEBUG);
            toCity(p, t, c.get());
            return "You are in " + c.get().name();
        }
        throw new Refused(why + " Try Start as a new player");
    }

    /** By the bell of a capital that makes a trade agreement when it is asked. */
    private static String tradeAgreement(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = anyTown(p);
        RivalCityData data = RivalCityData.get(server);
        return capital(p, c -> {
            dev.primordia.neoforge.civ.rival.TradeAgreements.forTestsForget(server, java.util.Set.of(t.id(), dev.primordia.neoforge.civ.rival.TradeAgreements.land(server, c.id())));
            // As rich as the town, which is what a ruler looks at most; and so are the cities the town holds, which count with it.
            for (RivalCity x : List.copyOf(data.all())) if (x.id().equals(c.id()) || Civilizations.together(server, x.id(), c.id()) || RivalCities.holder(server, x.id()).filter(t.id()::equals).isPresent()) data.put(x.grown(t.level(), x.citizens(), x.buildings(), x.stock()));
            return dev.primordia.neoforge.civ.rival.TradeAgreements.forTestsRefusal(p, data.get(c.id()).orElseThrow(), t);
        });
    }

    private static String buyCity(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = anyTown(p);
        dev.primordia.neoforge.civ.rival.Markets.forTestsProfit(server, p.getUUID(), 12_000);
        int[] price = {0};
        String at = capital(p, c -> {
            var asks = dev.primordia.neoforge.civ.rival.Bargains.forTestsLook(p, c, t).promises().stream().filter(x -> x.kind() == dev.primordia.neoforge.network.BargainPayload.Kind.CITY).mapToInt(dev.primordia.neoforge.network.BargainPayload.Promise::price).min();
            price[0] = asks.orElse(0);
            return asks.isPresent() ? Optional.empty() : Optional.of("the rulers near you have no city to sell.");
        });
        Money.earnFund(server, t.id(), price[0], MoneyRules.DEBUG);
        return at;
    }

    private static String bargain(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = anyTown(p);
        byDay(server);
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> ring = RivalCities.ensureRing(server, t).stream().map(data::get).flatMap(Optional::stream).toList();
        Civilizations.ensure(server, ring);
        List<RivalCity> free = ring.stream().filter(c -> c.dim().equals(t.hall().dim()) && RivalCities.holder(server, c.id()).isEmpty())
                .sorted(Comparator.comparingDouble(c -> c.distanceTo(t.hall().x(), t.hall().z()))).toList();
        // A ruler may be at peace with everyone in reach, or have dealt with this town in an earlier setup: then the next capital is asked.
        String why = "no capital found ground to stand on";
        for (RivalCity x : free) {
            if (!Civilizations.isSeat(server, x.id()) || x.trait() == dev.primordia.core.civ.rival.RivalTrait.HERMIT) continue;
            Optional<RivalCity> c = built(server, t, x, CitySize.CITY);
            if (c.isEmpty()) continue;
            Optional<RivalCity> enemy = dealings(p, t, c.get(), free);
            if (enemy.isPresent()) return bargain(p, t, c.get(), enemy.get());
            why = c.get().name() + " has no war and no end to trade to offer now";
        }
        throw new Refused(why + ". Try Start as a new player");
    }

    /**
     * Has a capital trade with the farthest city of another civilization, and meets cities until there is one it could fight: never the one
     * it trades with, so that isn't one of the few in its reach. The city it trades with, or empty if it can offer nothing.
     */
    private static Optional<RivalCity> dealings(ServerPlayer p, Town t, RivalCity c, List<RivalCity> free) {
        MinecraftServer server = p.server;
        // A city that is a whole civilization by itself isn't together with anyone, itself included.
        List<RivalCity> others = free.stream().filter(x -> !x.id().equals(c.id()) && !Civilizations.together(server, x.id(), c.id())).sorted(Comparator.comparingDouble(x -> x.distanceTo(c.x(), c.z()))).toList();
        Optional<RivalCity> enemy = others.reversed().stream().flatMap(x -> built(server, t, x, x.size()).stream()).findFirst();
        if (enemy.isEmpty()) return enemy;
        relation(server, t, c, 40);
        meet(server, t, c);
        meet(server, t, enemy.get());
        RivalCities.addRelation(server, enemy.get().id(), t.id(), -40 - RivalCities.relation(server, enemy.get(), t), "debug");
        dev.primordia.neoforge.civ.rival.Bargains.forTestsTrade(server, c, enemy.get());
        // The nearest may be out of the capital's reach, or its friend: the next is met until there is one it could fight.
        for (RivalCity x : others) {
            if (dev.primordia.neoforge.civ.rival.Bargains.forTestsPromises(p, c, t)) return enemy;
            if (!x.id().equals(enemy.get().id())) built(server, t, x, x.size()).ifPresent(o -> meet(server, t, o));
        }
        if (dev.primordia.neoforge.civ.rival.Bargains.forTestsPromises(p, c, t)) return enemy;
        // None of the world's own will do (31 Dec 2026: the checks refused now and then, "in reach 0"): one is placed on purpose, of no one's
        // civilization, near enough to be fought. Only this setup does that.
        RivalCities.forTestsNeighbour(Towns.levelOf(server, t), t, c).ifPresent(o -> {
            meet(server, t, o);
            LOG.info("Bargain setup: none of the world's cities could be fought by {}, so {} was placed {} away", c.name(), o.name(), (int) o.distanceTo(c.x(), c.z()));
        });
        if (dev.primordia.neoforge.civ.rival.Bargains.forTestsPromises(p, c, t)) return enemy;
        // A city to fight must stand in the world (only then is it fair game), not be of the capital's own, and lie in its reach: say which of these each one failed.
        var rings = RivalCityData.get(server).rings();
        for (RivalCity x : others) RivalCityData.get(server).get(x.id()).ifPresent(now -> LOG.warn("No bargain: {} could not be fought by {}: stands in the world {}, fair game {}, {} away where the reach {}, of the trading city's own {}",
                now.name(), c.name(), RivalCityData.get(server).onMap(now), dev.primordia.neoforge.civ.rival.Dealings.fairGame(server, now), (int) rings.usual(now.distanceTo(c.x(), c.z())),
                dev.primordia.core.civ.rival.CityDealings.canRaid(Integer.MAX_VALUE, now.strength(), rings.usual(now.distanceTo(c.x(), c.z()))) ? "is enough" : "falls short", Civilizations.together(server, now.id(), enemy.get().id())));
        LOG.warn("No bargain to set up with {}", dev.primordia.neoforge.civ.rival.Bargains.forTestsWhy(p, c, enemy.get(), t));
        return Optional.empty();
    }

    private static String bargain(ServerPlayer p, Town t, RivalCity c, RivalCity enemy) {
        Money.earnFund(p.server, t.id(), MONEY, MoneyRules.DEBUG);
        toCity(p, t, c);
        give(p, net.minecraft.world.item.Items.OAK_LOG, 4 * TradeRoute.CRATE);
        give(p, net.minecraft.world.item.Items.WHEAT, 4 * TradeRoute.CRATE);
        return "You are in " + c.name() + ", which trades with your enemy " + enemy.name();
    }

    /** The seat of the nearest civilization of more than one city that is still all its own, and another city of it. */
    private static List<RivalCity> pair(MinecraftServer server, Town t) {
        return pair(server, t, two -> true);
    }

    /** The nearest such pair that will do. */
    private static List<RivalCity> pair(MinecraftServer server, Town t, java.util.function.Predicate<List<RivalCity>> will) {
        RivalCityData data = RivalCityData.get(server);
        // The world groups new cities every 10 seconds; right after a town is set up that may not have happened yet.
        Civilizations.ensure(server, RivalCities.ensureRing(server, t).stream().map(data::get).flatMap(Optional::stream).toList());
        for (int i = 0; ; i++) {
            RivalCity c = near(server, t, true, i); // refuses when there are none left
            List<UUID> all = Civilizations.of(server, c.id()).map(dev.primordia.core.civ.rival.Civilization::cities).orElse(List.of());
            Optional<RivalCity> seat = data.get(Civilizations.seat(server, c.id()));
            Optional<RivalCity> other = all.stream().filter(id -> !Civilizations.isSeat(server, id)).map(data::get).flatMap(Optional::stream).findFirst();
            if (seat.isPresent() && other.isPresent() && will.test(List.of(seat.get(), other.get()))) return List.of(seat.get(), other.get());
        }
    }

    private static void meet(MinecraftServer server, Town t, RivalCity c) {
        RivalCityData data = RivalCityData.get(server);
        CityStanding s = data.standing(c.id(), t.id(), TownSavedData.get(server).onlineDays(t.id()));
        if (!s.met()) data.put(s.metNow());
        data.get(c.id()).filter(now -> !now.met()).ifPresent(now -> data.put(now.metNow()));
    }

    private static String warMap(ServerPlayer p) {
        Town t = anyTown(p);
        List<RivalCity> two = pair(p.server, t);
        two.forEach(c -> meet(p.server, t, c));
        toHall(p, t);
        Atlas.open(p, true);
        return "You have met " + two.get(0).name() + " and " + two.get(1).name() + ", cities of " + Civilizations.label(p.server, two.get(0));
    }

    private static String lords(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = anyTown(p);
        byDay(server);
        List<RivalCity> two = pair(server, t);
        two.forEach(c -> meet(server, t, c));
        // A lord rides only between cities that stand in the world.
        RivalCity c = built(server, t, two.get(0), CitySize.TOWN).orElseThrow(() -> new Refused("the capital found no ground to stand on. Try Start as a new player"));
        RivalCity o = built(server, t, two.get(1), CitySize.TOWN).orElseThrow(() -> new Refused("its other city found no ground to stand on. Try Start as a new player"));
        // Outside the capital, on the way to its other city: where its lord sets out.
        double far = Math.max(1, Math.hypot(o.x() - c.x(), o.z() - c.z())), out = c.ground().wayOut(o.x() - c.x(), o.z() - c.z(), c.size()) + 30;
        to(p, Towns.levelOf(server, t), BlockPos.containing(c.x() + (o.x() - c.x()) / far * out, 0, c.z() + (o.z() - c.z()) / far * out));
        p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, new net.minecraft.world.phys.Vec3(o.x(), p.getEyeY(), o.z()));
        return dev.primordia.neoforge.civ.war.Roamers.forTestsNear(p, true)
                .map(r -> dev.primordia.neoforge.civ.war.Roamers.who(server, r).getString() + " has set out beside you, " + dev.primordia.neoforge.civ.war.Roamers.doing(server, r).getString())
                .orElseThrow(() -> new Refused(c.name() + " has no lord to send out. Try Start as a new player"));
    }

    /** The capital of {@link #lords}, at war with the nearest city of another side, which stands in the world too. */
    private static String wars(ServerPlayer p) {
        MinecraftServer server = p.server;
        lords(p);
        Town t = anyTown(p);
        RivalCity c = pair(server, t).get(0);
        for (int i = 0; ; i++) {
            RivalCity o = near(server, t, true, i); // refuses when there are none left
            if (dev.primordia.neoforge.civ.war.RealmWars.side(server, o.id()).equals(dev.primordia.neoforge.civ.war.RealmWars.side(server, c.id()))) continue;
            meet(server, t, o);
            if (built(server, t, o, CitySize.TOWN).isEmpty()) continue;
            dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, c.id(), o.id());
            if (!dev.primordia.neoforge.civ.war.RealmWars.atWar(server, c.id(), o.id())) continue;
            return Civilizations.label(server, c) + " is at war with " + String.join(" and ", dev.primordia.neoforge.civ.war.RealmWars.enemies(server, c.id())) + ". You stand outside " + c.name();
        }
    }

    private static String caravans(ServerPlayer p) {
        lords(p);
        dev.primordia.neoforge.civ.war.Roamers.forTestsClear(p.server);
        return dev.primordia.neoforge.civ.war.Roamers.forTestsCaravanNear(p)
                .map(r -> dev.primordia.neoforge.civ.war.Roamers.who(p.server, r).getString() + " has set out beside you, " + dev.primordia.neoforge.civ.war.Roamers.doing(p.server, r).getString())
                .orElseThrow(() -> new Refused("no city here has a caravan to send out. Try Start as a new player"));
    }

    /** A tribe of the nearest rival city settles before the player. */
    private static String cityTribes(ServerPlayer p) {
        lords(p);
        dev.primordia.neoforge.civ.war.Roamers.forTestsClear(p.server);
        String dim = p.level().dimension().location().toString();
        RivalCity c = RivalCityData.get(p.server).all().stream().filter(x -> x.dim().equals(dim))
                .min(java.util.Comparator.comparingDouble(x -> x.distanceTo(p.getBlockX(), p.getBlockZ())))
                .orElseThrow(() -> new Refused("no rival city is here. Try Start as a new player"));
        var ahead = p.position().add(net.minecraft.world.phys.Vec3.directionFromRotation(0, p.getYRot()).scale(40));
        var r = dev.primordia.neoforge.tribe.Villages.forTests(p.serverLevel(), c, net.minecraft.core.BlockPos.containing(ahead));
        return "the " + r.name() + " of " + c.name() + " settle about 40 blocks ahead. Give them a few seconds to build";
    }

    /** A tribe of the nearest rival city settles before the player, and its cart goes by. */
    private static String tribeCarts(ServerPlayer p) {
        String tribe = cityTribes(p);
        return dev.primordia.neoforge.civ.war.TribeCarts.forTestsNear(p).map(r -> dev.primordia.neoforge.civ.war.Roamers.who(p.server, r).getString() + " goes by beside you, " + dev.primordia.neoforge.civ.war.Roamers.doing(p.server, r).getString()).orElse(tribe);
    }

    /** {@code test roam}: a lord of the nearest city, its caravan, or robbers by its road, a few steps before the player. */
    public static String roam(ServerPlayer p, String what) {
        if (!ROAMS.contains(what)) return NO + "use one of " + String.join(", ", ROAMS);
        MinecraftServer server = p.server;
        if (what.equals("ally")) {
            RivalCity[] two = dev.primordia.neoforge.civ.war.RealmWars.forTestsNear(p, true).orElse(null);
            if (two == null) return NO + "the nearest city's side is at war with nobody. Press Go to war first";
            var wars = dev.primordia.neoforge.civ.war.RealmWars.sides(server);
            java.util.UUID us = dev.primordia.neoforge.civ.war.RealmWars.side(server, two[0].id()), them = dev.primordia.neoforge.civ.war.RealmWars.side(server, two[1].id());
            RivalCity third = wars.entrySet().stream().filter(e -> !e.getKey().equals(us) && !e.getKey().equals(them)).flatMap(e -> e.getValue().stream()).filter(c -> c.dim().equals(two[0].dim()))
                    .min(Comparator.comparingDouble(c -> c.distanceTo(p.getBlockX(), p.getBlockZ()))).orElse(null);
            if (third == null) return NO + "there is no third side here to be an ally";
            dev.primordia.neoforge.civ.war.RealmPacts.forTestsAlly(server, two[0].id(), third.id());
            dev.primordia.neoforge.civ.war.RealmWars.forTestsCalled(server, two[1].id(), two[0].id());
            return Civilizations.label(server, third) + " is the ally of " + Civilizations.label(server, two[0]) + (dev.primordia.neoforge.civ.war.RealmWars.atWar(server, third.id(), two[1].id()) ? " and goes to war for it" : ", but stays out of this war");
        }
        if (what.equals("war") || what.equals("peace") || what.equals("enemy") || what.equals("raid")) {
            boolean begin = what.equals("war");
            RivalCity[] two = dev.primordia.neoforge.civ.war.RealmWars.forTestsNear(p, !begin).orElse(null);
            if (two == null) return NO + (begin ? "no two sides that could go to war are here" : "the nearest city's side is at war with nobody. Press Go to war first");
            if (what.equals("enemy")) {
                var r = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, two[1].id(), p.getX() + p.getLookAngle().x * 30, p.getZ() + p.getLookAngle().z * 30);
                return dev.primordia.neoforge.civ.war.Roamers.who(server, r).getString() + " of the enemy is 30 blocks ahead, " + dev.primordia.neoforge.civ.war.Roamers.doing(server, r).getString() + ", " + r.roster().size() + " strong";
            }
            if (what.equals("raid")) {
                var ahead = p.position().add(net.minecraft.world.phys.Vec3.directionFromRotation(0, p.getYRot()).scale(40));
                var tribe = dev.primordia.neoforge.tribe.Villages.forTests(p.serverLevel(), two[0], net.minecraft.core.BlockPos.containing(ahead));
                var r = dev.primordia.neoforge.civ.war.Roamers.forTestsRaider(server, two[1].id(), tribe);
                return "the " + tribe.name() + " of " + two[0].name() + " settle 40 blocks ahead, and " + dev.primordia.neoforge.civ.war.Roamers.who(server, r).getString() + " of the enemy comes to raid them, " + r.roster().size() + " strong";
            }
            if (begin) dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, two[0].id(), two[1].id());
            else dev.primordia.neoforge.civ.war.RealmWars.forTestsPeace(server, two[0].id(), two[1].id());
            return two[0].name() + "'s side " + (begin ? "is at war with " : "has made peace with ") + two[1].name() + "'s";
        }
        if (what.equals("hideout")) {
            var way = net.minecraft.world.phys.Vec3.directionFromRotation(0, p.getYRot()).scale(25);
            return dev.primordia.neoforge.civ.war.Hideouts.forTestsNear(p, p.getX() + way.x, p.getZ() + way.z).map(h -> "robbers from " + h.name() + " settle 25 blocks ahead, " + h.roster().size() + " strong, with " + h.crates() + " stolen crates")
                    .orElse(NO + "no rival city with a neighbour is near. Go to one first");
        }
        if (what.equals("fall")) {
            var lord = dev.primordia.neoforge.civ.war.Roamers.all(server).stream().filter(o -> o.lord() && !dev.primordia.neoforge.civ.war.Roamers.leaderless(server, o)).min(Comparator.comparingDouble(o -> o.from(p.getX(), p.getZ()))).orElse(null);
            if (lord == null) return NO + "no lord is on the roads. Press Lord here first";
            String was = dev.primordia.neoforge.civ.war.Leaders.name(server, lord.city());
            return dev.primordia.neoforge.civ.war.Leaders.forTestsFall(server, lord.city()).map(heir -> was + " has fallen. " + heir.name() + " leads now" + (heir.family() ? ", of the same family" : ", no kin, and " + heir.trait().displayName))
                    .orElse(NO + "that city has no leader");
        }
        if (what.equals("townwar") || what.equals("offer")) return dev.primordia.neoforge.civ.war.TownSides.forTestsNear(p, what.equals("offer"))
                .orElse(NO + (what.equals("offer") ? "your town is not at war with the nearest city's side" : "you have no town, no city is near, or its side is at war with your town already"));
        if (what.equals("enough")) return dev.primordia.neoforge.civ.rival.Conquest.forTestsEnough(server) ? "The search is over" : NO + "no search is on, or it has found fewer than 30 cities. Wait a little";
        if (what.equals("empire")) {
            RivalCityData data = RivalCityData.get(server);
            RivalCity near = data.all().stream().filter(c -> data.conquest(c.id())).min(Comparator.comparingDouble(c -> c.distanceTo(p.getBlockX(), p.getBlockZ()))).orElse(null);
            if (near == null) return NO + "the conquest is not open. Press Open the conquest on the Towns page first";
            Town mine = RivalCities.townOf(server, p.getUUID()).orElse(null);
            if (mine != null) toCity(p, mine, near);
            return "You are before " + near.name() + ", of " + Civilizations.label(server, near);
        }
        if (what.equals("army")) return dev.primordia.neoforge.civ.war.LordArmies.forTestsNear(p).orElse(NO + "the nearest city's side is at war with nobody, or has no other lord to call. Press Go to war first");
        if (what.equals("join")) return dev.primordia.neoforge.civ.war.LordArmies.forTestsJoin(p).orElse(NO + "no army is gathering. Press Gather an army first");
        if (what.equals("siege") || what.equals("storm")) return dev.primordia.neoforge.civ.war.LordSieges.forTestsNear(p, what.equals("storm")).orElse(NO
                + (what.equals("storm") ? "no lord besieges the nearest city. Press Besiege it first" : "the nearest city can't be besieged: its side is at war with nobody, or it is that side's last"));
        if (what.equals("robbed") || what.equals("cleared")) {
            RivalCity near = RivalCityData.get(server).all().stream().filter(c -> c.dim().equals(p.level().dimension().location().toString())).min(Comparator.comparingDouble(c -> c.distanceTo(p.getBlockX(), p.getBlockZ()))).orElse(null);
            if (near == null) return NO + "no rival city is here";
            if (what.equals("robbed")) dev.primordia.neoforge.civ.rival.Safety.robbed(server, near.dim(), near.x(), near.z());
            else dev.primordia.neoforge.civ.rival.Safety.beaten(server, near.dim(), near.x(), near.z());
            return near.name() + "'s Security is " + Math.round(dev.primordia.neoforge.civ.rival.Safety.of(server, near));
        }
        if (what.equals("trouble")) {
            RivalCity near = RivalCityData.get(server).all().stream().filter(c -> !c.castle() && c.dim().equals(p.level().dimension().location().toString())).min(Comparator.comparingDouble(c -> c.distanceTo(p.getBlockX(), p.getBlockZ()))).orElse(null);
            if (near == null) return NO + "no rival city is here";
            var all = java.util.Arrays.stream(CityTroubles.Kind.values()).filter(k -> k == CityTroubles.Kind.HUNGER || k == CityTroubles.Kind.GUARDS)
                    .map(k -> new CityTroubles.Trouble(k, CityTroubles.ITSELF, k == CityTroubles.Kind.HUNGER ? "minecraft:wheat" : "minecraft:iron_ingot", k == CityTroubles.Kind.HUNGER ? 32 : CityTroubles.IRON, 2)).toList();
            dev.primordia.neoforge.civ.rival.Troubles.forTestsPut(server, near.id(), all);
            return near.name() + "'s market keeper and captain ask for help";
        }
        if (what.equals("restless") || what.equals("revolt")) {
            RivalCity near = RivalCityData.get(server).all().stream().filter(c -> c.dim().equals(p.level().dimension().location().toString()) && dev.primordia.neoforge.civ.rival.Unrest.of(server, c).isPresent())
                    .min(Comparator.comparingDouble(c -> c.distanceTo(p.getBlockX(), p.getBlockZ()))).orElse(null);
            if (near == null) return NO + "no city here is ruled from another";
            String by = RivalCityData.get(server).get(Civilizations.seat(server, near.id())).orElseThrow().name();
            if (what.equals("revolt")) {
                dev.primordia.neoforge.civ.rival.Unrest.forTestsRise(server, near.id());
                return near.name() + " has risen against " + by + " and is of " + Civilizations.label(server, RivalCityData.get(server).get(near.id()).orElseThrow()) + " now";
            }
            dev.primordia.neoforge.civ.rival.Unrest.forTestsPut(server, near.id(), dev.primordia.core.civ.rival.CityUnrest.RESTLESS + 1);
            RivalCityData.get(server).put(near.withStock(dev.primordia.core.sim.Stockpile.of(java.util.Map.of(), dev.primordia.core.sim.Stockpile.DEFAULT_CAP)));
            dev.primordia.neoforge.civ.rival.Unrest.forTestsDawn(server, near.id());
            return near.name() + " is hungry. Its loyalty to " + by + " is " + Math.round(dev.primordia.neoforge.civ.rival.Unrest.of(server, near).orElseThrow().loyalty());
        }
        if (what.equals("deserters")) return dev.primordia.neoforge.civ.war.Roamers.forTestsDesertersNear(p).map(r -> dev.primordia.neoforge.civ.war.Roamers.who(server, r).getString() + ", " + dev.primordia.neoforge.civ.war.Roamers.doing(server, r).getString() + ", " + r.roster().size() + " strong")
                .orElse(NO + "no rival city with a neighbour is near. Go to one first");
        if (what.equals("scores")) return dev.primordia.neoforge.civ.war.Roamers.forTestsScores(p).orElse(NO + "no lord is on the roads");
        if (what.equals("cart")) return dev.primordia.neoforge.civ.war.TribeCarts.forTestsNear(p).map(r -> dev.primordia.neoforge.civ.war.Roamers.who(server, r).getString() + ", " + dev.primordia.neoforge.civ.war.Roamers.doing(server, r).getString())
                .orElse(NO + "no rival city here has a tribe yet. They are looked for one city at a time, so wait a minute");
        if (what.equals("patrol")) return dev.primordia.neoforge.civ.war.Roamers.forTestsPatrolNear(p).map(r -> dev.primordia.neoforge.civ.war.Roamers.who(server, r).getString() + ", " + r.roster().size() + " strong")
                .orElse(NO + "no rival city here has troops to spare. Go to a large one first");
        return (what.equals("caravan") ? dev.primordia.neoforge.civ.war.Roamers.forTestsCaravanNear(p) : dev.primordia.neoforge.civ.war.Roamers.forTestsNear(p, what.equals("lord")))
                .map(r -> dev.primordia.neoforge.civ.war.Roamers.who(server, r).getString() + ", " + dev.primordia.neoforge.civ.war.Roamers.doing(server, r).getString() + ", " + r.roster().size() + " strong")
                .orElse(NO + "no rival city with a neighbour is within " + dev.primordia.neoforge.civ.rival.RivalCityData.get(server).rings().wide(dev.primordia.core.civ.roam.RoamRules.REACH) + " blocks. Go to one first");
    }

    public static final List<String> ROAMS = List.of("ally", "lord", "robbers", "patrol", "caravan", "cart", "scores", "war", "peace", "enemy", "siege", "storm", "fall", "army", "join", "raid", "townwar", "offer", "enough", "empire", "hideout", "robbed", "cleared", "trouble", "deserters", "restless", "revolt");

    /** A town whose leader stands in a city it has met, with nothing agreed between them. */
    private static String conquest(ServerPlayer p) {
        Town t = town(p, CitySize.TOWN);
        byDay(p.server);
        Spire.forTestsRaised(p.server, t.id(), true);
        return "You lead " + t.name() + ", and its Civilization stage is over";
    }

    private static String townWars(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN);
        byDay(server);
        RivalCity first = pair(server, t).get(0);
        RivalCity c = built(server, t, first, CitySize.TOWN).orElseThrow(() -> new Refused("the city found no ground to stand on. Try Start as a new player"));
        meet(server, t, c);
        relation(server, t, c, 0);
        toCity(p, t, c);
        return "You lead " + t.name() + " and are in " + c.name() + ", of " + Civilizations.label(server, c) + ". Nothing is agreed between you";
    }

    private static String civilization(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN);
        byDay(server);
        List<RivalCity> two = pair(server, t);
        RivalCity c = built(server, t, two.get(0), CitySize.TOWN).orElseThrow(() -> new Refused("the capital found no ground to stand on. Try Start as a new player"));
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(t.id());
        for (RivalCity x : two) {
            relation(server, t, x, 50);
            meet(server, t, x);
        }
        data.put(data.standing(c.id(), t.id(), online).withTreaty(true));
        give(p, Sieges.WAR_BANNER.get(), 1);
        toCity(p, t, c);
        return "You are in " + c.name() + ", the capital of " + Civilizations.label(server, c);
    }

    private static String siegeOrders(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN, TownBuilding.BARRACKS);
        String at = siege(p);
        dev.primordia.neoforge.civ.war.Garrisons.forTestsParty(p, t, 24);
        dev.primordia.neoforge.civ.war.Armies.of(p).ifPresent(a -> dev.primordia.neoforge.civ.war.Armies.forTestsPut(server, a.at(p.getX(), p.getZ())));
        var parts = List.of(dev.primordia.core.civ.vehicle.VehiclePart.RAM, dev.primordia.core.civ.vehicle.VehiclePart.SIEGE_TOWER);
        for (int i = 0; i < parts.size(); i++) {
            BlockPos by = p.serverLevel().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.blockPosition().offset(i == 0 ? 7 : -7, 0, 0));
            var v = dev.primordia.neoforge.civ.vehicle.Vehicles.spawn(p.serverLevel(), by, dev.primordia.core.civ.vehicle.VehicleDesign.of(i == 0 ? "Ram" : "Siege Tower",
                    dev.primordia.core.civ.vehicle.VehiclePart.WAGON, List.of(dev.primordia.core.civ.vehicle.VehiclePart.WHEELS, parts.get(i)), dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT), t.id(), 0);
            Sieges.inParty(p.serverLevel(), v);
        }
        return at + ". Your troops, a ram and a siege tower are with you";
    }

    private static String siege(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN);
        byDay(server);
        Optional<Sieges.Siege> on = mySiege(server, t);
        if (on.isPresent()) {
            to(p, Towns.levelOf(server, t), on.get().banner.offset(0, 0, -2));
            return "Your siege is still on. You are back at its banner";
        }
        RivalCity c = city(server, t, false, CitySize.TOWN);
        ServerLevel level = Towns.levelOf(server, t);
        // Outside whichever gate has dry ground before it.
        List<BlockPos> before = Sieges.forTestsBefore(server, c, CAMP), behind = Sieges.forTestsBefore(server, c, CAMP + 3);
        for (int i = 0; i < before.size(); i++) {
            BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, before.get(i));
            if (!level.getFluidState(at.below()).isEmpty()) continue;
            to(p, level, behind.get(i).atY(at.getY()));
            level.setBlockAndUpdate(at, Sieges.WAR_BANNER.get().defaultBlockState());
            if (!Sieges.declare(p, at, !dev.primordia.neoforge.clock.WorldClock.isNight(server))) {
                level.removeBlock(at, false);
                throw new Refused("the siege could not be declared (see the message above your hotbar)");
            }
            friends(p, 3);
            give(p, Primordia.BONE_WHISTLE.get(), 1);
            return "Your War Banner stands before " + c.name() + ". Use it to run the camp";
        }
        throw new Refused(c.name() + " has water before all its gates");
    }

    public static final String NO_CAVERN = "no ground near takes a city in the caves. Try Start as a new player";

    /** The city of the caves, seen from the gatehouse over it. */
    private static String lowCity(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN);
        byDay(server);
        ServerLevel level = Towns.levelOf(server, t);
        RivalCity c = dev.primordia.neoforge.civ.rival.LowCities.buildNow(level, dev.primordia.core.dwell.Dwelling.UNDERGROUND, Towns.hallOf(t))
                .orElseThrow(() -> new Refused(NO_CAVERN));
        relation(server, t, c, 50);
        if (!TradeRoutes.isOpen(server, c.id(), t.id())) {
            Optional<String> no = TradeRoutes.open(server, c, t);
            if (no.isPresent()) throw new Refused(no.get());
        }
        to(p, level, dev.primordia.neoforge.civ.rival.LowCities.landing(level, c));
        p.setYRot(180);
        give(p, net.minecraft.world.item.Items.WHEAT, 4 * TradeRoute.CRATE);
        return c.name() + " lies under you, with a trade route to your town. Its stair goes down through the gatehouse before you, and its gatekeeper stands behind you";
    }

    /** A castle of the nearest free city's lord, seen from before its gate, where a War Banner may be planted. */
    private static String castle(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN);
        byDay(server);
        RivalCityData data = RivalCityData.get(server);
        ServerLevel level = Towns.levelOf(server, t);
        RivalCity lord = city(server, t, false, CitySize.TOWN);
        Optional<RivalCity> one = dev.primordia.neoforge.civ.rival.Castles.of(server, lord.id()).stream().findFirst();
        if (one.isEmpty()) one = dev.primordia.neoforge.civ.rival.Castles.forTestsFound(level, lord);
        RivalCity c = one.flatMap(x -> RivalCityWorld.buildNow(level, x.id())).orElseThrow(() -> new Refused("no ground near " + lord.name() + " takes a castle. Try Start as a new player"));
        int out = dev.primordia.core.civ.CastlePlan.RING + CAMP;
        BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(c.x(), 0, c.z() + out));
        to(p, level, at);
        p.setYRot(180);
        friends(p, 3);
        give(p, Sieges.WAR_BANNER.get().asItem(), 1);
        return c.name() + " stands before you. Its lord rules " + lord.name();
    }

    private static String dawnRaid(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN, TownBuilding.BARRACKS);
        TownSavedData data = TownSavedData.get(server);
        data.buildings(t.id()).stream().filter(b -> b.kind() == TownBuilding.BARRACKS && b.level() < 2).toList().forEach(b -> data.putBuilding(t.id(), b.finished(2)));
        byDay(server);
        RivalCity c = city(server, t, false, CitySize.VILLAGE);
        meet(server, t, c);
        toHall(p, t);
        for (int i = 0; i < 3; i++) dev.primordia.neoforge.civ.war.Garrisons.forTestsFill(server, t);
        return ready(p, t) + ". Raid " + c.name() + " from your Atlas";
    }

    private static String cityTaken(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN, TownBuilding.BARRACKS);
        byDay(server);
        mySiege(server, t).ifPresent(s -> Sieges.forTestsForget(server, s.city));
        RivalCity c = city(server, t, false, CitySize.TOWN);
        dev.primordia.neoforge.civ.war.Garrisons.forTestsCaptives(p, t, c); // a party of 16
        toCity(p, t, c);
        Sieges.forTestsDeclared(server, c.id(), t.id(), Towns.levelOf(server, t).dimension().location().toString(), p.blockPosition());
        Sieges.forTestsWin(Towns.levelOf(server, t), c.id());
        return c.name() + " is yours. Say what becomes of it";
    }

    private static Optional<Sieges.Siege> mySiege(MinecraftServer server, Town t) {
        for (Sieges.Siege s : Sieges.Data.get(server).all()) if (s.town.equals(t.id())) return Optional.of(s);
        return Optional.empty();
    }

    private static String party(ServerPlayer p) {
        Town t = town(p, CitySize.TOWN, TownBuilding.BARRACKS);
        dev.primordia.neoforge.civ.war.Garrisons.forTestsFill(p.server, t);
        toHall(p, t);
        return ready(p, t) + ". A dozen troops are in its garrison";
    }

    private static String captives(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN, TownBuilding.BARRACKS);
        TownSavedData data = TownSavedData.get(server);
        data.buildings(t.id()).stream().filter(b -> b.kind() == TownBuilding.BARRACKS && b.level() < 2).toList().forEach(b -> data.putBuilding(t.id(), b.finished(2)));
        byDay(server);
        RivalCity c = city(server, t, true, CitySize.CITY);
        toHall(p, t);
        dev.primordia.neoforge.civ.war.Garrisons.forTestsCaptives(p, t, c);
        return ready(p, t) + ". You have 6 captives from " + c.name() + " with you, and 4 are in the Jail";
    }

    private static String loot(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN, TownBuilding.BARRACKS);
        byDay(server);
        RivalCity c = city(server, t, false, CitySize.VILLAGE);
        toHall(p, t);
        dev.primordia.neoforge.civ.war.Garrisons.forTestsParty(p, t, 16);
        ServerLevel level = Towns.levelOf(server, t);
        int out = 110;
        BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(t.hall().x() + out, 0, t.hall().z()));
        to(p, level, at);
        dev.primordia.neoforge.civ.war.Armies.of(p).ifPresent(a -> dev.primordia.neoforge.civ.war.Armies.forTestsPut(server, a.at(at.getX(), at.getZ())));
        dev.primordia.neoforge.civ.war.RivalArmies.forTestsSend(server, c.id(), t.id(), at.getX() + 30, at.getZ());
        return "An army of " + c.name() + " is 30 blocks east of you";
    }

    private static String hideouts(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN, TownBuilding.BARRACKS);
        byDay(server);
        // Robbers live by a road between two cities that stand in the world.
        // Which cities those are is chance: where one finds no ground to stand on, the next two are tried.
        pair(server, t, two -> two.stream().allMatch(c -> {
            meet(server, t, c);
            return built(server, t, c, CitySize.TOWN).isPresent();
        }));
        toHall(p, t);
        dev.primordia.neoforge.civ.war.Garrisons.forTestsParty(p, t, 16);
        ServerLevel level = Towns.levelOf(server, t);
        BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(t.hall().x() + 110, 0, t.hall().z()));
        to(p, level, at);
        dev.primordia.neoforge.civ.war.Armies.of(p).ifPresent(a -> dev.primordia.neoforge.civ.war.Armies.forTestsPut(server, a.at(at.getX(), at.getZ())));
        return dev.primordia.neoforge.civ.war.Hideouts.forTestsNear(p, at.getX() + 25, at.getZ()).map(h -> "Robbers from " + h.name() + " hide 25 blocks east of you")
                .orElseThrow(() -> new Refused("no two cities near enough have a road to rob. Try Start as a new player"));
    }

    private static String heroes(ServerPlayer p) {
        Town t = town(p, CitySize.TOWN);
        toHall(p, t);
        if (dev.primordia.neoforge.civ.hero.Heroes.owned(p.server, p.getUUID()).isEmpty()) {
            String made = dev.primordia.neoforge.civ.hero.HeroTools.make(p);
            if (made.startsWith(dev.primordia.neoforge.voyage.SpaceTests.NO)) return made;
        }
        dev.primordia.neoforge.civ.hero.HeroTools.skill(p, dev.primordia.core.skill.Skill.LEADING, 150);
        dev.primordia.neoforge.tribe.Tribes.migrant(p.server, t.id());
        return ready(p, t) + ". A hero is beside you, and your kin are under People";
    }

    private static String recruits(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = town(p, CitySize.TOWN);
        byDay(server);
        RivalCity c = city(server, t, true, CitySize.CITY);
        relation(server, t, c, 50);
        Money.earnFund(server, t.id(), MONEY, MoneyRules.DEBUG);
        toCity(p, t, c);
        return "You are in " + c.name() + ". Its governor stands by its Hall";
    }

    private static String raid(ServerPlayer p) {
        Town t = town(p, CitySize.TOWN, TownBuilding.BARRACKS, TownBuilding.WATCHTOWER);
        dev.primordia.neoforge.civ.war.Garrisons.forTestsFill(p.server, t);
        toHall(p, t);
        give(p, Primordia.BONE_WHISTLE.get(), 1);
        return dev.primordia.neoforge.debug.TestTools.raid(p, "town");
    }

    /** Ends the siege the player's town has on, for {@code test clear}. */
    public static void clear(ServerPlayer p) {
        Towns.ledBy(p).flatMap(t -> mySiege(p.server, t)).ifPresent(s -> Sieges.forTestsForget(p.server, s.city));
        dev.primordia.neoforge.civ.war.Roamers.forTestsClear(p.server);
        dev.primordia.neoforge.civ.war.Hideouts.forTestsClear(p.server);
    }

    // ---- shortcuts -----------------------------------------------------------------------------------------------------

    public static final List<String> PLACES = List.of("hall", "city", "sister", "market", "banner", "valley", "ship", "empire", "hq_station", "hq_city"), ACTS = List.of("stock", "arrive", "atlas", "war_map", "camp", "good_name", "bad_name");
    public static final List<String> SIZES = CitySize.TOWNS.stream().map(s -> s.name().toLowerCase(java.util.Locale.ROOT)).toList();

    public static String go(ServerPlayer p, String where) {
        if (!PLACES.contains(where)) return NO + "use one of " + String.join(", ", PLACES);
        if (where.equals("ship")) return SpaceTests.toShip(p);
        if (where.equals("empire")) return SpaceTests.hail(p);
        if (where.startsWith("hq_")) return SpaceTests.headquarters(p, dev.primordia.core.voyage.headquarters.HqKind.Form.valueOf(where.substring(3).toUpperCase(java.util.Locale.ROOT)));
        if (where.equals("valley")) { // no town needed
            ServerLevel home = p.server.overworld();
            var f = dev.primordia.neoforge.start.StartWorld.valley(home);
            if (f.isEmpty()) return NO + "this world has no start valley. A new world has one, if the startValley setting is on";
            home.setDayTime(home.getDayTime() / 24_000 * 24_000 + dev.primordia.core.start.StartGround.BEGINS);
            dev.primordia.neoforge.start.StartWorld.stand(p, home, f.get());
            return "On the ledge this world began on, before dawn";
        }
        Optional<String> no = need(p, Stage.CIVILIZATION);
        if (no.isPresent()) return no.get();
        Optional<Town> t = Towns.ledBy(p);
        ServerLevel level = Towns.levelOf(p.server, t.get());
        if (level == null) return NO + "your town's world isn't open";
        try {
            switch (where) {
                case "hall" -> {
                    toHall(p, t.get());
                    return "At your Town Hall";
                }
                case "city" -> {
                    RivalCity c = city(p.server, t.get(), true, CitySize.VILLAGE);
                    toCity(p, t.get(), c);
                    return "In " + c.name();
                }
                case "sister" -> {
                    RivalCity c = built(p.server, t.get(), pair(p.server, t.get()).get(1), CitySize.TOWN).orElseThrow(() -> new Refused("that city found no ground to stand on"));
                    toCity(p, t.get(), c);
                    return "In " + c.name() + ", under the ruler of " + Civilizations.label(p.server, c);
                }
                case "market" -> {
                    // The nearest city but the one the player stands in.
                    RivalCity c = near(p.server, t.get(), true, 0);
                    for (int i = 1; c.distanceTo(p.getBlockX(), p.getBlockZ()) < 200; i++) c = near(p.server, t.get(), true, i);
                    relation(p.server, t.get(), c, 50);
                    c = built(p.server, t.get(), c, CitySize.TOWN).orElseThrow(() -> new Refused("that city found no ground to stand on"));
                    toCity(p, t.get(), c);
                    return "In " + c.name() + ". Use its market keeper";
                }
                case "banner" -> {
                    Optional<Sieges.Siege> s = mySiege(p.server, t.get());
                    if (s.isEmpty()) return NO + "your town besieges no city";
                    to(p, level, s.get().banner.offset(0, 0, -2));
                    return "At your War Banner";
                }
                default -> {
                    return NO + "use one of " + String.join(", ", PLACES);
                }
            }
        } catch (Refused r) {
            return r.getMessage();
        }
    }

    /** Brings the player's town, or a new one, to a size. */
    public static String size(ServerPlayer p, String size) {
        int i = SIZES.indexOf(size);
        if (i < 0) return NO + "use one of " + String.join(", ", SIZES);
        CitySize want = CitySize.TOWNS.get(i);
        try {
            return want == CitySize.CAPITAL ? capital(p) : want == CitySize.GREAT_CITY ? greatCity(p) : hall(p, town(p, want));
        } catch (Refused r) {
            return r.getMessage();
        }
    }

    public static String act(ServerPlayer p, String what) {
        Optional<Town> led = Towns.ledBy(p);
        if (led.isEmpty()) return NO_TOWN;
        MinecraftServer server = p.server;
        Town t = led.get();
        switch (what) {
            case "stock" -> {
                stock(server, t);
                return "The stores of " + t.name() + " are full";
            }
            case "arrive" -> {
                ServerLevel level = Towns.levelOf(server, t);
                if (level == null) return NO + "your town's world isn't open";
                load(level, Towns.hallOf(t), CityPlan.edge(Towns.size(server, t).rings) + 16);
                if (Townsfolk.of(server, t.id()).waiting().isEmpty()) Arrivals.expect(server, t, Optional.empty(), Arrivals.expected(server, t));
                int came = Arrivals.tick(server, t);
                return came == 0 ? NO + "nobody comes: the town needs an empty House, food and a fair mood" : came + " citizens moved in";
            }
            case "good_name", "bad_name" -> {
                int way = what.equals("good_name") ? 1 : -1;
                java.util.Map<dev.primordia.core.civ.rival.TownName.Side, Integer> points = new java.util.EnumMap<>(dev.primordia.core.civ.rival.TownName.Side.class);
                for (var s : dev.primordia.core.civ.rival.TownName.Side.values()) points.put(s, way * (s == dev.primordia.core.civ.rival.TownName.Side.MERCY || s == dev.primordia.core.civ.rival.TownName.Side.FAITH ? 80 : 40));
                dev.primordia.neoforge.civ.rival.TownNames.forTestsPut(server, t.id(), new dev.primordia.core.civ.rival.TownName(points, java.util.Map.of()));
                return "People call " + t.name() + " " + dev.primordia.neoforge.civ.rival.TownNames.known(server, t.id());
            }
            case "war_map" -> {
                Atlas.open(p, true);
                return "";
            }
            case "atlas" -> {
                Atlas.open(p);
                return "";
            }
            case "camp" -> {
                Optional<Sieges.Siege> s = mySiege(server, t);
                if (s.isEmpty()) return NO + "your town besieges no city";
                Storm.forTestsCamped(server, s.get().city, 20 * 60 * 60);
                dev.primordia.neoforge.civ.war.SiegeCamp.forTestsFinish(Towns.levelOf(server, t), s.get().city);
                return "Everything at the camp is ready. Sound the assault at the banner";
            }
            default -> {
                return NO + "use one of " + String.join(", ", ACTS);
            }
        }
    }
}
