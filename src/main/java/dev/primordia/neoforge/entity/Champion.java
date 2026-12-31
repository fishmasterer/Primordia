package dev.primordia.neoforge.entity;

import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.companion.ChampionRules;
import dev.primordia.core.companion.ChampionRules.Kind;
import dev.primordia.core.nest.RaidRoles;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.tribe.RivalCamps;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The chief of a rival tribe or city as a champion (rules in {@link ChampionRules}). It fights as a boss only from the
 * first blow it exchanges with a player's side until {@link BossRecovery} ends that fight, or its tribe or city is won.
 * Not saved: a chief loaded again waits for the next first blow.
 */
public final class Champion {
    private static final int LOOK_TICKS = 10;

    private final CreatureEntity chief;
    private Kind kind = Kind.NONE;
    /** The kin with a place in melee with it, with the game time each last used it. */
    private final Map<CreatureEntity, Long> places = new HashMap<>();
    private long rammedAt = Long.MIN_VALUE / 2;

    Champion(CreatureEntity chief) { this.chief = chief; }

    /** What it is fighting as now; {@link Kind#NONE} until the first blow. */
    public Kind kind() { return kind; }

    public boolean on() { return kind != Kind.NONE; }

    /** What it would fight as: a chief whose tribe isn't won, or whose city is making its last stand. */
    public static Kind could(CreatureEntity c) {
        if (c.level().isClientSide || c.isTame()) return Kind.NONE;
        if (RivalCamps.isChief(c)) return RivalCamps.unwonMember(c) && !RivalCamps.isFree(c) ? Kind.TRIBE : Kind.NONE;
        var bridge = dev.primordia.neoforge.voyage.PrizeCrew.captain(c);
        if (bridge.isPresent()) return bridge.get().big() ? Kind.BIG_CAPTAIN : Kind.CAPTAIN;
        return Sieges.captain(c).isPresent() ? Kind.CITY : Kind.NONE;
    }

    /** A blow passed between it and {@code by}, or a vehicle {@code by} works struck it. The first one starts the fight. */
    void blow(@Nullable LivingEntity by) {
        if (on() || by == null || !chief.isAlive()) return;
        Kind could = could(chief);
        if (could == Kind.NONE || chief.isAlliedTo(by) || RivalCamps.rivalOf(by).isPresent() || !chief.canAttack(by)) return;
        BlockPos middle = could == Kind.TRIBE ? RivalCamps.campOf(chief) : could == Kind.CITY ? Sieges.captain(chief).orElse(null)
                : dev.primordia.neoforge.voyage.PrizeCrew.captain(chief).map(dev.primordia.neoforge.voyage.PrizeCrew.Bridge::middle).orElse(null);
        if (middle == null) return;
        kind = could;
        chief.championShown(true);
        chief.bossUnstick().setLair(middle);
        chief.bossUnstick().ring().set(middle, switch (could) {
            case TRIBE -> ChampionRules.CAMP_RING;
            case CITY -> RivalCityLayout.SQUARE;
            default -> dev.primordia.core.voyage.fight.CrewPlan.BRIDGE;
        });
    }

    /** The fight is over: an ordinary chief again. */
    public void over() {
        if (!on()) return;
        kind = Kind.NONE;
        places.clear();
        chief.recovery().championOver();
        chief.phase().reset();
        chief.clearStagger();
        chief.championShown(false);
    }

    /** Every server tick. */
    void tick() {
        if (on() && Ticks.every(chief, LOOK_TICKS) && could(chief) != kind) over();
    }

    // ---- its guards -------------------------------------------------------------------------------------------

    /** Whether {@code e} is one of its own people. */
    boolean guards(@Nullable Entity e) {
        return e instanceof CreatureEntity c && c != chief && !c.isTame() && c.isAlive() && !c.isDowned() && c.groupOwner().isPresent()
                && c.groupOwner().equals(chief.groupOwner());
    }

