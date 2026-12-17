package dev.primordia.neoforge.sim;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.SimGroup;
import dev.primordia.core.sim.SimMember;
import dev.primordia.core.sim.Simulation;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Runs the off-screen groups in the game. Groups are data ({@link GroupRegistry}); this class only
 * <ul>
 *   <li>advances a few far-away groups every couple of seconds, so rivals keep growing (and absorbing each other)
 *       with no player near and at a fixed cost however many there are;</li>
 *   <li>catches a group up (capped) the moment a player comes near, then spawns entities for some of its
 *       members to show them;</li>
 *   <li>removes those entities again when everyone leaves, writing their health back to the records.</li>
 * </ul>
 * A shown entity carries its group and member id; killing it removes the member from the record.
 */
public final class GroupSim {
    private GroupSim() {}

    /** A group is shown while a player is within this many blocks of its home (and its chunk is loaded)... */
    public static final int SHOW_RANGE = 48;
    /** ...and hidden again once nobody is within this many. */
    public static final int HIDE_RANGE = 80;
    /** Most members shown as entities at once per group. The rest stay data. */
    public static final int DISPLAY_CAP = 6;
    /** Far-away groups caught up per pass (every {@link #PERIOD} ticks). */
    public static final int BUDGET = 8;
    public static final int PERIOD = 40;
    static final String TAG_GROUP = "PrimordiaSimGroup";
    static final String TAG_MEMBER = "PrimordiaSimMember";

