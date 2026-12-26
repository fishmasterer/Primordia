package dev.primordia.neoforge.wild.events;

import dev.primordia.core.wild.events.EventCreatureRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.VisitorShips;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Visitors (the decomp's UFO abduction). A ship comes in low over a herd near a player, lights a beam, lifts one
 * grown wild creature and leaves upward while the herd scatters. It ignores players and can't be hurt; striking it
 * makes it leave early without its catch, which floats down unharmed, and the species remembers who stood up for it.
 * It is the Lift beam's scene with nobody at the helm.
 */
final class VisitorsScene implements Scene {
    /** Players who drove the ship off a species' member today, by the world day. */
    private static final ServerScoped<Map<String, Long>> DEFENDED = ServerScoped.of(HashMap::new); // memory-only: at worst a restart pays one more

    /** The advancement for driving the ship off in a creature's body. */
    static final String DRIVEN_OFF = "discover/ship_driven_off";

    static final int BEAM_TICKS = 100, RISE_TICKS = 240;
    static final double RISE = 0.06;

    @Nullable private CreatureEntity target;
    @Nullable private VisitorShips.VisitorShip ship;
    private boolean lifted, leaving, lifting;

    @Override
    public String prepare(ServerLevel level, ServerPlayer anchor, List<ServerPlayer> around) {
        int r = EventCreatureRules.HERD_RANGE;
        // The species walking in the players' packs: the Visitors take their wild kin first, as in Spore.
        java.util.Set<String> packKin = new java.util.HashSet<>();
        for (ServerPlayer p : around)
            for (CreatureEntity mate : level.getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(32), m -> m.isOwnedBy(p)))
                packKin.add(dev.primordia.neoforge.social.Social.species(mate));
        packKin.remove("");
        List<EventCreatureRules.Candidate<CreatureEntity>> found = new java.util.ArrayList<>();
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, anchor.getBoundingBox().inflate(r, 16, r), VisitorsScene::mayLift)) {
            if (!level.canSeeSky(c.blockPosition().above((int) Math.ceil(c.getBbHeight())))) continue;
            found.add(new EventCreatureRules.Candidate<>(c, c.distanceTo(anchor), packKin.contains(dev.primordia.neoforge.social.Social.species(c))));
        }
        target = EventCreatureRules.visitorsPick(found);
        return target == null ? "no herd under the open sky" : null;
    }

    /** A grown wild creature of a herd: never young, an alpha, a boss, a pack or Nest creature, a tribe member or a raider. */
    static boolean mayLift(CreatureEntity c) {
        if (!c.isAlive() || WildEventDirector.isEventCreature(c) || c.getTags().contains(dev.primordia.neoforge.nest.Raids.RAIDER_TAG)
                || c.getPersistentData().contains("PrimordiaWarParty") || dev.primordia.neoforge.tribe.NightProwlers.isProwler(c)) return false;
        return EventCreatureRules.mayLift(!c.isBaby(), c.isAlpha(), c.isApex() || c.isGiant(), c.isTame() || c.getOwnerUUID() != null,
                c.groupOwner().isPresent(), false);
    }

    /** For the game test: come for {@code c}. */
    void preset(CreatureEntity c) {
        target = c;
    }

    private Vec3 hover() {
        return target.position().add(0, EventCreatureRules.HOVER + target.getBbHeight(), 0);
    }

    @Override
    public void leadIn(WildEventDirector.Live live, int left) {
        ServerLevel level = live.level;
        if (target == null || !target.isAlive()) return;
        if (ship == null && !arrive(live, left <= 20)) return;
        // In low and slow: it arrives over the herd as the lead-in ends.
        Vec3 to = hover();
        double dist = ship.position().distanceTo(to);
        ship.flyTo(to, Math.max(0.15, dist / Math.max(1, left)));
        if (left % 40 == 0) level.playSound(null, ship.blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.AMBIENT, 3.0f, 0.6f);
    }

    /** The ship comes into the world: far off and high, or overhead already when the lead-in was cut short (a test). */
    private boolean arrive(WildEventDirector.Live live, boolean overhead) {
        ServerLevel level = live.level;
        ship = VisitorShips.VISITOR_SHIP.get().create(level);
        if (ship == null) return false;
        ship.dressUp();
        Vec3 from = overhead ? hover() : hover().add(48, 24, 32);
        ship.moveTo(from.x, Math.min(from.y, level.getMaxBuildHeight() - 4), from.z, 0, 0);
        ship.onStruck(p -> struck(live, p));
        live.own(ship);
        level.addFreshEntity(ship);
        level.playSound(null, target.blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.AMBIENT, 3.0f, 0.5f);
        return true;
    }

    @Override
    public boolean begin(WildEventDirector.Live live) {
        if (ship == null && target != null && target.isAlive()) arrive(live, true);
        if (ship == null || target == null || !target.isAlive() || !mayLift(target)) return false;
        live.level.playSound(null, ship.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.AMBIENT, 3.0f, 0.8f);
        return true;
    }

    @Override
    public boolean tick(WildEventDirector.Live live) {
        ServerLevel level = live.level;
        if (ship == null || ship.isRemoved()) return false;
        long age = live.age();
        if (leaving) {
            ship.flyTo(ship.position().add(0, 40, 0), 0.8);
            if (ship.getY() >= level.getMaxBuildHeight() - 8 || age > EventCreatureRules.VISIT_SECONDS * 20) {
                ship.discard();
                return false;
            }
            return true;
        }
        if (target == null || !target.isAlive() || target.isRemoved()) {
            leaving = true;
            return true;
        }
        if (!lifting) ship.flyTo(hover(), 0.2);
        // The beam: a column of light from the ship down to its catch.
        if (age % 2 == 0) {
            for (int i = 0; i < 10; i++) {
                Vec3 at = ship.position().lerp(target.position(), i / 10.0);
                level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 1, 0.25, 0.1, 0.25, 0);
            }
        }
        if (age == BEAM_TICKS / 2) dev.primordia.neoforge.wild.FoodChains.alarm(target, ship); // the herd scatters
        if (age >= BEAM_TICKS) {
            if (!lifting) {
                lifting = true;
                target.setNoAi(true);
                target.setNoGravity(true);
                level.playSound(null, target.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.AMBIENT, 2.0f, 1.2f);
            }
            // Held by the beam it has no will of its own (no AI, no gravity), so the beam moves it itself.
            Vec3 pull = ship.position().subtract(target.position());
            target.setPos(target.getX() + pull.x * 0.08, target.getY() + RISE, target.getZ() + pull.z * 0.08);
            if (target.getY() >= ship.getY() - 1.5) {
                level.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY(), target.getZ(), 20, 0.4, 0.4, 0.4, 0.05);
                lifted = true;
                taken(live, target);
                target.discard(); // the herd's cap simply refills
                target = null;
                leaving = true;
            }
        }
        return true;
    }

    /** Kept for brief F's zoo catalogue, where the creature turns up as "taken by Visitors". */
    private static void taken(WildEventDirector.Live live, CreatureEntity c) {
        var body = c.genome().orElse(null);
        if (body == null) return;
        String name = body.name() == null || body.name().isBlank() ? c.getName().getString() : body.name();
        var t = new dev.primordia.core.wild.events.EventLedger.Taken(dev.primordia.neoforge.social.Social.species(c), name, body,
                WorldClock.day(live.level.getServer()), live.level.dimension().location().toString(), c.getBlockX(), c.getBlockZ());
        WildEventData.get(live.level.getServer()).update(l -> l.withTaken(t));
    }

    /** Struck: it lets go and leaves early, and the species remembers who stood up for its member. */
    private void struck(WildEventDirector.Live live, Player p) {
        if (leaving || !(p instanceof ServerPlayer sp)) return;
        live.takers.add(sp.getUUID());
        CreatureEntity c = target;
        letGo();
        leaving = true;
        live.level.playSound(null, ship.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.AMBIENT, 3.0f, 0.8f);
        if (c != null) {
            String species = dev.primordia.neoforge.social.Social.species(c);
            long day = WorldClock.day(sp.server);
            Long last = DEFENDED.get().put(sp.getUUID() + "|" + species, day);
            if (last == null || last != day) dev.primordia.neoforge.faction.Relations.changeStanding(sp, species, EventCreatureRules.DEFENDED_STANDING);
            if (dev.primordia.neoforge.form.Forms.isEvolved(sp)) dev.primordia.neoforge.stage.Transitions.award(sp, DRIVEN_OFF);
            for (ServerPlayer o : live.audience()) Notify.news(o, Notify.Tone.NEWS, "wild_events.visitors.driven_off", sp.getDisplayName());
        }
    }

    /** The catch drops, unharmed: it floats down. */
    private void letGo() {
        if (target == null) return;
        target.setNoAi(false);
        target.setNoGravity(false);
        target.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, false, false));
        target = null;
    }

    @Override
    public void end(WildEventDirector.Live live) {
        letGo();
        if (lifted) for (ServerPlayer o : live.audience()) Notify.bar(o, Notify.Tone.NOTE, "wild_events.visitors.gone");
    }

    boolean lifted() { return lifted; }

    @Nullable
    CreatureEntity target() { return target; }

    @Nullable
    VisitorShips.VisitorShip ship() { return ship; }
}
