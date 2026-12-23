package dev.primordia.neoforge.voyage;

import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.core.wild.GiantLoop;
import dev.primordia.core.wild.PlanetNatives;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.Ticks;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The giant that walks round a generated planet (docs/generated-planets.md, "Life in grades"). Where it is follows from
 * the time ({@link GiantLoop}), so there is no creature until somebody is near, and none is ever saved. It hunts nobody.
 * A team that has fed it may ride it, as many as like, and whoever hurts it has a giant's fight. Only the day the last
 * one fell is kept ({@link Voyage.Data}).
 */
public final class PlanetGiants {
    private PlanetGiants() {}

    /** What a team has done with the giant that now walks a planet: followed by the day the one before it fell. */
    private static final String FED = "giant_fed:";
    /** Ticks between looks at what people hold on the planet. */
    private static final int LOOK_AGAIN = 200;
    /** Ticks it leaves a fight alone for, once that has led it too far off. */
    private static final int LET_GO = 100;
    private static final double FASTEST = 0.3, CLIMB = 0.35;

    /** One planet's giant while the server runs. */
    private static final class Walk {
        GiantLoop loop;
        List<GiantLoop.Held> held;
        long looked;
        UUID giant;
        long peaceUntil;
        double wasAlong;
    }

    private static final ServerScoped<Map<String, Walk>> WALKS = ServerScoped.of(HashMap::new); // memory-only: worked out again from the recipe and the time

