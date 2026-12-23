package dev.primordia.neoforge.form;

import dev.primordia.core.companion.Shot;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayList;
import java.util.List;

/** The pools acid lobs leave: for {@link Shot#POOL_TICKS} they burn whoever stands in them, except the shooter's side. */
public final class AcidPools {
    private AcidPools() {}

    /** What a pool does: magic, but told apart so that a player's counts to the cap on what shots do to other players. */
    public static final class Burn extends DamageSource {
        Burn(net.minecraft.core.Holder<net.minecraft.world.damagesource.DamageType> type, LivingEntity by) { super(type, null, by); }
    }

    private record Pool(ServerLevel level, Vec3 at, LivingEntity by, float damage, long since) {}

    private static final ServerScoped<List<Pool>> pools = ServerScoped.of(ArrayList::new); // memory-only: gone in three seconds

    public static void register() {
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post e) -> {
            if (e.getLevel() instanceof ServerLevel level) tick(level);
        });
    }

    /** A pool on the ground under {@code at}; none if it burst high in the air. */
    static void spill(ServerLevel level, Vec3 at, LivingEntity by, float damage) {
        BlockPos p = BlockPos.containing(at.x, at.y + 0.2, at.z);
        for (int i = 0; i < 4; i++, p = p.below()) {
            var shape = level.getBlockState(p.below()).getCollisionShape(level, p.below());
            if (shape.isEmpty()) continue;
            double y = p.getY() - 1 + shape.max(net.minecraft.core.Direction.Axis.Y);
            pools.get().add(new Pool(level, new Vec3(at.x, y, at.z), by, damage, level.getGameTime()));
            return;
        }
    }

    private static void tick(ServerLevel level) {
        if (pools.get().isEmpty()) return;
        long now = level.getGameTime();
        for (Pool p : List.copyOf(pools.get())) {
            if (p.level() != level) continue;
            long age = now - p.since();
            if (age >= Shot.POOL_TICKS || !p.by().isAlive() && p.by().isRemoved()) {
                pools.get().remove(p);
                continue;
            }
            double r = Shot.POOL_RADIUS;
            if (age % 4 == 0) level.sendParticles(ParticleTypes.ITEM_SLIME, p.at().x, p.at().y + 0.05, p.at().z, 8, r * 0.45, 0.02, r * 0.45, 0);
            if (age % Shot.POOL_EVERY != 0) continue;
            var source = new Burn(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.MAGIC), p.by());
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(p.at(), p.at()).inflate(r, 0.6, r),
                    e -> e.isAlive() && !e.isSpectator() && SpitGlob.mayHit(p.by(), e) && e.position().subtract(p.at()).horizontalDistance() <= r + e.getBbWidth() / 2)) {
                float share = SpitGlob.share(e, Shot.ACID, p.at());
                if (share <= 0) continue;
                // It burns beside everything else that hits: it neither waits for nor gives a moment's safety.
                int spared = e.invulnerableTime;
                e.invulnerableTime = 0;
                e.hurt(source, p.damage() * share);
                e.invulnerableTime = spared;
            }
        }
    }
}
