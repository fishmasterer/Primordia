package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.OrderWheel;
import dev.primordia.core.companion.PackPlaces.Place;
import dev.primordia.core.companion.PackPlays;
import dev.primordia.core.companion.PackPlays.Command;
import dev.primordia.core.companion.SignatureMoves;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.PackFightPayload;
import dev.primordia.neoforge.progress.BoneWhistleItem;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.Party;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One player's pack in a fight, looked at once a second: whether there is one, which boss the pack is on, who has fallen
 * and which Runner covers them, and the owner's command. The rules are {@link PackPlays}'. Not saved.
 */
public final class PackPlan {
    private static final long NEVER = Long.MIN_VALUE / 2;
    private static final int EVERY_TICKS = 20;
    /** Something hunting the owner or the pack within this many blocks means a fight; packmates are looked for as far. */
    private static final double RANGE = 32;

    private static final ServerScoped<Map<UUID, PackPlan>> PLANS = ServerScoped.perPlayer(HashMap::new); // memory-only: a fight in progress

    private Command command = Command.NONE;
    private long foughtAt = NEVER;
    /** What the pack last fought, for All in to send back those with nothing to fight. */
    @Nullable private LivingEntity enemy;
    @Nullable private LivingEntity focus;
    @Nullable private CreatureEntity boss;
    private double tips;
    /** The fallen someone has already covered, and the Runner on its way to cover another. */
    private final Set<UUID> covered = new HashSet<>();
    @Nullable private CreatureEntity cover;
    @Nullable private PackFightPayload sent;
    /** The tribe members who fight by this plan too: those who follow the player, while a champion is being fought near them. */
    private Set<CreatureEntity> kin = Set.of();

    public static void register() { WorldClock.everyPlayer(EVERY_TICKS, PackPlan::tick); }

    /** The plan this companion fights by, or null. */
    @Nullable
    static PackPlan of(CreatureEntity c) {
        if (!c.isTame() || !(c.packFight().leader() instanceof ServerPlayer p)) return null;
        PackPlan plan = PLANS.get().get(p.getUUID());
        return plan != null && (c.groupOwner().isEmpty() || plan.kin.contains(c)) ? plan : null;
    }

    static Command command(CreatureEntity c) {
        PackPlan plan = of(c);
        return plan == null ? Command.NONE : plan.command;
    }

    public static Command command(ServerPlayer p) {
        PackPlan plan = PLANS.get().get(p.getUUID());
        return plan == null ? Command.NONE : plan.command;
    }

    /** Whether the player and their pack are in a fight: the wheel's fight commands work, with or without a whistle. */
    public static boolean fighting(ServerPlayer p) {
        PackPlan plan = PLANS.get().get(p.getUUID());
        return plan != null && plan.on(p.level().getGameTime());
    }

    private boolean on(long now) { return now - foughtAt < PackPlays.FIGHT_OVER_TICKS; }

