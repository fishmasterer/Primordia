package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.goods.Goods;
import dev.primordia.neoforge.stage.SkipToTribe;
import dev.primordia.neoforge.tribe.RivalCamps;
import dev.primordia.neoforge.tribe.RivalMusic;
import dev.primordia.neoforge.tribe.RivalRaids;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TotemBlock;
import dev.primordia.neoforge.tribe.TotemBlockEntity;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.util.ClearView;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * {@code -Pshots=tribe}: the Tribe stage as it plays, in real country. Founding at the Totem, the first kin, a camp
 * with its huts by day, at dusk and at night, every tab of the Totem's screen, the order wheel, a raid, two rival
 * camps, a chief's talk, a performance and the Journal. Development only.
 */
final class TribeShots {
    private TribeShots() {}

    private static final Logger LOG = LogUtils.getLogger();

    private record Step(int delay, BooleanSupplier ready, Runnable run) {}

    private static final List<Step> STEPS = new ArrayList<>();
    private static int next, due = 60, waited;
    private static volatile BlockPos totem;
    private static volatile UUID tribe;
    private static volatile List<RivalTribe> rivals = List.of();
    private static volatile int kin;

    /** Runs the scene; true once it is over. */
    static boolean run(Minecraft mc, int tick) {
        if (STEPS.isEmpty()) script(mc);
        mc.getToasts().clear();
        if (next >= STEPS.size()) return true;
        if (tick < due) return false;
        Step s = STEPS.get(next);
        if (s.ready != null && !s.ready.getAsBoolean() && waited++ < 600) { // a condition is given half a minute a look, ten minutes in all
            due = tick + 20;
            return false;
        }
        waited = 0;
        try {
            s.run.run();
        } catch (RuntimeException e) {
            LOG.error("Tribe shots: step {} failed", next, e);
        }
        next++;
        due = tick + (next < STEPS.size() ? STEPS.get(next).delay : 0);
        return false;
    }

    private static void step(int wait, Runnable run) { STEPS.add(new Step(wait, null, run)); }

    private static void when(BooleanSupplier ready, Runnable run) { STEPS.add(new Step(20, ready, run)); }

