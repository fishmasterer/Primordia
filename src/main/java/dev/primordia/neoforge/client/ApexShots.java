package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.Arena;
import dev.primordia.neoforge.arena.Arenas;
import dev.primordia.neoforge.arena.Grants;
import dev.primordia.neoforge.arena.TestFights;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.ApexDesigns;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * {@code -Pshots=apexes}, and a part of the release ones: fights in the apexes' own arenas. The Dunesting Tyrant's solid body walked into, the edge's
 * curtain, the Screeback on each of its grounds, the Tidecrown Elder's own moves one by one, the water of the Miremother and the Wreckback,
 * and the Screeback beaten: the scene that gives its move, and the music after it.
 */
final class ApexShots {
    private ApexShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private record Fight(String land, int length) {}

    private static final int EACH = 300;
    private static final List<Kind> ELDER = List.of(Kind.RIPTIDE, Kind.CROWN_DIVE, Kind.TIDE_RING);
    private static final List<Fight> FIGHTS = List.of(new Fight("desert", 400), new Fight("hills", 900), new Fight("reef", 60 + EACH * ELDER.size()),
            new Fight("swamp", 300), new Fight("coast", 300), new Fight("grant", 620));

    private static int fight, from = -1, asked = -1, left = -1;
    private static volatile boolean on;
    private static volatile int boss = -1;
    private static String said = "";

    /** One client tick in the world. True once all of it is taken. */
    static boolean run(Minecraft mc, int now) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return false;
        mc.getToasts().clear();
        if (fight >= FIGHTS.size()) return true;
        UUID me = mc.player.getUUID();
        Fight f = FIGHTS.get(fight);
        if (asked < 0) {
            asked = now;
            on = false;
            boss = -1;
            server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(me);
                server.setDifficulty(Difficulty.NORMAL, true);
                p.setData(Primordia.FORM, Forms.get(p).withStage(dev.primordia.core.stage.Stage.CREATURE));
                Genome g = Presets.ALL.get("starter").apply(p.getUUID());
                Forms.set(p, Optional.of(g));
                p.setGameMode(GameType.SURVIVAL);
                LOG.info("Shots: to the arena of {}: {}", f.land, f.land.equals("grant")
                        ? Grants.forTestsBegin(List.of(p), ApexDesigns.Lair.HILLS, ApexDesigns.load(server.overworld(), ApexDesigns.Lair.HILLS.design), List.of(g), false) : TestFights.start(p, f.land));
            });
        }
        if (from < 0) {
            if (now % 10 == 0) server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(me);
                Arena a = Arenas.forTestsArena(p);
                if (Arenas.phase(p).orElse(null) == Arena.Phase.FIGHT && a != null && a.apex() != null) {
                    boss = a.apex().getId();
                    on = true;
                }
            });
            if (now - asked > 6000) {
                LOG.warn("Shots: no fight in the arena of {}", f.land);
                next();
            }
            if (!on || !(mc.level.getEntity(boss) instanceof CreatureEntity)) return false;
            from = now + 60;
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
        if (left >= 0) {
            if (now - left > 80) next();
            return false;
        }
        int t = now - from;
        if (t < 0) return false;
        boolean edge = f.land.equals("hills") && t < 100;
        if (edge) {
            mc.player.setYRot(0); // out over the edge, which is straight ahead
            mc.player.setXRot(5);
        } else if (mc.level.getEntity(boss) instanceof CreatureEntity seen) {
            Vec3 to = seen.position().add(0, seen.getBbHeight() * 0.5, 0).subtract(mc.player.getEyePosition());
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-to.x, to.z)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())));
        }
        // Straight into its body, as a player would walk.
        mc.options.keyUp.setDown(f.land.equals("desert"));
        server.execute(() -> serve(server.getPlayerList().getPlayer(me), f, t));
        if (t > 0 && t % (edge ? 30 : 10) == 0) DevShots.shot(mc, "apex-" + f.land + "-" + String.format("%03d", t));
        if (t >= f.length) {
            mc.options.keyUp.setDown(false);
            left = now;
            server.execute(() -> Arenas.leave(server.getPlayerList().getPlayer(me)));
        }
        return false;
    }

    private static void next() {
        fight++;
        from = asked = left = -1;
        said = "";
    }

    private static void put(Arena a, ServerPlayer p, double x, double z) {
        Vec3 at = a.at(x + 0.5, a.plan().ground((int) x, (int) z), z + 0.5);
        p.teleportTo(p.serverLevel(), at.x, at.y, at.z, p.getYRot(), p.getXRot());
    }

    private static void wear(CreatureEntity b, ServerPlayer p, double share) {
        b.setHealth((float) (b.getMaxHealth() * share) + 1);
        b.invulnerableTime = 0;
        b.hurt(p.damageSources().playerAttack(p), 1);
    }

    private static void serve(ServerPlayer p, Fight f, int t) {
        try {
            Arena a = Arenas.forTestsArena(p);
            CreatureEntity b = a == null ? null : a.apex();
            if (b == null) return;
            p.setHealth(p.getMaxHealth());
            p.setAirSupply(p.getMaxAirSupply());
            Vec3 bp = a.inPlan(b.position());
            switch (f.land) {
                case "desert" -> { if (t == 1) wear(b, p, 1); }
                case "hills" -> {
                    if (t == 1) put(a, p, 0, 45);
                    if (t == 30 || t == 90) LOG.info("Shots: {} motes of the edge", Arenas.forTestsEdge(p));
                    if (t == 100) {
                        put(a, p, -6, 20);
                        wear(b, p, 0.6);
                    }
                    if (t == 320 || t == 660) { // after it, to the ground it took
                        var g = a.plan().grounds().get(t == 320 ? 0 : 1);
                        put(a, p, g.x() - 5, g.z() + 4);
                    }
                    if (t == 480) wear(b, p, 0.3);
                }
                case "grant" -> { if (t == 20) Grants.forTestsWin(List.of(p)); }
                case "reef" -> {
                    int i = Math.max(0, Math.min(ELDER.size() - 1, (t - 60) / EACH));
                    for (Kind k : ELDER) if (k != ELDER.get(i)) b.spendMoves(k);
                    b.spendMoves(Kind.CHARGE);
                    if (t == 1) wear(b, p, 1);
                }
                default -> { if (t == 1) wear(b, p, 1); }
            }
            if (t % 40 == 20 && !f.land.equals("grant")) { // blows are exchanged, so that its brain runs
                b.invulnerableTime = 0;
                b.hurt(p.damageSources().playerAttack(p), 1);
            }
            String now = "phase " + b.phase().now() + ", " + (b.combatPhase() == Phase.NONE ? "no move" : b.combatKind() + " " + b.combatPhase()) + (b.ground().shut() ? ", shut" : "");
            if (!now.equals(said) || t % 50 == 0) LOG.info("Shots: {} at {}: {}, it at {}, {} off", f.land, t, now, bp, String.format("%.1f", Math.hypot(b.getX() - p.getX(), b.getZ() - p.getZ())));
            said = now;
        } catch (RuntimeException e) {
            LOG.error("Shots: {} at {}", f.land, t, e);
        }
    }
}
