package dev.primordia.neoforge.wild;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.wild.HerdNestRules;
import dev.primordia.core.wild.HerdNestRules.Welcome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.LoopGoals;
import dev.primordia.neoforge.progress.Progression;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A wild herd's nest. Its species is fixed by the biome and the spot (one of the biome's few species, the same
 * design every wild member of that species has), worked out the first time the nest ticks. While a player is
 * near it raises members up to the herd size, welcomes players who find it, and sets its herd on intruders the
 * species distrusts.
 */
public class HerdNestBlockEntity extends BlockEntity {
    private String species = "", speciesName = "", biome = "";
    private int index = -1;
    private long lastRaised = Long.MIN_VALUE / 2;
    private final Set<UUID> discovered = new HashSet<>();
    private final Map<UUID, Long> tributes = new HashMap<>();
    @Nullable private Genome design;

    public HerdNestBlockEntity(BlockPos pos, BlockState state) {
        super(HerdNests.HERD_NEST_ENTITY.get(), pos, state);
    }

    /** The species id living here ("" until the nest first ticks). */
    public String species() { return species; }

    public String speciesName() { return speciesName.isEmpty() ? "wild" : speciesName; }

    long lastTribute(UUID player) { return tributes.getOrDefault(player, -1L); }

    void setLastTribute(UUID player, long now) {
        tributes.put(player, now);
        setChanged();
    }

    /** Works out the species from the biome and the spot, once. */
    public void resolve(ServerLevel level) {
        if (design != null) return;
        var holder = level.getBiome(worldPosition);
        if (biome.isEmpty()) biome = holder.unwrapKey().map(k -> k.location().toString()).orElse("unknown");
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

    void tick(ServerLevel level) {
        List<ServerPlayer> near = level.getPlayers(p -> !p.isSpectator()
                && p.distanceToSqr(worldPosition.getCenter()) <= HerdNestRules.ACTIVE_RANGE * HerdNestRules.ACTIVE_RANGE);
        if (near.isEmpty()) return;
        resolve(level);
        List<CreatureEntity> members = HerdNests.members(level, worldPosition);
        long now = WorldClock.now(level.getServer());
        if (HerdNestRules.shouldRaise(members.size(), lastRaised, now)) {
            CreatureEntity c = raise(level);
            if (c != null) {
                members = new java.util.ArrayList<>(members);
                members.add(c);
            }
        }
        for (ServerPlayer p : near) {
            discover(p);
            defend(level, p, members);
        }
    }

    /** Raises one new member next to the nest. Returns it, or null if there was no room. */
    @Nullable
    public CreatureEntity raise(ServerLevel level) {
        resolve(level);
        lastRaised = WorldClock.now(level.getServer());
        setChanged();
        var rng = level.getRandom();
        for (int i = 0; i < 6; i++) {
            int x = worldPosition.getX() + rng.nextInt(7) - 3, z = worldPosition.getZ() + rng.nextInt(7) - 3;
            int y = Math.max(worldPosition.getY(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
            BlockPos at = new BlockPos(x, y, z);
            if (at.equals(worldPosition) || !level.getBlockState(at).isAir() || !level.getBlockState(at.above()).isAir()) continue;
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) return null;
            c.moveTo(x + 0.5, y, z + 0.5, rng.nextFloat() * 360, 0);
            c.setGenome(design);
            c.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.STRUCTURE, null);
            c.setHomeNest(worldPosition);
            c.setHealth(c.getMaxHealth());
            level.addFreshEntity(c);
            return c;
        }
        return null;
    }

    /** First visit by a hatched creature: a little DNA and word of how the herd sees you. */
    void discover(ServerPlayer p) {
        if (discovered.contains(p.getUUID()) || !LoopGoals.inCreatureStage(p)
                || p.distanceToSqr(worldPosition.getCenter()) > HerdNestRules.DISCOVER_RANGE * HerdNestRules.DISCOVER_RANGE) return;
        discovered.add(p.getUUID());
        setChanged();
        Progression.giveDna(p, HerdNestRules.DISCOVER_DNA, "discovered a " + speciesName() + " nest");
        Welcome w = HerdNests.welcome(p, species);
        p.sendSystemMessage(Component.literal("You found a " + speciesName() + " herd's nest. ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(HerdNestRules.describe(w)).withStyle(ChatFormatting.GRAY)));
    }

    /** A distrusted player inside the territory: every member without a target goes for them. */
    void defend(ServerLevel level, ServerPlayer p, List<CreatureEntity> members) {
        if (p.isCreative() || !HerdNestRules.inTerritory(p.distanceToSqr(worldPosition.getCenter()))) return;
        if (HerdNests.welcome(p, species) != Welcome.DEFEND) return;
        boolean any = false;
        for (CreatureEntity c : members) {
            if (c.getTarget() == null || !c.getTarget().isAlive()) {
                c.setTarget(p);
                any = true;
            }
        }
        if (any && WorldClock.tryCooldown(level.getServer(), "herd_warn", p.getUUID(), 200)) {
            p.displayClientMessage(Component.literal("The " + speciesName() + " herd defends its nest!").withStyle(ChatFormatting.RED), true);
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
        tag.putLong("LastRaised", lastRaised);
        ListTag found = new ListTag();
        for (UUID u : discovered) found.add(StringTag.valueOf(u.toString()));
        tag.put("Discovered", found);
        CompoundTag t = new CompoundTag();
        tributes.forEach((u, when) -> t.putLong(u.toString(), when));
        tag.put("Tributes", t);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        species = tag.getString("Species");
        speciesName = tag.getString("SpeciesName");
        biome = tag.getString("Biome");
        index = tag.contains("Index") ? tag.getInt("Index") : -1;
        if (tag.contains("LastRaised")) lastRaised = tag.getLong("LastRaised");
        discovered.clear();
        for (Tag t : tag.getList("Discovered", Tag.TAG_STRING)) {
            try { discovered.add(UUID.fromString(t.getAsString())); } catch (IllegalArgumentException ignored) {}
        }
        tributes.clear();
        CompoundTag t = tag.getCompound("Tributes");
        for (String k : t.getAllKeys()) {
            try { tributes.put(UUID.fromString(k), t.getLong(k)); } catch (IllegalArgumentException ignored) {}
        }
    }
}
