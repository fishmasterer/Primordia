package dev.primordia.neoforge.debug;

import dev.primordia.core.journal.JournalExtras;
import dev.primordia.core.progress.StageBadges;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.wild.events.WildEventKind;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.CivTests;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.goods.Goods;
import dev.primordia.neoforge.home.HomeFindsWorld;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.stage.SkipToTribe;
import dev.primordia.neoforge.stage.StageSkip;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.voyage.SpaceTests;
import dev.primordia.neoforge.wild.events.WildEventDirector;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The Test menu's setups for the stages before the town: your creature, the Nest and pack, and the tribe. {@link CivTests}
 * has the town's and {@link SpaceTests} those of the Space stage. Ops only. Every method answers in plain English; one starting with
 * {@link SpaceTests#NO} is a refusal.
 */
final class EarlyTests {
    private EarlyTests() {}

    private static final String NO = SpaceTests.NO;
    static final List<String> EVENTS = List.of("night_lurker", "starfall", "visitors", "creature_attack");

    /** Whether a system can only be tried by starting the player over: its beginning is behind them. */
    static boolean needsFresh(ServerPlayer p, String id) {
        return switch (id) {
            case "hatching" -> Forms.isEvolved(p) || Stages.isSpawnling(p) || Stages.leadsTribe(p);
            case "tide_pool", "found_tribe" -> Stages.leadsTribe(p);
            case "founding" -> Towns.ledBy(p).isPresent();
            default -> false;
        };
    }

    /** The setups by the id of their guide in {@code core.debug.TestGuides}. Empty for an id that has none here. */
    static Optional<String> setUp(ServerPlayer p, String id) {
        return Optional.ofNullable(switch (id) {
            case "hatching" -> hatching(p);
            case "tide_pool" -> tidePool(p);
            case "pool_finds" -> then(tidePool(p), () -> finds(p));
            case "editor", "editor_play" -> then(nest(p), () -> {
                if (id.equals("editor_play")) give(p, Items.PAPER, 8);
                EvolutionData d = Evolution.get(p);
                for (String part : PartDataLoader.INSTANCE.all().keySet()) d = d.unlock(part);
                Evolution.set(p, d.addDna(1000));
                return "Every part is unlocked, and a Nest is beside you";
            });
            case "body_work" -> then(nest(p), () -> bodyWork(p));
            case "body_moves" -> then(nest(p), () -> worker(p, "jaws"));
            case "friends" -> then(creature(p, 1), () -> herd(p));
            case "fighting" -> then(nest(p), () -> TestTools.boss(p, "alpha"));
            case "apex" -> then(creature(p, DnaRewards.MAX_LEVEL), () -> {
                CivTests.friends(p, 3);
                return TestTools.boss(p, "badlands");
            });
            case "land_apexes" -> then(creature(p, DnaRewards.MAX_LEVEL), () -> {
                CivTests.friends(p, 3);
                return TestTools.boss(p, "desert");
            });
            case "apex_arena" -> then(creature(p, 0), () -> {
                String said = dev.primordia.neoforge.arena.TestFights.start(p, "badlands");
                return said.isEmpty() ? "The badlands apex waits in its arena" : said;
            });
            case "giants" -> then(creature(p, 4), () -> {
                CivTests.friends(p, 3);
                return TestTools.boss(p, "giant");
            });
            case "giant_bone" -> then(nest(p), () -> {
                EvolutionData d = Evolution.get(p);
                for (String part : PartDataLoader.INSTANCE.all().keySet()) d = d.unlock(part);
                Evolution.set(p, d.addDna(1000));
                give(p, dev.primordia.neoforge.weapon.GiantBones.ITEM.get(), 2);
                give(p, net.minecraft.world.item.Items.BONE, 16);
                give(p, net.minecraft.world.item.Items.CHARCOAL, 4);
                return "Every part is unlocked, a Nest is beside you, and you carry two giant's bones";
            });
            case "low_finds" -> then(creature(p, 0), () -> find(p, "crystal_chamber"));
            case "low_tribes" -> then(creature(p, 3), () -> low(p, "sea"));
            case "creature_peoples" -> then(creature(p, 1), () -> {
                var ahead = p.position().add(net.minecraft.world.phys.Vec3.directionFromRotation(0, p.getYRot()).scale(40));
                return "The " + dev.primordia.neoforge.tribe.EarlyPeoples.forTests(p.serverLevel(), net.minecraft.core.BlockPos.containing(ahead), 5).name() + " settle 40 blocks ahead";
            });
            case "sea_home" -> then(creature(p, 3), () -> {
                String no = dev.primordia.neoforge.tribe.SeaCamp.foundFor(p);
                return no.isEmpty() ? "Your tribe stands on the sea floor" : NO + no;
            });
            case "wild_events" -> then(creature(p, 3), () -> {
                WorldClock.skipToNight(p.server);
                return herd(p);
            });
            case "nest" -> nest(p);
            case "pack" -> then(creature(p, 3), () -> {
                CivTests.friends(p, 3);
                give(p, Primordia.BONE_WHISTLE.get(), 1);
                return "You have three companions and a Bone Whistle";
            });
            case "eggs" -> then(creature(p, 1), () -> eggs(p));
            case "egg_land" -> then(creature(p, 1), () -> eggLand(p));
            case "egg_build" -> then(creature(p, 1), () -> then(eggLand(p), () -> {
                give(p, Items.CAMPFIRE, 1);
                return "You have three eggs, snow and a campfire";
            }));
            case "egg_calling" -> then(creature(p, 1), () -> then(eggLand(p), () -> {
                give(p, Items.BELL, 1);
                give(p, Items.CHEST, 1);
                give(p, Items.WHITE_WOOL, 32);
                return "You have three eggs, a bell, a chest and wool";
            }));
            case "egg_lines" -> then(creature(p, 1), () -> then(eggLand(p, List.of("fur")), () -> {
                give(p, Items.COMPARATOR, 1);
                give(p, Items.REDSTONE, 32);
                give(p, Items.REDSTONE_LAMP, 3);
                return "You have three eggs with a furry parent, snow, a comparator, redstone and lamps";
            }));
            case "egg_thieves" -> then(nest(p), () -> {
                give(p, Items.TURTLE_EGG, 1);
                return TestTools.raid(p, "eggs");
            });
            case "nest_raid" -> then(nest(p), () -> TestTools.raid(p, "nest"));
            case "stage_badges" -> then(creature(p, 1), () -> badges(p, 1));
            case "found_tribe" -> Stages.leadsTribe(p) ? NO + "you lead a tribe already. Use Start as a new player" : SkipToTribe.run(p) == 1 ? "You are ready to found a tribe, and carry what it takes" : NO + "the Creature stage could not be finished here";
            case "kin" -> then(tribe(p), () -> kin(p));
            case "mob_powers" -> powers(p);
            case "body_bar" -> then(nest(p), () -> {
                give(p, Items.IRON_CHESTPLATE, 1);
                give(p, Items.GOLDEN_HELMET, 1);
                give(p, Items.COOKED_BEEF, 8);
                give(p, Items.BREAD, 8);
                return "You have a Nest, armour to put on, and meat and bread";
            });
            case "monsters" -> then(creature(p, 1), () -> strong(p));
            case "villagers" -> then(creature(p, 1), () -> hunterBody(p) + ". " + villagers(p));
            case "villager_asks" -> then(creature(p, 1), () -> villagersAsk(p, "fetch"));
            case "pillagers" -> then(creature(p, 1), () -> {
                String body = hunterBody(p);
                var g = Forms.genome(p).orElseThrow();
                for (String part : List.of("primordia:mammoth_pelt", "primordia:torso_hump", "primordia:warden_chest")) // more health
                    if (g.parts().stream().noneMatch(x -> x.partId().equals(part))) g = dev.primordia.core.genome.GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get(part).orElseThrow());
                Forms.set(p, Optional.of(g));
                p.setHealth(p.getMaxHealth());
                return "You eat only meat and have " + Math.round(p.getMaxHealth()) + " health. " + pillagers(p);
            });
            case "apex_moves" -> then(tribe(p), () -> {
                ApexTests.moves(p, ApexTests.FRIEND);
                give(p, Items.WHEAT_SEEDS, 16);
                give(p, Items.BONE_MEAL, 64);
                give(p, Items.OAK_SAPLING, 4);
                give(p, Items.CHEST, 1);
                return "Every helpful move is yours, with seeds, saplings, bone meal and a chest to try them on";
            });
            case "drum_posts" -> then(tribe(p), () -> drums(p, 1));
            case "drum_crews" -> then(tribe(p), () -> drums(p, 2));
            case "drum_ambush" -> then(tribe(p), () -> {
                String had = drums(p, 1);
                give(p, Items.LEVER, 1);
                give(p, Items.REDSTONE, 32);
                give(p, Items.REPEATER, 8);
                return had + ". One more lever, redstone and repeaters are for the ambush";
            });
            case "camp_ground" -> then(tribe(p), () -> {
                Tribe t = Tribes.ledBy(p).orElseThrow();
                if (Towns.ledBy(p).isPresent()) return NO + "your tribe is a town, and levels its ground as one. Use Start as a new player";
                String had = kin(p);
                return dev.primordia.neoforge.tribe.CampLeveller.roughen(p.server, t) > 0 ? had + ". The ground round it is uneven"
                        : NO + "the ground here can't be changed. The Totem must stand on dry land under the sky";
            });
            case "contracts" -> then(tribe(p), () -> kin(p));
            case "rivals" -> then(tribe(p), () -> rivals(p));
            default -> null;
        });
    }

    /** The second step's answer if the first went well, else the first's refusal. */
    private static String then(String first, java.util.function.Supplier<String> next) {
        return first.startsWith(NO) ? first : next.get();
    }

    private static void give(ServerPlayer p, ItemLike item, int n) {
        if (p.getInventory().countItem(item.asItem()) < n) p.getInventory().placeItemBackInInventory(new ItemStack(item, n));
    }

    /** A creature on land, of at least this evolution level. */
    private static String creature(ServerPlayer p, int level) {
        if ((!Forms.isEvolved(p) || Stages.isSpawnling(p)) && StageSkip.run(p, Stage.CREATURE) == 0) return NO + "the Creature stage could not be reached here";
        if (!Stages.leadsTribe(p)) CivTests.toOpen(p); // a tribe's player stays by their own people
        return Evolution.get(p).level() < level ? TestTools.level(p, level) : "";
    }

    /** Puts every part with a mob's power on them, rested. */
    static String powers(ServerPlayer p) {
        return then(creature(p, 1), () -> {
            var g = Forms.genome(p).orElseThrow();
            for (var m : dev.primordia.core.companion.MobPower.values())
                if (g.parts().stream().noneMatch(x -> x.partId().equals(m.part))) g = dev.primordia.core.genome.GenomeEdits.addPart(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(m.part).orElseThrow());
            Forms.set(p, Optional.of(g));
            dev.primordia.neoforge.mobpower.MobPowers.rested(p);
            return "Your body wears all six parts with a mob's power, rested. Hold the mob power key to change which one is ready";
        });
    }

    private static String nest(ServerPlayer p) {
        if (TestOverlay.nearest(p).filter(n -> n.getBlockPos().closerThan(p.blockPosition(), 48)).isPresent()) return TestTools.nest(p, 3); // the one there is
        return then(creature(p, 3), () -> TestTools.nest(p, 3));
    }

    private static String hatching(ServerPlayer p) {
        if (needsFresh(p, "hatching")) return NO + "you have hatched already. Use Start as a new player";
        CivTests.toOpen(p);
        give(p, Primordia.NEST_ITEM.get(), 1);
        give(p, Items.BREAD, 8);
        give(p, Items.BEEF, 8);
        return "You are a new player with a Nest to place";
    }

    private static String tidePool(ServerPlayer p) {
        if (Stages.leadsTribe(p)) return NO + "you lead a tribe. Use Start as a new player";
        CivTests.toOpen(p);
        if (StageSkip.run(p, Stage.TIDE_POOL) == 0) return NO + "there is no room for a pool here";
        Evolution.set(p, Evolution.get(p).addDna(100));
        return "You are a Spawnling in a pool";
    }

    /** Three badges brought to their next tier, or to this many short of it. */
    static String badges(ServerPlayer p, int short_) {
        for (String tally : new String[]{JournalExtras.POOL_HUNTS, JournalExtras.FOSSILS, JournalExtras.RAIDS_HELD}) {
            var badge = StageBadges.get(switch (tally) {
                case JournalExtras.POOL_HUNTS -> StageBadges.POOL_HUNTS;
                case JournalExtras.FOSSILS -> StageBadges.FOSSILS_DUG;
                default -> StageBadges.NEST_RAIDS;
            }).orElseThrow();
            int now = Journals.get(p).extras().tally(tally);
            for (int want = badge.next(now) - short_; now < want; now++) Journals.tally(p, tally);
        }
        return short_ > 0 ? "You are one short of three badges" : "Three badges reach their next tier in a few seconds";
    }

    static String finds(ServerPlayer p) {
        if (!Stages.isSpawnling(p)) return NO + "only a Spawnling can open them";
        dev.primordia.neoforge.tidepool.PoolFind.showAll(p);
        return "A lump of food, eggs and ice are in the water before you";
    }

    /** A body that digs, gnaws and breaks stone, in Survival with nothing in hand, and blocks to work on. */
    private static String bodyWork(ServerPlayer p) {
        var g = Forms.genome(p).orElseThrow();
        g = g.withParts(g.parts().stream().map(x -> PartDataLoader.INSTANCE.get(x.partId()).filter(d -> d.slot().is(PartSlot.MOUTH)).isEmpty() ? x
                : new PartPlacement("primordia:mouth_fangs", x.seg(), x.angleDeg(), x.offset(), x.scale(), x.mirror())).toList());
        for (String part : List.of("primordia:arm_claw", "primordia:horns_ram"))
            if (g.parts().stream().noneMatch(x -> x.partId().equals(part))) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get(part).orElseThrow());
        Forms.set(p, Optional.of(g));
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        give(p, Items.WOODEN_PICKAXE, 1);
        emptyHand(p);
        return "You have claws, fangs and ram horns. " + blocks(p);
    }

    /** Takes an empty place of the hotbar in hand, if there is one. */
    private static void emptyHand(ServerPlayer p) {
        int free = p.getInventory().getFreeSlot();
        if (free < 0 || free >= 9) return;
        p.getInventory().selected = free;
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(free));
    }

    static final List<String> WORKERS = List.of("jaws", "mower", "tall");

    /** A body whose moves work on blocks, with an empty hand, and a tree, stone and wheat for it. */
    static String worker(ServerPlayer p, String which) {
        if (Forms.genome(p).isEmpty() || Stages.isSpawnling(p)) return NO + "you have no creature's body yet";
        List<PartPlacement> parts = new ArrayList<>();
        boolean mower = which.equals("mower"), tall = which.equals("tall");
        var g = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID());
        for (PartPlacement x : g.parts()) {
            var d = PartDataLoader.INSTANCE.get(x.partId()).orElse(null);
            if (d == null || d.slot().is(PartSlot.ARM) || tall && d.slot().is(PartSlot.LEG)) continue;
            parts.add(!d.slot().is(PartSlot.MOUTH) ? x : new PartPlacement(mower ? "primordia:mouth_grazer" : "primordia:mouth_fangs", x.seg(), x.angleDeg(), x.offset(), x.scale(), x.mirror()));
        }
        if (tall) {
            g = GenomeEdits.reshape(g, 2.6, 0.6);
            parts.add(new PartPlacement("primordia:leg_fast", 0.5, 90, dev.primordia.core.anim.Vec3.ZERO, 3, true));
        }
        g = GenomeEdits.addPart(g.withParts(parts), PartDataLoader.INSTANCE.get(mower ? "primordia:arm_scythe" : "primordia:horns_ram").orElseThrow());
        Forms.set(p, Optional.of(g));
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        if (mower) p.getFoodData().setFoodLevel(10);
        emptyHand(p);
        toWorkOn(p);
        return switch (which) {
            case "mower" -> "You have scythe arms and a grazing mouth, and you are hungry. There is new wheat in front of you";
            case "tall" -> "You are 2.5 blocks tall and have ram horns. There is new stone in front of you";
            default -> "You have fangs and ram horns. A tree, stone and wheat are in front of you";
        };
    }

    /** A small tree, a wall of stone with one iron ore in it and a row of wheat, side by side across the player's way. */
    private static void toWorkOn(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        BlockPos middle = DebugTools.inFront(p, 4);
        var across = p.getDirection().getClockWise();
        for (int i = -6; i <= 6; i++) for (int up = 0; up < 7; up++) for (int in = -1; in <= 1; in++) {
            BlockPos at = middle.relative(across, i).relative(p.getDirection(), in).above(up);
            if (!level.getBlockState(at).hasBlockEntity()) level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()); // never the Nest
        }
        BlockPos tree = middle.relative(across, -5);
        level.setBlockAndUpdate(tree.below(), Blocks.DIRT.defaultBlockState());
        for (int up = 0; up < 5; up++) level.setBlockAndUpdate(tree.above(up), Blocks.OAK_LOG.defaultBlockState());
        for (BlockPos at : BlockPos.betweenClosed(tree.offset(-1, 3, -1), tree.offset(1, 5, 1)))
            if (level.getBlockState(at).canBeReplaced()) level.setBlockAndUpdate(at, Blocks.OAK_LEAVES.defaultBlockState());
        for (int i = -1; i <= 1; i++) for (int up = 0; up < 3; up++)
            level.setBlockAndUpdate(middle.relative(across, i).above(up), (i == 1 && up == 1 ? Blocks.IRON_ORE : Blocks.STONE).defaultBlockState());
        for (int i = 3; i <= 6; i++) {
            BlockPos at = middle.relative(across, i);
            level.setBlockAndUpdate(at.below(), Blocks.FARMLAND.defaultBlockState());
            level.setBlockAndUpdate(at, Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, i == 6 ? 3 : 7));
        }
    }

    /** What a body can work on, in a row across the player's way. */
    static String blocks(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        BlockPos middle = DebugTools.inFront(p, 4);
        var across = p.getDirection().getClockWise();
        var row = List.of(Blocks.DIRT, Blocks.DIRT, Blocks.OAK_LOG, Blocks.OAK_LOG, Blocks.STONE, Blocks.IRON_ORE, Blocks.GOLD_ORE);
        int n = 0;
        for (int i = 0; i < row.size(); i++) {
            BlockPos at = middle.relative(across, i - row.size() / 2);
            for (int up = 0; up < 3 && !level.getBlockState(at).canBeReplaced(); up++) at = at.above();
            if (level.getBlockState(at).canBeReplaced() && level.setBlockAndUpdate(at, row.get(i).defaultBlockState())) n++;
        }
        return n == 0 ? NO + "there is no room for the blocks here" : "Dirt, logs, stone, iron ore and gold ore are in front of you";
    }

    /** Three wild creatures of one kind beside a player, in the open if there is any near. */
    static String herd(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        BlockPos middle = DebugTools.inFront(p, 8);
        var design = WildSpawns.designFor(level, middle, level.getRandom().nextLong());
        int n = 0;
        for (int i = 0; i < 3; i++) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) break;
            BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, middle.offset(i * 3 - 3, 0, i % 2 * 3));
            c.setGenome(design);
            c.setHealth(c.getMaxHealth());
            c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, p.getYRot() + 180, 0);
            c.addTag(TestTools.TAG);
            if (level.addFreshEntity(c)) n++;
        }
        return n == 0 ? NO + "there is no room for them here" : n + " wild " + design.name() + " are in front of you";
    }

    /** What {@link #find} puts down: the finds of the sea and the caves, and the cave apex's hall with nobody in it. */
    static final List<String> FINDS = java.util.stream.Stream.concat(java.util.Arrays.stream(HomeFinds.Kind.values())
            .filter(k -> k.layer != HomeFinds.Layer.LAND).map(HomeFinds.Kind::id), java.util.stream.Stream.of("hall")).toList();

    /** What a flat world says: it has no rock to hold a cave. */
    static final String THIN = "the rock is too thin here. A flat world has no caves, so use an ordinary one";

    /** Puts a find on the sea floor under the player, or in the rock under them, and them inside it. */
    static String find(ServerPlayer p, String what) {
        ServerLevel level = p.serverLevel();
        int x = p.getBlockX(), z = p.getBlockZ();
        if (!FINDS.contains(what)) return SpaceTests.NO + "use one of " + String.join(", ", FINDS);
        int ground = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
        var kind = HomeFinds.Kind.of(what);
        if (kind.isPresent() && kind.get().layer == HomeFinds.Layer.SEA) {
            int deep = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - ground;
            if (deep < HomeFinds.SEA_DEEP) return SpaceTests.NO + "be over water at least " + HomeFinds.SEA_DEEP + " blocks deep";
            HomeFindsWorld.placeForTest(level, kind.get(), new BlockPos(x, ground, z), 0);
            p.teleportTo(level, x + 0.5, ground + 4, z + 0.5, p.getYRot(), p.getXRot());
            return "On the sea floor under you";
        }
        int floor = ground - HomeFinds.CAVE_COVER - 2;
        if (floor < level.getMinBuildHeight() + 8) return SpaceTests.NO + THIN;
        BlockPos at = new BlockPos(x, floor, z);
        if (kind.isPresent()) HomeFindsWorld.placeForTest(level, kind.get(), at, 0);
        else at = dev.primordia.neoforge.progress.Arenas.forTestsHall(level, at).above();
        p.teleportTo(level, at.getX() + 0.5, at.getY() + 0.1, at.getZ() + (what.equals("crystal_chamber") ? 0.5 : 5.5), // beside the great bones, and where no crystal grows
                p.getYRot(), p.getXRot());
        return "In the rock under where you stood";
    }

    static final String NO_ROOM = "there is no room for them near here. They need deep sea or wide caves, so use an ordinary world";

    /** A tribe of the sea or of the caves, and the player at its gate. */
    static String low(ServerPlayer p, String where) {
        var r = dev.primordia.neoforge.tribe.LowTribes.visit(p, where.equals("sea") ? dev.primordia.core.dwell.Dwelling.WATER : dev.primordia.core.dwell.Dwelling.UNDERGROUND);
        return r == null ? NO + NO_ROOM : "You are at the gate of the " + r.name();
    }

    /** One of the wild's events, round the player now. */
    static String event(ServerPlayer p, String what) {
        if (!EVENTS.contains(what)) return NO + "use one of " + String.join(", ", EVENTS);
        WildEventKind kind = WildEventKind.valueOf(what.toUpperCase(Locale.ROOT));
        if (kind == WildEventKind.VISITORS) herd(p); // they come for a wild creature
        if (WildEventDirector.start(p, kind) != null) return "It begins. Watch and listen";
        return NO + switch (kind) {
            case NIGHT_LURKER -> "it comes only at night, far from Nests and light. Press Night, or walk away from your Nest";
            case STARFALL -> "stars fall only at night under a clear sky. Press Night, or clear the weather";
            case VISITORS -> "the ship needs a wild herd under an open sky. Walk into the open";
            default -> "they come only in the open, and not twice in a row. Walk into the open, away from your Nest";
        };
    }

    private static String eggs(ServerPlayer p) {
        List<CreatureEntity> four = CivTests.friends(p, 4, "starter");
        if (four.isEmpty()) return NO + "there is no room for companions here";
        Item food = four.getFirst().isFood(new ItemStack(Items.BREAD)) ? Items.BREAD : Items.COOKED_BEEF;
        give(p, food, 32);
        return "You have " + four.size() + " companions of one kind, and food they eat";
    }

    /** Three eggs of one kind, what to put round them, and the parts the land can give. */
    private static String eggLand(ServerPlayer p) { return eggLand(p, List.of()); }

    private static String eggLand(ServerPlayer p, List<String> lines) {
        EvolutionData d = Evolution.get(p);
        for (var g : dev.primordia.core.breeding.LandGift.values()) d = d.unlock(g.part);
        Evolution.set(p, d);
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(java.util.UUID.randomUUID());
        for (int i = 0; i < 3; i++) p.getInventory().placeItemBackInInventory(dev.primordia.neoforge.breeding.EggBlockEntity.stackFor(new dev.primordia.neoforge.breeding.EggData(body, "", List.of(), "", lines)));
        give(p, Items.SNOW_BLOCK, 16);
        give(p, Items.WATER_BUCKET, 2);
        return "You have three eggs, snow and water, and have found fur, gill slits, glowing eyes and a spark gland";
    }

    /** Sets an egg of the player's down by {@code nest}, unless one lies there already. */
    static void eggBy(ServerPlayer p, BlockPos nest) {
        ServerLevel level = p.serverLevel();
        if (BlockPos.findClosestMatch(nest, 12, 6, b -> level.getBlockEntity(b) instanceof dev.primordia.neoforge.breeding.EggBlockEntity).isPresent()) return;
        var egg = dev.primordia.neoforge.Primordia.CREATURE_EGG.get().defaultBlockState();
        BlockPos.findClosestMatch(nest, 6, 4, b -> level.getBlockState(b).canBeReplaced() && level.getFluidState(b).isEmpty() && egg.canSurvive(level, b)).ifPresent(at -> {
            level.setBlock(at, egg, 3);
            if (level.getBlockEntity(at) instanceof dev.primordia.neoforge.breeding.EggBlockEntity e)
                e.start(new dev.primordia.neoforge.breeding.EggData(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()), "", List.of()), p);
        });
    }

    /** Moves the nearest egg on by a third, or strikes lightning beside it. */
    static String egg(ServerPlayer p, boolean lightning) {
        ServerLevel level = p.serverLevel();
        BlockPos at = BlockPos.findClosestMatch(p.blockPosition(), 16, 8, b -> level.getBlockEntity(b) instanceof dev.primordia.neoforge.breeding.EggBlockEntity).orElse(null);
        if (at == null || !(level.getBlockEntity(at) instanceof dev.primordia.neoforge.breeding.EggBlockEntity egg)) return NO + "there is no egg set down within 16 blocks";
        if (!lightning) {
            egg.advance(dev.primordia.core.breeding.BreedingRules.INCUBATION_TICKS / 3);
            return "The egg is a third further along";
        }
        var bolt = net.minecraft.world.entity.EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) return NO + "no lightning came";
        bolt.moveTo(at.getX() + 2.5, at.getY(), at.getZ() + 0.5);
        bolt.setVisualOnly(true); // no fire, and nobody is hurt
        level.addFreshEntity(bolt);
        return "Lightning struck beside the egg";
    }

    /** The player's tribe, or a new one, and them at its Totem. */
    private static String tribe(ServerPlayer p) {
        Optional<String> no = CivTests.need(p, Stage.TRIBE);
        if (no.isPresent()) return no.get();
        Tribe t = Tribes.ledBy(p).orElseThrow();
        ServerLevel level = Tribes.levelOf(p.server, t);
        if (level == null) return NO + "your tribe's world isn't open";
        BlockPos totem = Tribes.totemPos(t);
        level.getChunk(totem);
        if (p.level() != level || !p.blockPosition().closerThan(totem, 24)) stand(p, level, totem.offset(0, 0, 3));
        return "";
    }

    private static void stand(ServerPlayer p, ServerLevel level, BlockPos at) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) level.getChunk((at.getX() >> 4) + x, (at.getZ() >> 4) + z);
        BlockPos g = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
        p.stopRiding();
        p.teleportTo(level, g.getX() + 0.5, g.getY(), g.getZ() + 0.5, p.getYRot(), 0);
    }

    private static String drums(ServerPlayer p, int n) {
        if (Towns.ledBy(p).isPresent()) return NO + "your tribe is a town, which has its own bell. Use Start as a new player";
        String had = kin(p);
        give(p, dev.primordia.neoforge.tribe.TribeTools.ALARM_DRUM_ITEM.get(), n);
        give(p, Items.LEVER, n);
        give(p, Items.REDSTONE_LAMP, n);
        return had + (n == 1 ? ". You have a drum, a lever and a lamp" : ". You have " + n + " drums, levers and lamps");
    }

    private static String kin(ServerPlayer p) {
        Tribe t = Tribes.ledBy(p).orElseThrow();
        Tribes.storeFood(p.server, t.id(), 500);
        if (Tribes.levelOf(p.server, t).getBlockEntity(Tribes.totemPos(t)) instanceof Container stores)
            for (Item i : List.of(Items.OAK_LOG, Items.OAK_PLANKS, Items.COBBLESTONE)) HopperBlockEntity.addItem(null, stores, new ItemStack(i, 64), null);
        give(p, Items.OAK_PLANKS, 64);
        give(p, Items.COBBLESTONE, 64);
        return "You stand at the Totem of " + t.name() + ". It has food, wood and stone";
    }

    private static String rivals(ServerPlayer p) {
        Tribe t = Tribes.ledBy(p).orElseThrow();
        ServerLevel level = Tribes.levelOf(p.server, t);
        Rivals.appearAll(p.server, t);
        Optional<RivalTribe> near = Rivals.of(p.server, t.id()).stream().filter(r -> !r.won() && !r.nether() && r.dwelling().buildable())
                .min(Comparator.comparingDouble(r -> Tribes.totemPos(t).distSqr(new BlockPos(r.camp().x(), t.totem().y(), r.camp().z()))));
        if (near.isEmpty()) return NO + "no rival tribe is left. Use Start as a new player";
        RivalTribe r = near.get();
        stand(p, level, new BlockPos(r.camp().x(), 0, r.camp().z() + 26));
        p.setYRot(180);
        give(p, Goods.HIDE_DRUM.get(), 1);
        give(p, Goods.REED_FLUTE.get(), 1);
        give(p, Goods.TUSK_HORN.get(), 1);
        List<Item> food = new ArrayList<>();
        if (r.diet().accepts(false)) food.add(Items.BREAD);
        if (r.diet().accepts(true)) food.add(Items.COOKED_BEEF);
        for (Item i : food) give(p, i, 16);
        for (String good : dev.primordia.neoforge.tribe.TribeTrade.wants(p.server, r)) give(p, net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(good)), 64);
        return r.name() + " camp straight north of you. If you don't see it, it is built in a few seconds";
    }

    /** What {@link #monster} brings. */
    static final List<String> MONSTERS = List.of("zombie", "zombies", "skeleton", "creeper", "spider");

    /** Minecraft's monsters, twelve blocks ahead of a player. */
    static String monster(ServerPlayer p, String what) {
        if (!MONSTERS.contains(what)) return NO + "use one of " + String.join(", ", MONSTERS);
        ServerLevel level = p.serverLevel();
        var type = switch (what) {
            case "skeleton" -> net.minecraft.world.entity.EntityType.SKELETON;
            case "creeper" -> net.minecraft.world.entity.EntityType.CREEPER;
            case "spider" -> net.minecraft.world.entity.EntityType.SPIDER;
            default -> net.minecraft.world.entity.EntityType.ZOMBIE;
        };
        BlockPos middle = DebugTools.inFront(p, 12);
        int n = 0, many = what.equals("zombies") ? 3 : 1;
        for (int i = 0; i < many; i++) {
            var m = type.spawn(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, middle.offset(i * 2 - many + 1, 0, 0)), net.minecraft.world.entity.MobSpawnType.COMMAND);
            if (m == null) break;
            m.addTag(TestTools.TAG);
            n++;
        }
        return n == 0 ? NO + "there is no room for it here, or the difficulty is Peaceful" : n == 1 ? "A " + what + " is ahead of you" : n + " zombies are ahead of you";
    }

    /** A body no zombie takes on alone, at night. */
    private static String strong(ServerPlayer p) {
        var g = Forms.genome(p).orElseThrow();
        for (String part : List.of("primordia:body_fur", "primordia:woolly_fleece", "primordia:mammoth_pelt", "primordia:body_shell", "primordia:leg_talon"))
            if (g.parts().stream().noneMatch(x -> x.partId().equals(part))) g = dev.primordia.core.genome.GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get(part).orElseThrow());
        Forms.set(p, Optional.of(g));
        p.setHealth(p.getMaxHealth());
        WorldClock.skipToNight(p.server);
        return "It is night, and your body has " + Math.round(p.getMaxHealth()) + " health. A zombie takes on " + Math.round(20 * dev.primordia.core.wild.FoodChain.MAX_PREY_HEALTH) + " by itself";
    }

    /** A body that eats only meat and has more than enough health to hunt a villager. */
    private static String hunterBody(ServerPlayer p) {
        var g = Forms.genome(p).orElseThrow();
        for (int i = g.parts().size() - 1; i >= 0; i--)
            if (PartDataLoader.INSTANCE.get(g.parts().get(i).partId()).filter(d -> d.slot().is(dev.primordia.core.part.PartSlot.MOUTH)).isPresent()) g = dev.primordia.core.genome.GenomeEdits.removePart(g, i);
        for (String part : List.of("primordia:mouth_fangs", "primordia:body_fur", "primordia:woolly_fleece", "primordia:body_shell"))
            if (g.parts().stream().noneMatch(x -> x.partId().equals(part))) g = dev.primordia.core.genome.GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get(part).orElseThrow());
        Forms.set(p, Optional.of(g));
        p.setHealth(p.getMaxHealth());
        return "You eat only meat and have " + Math.round(p.getMaxHealth()) + " health";
    }

    /** Five villagers round a bell with beds and their iron golem, 24 blocks ahead by day, and the food they like. */
    static String villagers(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        // The last ones go, and so does what a place remembers of this player, so that every step can be done again.
        level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, p.getBoundingBox().inflate(96), m -> m.getTags().contains(TestTools.TAG)
                && (m instanceof net.minecraft.world.entity.npc.Villager || m instanceof net.minecraft.world.entity.animal.IronGolem)).forEach(net.minecraft.world.entity.Entity::discard);
        dev.primordia.neoforge.vanilla.VillagerPeople.forget(p);
        if (Math.floorMod(level.getDayTime(), 24_000L) > 9_000) WorldClock.skipDays(p.server, 1);
        BlockPos middle = DebugTools.inFront(p, 24);
        place(level, middle, Blocks.BELL.defaultBlockState());
        int n = 0;
        for (int i = 0; i < 5; i++) {
            BlockPos foot = ground(level, middle.offset(i * 2 - 4, 0, 4)), head = foot.north();
            var bed = Blocks.RED_BED.defaultBlockState(); // it faces north, so the head lies there
            if (level.getBlockState(foot).canBeReplaced() && level.getBlockState(head).canBeReplaced()) {
                level.setBlock(foot, bed, 2);
                level.setBlock(head, bed.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD), 2);
            }
            var v = net.minecraft.world.entity.EntityType.VILLAGER.spawn(level, ground(level, middle.offset(i * 2 - 4, 0, -2)), net.minecraft.world.entity.MobSpawnType.COMMAND);
            if (v == null) continue;
            v.addTag(TestTools.TAG);
            if (i < 2) { // two to trade with, who keep their work without a place for it
                v.setVillagerData(v.getVillagerData().setProfession(net.minecraft.world.entity.npc.VillagerProfession.FARMER));
                v.setVillagerXp(1);
            }
            if (n++ == 0) give(p, dev.primordia.neoforge.vanilla.VillagerPeople.food(v), 16);
        }
        var golem = net.minecraft.world.entity.EntityType.IRON_GOLEM.spawn(level, ground(level, middle.offset(3, 0, 0)), net.minecraft.world.entity.MobSpawnType.COMMAND);
        if (golem != null) golem.addTag(TestTools.TAG);
        return n == 0 || golem == null ? NO + "there is no room for villagers here" : n + " villagers and an iron golem are ahead of you, and you have the food they like";
    }

    /** Brings your standing with the villagers near you to Allied. */
    static String villagersAllied(ServerPlayer p) {
        var there = dev.primordia.neoforge.vanilla.VillagerPeople.around(p);
        for (var v : there) v.getGossips().add(p.getUUID(), net.minecraft.world.entity.ai.gossip.GossipType.MAJOR_POSITIVE, 20);
        return there.isEmpty() ? NO + "there are no villagers within 48 blocks" : there.size() + " villagers think the world of you";
    }

    static final List<String> VILLAGER_ASKS = java.util.Arrays.stream(dev.primordia.core.people.VillagerNeeds.Kind.values()).map(dev.primordia.core.people.VillagerNeeds.Kind::id).toList();

    /** Villagers ahead who are at least Neutral to whatever body you have, and ask for this. */
    static String villagersAsk(ServerPlayer p, String kind) {
        if (!VILLAGER_ASKS.contains(kind)) return NO + "there is no such ask";
        ServerLevel level = p.serverLevel();
        level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, p.getBoundingBox().inflate(240), m -> m.getTags().contains(TestTools.TAG) && m instanceof net.minecraft.world.entity.npc.Villager)
                .forEach(net.minecraft.world.entity.Entity::discard);
        net.minecraft.world.phys.Vec3 was = p.position();
        String came = villagers(p);
        if (came.startsWith(NO)) return came;
        BlockPos bell = DebugTools.inFront(p, 24);
        for (var v : level.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class, new net.minecraft.world.phys.AABB(bell).inflate(48)))
            v.getGossips().add(p.getUUID(), net.minecraft.world.entity.ai.gossip.GossipType.TRADING, 25); // as much as a hunter's body frightens them
        net.minecraft.world.phys.Vec3 way = new net.minecraft.world.phys.Vec3(bell.getX() - was.x, 0, bell.getZ() - was.z).normalize();
        var k = dev.primordia.core.people.VillagerNeeds.Kind.valueOf(kind.toUpperCase(java.util.Locale.ROOT));
        BlockPos at = switch (k) {
            case WATCH -> bell;
            case FETCH, FIND -> ground(level, past(level, bell, way, 60));
            case PARCEL -> ground(level, past(level, bell, way, 112));
        };
        if (k == dev.primordia.core.people.VillagerNeeds.Kind.PARCEL) {
            place(level, at, Blocks.BELL.defaultBlockState());
            for (int i = 0; i < 3; i++) {
                var v = net.minecraft.world.entity.EntityType.VILLAGER.spawn(level, ground(level, at.offset(i * 2 - 2, 0, -2)), net.minecraft.world.entity.MobSpawnType.COMMAND);
                if (v != null) v.addTag(TestTools.TAG);
            }
        }
        var ask = new dev.primordia.core.people.VillagerNeeds.Ask(k, k == dev.primordia.core.people.VillagerNeeds.Kind.FETCH ? "dark|minecraft:glow_berries" : "");
        return dev.primordia.neoforge.vanilla.VillagerAsks.forTestsAsk(p, bell, ask, at) ? "The villagers ahead have something to ask. Use their bell with an empty hand" : NO + "there is no bell with villagers here";
    }

    private static BlockPos past(ServerLevel level, BlockPos from, net.minecraft.world.phys.Vec3 way, int far) {
        BlockPos at = from.offset((int) Math.round(way.x * far), 0, (int) Math.round(way.z * far));
        level.getChunk(at);
        return at;
    }

    /** Twenty seconds before the night that villagers ask to have watched begins. */
    static String villagersDusk(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        long to = dev.primordia.core.people.Villagers.DUSK - 400 - Math.floorMod(level.getDayTime(), 24_000L);
        level.setDayTime(level.getDayTime() + (to < 0 ? to + 24_000 : to));
        return "It is nearly dusk";
    }

    /** A captain and three pillagers 24 blocks ahead by day, who know nothing of this player yet, and meat for them. */
    static String pillagers(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        level.getEntitiesOfClass(net.minecraft.world.entity.raid.Raider.class, p.getBoundingBox().inflate(96), m -> m.getTags().contains(TestTools.TAG)).forEach(net.minecraft.world.entity.Entity::discard);
        dev.primordia.neoforge.vanilla.PillagerPeople.forget(p);
        if (Math.floorMod(level.getDayTime(), 24_000L) > 9_000) WorldClock.skipDays(p.server, 1);
        BlockPos middle = DebugTools.inFront(p, 24);
        int n = 0;
        for (int i = 0; i < 4; i++) {
            var m = net.minecraft.world.entity.EntityType.PILLAGER.create(level);
            if (m == null) break;
            if (i == 0) m.setPatrolLeader(true);
            m.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(ground(level, middle.offset(i * 2 - 3, 0, 0))));
            m.finalizeSpawn(level, level.getCurrentDifficultyAt(middle), net.minecraft.world.entity.MobSpawnType.PATROL, null);
            m.addTag(TestTools.TAG);
            if (level.addFreshEntity(m)) n++;
        }
        give(p, Items.BEEF, 16);
        return n < 4 || level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL ? NO + "there is no room for them here, or the difficulty is Peaceful" : "A captain and three pillagers are ahead of you, and you have raw beef";
    }

    /** Brings your standing with pillagers to Allied. */
    static String pillagersAllied(ServerPlayer p) {
        dev.primordia.neoforge.vanilla.PillagerPeople.earn(p, 200, false);
        dev.primordia.neoforge.vanilla.PillagerPeople.settle(p);
        return "Pillagers are Allied with you, unless villagers near you are your friends";
    }

    private static BlockPos ground(ServerLevel level, BlockPos at) { return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at); }

    private static void place(ServerLevel level, BlockPos at, net.minecraft.world.level.block.state.BlockState state) {
        BlockPos on = ground(level, at);
        if (level.getBlockState(on).canBeReplaced()) level.setBlockAndUpdate(on, state);
    }
}
