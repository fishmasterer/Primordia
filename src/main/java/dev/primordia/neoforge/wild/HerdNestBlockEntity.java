package dev.primordia.neoforge.wild;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.wild.HerdNestRules;
import dev.primordia.core.wild.HerdNestRules.Welcome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.LoopGoals;
import dev.primordia.neoforge.progress.WildSpawns;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A wild herd's nest. Its species is fixed by the biome and the spot (one of the biome's few species, the same
 * design every wild member of that species has), worked out the first time the nest ticks. While a player is
 * near it lays eggs that hatch into members, up to the herd size, heals players its species welcomes, marks itself on the maps of
 * players who find it, and sets its herd on intruders the species distrusts.
 */
public class HerdNestBlockEntity extends BlockEntity {
    private String species = "", speciesName = "", biome = "";
    private int index = -1;
    private long lastLaid = Long.MIN_VALUE / 2;
    /** Whether the nest's first herd has been raised. Until then it was an empty nest (0.16.0 playtest). */
    private boolean settled;
    /** When each egg in the nest was laid, oldest first. */
    private final List<Long> eggs = new java.util.ArrayList<>();
    private final Set<UUID> discovered = new HashSet<>();
    @Nullable private Genome design;

    public HerdNestBlockEntity(BlockPos pos, BlockState state) {
        super(HerdNests.HERD_NEST_ENTITY.get(), pos, state);
    }

    /** The herd's design, once resolved (null before the nest first ticks). */
    @Nullable
    public Genome design() { return design; }

    /** The species id living here ("" until the nest first ticks). */
    public String species() { return species; }

    public String speciesName() { return speciesName.isEmpty() ? "wild" : speciesName; }

