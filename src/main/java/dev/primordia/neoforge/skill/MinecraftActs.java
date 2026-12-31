package dev.primordia.neoforge.skill;

import dev.primordia.core.claim.Relation;
import dev.primordia.core.skill.ScoutRules;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Minerals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.brewing.PlayerBrewedPotionEvent;
import net.neoforged.neoforge.event.entity.living.AnimalTameEvent;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.StreamSupport;

/**
 * What anybody can do in Minecraft that teaches a skill (docs/skills.md). Only a player's own hands count: each of these is an event that names
 * the player, which no hopper, dispenser or piston has.
 */
public final class MinecraftActs {
    private MinecraftActs() {}

    static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, MinecraftActs::broke);
        bus.addListener(EventPriority.LOWEST, MinecraftActs::placed);
        bus.addListener(EventPriority.LOWEST, MinecraftActs::opened);
        bus.addListener(EventPriority.LOWEST, MinecraftActs::cared);
        bus.addListener(MinecraftActs::smelted);
        bus.addListener(MinecraftActs::brewed);
        bus.addListener((PlayerEvent.BreakSpeed e) -> {
            if (e.getEntity() instanceof ServerPlayer p) e.setNewSpeed((float) (e.getNewSpeed() * (1 + SkillRules.mining(PartySkills.best(p, Skill.BUILDING)) + PartySkills.gift(p, Boon.DIG))));
            else if (e.getEntity().level().isClientSide) e.setNewSpeed((float) (e.getNewSpeed() * (1 + clientDigs)));
        });
        bus.addListener(EventPriority.LOWEST, (PlayerInteractEvent.RightClickItem e) -> {
            if (e.getEntity() instanceof ServerPlayer p && !e.isCanceled() && e.getItemStack().is(Items.MAP)) teach(p, Skill.SCOUTING, ScoutRules.MAP);
        });
        WorldClock.everyPlayer(20, MinecraftActs::walked);
        bus.addListener(EventPriority.LOWEST, (BabyEntitySpawnEvent e) -> {
            if (!(e.getCausedByPlayer() instanceof ServerPlayer p)) return;
            teach(p, Skill.PROVIDING, SkillRules.BRED);
            dev.primordia.neoforge.progress.Progression.bred(p, net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getParentA().getType()).toString());
        });
        bus.addListener(EventPriority.LOWEST, (AnimalTameEvent e) -> { if (e.getTamer() instanceof ServerPlayer p) teach(p, Skill.BEFRIENDING, SkillRules.TAMED); });
        bus.addListener((TradeWithVillagerEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) teach(p, Skill.TRADING, SkillRules.VILLAGER); });
        // Minecraft thanks everybody who helped to beat a raid with this.
        bus.addListener((MobEffectEvent.Added e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getOldEffectInstance() == null && e.getEffectInstance().is(MobEffects.HERO_OF_THE_VILLAGE)) teach(p, Skill.TACTICS, SkillRules.WON);
        });
    }

    /** What the server said of this player's Building: a client works out for itself how fast it digs. */
    private static volatile double clientDigs;

    /** How much faster the player of this client digs, by their own sheet. */
    public static void onClient(double faster) { clientDigs = faster; }

    private static void teach(ServerPlayer p, Skill s, double experience) {
        Learning.teach(p, s, experience, true);
    }

    // ---- blocks -----------------------------------------------------------------------------------------------------

    static boolean ripe(BlockState s) {
        return s.getBlock() instanceof CropBlock c ? c.isMaxAge(s) : s.getBlock() instanceof NetherWartBlock && s.getValue(NetherWartBlock.AGE) == NetherWartBlock.MAX_AGE;
    }

    private static void broke(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || p.isCreative() || !(e.getLevel() instanceof ServerLevel level)) return;
        BlockState s = e.getState();
        if (ripe(s)) {
            teach(p, Skill.PROVIDING, SkillRules.HARVESTED);
            return;
        }
        if (!p.hasCorrectToolForDrops(s, level, e.getPos())) return;
        if (s.is(Tags.Blocks.ORES)) { // silk touch takes it home as it was, to be broken again
            if (s.getExpDrop(level, e.getPos(), level.getBlockEntity(e.getPos()), p, p.getMainHandItem()) > 0) teach(p, Skill.BUILDING, SkillRules.ORE);
        } else if (s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER)) teach(p, Skill.BUILDING, SkillRules.STONE);
    }

    private record Laid(long day, Set<Long> at) {}

    private static final ServerScoped<Map<UUID, Laid>> LAID = ServerScoped.perPlayer(HashMap::new); // memory-only: a place that was built on today teaches no more

    /** A block on land that the player may command teaches once a day in each place. */
    private static void placed(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.isCreative() || !(e.getLevel() instanceof ServerLevel level) || !Learning.open(p, Skill.BUILDING)) return;
        if (!own(p, level, e.getPos())) return;
        long day = WorldClock.playedDay(p.server);
        Laid laid = LAID.get().compute(p.getUUID(), (k, was) -> was == null || was.day != day ? new Laid(day, new HashSet<>()) : was);
        if (laid.at.size() < SkillRules.DAY && laid.at.add(e.getPos().asLong())) teach(p, Skill.BUILDING, SkillRules.PLACED);
    }

    private static boolean own(ServerPlayer p, ServerLevel level, BlockPos at) {
        return Claims.ownerAt(p.server, level.dimension(), at).filter(c -> Claims.relation(p.server, p.getUUID(), c) == Relation.MEMBER).isPresent();
    }

    /** A structure's chest is full of what nobody has looked at yet until the first hand opens it. */
    private static void opened(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.isCanceled() || p.isSpectator() || p.isSecondaryUseActive() || !(e.getLevel() instanceof ServerLevel level)
                || !(level.getBlockEntity(e.getPos()) instanceof RandomizableContainerBlockEntity c) || c.getLootTable() == null || !c.canOpen(p)
                || ChestBlock.isChestBlockedAt(level, e.getPos())) return;
        teach(p, Skill.LOOTING, SkillRules.CHEST);
    }

    // ---- new land ----------------------------------------------------------------------------------------------------

    /** Where a player has been: the chunk they are in, and the structures they came upon. */
    private static final class Way {
        long chunk = Long.MIN_VALUE;
        final Set<Long> structures = new HashSet<>();
    }

    private static final ServerScoped<Map<UUID, Way>> WAYS = ServerScoped.perPlayer(HashMap::new); // memory-only: the land itself remembers who lived near it

    private static void walked(ServerPlayer p) {
        if (p.getAbilities().flying || p.isSpectator() || !Learning.open(p, Skill.SCOUTING)) return;
        ChunkPos at = p.chunkPosition();
        Way way = WAYS.get().computeIfAbsent(p.getUUID(), k -> new Way());
        if (way.chunk == at.toLong()) return;
        boolean first = way.chunk == Long.MIN_VALUE;
        way.chunk = at.toLong();
        LevelChunk chunk = p.serverLevel().getChunkSource().getChunkNow(at.x, at.z);
        if (first || chunk == null || chunk.getInhabitedTime() > ScoutRules.NEW) return;
        teach(p, Skill.SCOUTING, ScoutRules.LAND);
        chunk.getAllReferences().forEach((s, starts) -> {
            if (s.step() == GenerationStep.Decoration.SURFACE_STRUCTURES) for (long start : starts) if (way.structures.add(start)) teach(p, Skill.SCOUTING, ScoutRules.STRUCTURE);
        });
    }

    // ---- creatures and people ---------------------------------------------------------------------------------------

    private static void cared(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.isCanceled()) return;
        ItemStack held = e.getItemStack();
        if (e.getTarget() instanceof ZombieVillager z) {
            if (held.is(Items.GOLDEN_APPLE) && z.hasEffect(MobEffects.WEAKNESS) && !z.isConverting()) teach(p, Skill.BEFRIENDING, SkillRules.CURED);
        } else if (e.getTarget() instanceof TamableAnimal a && a.isTame() && a.isOwnedBy(p) && a.getHealth() < a.getMaxHealth() && a.isFood(held)) teach(p, Skill.HEALING, SkillRules.PET);
    }

    // ---- what comes out of a furnace or a stand ---------------------------------------------------------------------

    private static void smelted(PlayerEvent.ItemSmeltedEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        int n = Math.max(1, e.getSmelting().getCount());
        if (e.getSmelting().getItem() instanceof Minerals.PieceItem) teach(p, Skill.CARVING, n * (double) SkillRules.SMELTED);
        else if (e.getSmelting().get(DataComponents.FOOD) != null) teach(p, Skill.PROVIDING, n * (double) SkillRules.COOKED);
    }

    private static final ServerScoped<Map<UUID, Long>> BREWED = ServerScoped.perPlayer(HashMap::new); // memory-only: seconds

    /** A potion taken from a stand can be put back and taken again, so no more is learnt than one stand could have brewed since. */
    private static void brewed(PlayerBrewedPotionEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        PotionContents c = e.getStack().getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (StreamSupport.stream(c.getAllEffects().spliterator(), false).noneMatch(x -> x.is(MobEffects.HEAL) || x.is(MobEffects.REGENERATION))) return;
        long now = p.level().getGameTime();
        Long was = BREWED.get().get(p.getUUID());
        if (was != null && now - was < SkillRules.BREWING) return;
        BREWED.get().put(p.getUUID(), now);
        teach(p, Skill.HEALING, SkillRules.POTIONS);
    }
}
