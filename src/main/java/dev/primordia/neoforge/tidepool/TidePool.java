package dev.primordia.neoforge.tidepool;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.tidepool.NewGeneration;
import dev.primordia.core.tidepool.SwimParts;
import dev.primordia.core.tidepool.SwimToLand;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerForm;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Optional;

/**
 * The Tide Pool stage, server side: starting as a Spawnling at a Nest, the tiny swimmer body, drying out on land,
 * respawning in your pool, and keeping Spawnlings and land players (and what they own) from hurting each other.
 * The numbers live in {@link TidePoolRules}; which systems a Spawnling may use is {@link StageRules}.
 */
public final class TidePool {
    private TidePool() {}

    /** Reasons for DNA a Spawnling may earn. Any other DNA (kills, biomes, fossils, team shares) passes them by. */
    public static final String DNA_DRIFT = "drift food", DNA_GROWTH = "grew", DNA_ASHORE = "crawled ashore", DNA_HUNT = "micro hunt";

    public static void register() {
        NeoForge.EVENT_BUS.addListener(TidePool::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, TidePool::respawned);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, TidePool::incomingDamage);
        NeoForge.EVENT_BUS.addListener(TidePool::changeTarget);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && isSpawnling(p)) syncProgress(p);
        });
        DriftFood.register();
    }

    // ---- state -------------------------------------------------------------------------------------------

    public static SpawnlingData data(Player p) {
        return p.getData(Primordia.TIDE_POOL);
    }

    public static void set(ServerPlayer p, SpawnlingData d) {
        p.setData(Primordia.TIDE_POOL, d);
    }

    /** Sends the player their growth and food log for the growth meter. */
    public static void syncProgress(ServerPlayer p) {
        SpawnlingData d = data(p);
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.SyncSpawnlingPayload(d.growth(), d.food().plant(), d.food().meat()));
    }

    public static boolean isSpawnling(Player p) {
        return Stages.isSpawnling(p);
    }

    /** Whether DNA for {@code reason} reaches this player: Spawnlings only earn Tide Pool DNA. */
    public static boolean earns(ServerPlayer p, String reason) {
        if (!isSpawnling(p)) return true;
        return reason.equals(DNA_DRIFT) || reason.equals(DNA_GROWTH) || reason.equals(DNA_ASHORE) || reason.equals(DNA_HUNT);
    }

    /** Whether sea starts are offered at all: the stage has shipped. */
    public static boolean enabled() {
        return Stage.byId(Stage.TIDE_POOL).map(Stage::playable).orElse(false);
    }

    // ---- starting in the sea -------------------------------------------------------------------------------

    /**
     * The water spot for a sea start at a Nest: the closest water source within {@link TidePoolRules#SEA_START_RANGE}
     * blocks that has open water above it and at least {@link TidePoolRules#SEA_START_MIN_WATER} water blocks around
     * it, so it is a pool and not a puddle.
     */
    public static Optional<BlockPos> findPool(Level level, BlockPos nest) {
        int r = TidePoolRules.SEA_START_RANGE;
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(nest.offset(-r, -r / 2, -r), nest.offset(r, r / 2, r))) {
            double d = p.distSqr(nest);
            if (d >= bestDist || d > (double) r * r) continue;
            if (!isWater(level, p) || !level.getFluidState(p).isSource() || !isWater(level, p.above())) continue;
            if (waterAround(level, p) < TidePoolRules.SEA_START_MIN_WATER) continue;
            best = p.immutable();
            bestDist = d;
        }
        return Optional.ofNullable(best);
    }

    private static boolean isWater(Level level, BlockPos p) {
        return level.getFluidState(p).is(FluidTags.WATER);
    }

    private static int waterAround(Level level, BlockPos c) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-2, -1, -2), c.offset(2, 1, 2))) if (isWater(level, p)) n++;
        return n;
    }

    /** Why a sea start isn't possible at this Nest, as a lang key under {@code primordia.ui.}; empty if it is. */
    public static String seaBlocked(ServerLevel level, BlockPos nest) {
        if (!enabled()) return "hatch.sea.soon";
        if (findPool(level, nest).isEmpty()) return "hatch.sea.no_water";
        return "";
    }

    /** Hatches the player as a Spawnling in the water by the Nest at {@code nest}. False if there is no water. */
    public static boolean startInSea(ServerPlayer p, BlockPos nest) {
        Optional<BlockPos> pool = findPool(p.serverLevel(), nest);
        if (pool.isEmpty()) return false;
        Genome g = SwimParts.starter(p.getUUID(), p.getName().getString());
        p.setData(Primordia.FORM, new PlayerForm(Optional.of(g), Stage.TIDE_POOL, Optional.of(g.id()), Optional.of(g)));
        set(p, SpawnlingData.NONE.withPool(Optional.of(GlobalPos.of(p.serverLevel().dimension(), pool.get()))));
        EvolutionData d = Evolution.get(p);
        for (String part : SwimParts.unlockedAt(0)) d = d.unlock(part);
        Evolution.set(p, d);
        Stages.recordSpecies(p);
        Forms.applyStats(p);
        p.refreshDimensions();
        Forms.sync(p);
        syncProgress(p);
        swimTo(p, pool.get());
        p.serverLevel().playSound(null, pool.get(), SoundEvents.TURTLE_EGG_HATCH, SoundSource.PLAYERS, 1.0f, 1.6f);
        p.sendSystemMessage(Component.literal("You hatched as a Spawnling! Eat drifting food to grow, and press your status key (B) in the water to evolve. Stay in the water: you dry out on land.")
                .withStyle(ChatFormatting.AQUA));
        return true;
    }

    // ---- a new generation ----------------------------------------------------------------------------------------

    /**
     * Why this player can't start a new generation at this Nest ({@link NewGeneration#blocked}), as a lang key under
     * {@code primordia.ui.}; empty if they can.
     */
    public static String newGenerationBlocked(ServerPlayer p, dev.primordia.neoforge.entity.NestBlockEntity nest) {
        return NewGeneration.blocked(enabled(), dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.NEW_GENERATIONS),
                Forms.isEvolved(p) ? Forms.get(p).stage() : Stage.NONE, nest.isOwner(p),
                findPool(p.serverLevel(), nest.getBlockPos()).isPresent());
    }

    /**
     * A new generation ({@link NewGeneration}): the player's land body is kept as the parent, and they hatch as a
     * Spawnling of the same species in the pool by their Nest. Their pack goes to wait in the Nest (or stays put
     * where it is, if the Nest is full), since Spawnlings can't lead one. False, with nothing changed, if
     * {@link #newGenerationBlocked} says no.
     */
    public static boolean startNewGeneration(ServerPlayer p, dev.primordia.neoforge.entity.NestBlockEntity nest) {
        if (!newGenerationBlocked(p, nest).isEmpty()) return false;
        Optional<BlockPos> pool = findPool(p.serverLevel(), nest.getBlockPos());
        PlayerForm form = Forms.get(p);
        Genome parent = form.genome().orElseThrow();
        int waiting = 0, staying = 0;
        for (CreatureEntity c : p.serverLevel().getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(CreatureEntity.class),
                c -> c.isAlive() && c.groupOwner().isEmpty() && c.isOwnedBy(p))) {
            if (nest.store(c)) waiting++;
            else {
                c.setOrder(dev.primordia.core.companion.Order.STAY);
                staying++;
            }
        }
        Genome hatchling = NewGeneration.hatchling(parent);
        p.setData(Primordia.FORM, new PlayerForm(Optional.of(hatchling), Stage.TIDE_POOL, form.speciesId(), form.founderGenome()));
        set(p, SpawnlingData.NONE.withPool(Optional.of(GlobalPos.of(p.serverLevel().dimension(), pool.get()))).withParent(Optional.of(parent)));
        EvolutionData d = Evolution.get(p);
        for (String part : SwimParts.unlockedAt(0)) d = d.unlock(part);
        Evolution.set(p, d);
        p.getFoodData().setFoodLevel(20); // a hatchling starts fed, as offspring do in Spore
        p.setRespawnPosition(p.serverLevel().dimension(), nest.getBlockPos().above(), p.getYRot(), true, false);
        Stages.recordSpecies(p); // the species stays a creature species and keeps its body; see SpeciesBook.player
        Forms.applyStats(p);
        p.refreshDimensions();
        Forms.sync(p);
        syncProgress(p);
        swimTo(p, pool.get());
        p.serverLevel().playSound(null, pool.get(), SoundEvents.TURTLE_EGG_HATCH, SoundSource.PLAYERS, 1.0f, 1.6f);
        p.sendSystemMessage(Component.literal("Generation " + hatchling.generation() + " of your species hatched in the pool. Grow to full size and crawl ashore to take back your body.")
                .withStyle(ChatFormatting.AQUA));
        if (waiting + staying > 0) p.sendSystemMessage(Component.literal(waiting > 0 && staying == 0 ? "Your pack waits in the Nest."
                : waiting == 0 ? "Your pack stays where it is until you return." : waiting + " of your pack wait in the Nest; the rest stay where they are.")
                .withStyle(ChatFormatting.GRAY));
        return true;
    }

    private static void swimTo(ServerPlayer p, BlockPos pos) {
        p.teleportTo(p.serverLevel(), pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, p.getYRot(), p.getXRot());
    }

    /**
     * The pool is gone (drained, built over, or in another dimension that no longer exists): the Spawnling gives up
     * the sea and hatches on land as a normal starter instead, keeping what it unlocked.
     */
    static void fallBackToLand(ServerPlayer p) {
        Optional<Genome> parent = data(p).parent();
        if (parent.isPresent()) {
            // A new generation whose pool is gone: it never grew up, so the parent's body simply carries on.
            PlayerForm form = Forms.get(p);
            set(p, SpawnlingData.NONE);
            p.setData(Primordia.FORM, new PlayerForm(parent, Stage.CREATURE, form.speciesId(), form.founderGenome()));
            Stages.recordSpecies(p);
            Forms.applyStats(p);
            p.refreshDimensions();
            Forms.sync(p);
            syncProgress(p);
            p.sendSystemMessage(Component.literal("Your pool is gone, so you are back in your own body.").withStyle(ChatFormatting.YELLOW));
            return;
        }
        set(p, SpawnlingData.NONE);
        p.setData(Primordia.FORM, PlayerForm.HUMAN);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        p.sendSystemMessage(Component.literal("Your pool is gone, so you hatched on land instead.").withStyle(ChatFormatting.YELLOW));
    }

    // ---- the body ------------------------------------------------------------------------------------------

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tide_" + name);
    }

    @SuppressWarnings("unchecked")
    private static final Holder<Attribute>[] ATTRS = new Holder[]{Attributes.MAX_HEALTH, Attributes.SCALE, Attributes.ARMOR,
            Attributes.ARMOR_TOUGHNESS, Attributes.WATER_MOVEMENT_EFFICIENCY, Attributes.MOVEMENT_SPEED,
            Attributes.ENTITY_INTERACTION_RANGE, Attributes.BLOCK_INTERACTION_RANGE, Attributes.OXYGEN_BONUS};
    private static final String[] NAMES = {"health", "scale", "armor", "toughness", "swim", "land_slow", "reach", "block_reach", "oxygen"};

    /** Health in half-hearts at each growth step: 3 hearts at hatching, 8 at full size. */
    public static double health(int step) {
        return 6 + 2 * step;
    }

    /** A Spawnling's bite in half-hearts, whatever it holds. Enough for micro-swimmers, a scratch to a fish. */
    public static float bite(int step) {
        return 1.0f + 0.5f * step;
    }

    /**
     * The Spawnling body's attributes: tiny scale from the growth step, small health, fast in water and slow on land,
     * short reach, and armour that does nothing ({@link StageRules.Feature#GEAR_BONUS}). Called by
     * {@link Forms#applyStats} instead of the land body's stats.
     */
    public static void applyStats(ServerPlayer p) {
        int step = data(p).step();
        modifier(p, Attributes.MAX_HEALTH, "health", health(step) - 20, AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.SCALE, "scale", TidePoolRules.scale(step) - 1, AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.ARMOR, "armor", -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        modifier(p, Attributes.ARMOR_TOUGHNESS, "toughness", -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        modifier(p, Attributes.WATER_MOVEMENT_EFFICIENCY, "swim", 1.0, AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.OXYGEN_BONUS, "oxygen", 1024, AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.ENTITY_INTERACTION_RANGE, "reach", -1.5, AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.BLOCK_INTERACTION_RANGE, "block_reach", -2.5, AttributeModifier.Operation.ADD_VALUE);
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    /** Takes every Spawnling modifier off (crawling out, or a land player). */
    public static void removeStats(ServerPlayer p) {
        for (Holder<Attribute> a : ATTRS) {
            var inst = p.getAttribute(a);
            if (inst == null) continue;
            for (String n : NAMES) inst.removeModifier(id(n));
        }
    }

    private static void modifier(ServerPlayer p, Holder<Attribute> attr, String name, double amount, AttributeModifier.Operation op) {
        var inst = p.getAttribute(attr);
        if (inst != null) inst.addOrUpdateTransientModifier(new AttributeModifier(id(name), amount, op));
    }

    // ---- living in water -----------------------------------------------------------------------------------

    private static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !isSpawnling(p) || p.isSpectator() || p.getAbilities().invulnerable) return;
        SpawnlingData d = data(p);
        boolean wet = p.isInWaterOrBubble();
        if (wet) {
            if (d.dry() != 0) set(p, d.withDry(0));
            p.setAirSupply(p.getMaxAirSupply());
        } else {
            int dry = d.dry() + 1;
            d = d.withDry(dry);
            set(p, d);
            if (TidePoolRules.fullSize(d.growth())) {
                // Full grown: a moment on dry ground and it crawls ashore for good.
                if (dry == 1) p.displayClientMessage(Component.literal("Crawling ashore...").withStyle(ChatFormatting.AQUA), true);
                if (dry >= ASHORE_TICKS && p.onGround()) {
                    crawlAshore(p);
                    return;
                }
            } else if (!p.isInWaterOrRain()) { // rain keeps a Spawnling damp
                if (dry == 60) p.displayClientMessage(Component.literal("You're drying out! Get back in the water.").withStyle(ChatFormatting.GOLD), true);
                if (dry > TidePoolRules.DRY_TICKS && dry % 20 == 0) p.hurt(p.damageSources().dryOut(), TidePoolRules.DRY_DAMAGE);
            }
        }
        if (p.tickCount % 5 == 0) {
            // Fins push hard in water and flop on land.
            if (p.isInWater()) {
                var inst = p.getAttribute(Attributes.MOVEMENT_SPEED);
                if (inst != null) inst.removeModifier(id("land_slow"));
            } else {
                modifier(p, Attributes.MOVEMENT_SPEED, "land_slow", -0.6, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
            }
        }
    }

    /** A Spawnling comes back in its pool. If the pool is gone it hatches on land instead. */
    private static void respawned(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && !e.isEndConquered()) afterRespawn(p);
    }

    /** Puts a respawned Spawnling back in its pool, or on land if the pool is gone. Public for game tests. */
    public static void afterRespawn(ServerPlayer p) {
        if (!isSpawnling(p)) return;
        SpawnlingData d = data(p).withDry(0);
        set(p, d);
        Optional<GlobalPos> pool = d.pool();
        ServerLevel level = pool.map(g -> p.server.getLevel(g.dimension())).orElse(null);
        if (level == null || !isWater(level, pool.get().pos())) {
            fallBackToLand(p);
            return;
        }
        if (level != p.serverLevel()) {
            BlockPos b = pool.get().pos();
            p.teleportTo(level, b.getX() + 0.5, b.getY() + 0.2, b.getZ() + 0.5, p.getYRot(), p.getXRot());
        } else {
            swimTo(p, pool.get().pos());
        }
        Forms.applyStats(p);
        p.setHealth(p.getMaxHealth());
    }

    // ---- the Swim Editor and crawling ashore -------------------------------------------------------------------

    /** In water, by the fluid at the player's feet (works before the first tick updates {@code isInWater}). */
    public static boolean inWater(Player p) {
        return p.isInWater() || p.level().getFluidState(p.blockPosition()).is(FluidTags.WATER);
    }

    /** Opens the Swim Editor for a Spawnling in water. False (with a message) otherwise. */
    public static boolean openSwimEditor(ServerPlayer p) {
        if (!Stages.allows(p, StageRules.Feature.SWIM_EDITOR)) return false;
        if (!inWater(p)) {
            p.displayClientMessage(Component.literal("Evolve in the water."), true);
            return false;
        }
        Evolution.sync(p);
        Forms.sync(p);
        syncProgress(p);
        dev.primordia.neoforge.form.EditorSafety.opened(p);
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.OpenEditorPayload(p.getId()));
        return true;
    }

    /** Ticks a full-grown Spawnling must spend on dry ground before it crawls ashore. */
    public static final int ASHORE_TICKS = 40;

    /**
     * Crawling ashore: a full-size Spawnling on dry ground becomes a creature. Its swim body becomes a land body
     * ({@link SwimToLand}), which is also the species' founder body from now on; the parts that adds are unlocked;
     * it earns the crawl-out DNA; the Tide Pool is recorded as finished and the creature stage begins.
     */
    public static boolean crawlAshore(ServerPlayer p) {
        if (!isSpawnling(p) || !TidePoolRules.fullSize(data(p).growth())) return false;
        if (data(p).newGeneration()) return grownUp(p);
        PlayerForm form = Forms.get(p);
        Genome swim = form.genome().orElseThrow();
        SpawnlingData d = data(p);
        Genome land = SwimToLand.convert(swim, d.food(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        dev.primordia.neoforge.progress.Progression.giveDna(p, TidePoolRules.CRAWL_OUT_DNA, DNA_ASHORE);
        EvolutionData ev = Evolution.get(p);
        for (String part : SwimToLand.partsAdded(swim, land)) ev = ev.unlock(part);
        Evolution.set(p, ev);
        p.setData(Primordia.FORM, new PlayerForm(Optional.of(land), Stage.TIDE_POOL, form.speciesId(), Optional.of(land)));
        set(p, SpawnlingData.NONE);
        Stages.completeCurrent(p); // tide pool finished: on to the creature stage
        form.speciesId().ifPresent(id -> dev.primordia.neoforge.species.SpeciesRegistry.get(p.server)
                .update(id, s -> s.withFounderBody(land).withBody(land).withStage(StageRules.later(s.stage(), Stage.CREATURE))));
        Stages.recordSpecies(p);
        Forms.applyStats(p);
        p.refreshDimensions();
        Forms.sync(p);
        syncProgress(p);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.TURTLE_EGG_HATCH, SoundSource.PLAYERS, 1.0f, 0.8f);
        p.sendSystemMessage(Component.literal("You crawled ashore as a " + dietWord(land) + ". Visit your Nest to evolve your new body.")
                .withStyle(ChatFormatting.GREEN));
        return true;
    }

    /**
     * A new generation at full size crawls ashore into its parent's body ({@link NewGeneration#grownUp}). It earns the
     * crawl-out DNA; the species' founder and records are left alone, and the player returns to the creature stage
     * with everything they had there.
     */
    private static boolean grownUp(ServerPlayer p) {
        PlayerForm form = Forms.get(p);
        SpawnlingData d = data(p);
        Genome parent = d.parent().orElseThrow();
        Genome land = NewGeneration.grownUp(parent, form.genome().orElseThrow(), d.food(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        dev.primordia.neoforge.progress.Progression.giveDna(p, TidePoolRules.CRAWL_OUT_DNA, DNA_ASHORE);
        EvolutionData ev = Evolution.get(p);
        for (String part : SwimToLand.partsAdded(parent, land)) ev = ev.unlock(part);
        Evolution.set(p, ev);
        p.setData(Primordia.FORM, new PlayerForm(Optional.of(land), Stage.TIDE_POOL, form.speciesId(), form.founderGenome()));
        set(p, SpawnlingData.NONE);
        Stages.completeCurrent(p); // the Tide Pool is already finished: this only moves them back to their land stage
        Stages.recordSpecies(p);
        Forms.applyStats(p);
        p.refreshDimensions();
        Forms.sync(p);
        syncProgress(p);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.TURTLE_EGG_HATCH, SoundSource.PLAYERS, 1.0f, 0.8f);
        boolean newMouth = !SwimToLand.partsAdded(parent, land).isEmpty();
        p.sendSystemMessage(Component.literal("Generation " + land.generation() + " crawled ashore in your old body"
                + (newMouth ? ", now a " + dietWord(land) + "." : ".") + " Any pack you left waits at your Nest.").withStyle(ChatFormatting.GREEN));
        return true;
    }

    private static String dietWord(Genome g) {
        return switch (dev.primordia.core.progress.Diet.of(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE)) {
            case HERBIVORE -> "plant-eating creature";
            case CARNIVORE -> "meat-eating creature";
            default -> "creature that eats anything";
        };
    }

    // ---- sharing the world with bigger players ------------------------------------------------------------------

    /**
     * The stage of the player behind an entity: the player itself, the owner of a tamed creature, or for a member of a
     * group (a tribe, a settlement, a rival tribe) its chief, who is always a land player. Null for anything else.
     */
    static String stageBehind(Entity e) {
        if (e instanceof Player pl) return Forms.get(pl).stage();
        if (e instanceof CreatureEntity c && c.isTame() && c.getOwner() instanceof Player owner) return Forms.get(owner).stage();
        if (e instanceof CreatureEntity c && c.groupOwner().isPresent()) return Stage.TRIBE;
        return null;
    }

    /**
     * Whether a group member (a tribe guard, hunter or raider) is going after the Tide Pool's small life: a Spawnling or
     * a micro-swimmer. They never may, so a tribe can live by a pool without emptying it.
     */
    public static boolean protectedFromGroups(Entity attacker, Entity victim) {
        if (!(attacker instanceof CreatureEntity a) || a.groupOwner().isEmpty()) return false;
        return victim instanceof Player p && isSpawnling(p) || victim instanceof CreatureEntity c && isMicroSwimmer(c);
    }

    /**
     * Spawnlings and land players never hurt each other, nor each other's creatures; a Spawnling's bite is its own
     * size whatever it holds.
     */
    private static void incomingDamage(LivingIncomingDamageEvent e) {
        Entity attacker = e.getSource().getEntity();
        if (attacker == null || attacker == e.getEntity()) return;
        String a = stageBehind(attacker), v = stageBehind(e.getEntity());
        if (a != null && v != null && !StageRules.canHurt(a, v) || protectedFromGroups(attacker, e.getEntity())) {
            e.setCanceled(true);
            return;
        }
        if (attacker instanceof ServerPlayer sp && isSpawnling(sp)) {
            // A Spawnling only bites in its own world: micro-swimmers, fish, squid and sea monsters. Land creatures
            // (the apex included) can't be farmed by something that small.
            LivingEntity target = e.getEntity();
            boolean sea = target instanceof net.minecraft.world.entity.animal.WaterAnimal || target instanceof net.minecraft.world.entity.monster.Enemy
                    || target instanceof CreatureEntity c && isMicroSwimmer(c);
            if (!sea || target instanceof CreatureEntity c2 && !isMicroSwimmer(c2)) {
                e.setCanceled(true);
                return;
            }
            if (e.getSource().getDirectEntity() == sp) e.setAmount(bite(data(sp).step()));
        }
        // 0.15.5: a vanilla hostile can't hurt a Spawnling in the water (it ignores it as a target too).
        if (e.getEntity() instanceof Player victim0 && isSpawnling(victim0) && inWater(victim0)
                && attacker instanceof net.minecraft.world.entity.monster.Enemy && !(attacker instanceof CreatureEntity)) {
            e.setCanceled(true);
            return;
        }
        // Ocean dangers built for full-size players are deadly at a tenth of the size.
        if (e.getEntity() instanceof Player victim && isSpawnling(victim) && (attacker instanceof net.minecraft.world.entity.animal.Pufferfish
                || attacker instanceof net.minecraft.world.entity.monster.Drowned || attacker instanceof net.minecraft.world.entity.monster.Guardian))
            // Dangerous, but never a one-hit kill: at most 40% of a Spawnling's health per hit.
            e.setAmount(Math.min(e.getAmount() * 2, victim.getMaxHealth() * SEA_HIT_CAP));
    }

    /** The most of a Spawnling's health one hit from a drowned, guardian or pufferfish can take. */
    static final float SEA_HIT_CAP = 0.4f;

    /** Chance per second that a big fish right next to a small Spawnling snaps at it, and the damage. */
    static final double SNAP_CHANCE = 0.25;
    static final float SNAP_DAMAGE = 2;
    /** Spawnlings at this growth step or more are too big for fish to bother. */
    static final int SNAP_SAFE_STEP = 4;

    /**
     * The giants: cod, salmon and other big fish swimming right by a small Spawnling sometimes snap at it. (Pufferfish
     * stings, drowned and guardians are vanilla dangers and hurt twice as much at this size, see {@link #incomingDamage}.)
     */
    public static void giantsSnap(ServerPlayer p) {
        if (data(p).step() >= SNAP_SAFE_STEP || p.getRandom().nextDouble() >= SNAP_CHANCE) return;
        for (var fish : p.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.animal.AbstractFish.class, p.getBoundingBox().inflate(1.0),
                f -> !(f instanceof net.minecraft.world.entity.animal.TropicalFish) && !(f instanceof net.minecraft.world.entity.animal.Pufferfish))) {
            fish.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, p.getEyePosition());
            p.hurt(p.damageSources().mobAttack(fish), SNAP_DAMAGE);
            p.serverLevel().playSound(null, fish.blockPosition(), SoundEvents.FOX_BITE, SoundSource.HOSTILE, 0.5f, 1.6f);
            return;
        }
    }

    /** Land creatures (wild or tamed) leave Spawnlings alone: a Spawnling is far too small to notice. */
    private static void changeTarget(LivingChangeTargetEvent e) {
        LivingEntity target = e.getNewAboutToBeSetTarget();
        // Vanilla hostiles (drowned and the like) don't hunt a Spawnling in the water; a beached one is fair game.
        if (target instanceof Player sp && isSpawnling(sp) && inWater(sp) && e.getEntity() instanceof net.minecraft.world.entity.monster.Enemy) {
            e.setCanceled(true);
            return;
        }
        if (target instanceof Player p && isSpawnling(p) && e.getEntity() instanceof CreatureEntity c && !isMicroSwimmer(c))
            e.setCanceled(true);
        // ...and leave micro-swimmers alone: they are Spawnling food, not theirs.
        if (target instanceof MicroSwimmer && e.getEntity() instanceof CreatureEntity c && !isMicroSwimmer(c)) e.setCanceled(true);
    }

    /** Whether a creature lives in the Tide Pool alongside Spawnlings (added with the micro-swimmers). */
    public static boolean isMicroSwimmer(CreatureEntity c) {
        return c instanceof MicroSwimmer;
    }
}
