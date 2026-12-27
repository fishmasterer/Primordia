package dev.primordia.neoforge.wild;

import dev.primordia.core.journal.JournalExtras;
import dev.primordia.core.wild.Currents;
import dev.primordia.core.wild.SeaLife;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The currents ({@link Currents}) in the home world's oceans: what they do to who swims in them, and the schools that ride them.
 * A player is moved by their own client, as with all their walking, and creatures by the server.
 */
@EventBusSubscriber(modid = Primordia.MODID)
public final class SeaCurrents {
    private SeaCurrents() {}

    private static final int KEPT = 4096;

    /** The squares looked at lately. Biomes don't change, so nothing here grows old; it is only kept small. */
    private static final class Known extends HashMap<Long, Optional<Vec3>> {}

    private static final ServerScoped<Known> SERVER = ServerScoped.of(Known::new); // memory-only: worked out again from the biomes
    private static final Known CLIENT = new Known();
    private static java.lang.ref.WeakReference<Level> clientLevel = new java.lang.ref.WeakReference<>(null);

    /** How long each player has gone along with a travelling school, in checks. Below 0 it has counted, and may again when that has worn off. */
    private static final ServerScoped<Map<UUID, Integer>> WITH = ServerScoped.perPlayer(HashMap::new); // memory-only: a swim of a few seconds

    /** Which way the water runs at a place, one long, or null: it stands still, or this is no water. */
    @Nullable
    public static Vec3 at(Level level, BlockPos p) {
        if (level.dimension() != Level.OVERWORLD || p.getY() < level.getSeaLevel() - Currents.DEEP || p.getY() > level.getSeaLevel()
                || !level.getFluidState(p).is(FluidTags.WATER)) return null;
        return column(level, p.getX(), p.getZ());
    }

    /** The same for a whole column of sea. */
    @Nullable
    static Vec3 column(Level level, int x, int z) {
        int cx = Math.floorDiv(x, Currents.CELL), cz = Math.floorDiv(z, Currents.CELL);
        Known known = known(level);
        long key = net.minecraft.world.level.ChunkPos.asLong(cx, cz);
        Optional<Vec3> was = known.get(key);
        if (was != null) return was.orElse(null);
        // A client knows nothing of land it hasn't been sent: no answer yet, and none kept.
        if (level.isClientSide && !level.hasChunksAt(x - Currents.FAR - 8, z - Currents.FAR - 8, x + Currents.FAR + 8, z + Currents.FAR + 8)) return null;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        double[] d = Currents.in(cx, cz, (lx, lz) -> !level.getBiome(m.set(lx, level.getSeaLevel(), lz)).is(BiomeTags.IS_OCEAN));
        Vec3 way = d == null ? null : new Vec3(d[0], 0, d[1]);
        if (known.size() >= KEPT) known.clear();
        known.put(key, Optional.ofNullable(way));
        return way;
    }

    private static Known known(Level level) {
        if (!level.isClientSide) return SERVER.get();
        if (clientLevel.get() != level) {
            CLIENT.clear();
            clientLevel = new java.lang.ref.WeakReference<>(level);
        }
        return CLIENT;
    }

    /** Carries {@code e} along for a tick if it swims in a current. */
    public static void carry(LivingEntity e) {
        Vec3 way = e.onGround() ? null : at(e.level(), e.blockPosition());
        if (way != null) e.setDeltaMovement(e.getDeltaMovement().add(way.scale(Currents.PUSH)));
    }

    /** Crouching holds you where you are. Boats and mounts go by themselves. */
    @SubscribeEvent
    static void carry(PlayerTickEvent.Pre e) {
        Player p = e.getEntity();
        if (p.isLocalPlayer() && !p.isCrouching() && !p.isPassenger() && !p.isSpectator() && !p.getAbilities().flying && !dev.primordia.neoforge.stage.Stages.isSpawnling(p)) carry(p);
    }

    /** A companion that follows somebody is carried as they are. Wild ones swim across, and ride only when they travel. */
    public static void carry(CreatureEntity c) {
        if (c.isDowned()) return;
        if (c.isTame() ? c.followsOwner() && !c.isOrderedToSit() : c.wildMark() != null && travels(c)) carry((LivingEntity) c);
    }

    // ---- schools on the move ---------------------------------------------------------------------------------------------

    /** Whether this one's school is one that travels, and this is the hour. */
    public static boolean travels(CreatureEntity c) {
        if (!c.isAquatic() || c.isTame() || c.level().dimensionType().hasFixedTime() || !Currents.travels(c.level().getDayTime())) return false;
        SeaLife.Way way = c.wildMark().way();
        return way == SeaLife.Way.GRAZE || way == SeaLife.Way.SCHOOL;
    }

    /** Where a travelling school swims next: along the current it is in, or to one near by; null when there is none. */
    @Nullable
    public static Vec3 next(CreatureEntity lead) {
        if (!travels(lead)) return null;
        Vec3 way = column(lead.level(), lead.getBlockX(), lead.getBlockZ());
        if (way != null) return lead.position().add(way.scale(Currents.LEG));
        for (int i = 0; i < 8; i++) {
            Vec3 out = new Vec3(Currents.JOIN, 0, 0).yRot((float) (i * Math.PI / 4)).add(lead.position());
            if (lead.level().hasChunkAt(BlockPos.containing(out)) && column(lead.level(), (int) out.x, (int) out.z) != null) return lead.position().add(out).scale(0.5);
        }
        return null;
    }

    /** Going along with a school on its way counts as a migration, once each time it is dawn or dusk. */
    @SubscribeEvent
    static void with(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !dev.primordia.neoforge.util.Ticks.every(p, Currents.CHECK) || !p.isInWater() || !Forms.isEvolved(p)) return;
        with(p);
    }

    /** One check. True when it has just counted. */
    public static boolean with(ServerPlayer p) {
        Map<UUID, Integer> all = WITH.get();
        if (!Currents.travels(p.level().getDayTime())) {
            all.remove(p.getUUID());
            return false;
        }
        int n = all.getOrDefault(p.getUUID(), 0);
        if (n < 0 || at(p.level(), p.blockPosition()) == null) return false;
        long school = p.level().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(Currents.WITH), c -> c.isAlive() && c.wildMark() != null && travels(c)).size();
        if (school < 2) return false;
        if (n + 1 < Currents.CHECKS) {
            all.put(p.getUUID(), n + 1);
            return false;
        }
        all.put(p.getUUID(), -1);
        Journals.tally(p, JournalExtras.MIGRATIONS);
        Notify.bar(p, Notify.Tone.NEWS, "wild.sea_currents.travelled");
        return true;
    }

    @SubscribeEvent
    static void left(PlayerEvent.PlayerLoggedOutEvent e) { WITH.get().remove(e.getEntity().getUUID()); }
}