    /** Works out the species from the biome and the spot, once. */
    public void resolve(ServerLevel level) {
        if (design != null) return;
        var holder = level.getBiome(worldPosition);
        if (biome.isEmpty()) biome = holder.unwrapKey().map(k -> k.location().toString()).orElse("unknown");
        if (index < 0 && eggs.isEmpty() && getBlockState().hasProperty(HerdNestBlock.EGGS)) {
            // A freshly generated nest starts with the eggs world generation drew in it.
            long now = WorldClock.now(level.getServer());
            for (int i = 0; i < getBlockState().getValue(HerdNestBlock.EGGS); i++) eggs.add(now);
        }
        if (index < 0) index = HerdNestRules.speciesIndex(worldPosition.getX(), worldPosition.getZ(), WildSpawns.SPECIES_PER_BIOME);
        design = WildSpawns.designFor(level, biome, holder, index);
        if (!design.id().toString().equals(species)) {
            species = design.id().toString();
            speciesName = design.name();
            setChanged();
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, HerdNestBlockEntity nest) {
        if (!(level instanceof ServerLevel sl) || (level.getGameTime() + pos.asLong()) % 20 != 0) return;
        nest.tick(sl);
    }

    /** One nest update now, for game tests. */
    public void tickForTest(ServerLevel level) { tick(level); }

    /** For game tests of a nest whose first herd has already been raised (and has since gone). */
    public void settleForTest() { settled = true; }

    void tick(ServerLevel level) {
        List<ServerPlayer> near = level.getPlayers(p -> !p.isSpectator()
                && p.distanceToSqr(worldPosition.getCenter()) <= HerdNestRules.ACTIVE_RANGE * HerdNestRules.ACTIVE_RANGE);
        if (near.isEmpty()) return;
        if (Settled.at(level, worldPosition)) { // a city or camp was built round it: the herd moves out
            for (CreatureEntity c : HerdNests.members(level, worldPosition)) Settled.leaveNest(c, level);
            level.removeBlock(worldPosition, false);
            return;
        }
        resolve(level);
        List<CreatureEntity> members = HerdNests.members(level, worldPosition);
        if (!settled) {
            // A nest is found with its herd already living there, as a village has its villagers: eggs only top it
            // up later. Before 0.16.2 the herd came from eggs alone, so a new nest stood empty for minutes.
            members = new java.util.ArrayList<>(members);
            while (members.size() + eggs.size() < HerdNestRules.HERD_SIZE) {
                CreatureEntity c = raise(level);
                if (c == null) break;
                members.add(c);
            }
            settled = true;
            setChanged();
        }
        long now = WorldClock.now(level.getServer());
        boolean emptied = near.stream().allMatch(p -> LoopGoals.bond(p, species) == dev.primordia.core.progress.CreatureGoals.Bond.DOMINATED);
        if (HerdNestRules.shouldLay(members.size(), eggs.size(), lastLaid, now, emptied)) lay(now);
        if (!eggs.isEmpty() && HerdNestRules.hatches(eggs.get(0), now)) {
            CreatureEntity c = raise(level);
            if (c != null) {
                eggs.remove(0);
                showEggs();
                level.playSound(null, worldPosition, PrimordiaSounds.EGG_HATCH.get(), net.minecraft.sounds.SoundSource.BLOCKS, 0.8f, 1.0f);
                members = new java.util.ArrayList<>(members);
                members.add(c);
            }
        }
        raidTick(level, members);
        for (ServerPlayer p : near) {
            discover(p);
            HerdNests.rest(p, this, level);
            defend(level, p, members);
        }
    }

    public int eggs() { return eggs.size(); }

    /** Lays an egg (if there's room). */
    public void lay(long now) {
        if (eggs.size() >= HerdNestRules.MAX_EGGS) return;
        eggs.add(now);
        lastLaid = now;
        showEggs();
    }

    /** Takes the newest egg. Returns false if there was none. */
    public boolean takeEgg() {
        if (eggs.isEmpty()) return false;
        eggs.remove(eggs.size() - 1);
        showEggs();
        return true;
    }

    /** Keeps the block's egg count (what the model shows) in step with the list. */
    private void showEggs() {
        setChanged();
        if (level != null && getBlockState().hasProperty(HerdNestBlock.EGGS)) {
            int shown = Math.min(HerdNestRules.MAX_EGGS, eggs.size());
            if (getBlockState().getValue(HerdNestBlock.EGGS) != shown)
                level.setBlock(worldPosition, getBlockState().setValue(HerdNestBlock.EGGS, shown), 3);
        }
    }

    /** A wild meat-eater of another species close by may snatch an egg; the herd goes after it. */
    void raidTick(ServerLevel level, List<CreatureEntity> members) {
        if (eggs.isEmpty() || level.getRandom().nextDouble() >= HerdNestRules.RAID_CHANCE) return;
        var raider = level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(worldPosition).inflate(HerdNestRules.RAIDER_RANGE),
                c -> c.isAlive() && !c.isTame() && HerdNestRules.eatsEggs(c.diet())
                        && !species.equals(dev.primordia.neoforge.social.Social.species(c))).stream().findFirst();
        if (raider.isEmpty()) return;
        raidedBy(level, raider.get(), members);
    }

    /** {@code raider} eats an egg: it heals a little and the herd turns on it. */
    public void raidedBy(ServerLevel level, CreatureEntity raider, List<CreatureEntity> members) {
        if (!takeEgg()) return;
        raider.heal(HerdNestRules.EGG_FOOD);
        level.playSound(null, worldPosition, PrimordiaSounds.EGG_BREAK.get(), net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 0.9f);
        for (CreatureEntity c : members) if (c != raider) c.setTarget(raider);
    }

