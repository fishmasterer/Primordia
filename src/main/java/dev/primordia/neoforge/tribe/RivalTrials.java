package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalRules.Bluff;
import dev.primordia.core.tribe.RivalRules.Trial;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.WildSpawns;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * The rival chief's trials (Tribe stage spec, "Win the chief's respect"): bring its favourite food, defeat an alpha
 * threatening its camp, or stand your ground through its bluff charge without striking. Back to back, one of each
 * kind in turn; three passed win the rival. A trial reads the rival rather than matching keys (no Impress encounter).
 */
public final class RivalTrials {
    private RivalTrials() {}

    static final String TAG_ALPHA = "PrimordiaRivalAlpha";

    /** One running trial: whose, which, when it started, and the alpha's entity for that trial. */
    static final class Running {
        final UUID player, rival;
        final Trial trial;
        final long started;
        UUID alpha;
        boolean struck;

        Running(UUID player, UUID rival, Trial trial, long started) {
            this.player = player;
            this.rival = rival;
            this.trial = trial;
            this.started = started;
        }
    }

    /** rival id → its running trial. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Running>> running = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a trial needs its player there, so the world closing cancels it (see register)

    static void register() {
        WorldClock.every(10, RivalTrials::tick);
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (!e.getEntity().getPersistentData().getBoolean(TAG_ALPHA) || e.getEntity().getServer() == null) return;
            MinecraftServer server = e.getEntity().getServer();
            for (Running r : List.copyOf(running.get().values()))
                if (e.getEntity().getUUID().equals(r.alpha) && killedForChief(server, r, e.getSource().getEntity()))
                    finish(server, r, true, "Your tribe defeated the alpha. The chief watched it all.");
        });
        // Closing the world takes the player away, which cancels a trial with no penalty; the alpha leaves now.
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> stopping(e.getServer()));
    }

    /**
     * Whether a kill counts for the chief's alpha trial: the chief's own blow, or one by a member of the chief's tribe
     * or the chief's companion. Spore's tribal stage fights alongside the tribe, so the members' kills count (0.16.4).
     */
    static boolean killedForChief(MinecraftServer server, Running r, net.minecraft.world.entity.Entity killer) {
        if (killer == null) return false;
        if (killer.getUUID().equals(r.player)) return true;
        if (!(killer instanceof CreatureEntity c)) return false;
        if (r.player.equals(c.getOwnerUUID())) return true;
        return TribeRoles.tribeOf(c).map(t -> t.chief().equals(r.player)).orElse(false);
    }

    public static boolean bluffing(UUID rival) {
        Running r = running.get().get(rival);
        return r != null && r.trial == Trial.STAND_GROUND;
    }

    /** A player struck one of the rival's members: a bluff charge in progress fails. */
    static void struck(ServerPlayer p, UUID rival) {
        Running r = running.get().get(rival);
        if (r != null && r.trial == Trial.STAND_GROUND && r.player.equals(p.getUUID())) r.struck = true;
    }

