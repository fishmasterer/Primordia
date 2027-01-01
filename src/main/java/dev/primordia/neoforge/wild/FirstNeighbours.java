package dev.primordia.neoforge.wild;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.SocialRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.moment.Sleeps;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The world shows it first (onboarding step 4). A new creature's first neighbours: a friendly plant-eating herd placed
 * 30 to 50 blocks from where the player first stands on land. One curious member walks up and displays at the
 * player, opening the Impress itself, which is how Spore teaches socialising. It doesn't once they lead a tribe or a town. Idle herd members also trade displays
 * with each other now and then, so a player sees Call, Dance, Flare and Glow before being asked for one.
 */
public final class FirstNeighbours {
    private FirstNeighbours() {}

    /** The journal mark set once a player's neighbours have been placed (or could not be, and were given up). */
    public static final String MARK = "world:neighbours";
    public static final int MIN_DISTANCE = 30, MAX_DISTANCE = 50, HERD_SIZE = 3;
    /** How long the curious one keeps trying to reach the player before it loses interest. */
    static final long CURIOUS_TICKS = 20 * 120;
    /** How close it comes before it displays. */
    static final double DISPLAY_RANGE = 5;

    /** A curious herd member heading for its player. */
    record Curious(UUID player, long until) {}

    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Curious>> curious = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a curious herd member walking over now

    public static void register() {
        WorldClock.everyPlayer(40, FirstNeighbours::checkPlayer);
        WorldClock.every(10, FirstNeighbours::tickCurious);
    }

    /** Cleared between game tests. */
    public static void reset() {
        curious.get().clear();
    }

    /**
     * Whether a player can meet neighbours now. Not while they are still in the shell of the long sleep: the curious one would
     * walk up and say hello in the middle of the scene. Public for game tests.
     */
    public static boolean ready(ServerPlayer p) {
        return !p.isSpectator() && Forms.isEvolved(p) && !Stages.isSpawnling(p) && p.onGround() && !p.isInWater() && !Sleeps.asleep(p)
                && Stages.allows(p, dev.primordia.core.stage.StageRules.Feature.SOCIAL);
    }

    /** A newcomer standing on land as a creature, with no friends yet, gets their neighbours once. */
    static void checkPlayer(ServerPlayer p) {
        if (!ready(p)) return;
        var j = Journals.get(p);
        if (j.hasLearned(MARK)) return;
        if (j.species().values().stream().anyMatch(r -> r.befriended() > 0) || p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            Journals.update(p, x -> x.learn(MARK)); // not a newcomer, or not somewhere for a herd: never mind
            return;
        }
        if (place(p).isPresent()) Journals.update(p, x -> x.learn(MARK));
    }