    /** member id → entity uuid, for members shown right now. Not saved: entities re-link when they load. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, UUID>> shown = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: entities shown now, they re-link when they load
    /** Groups a player is near. */
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> active = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashSet<>()); // memory-only: groups near a player now
    private static long lastAbsorbDay = -1;
    private static final Random RNG = new Random();

    public static void register() {
        dev.primordia.neoforge.clock.WorldClock.every(PERIOD, GroupSim::tick);
        NeoForge.EVENT_BUS.addListener(GroupSim::joined);
        NeoForge.EVENT_BUS.addListener(GroupSim::left);
        NeoForge.EVENT_BUS.addListener(GroupSim::died);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            shown.get().clear();
            active.get().clear();
            lastAbsorbDay = -1;
        });
        GroupCommands.register();
    }

    public static boolean isActive(UUID group) {
        return active.get().contains(group);
    }

    /** How many of a group's members are shown as entities right now. */
    public static int shownCount(SimGroup g) {
        int n = 0;
        for (SimMember m : g.members()) if (shown.get().containsKey(m.id())) n++;
        return n;
    }

    public static void tick(MinecraftServer server) {
        GroupRegistry reg = GroupRegistry.get(server);
        long today = GroupRegistry.today(server);
        for (SimGroup g : List.copyOf(reg.all())) {
            ServerLevel level = level(server, g.dimension());
            if (level == null) continue;
            boolean near = playerWithin(level, g, active.get().contains(g.id()) ? HIDE_RANGE : SHOW_RANGE);
            if (near && level.isLoaded(home(g))) {
                if (active.get().add(g.id())) reg.catchUp(g.id(), today, RNG);
                reg.find(g.id()).ifPresent(cur -> show(level, cur));
            } else if (active.get().remove(g.id())) {
                hide(server, g.id());
            }
        }
        reg.advance(today, BUDGET, RNG);
        if (today != lastAbsorbDay) {
            lastAbsorbDay = today;
            reg.absorbRivals(g -> active.get().contains(g.id()));
        }
        // Members that left the record (hunger, absorption limits) stop being shown.
        for (UUID member : List.copyOf(shown.get().keySet())) {
            if (memberGroup(reg, member).isEmpty()) {
                Entity e = findEntity(server, shown.get().remove(member));
                if (e != null) e.discard();
            }
        }
    }

    /** Spawns entities for members not shown yet, up to {@link #DISPLAY_CAP}. */
    public static void show(ServerLevel level, SimGroup g) {
        int showing = shownCount(g);
        for (SimMember m : g.members()) {
            if (showing >= DISPLAY_CAP) break;
            if (shown.get().containsKey(m.id())) continue;
            CreatureEntity c = spawn(level, g, m);
            if (c == null) break;
            showing++;
        }
    }

    @Nullable
    public static CreatureEntity spawn(ServerLevel level, SimGroup g, SimMember m) {
        Optional<Genome> body = SpeciesRegistry.get(level.getServer()).find(m.species()).map(s -> s.body());
        if (body.isEmpty()) return null;
        RandomSource r = level.getRandom();
        int x = g.x() + r.nextInt(13) - 6, z = g.z() + r.nextInt(13) - 6;
        BlockPos pos = new BlockPos(x, 0, z);
        if (!level.isLoaded(pos)) return null;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        c.moveTo(x + 0.5, y, z + 0.5, r.nextFloat() * 360f, 0);
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(c.blockPosition()), MobSpawnType.EVENT, null);
        c.setGenome(body.get());
        if (g.rival()) c.setGroupOwner(g.owner());
        else if (g.owner().isGroup()) Ownership.assign(c, g.owner());
        c.setHealth(Math.max(1f, c.getMaxHealth() * m.health()));
        CompoundTag tag = c.getPersistentData();
        tag.putUUID(TAG_GROUP, g.id());
        tag.putUUID(TAG_MEMBER, m.id());
        shown.get().put(m.id(), c.getUUID());
        if (!level.addFreshEntity(c)) {
            shown.get().remove(m.id());
            return null;
        }
        return c;
    }

    /** Removes a group's shown entities, keeping their health in the records. */
    public static void hide(MinecraftServer server, UUID groupId) {
        GroupRegistry reg = GroupRegistry.get(server);
        Optional<SimGroup> g = reg.find(groupId);
        if (g.isEmpty()) return;
        for (SimMember m : g.get().members()) {
            UUID eid = shown.get().remove(m.id());
            if (eid == null) continue;
            if (findEntity(server, eid) instanceof CreatureEntity c) {
                float health = c.getHealth() / c.getMaxHealth();
                reg.update(groupId, gr -> gr.withMember(m.id(), mm -> mm.withHealth(health)));
                c.discard();
            }
        }
    }

    // ---- entity events -------------------------------------------------------------------------------------

    private static void joined(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || !(e.getEntity() instanceof CreatureEntity c)) return;
        Optional<UUID[]> ids = ids(c);
        if (ids.isEmpty()) return;
        UUID member = ids.get()[1];
        UUID linked = shown.get().get(member);
        if (linked != null && linked.equals(c.getUUID())) return; // just spawned by us
        MinecraftServer server = e.getLevel().getServer();
        Optional<SimGroup> g = GroupRegistry.get(server).find(ids.get()[0]);
        // A saved display entity loads with its chunk: keep it only if its member still exists and isn't shown twice.
        if (g.isEmpty() || g.get().member(member).isEmpty() || linked != null) {
            e.setCanceled(true);
            return;
        }
        shown.get().put(member, c.getUUID());
    }

    private static void left(EntityLeaveLevelEvent e) {
        if (e.getLevel().isClientSide() || !(e.getEntity() instanceof CreatureEntity c)) return;
        ids(c).ifPresent(ids -> {
            if (c.getUUID().equals(shown.get().get(ids[1]))) {
                shown.get().remove(ids[1]);
                if (c.isAlive()) {
                    float health = c.getHealth() / c.getMaxHealth();
                    GroupRegistry.get(e.getLevel().getServer()).update(ids[0], g -> g.withMember(ids[1], m -> m.withHealth(health)));
                }
            }
        });
    }

    private static void died(LivingDeathEvent e) {
        if (e.getEntity().level().isClientSide() || !(e.getEntity() instanceof CreatureEntity c)) return;
        ids(c).ifPresent(ids -> {
            shown.get().remove(ids[1]);
            GroupRegistry reg = GroupRegistry.get(c.getServer());
            reg.update(ids[0], g -> g.without(ids[1]));
            reg.find(ids[0]).filter(g -> g.members().isEmpty() && g.rival()).ifPresent(g -> reg.remove(g.id()));
        });
    }

    // ---- helpers -------------------------------------------------------------------------------------------

    /** {group, member} ids of a display entity. */
    static Optional<UUID[]> ids(CreatureEntity c) {
        CompoundTag t = c.getPersistentData();
        if (!t.hasUUID(TAG_GROUP) || !t.hasUUID(TAG_MEMBER)) return Optional.empty();
        return Optional.of(new UUID[]{t.getUUID(TAG_GROUP), t.getUUID(TAG_MEMBER)});
    }

    /** The member a display entity shows, if any. */
    public static Optional<UUID> memberOf(CreatureEntity c) {
        return ids(c).map(i -> i[1]);
    }

    private static Optional<SimGroup> memberGroup(GroupRegistry reg, UUID member) {
        for (SimGroup g : reg.all()) if (g.member(member).isPresent()) return Optional.of(g);
        return Optional.empty();
    }

    static BlockPos home(SimGroup g) {
        return new BlockPos(g.x(), g.y(), g.z());
    }

    @Nullable
    static ServerLevel level(MinecraftServer server, String dimension) {
        ResourceLocation id = ResourceLocation.tryParse(dimension);
        return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    public static String dimension(Level level) {
        return level.dimension().location().toString();
    }

    private static boolean playerWithin(ServerLevel level, SimGroup g, int range) {
        double r2 = (double) range * range;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            if (g.distanceSq(p.getBlockX(), p.getBlockZ()) <= r2) return true;
        }
        return false;
    }

    @Nullable
    private static Entity findEntity(MinecraftServer server, @Nullable UUID id) {
        if (id == null) return null;
        for (ServerLevel l : server.getAllLevels()) {
            Entity e = l.getEntity(id);
            if (e != null) return e;
        }
        return null;
    }
}
