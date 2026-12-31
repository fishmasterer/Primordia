package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.WorldGifts;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.voyage.Badges;
import dev.primordia.core.voyage.Badges.Badge;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.civ.CivTests;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import dev.primordia.neoforge.voyage.headquarters.Stations;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.voyage.space.Warps;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The Space stage's half of the Test menu ({@code debug.TestTools}): going to any star or planet, badges and ranks,
 * wars on demand, and forgetting all of it. Ops only. Every method answers with what happened, in plain English;
 * one starting with {@link #NO} is a refusal.
 */
public final class SpaceTests {
    private SpaceTests() {}

    public static final String NO = "Can't: ";

    public static int ready(ServerPlayer p) {
        return Voids.ready(p);
    }

    // ---- systems to try -----------------------------------------------------------------------------------------

    /** The setups by the id of their guide in {@code core.debug.TestGuides}. Empty for an id that has none here. */
    public static Optional<String> setUp(ServerPlayer p, String id) {
        return Optional.ofNullable(switch (id) {
            case "first_flights", "shipyard", "corsairs" -> toShip(p);
            case "ship_inside" -> {
                String said = toShip(p);
                if (!said.startsWith(NO)) {
                    give(p, Items.CHEST, 1);
                    give(p, Items.TORCH, 1);
                }
                yield said;
            }
            case "warps" -> {
                String said = toShip(p);
                if (!said.startsWith(NO)) for (String c : List.of("space unlock", "space galaxy reveal 60")) command(p, c);
                yield said;
            }
            case "planet" -> onHush(p);
            case "colony" -> {
                String said = onHush(p);
                if (!said.startsWith(NO)) give(p, Outposts.KIT.get(), 1);
                yield said;
            }
            case "empires" -> {
                String said = toShip(p);
                yield said.startsWith(NO) ? said : hail(p);
            }
            default -> id.startsWith(WORLD) ? onWorld(p, WorldGifts.valueOf(id.substring(WORLD.length()).toUpperCase(java.util.Locale.ROOT))) : null;
        });
    }

    /** What the ids of the guides to each kind of world start with ({@link WorldGifts}). */
    public static final String WORLD = "world_", SHUT = " isn't open";

    /** To a planet of this kind, beside a colony there, with what it takes to try its gift and its hardship. */
    private static String onWorld(ServerPlayer p, WorldGifts w) {
        String said = toShip(p);
        if (said.startsWith(NO)) return said;
        if (!w.mineral.story.isEmpty()) {
            if (Voids.tp(p, "primordia:" + w.mineral.story) != 1) return NO + "a planet of this kind" + SHUT;
        } else {
            String on = NO + "a planet of this kind" + SHUT;
            search:
            for (Star star : near(p, 60)) for (int i = 0; i < dev.primordia.core.galaxy.StarSystem.of(star).worlds().size(); i++) {
                if (Landings.recipe(p.server, StarPlanets.id(star.address(), i).dimension()).filter(r -> r.kind().equals(w.mineral.world)).isEmpty()) continue;
                on = land(p, star, i + 1);
                break search;
            }
            if (on.startsWith(NO)) return NO + "a planet of this kind" + SHUT;
        }
        if (p.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.TURTLE_HELMET));
        boolean stands = colony(p);
        if (!stands) give(p, Outposts.KIT.get(), 1);
        climate(p, 0);
        for (ItemStack s : things(w)) give(p, s);
        if (w == WorldGifts.HIGHLANDS) for (int i = 0; i < 2; i++)
            net.minecraft.world.entity.EntityType.COW.spawn(p.serverLevel(), p.blockPosition().offset(2, 0, i), net.minecraft.world.entity.MobSpawnType.COMMAND);
        return "You are on " + Planets.at(p.level()).map(Planet::name).orElse("a planet") + (stands ? ", beside your colony" : ". Use the Outpost Kit first");
    }

    /** Stands the player by their colony on this planet, founding one on the first ground round about that takes it. */
    private static boolean colony(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Optional<String> planet = Planets.entryAt(level).map(Map.Entry::getKey);
        var town = Voyage.town(p);
        if (planet.isEmpty() || town.isEmpty()) return false;
        var had = Voyage.Data.get(p.server).outposts(town.get().id()).values().stream().filter(o -> o.planet().equals(planet.get())).findFirst();
        if (had.isPresent()) {
            stand(p, level, new BlockPos(had.get().x() + 3, 0, had.get().z() + 3));
            return true;
        }
        BlockPos from = p.blockPosition();
        for (int r = 0; r <= 48; r += 8) for (int x = -r; x <= r; x += 8) for (int z = -r; z <= r; z += 8) {
            if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
            BlockPos at = from.offset(x, 0, z);
            level.getChunk(at);
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
            if (!level.getFluidState(top.below()).isEmpty() || Outposts.found(p, level, top).isPresent()) continue;
            stand(p, level, top.offset(3, 0, 3));
            return true;
        }
        return false;
    }

    private static List<ItemStack> things(WorldGifts w) {
        ItemStack water = net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.WATER);
        return switch (w) {
            case MOON -> List.of(of(Items.BUDDING_AMETHYST, 4), of(Items.FURNACE, 1), of(Items.COAL, 8), of(Items.RAW_IRON, 16));
            case VOLCANO -> List.of(of(Items.MAGMA_BLOCK, 4), of(Items.FURNACE, 1), of(Items.RAW_IRON, 16), of(Items.WATER_BUCKET, 1));
            case DUNES -> List.of(of(Items.SAND, 32), of(Items.CLAY, 16), of(Items.IRON_HOE, 1), of(Items.DIRT, 16), of(Items.WATER_BUCKET, 1));
            case ISLANDS -> List.of(of(Items.BRAIN_CORAL_BLOCK, 4), of(Items.KELP, 8), of(Items.BONE_MEAL, 64), of(Items.WHEAT_SEEDS, 16), of(Items.IRON_HOE, 1), of(Items.DIRT, 16));
            case MESA -> List.of(of(Items.TNT, 8), of(Items.FLINT_AND_STEEL, 1), of(Items.IRON_SHOVEL, 1), of(Items.IRON_PICKAXE, 1), of(Items.OAK_SAPLING, 8), of(Items.BONE_MEAL, 64), of(Items.DIRT, 16));
            case KARST -> List.of(of(Items.WHEAT_SEEDS, 32), of(Items.BONE_MEAL, 64), of(Items.IRON_HOE, 1), of(Items.IRON_SHOVEL, 1), of(Items.DIRT, 32), of(Items.FURNACE, 1), of(Items.COAL, 8), of(Items.RAW_IRON, 16));
            case ICE -> List.of(of(Items.ICE, 16), of(Items.WATER_BUCKET, 1), of(Items.PISTON, 2), of(Items.LEVER, 2), of(Items.WHEAT_SEEDS, 16), of(Items.IRON_HOE, 1), of(Items.DIRT, 16));
            case HIGHLANDS -> List.of(of(Items.BREWING_STAND, 1), water, water.copy(), water.copy(), of(Items.NETHER_WART, 8), of(Items.WHEAT, 16));
        };
    }

    private static ItemStack of(ItemLike item, int n) {
        return new ItemStack(item, n);
    }

    /** Puts these in the pack: a stack that doesn't fit falls at the player's feet. */
    private static void give(ServerPlayer p, ItemStack s) {
        p.getInventory().placeItemBackInInventory(s);
    }

    private static void give(ServerPlayer p, ItemLike item, int n) {
        if (p.getInventory().countItem(item.asItem()) < n) p.getInventory().placeItemBackInInventory(new ItemStack(item, n));
    }

    private static void command(ServerPlayer p, String command) {
        p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(2).withSuppressedOutput(), "primordia " + command);
    }

    /** To the player's ship on its pad, with a full tank. Without a town, a pad or a ship they get those first. */
    public static String toShip(ServerPlayer p) {
        goHome(p);
        Optional<String> no = Voyage.town(p).isPresent() ? Optional.empty() : CivTests.need(p, Stage.CIVILIZATION);
        if (no.isPresent()) return no.get();
        Town town = Voyage.town(p).orElseThrow();
        ServerLevel level = Jumps.level(p.server, town.hall().dim());
        if (level == null) return NO + "your town's world isn't open";
        BlockPos near = Voyage.Data.get(p.server).pad(town.id()).map(Voyage.Site::pos).orElse(Towns.hallOf(town).offset(0, 0, 3));
        stand(p, level, near);
        if (ready(p) != 1) return NO + "there is no room for a Launch Pad in " + town.name() + ". Try Start as a new player";
        BlockPos pad = Voyage.Data.get(p.server).pad(town.id()).orElseThrow().pos();
        if (Voyage.forTestsBodyOrRemake(p, level, pad.above()).distanceToSqr(pad.getCenter()) > 64) Voyage.forTestsRecall(p, level, pad);
        stand(p, level, pad.offset(0, 0, 7));
        p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, pad.above(2).getCenter());
        return "Your ship is in front of you with a full tank";
    }

    private static void stand(ServerPlayer p, ServerLevel level, BlockPos at) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) level.getChunk((at.getX() >> 4) + x, (at.getZ() >> 4) + z);
        BlockPos g = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
        p.stopRiding();
        p.teleportTo(level, g.getX() + 0.5, g.getY(), g.getZ() + 0.5, p.getYRot(), 0);
    }

    /** On foot on Hush, dressed for its air. The ship stays at home. */
    private static String onHush(ServerPlayer p) {
        String said = toShip(p);
        if (said.startsWith(NO)) return said;
        if (Voids.tp(p, "primordia:hush") != 1) return NO + "Hush isn't open";
        if (p.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.TURTLE_HELMET));
        else give(p, Items.TURTLE_HELMET, 1);
        give(p, Voyage.SURVEY_LENS.get(), 1);
        return "You are on Hush";
    }

    /** The first empire on the line, from anywhere. */
    public static String hail(ServerPlayer p) {
        if (Voyage.town(p).isEmpty() || !PlanetLife.tools(p)) {
            String said = toShip(p);
            if (said.startsWith(NO)) return said;
        }
        var realm = EmpireRealms.realms(p.server).values().stream().findFirst();
        if (realm.isEmpty()) return NO + "this galaxy has no empire with a home star";
        Empires.open(p, dev.primordia.core.galaxy.EmpireLand.STAR + realm.get().home());
        return "An empire answers your hail";
    }

    /** The headquarters of the nearest empire that has a station, or a city, with the player at the helm of their ship and friends with it. */
    public static String headquarters(ServerPlayer p, HqKind.Form form) {
        MinecraftServer server = p.server;
        if (!Deep.on()) return NO + "space flight is turned off in the server config";
        if (Jumps.piloting(p).isEmpty()) {
            String said = toShip(p);
            if (said.startsWith(NO)) return said;
            var ship = Voyage.forTestsBody(p).orElseThrow();
            p.teleportTo(ship.getX(), ship.getY(), ship.getZ());
            if (!p.startRiding(ship, true) || Jumps.piloting(p).isEmpty()) return NO + "you couldn't take the helm of your ship";
        }
        Optional<Town> town = Voyage.town(p);
        if (town.isEmpty()) return NO + "you need a town first (Jump to a stage, Space)";
        Star from = Galaxies.at(p);
        var realm = EmpireRealms.realms(server).entrySet().stream().filter(e -> HqVisits.has(server, e.getValue().home(), e.getKey()) && HqVisits.form(server, e.getValue().home(), e.getKey()).filter(form::equals).isPresent())
                .min(Comparator.comparingDouble(e -> Galaxies.galaxy(server).star(e.getValue().home()).orElseThrow().distance(from)));
        if (realm.isEmpty()) return NO + "no empire here has its headquarters in a " + form.name().toLowerCase(java.util.Locale.ROOT);
        String id = realm.get().getKey(), name = Empires.get(id).map(Empire::name).orElse(id);
        Star star = Galaxies.galaxy(server).star(realm.get().getValue().home()).orElseThrow();
        if (form == HqKind.Form.STATION) {
            BlockPos at = Stations.of(server, star.address()).map(Stations.Station::at).orElseGet(() -> Stations.forTestsSites(server, star).getFirst());
            // Off its east side, where its berths are, looking at it.
            if (!Warps.forTestsGo(p, star, new double[]{at.getX() + HqPlan.STATION.x1() + 70, at.getY(), at.getZ(), 90})) return NO + "the ship couldn't go there";
        } else {
            var opened = Landings.open(p, star.address(), dev.primordia.core.galaxy.EmpireLand.raisedPlanet(star));
            if (!(opened.level() instanceof dev.primordia.neoforge.worldgen.PlanetLevel level)) return NO + "its planet won't open (" + opened.refusal() + "). Go home and wait a minute";
            var city = dev.primordia.neoforge.voyage.people.PlanetPeoples.forTestsOf(level).flatMap(x -> x.cities()).map(c -> c.cities().getFirst()).orElse(null);
            if (city == null) return NO + "there is no city on its planet";
            var ship = Jumps.piloting(p).orElseThrow();
            ship.setYRot(180);
            if (!Jumps.jump(p, HqVisits.world(server, star.address()), true, new BlockPos(city.x(), 0, city.z() + HqPlan.CITY.z1() + 40))) return NO + "the ship couldn't go there (see the message above)";
            Galaxies.chartStar(p, List.of(), star);
        }
        Relation r = Empires.relation(server, town.get().id(), id);
        Relations.restore(server, Side.town(town.get().id()), Empire.side(id), new Relation(Math.max(50, r.meter()), r.stance() == Stance.WAR ? Stance.NEUTRAL : r.stance(), 0, r.giftDay(), r.giftsToday()));
        return "Headquarters of " + name + ", at " + star.name() + ". It is built as you come near. " + (form == HqKind.Form.STATION ? "Hold still by a berth, then dock" : "Land on the field before its gate, then walk in");
    }

    // ---- going places -------------------------------------------------------------------------------------------

    /** A star by its number or its name. */
    public static Optional<Star> star(MinecraftServer server, String what) {
        Galaxy g = Galaxies.galaxy(server);
        String s = what.trim();
        if (s.matches("\\d{1,6}")) return g.star(Integer.parseInt(s));
        return g.stars().stream().filter(x -> x.name().equalsIgnoreCase(s)).findFirst();
    }

    /** The stars nearest a player that have generated planets, nearest first. */
    public static List<Star> near(ServerPlayer p, int n) {
        Star at = Galaxies.at(p);
        return Galaxies.galaxy(p.server).stars().stream().filter(s -> !dev.primordia.core.galaxy.StarSystem.of(s).worlds().isEmpty())
                .sorted(Comparator.comparingDouble(s -> s.distance(at))).limit(n).toList();
    }

    /** The planets written by hand, by id. */
    public static Map<String, String> planets() {
        Map<String, String> out = new LinkedHashMap<>();
        new TreeMap<>(Planets.all()).forEach((id, planet) -> { if (planet.reachable()) out.put(id, planet.name()); });
        return out;
    }

    /** Lands on a star's planet, counting from 1: with the ship if the player pilots it, else on foot. */
    public static String land(ServerPlayer p, Star star, int number) {
        int worlds = dev.primordia.core.galaxy.StarSystem.of(star).worlds().size(), index = number - 1;
        if (worlds == 0) return NO + star.name() + " has no generated planets";
        if (number < 1 || number > worlds) return NO + star.name() + " has planets 1 to " + worlds;
        PlanetId id = StarPlanets.id(star.address(), index);
        String name = StarPlanets.name(star, index);
        dev.primordia.neoforge.voyage.space.Grounds.Opened opened = Landings.open(p, star.address(), index);
        if (opened.level() == null) return NO + name + " won't open (" + opened.refusal() + "). Too many planets may be open: go home and wait a minute";
        if (Jumps.piloting(p).isPresent())
            return Jumps.jump(p, id.dimension(), true) ? "Flew to " + name : NO + "the ship couldn't go there (see the message above)";
        ServerLevel to = opened.level();
        List<Integer> zone = Planets.at(to).map(Planet::zones).filter(z -> !z.isEmpty()).map(z -> z.get(0)).orElse(List.of(0, 0));
        to.getChunk(zone.get(0) >> 4, zone.get(1) >> 4);
        BlockPos g = to.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(zone.get(0), 0, zone.get(1)));
        p.teleportTo(to, g.getX() + 0.5, g.getY() + 1, g.getZ() + 0.5, p.getYRot(), p.getXRot());
        return "On " + name + ", on foot. Pilot your ship first to bring it along";
    }

    /** Takes the ship a player pilots to a star, in space. */
    public static String orbit(ServerPlayer p, Star star) {
        if (!Deep.on()) return NO + "space flight is turned off in the server config";
        if (Jumps.piloting(p).isEmpty()) return NO + "pilot your ship first (Go somewhere, My ship, then step into it)";
        return Warps.forTestsGo(p, star) ? "At " + star.name() : NO + "the ship couldn't go there";
    }

    /** Brings the planet a player is on to a level, 0 to 3. */
    public static String climate(ServerPlayer p, int level) {
        var here = Planets.entryAt(p.level());
        if (here.isEmpty()) return NO + "you are not on a planet";
        Climates.forTestsLevel(p.server, here.get().getKey(), level);
        return here.get().getValue().name() + " is now " + Climates.stage(p.server, here.get().getKey()).title + " (level " + level + ")";
    }

    // ---- badges and ranks ---------------------------------------------------------------------------------------

    /** Counts enough toward a badge for this tier, so it is earned and paid the normal way. {@code all} for every badge. */
    public static String badge(ServerPlayer p, String id, int tier) {
        List<Badge> some = id.equals("all") ? Badges.ALL : Badges.get(id).map(List::of).orElse(List.of());
        if (some.isEmpty()) return NO + "no badge called " + id;
        Deeds.Row r = Deeds.Data.get(p.server).of(p.getUUID());
        for (Badge b : some) {
            if (b.id().equals(Badges.ALL_ROUND)) continue; // counted from the others
            int need = b.tiers().get(tier - 1);
            if (b.distinct()) {
                var had = r.subjects.computeIfAbsent(b.id(), k -> new LinkedHashSet<>());
                for (int i = 0; had.size() < need; i++) had.add("test|" + i);
            } else r.sums.merge(b.id(), need, Math::max);
        }
        Deeds.Data.get(p.server).setDirty();
        Deeds.forTestsCatchUp(p);
        Deeds.send(p);
        return id.equals("all") ? "Every badge is at tier " + tier + " or better. Rank " + Deeds.rank(p)
                : id.equals(Badges.ALL_ROUND) ? "The all_round badge counts your other badges: earn those" : "Badge " + id + " is at tier " + tier + " or better. Rank " + Deeds.rank(p);
    }

    /** Raises a player to a rank. */
    public static String rank(ServerPlayer p, int rank) {
        if (Deeds.rank(p) > rank) return NO + "you are rank " + Deeds.rank(p) + " already, and ranks only go up. Start over to lower it";
        Deeds.forTestsRank(p, rank);
        Deeds.Data.get(p.server).setDirty();
        Deeds.send(p);
        return "Rank " + Deeds.rank(p);
    }

    // ---- empires ------------------------------------------------------------------------------------------------

    /** Empires that can send ships and war parties, by id. */
    public static Map<String, String> empires(MinecraftServer server) {
        Map<String, String> out = new LinkedHashMap<>();
        EmpireRealms.everyone(server).forEach((id, e) -> out.put(id, e.name()));
        return out;
    }

    /** Goes to war with an empire, and its war party attacks now. */
    public static String war(ServerPlayer p, String id) {
        Optional<Empire> e = Empires.get(id);
        if (e.isEmpty()) return NO + "no empire called " + id;
        if (Voyage.town(p).isEmpty()) {
            Optional<String> no = CivTests.need(p, Stage.CIVILIZATION);
            if (no.isPresent()) return no.get();
        }
        Optional<Town> t = Voyage.town(p);
        Relation r = Empires.relation(p.server, t.get().id(), id);
        Relations.restore(p.server, Side.town(t.get().id()), Empire.side(id), new Relation(r.meter(), Stance.WAR, 0, r.giftDay(), r.giftsToday()));
        String planet = Planets.entryAt(p.level()).map(Map.Entry::getKey).orElse("home");
        return Empires.forTestsMuster(p, p.serverLevel(), id, planet, false, p.blockPosition()).isPresent()
                ? "Your town is at war with " + e.get().name() + " and its war party is here" : NO + "no war party could form here";
    }

    // ---- cleaning up --------------------------------------------------------------------------------------------

    /** Sends Corsairs near a player and every war party away. How many went. */
    public static int clear(ServerPlayer p) {
        int n = Empires.callOff();
        for (var c : p.serverLevel().getEntitiesOfClass(Voids.CorsairEntity.class, p.getBoundingBox().inflate(256))) {
            c.discard();
            n++;
        }
        return n;
    }

    /** Off any planet, and out of the Deep. */
    public static void goHome(ServerPlayer p) {
        p.stopRiding();
        if (Deep.is(p.level()) || Planets.entryAt(p.level()).isPresent()) Planets.sendHome(p);
    }

    /** Forgets a player's Space stage: ship, badges, philosophy, finds and charted stars, and their town's too if they lead one. */
    public static void forget(ServerPlayer p, Optional<Town> led) {
        MinecraftServer server = p.server;
        java.util.UUID me = p.getUUID(), town = led.map(Town::id).orElse(me); // with no town of their own, only their own things go
        Voyage.forTestsBody(p).ifPresent(net.minecraft.world.entity.Entity::discard);
        Outposts.forTestsForget(server, town);
        EmpireRealms.realms(server).keySet().stream().findFirst().ifPresent(any -> EmpireRealms.forTestsForget(server, town, me, any));
        Empires.forTestsForget(server, town, me);
        Galaxies.forTestsForget(server, List.of(me, town), -1);
        Deeds.forTestsForget(server, me, town);
        dev.primordia.neoforge.money.Money.forget(server, me, town);
        Voyage.Data d = Voyage.Data.get(server);
        BlockPos pad = d.pad(town).map(Voyage.Site::pos).orElse(null);
        if (pad != null) {
            ServerLevel at = Jumps.level(server, d.pad(town).get().dim());
            if (at != null && at.getBlockState(pad).is(Voyage.LAUNCH_PAD.get())) at.setBlockAndUpdate(pad, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
        Voyage.forTestsForget(server, town, List.of(me));
        d.firsts.remove(me);
        d.drives.remove(me);
        d.setDirty();
        Deeds.send(p);
    }

    /** The bosses that live on planets, by planet id. */
    public static Map<String, ResourceLocation> bosses() {
        Map<String, ResourceLocation> out = new LinkedHashMap<>();
        new TreeMap<>(Planets.all()).forEach((id, planet) -> { if (planet.life().hasApex()) out.put(id, ResourceLocation.parse(planet.life().apex())); });
        return out;
    }
}
