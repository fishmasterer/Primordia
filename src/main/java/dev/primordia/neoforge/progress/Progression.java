package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * M3 survival progression: DNA from kills, feeding and new biomes, and part unlocks from fossils and samples.
 * The amounts live in {@link DnaRewards}; this class only connects them to game events.
 */
public final class Progression {
    private Progression() {}

    /** How close (blocks) your creature must be for your own kills to count. */
    public static final double COMPANION_RANGE = 16;
    /** Chance that a take from a wild creature's Remains gives a Genetic Sample of the part taken. */
    public static final double WILD_SAMPLE_CHANCE = 0.3;

    /** Recent kills per player and mob type, for {@link DnaRewards#kill(double, boolean, boolean, int)}. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, java.util.Map<String, Integer>>> recentKills = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new java.util.HashMap<>()); // memory-only: recent kills for diminishing DNA

    /** Counts this kill and returns how many of the same kind came before it. */
    private static int recordKill(ServerPlayer player, LivingEntity victim) {
        // Wild creatures are counted per species (they all share one entity type), everything else per mob type.
        String kind = victim instanceof CreatureEntity c && c.genome().isPresent() ? "species:" + c.genome().get().id()
                : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()).toString();
        var mine = recentKills.get().computeIfAbsent(player.getUUID(), k -> new java.util.HashMap<>());
        int before = mine.getOrDefault(kind, 0);
        mine.put(kind, before + 1);
        return before;
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) ->
                recentKills.get().remove(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(Progression::onDeath);
        NeoForge.EVENT_BUS.addListener(Progression::onFished);
        NeoForge.EVENT_BUS.addListener(Progression::onMended);
        dev.primordia.neoforge.vanilla.VanillaGameplay.register();
        dev.primordia.neoforge.vanilla.MonsterReads.register();
        dev.primordia.neoforge.vanilla.VillagerPeople.register();
        dev.primordia.neoforge.vanilla.PillagerPeople.register();
        dev.primordia.neoforge.wild.VanillaHunters.register();
        dev.primordia.neoforge.vanilla.CardDisplays.register();
        dev.primordia.neoforge.vanilla.WaySigns.register();
        dev.primordia.neoforge.vanilla.Paleontology.register();
        dev.primordia.neoforge.vanilla.GuardGearing.register();
        dev.primordia.neoforge.vanilla.CallsTies.register();
        NeoForge.EVENT_BUS.addListener(Progression::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(GeneticSampleItem::pickup);
        Samples.register();
        Giants.register();
        dev.primordia.neoforge.entity.BossRecovery.register();
        dev.primordia.neoforge.entity.ApexKit.register();
        Onboarding.register();
    }

    // ---- DNA ---------------------------------------------------------------------------------------------

    /** Adds DNA, syncs it and shows "+N DNA (reason)" above the hotbar. */
    public static void giveDna(ServerPlayer player, int amount, String reason) {
        // DNA is a creature's currency: a player who hasn't hatched yet earns none (every stage rule is off for
        // them), so nothing they do as a human banks DNA for later (0.15.2).
        if (!dev.primordia.neoforge.form.Forms.isEvolved(player)) return;
        if (amount <= 0 || !dev.primordia.neoforge.tidepool.TidePool.earns(player, reason)) return;
        var gain = NeoForge.EVENT_BUS.post(new dev.primordia.api.event.PlayerProgressEvent.DnaGain(player, amount, reason));
        if (gain.isCanceled() || gain.getAmount() <= 0) return;
        amount = gain.getAmount();
        if (dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.TEAM_SHARED_DNA)) {
            // Shares stay within a size class: a chief's income doesn't feed a Spawnling, nor the other way round.
            boolean small = dev.primordia.neoforge.stage.Stages.isSpawnling(player);
            List<ServerPlayer> team = dev.primordia.neoforge.team.Teams.onlineTeammates(player).stream()
                    // ...and a teammate who hasn't hatched gets no share, by the same rule as above.
                    .filter(o -> dev.primordia.neoforge.form.Forms.isEvolved(o) && dev.primordia.neoforge.stage.Stages.isSpawnling(o) == small).toList();
            if (!team.isEmpty()) {
                int share = amount / (team.size() + 1);
                int mine = amount - share * team.size(); // the earner keeps the remainder
                for (ServerPlayer o : team) addDna(o, share, player.getName().getString() + ": " + reason);
                addDna(player, mine, reason);
                return;
            }
        }
        addDna(player, amount, reason);
    }

    private static void addDna(ServerPlayer player, int amount, String reason) {
        if (amount <= 0) return;
        int before = Evolution.get(player).level();
        int stepsBefore = dev.primordia.core.progress.DnaRewards.growthSteps(Evolution.get(player).lifetimeDna());
        Evolution.set(player, Evolution.get(player).addDna(amount));
        dev.primordia.neoforge.data.Journals.earned(player, reason, amount);
        int after = Evolution.get(player).level();
        int stepsAfter = dev.primordia.core.progress.DnaRewards.growthSteps(Evolution.get(player).lifetimeDna());
        for (int step = stepsBefore + 1; step <= stepsAfter && after < dev.primordia.core.progress.DnaRewards.MAX_LEVEL; step++) {
            List<String> perks = dev.primordia.core.progress.CreatureGoals.stepPerks(step);
            Notify.Toast.of("growth").title("progress.progression.growth_step", step, dev.primordia.core.progress.DnaRewards.GROWTH_STEPS)
                    .detail(perks.isEmpty() ? Component.empty() : Notify.text("progress.progression.new", String.join(", ", perks)))
                    .send(player);
            player.serverLevel().playSound(null, player.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.8f, 1.3f);
            Goals.onGrowthStep(player, step);
        }
        if (after > before) {
            List<String> perks = dev.primordia.core.progress.CreatureGoals.perks(after);
            Notify.Toast.of("evolution_level").title("progress.progression.evolution_level", after)
                    .detail(perks.isEmpty() ? Component.empty() : Notify.text("progress.progression.new", String.join(", ", perks)))
                    .send(player);
            player.serverLevel().playSound(null, player.blockPosition(), PrimordiaSounds.MILESTONE.get(), SoundSource.PLAYERS, 1.0f, 1.0f);
            Goals.onLevelUp(player, after);
            for (int i = 0; i < 28; i++) {
                double a = i * Math.PI / 14;
                player.serverLevel().sendParticles(dev.primordia.neoforge.Motes.LEVEL.type(), player.getX(), player.getY() + 0.15, player.getZ(), 0, Math.cos(a), 0, Math.sin(a), 0.22);
            }
            for (int l = before + 1; l <= after; l++)
                dev.primordia.neoforge.data.Journals.note(player, dev.primordia.core.journal.Chronicle.Kind.LEVEL, String.valueOf(l), "");
        }
        player.displayClientMessage(Notify.text("progress.progression.dna", amount).withStyle(ChatFormatting.AQUA)
                .append(Notify.text("progress.progression.msg", reason).withStyle(ChatFormatting.GRAY)), true);
    }

    /**
     * Whether a creature that wears a part can teach it, by joining, hatching, falling or losing. Not a planet family's, which is its apex's
     * reward, and not a Minecraft mob's own, which each player earns from the mob and never from another's species.
     */
    public static boolean bodiesTeach(String partId) {
        return !PartDataLoader.INSTANCE.get(partId).map(dev.primordia.core.voyage.SurveyRules::apexOnly).orElse(false)
                && !dev.primordia.core.progress.MobParts.isMobs(partId, PartDataLoader.INSTANCE);
    }

    /** Unlocks a part with a chat message and sound. Returns false if the player already had it. */
    public static boolean unlockPart(ServerPlayer player, String partId) {
        return unlockPart(player, partId, dev.primordia.core.journal.PartFind.OTHER);
    }

    /** {@link #unlockPart(ServerPlayer, String)}, noting in the journal how the part was found. */
    public static boolean unlockPart(ServerPlayer player, String partId, dev.primordia.core.journal.PartFind how) {
        if (!dev.primordia.neoforge.form.Forms.isEvolved(player)) return false; // parts are a creature's, not a human's
        if (dev.primordia.core.look.ApexLook.is(partId)) return false; // an apex's sculpture is no part
        EvolutionData d = Evolution.get(player);
        // Finding a part you own refines it to its next tier (PartTiers), so repeat finds still pay.
        String found = dev.primordia.core.part.PartTiers.onFind(partId, d.unlockedParts(), PartDataLoader.INSTANCE).orElse(null);
        if (found == null) return false;
        boolean refined = !found.equals(partId);
        Evolution.set(player, d.unlock(found));
        dev.primordia.neoforge.data.Journals.foundPart(player, found, refined ? dev.primordia.core.journal.PartFind.REFINED : how);
        // One toast group for every part found, so an egg that unlocks six parts shows one toast counting them.
        Notify.Toast.of("parts_found").title("progress.toast.parts_found")
                .detail(Component.translatable(refined ? "primordia.part.refined" : "primordia.part.unlocked", prettyPart(found))
                        .append(Component.translatable("primordia.part.unlocked.where")))
                .icon(dev.primordia.neoforge.Primordia.GENETIC_SAMPLE.get()).part(found)
                .send(player);
        player.serverLevel().playSound(null, player.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.6f, 1.4f);
        return true;
    }

    /**
     * What a player learns from a creature that is now their friend, or whose species they have bonded with: its coat pattern, if it isn't
     * one anybody may wear. False if there was nothing new to learn.
     */
    public static boolean learnPattern(ServerPlayer player, java.util.Optional<dev.primordia.core.genome.Genome> worn) {
        if (worn.isEmpty() || worn.get().paint() == null || !dev.primordia.neoforge.form.Forms.isEvolved(player)) return false;
        String pattern = worn.get().paint().pattern();
        EvolutionData d = Evolution.get(player);
        if (dev.primordia.core.genome.CoatPatterns.known(pattern, d.unlockedParts())) return false;
        Evolution.set(player, d.unlock(dev.primordia.core.genome.CoatPatterns.unlockId(pattern)));
        Notify.Toast.of("pattern_found").title("progress.toast.pattern_found")
                .detail(Component.translatable("primordia.pattern.unlocked",
                        Component.translatable("primordia.ui.editor.pattern." + dev.primordia.core.genome.CoatPatterns.kind(pattern)),
                        Component.translatable("primordia.ui.journal.species.rarity." + dev.primordia.core.genome.CoatPatterns.tier(pattern).id())))
                .icon(net.minecraft.world.item.Items.BRUSH)
                .send(player);
        player.serverLevel().playSound(null, player.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.6f, 1.2f);
        return true;
    }

    /** A part's name as the editor has it, such as "Grasping arms", with its tier from the second on. One without a name goes by its id: "primordia:mouth_crusher" is "Mouth crusher". */
    public static String prettyPart(String id) {
        String base = dev.primordia.core.part.PartTiers.baseOf(id);
        String s = base.contains(":") ? base.substring(base.indexOf(':') + 1) : base;
        s = net.minecraft.locale.Language.getInstance().getOrDefault("part." + base.replace(':', '.'), s.replace('_', ' '));
        if (s.isEmpty()) return id;
        int tier = dev.primordia.core.part.PartTiers.tierOf(id);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1) + (tier > 1 ? " " + dev.primordia.core.part.PartTiers.numeral(tier) : "");
    }

    /** A catch on a fishing line may bring up a sea part's sample (second vanilla audit, finding 6). */
    private static void onFished(net.neoforged.neoforge.event.entity.player.ItemFishedEvent e) {
        if (e.isCanceled() || !(e.getEntity() instanceof ServerPlayer player) || !dev.primordia.neoforge.form.Forms.isEvolved(player)) return;
        List<String> missing = findable(player, dev.primordia.core.progress.FishingParts.PARTS);
        String part = dev.primordia.core.progress.FishingParts.pick(missing, player.getRandom().nextDouble(), player.getRandom().nextInt(Math.max(1, missing.size())));
        if (part != null) Samples.give(player, part, null);
    }

    /** Of {@code ids}, the parts this player could find next: known, not secret or apex-only, and not yet theirs. */
    static List<String> findable(ServerPlayer player, List<String> ids) {
        var have = Evolution.get(player).unlockedParts();
        List<String> missing = new ArrayList<>();
        for (String id : ids) {
            var def = PartDataLoader.INSTANCE.get(id);
            if (def.isEmpty() || dev.primordia.core.voyage.SurveyRules.apexOnly(def.get())) continue;
            if (def.get().unlock().type() == UnlockRule.Type.STARTER || def.get().unlock().secret() || !Goals.nextFind(id, have)) continue;
            missing.add(id);
        }
        return missing;
    }

    /** Two animals had young by this player's hand: some kinds teach a part for that, for sure, until it is known ({@link dev.primordia.core.progress.MobParts#bred}). */
    public static void bred(ServerPlayer player, String mob) {
        teach(player, dev.primordia.core.progress.MobParts.bred(mob));
    }

    /** An iron ingot given to a hurt iron golem mends it, and the first time it teaches its part ({@link dev.primordia.core.progress.MobParts#mended}). */
    private static void onMended(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) {
        if (e.isCanceled() || !(e.getEntity() instanceof ServerPlayer player) || !(e.getTarget() instanceof net.minecraft.world.entity.animal.IronGolem golem)
                || !e.getItemStack().is(net.minecraft.world.item.Items.IRON_INGOT) || golem.getHealth() >= golem.getMaxHealth()) return;
        teach(player, dev.primordia.core.progress.MobParts.mended("minecraft:iron_golem"));
    }

    /** Those of a kind who are Allied with a player show them a part ({@link dev.primordia.core.progress.MobParts#allied}), while they lack it. */
    public static void allied(ServerPlayer player, String mob) { teach(player, dev.primordia.core.progress.MobParts.allied(mob)); }

    private static void teach(ServerPlayer player, String part) {
        if (part == null || !dev.primordia.neoforge.form.Forms.isEvolved(player) || Evolution.get(player).unlockedParts().contains(part)) return;
        Samples.give(player, part, null);
    }

    /** Ordinary animals and monsters teach parts too (0.25.6): now and then one leaves a sample of a part it's known for. */
    static void mobSample(ServerPlayer player, LivingEntity victim) {
        String mob = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()).toString();
        List<String> known = dev.primordia.core.progress.MobParts.of(mob);
        if (known.isEmpty()) return;
        List<String> missing = dev.primordia.core.progress.MobParts.ownFirst(findable(player, known), id -> dev.primordia.core.part.PartTiers.tierOf(id) == 1
                && !Evolution.get(player).unlockedParts().contains(id)
                && PartDataLoader.INSTANCE.get(id).filter(d -> d.unlock().type() == UnlockRule.Type.MOB).isPresent());
        String tally = dev.primordia.core.progress.MobParts.bossTally(mob);
        boolean boss = dev.primordia.core.progress.MobParts.BOSSES.contains(mob);
        double chance = dev.primordia.core.progress.MobParts.chance(mob, boss && dev.primordia.neoforge.data.Journals.get(player).extras().tally(tally) > 0);
        boolean sure = chance >= 1; // what a boss is known for first
        String part = dev.primordia.core.progress.MobParts.pick(missing, victim.getRandom().nextDouble(), sure ? 0 : victim.getRandom().nextInt(Math.max(1, missing.size())), chance);
        if (part == null) return;
        Samples.give(player, part, victim);
        if (boss) dev.primordia.neoforge.data.Journals.tally(player, tally);
    }

    private static void onDeath(LivingDeathEvent e) {
        LivingEntity victim = e.getEntity();
        if (victim.level().isClientSide || victim instanceof Player) return;
        if (dev.primordia.neoforge.arena.TestFights.in(victim)) return; // a test counts for nothing
        if (victim instanceof CreatureEntity troop && troop.madeForBattle()) return; // a battle pays by its own rules, never as a hunt
        if (victim instanceof dev.primordia.neoforge.tidepool.MicroSwimmer) return; // Tide Pool life pays only Spawnlings (DriftFood)
        if (dev.primordia.neoforge.voyage.Sicknesses.isSick(victim)) return; // a sick creature pays nothing: more come out while the sickness lasts
        Entity killer = e.getSource().getEntity();
        boolean hostile = victim instanceof Enemy;
        // A wild creature that falls to you or your creature lies as Remains: you take the part you look at, and
        // an ordinary one's 30% sample chance goes with that take (RemainsRules). Alphas and apexes still always
        // leave parts (see Goals).
        ServerPlayer credited = killer instanceof ServerPlayer sp ? sp
                : killer instanceof CreatureEntity ce && ce.getOwner() instanceof ServerPlayer o ? o : null;
        // A human (unhatched) earns no creature-stage credit: no alpha or apex goals and no Genetic Samples (0.15.7).
        if (credited != null && !dev.primordia.neoforge.form.Forms.isEvolved(credited)) credited = null;
        boolean snared = dev.primordia.neoforge.tribe.ChiefPowers.tookGiant(victim);
        List<ServerPlayer> hunters = victim instanceof CreatureEntity g && g.isGiant() && !g.isTame() ? Giants.hunters(g) : List.of();
        // One of the kin struck last: the hunt is still its hunters'.
        if (credited == null && !hunters.isEmpty() && killer instanceof CreatureEntity kin && dev.primordia.neoforge.tribe.TribeRoles.tribeOf(kin).isPresent()) credited = hunters.getFirst();
        if (victim instanceof CreatureEntity ranked && !ranked.isTame() && (ranked.isAlpha() || ranked.isApex() || ranked.isGiant()) && credited != null) {
            if (ranked.isApex()) { // one in its arena counts for its whole group (Challenges)
                if (ranked.arena() == null) Goals.apexDealt(credited, ranked, "defeated");
            }
            else if (ranked.isGiant()) {
                Giants.felled(credited, ranked, !snared && dev.primordia.neoforge.home.HomeFindWork.giantPays(credited, ranked));
                for (ServerPlayer p : hunters) if (p != credited) Giants.reward(p, ranked, !snared && dev.primordia.neoforge.home.HomeFindWork.giantPays(p, ranked));
            }
            else Goals.alphaDealt(credited, ranked);
        }
        if (victim instanceof CreatureEntity wild && !wild.isTame() && wild.genome().isPresent() && credited != null) {
            var rank = wild.isApex() ? dev.primordia.core.remains.RemainsRules.Rank.APEX
                    : wild.isGiant() ? dev.primordia.core.remains.RemainsRules.Rank.GIANT
                    : wild.isAlpha() ? dev.primordia.core.remains.RemainsRules.Rank.ALPHA
                    : dev.primordia.core.remains.RemainsRules.Rank.ORDINARY;
            boolean burned = wild.isOnFire() || e.getSource().is(net.minecraft.tags.DamageTypeTags.IS_FIRE);
            wild.leaveRemains(new dev.primordia.neoforge.remains.RemainsEntity.Pending(credited.getUUID(), rank, wild.lastHitClean(), burned));
            // Your pack feeds first: the creature that made the kill heals a little.
            if (killer instanceof CreatureEntity hunter && hunter.isAlive())
                hunter.heal((float) (hunter.getMaxHealth() * dev.primordia.core.remains.RemainsRules.PACK_FEED_HEAL));
        }
        if (snared) return; // one blow of a Pit Snare: its remains and drops, no DNA
        if (!(victim instanceof CreatureEntity) && credited != null) mobSample(credited, victim);
        // A free tribe's chief pays what its wild body would, not for the health its rank adds.
        double maxHealth = dev.primordia.neoforge.tribe.RivalCamps.isFree(victim) ? victim.getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH) : victim.getMaxHealth();

        if (killer instanceof CreatureEntity creature && creature.getOwner() instanceof ServerPlayer owner) {
            // Your creature killing another of your own creatures pays nothing.
            if (victim instanceof CreatureEntity other && other.isOwnedBy(owner)) return;
            dev.primordia.neoforge.social.Social.defended(owner, victim); // your pack's deeds are yours, good ones too
            int dna = DnaRewards.kill(maxHealth, hostile, true, recordKill(owner, victim));
            if (victim instanceof CreatureEntity wild && !wild.isTame()) dna = dev.primordia.neoforge.social.Social.killed(owner, wild, dna);
            giveDna(owner, dev.primordia.core.progress.Instincts.atNight(dna, DailyInstincts.night(owner)), creature.getName().getString() + " hunted");
            hunted(owner);
        } else if (killer instanceof ServerPlayer player) {
            if (victim instanceof CreatureEntity other && other.isOwnedBy(player)) return;
            dev.primordia.neoforge.social.Social.defended(player, victim);
            if (!dev.primordia.neoforge.stage.Stages.allows(player, dev.primordia.core.stage.StageRules.Feature.WILD_DNA) && dev.primordia.neoforge.stage.Stages.isSpawnling(player)) return; // the Tide Pool pays its own way
            boolean counts = dev.primordia.neoforge.form.Forms.isEvolved(player) || hasCreatureNearby(player);
            if (victim instanceof CreatureEntity wild && !wild.isTame()) {
                // Wild creatures always count (they also change your standing with their species).
                int recent = recordKill(player, victim);
                int dna = DnaRewards.kill(maxHealth, hostile, counts, recent);
                giveDna(player, dev.primordia.core.progress.Instincts.atNight(dev.primordia.neoforge.social.Social.killed(player, wild, dna), DailyInstincts.night(player)), "hunt");
                if (recent >= DnaRewards.KILL_FREE_REPEATS) Prompts.show(player, dev.primordia.core.journal.InstinctPrompts.Prompt.FRESH_SPECIES);
                hunted(player);
            } else if (counts) {
                giveDna(player, dev.primordia.core.progress.Instincts.atNight(DnaRewards.kill(maxHealth, hostile, dev.primordia.neoforge.form.Forms.isEvolved(player), recordKill(player, victim)),
                        DailyInstincts.night(player)), "hunt");
                hunted(player);
            }
        }
    }

    /** A hunt counts toward today's instincts (and the night one after dark). */
    private static void hunted(ServerPlayer p) {
        DailyInstincts.record(p, dev.primordia.core.progress.Instincts.Kind.HUNT);
        if (DailyInstincts.night(p)) DailyInstincts.record(p, dev.primordia.core.progress.Instincts.Kind.NIGHT_HUNT);
    }

    static boolean hasCreatureNearby(ServerPlayer player) {
        return !player.serverLevel().getEntitiesOfClass(CreatureEntity.class,
                new AABB(player.blockPosition()).inflate(COMPANION_RANGE), c -> c.isOwnedBy(player) && c.isAlive()).isEmpty();
    }

    private static void onPlayerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer player) || player.tickCount % 40 != 0 || player.isSpectator()) return;
        if (dev.primordia.neoforge.arena.TestFights.in(player)) return; // nor is its land a discovery
        Goals.tick(player);
        if (player.tickCount % DnaRewards.KILL_MEMORY_TICKS == 0) {
            var mine = recentKills.get().get(player.getUUID());
            if (mine != null) {
                mine.replaceAll((k, v) -> v - 1);
                mine.values().removeIf(v -> v <= 0);
            }
        }
        DailyInstincts.roam(player);
        // New biomes count once you can walk to them as a land creature; a human's travels don't use them up.
        if (!dev.primordia.neoforge.form.Forms.isEvolved(player) || dev.primordia.neoforge.stage.Stages.isSpawnling(player)) return;
        player.serverLevel().getBiome(player.blockPosition()).unwrapKey().ifPresent(key -> {
            // A generated planet is one place to discover, whichever of its regions you walk in.
            ResourceLocation at = player.serverLevel() instanceof dev.primordia.neoforge.worldgen.PlanetLevel planet
                    ? ResourceLocation.fromNamespaceAndPath(dev.primordia.neoforge.Primordia.MODID, planet.recipe().archetype()) : key.location();
            String id = at.toString();
            EvolutionData d = Evolution.get(player);
            if (d.visitedBiomes().contains(id)) return;
            Evolution.set(player, d.visit(id));
            giveDna(player, dev.primordia.neoforge.stage.Lineage.biomeDna(player), "discovered " + prettyBiome(at));
            DailyInstincts.record(player, dev.primordia.core.progress.Instincts.Kind.BIOME);
        });
    }

    static String prettyBiome(ResourceLocation id) {
        return id.getPath().replace('_', ' ');
    }

    // ---- fossils ----------------------------------------------------------------------------------------

    /** Parts this player hasn't unlocked (or can still refine to a higher tier) whose fossil biome tag contains the biome at {@code pos}. */
    public static List<String> fossilCandidates(ServerPlayer player, ServerLevel level, BlockPos pos) {
        var biome = level.getBiome(pos);
        var unlocked = Evolution.get(player).unlockedParts();
        List<String> out = new ArrayList<>();
        for (PartDefinition def : PartDataLoader.INSTANCE.all().values()) {
            UnlockRule r = def.unlock();
            if (r.type() != UnlockRule.Type.FOSSIL || !dev.primordia.core.part.PartTiers.worthFinding(def.id(), unlocked, PartDataLoader.INSTANCE)) continue;
            if (r.where().equals(UnlockRule.AT_DAWN) ? atDawn(level, pos) : r.where().equals(UnlockRule.DEEP_DOWN) && deepDown(level, pos)) {
                out.add(def.id());
                continue;
            }
            ResourceLocation tag = ResourceLocation.tryParse(r.where());
            if (tag != null && biome.is(TagKey.<Biome>create(Registries.BIOME, tag))) out.add(def.id());
        }
        out.sort(null); // stable order, so the same seed gives the same result
        return out;
    }

    /** About sunrise, a minute and a half to either side of it, with nothing over the ground there. */
    private static boolean atDawn(ServerLevel level, BlockPos pos) {
        long day = level.getDayTime() % 24000;
        return (day >= 22200 || day < 1800) && level.dimensionType().hasSkyLight() && level.canSeeSky(pos.above());
    }

    /** In the Overworld's deeper caves, where the stone turns to deepslate. */
    private static boolean deepDown(ServerLevel level, BlockPos pos) {
        return level.dimension() == net.minecraft.world.level.Level.OVERWORLD && pos.getY() < 0 && !level.canSeeSky(pos.above());
    }

    /** Called when a player breaks a Fossil block. */
    public static void openFossil(ServerPlayer player, ServerLevel level, BlockPos pos) {
        openFossil(player, level, pos, DnaRewards.FOSSIL_PART_CHANCE);
    }

    /** As {@link #openFossil(ServerPlayer, ServerLevel, BlockPos)} with its own chance of a part (a brushed Fossil's is higher). */
    public static void openFossil(ServerPlayer player, ServerLevel level, BlockPos pos, double partChance) {
        if (!dev.primordia.neoforge.form.Forms.isEvolved(player)) return; // only a creature can read a fossil's parts
        List<String> candidates = fossilCandidates(player, level, pos);
        DnaRewards.FossilFind find = DnaRewards.fossil(candidates, new java.util.Random(level.getRandom().nextLong()), partChance);
        if (find.part().isPresent()) {
            unlockPart(player, find.part().get(), dev.primordia.core.journal.PartFind.FOSSIL);
        } else {
            giveDna(player, dev.primordia.neoforge.stage.Lineage.fossilDna(player, find.dna()), candidates.isEmpty() ? "fossil" : "fossil, no part this time");
        }
        Goals.maybeLairMap(player, level, pos);
        DailyInstincts.record(player, dev.primordia.core.progress.Instincts.Kind.FOSSIL);
        dev.primordia.neoforge.data.Journals.tally(player, dev.primordia.core.journal.JournalExtras.FOSSILS);
    }
}
