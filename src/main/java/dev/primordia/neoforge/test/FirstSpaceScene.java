package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.Vents;
import dev.primordia.neoforge.voyage.Cargo;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Jumps;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.SpaceGoals;
import dev.primordia.neoforge.voyage.SpaceTests;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The world side of the pictures of a town's first steps in space ({@code -Pshots=space}), apart from the client so that a game test can run it first. */
public final class FirstSpaceScene {
    private FirstSpaceScene() {}

    /** The world landed on: the first most towns see, and its vents are always in the same places in one world. */
    public static final String WORLD = "primordia:hush";

    /** A place that buys a spice, and which. */
    public record Buyer(String place, Star star, Spice spice) {}

    /** The town, its pad and a fuelled ship on it, with the player in front. What the Test menu answered. */
    public static String town(ServerPlayer p) {
        return SpaceTests.setUp(p, "first_flights").orElse("no such setup");
    }

    public static Optional<ShipEntity> ship(ServerPlayer p) {
        return Voyage.forTestsBody(p);
    }

    public static boolean aboard(ServerPlayer p) {
        return p.getVehicle() instanceof ShipEntity;
    }

    public static void board(ServerPlayer p) {
        ship(p).filter(s -> s.level() == p.level()).ifPresent(s -> {
            p.teleportTo(s.getX(), s.getY(), s.getZ());
            p.startRiding(s, true);
        });
    }

    public static boolean there(ServerPlayer p) {
        return Planets.entryAt(p.level()).filter(e -> e.getKey().equals(WORLD)).isPresent();
    }

    /** From space to the sky over the world, as the galaxy map's jump does. */
    public static boolean arrive(ServerPlayer p) {
        return Jumps.jump(p, WORLD, true);
    }

    /** Sets the ship down where it is, for a pilot who never got there. */
    public static void setDown(ServerPlayer p) {
        ship(p).filter(s -> s.level() == p.level()).ifPresent(s -> {
            s.teleportTo(s.getX(), ground(p.serverLevel(), s.blockPosition()).getY(), s.getZ());
            s.setOnGround(true);
        });
    }

    private static BlockPos ground(ServerLevel level, BlockPos at) {
        level.getChunk(at.getX() >> 4, at.getZ() >> 4);
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
    }

