package dev.primordia.neoforge.tidepool;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.progress.Keys;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.tidepool.NewGeneration;
import dev.primordia.core.tidepool.SwimParts;
import dev.primordia.core.tidepool.SwimToLand;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.core.tidepool.WayOut;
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
        NeoForge.EVENT_BUS.addListener(TidePool::commands);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, TidePool::respawned);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, TidePool::incomingDamage);
        NeoForge.EVENT_BUS.addListener(TidePool::changeTarget);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && isSpawnling(p)) {
                PartOffers.settle(p);
                syncProgress(p);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) { Mates.forget(p); DriftFood.forget(p.getUUID()); }
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem e) -> {
            if (beached(e.getEntity())) e.setCanceled(true);
            else if (isSpawnling(e.getEntity()) && isTool(e.getItemStack())) {
                e.setCanceled(true);
                e.getEntity().displayClientMessage(Notify.text("tidepool.tide_pool.spawnlings_have_no_hands"), true);
            }
        });
        // No tools in the sea, as in Spore, where tools come with the tribe: a held tool mines no faster than a
        // bare fin and can't harvest what needs it (weapons and armour already do nothing for a Spawnling).
        NeoForge.EVENT_BUS.addListener((PlayerEvent.BreakSpeed e) -> {
            if (!isSpawnling(e.getEntity())) return;
            float toolSpeed = e.getEntity().getMainHandItem().getDestroySpeed(e.getState());
            if (toolSpeed > 1) e.setNewSpeed(e.getNewSpeed() / toolSpeed);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.HarvestCheck e) -> {
            if (isSpawnling(e.getEntity()) && e.getTargetBlock().requiresCorrectToolForDrops()) e.setCanHarvest(false);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) -> {
            if (beached(e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) -> {
            if (beached(e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent.Start e) -> {
            if (e.getEntity() instanceof Player p && beached(p)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e) -> {
            if (beached(e.getPlayer())) e.setCanceled(true);
        });
        DriftFood.register();
    }

    /** A Spawnling out of the water: it can't use items, eat, open things or break blocks, as a beached fish can't. */
    public static boolean beached(Player p) {
        return isSpawnling(p) && !waterHere(p) && !p.getAbilities().instabuild;
    }

    /** Water at the player's position right now (not the flag from the last tick). */
    static boolean waterHere(Player p) {
        return p.level().getFluidState(p.blockPosition()).is(FluidTags.WATER) || p.isInWaterOrBubble() && p.level().getFluidState(BlockPos.containing(p.getEyePosition())).is(FluidTags.WATER);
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
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.SyncSpawnlingPayload(d.growth(), d.food().plant(), d.food().meat(), d.moisture(), PartOffers.open(p)));
    }

    /** Tools and ranged weapons: what a Spawnling can't use. */
    static boolean isTool(net.minecraft.world.item.ItemStack stack) {
        var item = stack.getItem();
        return stack.get(net.minecraft.core.component.DataComponents.TOOL) != null
                || item instanceof net.minecraft.world.item.ProjectileWeaponItem || item instanceof net.minecraft.world.item.TridentItem
                || item instanceof net.minecraft.world.item.FishingRodItem || item instanceof net.minecraft.world.item.ShieldItem;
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
        return findPool(level, nest, TidePoolRules.SEA_START_RANGE);
    }

    /** {@link #findPool(Level, BlockPos)} within {@code r} blocks. */
    public static Optional<BlockPos> findPool(Level level, BlockPos nest, int r) {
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
        if (findPool(level, nest).isEmpty()) {
            // Onboarding: say where the nearest water is, so the player can pick the Nest up and move it there.
            return nearestWater(level, nest, WATER_HINT_RANGE)
                    .map(w -> "hatch.sea.water_at|" + Math.round(Math.sqrt(w.distSqr(nest))) + "|"
                            + dev.primordia.core.journal.JournalPages.GoalPlace.heading(w.getX() - nest.getX(), w.getZ() - nest.getZ()))
                    .orElse("hatch.sea.no_water");
        }
        return "";
    }

    /** How far the Sea card looks for water to point at, when there is none by the Nest. */
    static final int WATER_HINT_RANGE = 64;
    /** How far below a column's top block the water may lie (under leaves, an overhang or a lily pad). */
    static final int WATER_HINT_DEPTH = 6;

    /**
     * The nearest open water surface (a source with enough water around it) within {@code r} blocks of {@code from},
     * by the surface heightmap: one lookup per column, so it is cheap enough for a click.
     */
    public static Optional<BlockPos> nearestWater(ServerLevel level, BlockPos from, int r) {
        BlockPos best = null;
        long bestDist = Long.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            long d = (long) dx * dx + (long) dz * dz;
            if (d >= bestDist || d > (long) r * r) continue;
            int x = from.getX() + dx, z = from.getZ() + dz;
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            // From the top block down a few, past leaves, lily pads or an overhang, to the first open water.
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            for (int y = top; y > top - WATER_HINT_DEPTH; y--) {
                m.set(x, y, z);
                if (!isWater(level, m)) continue;
                if (level.getFluidState(m).isSource() && waterAround(level, m.below()) >= TidePoolRules.SEA_START_MIN_WATER) {
                    best = m.immutable();
                    bestDist = d;
                }
                break;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Where this player's sea start at the Nest would put them, if there is water. */
    public static Optional<BlockPos> seaSpot(ServerPlayer p, BlockPos nest) {
        // A teammate already in the sea near this Nest: hatch into their pool, so friends start (and respawn) together.
        Optional<GlobalPos> team = teamPool(p);
        if (team.isPresent() && team.get().dimension() == p.serverLevel().dimension()
                && team.get().pos().closerThan(nest, TidePoolRules.TEAM_POOL_RANGE)) return Optional.of(team.get().pos());
        return findPool(p.serverLevel(), nest);
    }

    /** Hatches the player as a Spawnling in the water by the Nest at {@code nest}. False if there is no water. */
    public static boolean startInSea(ServerPlayer p, BlockPos nest) {
        Optional<BlockPos> pool = seaSpot(p, nest);
        if (pool.isEmpty()) return false;
        var habit = Forms.isEvolved(p) ? Optional.<dev.primordia.core.start.Habit>empty() : dev.primordia.neoforge.moment.Watching.habit(p);
        Genome plain = SwimParts.starter(p.getUUID(), p.getName().getString());
        Genome g = habit.map(h -> dev.primordia.core.genome.GenomeEdits.withPaint(plain, h.coat)).orElse(plain);
        p.setData(Primordia.FORM, new PlayerForm(Optional.of(g), Stage.TIDE_POOL, Optional.of(g.id()), Optional.of(g), dev.primordia.core.dwell.Dwelling.LAND));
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
        p.serverLevel().playSound(null, pool.get(), PrimordiaSounds.EGG_HATCH.get(), SoundSource.PLAYERS, 1.0f, 1.6f);
        habit.ifPresent(h -> dev.primordia.neoforge.progress.Progression.unlockPart(p, h.part, dev.primordia.core.journal.PartFind.HUMAN));
        if (!dev.primordia.neoforge.moment.Openings.taken(p)) firstWords(p); // the ship's opening says them at its end
        return true;
    }

    /** What a new Spawnling is told. */
    public static void firstWords(ServerPlayer p) {
        dev.primordia.neoforge.util.Notify.news(p, Notify.text("tidepool.tide_pool.hatched_as_spawnling_eat")
                .append(Keys.stance()).append(") and swim to it. Stay in the water: you dry out on land.")
                .withStyle(ChatFormatting.AQUA));
        dev.primordia.neoforge.moment.Watching.tell(p);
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
        return hatchNewGeneration(p, findPool(p.serverLevel(), nest.getBlockPos()), nest);
    }

    /** Why this player's Starseed won't work where they stand ({@link NewGeneration#starseedBlocked}); empty if it will. */
    public static String starseedBlocked(ServerPlayer p) {
        return NewGeneration.starseedBlocked(enabled(), dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.NEW_GENERATIONS),
                dev.primordia.neoforge.stage.Lineage.rows(p).stream().anyMatch(r -> r.mark() == dev.primordia.core.lineage.LineageRules.Mark.KINDLER),
                Forms.isEvolved(p) && !isSpawnling(p), findPool(p.serverLevel(), p.blockPosition()).isPresent());
    }

    /**
     * The Starseed (Voyage's reward): a new generation in the water where the player stands, with no Nest and at any
     * stage, on the home world or a planet. The pack stays where it is until they crawl ashore.
     */
    public static boolean startStarseed(ServerPlayer p) {
        if (!starseedBlocked(p).isEmpty()) return false;
        return hatchNewGeneration(p, findPool(p.serverLevel(), p.blockPosition()), null);
    }

    private static boolean hatchNewGeneration(ServerPlayer p, Optional<BlockPos> pool, dev.primordia.neoforge.entity.NestBlockEntity nest) {
        PlayerForm form = Forms.get(p);
        Genome parent = form.genome().orElseThrow();
        int waiting = 0, staying = 0;
        for (CreatureEntity c : p.serverLevel().getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(CreatureEntity.class),
                c -> c.isAlive() && c.groupOwner().isEmpty() && c.isOwnedBy(p))) {
            if (nest != null && dev.primordia.neoforge.nest.CreatureStorage.store(p, c, true)) waiting++;
            else {
                c.setOrder(dev.primordia.core.companion.Order.STAY);
                staying++;
            }
        }
        Genome hatchling = NewGeneration.hatchling(parent);
        p.setData(Primordia.FORM, new PlayerForm(Optional.of(hatchling), Stage.TIDE_POOL, form.speciesId(), form.founderGenome(), form.born()));
        set(p, SpawnlingData.NONE.withPool(Optional.of(GlobalPos.of(p.serverLevel().dimension(), pool.get()))).withParent(Optional.of(parent)));
        EvolutionData d = Evolution.get(p);
        for (String part : SwimParts.unlockedAt(0)) d = d.unlock(part);
        Evolution.set(p, d);
        p.getFoodData().setFoodLevel(20); // a hatchling starts fed, as offspring do in Spore
        p.setRespawnPosition(p.serverLevel().dimension(), nest != null ? nest.getBlockPos().above() : p.blockPosition(), p.getYRot(), true, false);
        Stages.recordSpecies(p); // the species stays a creature species and keeps its body; see SpeciesBook.player
        Forms.applyStats(p);
        p.refreshDimensions();
        Forms.sync(p);
        syncProgress(p);
        swimTo(p, pool.get());
        p.serverLevel().playSound(null, pool.get(), PrimordiaSounds.EGG_HATCH.get(), SoundSource.PLAYERS, 1.0f, 1.6f);
        Notify.event(p, "tidepool", "tidepool.tide_pool.generation_species_hatched_in", hatchling.generation());
        com.mojang.logging.LogUtils.getLogger().info("{} started a new generation ({}) at {}", p.getScoreboardName(), hatchling.generation(), nest != null ? "the Nest at " + nest.getBlockPos().toShortString() : p.blockPosition().toShortString());
        if (waiting > 0 && staying == 0) Notify.news(p, Notify.Tone.NOTE, "tidepool.tide_pool.pack_waits_in_nest");
        else if (waiting == 0 && staying > 0) Notify.news(p, Notify.Tone.NOTE, "tidepool.tide_pool.pack_stays_until_return");
        else if (waiting > 0) Notify.news(p, Notify.Tone.NOTE, "tidepool.tide_pool.pack_wait_in_nest", waiting);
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
            carryOn(p, parent.get());
            Notify.news(p, Notify.Tone.HINT, "tidepool.tide_pool.pool_gone_so_are");
            return;
        }
        set(p, SpawnlingData.NONE);
        p.setData(Primordia.FORM, PlayerForm.HUMAN);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        Notify.news(p, Notify.Tone.HINT, "tidepool.tide_pool.pool_gone_so_hatched");
    }

    /** Ends a new generation that hasn't grown up: the land body it was laid by carries on, in the furthest stage it had reached. */
    private static void carryOn(ServerPlayer p, Genome parent) {
        PlayerForm form = Forms.get(p);
        Mates.forget(p);
        set(p, SpawnlingData.NONE);
        p.setData(Primordia.FORM, new PlayerForm(Optional.of(parent), Stage.CREATURE, form.speciesId(), form.founderGenome(), form.born()));
        Stages.restoreFurthest(p);
        Stages.recordSpecies(p);
        Forms.applyStats(p);
        p.refreshDimensions();
        Forms.sync(p);
        syncProgress(p);
    }

    /**
     * Undoes a new generation that was started by accident ({@code /primordia generation undo}): the player is back in their own body, by the Nest it was
     * started at. What they ate and earned as a Spawnling stays, as it would have ashore. False if they aren't the Spawnling of a new generation.
     */
    public static boolean undoNewGeneration(ServerPlayer p) {
        Optional<Genome> parent = data(p).parent();
        if (!isSpawnling(p) || parent.isEmpty()) return false;
        carryOn(p, parent.get());
        p.setHealth(p.getMaxHealth());
        BlockPos home = p.getRespawnPosition();
        ServerLevel level = p.server.getLevel(p.getRespawnDimension());
        if (home != null && level != null) p.teleportTo(level, home.getX() + 0.5, home.getY(), home.getZ() + 0.5, p.getYRot(), 0);
        Notify.event(p, "tidepool", "tidepool.tide_pool.taken_back");
        com.mojang.logging.LogUtils.getLogger().info("The new generation of {} was undone", p.getScoreboardName());
        return true;
    }

    private static void commands(net.neoforged.neoforge.event.RegisterCommandsEvent e) {
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("primordia").requires(s -> s.hasPermission(2))
                .then(net.minecraft.commands.Commands.literal("generation").then(net.minecraft.commands.Commands.literal("undo")
                        .then(net.minecraft.commands.Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player()).executes(c -> {
                            ServerPlayer p = net.minecraft.commands.arguments.EntityArgument.getPlayer(c, "player");
                            if (!undoNewGeneration(p)) {
                                c.getSource().sendFailure(Component.literal(p.getScoreboardName() + " isn't the Spawnling of a new generation"));
                                return 0;
                            }
                            c.getSource().sendSuccess(() -> Component.literal(p.getScoreboardName() + " is back in their own body"), true);
                            return 1;
                        })))));
    }

    // ---- the body ------------------------------------------------------------------------------------------

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tide_" + name);
    }

    @SuppressWarnings("unchecked")
    private static final Holder<Attribute>[] ATTRS = new Holder[]{Attributes.MAX_HEALTH, Attributes.SCALE, Attributes.ARMOR,
            Attributes.ARMOR_TOUGHNESS, Attributes.WATER_MOVEMENT_EFFICIENCY, Attributes.MOVEMENT_SPEED,
            Attributes.ENTITY_INTERACTION_RANGE, Attributes.BLOCK_INTERACTION_RANGE, Attributes.OXYGEN_BONUS};
    private static final String[] NAMES = {"health", "scale", "armor", "toughness", "swim", "land_slow", "reach", "block_reach", "oxygen", "jet"};

    /** Health in half-hearts at each growth step: 3 hearts at hatching, 8 at full size. */
    public static double health(int step) {
        return 6 + 2 * step;
    }

    /**
     * The Spawnling body's attributes: tiny scale from the growth step, small health, fast in water and slow on land,
     * short reach, and armour that does nothing ({@link StageRules.Feature#GEAR_BONUS}). Called by
     * {@link Forms#applyStats} instead of the land body's stats.
     */
    public static void applyStats(ServerPlayer p) {
        int step = data(p).step();
        modifier(p, Attributes.MAX_HEALTH, "health", health(step) - 20, AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.SCALE, "scale", TidePoolRules.scaleAt(data(p).growth()) - 1, AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.ARMOR, "armor", -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        modifier(p, Attributes.ARMOR_TOUGHNESS, "toughness", -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        modifier(p, Attributes.WATER_MOVEMENT_EFFICIENCY, "swim", 1.0, AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.OXYGEN_BONUS, "oxygen", 1024, AttributeModifier.Operation.ADD_VALUE);
        // Jet fins (found on Glimmerfry) make you faster; cilia (found on Nippers) slower but sharper.
        modifier(p, Attributes.MOVEMENT_SPEED, "jet", Forms.genome(p).map(dev.primordia.core.tidepool.SwimParts::swimSpeed).orElse(0.0),
                AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        modifier(p, Attributes.ENTITY_INTERACTION_RANGE, "reach", TidePoolRules.REACH, AttributeModifier.Operation.ADD_VALUE);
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
        Mates.tick(p);
        MouthFirst.tick(p);
        if (p.tickCount % 10 == 0) reviveByTouch(p, 10);
        SpawnlingData d = data(p);
        boolean wet = p.isInWaterOrBubble();
        if (wet) p.setAirSupply(p.getMaxAirSupply());
        // Moisture: refills only in real water, holds in rain or a puddle, drains on land (boats and mounts too).
        boolean deep = wet && (p.tickCount % 10 == 0 ? deepWater(p) : lastDeep.get().contains(p.getUUID()));
        if (p.tickCount % 10 == 0) { if (deep) lastDeep.get().add(p.getUUID()); else lastDeep.get().remove(p.getUUID()); }
        int m = TidePoolRules.moisture(d.moisture(), deep, wet, p.isInWaterOrRain());
        if (m != d.moisture()) {
            if (m == TidePoolRules.MOISTURE_LOW - 1) Notify.bar(p, Notify.Tone.NEWS, "tidepool.tide_pool.re_drying_out_get");
            d = d.withMoisture(m);
            set(p, d);
            if (m % 20 == 0 || m == TidePoolRules.MOISTURE_MAX) syncProgress(p);
        }
        if (m == 0 && !Forms.isDowned(p)) {
            washBack(p);
            return;
        }
        // Full grown: leaving ends the stage for good, so it takes a deliberate choice (holding sneak where a way out
        // is), never a boat ride, a lily pad or an ice floe.
        WayOut way = TidePoolRules.fullSize(d.growth()) ? wayOut(p) : null;
        dev.primordia.neoforge.progress.Prompts.ashore(p, way == WayOut.SHORE);
        if (way != null) {
            if (d.ashore() == 0) p.displayClientMessage(Notify.text("tidepool.way_out." + way.id() + ".hold", Keys.sneak()).withStyle(ChatFormatting.AQUA), true);
            int t = p.isShiftKeyDown() ? d.ashore() + 1 : Math.max(1, way == WayOut.SEA ? 1 : d.ashore());
            set(p, d.withAshore(t));
            if (p.isShiftKeyDown() && t == 2) Notify.bar(p, Notify.Tone.NEWS, "tidepool.way_out." + way.id() + ".going");
            if (t >= ASHORE_TICKS) {
                leave(p, way);
                return;
            }
        } else if (d.ashore() != 0) set(p, data(p).withAshore(0));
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
        if (!(e.getEntity() instanceof ServerPlayer p) || !isSpawnling(p)) return;
        // Coming back from the End is not a death; dying costs a little growth (never a step), so drying out or
        // dying is never a free trip home.
        if (!e.isEndConquered()) {
            SpawnlingData d = data(p);
            int g = TidePoolRules.afterDeath(d.growth());
            if (g < d.growth()) {
                set(p, d.withGrowth(g));
                Notify.bar(p, Notify.Tone.NEWS, "tidepool.tide_pool.lost_growth", (d.growth() - g));
            }
        }
        afterRespawn(p);
    }

    /** Puts a respawned Spawnling back in its pool, or on land if the pool is gone. Public for game tests. */
    public static void afterRespawn(ServerPlayer p) {
        afterRespawn(p, true);
    }

    static void afterRespawn(ServerPlayer p, boolean heal) {
        if (!isSpawnling(p)) return;
        SpawnlingData d = data(p).withMoisture(TidePoolRules.MOISTURE_MAX).withAshore(0);
        set(p, d);
        Optional<GlobalPos> pool = d.pool();
        ServerLevel level = pool.map(g -> p.server.getLevel(g.dimension())).orElse(null);
        if (level == null) {
            fallBackToLand(p);
            return;
        }
        BlockPos at = pool.get().pos();
        if (!isWater(level, at)) {
            // The saved spot was filled in, drained or griefed: look for water nearby, then further out, then a
            // teammate's pool, before giving up. Another player draining your pool never ends your stage.
            Optional<BlockPos> near = findPool(level, at, POOL_RESEARCH);
            if (near.isEmpty()) near = findPool(level, at, TidePoolRules.SEA_START_RANGE * 2);
            if (near.isEmpty()) {
                Optional<GlobalPos> team = teamPool(p);
                if (team.isPresent()) {
                    level = p.server.getLevel(team.get().dimension());
                    near = Optional.of(team.get().pos());
                }
            }
            if (near.isEmpty() || level == null) {
                fallBackToLand(p);
                return;
            }
            at = near.get();
            set(p, data(p).withPool(Optional.of(GlobalPos.of(level.dimension(), at))));
        }
        if (level != p.serverLevel()) {
            p.teleportTo(level, at.getX() + 0.5, at.getY() + 0.2, at.getZ() + 0.5, p.getYRot(), p.getXRot());
        } else {
            swimTo(p, at);
        }
        Forms.applyStats(p);
        if (heal) p.setHealth(p.getMaxHealth());
        syncProgress(p);
    }

    // ---- the Swim Editor and crawling ashore -------------------------------------------------------------------

    /** In water, by the fluid at the player's feet (works before the first tick updates {@code isInWater}). */
    public static boolean inWater(Player p) {
        return p.isInWater() || p.level().getFluidState(p.blockPosition()).is(FluidTags.WATER);
    }

    /**
     * The journal's Swim Editor link. As in Spore's cell stage, where the editor only opens after a mate call, it opens
     * the Swim Editor only once a mate has been met and not yet used; before that it says how to find one.
     */
    public static boolean openSwimEditorByKey(ServerPlayer p) {
        if (!Stages.allows(p, StageRules.Feature.SWIM_EDITOR)) return false;
        if (!Mates.met(p)) {
            p.displayClientMessage(Mates.waiting(p) ? Notify.text("tidepool.tide_pool.mate_waiting_for_follow")
                    : Notify.text("tidepool.tide_pool.find_mate_evolve_press").append(Keys.stance()).append(" to call one, then swim to it."), true);
            return false;
        }
        return openSwimEditor(p);
    }

    /** Opens the Swim Editor for a Spawnling in water. False (with a message) otherwise. */
    public static boolean openSwimEditor(ServerPlayer p) {
        if (!Stages.allows(p, StageRules.Feature.SWIM_EDITOR)) return false;
        if (!inWater(p)) {
            p.displayClientMessage(Notify.text("tidepool.tide_pool.evolve_in_water"), true);
            return false;
        }
        Evolution.sync(p);
        Forms.sync(p);
        syncProgress(p);
        dev.primordia.neoforge.form.EditorSafety.opened(p);
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.OpenEditorPayload(p.getId()));
        return true;
    }

    /** Spawnlings within {@code range} blocks of this one, itself included. */
    public static int spawnlingsNear(ServerPlayer p, double range) {
        return p.serverLevel().getEntitiesOfClass(ServerPlayer.class, p.getBoundingBox().inflate(range), TidePool::isSpawnling).size();
    }

    /** A pool (still water) of an online teammate's Spawnling, if any. */
    static Optional<GlobalPos> teamPool(ServerPlayer p) {
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) {
            if (o == p || !isSpawnling(o) || !dev.primordia.neoforge.team.Teams.allied(p, o)) continue;
            Optional<GlobalPos> pool = data(o).pool();
            if (pool.isEmpty()) continue;
            ServerLevel l = p.server.getLevel(pool.get().dimension());
            if (l != null && isWater(l, pool.get().pos())) return pool;
        }
        return Optional.empty();
    }

    /** Ticks each pair (helper, downed) has spent touching, for revive by touch. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, Integer>> touching = dev.primordia.neoforge.util.ServerScoped.of(() -> new java.util.HashMap<>()); // memory-only: revive-by-touch progress

    /**
     * Revive by touch: Spawnlings carry no food to feed a downed teammate, so staying pressed against it for two
     * seconds brings it back instead. Public for game tests (mock players aren't ticked).
     */
    public static void reviveByTouch(ServerPlayer helper, int ticks) {
        if (Forms.isDowned(helper)) return;
        for (ServerPlayer o : helper.serverLevel().getEntitiesOfClass(ServerPlayer.class, helper.getBoundingBox().inflate(TidePoolRules.REVIVE_TOUCH_RANGE),
                o -> o != helper && isSpawnling(o) && Forms.isDowned(o) && dev.primordia.neoforge.team.Teams.allied(helper, o))) {
            int t = touching.get().merge(o.getUUID(), ticks, Integer::sum);
            if (t >= TidePoolRules.REVIVE_TOUCH_TICKS) {
                touching.get().remove(o.getUUID());
                Forms.revive(o, helper);
                helper.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.HEART, o.getX(), o.getY() + 0.2, o.getZ(), 4, 0.2, 0.2, 0.2, 0);
            } else if (t == ticks) {
                Notify.bar(helper, Notify.Tone.NEWS, "tidepool.tide_pool.stay_close_revive", o.getName().getString());
            }
            return;
        }
    }

    /** How far around a lost pool spot to look for its water again. */
    static final int POOL_RESEARCH = 6;

    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Set<java.util.UUID>> lastDeep = dev.primordia.neoforge.util.ServerScoped.of(() -> new java.util.HashSet<>()); // memory-only: last tick's depth check

    /** Water that refills moisture: a pool, not a puddle, a stream or a bucket splash. */
    static boolean deepWater(Player p) {
        return inWater(p) && waterAround(p.level(), p.blockPosition()) >= TidePoolRules.DEEP_WATER;
    }

    /** The way out a full-grown Spawnling is at, or null: dry ground, the floor of a cave, or the seabed past the drop-off. */
    @org.jetbrains.annotations.Nullable
    public static WayOut wayOut(ServerPlayer p) {
        BlockPos at = p.blockPosition();
        if (!p.level().getFluidState(at).isEmpty() || p.isInWaterOrBubble()) return p.onGround() && inOwnWorld(p) && pastTheDropOff(p.level(), at) ? WayOut.SEA : null;
        if (!canCrawlOutHere(p)) return null;
        return dev.primordia.neoforge.nest.NestPlaces.at(p.serverLevel(), at) == dev.primordia.core.dwell.Dwelling.UNDERGROUND ? WayOut.SINK : WayOut.SHORE;
    }

    /** Whether this is the floor of water deep enough to be the open sea, not a shaft: it is as deep a few blocks off to every side but one. */
    private static boolean pastTheDropOff(Level level, BlockPos at) {
        int deep = 0;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) if (seaOver(level, at.relative(d, 4).above(2))) deep++;
        return deep >= 3 && seaOver(level, at);
    }

    private static boolean seaOver(Level level, BlockPos at) {
        int over = at.getY();
        BlockPos.MutableBlockPos m = at.mutable();
        while (m.getY() - over < WayOut.DROP_OFF - 2 && level.getFluidState(m).is(FluidTags.WATER)) m.move(net.minecraft.core.Direction.UP);
        return m.getY() - over >= WayOut.DROP_OFF - 2;
    }

    /** In the pool's own world. */
    private static boolean inOwnWorld(ServerPlayer p) {
        return data(p).pool().map(g -> g.dimension() == p.level().dimension()).orElse(p.level().dimension() == Level.OVERWORLD);
    }

    /** Solid, real land: standing on it, not riding, not on a lily pad or ice, and in the pool's own world. */
    static boolean canCrawlOutHere(ServerPlayer p) {
        if (p.isPassenger() || !p.onGround()) return false;
        var below = p.level().getBlockState(p.getOnPos());
        if (below.is(net.minecraft.world.level.block.Blocks.LILY_PAD) || below.is(net.minecraft.tags.BlockTags.ICE)) return false;
        return inOwnWorld(p);
    }

    /**
     * Dried out: washed back to the pool with full moisture. Not a death and no damage, so nothing (Peaceful, food,
     * a revive) can turn it into a way to live on land.
     */
    public static void washBack(ServerPlayer p) {
        Mates.forget(p);
        set(p, data(p).withMoisture(TidePoolRules.MOISTURE_MAX).withAshore(0));
        if (p.isPassenger()) p.stopRiding();
        afterRespawn(p, false);
        if (isSpawnling(p)) {
            p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TIDE_SPLASH.get(), SoundSource.PLAYERS, 0.8f, 1.6f);
            Notify.bar(p, Notify.Tone.NEWS, "tidepool.tide_pool.dried_out_washed_back");
        }
        syncProgress(p);
    }

    /** Ticks a full-grown Spawnling must spend on dry ground before it crawls ashore. */
    public static final int ASHORE_TICKS = 40;

    /**
     * Crawling ashore: a full-size Spawnling on dry ground becomes a creature. Its swim body becomes a land body
     * ({@link SwimToLand}), which is also the species' founder body from now on; the parts that adds are unlocked;
     * it earns the crawl-out DNA; the Tide Pool is recorded as finished and the creature stage begins.
     */
    public static boolean crawlAshore(ServerPlayer p) { return leave(p, WayOut.SHORE); }

    /** Leaving by any of the ways out, each with a body of its own ({@link WayOut}), the species born to where it leads. */
    public static boolean leave(ServerPlayer p, WayOut way) {
        if (!isSpawnling(p) || !TidePoolRules.fullSize(data(p).growth())) return false;
        dev.primordia.neoforge.progress.Prompts.done(p, dev.primordia.core.journal.InstinctPrompts.Prompt.ASHORE);
        if (data(p).newGeneration()) return grownUp(p, way);
        PlayerForm form = Forms.get(p);
        Genome swim = form.genome().orElseThrow();
        SpawnlingData d = data(p);
        Genome land = way.body(swim, d.food(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        dev.primordia.neoforge.progress.Progression.giveDna(p, TidePoolRules.CRAWL_OUT_DNA, DNA_ASHORE);
        EvolutionData ev = Evolution.get(p);
        for (String part : SwimToLand.partsAdded(swim, land)) ev = ev.unlock(part);
        Evolution.set(p, ev);
        p.setData(Primordia.FORM, new PlayerForm(Optional.of(land), Stage.TIDE_POOL, form.speciesId(), Optional.of(land), way.born));
        dev.primordia.neoforge.stage.Lineage.tidePoolDone(p, d.food()); // the Tide Pool's mark, before the food log goes
        set(p, SpawnlingData.NONE);
        Stages.completeCurrent(p); // tide pool finished: on to the creature stage
        form.speciesId().ifPresent(id -> dev.primordia.neoforge.species.SpeciesRegistry.get(p.server)
                .update(id, s -> s.withFounderBody(land).withBody(land).withStage(StageRules.later(s.stage(), Stage.CREATURE))));
        Stages.recordSpecies(p);
        Forms.applyStats(p);
        p.refreshDimensions();
        Forms.sync(p);
        syncProgress(p);
        afterBreath(p, () -> {
            Notify.event(p, "tidepool", way == WayOut.SHORE ? "tidepool.tide_pool.crawled_ashore_as_visit" : "tidepool.way_out." + way.id() + ".done", dietWord(land));
            // What the sea gave the land body, spelled out (cell-stage research, point 3: carry-over nobody sees doesn't count).
            if (way == WayOut.SEA) dev.primordia.neoforge.util.Notify.news(p, Notify.text("tidepool.way_out.sea.kept").withStyle(ChatFormatting.GRAY));
            else dev.primordia.neoforge.util.Notify.news(p, Component.literal(carriedOver(SwimToLand.carried(swim, land))).withStyle(ChatFormatting.GRAY));
        });
        return true;
    }

    /**
     * A new generation at full size crawls ashore into its parent's body ({@link NewGeneration#grownUp}). It earns the
     * crawl-out DNA; the species' founder and records are left alone, and the player returns to the creature stage
     * with everything they had there. A way out other than the last one changes the element the species is born to.
     */
    private static boolean grownUp(ServerPlayer p, WayOut way) {
        PlayerForm form = Forms.get(p);
        SpawnlingData d = data(p);
        Genome parent = d.parent().orElseThrow();
        Genome land = way.fit(NewGeneration.grownUp(parent, form.genome().orElseThrow(), d.food(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE), d.food(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        dev.primordia.neoforge.progress.Progression.giveDna(p, TidePoolRules.CRAWL_OUT_DNA, DNA_ASHORE);
        EvolutionData ev = Evolution.get(p);
        for (String part : SwimToLand.partsAdded(parent, land)) ev = ev.unlock(part);
        Evolution.set(p, ev);
        p.setData(Primordia.FORM, new PlayerForm(Optional.of(land), Stage.TIDE_POOL, form.speciesId(), form.founderGenome(), way.born));
        set(p, SpawnlingData.NONE);
        Stages.completeCurrent(p); // the Tide Pool is already finished: this only moves them back to their land stage
        Stages.restoreFurthest(p); // a Starseed generation finished far more than the creature stage
        Stages.recordSpecies(p);
        Forms.applyStats(p);
        p.refreshDimensions();
        Forms.sync(p);
        syncProgress(p);
        boolean newMouth = SwimToLand.partsAdded(parent, land).stream().anyMatch(id -> id.startsWith("primordia:mouth_"));
        afterBreath(p, () -> Notify.event(p, "tidepool", way == WayOut.SHORE ? "tidepool.tide_pool.generation_crawled_ashore_in" : "tidepool.way_out." + way.id() + ".generation", land.generation(), (newMouth ? ", now a " + dietWord(land) + "." : ".")));
        return true;
    }

    /** Says something once the breath held after crawling out is let go. */
    private static void afterBreath(ServerPlayer p, Runnable say) {
        dev.primordia.neoforge.stage.Transitions.later(p.server, dev.primordia.core.tidepool.PoolSenses.BREATH_TICKS, () -> {
            if (!p.hasDisconnected()) say.run();
        });
    }

    /** One line on what crawling ashore kept and changed. */
    static String carriedOver(SwimToLand.Carried c) {
        String pretty = c.mouthAfter() == null ? "" : dev.primordia.neoforge.progress.Progression.prettyPart(c.mouthAfter()).toLowerCase(java.util.Locale.ROOT);
        // It stands over the hotbar, so it has to fit a small window.
        String legs = c.finLegs() > 0 ? "Your fins became paddle legs" : "You grew stout legs";
        String mouth = c.mouthBefore() == null ? "you have a " + pretty
                : c.mouthBefore().equals(c.mouthAfter()) ? "you kept your " + pretty
                : "your mouth became a " + pretty;
        String kept = c.kept() == 0 ? "." : ", and " + c.kept() + (c.kept() == 1 ? " more part" : " more parts") + " came along.";
        return legs + ", " + mouth + kept;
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
        // A Spawnling is only safe from land players and pets in its own water; beached, it is fair game.
        boolean beached = e.getEntity() instanceof Player vp && isSpawnling(vp) && !waterHere(vp);
        if (a != null && v != null && !StageRules.canHurt(a, v) && !beached || protectedFromGroups(attacker, e.getEntity())) {
            e.setCanceled(true);
            return;
        }
        if (attacker instanceof ServerPlayer sp && isSpawnling(sp) && !WaterPowers.powerHit()) {
            // A Spawnling only bites in its own world: micro-swimmers, fish, squid and sea monsters. Land creatures
            // (the apex included) can't be farmed by something that small.
            LivingEntity target = e.getEntity();
            boolean sea = target instanceof net.minecraft.world.entity.animal.WaterAnimal || target instanceof net.minecraft.world.entity.monster.Enemy
                    || target instanceof CreatureEntity c && isMicroSwimmer(c);
            if (!sea || target instanceof CreatureEntity c2 && !isMicroSwimmer(c2)) {
                e.setCanceled(true);
                return;
            }
            // The bite cap holds for anything it throws or shoots too, so bows and tridents can't farm the sea.
            // Its own bite always lands in full: a bare fin's hit is 1 whatever its size, so it isn't measured by that.
            // A snout barb (found on Lurkjaws) adds to the bite on top of the cap.
            float barb = Forms.genome(sp).map(dev.primordia.core.tidepool.SwimParts::barbBite).orElse(0f);
            float size = TidePoolRules.bite(data(sp).step());
            float capped = (ownBite(sp, e.getSource()) ? size : Math.min(e.getAmount(), size)) + barb;
            // Hunting: a sprint-swim bite strikes harder, and a Shellmite's shell needs fangs or a barb to crack.
            var kind = target instanceof MicroSwimmer m ? m.kind() : null;
            boolean striking = sp.isSprinting() && inWater(sp);
            float hit = dev.primordia.core.tidepool.SwimHunting.bite(capped, striking, kind, Forms.genome(sp).orElse(null));
            e.setAmount(hit);
            if (kind == dev.primordia.core.tidepool.MicroSwimmers.Kind.SHELLMITE && hit < capped * (striking ? dev.primordia.core.tidepool.SwimHunting.STRIKE : 1) && sp.tickCount % 10 == 0)
                Notify.bar(sp, Notify.Tone.NOTE, "tidepool.tide_pool.shell_turns_bite_fangs");
            if (striking) sp.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT,
                    target.getX(), target.getY() + target.getBbHeight() / 2, target.getZ(), 4, 0.1, 0.1, 0.1, 0.05);
        }
        // ...and a monster that already had it in its sights (or a stray trident) does nothing while it is in water.
        if (e.getEntity() instanceof Player sv && isSpawnling(sv) && waterHere(sv) && attacker instanceof net.minecraft.world.entity.monster.Enemy
                && !(attacker instanceof CreatureEntity)) {
            e.setCanceled(true);
            return;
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

    /** Whether this hit is the Spawnling's own bite: melee, and not with a weapon in hand (that keeps the cap). */
    private static boolean ownBite(ServerPlayer p, net.minecraft.world.damagesource.DamageSource source) {
        if (!meleeBite(p, source)) return false;
        boolean[] armed = {false};
        p.getMainHandItem().forEachModifier(net.minecraft.world.entity.EquipmentSlot.MAINHAND, (attr, mod) -> armed[0] |= attr.is(Attributes.ATTACK_DAMAGE));
        return !armed[0];
    }

    /** Whether this hit is a melee bite by {@code p}: not thorns, a shot, or one of its powers. */
    static boolean meleeBite(ServerPlayer p, net.minecraft.world.damagesource.DamageSource source) {
        return source.is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() == p && !WaterPowers.powerHit();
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
        if (seenStep(p) >= SNAP_SAFE_STEP || p.getRandom().nextDouble() >= SNAP_CHANCE) return;
        for (var fish : p.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.animal.AbstractFish.class, p.getBoundingBox().inflate(1.0),
                f -> !(f instanceof net.minecraft.world.entity.animal.TropicalFish) && !(f instanceof net.minecraft.world.entity.animal.Pufferfish))) {
            fish.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, p.getEyePosition());
            p.hurt(p.damageSources().mobAttack(fish), SNAP_DAMAGE);
            p.serverLevel().playSound(null, fish.blockPosition(), PrimordiaSounds.TIDE_BITE.get(), SoundSource.HOSTILE, 0.5f, 1.6f);
            return;
        }
    }

    /**
     * The growth step hunters and big fish judge this Spawnling by: its own, or one more with a dorsal fin
     * ({@link dev.primordia.core.tidepool.SwimParts#apparentStep}).
     */
    public static int seenStep(Player p) {
        int step = data(p).step();
        return Forms.genome(p).map(g -> dev.primordia.core.tidepool.SwimParts.apparentStep(g, step)).orElse(step);
    }

    /** Land creatures (wild or tamed) leave Spawnlings alone: a Spawnling is far too small to notice. */
    private static void changeTarget(LivingChangeTargetEvent e) {
        LivingEntity target = e.getNewAboutToBeSetTarget();
        // Vanilla monsters (drowned, guardians, zombies...) don't hunt Spawnlings in the water either: as in the
        // cell stage, the threats in the pool are the pool's own life. Beached, a Spawnling is fair game.
        if (target instanceof Player sp && isSpawnling(sp) && waterHere(sp) && e.getEntity() instanceof net.minecraft.world.entity.monster.Enemy) {
            e.setCanceled(true);
            return;
        }
        if (target instanceof Player p && isSpawnling(p) && waterHere(p) && e.getEntity() instanceof CreatureEntity c && !isMicroSwimmer(c))
            e.setCanceled(true);
        // ...and leave micro-swimmers alone: they are Spawnling food, not theirs.
        if (target instanceof MicroSwimmer && e.getEntity() instanceof CreatureEntity c && !isMicroSwimmer(c)) e.setCanceled(true);
    }

    /** Whether a creature lives in the Tide Pool alongside Spawnlings (added with the micro-swimmers). */
    public static boolean isMicroSwimmer(CreatureEntity c) {
        return c instanceof MicroSwimmer;
    }
}