    /** The favourite food item for this rival (vanilla id from {@link RivalRules#favouriteFood}). */
    public static Item favouriteFood(RivalTribe r) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(RivalRules.favouriteFood(r.diet(), r.seed())));
    }

    /**
     * The chief offers {@code held} or asks for today's trial at the rival Totem. Returns true if a trial was handled
     * (passed, started, or refused with a message).
     */
    static boolean offer(ServerPlayer p, RivalTribe r, ItemStack held) {
        MinecraftServer server = p.server;
        long now = server.overworld().getGameTime();
        Trial today = r.nextTrial();
        if (running.get().containsKey(r.id())) {
            p.displayClientMessage(Notify.text("tribe.rival_trials.trial_under_way"), true);
            return true;
        }
        if (!r.trialOpen(now)) return false;
        if (today == Trial.FAVOURITE_FOOD) {
            if (!held.is(favouriteFood(r))) return false;
            held.shrink(1);
            Rivals.trialPassed(server, r.id());
            Notify.event(p, "tribe", "tribe.rival_trials.chief_takes_nods", r.name(), favouriteFood(r).getDescription().getString(), passedLine(server, r.id()));
            return true;
        }
        if (!held.isEmpty() || p.isShiftKeyDown()) return false;
        ServerLevel level = p.serverLevel();
        Running run = new Running(p.getUUID(), r.id(), today, now);
        if (today == Trial.DEFEAT_ALPHA) {
            CreatureEntity alpha = spawnAlpha(level, r);
            if (alpha == null) {
                p.displayClientMessage(Notify.text("tribe.rival_trials.no_alpha_prowls_near"), true);
                return true;
            }
            run.alpha = alpha.getUUID();
            alpha.setTarget(p);
            Notify.event(p, "tribe", "tribe.rival_trials.alpha_threatens_camp_defeat", r.name(), RivalRules.ALPHA_TICKS / 1200);
        } else {
            Notify.event(p, "tribe", "tribe.rival_trials.chief_charges_stand_ground", r.name(), RivalRules.BLUFF_SECONDS);
        }
        running.get().put(r.id(), run);
        return true;
    }

    static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        for (Running r : List.copyOf(running.get().values())) {
            ServerPlayer p = server.getPlayerList().getPlayer(r.player);
            Optional<RivalTribe> rival = RivalSavedData.get(server).get(r.rival);
            if (p == null || rival.isEmpty()) { cancel(server, r); continue; }
            Vec3 camp = Vec3.atBottomCenterOf(RivalCamps.campPos(rival.get()));
            double dist = p.position().distanceTo(camp);
            if (r.trial == Trial.STAND_GROUND) {
                Bluff b = RivalRules.bluff((int) (now - r.started), r.struck, dist);
                CreatureEntity chief = RivalCamps.chief(server, r.rival);
                if (chief != null && b == Bluff.GOING) {
                    chief.setTarget(null);
                    if (chief.distanceTo(p) > 2.5) chief.getNavigation().moveTo(p, 1.4);
                    else chief.getNavigation().stop();
                }
                switch (b) {
                    case PASSED -> finish(server, r, true, "You stood your ground. The chief of the " + rival.get().name() + " respects that.");
                    case STRUCK -> finish(server, r, false, "You struck back. The bluff was a test, and you failed it.");
                    case BACKED_OFF -> finish(server, r, false, "You backed away from the charge.");
                    case GOING -> { }
                }
            } else if (r.trial == Trial.DEFEAT_ALPHA) {
                if (now - r.started > RivalRules.ALPHA_TICKS || dist > RivalRules.TRIAL_RANGE)
                    finish(server, r, false, "The alpha got away.");
            }
        }
    }

    static void finish(MinecraftServer server, Running r, boolean passed, String line) {
        running.get().remove(r.rival);
        removeAlpha(server, r);
        ServerPlayer p = server.getPlayerList().getPlayer(r.player);
        boolean drums = !passed && RivalSavedData.get(server).get(r.rival).map(x -> Rivals.drums(server, x)).orElse(false);
        if (passed) Rivals.trialPassed(server, r.rival);
        else Rivals.trialFailed(server, r.rival);
        String after = passed ? " " + passedLine(server, r.rival)
                : drums ? " Your Drum Circle keeps the chief's attention: try again now."
                : RivalSavedData.get(server).get(r.rival).map(x -> x.trialOpen(server.overworld().getGameTime())).orElse(false)
                ? " Your goodwill buys another try now." : " Catch your breath and try again in a minute.";
        if (p != null) dev.primordia.neoforge.util.Notify.event(p, "tribe", Component.literal(line + after)
                .withStyle(passed ? ChatFormatting.GREEN : ChatFormatting.GRAY));
    }

    public static void stopping(MinecraftServer server) {
        for (Running r : List.copyOf(running.get().values())) cancel(server, r);
    }

    /** For tests: a trial of standing ground starts for {@code player} at a rival. */
    public static void forTestsRun(MinecraftServer server, UUID player, UUID rival) {
        running.get().put(rival, new Running(player, rival, Trial.STAND_GROUND, server.overworld().getGameTime()));
    }

    /** For tests: whether a rival has a trial under way. */
    public static boolean forTestsRunning(UUID rival) {
        return running.get().containsKey(rival);
    }

    static void cancel(MinecraftServer server, Running r) {
        running.get().remove(r.rival);
        removeAlpha(server, r);
    }

    static void removeAlpha(MinecraftServer server, Running r) {
        if (r.alpha != null && RivalCamps.find(server, r.alpha) instanceof CreatureEntity a && a.isAlive()) a.discard();
    }

    static String passedLine(MinecraftServer server, UUID rival) {
        return RivalSavedData.get(server).get(rival).map(r -> r.won() ? "" : "Trials passed: " + r.trials().passed() + " of "
                + RivalRules.TRIALS_TO_WIN + ".").orElse("");
    }

    /** A strong wild creature of another species near the camp, out for the rival's food. */
    static CreatureEntity spawnAlpha(ServerLevel level, RivalTribe r) {
        Random rng = new Random(r.seed() ^ level.getGameTime());
        double angle = rng.nextDouble() * Math.PI * 2;
        int x = r.camp().x() + (int) Math.round(Math.cos(angle) * RivalRules.ALPHA_DISTANCE);
        int z = r.camp().z() + (int) Math.round(Math.sin(angle) * RivalRules.ALPHA_DISTANCE);
        BlockPos at = new BlockPos(x, 0, z);
        if (!level.isLoaded(at)) return null;
        var biome = level.getBiome(at);
        String biomeId = biome.unwrapKey().map(k -> k.location().toString()).orElse("unknown");
        Genome body = null;
        for (int i = 0; i < WildSpawns.SPECIES_PER_BIOME && body == null; i++) {
            Genome g = WildSpawns.designFor(level, biomeId, biome, i);
            if (!g.id().equals(r.species())) body = g;
        }
        if (body == null) return null;
        int y = Rivals.standY(level, x, z, r.camp().y());
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        c.moveTo(x + 0.5, y, z + 0.5, rng.nextFloat() * 360, 0);
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(c.blockPosition()), MobSpawnType.EVENT, null);
        c.setGenome(body);
        c.setCustomName(Component.literal("Alpha " + body.name()).withStyle(ChatFormatting.RED));
        c.getPersistentData().putBoolean(TAG_ALPHA, true);
        var health = c.getAttribute(Attributes.MAX_HEALTH);
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "rival_alpha_health");
        if (health != null) health.addPermanentModifier(new AttributeModifier(id, 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        c.setHealth(c.getMaxHealth());
        c.addEffect(new MobEffectInstance(MobEffects.GLOWING, RivalRules.ALPHA_TICKS, 0, false, false));
        c.setPersistenceRequired();
        c.restrictTo(RivalCamps.campPos(r), 20);
        level.addFreshEntity(c);
        return c;
    }

    /** Cleared between game tests. */
    public static void reset() {
        running.get().clear();
    }
}