    /**
     * Level ground a colony may stand on, by the vent nearest the player and within its reach: the player beside it looking at it with
     * the kit in hand, the ship parked behind them.
     */
    public static Optional<BlockPos> vent(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        List<int[]> vents = Climates.vents(p.server, WORLD).stream().sorted(Comparator.comparingDouble(v -> p.distanceToSqr(v[0], p.getY(), v[1]))).limit(4).toList();
        for (int[] v : vents) for (int r = 10; r < Vents.REACH - 8; r += 6) for (int i = 0; i < 8; i++) {
            BlockPos at = ground(level, new BlockPos(v[0] + (int) Math.round(r * Math.cos(i * Math.PI / 4)), 0, v[1] + (int) Math.round(r * Math.sin(i * Math.PI / 4))));
            BlockPos by = ground(level, at.south(3));
            if (at.getY() <= level.getMinBuildHeight() + 1 || Math.abs(by.getY() - at.getY()) > 1 || !level.getBlockState(at.below()).isSolid()
                    || !level.getBlockState(at).canBeReplaced() || Outposts.forTestsRefusal(p, level, at).isPresent()) continue;
            p.stopRiding();
            p.teleportTo(level, by.getX() + 0.5, by.getY(), by.getZ() + 0.5, 180, 30);
            p.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atBottomCenterOf(at));
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Outposts.KIT.get()));
            BlockPos park = ground(level, at.south(14));
            ship(p).filter(s -> s.level() == level).ifPresent(s -> {
                s.teleportTo(park.getX() + 0.5, park.getY(), park.getZ() + 0.5);
                s.setOnGround(true);
            });
            return Optional.of(at);
        }
        return Optional.empty();
    }

    public static Map<String, Outpost> colonies(ServerPlayer p) {
        return Voyage.town(p).map(t -> Voyage.Data.get(p.server).outposts(t.id())).orElse(Map.of());
    }

    private static final List<String> KINDS = List.of("workshop", "house", "house", "temple", "watchtower");

    private static Optional<Outpost> colony(ServerPlayer p) { return colonies(p).values().stream().findFirst(); }

    /** To the town's colony on foot. */
    public static void toColony(ServerPlayer p) {
        colony(p).ifPresent(o -> {
            ServerLevel level = p.server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.ResourceLocation.parse(o.dim())));
            if (level == null) return;
            p.stopRiding();
            p.teleportTo(level, o.x() + 0.5, o.y(), o.z() + 3.5, 180, 10);
        });
    }

    /** A few buildings on their best plots, up at once, on Settled land, for a town that can pay for more. */
    public static void build(ServerPlayer p) {
        Outpost o = colony(p).orElse(null);
        if (o == null || !p.level().dimension().location().toString().equals(o.dim()) || stands(p)) return;
        BlockPos core = new BlockPos(o.x(), o.y(), o.z());
        var towns = dev.primordia.neoforge.civ.TownSavedData.get(p.server);
        towns.putLedger(o.town(), towns.ledger(o.town()).takeIn(dev.primordia.core.sim.Resource.MATERIALS, 600, 0));
        dev.primordia.neoforge.money.Money.earn(p, 5000, dev.primordia.core.money.MoneyRules.BUILDING);
        Climates.forTestsLevel(p.server, o.planet(), 2);
        var work = dev.primordia.neoforge.work.WorkData.get(p.server).board();
        for (String kind : KINDS.subList(Math.min(KINDS.size(), o.buildings().size()), KINDS.size())) {
            if (!dev.primordia.neoforge.voyage.ColonyDesk.act(p, core, "raise", kind)) return;
            // Up at once, and its plan closed: only a few may be open.
            work.get(colony(p).orElseThrow().buildings().getLast().order()).ifPresent(order -> {
                var bp = dev.primordia.neoforge.work.Blueprints.get(order.blueprint()).orElseThrow();
                for (var s : dev.primordia.neoforge.work.Building.steps(bp, order.turns()))
                    dev.primordia.neoforge.work.Building.stateOf(s.block()).ifPresent(is -> p.serverLevel().setBlock(dev.primordia.neoforge.work.Building.posOf(order, s), is, 18));
                order.retire();
            });
            Outposts.forTestsFinish(p.server, o);
        }
    }

    public static boolean stands(ServerPlayer p) {
        return colony(p).filter(o -> o.buildings().stream().filter(dev.primordia.core.civ.TownBuilding.Placed::done).count() >= KINDS.size()).isPresent();
    }

    public static void useColony(ServerPlayer p) {
        colony(p).ifPresent(o -> Outposts.forTestsUse(p, p.serverLevel(), new BlockPos(o.x(), o.y(), o.z())));
    }

    /** The colony's world comes to life. */
    public static void live(ServerPlayer p) {
        colony(p).ifPresent(o -> {
            Climates.forTestsLevel(p.server, o.planet(), 3);
            dev.primordia.neoforge.voyage.VoyageMoments.forShotsLife(p.server, o.planet());
        });
    }

    /** The nearest home star of an empire that buys a spice today. The colony's own spice if anybody near wants it. */
    public static Optional<Buyer> buyer(ServerPlayer p) {
        var town = Voyage.town(p).orElseThrow().id();
        var galaxy = Galaxies.galaxy(p.server);
        Spice own = Climates.spice(p.server, WORLD).orElse(null);
        Buyer other = null;
        Star here = Galaxies.at(p);
        List<Star> homes = EmpireRealms.realms(p.server).values().stream().flatMap(r -> galaxy.star(r.home()).stream()).sorted(Comparator.comparingDouble(s -> s.distance(here))).limit(24).toList();
        for (Star s : homes) {
            String place = EmpireLand.STAR + s.address();
            for (Spice x : Empires.wants(p.server, place)) {
                if (Empires.pays(p.server, town, place, x) <= 0) continue;
                if (x == own) return Optional.of(new Buyer(place, s, x));
                if (other == null) other = new Buyer(place, s, x);
            }
        }
        return Optional.ofNullable(other);
    }

    /** To the buyer's star with two loads of what it wants in the hold. The pilot is seated again a moment later. */
    public static String carry(ServerPlayer p, Buyer b) {
        if (!aboard(p)) board(p);
        Cargo.shipOf(p).ifPresent(s -> Cargo.put(s, Empires.item(b.spice()), 2 * SpiceRules.LOT - Cargo.count(s, Empires.item(b.spice()))));
        return SpaceTests.orbit(p, b.star());
    }

    public static boolean at(ServerPlayer p, Buyer b) {
        return aboard(p) && Galaxies.at(p).address() == b.star().address();
    }

    public static boolean sold(ServerPlayer p) {
        return Voyage.town(p).map(t -> SpaceGoals.now(p.server, t.id()).sold()).orElse(false);
    }

    /** The goal on the player's screen. */
    public static String goal(ServerPlayer p) {
        return Voyage.stageGoal(p).map(g -> g.text()).orElse("none");
    }
}