    /** Hatches one new member next to the nest. Returns it, or null if there was no room. */
    @Nullable
    public CreatureEntity raise(ServerLevel level) {
        resolve(level);
        var rng = level.getRandom();
        for (int i = 0; i < 6; i++) {
            int x = worldPosition.getX() + rng.nextInt(7) - 3, z = worldPosition.getZ() + rng.nextInt(7) - 3;
            int y = Math.max(worldPosition.getY(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
            BlockPos at = new BlockPos(x, y, z);
            if (at.equals(worldPosition) || !level.getBlockState(at).isAir() || !level.getBlockState(at.above()).isAir()) continue;
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) return null;
            c.moveTo(x + 0.5, y, z + 0.5, rng.nextFloat() * 360, 0);
            c.setGenome(dev.primordia.core.genome.CoatPatterns.individual(design, rng.nextInt(64)));
            c.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.STRUCTURE, null);
            c.setHomeNest(worldPosition);
            // A nest's herd shares one colour morph (its own shade aside).
            c.setColourVariant(dev.primordia.core.genome.ColourMorph.roll(worldPosition.asLong(), rng.nextLong()));
            c.setHealth(c.getMaxHealth());
            level.addFreshEntity(c);
            return c;
        }
        return null;
    }

    /** First visit by a hatched creature: word of how the herd sees you, and a mark on the maps you carry. */
    void discover(ServerPlayer p) {
        if (discovered.contains(p.getUUID()) || !LoopGoals.inCreatureStage(p)
                || p.distanceToSqr(worldPosition.getCenter()) > HerdNestRules.DISCOVER_RANGE * HerdNestRules.DISCOVER_RANGE) return;
        discovered.add(p.getUUID());
        setChanged();
        HerdNests.markMaps(p, this);
        Welcome w = HerdNests.welcome(p, species);
        dev.primordia.neoforge.util.Notify.event(p, "creature", Notify.text("wild.herd_nest_block_entity.found_herd_nest", speciesName()).withStyle(ChatFormatting.GOLD)
                .append(Component.literal(HerdNestRules.describe(w)).withStyle(ChatFormatting.GRAY)));
    }

    /** A distrusted player inside the territory: every member without a target goes for them. */
    void defend(ServerLevel level, ServerPlayer p, List<CreatureEntity> members) {
        if (p.gameMode.isCreative() || !HerdNestRules.inTerritory(p.distanceToSqr(worldPosition.getCenter()))) return;
        if (HerdNests.welcome(p, species) != Welcome.DEFEND) return;
        boolean any = false;
        for (CreatureEntity c : members) {
            if (c.getTarget() == null || !c.getTarget().isAlive()) {
                c.setTarget(p);
                any = true;
            }
        }
        if (any && WorldClock.tryCooldown(level.getServer(), "herd_warn", p.getUUID(), 200)) {
            Notify.bar(p, Notify.Tone.DANGER, "wild.herd_nest_block_entity.herd_defends_nest", speciesName());
        }
    }

    public boolean hasDiscovered(UUID player) { return discovered.contains(player); }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("Species", species);
        tag.putString("SpeciesName", speciesName);
        tag.putString("Biome", biome);
        tag.putInt("Index", index);
        tag.putLong("LastLaid", lastLaid);
        tag.putBoolean("Settled", settled);
        tag.putLongArray("Eggs", eggs.stream().mapToLong(Long::longValue).toArray());
        ListTag found = new ListTag();
        for (UUID u : discovered) found.add(StringTag.valueOf(u.toString()));
        tag.put("Discovered", found);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        species = tag.getString("Species");
        speciesName = tag.getString("SpeciesName");
        biome = tag.getString("Biome");
        index = tag.contains("Index") ? tag.getInt("Index") : -1;
        if (tag.contains("LastLaid")) lastLaid = tag.getLong("LastLaid");
        settled = tag.getBoolean("Settled");
        eggs.clear();
        for (long t : tag.getLongArray("Eggs")) eggs.add(t);
        discovered.clear();
        for (Tag t : tag.getList("Discovered", Tag.TAG_STRING)) {
            try { discovered.add(UUID.fromString(t.getAsString())); } catch (IllegalArgumentException ignored) {}
        }
    }
}
