package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.progress.StageGoals.Style;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server side of the creature-stage goal: alpha and apex rewards, the lair, play style and its ability. */
public final class Goals {
    private Goals() {}

    // ---- alphas --------------------------------------------------------------------------------------------

    /** True if {@code id} is new to the player and is the next tier of its line (always true for untiered parts). */
    static boolean nextFind(String id, java.util.Collection<String> have) {
        return !have.contains(id) && dev.primordia.core.part.PartTiers.onFind(dev.primordia.core.part.PartTiers.baseOf(id), have,
                PartDataLoader.INSTANCE).filter(id::equals).isPresent();
    }

    /** Parts this player doesn't have, from {@code preferred} first, then from every non-starter part. */
    static List<String> missingParts(ServerPlayer player, List<String> preferred, int count, net.minecraft.util.RandomSource random) {
        var have = Evolution.get(player).unlockedParts();
        List<String> own = new ArrayList<>(preferred.stream().filter(id -> !have.contains(id)).distinct().toList());
        Collections.shuffle(own, new java.util.Random(random.nextLong()));
        List<String> out = new ArrayList<>(own.subList(0, Math.min(count, own.size())));
        if (out.size() < count) {
            List<String> rest = new ArrayList<>();
            PartDataLoader.INSTANCE.all().forEach((id, def) -> {
                if (def.unlock().type() != UnlockRule.Type.STARTER && def.unlock().type() != UnlockRule.Type.ALIEN && !out.contains(id) && nextFind(id, have)) rest.add(id);
            });
            Collections.sort(rest);
            Collections.shuffle(rest, new java.util.Random(random.nextLong()));
            out.addAll(rest.subList(0, Math.min(count - out.size(), rest.size())));
        }
        return out;
    }

    /**
     * An alpha defeated or impressed: a sample of its extra biome part the first time for each species, and a
     * 25% chance after that, so alphas don't replace fossils.
     */
    public static void alphaDealt(ServerPlayer player, CreatureEntity alpha) {
        if (!dev.primordia.neoforge.form.Forms.isEvolved(player)) return;
        dev.primordia.neoforge.data.Journals.note(player, dev.primordia.core.journal.Chronicle.Kind.BEAST, alpha.getName().getString(), "alpha");
        String species = dev.primordia.neoforge.social.Social.species(alpha);
        String part = alpha.alphaPart();
        EvolutionData d = Evolution.get(player);
        boolean first = !d.goals().alphaSpecies().contains(species);
        if (first) Evolution.set(player, d.withGoals(d.goals().withAlpha(species)));
        dev.primordia.neoforge.stage.Transitions.award(player, "discover/alpha");
        StudyLadders.reach(player, species, alpha.genome().map(g -> g.name()).filter(n -> !n.isBlank()).orElse(alpha.getName().getString()),
                dev.primordia.core.progress.StudyLadder.Rung.ALPHA);
        if (part.isEmpty()) return;
        if (first || alpha.getRandom().nextDouble() < StageGoals.ALPHA_REPEAT_SAMPLE_CHANCE) {
            alpha.spawnAtLocation(GeneticSampleItem.of(part));
        }
    }

    // ---- the apex ------------------------------------------------------------------------------------------

    /** The apex defeated or calmed: the first time, a lot of DNA, part samples and the stage goal. */
    public static void apexDealt(ServerPlayer player, CreatureEntity apex, String how) {
        if (!dev.primordia.neoforge.form.Forms.isEvolved(player)) return;
        dev.primordia.neoforge.data.Journals.note(player, dev.primordia.core.journal.Chronicle.Kind.BEAST, apex.getName().getString(), "apex");
        if (dev.primordia.neoforge.nether.NetherApex.is(apex)) { dev.primordia.neoforge.nether.NetherApex.dealt(player, apex, how); return; }
        if (dev.primordia.neoforge.voyage.PlanetLife.isApex(apex)) { dev.primordia.neoforge.voyage.PlanetLife.apexDealt(player, apex, how); return; }
        EvolutionData d = Evolution.get(player);
        if (d.goals().apexDealt()) {
            player.displayClientMessage(Notify.text("progress.goals.have_already_dealt_with"), true);
            return;
        }
        Evolution.set(player, d.withGoals(d.goals().withApexDealt()));
        Progression.giveDna(player, StageGoals.APEX_DNA, how + " " + apex.getName().getString());
        List<String> parts = apex.genome().map(g -> g.parts().stream().map(p -> p.partId()).toList()).orElse(List.of());
        for (String id : missingParts(player, parts, StageGoals.APEX_SAMPLES, apex.getRandom())) apex.spawnAtLocation(GeneticSampleItem.of(id));
        player.serverLevel().playSound(null, apex.blockPosition(), PrimordiaSounds.GOAL_COMPLETE.get(), SoundSource.PLAYERS, 1.0f, 1.0f);
        Notify.event(player, "creature", "progress.goals.apex", how);
        checkComplete(player);
    }