    static void register() {
        WorldClock.everyPlayer(20, PlanetGiants::second);
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && c.roams() && c.level() instanceof PlanetLevel level)
                Voyage.Data.get(level.getServer()).giantFell(id(level), WorldClock.day(level.getServer()));
        });
        // Nobody is kept on the back of a giant that won't be there when they come back.
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity().getVehicle() instanceof CreatureEntity c && c.roams()) e.getEntity().stopRiding();
        });
    }

    private static String id(PlanetLevel level) {
        return level.dimension().location().toString();
    }

    // ---- where it is ------------------------------------------------------------------------------------------

    /** The way the giant walks now, round everything people hold there. */
    public static GiantLoop loop(PlanetLevel level) {
        return walk(level).loop;
    }

    private static Walk walk(PlanetLevel level) {
        Walk w = WALKS.get().computeIfAbsent(id(level), k -> new Walk());
        long now = level.getGameTime();
        if (w.loop != null && now - w.looked < LOOK_AGAIN && now >= w.looked) return w;
        w.looked = now;
        List<GiantLoop.Held> held = held(level);
        if (w.loop == null || !held.equals(w.held)) {
            w.held = held;
            w.loop = GiantLoop.of(level.recipe(), held);
        }
        return w;
    }

    /** The claimed chunks and the colonies of a planet. */
    private static List<GiantLoop.Held> held(PlanetLevel level) {
        List<GiantLoop.Held> out = new ArrayList<>();
        RuntimePlanets.claimed(level.getServer(), level.recipe().id()).stream().sorted().forEach(c ->
                out.add(new GiantLoop.Held(ChunkPos.getX(c) * 16 + 8, ChunkPos.getZ(c) * 16 + 8, 12)));
        for (var o : Voyage.Data.get(level.getServer()).allOutposts())
            if (o.dim().equals(id(level))) out.add(new GiantLoop.Held(o.x(), o.z(), TerraRules.REACH));
        // Rises were laid clear of the line as it was first drawn; bent round somebody's land, it must miss them too.
        if (!out.isEmpty()) for (var r : level.recipe().depth().rises()) out.add(new GiantLoop.Held(r.x(), r.z(), r.reach()));
        return out;
    }

    /** Whether a giant walks this planet today. */
    public static boolean walks(PlanetLevel level) {
        return PlanetNatives.giant(level.recipe()).isPresent()
                && GiantLoop.walks(Voyage.Data.get(level.getServer()).giantFellOn(id(level)), WorldClock.day(level.getServer()));
    }

    /** Once a second for each player: near where the giant is, it is there. */
    static void second(ServerPlayer p) {
        if (!(p.level() instanceof PlanetLevel level) || p.isSpectator() || !walks(level)) return;
        Walk w = walk(level);
        GiantLoop.Spot at = w.loop.at(w.loop.along(level.getGameTime()));
        if (Math.hypot(at.x() - p.getX(), at.z() - p.getZ()) <= GiantLoop.NEAR) appear(level, w, at);
    }

    /** The giant at its place on the line, made if it isn't in the world. Null where its chunk isn't running. */
    private static CreatureEntity appear(PlanetLevel level, Walk w, GiantLoop.Spot at) {
        if (w.giant != null && level.getEntity(w.giant) instanceof CreatureEntity there && there.isAlive()) {
            if (level.isPositionEntityTicking(there.blockPosition())) return there;
            there.discard(); // left behind where nothing moves
        }
        BlockPos pos = BlockPos.containing(at.x(), level.getSeaLevel(), at.z());
        if (!level.isPositionEntityTicking(pos)) return null;
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        PlanetRecipe recipe = level.recipe();
        c.setRoams();
        c.setGenome(WildSpawns.designForNative(recipe, PlanetNatives.giant(recipe).orElseThrow()));
        c.setRank(StageGoals.Rank.GIANT);
        place(level, c, at);
        w.giant = c.getUUID();
        w.wasAlong = w.loop.nearest(at.x(), at.z());
        level.addFreshEntity(c);
        return c;
    }

    private static void place(PlanetLevel level, CreatureEntity c, GiantLoop.Spot at) {
        int x = (int) Math.floor(at.x()), z = (int) Math.floor(at.z());
        float yaw = yaw(at.dx(), at.dz());
        c.teleportTo(at.x(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), at.z());
        c.setYRot(yaw);
        c.setYHeadRot(yaw);
        c.setYBodyRot(yaw);
    }

    private static float yaw(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    // ---- walking ----------------------------------------------------------------------------------------------

    /** Every tick of the giant itself. */
    public static void tick(CreatureEntity c) {
        if (!c.isAlive()) return;
        if (!(c.level() instanceof PlanetLevel level)) {
            c.discard();
            return;
        }
        Walk w = walk(level);
        if (!c.getUUID().equals(w.giant)) {
            c.discard();
            return;
        }
        GiantLoop loop = w.loop;
        double along = loop.nearest(c.getX(), c.getZ());
        LivingEntity foe = c.getTarget();
        if (foe != null) {
            // It fights where it was met: never off across the map, and never on ground somebody holds.
            boolean led = loop.from(c.getX(), c.getZ()) > GiantLoop.LEASH || loop.held(c.getX(), c.getZ(), 6);
            if (led) w.peaceUntil = level.getGameTime() + LET_GO;
            if (level.getGameTime() < w.peaceUntil) c.setTarget(null);
            else {
                c.ejectPassengers();
                w.wasAlong = along;
                return;
            }
        }
        if (Ticks.every(c, 20) && c.getPassengers().isEmpty() && level.getNearestPlayer(c, GiantLoop.GONE) == null) {
            c.discard();
            return;
        }
        if (c.isNoAi()) return;
        double behind = loop.ahead(along, loop.along(level.getGameTime()));
        if (Ticks.every(c, 100)) {
            // Shut in by something it can't climb: on past it.
            if (behind > 24 && loop.ahead(w.wasAlong, along) < 2) place(level, c, loop.at(along + 12));
            w.wasAlong = along;
        }
        step(c, loop.at(along + 4), loop.length() / GiantLoop.LAP * (1 + behind / 8));
    }

    /** One tick's walk towards a spot, up whatever is in the way and gently down again. */
    private static void step(CreatureEntity c, GiantLoop.Spot to, double pace) {
        c.getNavigation().stop();
        double dx = to.x() - c.getX(), dz = to.z() - c.getZ(), far = Math.hypot(dx, dz), v = Math.max(0, Math.min(FASTEST, pace));
        double y = c.getDeltaMovement().y;
        if (far > 0.1 && v > 0) {
            if (c.horizontalCollision) y = CLIMB;
            float turned = net.minecraft.util.Mth.approachDegrees(c.getYRot(), yaw(dx, dz), 4);
            c.setYRot(turned);
            c.setYBodyRot(turned);
            c.setDeltaMovement(dx / far * v, Math.max(y, -0.4), dz / far * v);
        } else c.setDeltaMovement(0, Math.max(y, -0.4), 0);
        c.resetFallDistance();
        c.hasImpulse = true;
    }

    // ---- feeding and riding -----------------------------------------------------------------------------------

    private static String fedMark(PlanetLevel level) {
        return FED + Voyage.Data.get(level.getServer()).giantFellOn(id(level));
    }

    /** Whether a player's team has fed the giant that walks this planet now. */
    public static boolean knows(PlanetLevel level, ServerPlayer p) {
        return Voyage.Data.get(level.getServer()).teamFinds(Galaxies.team(p), id(level)).contains(fedMark(level));
    }

    /** A player uses something, or an empty hand, on the giant. */
    public static InteractionResult use(CreatureEntity c, ServerPlayer p, ItemStack stack) {
        if (!(c.level() instanceof PlanetLevel level) || c.getTarget() != null || p.isSpectator()) return InteractionResult.PASS;
        String name = c.getName().getString();
        if (stack.isEmpty()) {
            if (!knows(level, p)) Notify.bar(p, Notify.Tone.HINT, "voyage.life.giant.stranger", name);
            else if (!p.isSecondaryUseActive()) p.startRiding(c);
            return InteractionResult.SUCCESS;
        }
        if (!stack.has(DataComponents.FOOD)) return InteractionResult.PASS;
        if (!c.diet().accepts(CreatureEntity.isMeat(stack))) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.life.giant.wrong_food", name);
            return InteractionResult.SUCCESS;
        }
        stack.consume(1, p);
        c.playEat();
        dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.EAT);
        level.broadcastEntityEvent(c, (byte) 7); // hearts
        if (Voyage.Data.get(level.getServer()).addTeamFind(Galaxies.team(p), id(level), fedMark(level)))
            Notify.event(p, "voyage", "voyage.life.giant.fed", name);
        else Notify.bar(p, Notify.Tone.NOTE, "voyage.life.giant.fed_again", name);
        return InteractionResult.SUCCESS;
    }

    /** Where a rider sits, from the first one's place: two abreast along its back, the first alone in front. */
    public static Vec3 seat(CreatureEntity c, int rider) {
        if (rider <= 0) return Vec3.ZERO;
        double w = c.getBbWidth();
        return new Vec3((rider & 1) == 0 ? 0.18 * w : -0.18 * w, 0, -0.22 * w * ((rider + 1) / 2)).yRot((float) Math.toRadians(-c.getYRot()));
    }

    /** Where somebody getting off stands: on the ground beside it. */
    public static Vec3 beside(CreatureEntity c, LivingEntity rider) {
        double a = Math.toRadians(c.getYRot()), out = c.getBbWidth() / 2 + 0.8;
        for (int side : new int[]{1, -1}) {
            double x = c.getX() + Math.cos(a) * out * side, z = c.getZ() + Math.sin(a) * out * side;
            int y = c.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
            if (Math.abs(y - c.getY()) > 4) continue;
            Vec3 at = new Vec3(x, y, z);
            if (c.level().noCollision(rider, rider.getDimensions(rider.getPose()).makeBoundingBox(at))) return at;
        }
        return new Vec3(c.getX(), c.getBoundingBox().maxY, c.getZ());
    }

    // ---- tests ------------------------------------------------------------------------------------------------

    /** The giant, brought to its place whoever is near. */
    public static CreatureEntity forTestsAppear(PlanetLevel level) {
        Walk w = walk(level);
        return appear(level, w, w.loop.at(w.loop.along(level.getGameTime())));
    }

    public static void forTestsLookAgain(PlanetLevel level) {
        walk(level).looked = Long.MIN_VALUE / 2;
    }

    public static void forTestsFell(PlanetLevel level, long day) {
        Voyage.Data.get(level.getServer()).giantFell(id(level), day);
    }

    public static void forTestsUse(Player p, CreatureEntity c, ItemStack stack) {
        use(c, (ServerPlayer) p, stack);
    }
}