    /** Everyone who walks with this player, the downed too. */
    private static List<CreatureEntity> pack(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(RANGE),
                c -> c.isAlive() && c.isOwnedBy(p) && c.groupOwner().isEmpty() && c.order().inPack());
    }

    /** The tribe members who follow this player into a fight with a champion. */
    private static Set<CreatureEntity> kin(ServerPlayer p) {
        boolean champion = !p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(RANGE),
                c -> c.champion().on() && c.recovery().fighting()).isEmpty();
        return champion ? Set.copyOf(Party.of(p)) : Set.of();
    }

    // ---- once a second --------------------------------------------------------------------------------------

    /** Also called by tests, whose mock players don't tick. */
    public static void tick(ServerPlayer p) {
        boolean there = p.isAlive() && !p.isSpectator();
        Set<CreatureEntity> kin = there ? kin(p) : Set.of();
        List<CreatureEntity> pack = new ArrayList<>(there ? pack(p) : List.of());
        for (CreatureEntity c : kin) if (!pack.contains(c)) pack.add(c);
        PackPlan plan = PLANS.get().get(p.getUUID());
        if (plan == null) {
            if (pack.isEmpty()) return;
            PLANS.get().put(p.getUUID(), plan = new PackPlan());
        }
        plan.kin = kin;
        plan.look(p, pack);
        var view = new PackFightPayload(plan.on(p.level().getGameTime()), plan.command.ordinal());
        if (view.equals(plan.sent)) return;
        if (plan.sent != null || view.fighting()) Net.send(p, view);
        plan.sent = view;
    }

    private void look(ServerPlayer p, List<CreatureEntity> pack) {
        long now = p.level().getGameTime();
        LivingEntity foe = foe(p, pack);
        if (foe != null) {
            foughtAt = now;
            enemy = foe;
        }
        if (pack.isEmpty()) foughtAt = NEVER;
        if (!on(now) || command == Command.FOCUS && (focus == null || !focus.isAlive() || focus.distanceTo(p) > RANGE)) command = Command.NONE;
        if (!on(now)) enemy = null;
        if (command != Command.FOCUS) focus = null;

        boss = null;
        tips = 0;
        for (CreatureEntity c : pack) if (boss == null) boss = c.packFight().boss();
        for (CreatureEntity c : pack) if (boss != null && c.packFight().boss() == boss) tips += c.allyMoves().tips(boss);
        cover(pack);
        for (CreatureEntity c : pack) {
            if (c.isDowned() || c.isOrderedToSit() || c.packFight().fallingBack()) continue;
            LivingEntity on = command == Command.FOCUS ? focus : command == Command.ALL_IN && c.getTarget() == null ? enemy : null;
            if (on != null && on.isAlive() && c.getTarget() != on && c.canAttack(on)) c.setTarget(on);
        }
    }

    /** What they are fighting now, or null: a companion's target, what the owner fights, or what hunts any of them. */
    @Nullable
    private static LivingEntity foe(ServerPlayer p, List<CreatureEntity> pack) {
        if (pack.isEmpty()) return null;
        for (CreatureEntity c : pack) if (c.getTarget() != null && c.getTarget().isAlive()) return c.getTarget();
        LivingEntity hit = p.getLastHurtMob(), by = p.getLastHurtByMob();
        if (hit != null && hit.isAlive() && p.tickCount - p.getLastHurtMobTimestamp() < PackPlays.FIGHT_OVER_TICKS) return hit;
        if (by != null && by.isAlive() && p.tickCount - p.getLastHurtByMobTimestamp() < PackPlays.FIGHT_OVER_TICKS) return by;
        return p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(RANGE),
                m -> m.isAlive() && (m.getTarget() == p || m.getTarget() instanceof CreatureEntity c && pack.contains(c))).stream().findFirst().orElse(null);
    }

    /** Cover the fallen: when one goes down or falls back, the nearest charged Runner nips the boss away from it, once. */
    private void cover(List<CreatureEntity> pack) {
        List<CreatureEntity> fallen = pack.stream().filter(c -> c.isDowned() || c.packFight().fallingBack()).toList();
        covered.removeIf(id -> fallen.stream().noneMatch(c -> c.getUUID().equals(id)));
        cover = null;
        if (boss == null || command == Command.FALL_BACK || fallen.stream().allMatch(c -> covered.contains(c.getUUID()))) return;
        cover = pack.stream().filter(c -> !fallen.contains(c) && c.packFight().boss() == boss && c.packFight().place() == Place.CIRCLE && c.allyMoves().charged())
                .min(Comparator.comparingDouble(c -> c.distanceToSqr(boss))).orElse(null);
    }

    boolean covers(CreatureEntity c) { return cover == c; }

    /** The Runner has nipped: everyone down or falling back now is covered. */
    void covered(CreatureEntity by) {
        cover = null;
        if (by.getOwner() instanceof ServerPlayer p)
            for (CreatureEntity c : pack(p)) if (c.isDowned() || c.packFight().fallingBack()) covered.add(c.getUUID());
    }

    // ---- asked by each companion ----------------------------------------------------------------------------

    /** The fight with the pack's boss as it is this tick; null for a companion that isn't in it. */
    @Nullable
    PackPlays.Fight fight(CreatureEntity c) {
        CreatureEntity b = c.packFight().boss();
        if (b == null || b != boss || !(c.packFight().leader() instanceof ServerPlayer p)) return null;
        return new PackPlays.Fight(command, b.combat().opening(), !b.combat().busy(), b.staggerFill(), tips, line(c, p, b),
                p.distanceTo(b) - (p.getBbWidth() + b.getBbWidth()) / 2 <= PackPlays.PIN_OWNER_RANGE);
    }

    private static boolean line(CreatureEntity guard, ServerPlayer p, CreatureEntity boss) {
        LivingEntity t = boss.getTarget();
        if (t == p) return PackPlays.ownerNeedsGuard(p.getHealth() / p.getMaxHealth());
        return t != guard && t instanceof CreatureEntity c && c.packFight().leader() == p
                && PackPlays.needsGuard(c.packFight().place(), c.packFight().fallingBack());
    }

    // ---- commands -------------------------------------------------------------------------------------------

    /** A fight command from the order wheel. False if there is no fight, no pack, or nothing to go for. */
    public static boolean give(ServerPlayer p, OrderWheel.Entry e) {
        if (!fighting(p)) return false;
        PackPlan plan = PLANS.get().get(p.getUUID());
        switch (e) {
            case FOCUS -> {
                LivingEntity at = plan.pick(p);
                if (at == null) {
                    Notify.bar(p, Notify.Tone.NOTE, "entity.pack_plan.nothing_to_focus");
                    return false;
                }
                plan.focus = at;
                plan.command = Command.FOCUS;
            }
            case ALL_IN -> {
                plan.command = Command.ALL_IN;
                say(p, "entity.pack_plan.all_in", 1.5f);
            }
            case FALL_BACK -> {
                plan.command = Command.FALL_BACK;
                say(p, "entity.pack_plan.fall_back", 1);
            }
            default -> { return false; }
        }
        for (CreatureEntity c : PackCommands.members(p)) c.hold(null);
        tick(p);
        return true;
    }

    /** What the owner looks at, else what they last hit, if the pack will attack it; it sends them too. */
    @Nullable
    private LivingEntity pick(ServerPlayer p) {
        LivingEntity seen = BoneWhistleItem.aim(p).target(), hit = p.getLastHurtMob();
        if (seen != null && PackCommands.attack(p, seen) > 0) return seen;
        return hit != null && hit.isAlive() && hit.distanceTo(p) <= BoneWhistleItem.RANGE && PackCommands.attack(p, hit) > 0 ? hit : null;
    }

    private static void say(ServerPlayer p, String key, float pitch) {
        Notify.bar(p, Notify.Tone.NEWS, key);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_FLUTE.get(), SoundSource.PLAYERS, 0.8f, pitch);
    }

    /**
     * Whether one of a player's own may be sent at {@code at} by something other than the whistle: it follows them and fights, and neither its order nor a
     * command given in this fight says otherwise. Not one of a battle's troops, who have a commander.
     */
    public static boolean sends(CreatureEntity c, ServerPlayer p, LivingEntity at) {
        if (c.isDowned() || c.isBaby() || c.isPassenger() || c.isOrderedToSit() || c.isBattling() || c.packFight().fallingBack() || !c.canAttack(at)) return false;
        if (c.groupOwner().isPresent() ? Party.leader(c) != p : c.order() == dev.primordia.core.companion.Order.STAY || !c.order().inPack() || PackStalk.waits(c)) return false;
        return switch (command(c)) {
            case FOCUS -> false; // on whom they were told to
            case FALL_BACK -> defends(c, at);
            default -> true;
        };
    }

    /** Told to fall back, it fights only what hunts its owner or pack and has come right up to the owner. */
    static boolean defends(CreatureEntity c, LivingEntity from) {
        LivingEntity owner = c.packFight().leader();
        return owner != null && from instanceof Mob m && m.getTarget() != null && (m.getTarget() == owner || c.isAlliedTo(m.getTarget()))
                && from.distanceTo(owner) - (from.getBbWidth() + owner.getBbWidth()) / 2 <= PackPlays.DEFEND_RANGE;
    }

    /** Whether {@code s} could reach the pack's boss from where this one stands. */
    static boolean reaches(CreatureEntity c, SignatureMoves.Signature s, LivingEntity t) {
        return SignatureMoves.inRange(s, c.distanceTo(t), c.getBbWidth() / 2, t.getBbWidth() / 2) && c.getSensing().hasLineOfSight(t);
    }
}