    /**
     * The peaceful path's own reward, on top of {@link #apexDealt}: once per player, standing with every species of
     * the apex's biome and with the apex's own line rises by {@link StageGoals#APEX_CALM_STANDING}, and the calm
     * counts as {@link StageGoals#APEX_CALM_ACTS} friendly acts toward the Kindred style. The apex itself then
     * guards the player (see {@code ApexGuardGoal}).
     */
    public static void apexCalmed(ServerPlayer player, CreatureEntity apex) {
        if (!(apex.level() instanceof ServerLevel level) || !dev.primordia.neoforge.form.Forms.isEvolved(player)) return;
        if (dev.primordia.neoforge.voyage.PlanetLife.isApex(apex)) return; // a planet's apex pays through its planet's firsts
        EvolutionData d = Evolution.get(player);
        boolean nether = dev.primordia.neoforge.nether.NetherApex.is(apex);
        var lair = d.goals().nether();
        if (nether ? lair.calmed() : d.goals().apexCalmed()) return;
        Evolution.set(player, (nether ? d.withGoals(d.goals().withNether(lair.withCalmed())) : d.withGoals(d.goals().withApexCalmed()))
                .addActs(StageGoals.APEX_CALM_ACTS, 0));
        var biome = level.getBiome(apex.blockPosition());
        String biomeId = biome.unwrapKey().map(k -> k.location().toString()).orElse("");
        java.util.Set<String> species = new java.util.LinkedHashSet<>();
        for (int i = 0; i < WildSpawns.SPECIES_PER_BIOME; i++) species.add(WildSpawns.designFor(level, biomeId, biome, i).id().toString());
        species.add(dev.primordia.neoforge.social.Social.species(apex));
        for (String s : species) dev.primordia.neoforge.faction.Relations.changeStanding(player, s, StageGoals.APEX_CALM_STANDING);
        Notify.event(player, "creature", "progress.goals.word_spreads_every_creature");
    }

    /** Calming the apex needs Allied standing with a species of its biome. */
    public static boolean mayCalm(ServerPlayer player, CreatureEntity apex) {
        if (!(apex.level() instanceof ServerLevel level)) return false;
        // A planet's apex watches anyone who has surveyed every species it rules (SurveyRules.mayCalm).
        if (dev.primordia.neoforge.voyage.PlanetLife.isApex(apex)) return dev.primordia.neoforge.voyage.PlanetLife.mayCalm(player, apex);
        var biome = level.getBiome(apex.blockPosition());
        String biomeId = biome.unwrapKey().map(k -> k.location().toString()).orElse("");
        for (int i = 0; i < WildSpawns.SPECIES_PER_BIOME; i++) {
            String species = WildSpawns.designFor(level, biomeId, biome, i).id().toString();
            if (dev.primordia.neoforge.faction.Relations.band(player, species) == dev.primordia.core.social.Reputation.Band.ALLIED) return true;
        }
        return false;
    }

    /** The first fossil dug at level 3 or above holds the lair map, until you have one (no luck roll since 0.17.2). */
    public static void maybeLairMap(ServerPlayer player, ServerLevel level, BlockPos fossil) {
        if (level.dimension() == net.minecraft.world.level.Level.NETHER) { // the three lairs are Overworld lands
            dev.primordia.neoforge.nether.NetherApex.maybeLairMap(player, level);
            return;
        }
        EvolutionData d = Evolution.get(player);
        if (d.goals().hasLair() || d.goals().apexDealt() || d.level() < StageGoals.LAIR_MAP_LEVEL) return;
        giveLairMap(player);
    }

