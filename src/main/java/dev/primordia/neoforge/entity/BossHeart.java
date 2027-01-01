package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.PackHeart;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * How much heart each player's pack has against one wild apex (rules in {@link PackHeart}): when that player last
 * harmed it themselves. Not saved.
 */
public final class BossHeart {
    private final CreatureEntity boss;
    /** When each owner last harmed it, or when their pack's fight with it began. */
    private final Map<UUID, Long> struck = new HashMap<>();
    /** When each owner or their pack last did anything to it. */
    private final Map<UUID, Long> seen = new HashMap<>();
    /** Owners who have been told their pack lost heart, until they strike it again. */
    private final Set<UUID> told = new HashSet<>();

    BossHeart(CreatureEntity boss) { this.boss = boss; }

    private boolean applies() { return boss.isApex() && !boss.isTame(); }

    private long now() { return boss.level().getGameTime(); }

    /** The share of this blow it takes: less of a pack creature's whose owner hangs back. */
    double takes(DamageSource source) {
        if (!applies() || !(source.getEntity() instanceof CreatureEntity c) || !c.isTame() || c.getOwnerUUID() == null) return 1;
        UUID owner = c.getOwnerUUID();
        long now = now();
        Long last = seen.put(owner, now);
        if (last == null || now - last > PackHeart.FORGOTTEN_TICKS) {
            struck.put(owner, now);
            told.remove(owner);
        }
        double share = PackHeart.share(now - struck.getOrDefault(owner, now));
        if (share < 1 && told.add(owner) && c.getOwner() instanceof ServerPlayer p)
            Notify.bar(p, Notify.Tone.HINT, "entity.boss_heart.lost");
        return share;
    }

    /** A player's own blow or shot took something off it. */
    void struck(ServerPlayer p) {
        if (!applies()) return;
        struck.put(p.getUUID(), now());
        seen.put(p.getUUID(), now());
        if (told.remove(p.getUUID())) Notify.bar(p, Notify.Tone.HINT, "entity.boss_heart.back");
    }

    /** Whether this player's pack fights it in full heart now. */
    public boolean inHeart(UUID owner) {
        return PackHeart.share(now() - struck.getOrDefault(owner, now())) >= 1;
    }

    /** Test hook: as if this owner last harmed it so long ago. */
    public void forTestsIdle(UUID owner, long ticks) { struck.put(owner, now() - ticks); }
}
