package dev.primordia.neoforge.goods;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Territory, Spore's nest ground made into a block anyone can read. Within {@link #RADIUS} blocks:
 * <ul>
 *   <li>a player from another side is told whose ground it is, and the keeper (if online) is told someone came in;</li>
 *   <li>befriended creatures of the keeper's side slowly heal ("home ground").</li>
 * </ul>
 * It claims nothing and protects no blocks: it is a sign, not a wall. Only the keeper's side can break it.
 */
public class ScentPostBlockEntity extends BlockEntity {
    public static final double RADIUS = 24;
    public static final int CHECK_EVERY = 40;
    /** How often one intruder is announced, in ticks. */
    public static final long WARN_EVERY = 20 * 60;
    public static final float HOME_HEAL = 1;

    private final Keepers keepers = new Keepers();
    private String species = "";
    private final Map<UUID, Long> lastWarned = new HashMap<>();

    public ScentPostBlockEntity(BlockPos pos, BlockState state) {
        super(Goods.SCENT_POST_ENTITY.get(), pos, state);
    }

    public Keepers keepers() { return keepers; }

    public void mark(Player p) {
        keepers.set(p);
        if (p instanceof ServerPlayer sp) species = sp.getData(dev.primordia.neoforge.Primordia.FORM).speciesId()
                .flatMap(id -> dev.primordia.neoforge.species.SpeciesRegistry.get(sp.server).find(id))
                .map(dev.primordia.core.species.Species::name).orElse("");
        setChanged();
    }

    public String describe() {
        return "Territory of " + keepers.name() + (species.isEmpty() ? "" : " (" + species + ")") + ", " + (int) RADIUS + " blocks around.";
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ScentPostBlockEntity be) {
        if ((level.getGameTime() + pos.asLong()) % CHECK_EVERY == 0 && level instanceof ServerLevel sl) be.check(sl);
    }

    /** True if {@code p} is the keeper or on their side. */
    public boolean friendly(Player p) {
        return keepers.mayUse(p);
    }

    /** One pass: warn intruders, heal the home pack. Returns how many intruders were warned. */
    public int check(ServerLevel level) {
        return guard(level, worldPosition, keepers, lastWarned);
    }

    /**
     * The territory pass, shared by the Scent Post and the Species Banner that replaces it in the Tribe stage (cohesion
     * step 8): warn intruders within {@link #RADIUS}, heal the keeper's side. Returns how many intruders were warned.
     */
    public static int guard(ServerLevel level, BlockPos worldPosition, Keepers keepers, Map<UUID, Long> lastWarned) {
        UUID keeper = keepers.owner();
        if (keeper == null) return 0;
        AABB area = new AABB(worldPosition).inflate(RADIUS);
        long now = level.getGameTime();
        int warned = 0;
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, area, p -> !p.isSpectator())) {
            if (keepers.mayUse(p)) continue;
            Long last = lastWarned.get(p.getUUID());
            if (last != null && now - last < WARN_EVERY) continue;
            lastWarned.put(p.getUUID(), now);
            warned++;
            Notify.bar(p, Notify.Tone.NEWS, "goods.scent_post_block_entity.smell_territory", keepers.name());
            ServerPlayer owner = level.getServer().getPlayerList().getPlayer(keeper);
            if (owner != null) Notify.bar(owner, Notify.Tone.NEWS, "goods.scent_post_block_entity.entered_territory", p.getScoreboardName());
        }
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, area,
                c -> c.isAlive() && c.isTame() && !c.isDowned() && c.getHealth() < c.getMaxHealth())) {
            UUID side = c.getOwnerUUID();
            if (side == null || !(side.equals(keeper) || Teams.allied(level.getServer(), side, keeper))) continue;
            c.heal(HOME_HEAL);
        }
        if (level.random.nextInt(3) == 0)
            level.sendParticles(ParticleTypes.GLOW, worldPosition.getX() + 0.5, worldPosition.getY() + 1.1, worldPosition.getZ() + 0.5, 2, 0.3, 0.3, 0.3, 0);
        return warned;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        keepers.save(tag);
        tag.putString("Species", species);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        keepers.load(tag);
        species = tag.getString("Species");
    }
}