    /**
     * Places the herd near the player. Returns the curious member, or empty if the biome has no plant-eating species
     * or no open ground was found (the player is asked again next time).
     */
    public static Optional<CreatureEntity> place(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Optional<Genome> design = plantEater(level, p.blockPosition());
        if (design.isEmpty()) return Optional.empty();
        var rng = p.getRandom();
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = rng.nextDouble() * Math.PI * 2, dist = MIN_DISTANCE + rng.nextDouble() * (MAX_DISTANCE - MIN_DISTANCE);
            int x = (int) Math.floor(p.getX() + Math.cos(angle) * dist), z = (int) Math.floor(p.getZ() + Math.sin(angle) * dist);
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            BlockPos at = ground(level, x, z);
            if (at == null) continue;
            List<CreatureEntity> herd = herd(level, design.get(), at, HERD_SIZE, 2);
            if (herd.isEmpty()) continue;
            CreatureEntity first = herd.get(0);
            curious.get().put(first.getUUID(), new Curious(p.getUUID(), WorldClock.now(p.server) + CURIOUS_TICKS));
            return Optional.of(first);
        }
        return Optional.empty();
    }

    /**
     * A herd round a place, for good, of plant-eaters from the land at {@code home}, or from a neighbouring kind of
     * land if nothing there eats only plants. Empty if no ground there is open.
     */
    public static List<CreatureEntity> herdAt(ServerLevel level, BlockPos home, BlockPos at, int size, int spread) {
        return plantEater(level, level.getBiome(home)).or(() -> level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME)
                .getTag(dev.primordia.neoforge.start.StartLand.START_BIOMES).stream().flatMap(t -> t.stream()).flatMap(b -> plantEater(level, b).stream()).findFirst()).map(g -> herd(level, g, at, size, spread)).orElse(List.of());
    }

    private static List<CreatureEntity> herd(ServerLevel level, Genome design, BlockPos at, int size, int spread) {
        var rng = level.getRandom();
        List<CreatureEntity> herd = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            BlockPos spot = i == 0 ? ground(level, at.getX(), at.getZ()) : ground(level, at.getX() + rng.nextInt(spread * 2 + 1) - spread, at.getZ() + rng.nextInt(spread * 2 + 1) - spread);
            if (spot == null) continue;
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, rng.nextFloat() * 360, 0);
            c.setGenome(dev.primordia.core.genome.CoatPatterns.individual(design, i));
            c.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.EVENT, null);
            c.setHealth(c.getMaxHealth());
            c.setPersistenceRequired();
            level.addFreshEntity(c);
            herd.add(c);
        }
        return herd;
    }

    /** One of the biome's species that eats plants, if it has one. */
    static Optional<Genome> plantEater(ServerLevel level, BlockPos pos) {
        return plantEater(level, level.getBiome(pos));
    }

    private static Optional<Genome> plantEater(ServerLevel level, net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome) {
        String biomeId = biome.unwrapKey().map(k -> k.location().toString()).orElse("unknown");
        for (int i = 0; i < WildSpawns.SPECIES_PER_BIOME; i++) {
            Genome g = WildSpawns.designFor(level, biomeId, biome, i);
            if (Diet.of(g, PartDataLoader.INSTANCE) == Diet.HERBIVORE) return Optional.of(g);
        }
        return Optional.empty();
    }

    /** Open dry ground at (x, z): the top block, solid underneath, no water. Null if not. */
    static BlockPos ground(ServerLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos at = new BlockPos(x, y, z);
        if (!level.getFluidState(at.below()).isEmpty() || !level.getFluidState(at).isEmpty()) return null;
        if (!level.getBlockState(at).isAir() || !level.getBlockState(at.above()).isAir()) return null;
        if (!level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)) return null;
        return at;
    }

    // ---- the curious one ---------------------------------------------------------------------------------------

    /** The curious ones' step, run by hand in game tests. */
    public static void tickCuriousForTest(MinecraftServer server) {
        tickCurious(server);
    }

    static void tickCurious(MinecraftServer server) {
        if (curious.get().isEmpty()) return;
        long now = WorldClock.now(server);
        var it = curious.get().entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            Curious cu = e.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(cu.player());
            CreatureEntity c = p == null ? null : p.serverLevel().getEntity(e.getKey()) instanceof CreatureEntity ce ? ce : null;
            if (p == null || c == null || !c.isAlive() || c.isTame() || now > cu.until() || c.getTarget() != null) { it.remove(); continue; }
            if (c.impress().active() || !dev.primordia.core.stage.Stage.CREATURE.equals(Stages.current(p))) { it.remove(); continue; } // who leads a tribe or a town has other things on the screen
            if (c.distanceTo(p) > DISPLAY_RANGE) {
                c.getNavigation().moveTo(p, 0.9);
                continue;
            }
            // Close enough: it shows off at the player, and the Impress opens.
            c.getNavigation().stop();
            c.getLookControl().setLookAt(p);
            display(c, favourite(c));
            Social.greet(p, c);
            it.remove();
        }
    }

    /** The display this creature is best at. */
    static Display favourite(CreatureEntity c) {
        var powers = SocialRules.powers(c.genome().orElseThrow(), PartDataLoader.INSTANCE);
        Display best = Display.CALL;
        for (Display d : Display.values()) if (powers.get(d) > powers.get(best)) best = d;
        return best;
    }

    /** A wild creature's display, seen and heard by everyone near: the same signs a player's display gives. */
    public static void display(LivingEntity c, Display d) {
        if (!(c.level() instanceof ServerLevel level)) return;
        double x = c.getX(), y = c.getY() + c.getBbHeight() * 0.8, z = c.getZ();
        switch (d) {
            case CALL -> {
                dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.CALL);
                level.sendParticles(ParticleTypes.NOTE, x, y + 0.4, z, 3, 0.3, 0.2, 0.3, 1.0);
            }
            case DANCE -> {
                level.playSound(null, c.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.DISPLAY_DANCE.get(), c.getSoundSource(), 0.8f, 1.0f);
                level.sendParticles(ParticleTypes.POOF, x, c.getY() + 0.1, z, 8, 0.4, 0.05, 0.4, 0.02);
                if (c.onGround()) { c.setDeltaMovement(c.getDeltaMovement().add(0, 0.3, 0)); c.hurtMarked = true; }
            }
            case FLARE -> {
                level.playSound(null, c.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.DISPLAY_FLARE.get(), c.getSoundSource(), 0.8f, 1.3f);
                level.sendParticles(ParticleTypes.CRIT, x, y, z, 12, 0.4, 0.3, 0.4, 0.2);
            }
            case GLOW -> {
                level.playSound(null, c.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.DISPLAY_GLOW.get(), c.getSoundSource(), 0.8f, 1.2f);
                level.sendParticles(ParticleTypes.GLOW, x, y, z, 10, 0.4, 0.4, 0.4, 0.05);
            }
        }
    }

    // ---- herd members talking to each other ------------------------------------------------------------------

    /** About once in this many seconds an idle wild creature with a herd-mate near shows off to it. */
    static final int CHAT_EVERY_SECONDS = 45;
    /** Only where a player is close enough to see it. */
    static final double CHAT_AUDIENCE = 24;

    /**
     * Called once a second from a wild creature's tick. Now and then an idle one displays at a herd-mate, which
     * answers with the same display a moment later: the copy-the-display game, played in front of the player.
     */
    public static void idleChat(CreatureEntity c) {
        if (c.isTame() || c.getTarget() != null || c.impress().active() || c.genome().isEmpty() || c.isDowned()) return;
        if (c.getRandom().nextInt(CHAT_EVERY_SECONDS) != 0) return;
        if (!(c.level() instanceof ServerLevel level) || level.getNearestPlayer(c, CHAT_AUDIENCE) == null) return;
        var id = c.genome().get().id();
        var mates = level.getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(8),
                o -> o != c && !o.isTame() && o.getTarget() == null && o.genome().map(g -> g.id().equals(id)).orElse(false));
        if (mates.isEmpty()) return;
        CreatureEntity mate = mates.get(c.getRandom().nextInt(mates.size()));
        Display d = favourite(c);
        c.getLookControl().setLookAt(mate);
        display(c, d);
        WorldClock.later(level.getServer(), 25, () -> {
            if (!mate.isAlive() || mate.getTarget() != null) return;
            mate.getLookControl().setLookAt(c);
            display(mate, d);
        });
    }
}
