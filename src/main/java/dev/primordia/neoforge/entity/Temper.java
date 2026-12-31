package dev.primordia.neoforge.entity;

import dev.primordia.core.anim.Personality;
import dev.primordia.core.companion.LivedThrough;
import dev.primordia.core.companion.Nature;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** One creature's {@link Nature}, and for a companion what it has {@link LivedThrough}. Server only; clients get the temperament. */
public final class Temper {
    /** How long one hangs back from a kind that has knocked it out, ticks. */
    private static final int HANGS_BACK = 40;
    private static final int STARTLED = 40;
    /** The owner is taken to be with it, and in what happens to it, within this many blocks. */
    static final double WITH_OWNER = 24;

    private final CreatureEntity c;
    private Nature nature = new Nature(0, 0);
    private LivedThrough lived = new LivedThrough();
    @Nullable private Personality now;

    @Nullable private LivingEntity foe;
    private int foeSince;
    @Nullable private Vec3 noise;
    private int noiseUntil;

    Temper(CreatureEntity c) { this.c = c; }

    /** Its body has changed (or it has just been given one). */
    void body(CreatureProfile p) {
        nature = Nature.of(p, c.diet(), c.isAlpha(), c.getUUID().getMostSignificantBits() ^ c.getUUID().getLeastSignificantBits());
        settle();
    }

    /** For a test that needs one nature: the real one comes with the body and the creature's id. */
    public void natureForTest(Personality p) {
        nature = new Nature(p == Personality.LAZY || p == Personality.PLAYFUL ? 0.5 : -0.5, p == Personality.LAZY || p == Personality.CURIOUS ? 0.5 : -0.5);
        settle();
    }

    private void settle() {
        double shift = c.ownCompanion() ? lived.shift(nature.bold(), c.level().getGameTime()) : 0;
        now = nature.bolder(shift).temperament();
        c.showTemperament(c.groupOwner().isPresent() ? null : now);
        if (c.ownCompanion() && !c.isHeatproof() && lived.marked(LivedThrough.FIRE)) {
            c.setPathfindingMalus(PathType.DANGER_FIRE, 32);
            c.setPathfindingMalus(PathType.DAMAGE_FIRE, -1);
        }
    }

    void tick() {
        if (now != null && Ticks.every(c, 100)) settle();
        if (c.getTarget() != foe) {
            foe = c.getTarget();
            foeSince = c.tickCount;
        }
    }

    public Personality temperament() { return now == null ? Personality.CURIOUS : now; }

    // ---- what it lives through ------------------------------------------------------------------------------

    public LivedThrough lived() { return lived; }

    String save() { return lived.save(); }

    void load(String s) {
        lived = LivedThrough.load(s);
        if (now != null) settle();
    }

    /** What a mark calls that creature: its species, or an ordinary mob's type. "" for a player. */
    static String kind(@Nullable Entity e) {
        if (!(e instanceof LivingEntity) || e instanceof Player) return "";
        if (e instanceof CreatureEntity m) return m.genome().isPresent() ? Social.species(m) : "";
        return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
    }

    void knockedOut(DamageSource by) {
        if (!c.ownCompanion()) return;
        String kind = kind(by.getEntity());
        lived.knockedOut(by.is(DamageTypeTags.IS_FIRE) ? LivedThrough.FIRE : kind, c.level().getGameTime());
        settle();
    }

    /** It has beaten {@code e} with its owner there. */
    void won(LivingEntity e) {
        boolean feared = lived.marked(LivedThrough.FIRE);
        lived.won(kind(e));
        if (feared && !lived.marked(LivedThrough.FIRE) && !c.isHeatproof()) {
            c.setPathfindingMalus(PathType.DANGER_FIRE, 8);
            c.setPathfindingMalus(PathType.DAMAGE_FIRE, 16);
        }
        settle();
        if (now == Personality.PLAYFUL) c.celebrate();
    }

    boolean shyOf(@Nullable LivingEntity e) { return e != null && c.ownCompanion() && !lived.marks().isEmpty() && lived.marked(kind(e)); }

    /** Whether it still hangs back from what it is up against; never while that hunts it or its owner. */
    boolean hangsBack(@Nullable LivingEntity t) {
        return t != null && t == foe && c.tickCount - foeSince < HANGS_BACK && shyOf(t)
                && !(t instanceof Mob m && m.getTarget() != null && (m.getTarget() == c || m.getTarget() == c.getOwner()));
    }

    // ---- loud noises ----------------------------------------------------------------------------------------

    /** Something went off at {@code at}: a skittish one starts, and gets its owner between them. */
    void hears(Vec3 at) {
        if (!c.travelsWithOwner() || temperament() != Personality.SKITTISH || c.getTarget() != null || c.isDowned() || PackStalk.reads(c)) return;
        noise = at;
        noiseUntil = c.tickCount + STARTLED;
        if (c.onGround()) c.setDeltaMovement(c.getDeltaMovement().add(0, 0.25, 0));
    }

    @Nullable Vec3 noise() { return c.tickCount < noiseUntil ? noise : null; }
}