    /**
     * Finds the nearest apex biome (badlands, jungle or snowy peaks), remembers it as this player's lair and hands
     * over a map marked with it.
     */
    public static boolean giveLairMap(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        var found = level.findClosestBiome3d(b -> ApexDesigns.Lair.of(b) != null, player.blockPosition(), 6400, 32, 64);
        if (found == null) {
            player.displayClientMessage(Notify.text("progress.goals.fossil_shows_lair_map"), true);
            return false;
        }
        ApexDesigns.Lair kind = ApexDesigns.Lair.of(found.getSecond());
        BlockPos lair = found.getFirst();
        EvolutionData d = Evolution.get(player);
        Evolution.set(player, d.withGoals(d.goals().withLair(lair.getX(), lair.getZ())));
        ItemStack map = net.minecraft.world.item.MapItem.create(level, lair.getX(), lair.getZ(), (byte) 2, true, true);
        net.minecraft.world.level.saveddata.maps.MapItemSavedData.addTargetDecoration(map, lair, "+",
                dev.primordia.neoforge.MapMarkers.TUSKED_SKULL);
        map.set(net.minecraft.core.component.DataComponents.ITEM_NAME, Notify.text("progress.goals.apex_lair_map"));
        if (!player.getInventory().add(map)) player.drop(map, false);
        Notify.event(player, "creature", "progress.goals.inside_fossil_map_apex", kind.where);
        return true;
    }

    /** Near your lair with the apex still to deal with: build the lair if needed and make sure its apex is there. */
    static void lairTick(ServerPlayer player) {
        dev.primordia.neoforge.nether.NetherApex.lairTick(player);
        var g = Evolution.get(player).goals();
        if (!g.hasLair() || g.apexDealt()) return;
        double dx = g.lairX() + 0.5 - player.getX(), dz = g.lairZ() + 0.5 - player.getZ();
        if (dx * dx + dz * dz > StageGoals.LAIR_WAKE_RANGE * StageGoals.LAIR_WAKE_RANGE) return;
        ServerLevel level = player.serverLevel();
        if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, g.lairX(), g.lairZ());
        var here = level.getEntitiesOfClass(CreatureEntity.class, new AABB(new BlockPos(g.lairX(), y, g.lairZ()))
                .inflate(StageGoals.LAIR_WAKE_RANGE, level.getHeight(), StageGoals.LAIR_WAKE_RANGE), CreatureEntity::isApex);
        // An apex from an older save doesn't know its lair, and its ring may still shut it in.
        if (here.stream().allMatch(a -> a.bossUnstick().lair() != null) && !here.isEmpty()) return;
        BlockPos centre = lair(level, g.lairX(), g.lairZ());
        for (CreatureEntity a : here) if (a.bossUnstick().lair() == null) a.bossUnstick().setLair(centre);
        if (!here.isEmpty()) return;
        CreatureEntity apex = Primordia.CREATURE.get().create(level);
        if (apex == null) return;
        apex.setGenome(ApexDesigns.forLair(level, centre));
        apex.moveTo(centre.getX() + 0.5, centre.getY(), centre.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        apex.setRank(StageGoals.Rank.APEX);
        LairSites.settle(level, apex, centre, centre);
        level.addFreshEntity(apex);
        Notify.alert(player, "progress.goals.something_huge_stirs_in");
    }

    /** How far from the map's mark the lair may lie, to find level ground away from ravines. */
    private static final int LAIR_SEARCH = 24;

    /** The lair at a map's mark: the one standing there, its ring opened if it is an old one, or a new one on the best ground. */
    static BlockPos lair(ServerLevel level, int x, int z) {
        BlockPos standing = LairSites.ringNear(level, x, z, LAIR_SEARCH, StageGoals.LAIR_RADIUS);
        if (standing != null) {
            LairSites.openRing(level, standing, StageGoals.LAIR_RADIUS, ringStone(ApexDesigns.Lair.of(level.getBiome(standing))));
            return standing;
        }
        BlockPos centre = LairSites.near(level, x, z, LAIR_SEARCH, StageGoals.LAIR_RADIUS);
        buildLair(level, centre);
        return centre;
    }

