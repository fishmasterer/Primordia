package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.companion.ArenaRules;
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

    /** A Space weapon part of any tier: only ships teach those ({@link SpaceParts}). */
    static boolean fromShips(String id) {
        return PartDataLoader.INSTANCE.get(dev.primordia.core.part.PartTiers.baseOf(id)).filter(d -> d.unlock().type() == UnlockRule.Type.SPACE).isPresent();
    }

    /** Parts this player doesn't have, from {@code preferred} first, then from every non-starter part. */
    static List<String> missingParts(ServerPlayer player, List<String> preferred, int count, net.minecraft.util.RandomSource random) {
        var have = Evolution.get(player).unlockedParts();
        List<String> own = new ArrayList<>(preferred.stream().filter(id -> !have.contains(id) && !dev.primordia.core.look.ApexLook.is(id)
                && !dev.primordia.core.progress.MobParts.isMobs(id, PartDataLoader.INSTANCE)).distinct().toList());
        Collections.shuffle(own, new java.util.Random(random.nextLong()));
        List<String> out = new ArrayList<>(own.subList(0, Math.min(count, own.size())));
        if (out.size() < count) {
            List<String> rest = new ArrayList<>();
            PartDataLoader.INSTANCE.all().forEach((id, def) -> {
                if (def.unlock().type() != UnlockRule.Type.STARTER && def.unlock().type() != UnlockRule.Type.ALIEN && def.unlock().type() != UnlockRule.Type.MOB && !fromShips(id) && !out.contains(id) && nextFind(id, have)) rest.add(id);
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
        dev.primordia.neoforge.data.Journals.note(player, dev.primordia.core.journal.Chronicle.Kind.BEAST, alpha.speciesName(), "alpha");
        String species = dev.primordia.neoforge.social.Social.species(alpha);
        String part = alpha.alphaPart();
        EvolutionData d = Evolution.get(player);
        boolean first = !d.goals().alphaSpecies().contains(species);
        if (first) Evolution.set(player, d.withGoals(d.goals().withAlpha(species)));
        dev.primordia.neoforge.stage.Transitions.award(player, "discover/alpha");
        StudyLadders.reach(player, species, alpha.speciesName(),
                dev.primordia.core.progress.StudyLadder.Rung.ALPHA);
        if (part.isEmpty()) return;
        if (first || alpha.getRandom().nextDouble() < StageGoals.ALPHA_REPEAT_SAMPLE_CHANCE) {
            Samples.give(player, part, alpha);
        }
    }

    // ---- the apex ------------------------------------------------------------------------------------------

    /** How an apex was dealt with, as the messages say it. */
    public static final String CALMED = "calmed", DEFEATED = "defeated";

    /** The apex defeated or calmed: the first time, a lot of DNA, part samples and the stage goal. */
    public static void apexDealt(ServerPlayer player, CreatureEntity apex, String how) {
        if (!dev.primordia.neoforge.form.Forms.isEvolved(player)) return;
        dev.primordia.neoforge.data.Journals.note(player, dev.primordia.core.journal.Chronicle.Kind.BEAST, apex.getName().getString(), "apex");
        if (dev.primordia.neoforge.nether.NetherApex.is(apex)) { dev.primordia.neoforge.nether.NetherApex.dealt(player, apex, how); return; }
        if (dev.primordia.neoforge.voyage.PlanetLife.isApex(apex)) { dev.primordia.neoforge.voyage.PlanetLife.apexDealt(player, apex, how); return; }
        Crowns.hunts(player); // an old save's first land is written down before another joins it
        EvolutionData d = Evolution.get(player);
        ApexDesigns.Lair land = apex.genome().map(ApexDesigns.Lair::home).orElse(null);
        boolean known = land == null || d.goals().hunts().dealt().contains(land.name());
        if (d.goals().apexDealt() && !known) {
            huntDone(player, apex, land, how);
            return;
        }
        if (d.goals().apexDealt()) {
            player.displayClientMessage(Notify.text("progress.goals.have_already_dealt_with"), true);
            return;
        }
        dev.primordia.neoforge.stage.CreatureProgress.Goals done = d.goals().withApexDealt();
        Evolution.set(player, d.withGoals(land == null ? done : done.withHunts(done.hunts().withDealt(land.name(), how.equals(CALMED)))));
        pays(player, apex, how, StageGoals.APEX_DNA, StageGoals.APEX_SAMPLES);
        player.serverLevel().playSound(null, apex.blockPosition(), PrimordiaSounds.GOAL_COMPLETE.get(), SoundSource.PLAYERS, 1.0f, 1.0f);
        Notify.event(player, "creature", "progress.goals.apex", how);
        checkComplete(player);
        Crowns.send(player);
    }

    private static void pays(ServerPlayer player, CreatureEntity apex, String how, int dna, int samples) {
        Progression.giveDna(player, dna, how + " " + apex.getName().getString());
        List<String> parts = apex.genome().map(g -> g.parts().stream().map(p -> p.partId()).toList()).orElse(List.of());
        for (String id : missingParts(player, parts, samples, apex.getRandom())) Samples.give(player, id, apex);
    }

    /** The apex of another land than the stage's own, for the first time: optional, and it pays less. */
    private static void huntDone(ServerPlayer player, CreatureEntity apex, ApexDesigns.Lair land, String how) {
        EvolutionData d = Evolution.get(player);
        var hunts = d.goals().hunts().withDealt(land.name(), how.equals(CALMED));
        Evolution.set(player, d.withGoals(d.goals().withHunts(hunts)));
        pays(player, apex, how, StageGoals.HUNT_DNA, StageGoals.HUNT_SAMPLES);
        player.serverLevel().playSound(null, apex.blockPosition(), PrimordiaSounds.GOAL_COMPLETE.get(), SoundSource.PLAYERS, 1.0f, 1.0f);
        Notify.event(player, "creature", "progress.goals.hunt_done", how, land.where, hunts.dealt().size(), ApexDesigns.Lair.values().length);
        Crowns.check(player);
        Crowns.send(player);
    }

    /**
     * The peaceful path's own reward, on top of {@link #apexDealt}: once per player, standing with every species of
     * the apex's biome and with the apex's own line rises by {@link StageGoals#APEX_CALM_STANDING}, and the calm
     * counts as {@link StageGoals#APEX_CALM_ACTS} friendly acts toward the Kindred style. The apex itself then
     * guards the player (see {@code ApexGuardGoal}).
     */
    public static void apexCalmed(ServerPlayer player, CreatureEntity apex) {
        StageDeeds.feat(player, dev.primordia.core.progress.StageBadges.Feat.APEX_FRIEND);
        if (!(apex.level() instanceof ServerLevel level) || !dev.primordia.neoforge.form.Forms.isEvolved(player)) return;
        if (dev.primordia.neoforge.voyage.PlanetLife.isApex(apex)) return; // a planet's apex pays through its planet's firsts
        EvolutionData d = Evolution.get(player);
        boolean nether = dev.primordia.neoforge.nether.NetherApex.is(apex);
        var lair = d.goals().nether();
        if (nether ? lair.calmed() : d.goals().apexCalmed()) return;
        Evolution.set(player, (nether ? d.withGoals(d.goals().withNether(lair.withCalmed())) : d.withGoals(d.goals().withApexCalmed()))
                .addActs(StageGoals.APEX_CALM_ACTS, 0));
        java.util.Set<String> species = new java.util.LinkedHashSet<>();
        for (var g : kin(level, apex)) species.add(g.id().toString());
        species.add(dev.primordia.neoforge.social.Social.species(apex));
        for (String s : species) dev.primordia.neoforge.faction.Relations.changeStanding(player, s, StageGoals.APEX_CALM_STANDING);
        Notify.event(player, "creature", apex.arena() != null ? "progress.goals.word_spreads_lair" : "progress.goals.word_spreads_every_creature");
    }

    /** Calming the apex needs Allied standing with a species of its biome. */
    public static boolean mayCalm(ServerPlayer player, CreatureEntity apex) {
        if (!(apex.level() instanceof ServerLevel level)) return false;
        if (apex.arena() != null) return apex.arena().trusts(player); // told at the lair: the arena is another biome
        // A planet's apex watches anyone who has surveyed every species it rules (SurveyRules.mayCalm).
        if (dev.primordia.neoforge.voyage.PlanetLife.isApex(apex)) return dev.primordia.neoforge.voyage.PlanetLife.mayCalm(player, apex);
        return !ApexKin.allied(player, kin(level, apex)).isEmpty();
    }

    /** The species an apex answers for. */
    public static List<dev.primordia.core.genome.Genome> kin(ServerLevel level, CreatureEntity apex) {
        if (apex.arena() != null) return apex.arena().kin();
        return ApexKin.of(level, level.getBiome(apex.blockPosition()), apex.genome().map(ApexDesigns.Lair::home).orElse(null));
    }

    /** Whether a fossil or a rumour may hold a lair map for them: the stage's own, or, with that dealt with, the next land's. */
    public static boolean mapDue(EvolutionData d, dev.primordia.core.dwell.Elements.Body body) {
        var g = d.goals();
        if (d.level() < StageGoals.LAIR_MAP_LEVEL) return false;
        return g.apexDealt() ? !g.hunts().on() && java.util.Arrays.stream(ApexDesigns.Lair.values()).anyMatch(l -> l.open(body) && !g.hunts().dealt().contains(l.name())) : !g.hasLair();
    }

    /**
     * The first fossil dug at level 3 or above holds the lair map, until you have one (no luck roll since 0.17.2). Once
     * that apex is dealt with, one fossil in {@link StageGoals#HUNT_MAP_EVERY} holds a map to another land's.
     */
    public static void maybeLairMap(ServerPlayer player, ServerLevel level, BlockPos fossil) {
        if (level.dimension() == net.minecraft.world.level.Level.NETHER) { // the other lairs are Overworld lands
            dev.primordia.neoforge.nether.NetherApex.maybeLairMap(player, level);
            return;
        }
        EvolutionData d = Evolution.get(player);
        if (!mapDue(d, dev.primordia.neoforge.dwell.PlayerElements.body(player)) || d.goals().apexDealt() && player.getRandom().nextInt(StageGoals.HUNT_MAP_EVERY) != 0) return;
        giveLairMap(player);
    }

    /**
     * Finds the nearest apex biome ({@link ApexDesigns.Lair}) a walk away whose apex they haven't dealt with, remembers it as this player's lair and hands
     * over a map marked with it.
     */
    public static boolean giveLairMap(ServerPlayer player) {
        var past = Crowns.hunts(player);
        var body = dev.primordia.neoforge.dwell.PlayerElements.body(player);
        var lairs = java.util.Arrays.stream(ApexDesigns.Lair.values()).filter(l -> l.open(body) && !past.dealt().contains(l.name())).toList();
        // The stage's own map leads to an easy land. After that, and for whoever can't live in one, a land that suits the body comes first.
        boolean first = StageGoals.FIRST_MAP_HOME && !Evolution.get(player).goals().apexDealt();
        if (first && mapTo(player, lairs.stream().filter(ApexDesigns.Lair::home).toList(), FOSSIL)
                || mapTo(player, lairs.stream().filter(l -> l.suits(body)).toList(), FOSSIL) || mapTo(player, lairs, FOSSIL)) return true;
        player.displayClientMessage(Notify.text("progress.goals.fossil_shows_lair_map"), true);
        return false;
    }

    private static final String FOSSIL = "progress.goals.inside_fossil_map_apex";

    /** Hands over a map to the nearest lair of any of these lands, saying so with {@code message}. False, and nothing said, if none is near enough. */
    static boolean mapTo(ServerPlayer player, List<ApexDesigns.Lair> lairs, String message) {
        ServerLevel level = player.serverLevel();
        var found = lairs.isEmpty() ? null : nearest(level, player, lairs);
        if (found == null) return false;
        var past = Crowns.hunts(player);
        ApexDesigns.Lair kind = ApexDesigns.Lair.of(found.getSecond());
        BlockPos lair = found.getFirst();
        EvolutionData d = Evolution.get(player);
        Evolution.set(player, d.withGoals(d.goals().withLair(lair.getX(), lair.getZ()).withHunts(past.to(kind.name()))));
        ItemStack map = LairMaps.create(level, lair, kind);
        net.minecraft.world.level.saveddata.maps.MapItemSavedData.addTargetDecoration(map, lair, "+",
                dev.primordia.neoforge.MapMarkers.TUSKED_SKULL);
        map.set(net.minecraft.core.component.DataComponents.ITEM_NAME, Notify.text("progress.goals.apex_lair_map"));
        if (!player.getInventory().add(map)) player.drop(map, false);
        Notify.event(player, "creature", message, kind.where);
        if (kind == ApexDesigns.Lair.CAVES) Notify.event(player, "creature", "progress.goals.lair_height", HallArena.floor(level, lair.getX(), lair.getZ()) + 1);
        return true;
    }

    /** How far a lair is looked for, and how far apart the looks are, along and up. */
    private static final int MAP_REACH = 6400, MAP_STEP = 32, MAP_UP = 64;

    /**
     * The nearest of these lands that is a walk away ({@link StageGoals#LAIR_MAP_LEAST}), on a side of them left to chance; one nearer
     * only if there is none farther off. Reads the world's generator alone, so no chunks are loaded.
     */
    @javax.annotation.Nullable
    private static com.mojang.datafixers.util.Pair<BlockPos, net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> nearest(ServerLevel level, ServerPlayer player, List<ApexDesigns.Lair> lairs) {
        java.util.function.Predicate<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> ours = b -> {
            ApexDesigns.Lair land = ApexDesigns.Lair.of(b);
            return land != null && lairs.contains(land);
        };
        var biomes = level.getChunkSource().getGenerator().getBiomeSource();
        if (biomes.possibleBiomes().stream().noneMatch(ours)) return null;
        var climate = level.getChunkSource().randomState().sampler();
        BlockPos from = player.blockPosition();
        int[] heights = net.minecraft.util.Mth.outFromOrigin(from.getY(), level.getMinBuildHeight() + 1, level.getMaxBuildHeight(), MAP_UP).toArray();
        for (int ring = StageGoals.LAIR_MAP_LEAST; ring <= MAP_REACH; ring += MAP_STEP) {
            List<com.mojang.datafixers.util.Pair<BlockPos, net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>>> found = new ArrayList<>();
            for (int dx = -ring; dx <= ring; dx += MAP_STEP) for (int dz = -ring; dz <= ring; dz += Math.abs(dx) == ring ? MAP_STEP : 2 * ring) {
                int x = from.getX() + dx, z = from.getZ() + dz;
                for (int y : heights) {
                    var b = biomes.getNoiseBiome(net.minecraft.core.QuartPos.fromBlock(x), net.minecraft.core.QuartPos.fromBlock(y), net.minecraft.core.QuartPos.fromBlock(z), climate);
                    if (!ours.test(b)) continue;
                    found.add(com.mojang.datafixers.util.Pair.of(new BlockPos(x, y, z), b));
                    break;
                }
            }
            if (!found.isEmpty()) return found.get(player.getRandom().nextInt(found.size()));
        }
        return level.findClosestBiome3d(ours, from, StageGoals.LAIR_MAP_LEAST, MAP_STEP, MAP_UP);
    }

    /**
     * Near a lair of theirs: build it if needed and make sure its apex is there. Theirs are the one they were last sent to, until its
     * apex is dealt with, and that of every lair map they carry: a newer map doesn't put an older one out of use.
     */
    static void lairTick(ServerPlayer player) {
        dev.primordia.neoforge.nether.NetherApex.lairTick(player);
        ServerLevel level = player.serverLevel();
        if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
        java.util.Set<LairMaps.Mark> marks = new java.util.LinkedHashSet<>();
        var g = Evolution.get(player).goals();
        if (g.lairWaits()) marks.add(new LairMaps.Mark(g.lairX(), g.lairZ(), ApexDesigns.Lair.byName(g.hunts().land())));
        marks.addAll(LairMaps.carried(player));
        for (LairMaps.Mark m : marks) wake(player, level, m.x(), m.z(), m.land());
    }

    private static void wake(ServerPlayer player, ServerLevel level, int x, int z, @javax.annotation.Nullable ApexDesigns.Lair land) {
        double dx = x + 0.5 - player.getX(), dz = z + 0.5 - player.getZ();
        double far = dx * dx + dz * dz;
        if (far > StageGoals.LAIR_SEEN_RANGE * StageGoals.LAIR_SEEN_RANGE) return;
        // Far enough off to be seen from a way away, as long as the land about it, and who is on it, has been loaded.
        if (far > StageGoals.LAIR_WAKE_RANGE * StageGoals.LAIR_WAKE_RANGE && !awake(level, x, z)) return;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        var here = level.getEntitiesOfClass(CreatureEntity.class, new AABB(new BlockPos(x, y, z))
                .inflate(StageGoals.LAIR_WAKE_RANGE, level.getHeight(), StageGoals.LAIR_WAKE_RANGE),
                a -> a.isApex() && !a.isTame() && (land == null || a.genome().map(ApexDesigns.Lair::home).orElse(null) == land)); // not a calmed one that came along
        if (!here.isEmpty()) {
            for (CreatureEntity a : here) Dens.house(level, a); // one from an older save has no ring, or a small one
            return;
        }
        Lair lair = lair(level, x, z, land);
        BlockPos centre = lair.centre();
        CreatureEntity apex = Primordia.CREATURE.get().create(level);
        if (apex == null) return;
        apex.setGenome(land == null ? ApexDesigns.forLair(level, centre) : ApexDesigns.load(level, land.design));
        apex.moveTo(centre.getX() + 0.5, centre.getY(), centre.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        apex.setRank(StageGoals.Rank.APEX);
        BlockPos wakes = wakes(level, centre);
        LairSites.settle(level, apex, wakes, wakes, centre, lair.ring());
        level.addFreshEntity(apex);
        Notify.alert(player, "progress.goals.something_huge_stirs_in");
    }

    /** Where the apex of a lair lies: the one in the reef on its floor. */
    static BlockPos wakes(ServerLevel level, BlockPos centre) {
        return level.getFluidState(centre.below()).is(net.minecraft.tags.FluidTags.WATER) ? centre.below(ArenaRules.REEF_DEEP) : centre;
    }

    /** Whether all of the land a lair at this mark could be on, and what lives there, is loaded. */
    private static boolean awake(ServerLevel level, int x, int z) {
        for (int cx = x - StageGoals.LAIR_WAKE_RANGE >> 4; cx <= x + StageGoals.LAIR_WAKE_RANGE >> 4; cx++)
            for (int cz = z - StageGoals.LAIR_WAKE_RANGE >> 4; cz <= z + StageGoals.LAIR_WAKE_RANGE >> 4; cz++)
                if (!level.hasChunk(cx, cz) || !level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(cx, cz))) return false;
        return true;
    }

    /** How far from the map's mark the lair may lie, to find level ground away from ravines and clear of the start valley's great bones. */
    static final int LAIR_SEARCH = 40;

    /** A lair's middle, and how far out its ring stands. */
    public record Lair(BlockPos centre, int ring) {}

    /**
     * The lair at a map's mark: the one standing there (its gaps opened if it is an old ring that had none), or a new
     * arena on the best ground. A ring found before lairs were arenas stays as it is.
     */
    public static Lair lair(ServerLevel level, int x, int z) { return lair(level, x, z, null); }

    /** As above, for the lair of this land, whatever the biome is at the very spot; null to go by that. */
    static Lair lair(ServerLevel level, int x, int z, @javax.annotation.Nullable ApexDesigns.Lair land) {
        if (land == ApexDesigns.Lair.CAVES) {
            BlockPos hall = HallArena.near(level, x, z);
            return new Lair(hall != null ? hall : HallArena.build(level, new BlockPos(x, HallArena.floor(level, x, z), z)), ArenaRules.RADIUS);
        }
        BlockPos arena = LairSites.ringNear(level, x, z, LAIR_SEARCH, ArenaRules.RADIUS);
        if (arena != null && !others(level, arena, land)) return new Lair(arena, ArenaRules.RADIUS);
        BlockPos old = LairSites.ringNear(level, x, z, LAIR_SEARCH, StageGoals.OLD_LAIR_RADIUS);
        if (old != null) {
            LairSites.openRing(level, old, StageGoals.OLD_LAIR_RADIUS, Arenas.ringStone(level, old));
            return new Lair(old, StageGoals.OLD_LAIR_RADIUS);
        }
        if (land == ApexDesigns.Lair.REEF) return new Lair(ReefArena.build(level, ReefArena.near(level, x, z, LAIR_SEARCH)), ArenaRules.RADIUS);
        BlockPos site = LairSites.near(level, x, z, LAIR_SEARCH, ArenaRules.RADIUS, true);
        return new Lair(land == null ? Arenas.build(level, site) : Arenas.build(level, site, land), ArenaRules.RADIUS);
    }

    /** Whether the apex of another land than this lives in this ring. */
    private static boolean others(ServerLevel level, BlockPos ring, @javax.annotation.Nullable ApexDesigns.Lair land) {
        return land != null && !level.getEntitiesOfClass(CreatureEntity.class, new AABB(ring).inflate(ArenaRules.RADIUS, level.getHeight(), ArenaRules.RADIUS),
                a -> a.presence() && a.land() != land).isEmpty();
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

    /** What the play-style ability is called when its wait is told, as an ability's key is. */
    public static final int STYLE_SLOT = 10;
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
            dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.CombatFeedbackPayload(0, STYLE_SLOT, (int) left));
            return false;
        }
        dev.primordia.neoforge.clock.WorldClock.tryCooldown(p.server, STYLE_COOLDOWN, p.getUUID(), StageGoals.ABILITY_COOLDOWN_TICKS);
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.CombatFeedbackPayload(0, STYLE_SLOT, StageGoals.ABILITY_COOLDOWN_TICKS));
        Prompts.done(p, dev.primordia.core.journal.InstinctPrompts.Prompt.STYLE);
        ServerLevel level = p.serverLevel();
        AABB area = p.getBoundingBox().inflate(StageGoals.ABILITY_RADIUS);
        switch (s) {
            case KINDRED -> {
                for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, area, c -> !c.isTame())) c.calm(StageGoals.CALM_TICKS);
                level.playSound(null, p.blockPosition(), PrimordiaSounds.PATH_KINDRED.get(), SoundSource.PLAYERS, 1.0f, 0.8f);
                level.sendParticles(Motes.NOTE.type(), p.getX(), p.getY() + 1.5, p.getZ(), 12, 2, 0.5, 2, 1);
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
        Crowns.reset();
        dev.primordia.neoforge.clock.WorldClock.cooldowns().clearKind(STYLE_COOLDOWN);
        Giants.reset();
        HerdGrazing.reset();
    }

}
