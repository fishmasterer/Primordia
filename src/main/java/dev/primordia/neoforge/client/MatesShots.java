package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.voyage.AboardBodies;
import dev.primordia.neoforge.voyage.Berths;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** {@code -Pshots=mates}: creatures that crew a ship: their screen, each at its station, one asleep, and what they do when the ship is hit. */
final class MatesShots {
    private MatesShots() {}

    private static final String[] NAMES = {"Bramble", "Pip", "Gnarl", "Fen", "Quill", "Ash", "Burr", "Moss", "Tansy", "Reed"};
    private static ShipEntity ship;
    private static int plot;
    private static final List<UUID> CREW = new ArrayList<>();

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        mc.getToasts().clear();
        UUID me = mc.player.getUUID();
        java.util.function.Consumer<java.util.function.Consumer<ServerPlayer>> on = what -> server.execute(() -> {
            try {
                what.accept(server.getPlayerList().getPlayer(me));
            } catch (RuntimeException | AssertionError e) {
                LogUtils.getLogger().error("Shots: shipmates", e);
            }
        });
        int t = tick < 153 ? tick : tick < 453 ? -1 : tick - 300; // after the screen they get to where they work
        switch (t) {
            case 40 -> on.accept(MatesShots::build);
            case 120 -> on.accept(p -> Interiors.forTestsUse(p, Rooms.Piece.NEST));
            case 150 -> DevShots.shot(mc, "mates-screen");
            case 152 -> mc.setScreen(null);
            case 155 -> on.accept(p -> see(p, "cook"));
            case 185 -> DevShots.shot(mc, "mates-cook");
            case 190 -> on.accept(p -> see(p, "medic"));
            case 220 -> DevShots.shot(mc, "mates-medic");
            case 225 -> on.accept(p -> see(p, "lookout"));
            case 255 -> DevShots.shot(mc, "mates-lookout");
            case 260 -> on.accept(p -> {
                p.server.overworld().setDayTime(18000);
                Berths.forTestsSecond(p.server, plot);
            });
            case 640 -> on.accept(p -> see(p, "cook"));
            case 670 -> DevShots.shot(mc, "mates-asleep");
            case 675 -> on.accept(p -> {
                ship.knock(PowerSystem.ENGINES);
                ship.forTestsHit();
                Berths.forTestsSecond(p.server, plot);
                see(p, "engineer");
            });
            case 690 -> DevShots.shot(mc, "mates-run");
            case 790 -> on.accept(p -> see(p, "engineer"));
            case 815 -> DevShots.shot(mc, "mates-engineer");
            case 830 -> mc.stop();
            default -> {}
        }
    }

    /** Stands where the one with this job is seen, looking at it. */
    private static void see(ServerPlayer p, String job) {
        UUID id = Berths.mates(p.server, plot).stream().filter(m -> m.job().filter(j -> j.id().equals(job)).isPresent()).findFirst().orElseThrow().id();
        CreatureEntity b = AboardBodies.forTestsIn(plot).stream().filter(x -> x.aboard().forTestsId().equals(id)).findFirst().orElseThrow();
        LogUtils.getLogger().info("Shots: {} at {}: {}", job, b.position(), b.aboard().forTestsSays());
        ServerLevel in = p.serverLevel();
        Vec3 at = b.position().add(0, 0.8, 0), best = at.add(2, 1, 0);
        double score = -1;
        for (int a = 0; a < 48; a++) for (double r = 1.8; r < 5; r += 0.4) {
            Vec3 eye = at.add(Math.cos(a * Math.PI / 24) * r, 0.8, Math.sin(a * Math.PI / 24) * r);
            if (!in.getBlockState(net.minecraft.core.BlockPos.containing(eye)).isAir()
                    || b.getBoundingBox().inflate(0.4).contains(eye) || !clear(in, p, eye, at.add(0.5, 0, 0)) || !clear(in, p, eye, at.add(-0.5, 0, 0)) || !clear(in, p, eye, at.add(0, 0, 0.5)) || !clear(in, p, eye, at.add(0, 0, -0.5))
                    || in.clip(new ClipContext(eye, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) continue;
            double front = eye.subtract(at).normalize().dot(Vec3.directionFromRotation(0, b.getYRot() + 60));
            double s = 4 - Math.abs(r - 3.2) + front;
            if (s > score) {
                score = s;
                best = eye;
            }
        }
        Vec3 to = at.subtract(best);
        p.teleportTo(in, best.x, best.y - p.getEyeHeight(), best.z, (float) Math.toDegrees(Math.atan2(-to.x, to.z)), (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z))));
    }

    private static boolean clear(ServerLevel in, ServerPlayer p, Vec3 from, Vec3 to) {
        return in.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
    }

    private static void build(ServerPlayer p) {
        p.server.overworld().setDayTime(6000);
        ShipLayout l = ShipLayout.decode("m1|Haven|-,-|ward_shield|heavy_gear=101,301,206;tool_mount=204;nova_engine=110,310,120,320;far_drive=210;truss=111,311,012,412,121,321,222;"
                + "great_reactor=211;wing=9124,512;great_hold=112,312;quarters=212;galley=213;sick_bay=214;bunk_room=215,216;pen=114;bay_door=314;hardpoint=116,316;bridge=217;long_tank=221;plating=223;engine_station=224;fin=232;ward_shield=234;docking_collar=0144").orElseThrow();
        ship = ShipTools.forTestsShip(p, p.server.overworld(), p.blockPosition().offset(6, 0, 6), l.withName("Curlew"));
        ship.bay().setItem(0, new ItemStack(Items.BREAD, 40));
        var bodies = List.copyOf(Presets.ALL.values());
        List<UUID> all = new ArrayList<>();
        for (int i = 0; i < NAMES.length; i++) {
            CreatureEntity k = Primordia.CREATURE.get().create(p.serverLevel());
            k.setGenome(bodies.get(i % bodies.size()).apply(UUID.randomUUID()));
            k.moveTo(p.getX(), p.getY(), p.getZ());
            k.tame(p);
            k.setGivenName(NAMES[i]);
            all.add(k.getUUID());
            CreatureStorage.store(p, k, true);
        }
        if (!Interiors.enter(p, ship)) throw new IllegalStateException("Not let in");
        plot = Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().plot();
        for (UUID id : all) if (Berths.forTestsAdd(p, id).isEmpty()) CREW.add(id);
        String[] jobs = {"cook", "medic", "engineer", "lookout", "gunner", "loader"};
        for (int i = 0; i < CREW.size(); i++) Berths.forTestsJob(p.server, plot, CREW.get(i), "");
        for (int i = 0; i < CREW.size(); i++) Berths.forTestsJob(p.server, plot, CREW.get(i), jobs[i % jobs.length]);
        p.setGameMode(GameType.SPECTATOR);
        for (var m : Berths.mates(p.server, plot)) LogUtils.getLogger().info("Shots: {} is {} with {}", m.name(), m.job(), m.pips());
    }
}