    private static net.minecraft.world.level.block.state.BlockState ringStone(ApexDesigns.Lair kind) {
        return kind == ApexDesigns.Lair.JUNGLE ? Blocks.MOSSY_COBBLESTONE.defaultBlockState()
                : kind == ApexDesigns.Lair.SNOWY ? Blocks.PACKED_ICE.defaultBlockState() : Blocks.RED_TERRACOTTA.defaultBlockState();
    }

    /**
     * A ring of bones and the biome's own stone around a cleared floor, with four gaps the apex can walk out of. Holes
     * in the floor are filled. Only replaces air and plants.
     */
    public static void buildLair(ServerLevel level, BlockPos centre) {
        int r = StageGoals.LAIR_RADIUS;
        ApexDesigns.Lair kind = ApexDesigns.Lair.of(level.getBiome(centre));
        var ring = ringStone(kind);
        var floorPatch = kind == ApexDesigns.Lair.JUNGLE ? Blocks.ROOTED_DIRT.defaultBlockState()
                : kind == ApexDesigns.Lair.SNOWY ? Blocks.SNOW_BLOCK.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState();
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d > r + 0.5) continue;
            BlockPos floor = new BlockPos(centre.getX() + x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, centre.getX() + x, centre.getZ() + z) - 1, centre.getZ() + z);
            for (int low = centre.getY() - 2; floor.getY() < low && low - floor.getY() <= 6; ) {
                floor = floor.above();
                if (level.getBlockState(floor).canBeReplaced()) level.setBlock(floor, ring, 3);
            }
            for (int up = 1; up <= 4; up++) {
                BlockPos above = floor.above(up);
                var state = level.getBlockState(above);
                if (state.canBeReplaced() && !state.isAir()) level.setBlock(above, Blocks.AIR.defaultBlockState(), 3);
            }
            if (LairSites.ring(x, z, r)) {
                if (!LairSites.gap(x, z)) level.setBlock(floor.above(), LairSites.bone(x, z) ? Blocks.BONE_BLOCK.defaultBlockState() : ring, 3);
            } else if (level.getRandom().nextInt(9) == 0) {
                level.setBlock(floor, floorPatch, 3);
            }
        }
    }

    // ---- play style ----------------------------------------------------------------------------------------

    /**
     * The play-style ability arrives at growth step 2 of level 4 (0.17), so the apex fight can use it. Until the
     * creature stage ends the style follows your current lean (see {@link #followLean}); then it locks.
     */
    public static void onLevelUp(ServerPlayer player, int level) {
        // Saves from before 0.17, or DNA added in one jump past the steps, still get the ability here.
        if (level >= dev.primordia.core.progress.DnaRewards.MAX_LEVEL) grantStyle(player);
        checkComplete(player);
    }

    /** A growth step between levels 4 and 5: steps 1 and 3 add a heart, step 2 brings the style ability. */
    public static void onGrowthStep(ServerPlayer player, int step) {
        if (step >= dev.primordia.core.progress.DnaRewards.STYLE_STEP) grantStyle(player);
        dev.primordia.neoforge.form.Forms.applyStats(player);
    }

    private static void grantStyle(ServerPlayer player) {
        EvolutionData d = Evolution.get(player);
        if (!d.goals().style().isEmpty()) return;
        Style s = StageGoals.style(d.socialActs(), d.predatorActs());
        Evolution.set(player, d.withGoals(d.goals().withStyle(s.name())));
        dev.primordia.neoforge.util.Notify.event(player, "creature", Notify.text("progress.goals.play_style_new_ability", s.displayName, s.ability).withStyle(ChatFormatting.GOLD)
                .append(Notify.text("progress.goals.press", s.effect).append(Keys.style())
                        .append(" to use it. It follows your lean until the stage ends.").withStyle(ChatFormatting.GRAY)));
        Prompts.show(player, dev.primordia.core.journal.InstinctPrompts.Prompt.STYLE, s.ability);
        Prompts.meet(player, "style");
        player.serverLevel().playSound(null, player.blockPosition(), PrimordiaSounds.GOAL_COMPLETE.get(), SoundSource.PLAYERS, 1.0f, 1.0f);
    }

    /**
     * After a social or predator act: once the style ability has arrived, and while the creature stage is still
     * running, the style follows the current lean. It locks when the stage ends.
     */
    public static void followLean(ServerPlayer player) {
        EvolutionData d = Evolution.get(player);
        if (d.goals().style().isEmpty() || !dev.primordia.core.stage.Stage.CREATURE.equals(dev.primordia.neoforge.stage.Stages.current(player))) return;
        if (d.stages().finished(dev.primordia.core.stage.Stage.CREATURE)) return;
        Style now = StageGoals.style(d.socialActs(), d.predatorActs());
        if (now.name().equals(d.goals().style())) return;
        Evolution.set(player, d.withGoals(d.goals().withStyle(now.name())));
        Notify.event(player, "creature", "progress.goals.lean_has_shifted_play", now.displayName, now.ability);
    }

    /** The creature stage ends once its goal is met; the stage framework records it and announces it once. */
    static void checkComplete(ServerPlayer player) {
        dev.primordia.neoforge.stage.Stages.checkCreatureGoal(player);
    }

    public static Style style(Player player) {
        return player instanceof ServerPlayer sp ? Evolution.get(sp).goals().parsedStyle() : Style.NONE;
    }

    private static final String STYLE_COOLDOWN = "style_ability";

    /** The play-style ability. Returns false if there is none yet or it is cooling down. */
    public static boolean useStyleAbility(ServerPlayer p) {
        Style s = style(p);
        if (s == Style.NONE) {
            p.displayClientMessage(Notify.text("progress.goals.play_style_ability_arrives", dev.primordia.core.progress.DnaRewards.MAX_LEVEL), true);
            return false;
        }
        long left = dev.primordia.neoforge.clock.WorldClock.cooldownLeft(p.server, STYLE_COOLDOWN, p.getUUID());
        if (left > 0) {
            p.displayClientMessage(Notify.text("progress.goals.ready_in", s.ability, left / 20), true);
            return false;
        }
        dev.primordia.neoforge.clock.WorldClock.tryCooldown(p.server, STYLE_COOLDOWN, p.getUUID(), StageGoals.ABILITY_COOLDOWN_TICKS);
        Prompts.done(p, dev.primordia.core.journal.InstinctPrompts.Prompt.STYLE);
        ServerLevel level = p.serverLevel();
        AABB area = p.getBoundingBox().inflate(StageGoals.ABILITY_RADIUS);
        switch (s) {
            case KINDRED -> {
                for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, area, c -> !c.isTame())) c.calm(StageGoals.CALM_TICKS);
                level.playSound(null, p.blockPosition(), PrimordiaSounds.PATH_KINDRED.get(), SoundSource.PLAYERS, 1.0f, 0.8f);
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.NOTE, p.getX(), p.getY() + 1.5, p.getZ(), 12, 2, 0.5, 2, 1);
            }
            case ADAPTIVE -> {
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, StageGoals.RALLY_TICKS, 1));
                p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, StageGoals.RALLY_TICKS, 0));
                for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, area, c -> c.isOwnedBy(p))) {
                    c.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, StageGoals.RALLY_TICKS, 1));
                    c.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, StageGoals.RALLY_TICKS, 0));
                }
                level.playSound(null, p.blockPosition(), PrimordiaSounds.PATH_ADAPTIVE.get(), SoundSource.PLAYERS, 1.0f, 1.0f);
            }
            case HUNTER -> {
                for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, area, c -> !c.isTame() && !c.isApex())) {
                    c.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, StageGoals.DREAD_TICKS, 1));
                    c.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, StageGoals.DREAD_TICKS, 1));
                    var away = c.position().subtract(p.position()).normalize();
                    c.knockback(1.0, -away.x, -away.z);
                }
                level.playSound(null, p.blockPosition(), PrimordiaSounds.PATH_HUNTER.get(), SoundSource.PLAYERS, 1.2f, 0.7f);
            }
            default -> { }
        }
        return true;
    }

    /** Every couple of seconds per player. */
    public static void tick(ServerPlayer player) {
        lairTick(player);
        Giants.playerTick(player);
        LoopGoals.tick(player);
        GoalScent.tick(player);
        HerdGrazing.tick(player);
        dev.primordia.neoforge.data.Journals.spotTick(player);
    }

    /** Cleared between game tests. */
    public static void reset() {
        LoopGoals.reset();
        dev.primordia.neoforge.clock.WorldClock.cooldowns().clearKind(STYLE_COOLDOWN);
        Giants.reset();
        HerdGrazing.reset();
    }

}
