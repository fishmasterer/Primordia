package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.RecoveryRules;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * One wild alpha's, giant's or apex's memory of who is fighting it, and its recovery once they are gone (see
 * {@link RecoveryRules}). Not saved: a hurt one that is loaded again gets the usual quiet spell, then recovers.
 */
public final class BossRecovery {
    private static final int STEP_TICKS = 10;

    private final CreatureEntity boss;
    /** The player's side of the fight, with the game time of the last blow each of them gave or took. */
    private final Map<LivingEntity, Long> fighters = new HashMap<>();
    /** Game time of the last blow, or -1 before the first look at it. */
    private long lastBlow = -1;
    /** Game time it last landed a blow on a player's side itself. */
    private long lastLanded = Long.MIN_VALUE;
    private boolean recovering, playerFought;

    BossRecovery(CreatureEntity boss) {
        this.boss = boss;
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getEntity().level().isClientSide) return;
            Entity by = e.getSource().getEntity();
            if (e.getEntity() instanceof CreatureEntity c) c.recovery().blow(by, e.getNewDamage(), e.getSource());
            if (by instanceof CreatureEntity c) {
                c.recovery().blow(e.getEntity(), 0, null);
                c.recovery().lastLanded = c.level().getGameTime();
                c.healerMark().landed(e.getEntity());
                c.rush().struck();
                c.brain().kit().struck();
            }
        });
        BossThreat.register();
        // A shield held up is a brace too.
        NeoForge.EVENT_BUS.addListener((LivingShieldBlockEvent e) -> {
            if (e.getBlocked() && e.getEntity() instanceof ServerPlayer p && e.getDamageSource().getEntity() instanceof CreatureEntity c) c.brain().braced(p);
        });
    }

    public boolean recovering() { return recovering; }

    /** Who is fighting it, with the game time of the last blow each gave or took (for the debug overlay). */
    public Map<LivingEntity, Long> fighters() { return java.util.Collections.unmodifiableMap(fighters); }

    /** Whether a player's side is in a fight with it now. */
    public boolean fighting() {
        return applies() && !fighters.isEmpty();
    }

    /** True if {@code c} lies near a fight with an alpha, giant or apex, so going down there can't cost its life. */
    public static boolean fightNear(CreatureEntity c) {
        return !c.level().getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(RecoveryRules.PACK_SPARED_RANGE),
                b -> b != c && b.recovery().fighting()).isEmpty();
    }

    /** Whether {@code p} or their pack is in a fight with an alpha, giant or apex near them. */
    public static boolean fights(Player p) {
        return !p.level().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(RecoveryRules.PACK_SPARED_RANGE),
                b -> b.recovery().fighting() && b.recovery().fighters.keySet().stream().anyMatch(f -> f == p || f instanceof CreatureEntity c && c.isOwnedBy(p))).isEmpty();
    }

    /** How many of the player's side are still up. A downed one can't hold the fight by itself. */
    private int standing() {
        int n = 0;
        for (LivingEntity f : fighters.keySet())
            if (!down(f) && !boss.closedHide().closedTo(f)) n++;
        return n;
    }

    /** Down and waiting to be got up: out of the fight for now. */
    static boolean down(LivingEntity e) {
        return e instanceof CreatureEntity c && c.isDowned() || e instanceof Player p && Forms.isDowned(p);
    }

    /** Whether it fights as a boss now: an alpha, giant or apex on its own in the wild, or a champion. */
    boolean applies() { return boss.fightsAsBoss() && boss.isAlive(); }

    /**
     * A blow passed between the creature and {@code other}. Only a player's side keeps a fight going.
     *
     * @param dealt  the health {@code other} took from it, or 0 if the creature struck the blow
     * @param source how, or null if the creature struck the blow
     */
    private void blow(Entity other, float dealt, @javax.annotation.Nullable DamageSource source) {
        LivingEntity fighter = fighter(other);
        boss.champion().blow(fighter);
        if (!applies()) return;
        if (fighter == null || boss.isAlliedTo(fighter) || boss.bossUnstick().ring().outside(fighter)) return;
        // Someone it can shoot but has no way to holds its attention, not the fight: it recovers as if they had left.
        if (boss.closedHide().closedTo(fighter)) {
            if (!boss.isCalm()) boss.threat().blow(fighter, 0);
            return;
        }
        lastBlow = boss.level().getGameTime();
        fighters.put(fighter, lastBlow);
        if (fighter instanceof Player) playerFought = true;
        if (dealt > 0 && fighter instanceof Player p) boss.coop().struck(p, dealt);
        if (boss.isCalm()) return;
        boss.threat().blow(fighter, dealt);
        if (source != null) boss.brain().struck(source, fighter);
    }

    /** A vehicle {@code by} works struck it: no harm done, but {@code by} is in the fight. */
    void struckFromVehicle(LivingEntity by) { blow(by, 0, null); }

    /** Who on a player's side a blow counts for, or null: a ship or vehicle fights for whoever is driving it. */
    @javax.annotation.Nullable
    static LivingEntity fighter(@javax.annotation.Nullable Entity by) {
        LivingEntity fighter = by != null && by.getControllingPassenger() instanceof Player driver ? driver
                : by instanceof LivingEntity le ? le : null;
        return fighter != null && playersSide(fighter) ? fighter : null;
    }

    /** Led too far from its herd, it drops the fight and starts to recover ({@link AlphaLeash}). */
    void turnBack() {
        recovering = boss.getHealth() < boss.getMaxHealth();
        if (playerFought) tell("entity.boss_recovery.turned_back");
        fighters.clear();
        boss.threat().clear();
        playerFought = false;
    }

    /** It holds its ground in its arena ({@link BossGround}): the fight isn't over because nobody has got to it yet. */
    void kept() {
        if (fighters.isEmpty()) return;
        long now = boss.level().getGameTime();
        lastBlow = now;
        fighters.replaceAll((f, at) -> now);
    }

    /** Whether it hit something in the last few seconds: whatever it is fighting, it can reach. */
    boolean landedLately() {
        return lastLanded != Long.MIN_VALUE && boss.level().getGameTime() - lastLanded < RecoveryRules.LANDED_TICKS;
    }

    /** It gave up on a fight it couldn't reach and went back to its lair ({@link BossUnstick}): whole again, at once. */
    void wentHome() {
        boolean hurt = boss.getHealth() < boss.getMaxHealth();
        boss.coop().over();
        boss.setHealth(boss.getMaxHealth());
        boss.clearStagger();
        boss.phase().reset();
        if (hurt && playerFought) tell("entity.boss_recovery.went_home");
        fighters.clear();
        boss.threat().clear();
        end();
        boss.champion().over();
    }

    /** Its tribe or city is won, or it has yielded: nobody is fighting it any more, and it keeps the health it has. */
    void championOver() {
        fighters.clear();
        boss.threat().clear();
        boss.coop().over();
        end();
    }

    /** Whoever it exchanged blows with last, if they are still near enough to be fighting it. */
    @javax.annotation.Nullable
    LivingEntity opponent() {
        return fighters.entrySet().stream().filter(f -> f.getKey().isAlive() && f.getKey().level() == boss.level() && f.getKey().distanceTo(boss) < 64)
                .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }

    static boolean playersSide(LivingEntity e) {
        return e instanceof Player || (e instanceof OwnableEntity o && o.getOwnerUUID() != null)
                || (e instanceof CreatureEntity c && c.groupOwner().isPresent());
    }

    /** Every server tick. */
    void tick() {
        if (!Ticks.every(boss, STEP_TICKS)) return;
        if (!applies()) {
            boss.coop().over();
            end();
            return;
        }
        long now = boss.level().getGameTime();
        if (lastBlow < 0) lastBlow = now;
        // A player who respawns is a new entity, so the one who died stays dead here.
        boolean died = fighters.keySet().removeIf(LivingEntity::isDeadOrDying);
        fighters.keySet().removeIf(boss.bossUnstick().ring()::outside); // walked out on it
        fighters.values().removeIf(at -> now - at >= RecoveryRules.FIGHT_OVER_TICKS);
        if (fighters.isEmpty()) boss.coop().over();
        if (boss.getHealth() >= boss.getMaxHealth()) {
            boss.phase().reset();
            end();
            if (fighters.isEmpty()) boss.champion().over();
            return;
        }
        if (!recovering && RecoveryRules.starts(standing(), died, now - lastBlow)) {
            recovering = true;
            if (playerFought) tell("entity.boss_recovery.recovers");
        }
        if (!recovering) return;
        boss.heal((float) RecoveryRules.heal(boss.getMaxHealth(), STEP_TICKS));
        if (boss.level() instanceof ServerLevel level)
            level.sendParticles(Motes.BOND.type(), boss.getX(), boss.getY(0.8), boss.getZ(), 2, boss.getBbWidth() * 0.4, 0.3, boss.getBbWidth() * 0.4, 0);
    }

    private void end() {
        recovering = false;
        if (fighters.isEmpty()) playerFought = false;
    }

    private void tell(String key) {
        double r = StageGoals.APEX_BAR_RANGE;
        for (ServerPlayer p : ((ServerLevel) boss.level()).getPlayers(p -> p.distanceToSqr(boss) <= r * r))
            Notify.bar(p, Notify.Tone.NOTE, key, boss.getName().getString());
    }
}