    /** Whether {@code c} fights beside its living champion, and so takes less from each hit ({@link RaidRoles}). */
    static boolean leaderNear(CreatureEntity c) {
        return !c.isTame() && c.groupOwner().isPresent() && !c.champion().on()
                && !c.level().getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(RaidRoles.AURA_RANGE),
                b -> b.champion().on() && b.champion().guards(c) && b.distanceTo(c) <= RaidRoles.AURA_RANGE).isEmpty();
    }

    // ---- the player's kin -------------------------------------------------------------------------------------

    /** Whether one of the player's kin or pack may be in melee with it now: it takes a place if one is free. */
    boolean place(CreatureEntity kin) {
        long now = chief.level().getGameTime();
        places.entrySet().removeIf(e -> now - e.getValue() > ChampionRules.PLACE_HOLDS_TICKS || !e.getKey().isAlive() || e.getKey().isDowned()
                || e.getKey().getTarget() != chief);
        if (!places.containsKey(kin) && places.size() >= ChampionRules.KIN_PLACES) return false;
        places.put(kin, now);
        return true;
    }

    /** Whether {@code kin} has no place on {@code target}, a champion. */
    static boolean waits(CreatureEntity kin, @Nullable LivingEntity target) {
        return kin.isTame() && target instanceof CreatureEntity c && c.champion().on() && !c.champion().place(kin);
    }

    /** Whether {@code kin} is busy with one of the guards of {@code target}, a champion, and should stay on it. */
    public static boolean keepsGuardBusy(CreatureEntity kin, LivingEntity target) {
        return kin.getTarget() != null && target instanceof CreatureEntity c && c.champion().on() && c.champion().guards(kin.getTarget());
    }

    /** One of its guards for {@code kin} to go for while it has no place: whoever is on it, else the nearest. */
    @Nullable
    LivingEntity guardFor(CreatureEntity kin) {
        return chief.level().getEntitiesOfClass(CreatureEntity.class, kin.getBoundingBox().inflate(ChampionRules.HELP_RANGE), g -> guards(g) && kin.canAttack(g))
                .stream().min(Comparator.comparing((CreatureEntity g) -> g.getTarget() != kin).thenComparingDouble(kin::distanceToSqr)).orElse(null);
    }

    /** How many of the kin have a place on it (tests). */
    public int placesTaken() { return places.size(); }

    // ---- vehicles ---------------------------------------------------------------------------------------------

    /** A vehicle's shot reached it: it does no harm, but counts as a shot from afar by {@code by}, and as a first blow. */
    public void shotByVehicle(LivingEntity by) {
        chief.recovery().struckFromVehicle(by);
        if (on()) chief.brain().shotAt(by);
    }

    /** A catapult's stone came down beside it. */
    public void lobbed(LivingEntity by) {
        shotByVehicle(by);
        if (on()) chief.addStagger(chief.staggerCapacity() * ChampionRules.LOB_STAGGER);
    }

    /** A crewed ram was driven into it. Whether that shook it. */
    public boolean rammed(LivingEntity by) {
        long now = chief.level().getGameTime();
        if (now - rammedAt < ChampionRules.RAM_EVERY_TICKS) return false;
        chief.recovery().struckFromVehicle(by);
        if (!on()) return false;
        rammedAt = now;
        chief.addStagger(chief.staggerCapacity() * ChampionRules.RAM_STAGGER);
        return true;
    }

    /** Whether its charge along this heading has met the head of a ram, which stops it like a wall. */
    boolean meetsRam(double fx, double fz) {
        if (!on()) return false;
        List<VehicleEntity> met = chief.level().getEntitiesOfClass(VehicleEntity.class, chief.getBoundingBox().expandTowards(fx * 1.5, 0, fz * 1.5),
                v -> v.stats().ram() && !v.knockedOut() && v.faces(chief.position()));
        return !met.isEmpty();
    }
}
