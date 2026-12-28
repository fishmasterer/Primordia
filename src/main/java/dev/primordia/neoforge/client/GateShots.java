package dev.primordia.neoforge.client;

import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.Gathering;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.ApexDesigns;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@code -Pshots=gate}: the screen before an apex's arena, for one, two and four players made up for it and in other lands, opened in the middle
 * of a forest; then, a frame a tick, a Goldenreap that leaps over somebody and dies.
 */
final class GateShots {
    private GateShots() {}

    private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private static final String[] PLAYERS = {"You", "Tam", "Mira", "Juno"}, KIN = {"Loox", "Bramble", "Pip", "Old Tusk", "Dapple", "Ember", "Moss", "Rill"};
    private static final Map<ArenaLand, Genome> APEXES = new ConcurrentHashMap<>();
    private static volatile List<Genome> kin;

    static void bodies(Minecraft mc) {
        mc.getSingleplayerServer().execute(() -> {
            ServerLevel level = mc.getSingleplayerServer().overworld();
            for (ArenaLand land : ArenaLand.values()) APEXES.put(land, ApexDesigns.load(level, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "apex/" + land.design + ".json")));
            kin = List.of(PartyShots.people(level, Biomes.DESERT, 11), PartyShots.people(level, Biomes.SWAMP, 5), PartyShots.people(level, Biomes.SAVANNA, 23), PartyShots.people(level, Biomes.DESERT, 42));
        });
    }

    private static UUID id(int i) { return new UUID(7, i); }

    private static Gathering.Beast beast(int i, boolean coming, String stop) { return new Gathering.Beast(id(100 + i), KIN[i], kin.get(i % kin.size()), coming, stop); }

    static Gathering of(UUID you, int players) { return of(you, players, ArenaLand.GROVE); }

    private static Gathering of(UUID you, int players, ArenaLand land) {
        int each = players == 1 ? 3 : players == 2 ? 2 : 1;
        List<Gathering.Guest> guests = new ArrayList<>();
        int next = 0;
        for (int i = 0; i < players; i++) {
            List<Gathering.Beast> pack = new ArrayList<>();
            for (int k = 0; k < each; k++) pack.add(beast(next++, true, ""));
            guests.add(new Gathering.Guest(i == 0 ? you : id(i), PLAYERS[i], kin.get((i + 1) % kin.size()), i != 1 && players > 1, pack));
        }
        List<Gathering.Beast> yours = new ArrayList<>(guests.getFirst().pack());
        yours.add(beast(6, false, ""));
        yours.add(beast(7, false, "downed"));
        return new Gathering(land, new Gathering.Apex(null, APEXES.get(land).name(), APEXES.get(land), 2.2), you, false, new Gathering.Strength(3, new int[]{100, 155, 170, 220}[players - 1], each), guests, yours,
                List.of(new Gathering.Friend(id(50), "Wren", false, ""), new Gathering.Friend(id(51), "Oak", true, "")), 4, 12,
                List.of(new Gathering.Kin("Fernback", true), new Gathering.Kin("Longtoe", false), new Gathering.Kin("Mudsnout", true)), 3, new Gathering.Worth(8.8, 6, 0.5, 9), new Gathering.Stops("", "", ""));
    }

    /** Opens it on one of its words, looking north from where the player stands. */
    static void open(Minecraft mc, int players, String word) { open(mc, players, word, ArenaLand.GROVE); }

    private static void open(Minecraft mc, int players, String word, ArenaLand land) {
        if (kin == null) return;
        BlockPos fire = mc.player.blockPosition();
        GateScreen s = new GateScreen(fire, of(mc.player.getUUID(), players, land), a -> {});
        mc.setScreen(s);
        if (!s.chosen().equals(word)) s.press(word);
    }

    /** The lands seen after the first four pictures, and by how many. */
    private static final List<ArenaLand> LANDS = List.of(ArenaLand.FIELD, ArenaLand.WOOD, ArenaLand.LAKE, ArenaLand.CAVE, ArenaLand.CITY, ArenaLand.SAVANNA);
    /** Ticks until the trees are there. */
    private static final int WOOD = 260, FROM = WOOD + 190, EACH = 34, FILM = FROM + LANDS.size() * EACH;

    /** One frame of the run. Returns whether it is over. */
    static boolean run(Minecraft mc, int tick) {
        if (tick == 20) {
            bodies(mc);
            land(mc, Set.of(Biomes.FOREST, Biomes.DARK_FOREST), 5000); // into the trees, where there is no open ground
        }
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        mc.getToasts().clear();
        if (tick >= FILM) return film(mc, tick - FILM);
        if (tick >= FROM) {
            int i = (tick - FROM) / EACH, t = (tick - FROM) % EACH;
            if (t == 0) {
                if (i == 0) PartyShots.size(mc, 1600, 960, 4);
                if (i == 3) mc.getSingleplayerServer().execute(() -> mc.getSingleplayerServer().overworld().setDayTime(18000)); // the ground has a light of its own
                open(mc, new int[]{1, 2, 4}[i % 3], "fight", LANDS.get(i));
            }
            if (t == EACH - 2) {
                LOG.info("Shots: gate {}: {} frames a second", LANDS.get(i), mc.getFps());
                DevShots.shot(mc, "gate-land-" + LANDS.get(i).design);
            }
            return false;
        }
        switch (tick - WOOD) {
            case 0 -> {
                PartyShots.size(mc, 1600, 960, 4);
                mc.options.hideGui = true;
            }
            case 15 -> {
                LOG.info("Shots: gate: {} frames a second without it", mc.getFps());
                DevShots.shot(mc, "gate-0-where");
                mc.options.hideGui = false;
            }
            case 20 -> open(mc, 4, "pack");
            case 50 -> DevShots.shot(mc, "gate-1-four");
            case 52 -> open(mc, 2, "ask");
            case 80 -> DevShots.shot(mc, "gate-2-two");
            case 82 -> open(mc, 1, "know");
            case 110 -> DevShots.shot(mc, "gate-3-alone");
            case 112 -> {
                PartyShots.size(mc, 1280, 960, 4);
                open(mc, 4, "befriend");
            }
            case 140 -> DevShots.shot(mc, "gate-4-four-small");
            default -> {}
        }
        return false;
    }

    /** To the nearest of these lands. */
    private static void land(Minecraft mc, Set<ResourceKey<Biome>> of, int time) {
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerLevel level = server.overworld();
            var p = server.getPlayerList().getPlayer(mc.player.getUUID());
            level.setDayTime(time);
            var found = level.findClosestBiome3d(b -> of.stream().anyMatch(b::is), p.blockPosition(), 3000, 32, 64);
            if (found == null) return;
            BlockPos at = found.getFirst();
            level.getChunk(at);
            p.teleportTo(level, at.getX() + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()), at.getZ() + 0.5, 180, 15);
        });
    }

    // ---- the Goldenreap -------------------------------------------------------------------------------------------------

    private static volatile CreatureEntity reap, foe;
    private static volatile Vec3 stage;
    private static int leapt = -1, died = -1;

    /** Its hop from the first of its wind-up and its death, each frame a tick: {@code reap-hop-00}, {@code reap-death-00} and on. */
    private static boolean film(Minecraft mc, int t) {
        var server = mc.getSingleplayerServer();
        if (t == 0) {
            mc.setScreen(null);
            mc.options.hideGui = true;
            PartyShots.size(mc, 960, 600, 2);
            land(mc, Set.of(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS), 5000);
        }
        if (t == 200) server.execute(() -> stands(server.getPlayerList().getPlayer(mc.player.getUUID())));
        if (reap == null) return t > 400;
        if (stage != null && leapt < 0 && died < 0) server.execute(() -> {
            reap.spendMoves(Kind.MOW, Kind.SCYTHE);
            if (reap.getTarget() == null) reap.setTarget(foe);
            foe.setHealth(foe.getMaxHealth());
            if (t % 40 == 0) LOG.info("Shots: reap at {}, last move {}, target {}", t, reap.brain().lastMove(), reap.getTarget());
        });
        if (!(mc.level.getEntity(reap.getId()) instanceof CreatureEntity seen)) return died >= 0 || t > 700;
        if (leapt < 0 && seen.combatKind() == Kind.HUSK && seen.combatPhase() == MoveRules.Phase.TELL) leapt = t;
        if (leapt >= 0 && died < 0) {
            DevShots.shot(mc, String.format("reap-hop-%02d", t - leapt));
            if (t - leapt == 75) {
                died = t;
                server.execute(() -> {
                    reap.setHealth(1);
                    reap.invulnerableTime = 0;
                    reap.hurt(reap.damageSources().mobAttack(foe), 1000);
                });
            }
        } else if (died >= 0) DevShots.shot(mc, String.format("reap-death-%03d", t - died));
        return died >= 0 && t - died > 130 || t > 1500;
    }

    /** Clear ground (and no lair, where it would fight nobody), the two of them on it, and somebody beside it to look. */
    private static void stands(ServerPlayer p) {
        if (reap != null) return;
        ServerLevel level = p.serverLevel();
        BlockPos at = p.blockPosition();
        int floor = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) - 1;
        for (BlockPos b : BlockPos.betweenClosed(at.getX() - 11, floor, at.getZ() - 11, at.getX() + 11, floor + 8, at.getZ() + 11))
            level.setBlock(b, (b.getY() == floor ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState(), 2);
        stage = new Vec3(at.getX() + 0.5, floor + 1, at.getZ() + 0.5);
        CreatureEntity it = Primordia.CREATURE.get().create(level), other = Primordia.CREATURE.get().create(level);
        it.setGenome(APEXES.get(ArenaLand.FIELD));
        it.setRank(StageGoals.Rank.APEX);
        it.moveTo(stage.x - 5, stage.y, stage.z, -90, 0);
        other.setGenome(kin.getFirst());
        other.tame(p);
        other.setNoAi(true);
        for (CreatureEntity c : List.of(it, other)) {
            c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            c.setHealth(1000);
            c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        }
        other.moveTo(stage.x + 1, stage.y, stage.z, 90, 0);
        level.addFreshEntity(it);
        level.addFreshEntity(other);
        it.hurt(it.damageSources().mobAttack(other), 5);
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        p.teleportTo(level, stage.x, stage.y + 1.5, stage.z + 9, 180, 4);
        p.server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
        p.server.tickRateManager().setTickRate(4); // slow enough for a frame a tick
        foe = other;
        reap = it;
    }
}