    private static void server(Minecraft mc, Consumer<ServerPlayer> job) {
        MinecraftServer server = mc.getSingleplayerServer();
        UUID me = mc.player.getUUID();
        if (server != null) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            try {
                if (p != null) job.accept(p);
            } catch (RuntimeException e) {
                LOG.error("Tribe shots: a server job failed", e);
            }
        });
    }

    private static void cmd(Minecraft mc, String... lines) {
        for (String line : lines) mc.player.connection.sendCommand(line);
    }

    private static void shot(Minecraft mc, String name) {
        LOG.info("Tribe shots: {}", name);
        DevShots.shot(mc, "tribe-" + name);
    }

    /**
     * Puts the player {@code dx, dy, dz} from a spot, looking at it a little above the ground. A picture from the ground is taken
     * from the nearest open place with a clear view of the spot, as the land there may be higher or lower.
     */
    private static void look(Minecraft mc, BlockPos at, double dx, double dy, double dz) {
        if (at == null) return;
        server(mc, p -> {
            Vec3 want = new Vec3(at.getX() + 0.5 + dx, at.getY() + dy, at.getZ() + 0.5 + dz), to = Vec3.atBottomCenterOf(at).add(0, 1.5, 0);
            Vec3 from = dy > 3 ? want : ClearView.of(p.serverLevel(), want, to).orElse(want);
            if (from != want) LOG.info("Tribe shots: stands at {} for {}", from, want);
            p.teleportTo(from.x, from.y, from.z);
            p.lookAt(EntityAnchorArgument.Anchor.EYES, to);
        });
    }

    private static void onFoot(Minecraft mc, boolean hud) {
        cmd(mc, "gamemode survival");
        mc.options.hideGui = !hud;
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    private static void fromAbove(Minecraft mc) {
        cmd(mc, "gamemode spectator");
        mc.options.hideGui = true;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
    }

    /** Opens the first kin's own page. */
    private static void meet(Minecraft mc) {
        if (mc.screen instanceof CampScreen camp) camp.meetFirst();
        else LOG.warn("Tribe shots: the Totem's screen is not open to meet a kin");
    }

    private static void page(Minecraft mc, CampShots.Page page) {
        if (mc.screen instanceof KinScreen one) one.onClose();
        if (mc.screen instanceof CampScreen camp) camp.show(page);
        else LOG.warn("Tribe shots: the Totem's screen is not open for {}", page);
    }

    private static void openTotem(Minecraft mc) {
        server(mc, p -> {
            if (p.serverLevel().getBlockEntity(totem) instanceof TotemBlockEntity be) Tribes.openScreen(p, be);
        });
    }

    private static void hut(Minecraft mc, String kind) {
        server(mc, p -> {
            Tribes.storeFood(p.server, tribe, 300);
            var stake = new TribeHuts.Stake(kind, tribe, 0, 0);
            List<BlockPos> spots = TribeHuts.suggestions(p.serverLevel(), stake);
            if (spots.isEmpty()) {
                LOG.warn("Tribe shots: no spot for a {}", kind);
                return;
            }
            var order = TribeHuts.stake(p, stake, spots.get(0));
            LOG.info("Tribe shots: {} at {}: {}", kind, spots.get(0), order.isPresent() && Building.finishNow(p.serverLevel(), order.get()));
        });
    }

    private static void grow(ServerPlayer p) {
        int n = 0;
        for (var m : TribeSavedData.get(p.server).get(tribe).orElseThrow().members())
            if (p.serverLevel().getEntity(m.id()) instanceof CreatureEntity c) {
                c.setAge(0);
                n++;
            }
        kin = n;
    }

    private static void script(Minecraft mc) {
        // ---- open country, and the founding -----------------------------------------------------------------------
        step(40, () -> {
            cmd(mc, "time set 1000", "difficulty normal", "gamemode survival",
                    "effect give @s minecraft:resistance infinite 4 true", "effect give @s minecraft:saturation infinite 0 true");
            server(mc, p -> {
                ServerLevel level = p.serverLevel();
                var found = level.findClosestBiome3d(h -> h.is(Biomes.PLAINS) || h.is(Biomes.MEADOW) || h.is(Biomes.SAVANNA), p.blockPosition(), 3000, 32, 64);
                BlockPos at = found == null ? p.blockPosition() : found.getFirst();
                level.getChunk(at.getX() >> 4, at.getZ() >> 4);
                at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
                p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 180, 0);
                LOG.info("Tribe shots: country at {} ({})", at, found == null ? "where we stood" : found.getSecond().unwrapKey().map(Object::toString).orElse("?"));
            });
        });
        step(200, () -> server(mc, p -> {
            ServerLevel level = p.serverLevel();
            SkipToTribe.prepare(p);
            BlockPos from = p.blockPosition();
            for (int go = 0; go < 6; go++) { // ground the founding takes: further off each time it is refused
                BlockPos here = from.offset(350 * go, 0, 120 * go);
                level.getChunk(here.getX() >> 4, here.getZ() >> 4);
                here = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, here);
                if (go > 0) p.teleportTo(level, here.getX() + 0.5, here.getY(), here.getZ() + 0.5, 180, 0);
                BlockPos nest = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, here.offset(2, 0, -5));
                level.setBlockAndUpdate(nest, Primordia.NEST.get().defaultBlockState());
                if (level.getBlockEntity(nest) instanceof NestBlockEntity n) n.claim(p);
                BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, here.offset(-2, 0, -5));
                level.setBlockAndUpdate(at, Primordia.TOTEM.get().defaultBlockState());
                level.setBlockAndUpdate(at.above(), Primordia.TOTEM.get().defaultBlockState().setValue(TotemBlock.HALF, DoubleBlockHalf.UPPER));
                if (!(level.getBlockEntity(at) instanceof TotemBlockEntity be)) continue;
                be.setPlacer(p.getUUID());
                var no = Tribes.foundingRefusal(p, be);
                LOG.info("Tribe shots: Totem at {}: {}", at, no.map(Object::toString).orElse("can be founded"));
                if (no.isEmpty() || go == 5) {
                    totem = at;
                    Tribes.openScreen(p, be);
                    break;
                }
                level.removeBlock(at.above(), false);
                level.removeBlock(at, false);
                level.removeBlock(nest, false);
            }
        }));
        step(60, () -> shot(mc, "01-found-a-tribe-screen"));
        step(10, () -> {
            server(mc, p -> {
                if (p.serverLevel().getBlockEntity(totem) instanceof TotemBlockEntity be) {
                    tribe = Tribes.found(p, be, "").map(Tribe::id).orElse(null);
                    Tribes.openScreen(p, be); // the screen that is open shows the founding
                }
                LOG.info("Tribe shots: founded {}", tribe);
                if (tribe != null) rivals = Rivals.appearAll(p.server, TribeSavedData.get(p.server).get(tribe).orElseThrow());
                LOG.info("Tribe shots: {} rivals", rivals.size());
                for (RivalTribe r : rivals) LOG.info("Tribe shots: rival {} of {} at {} {} {}", r.name(), r.members(), r.camp().x(), r.camp().y(), r.camp().z());
            });
        });
        step(50, () -> shot(mc, "02-the-founding"));
        step(100, () -> {
            mc.setScreen(null);
            onFoot(mc, true);
            look(mc, totem, 0, 0, 7);
        });
        step(30, () -> shot(mc, "03-just-founded"));
        // ---- the first kin: the game's own clock, run fast --------------------------------------------------------
        step(10, () -> cmd(mc, "tick rate 100"));
        when(() -> {
            server(mc, TribeShots::grow);
            return kin >= 4;
        }, () -> cmd(mc, "tick rate 20"));
        step(60, () -> {
            server(mc, TribeShots::grow);
            look(mc, totem, 3, 0, 8);
        });
        step(100, () -> shot(mc, "04-first-kin-and-a-bare-totem"));
        // ---- a camp: the huts a chief has by the middle of the stage, each on the first spot the game suggests -----
        for (String kind : List.of("den", "larder", "watch_post", "drum_circle", "armoury", "mender")) {
            step(20, () -> hut(mc, kind));
            step(140, () -> { });
        }
        step(20, () -> server(mc, p -> {
            Evolution.set(p, Evolution.get(p).addDna(600));
            for (int i = 0; i < 4; i++) {
                Tribes.storeFood(p.server, tribe, 300);
                LOG.info("Tribe shots: paid kin {}", Tribes.hatchPaid(p, tribe));
            }
            List<String> bodies = List.of("biped", "hexapod");
            for (int i = 0; i < bodies.size(); i++) {
                CreatureEntity c = Primordia.CREATURE.get().create(p.serverLevel());
                c.setGenome(Presets.ALL.get(bodies.get(i)).apply(p.getUUID()));
                c.moveTo(totem.getX() + 3 + 2 * i, totem.getY(), totem.getZ() + 4);
                p.serverLevel().addFreshEntity(c);
                c.tame(p);
                LOG.info("Tribe shots: companion {} joined {}", bodies.get(i), Tribes.adopt(p, c));
            }
            Tribes.storeFood(p.server, tribe, 600);
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Primordia.BONE_WHISTLE.get()));
        }));
        step(40, () -> server(mc, TribeShots::grow));
        step(600, () -> { // half a minute of the camp at work before anything is pictured
            onFoot(mc, true);
            look(mc, totem, 2, 0, 12);
        });
        step(60, () -> shot(mc, "05-camp-on-foot-with-hud"));
        step(10, () -> look(mc, totem, -9, 0, 4));
        step(60, () -> shot(mc, "06-camp-on-foot-other-side"));
        step(10, () -> {
            fromAbove(mc);
            look(mc, totem, 0, 16, 26);
        });
        step(80, () -> shot(mc, "07-camp-from-above"));
        step(10, () -> look(mc, totem, 4, 2.2, 6));
        step(60, () -> shot(mc, "08-members-up-close"));
        // ---- the Totem's screen ----------------------------------------------------------------------------------
        step(10, () -> {
            onFoot(mc, true);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            look(mc, totem, 0, 0, 3);
        });
        step(30, () -> openTotem(mc));
        step(10, () -> {
            mc.getWindow().setWindowed(1708, 960);
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
        });
        for (CampShots.Page page : CampShots.Page.values()) {
            String is = page.name().toLowerCase(java.util.Locale.ROOT);
            step(30, () -> page(mc, page));
            step(50, () -> shot(mc, "1" + page.ordinal() + "-totem-" + is));
        }
        // Each rival by itself, as after a click on its picture; then all of them again.
        step(20, () -> page(mc, CampShots.Page.RIVALS));
        for (int i = 0; i < 5; i++) {
            int n = i;
            step(20, () -> { if (mc.screen instanceof CampScreen camp && n < camp.ids().size()) camp.near(n); });
            step(50, () -> shot(mc, "14-totem-rival-" + n));
        }
        step(20, () -> meet(mc));
        step(60, () -> shot(mc, "17-one-kin"));
        step(10, () -> {
            if (mc.screen instanceof KinScreen one) one.step(1);
        });
        step(60, () -> shot(mc, "17-next-kin"));
        // The same at the smallest window, and at dusk.
        step(10, () -> {
            mc.getWindow().setWindowed(640, 480);
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
        });
        for (CampShots.Page page : CampShots.Page.values()) {
            step(20, () -> page(mc, page));
            step(40, () -> shot(mc, "1" + page.ordinal() + "-totem-small-" + page.name().toLowerCase(java.util.Locale.ROOT)));
        }
        step(20, () -> meet(mc));
        step(60, () -> shot(mc, "17-one-kin-small"));
        step(10, () -> {
            mc.getWindow().setWindowed(1708, 960);
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
            cmd(mc, "time set 12700");
        });
        step(20, () -> meet(mc));
        step(60, () -> shot(mc, "17-one-kin-dusk"));
        for (CampShots.Page page : List.of(CampShots.Page.KIN, CampShots.Page.RIVALS)) {
            step(40, () -> page(mc, page));
            step(50, () -> shot(mc, "1" + page.ordinal() + "-totem-dusk-" + page.name().toLowerCase(java.util.Locale.ROOT)));
        }
        step(10, () -> cmd(mc, "time set 6000"));
        step(10, () -> mc.setScreen(new ActionWheelScreen()));
        step(40, () -> shot(mc, "15-order-wheel"));
        step(10, () -> {
            mc.setScreen(null);
            PlayerFormClient.openJournal();
        });
        step(60, () -> shot(mc, "16-journal"));
        // ---- evening, night and a raid ---------------------------------------------------------------------------
        step(10, () -> {
            mc.setScreen(null);
            onFoot(mc, true);
            cmd(mc, "time set 12300");
            look(mc, totem, 3, 0, 11);
        });
        step(500, () -> shot(mc, "20-dusk-at-the-fire"));
        step(10, () -> look(mc, totem, -6, 1, 7));
        step(60, () -> shot(mc, "21-dusk-other-side"));
        step(10, () -> cmd(mc, "time set 15000"));
        step(400, () -> shot(mc, "22-night-in-camp"));
        step(10, () -> {
            look(mc, totem, 2, 0, 10);
            server(mc, p -> {
                Tribe t = TribeSavedData.get(p.server).get(tribe).orElseThrow();
                Rivals.of(p.server, tribe).stream().filter(r -> !r.won() && !r.nether()).reduce((a, b) -> b)
                        .ifPresent(r -> RivalRaids.start(p.server, t, r, 200));
            });
        });
        step(120, () -> shot(mc, "23-raid-warning"));
        step(260, () -> shot(mc, "24-raid-arrives"));
        step(160, () -> shot(mc, "25-raid-fight"));
        step(200, () -> shot(mc, "26-raid-later"));
        step(10, () -> cmd(mc, "primordia test clear", "time set 1000"));
        // ---- rival camps ------------------------------------------------------------------------------------------
        for (int which : new int[]{0, 4}) {
            String tag = which == 0 ? "3" : "4";
            step(100, () -> server(mc, p -> {
                if (rivals.size() <= which) return;
                RivalTribe r = Rivals.of(p.server, tribe).stream().filter(x -> x.id().equals(rivals.get(which).id())).findFirst().orElse(rivals.get(which));
                ServerLevel level = p.serverLevel();
                level.getChunk(r.camp().x() >> 4, r.camp().z() >> 4);
                BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(r.camp().x(), 0, r.camp().z() + 14));
                p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 180, 5);
            }));
            step(300, () -> server(mc, p -> { // the camp is built once its ground is loaded; then read where it stands
                RivalTribe r = Rivals.of(p.server, tribe).stream().filter(x -> x.id().equals(rivals.get(which).id())).findFirst().orElseThrow();
                List<RivalTribe> now = new ArrayList<>(rivals);
                now.set(which, r);
                rivals = now;
                LOG.info("Tribe shots: camp of {} at {} {} {}, mood {}", r.name(), r.camp().x(), r.camp().y(), r.camp().z(), Rivals.meter(p.server, r));
            }));
            step(40, () -> {
                onFoot(mc, true);
                look(mc, camp(which), 2, 0, 13);
            });
            step(80, () -> shot(mc, tag + "0-rival-camp-on-foot"));
            step(10, () -> {
                fromAbove(mc);
                look(mc, camp(which), 0, 14, 24);
            });
            step(80, () -> shot(mc, tag + "1-rival-camp-from-above"));
            step(10, () -> look(mc, camp(which), 3, 2.2, 5));
            step(60, () -> shot(mc, tag + "2-rival-members-up-close"));
        }
        // The last camp pictured is the hostile one; go back to the first for the talk and the music.
        step(10, () -> {
            onFoot(mc, true);
            look(mc, camp(0), 1, 0, 6);
            cmd(mc, "time set 1000");
        });
        step(200, () -> server(mc, p -> {
            CreatureEntity chief = RivalCamps.chief(p.server, rivals.get(0).id());
            LOG.info("Tribe shots: chief {}", chief);
            if (chief != null) RivalCamps.chiefTalk(p, chief);
        }));
        step(50, () -> shot(mc, "50-rival-chief-talk"));
        step(10, () -> {
            mc.setScreen(null);
            server(mc, p -> {
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Goods.HIDE_DRUM.get()));
                p.getInventory().add(new ItemStack(Goods.REED_FLUTE.get()));
                p.getInventory().add(new ItemStack(Goods.TUSK_HORN.get()));
                RivalMusic.forTestsRun(p.server, p.getUUID(), rivals.get(0).id(), 4);
            });
        });
        step(70, () -> shot(mc, "51-performance-their-call"));
        step(45, () -> shot(mc, "52-performance-your-answer"));
        step(60, () -> shot(mc, "53-performance-later"));
        step(200, () -> shot(mc, "54-performance-end"));
        step(40, () -> LOG.info("Tribe shots: done"));
    }

    private static BlockPos camp(int which) {
        if (rivals.size() <= which) return totem;
        var c = rivals.get(which).camp();
        return new BlockPos(c.x(), c.y(), c.z());
    }
}
