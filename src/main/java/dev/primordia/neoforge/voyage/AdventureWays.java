package dev.primordia.neoforge.voyage;

import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.voyage.adventure.AdventurePath;
import dev.primordia.core.voyage.adventure.AdventureRules;
import dev.primordia.core.voyage.adventure.SitePieces;
import dev.primordia.core.voyage.adventure.SitePlan;
import dev.primordia.core.voyage.adventure.Way;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.Stealth;
import dev.primordia.neoforge.progress.LairSites;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.progress.Samples;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.Adventures.Live;
import dev.primordia.neoforge.voyage.Adventures.Run;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.SiteBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The three ways into an adventure's site (docs/adventures.md, "Three ways in"): who watches the front one, how a shut one is opened, what
 * a foul or a dark one does to a body that isn't built for it, and what a player learns from having gone through. The rules are in
 * {@link Way} and {@link AdventureRules}, the walls in {@link SitePieces}.
 */
final class AdventureWays {
    private AdventureWays() {}

    /** How near the site a player hears of its ways, and how near its mouths show what is in them. */
    private static final double HEARD = 48;
    /** How far from its post the front's guard goes after somebody. */
    private static final double LEASH = 18;
    private static final ResourceLocation STONE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "adventure_old_stone");

    // ---- bodies ------------------------------------------------------------------------------------------------

    /** What the ways go by, of a player or a creature. */
    static Way.Body body(LivingEntity e) {
        Genome g = e instanceof ServerPlayer p ? Forms.genome(p).orElse(null) : e instanceof CreatureEntity c ? c.genome().orElse(null) : null;
        if (g == null) return new Way.Body(Set.of(), e.getBbHeight(), Stats.BASE.jump(), Stats.BASE.attack(), e.getMaxHealth(), 2);
        var profile = StatCalculator.profile(g, PartDataLoader.INSTANCE);
        int arms = g.parts().stream().filter(x -> PartDataLoader.INSTANCE.get(x.partId()).filter(d -> d.slot().is(PartSlot.ARM)).isPresent()).mapToInt(x -> x.instances()).sum();
        var fit = Forms.fit(g);
        double jump = profile.stats().jump() + fit.jumpBonus();
        return new Way.Body(profile.abilities(), e instanceof ServerPlayer ? fit.height() : e.getBbHeight(), jump, profile.stats().attack(), profile.stats().health(), arms);
    }

    // ---- places ------------------------------------------------------------------------------------------------

    /** Which arm somebody is in. Round a ship it is the side of it they stand at. */
    static int at(Run r, SitePlan plan, boolean ship, Entity e) {
        double dx = e.getX() - r.x() - 0.5, dz = e.getZ() - r.z() - 0.5;
        return ship ? side(plan, dx, dz) : plan.at(dx, e.getY() - r.y(), dz);
    }

    /** The side of a ship somebody stands at: the way that looks most nearly their way. */
    static int side(SitePlan plan, double dx, double dz) {
        int best = 0;
        double most = -1e9;
        for (int a = 0; a < SitePlan.ARMS; a++) {
            int[] out = plan.in(a, 1, 0);
            double to = out[0] * dx + out[1] * dz;
            if (to > most) {
                most = to;
                best = a;
            }
        }
        return best;
    }

    private static Vec3 spot(Run r, int[] at) {
        return new Vec3(r.x() + at[0] + 0.5, r.y(), r.z() + at[1] + 0.5);
    }

    /** Where a way begins: its mouth, or the place by a ship's hull. */
    static Vec3 mouth(Run r, SitePlan plan, boolean ship, @Nullable Entity hull, int arm) {
        return spot(r, ship ? plan.in(arm, 2 + (int) Math.ceil(hull == null ? 5 : hull.getBbWidth() / 2), 0) : plan.in(arm, SitePlan.MOUTH, 0));
    }

    /** Where what comes for a party gets in: by the front. */
    static Vec3 front(Run r, SitePlan plan, int n) {
        return spot(r, plan.in(0, 13 + n / 3, n % 3 * 2 - 2));
    }

    static Vec3 back(Run r, SitePlan plan) {
        int[] out = plan.in(0, -3, 0);
        return spot(r, out);
    }

    static Vec3 hollow(Run r, SitePlan plan, int n) {
        return spot(r, plan.hollow(n));
    }

    static boolean open(Run r, int arm) {
        return (r.open() >> arm & 1) != 0;
    }

    // ---- once a second -----------------------------------------------------------------------------------------

    /** One second of the ways into a site that stands. Returns the run with what has been opened. */
    static Run second(PlanetLevel level, Run r, SitePlan plan, Live l, boolean ship, List<ServerPlayer> here) {
        Entity hull = ship && l.wreck != null ? level.getEntity(l.wreck) : null;
        if (ship ? hull == null : !r.raised()) return r;
        Vec3 middle = new Vec3(r.x() + 0.5, r.y(), r.z() + 0.5);
        List<ServerPlayer> near = here.stream().filter(p -> p.isAlive() && p.position().distanceTo(middle) < HEARD).toList();
        if (near.isEmpty()) return r;
        for (ServerPlayer p : near) if (l.heard.add(p.getUUID())) tell(p, plan);
        for (int arm = 0; arm < SitePlan.ARMS; arm++) if (!open(r, arm)) hint(level, plan.ways().get(arm), mouth(r, plan, ship, hull, arm), ship);
        r = guard(level, r, plan, l, ship, hull, near);
        for (int arm = 1; arm < SitePlan.ARMS; arm++) if (!open(r, arm)) r = shut(level, r, plan, l, ship, hull, near, arm);
        if (!ship) for (ServerPlayer p : near) pass(r, plan, l, p);
        return r;
    }

    /** Names the three ways, and which of them this body is made for. */
    private static void tell(ServerPlayer p, SitePlan plan) {
        Way.Body b = body(p);
        List<Component> names = new ArrayList<>();
        for (SitePlan.Piece w : plan.ways()) {
            Component name = name(w);
            names.add(w.way() != Way.GUARDED && w.easy(b) ? Notify.text("voyage.adventure.suits", name) : name);
        }
        Notify.chat(p, Notify.Tone.HINT, "voyage.adventure.ways", names.toArray());
    }

    static Component name(SitePlan.Piece w) {
        return Notify.text("voyage.adventure.way." + w.way().id + (w.way() == Way.FOUL ? "." + Way.air(w.piece()).id : ""));
    }

    /** What can be seen of a shut way from outside. */
    private static void hint(PlanetLevel level, SitePlan.Piece w, Vec3 at, boolean ship) {
        ParticleOptions what = switch (w.way()) {
            case FLOODED -> ParticleTypes.FALLING_WATER;
            case GAP -> ParticleTypes.END_ROD;
            case CRAWL -> new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.COARSE_DIRT.defaultBlockState());
            case DARK -> ParticleTypes.LARGE_SMOKE;
            case FOUL -> switch (Way.air(w.piece())) {
                case HEAT -> ParticleTypes.FLAME;
                case COLD -> ParticleTypes.SNOWFLAKE;
                default -> ParticleTypes.WARPED_SPORE;
            };
            case DOOR -> new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.GRAVEL.defaultBlockState());
            case GUARDED -> null;
        };
        if (what != null) level.sendParticles(what, at.x, at.y + (w.way() == Way.GAP ? 7 : ship ? 1.5 : 2.6), at.z, 6, 0.9, w.way() == Way.GAP ? 1.5 : 0.2, 0.9, 0.01);
    }

    /** One second at a way that is shut: pushing, a friend going round, work from the inside, and what it does to who is in it. */
    private static Run shut(PlanetLevel level, Run r, SitePlan plan, Live l, boolean ship, @Nullable Entity hull, List<ServerPlayer> near, int arm) {
        SitePlan.Piece w = plan.ways().get(arm);
        Vec3 mouth = mouth(r, plan, ship, hull, arm), inner = spot(r, plan.in(arm, SitePlan.HEART - 1, 0)), door = ship ? mouth : spot(r, plan.in(arm, 13, 0));
        List<ServerPlayer> by = new ArrayList<>();
        List<Way.Body> push = new ArrayList<>();
        for (ServerPlayer p : near) {
            boolean in = ship ? p.position().distanceTo(mouth) < 5 : at(r, plan, false, p) == arm;
            if (in) {
                Way.Body b = body(p);
                if (l.told.add(p.getUUID() + "|" + arm)) Notify.bar(p, Notify.Tone.HINT, "voyage.adventure.hint." + (w.easy(b) ? "easy." : "") + w.way().id);
                if (!ship && !w.easy(b)) suffer(p, w);
                if (p.isShiftKeyDown() && (w.way() == Way.DOOR || ship) && p.position().distanceTo(door) < 5) {
                    by.add(p);
                    push.add(b);
                }
            }
            // From inside there is always a bar to lift, a sluice to turn or a stone to knock out.
            if (!ship && p.isShiftKeyDown() && at(r, plan, false, p) == SitePlan.INSIDE && p.position().distanceTo(inner) < 2.5) {
                if (l.work(p, "way" + arm)) return open(level, r, plan, arm, List.of(p), "voyage.adventure.opened.inside", Notify.text("voyage.adventure.somebody"));
            } else if (!ship) l.rest(p, "way" + arm);
            else if (!in) l.rest(p, "way" + arm);
        }
        if (!push.isEmpty()) {
            for (CreatureEntity c : friends(level, near, door, 6)) push.add(body(c));
            double left = AdventureRules.pushed(l.weight[arm], push);
            l.weight[arm] = left;
            level.playSound(null, BlockPos.containing(door), SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.5f, 0.5f);
            if (left <= 0) return open(level, r, plan, arm, by, "voyage.adventure.opened.pushed", by.getFirst().getDisplayName());
            for (ServerPlayer p : by) Notify.bar(p, Notify.Tone.HINT, "voyage.adventure.pushing", (int) Math.round(100 * (1 - left / Way.DOOR_WEIGHT)));
        }
        // A friend whose body it suits goes in, and opens it for the rest.
        CreatureEntity friend = w.way() == Way.DOOR ? null : friends(level, near, mouth, AdventureRules.FRIEND_NEAR).stream().filter(c -> w.easy(body(c))).findFirst().orElse(null);
        if (friend == null || near.stream().noneMatch(p -> p.position().distanceTo(mouth) < AdventureRules.FRIEND_NEAR)) l.friend[arm] = 0;
        else {
            friend.getNavigation().moveTo(mouth.x, mouth.y, mouth.z, 1.2);
            if (++l.friend[arm] >= AdventureRules.FRIEND_OPENS) return open(level, r, plan, arm, List.of(), "voyage.adventure.opened.friend", friend.getDisplayName());
        }
        return r;
    }

    /** The party's own creatures near a place: pack members, kin and heroes. */
    private static List<CreatureEntity> friends(PlanetLevel level, List<ServerPlayer> near, Vec3 at, double range) {
        return level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(range), c -> c.isAlive() && !c.isDowned() && near.stream().anyMatch(c::isOwnedBy));
    }

    /** What a way does to a body it isn't made for. */
    private static void suffer(ServerPlayer p, SitePlan.Piece w) {
        if (w.way() == Way.DARK) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, true, false));
        if (w.way() != Way.FOUL) return;
        Hazard air = Way.air(w.piece());
        var from = p.serverLevel().damageSources();
        if (air == Hazard.COLD) p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 0, true, false));
        if (p.tickCount / 20 % 2 == 0) p.hurt(air == Hazard.HEAT ? from.hotFloor() : air == Hazard.COLD ? from.freeze() : from.drown(), 1);
    }

    /** Opens a way for everybody, for as long as the site stands. */
    private static Run open(PlanetLevel level, Run r, SitePlan plan, int arm, List<ServerPlayer> by, String how, Component who) {
        Vec3 mouth = spot(r, plan.in(arm, 12, 0));
        var d = Adventures.Data.get(level.getServer());
        SiteBuilder.Undo u = d.get().ground().get(r.site());
        if (u != null) {
            SiteBuilder.Undo now = SiteBuilder.change(level, u, SitePieces.opened(plan, arm), r.x(), r.y(), r.z());
            d.update(b -> b.ground(r.site(), now));
        }
        level.playSound(null, BlockPos.containing(mouth), SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 1.2f, 0.5f);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, mouth.x, mouth.y + 1, mouth.z, 20, 2, 1, 2, 0.02);
        for (ServerPlayer p : by) used(p, plan.ways().get(arm));
        for (ServerPlayer p : level.players()) if (p.position().distanceTo(mouth) < HEARD) Notify.chat(p, Notify.Tone.NEWS, how, who, name(plan.ways().get(arm)));
        return r.opened(arm);
    }

    /** Notices who comes into the heart, and by which way. One that stands open teaches nothing. */
    private static void pass(Run r, SitePlan plan, Live l, ServerPlayer p) {
        int at = at(r, plan, false, p);
        if (at == SitePlan.OUTSIDE) l.last.remove(p.getUUID());
        else if (at >= 0 && (at == 0 || !open(r, at))) l.last.put(p.getUUID(), at);
        else if (at >= 0) l.last.remove(p.getUUID());
        else {
            Integer by = l.last.remove(p.getUUID());
            if (by != null) used(p, plan.ways().get(by));
        }
    }

    /** A player went through a kind of way: the first time pays, and the journal keeps count. */
    static void used(ServerPlayer p, SitePlan.Piece w) {
        var d = Adventures.Data.get(p.server);
        boolean first = d.get().learned(p.getUUID()).ways().getOrDefault(w.way().id, 0) == 0;
        d.update(b -> b.learned(p.getUUID(), b.learned(p.getUUID()).way(w.way().id)));
        if (!first) return;
        Progression.giveDna(p, AdventureRules.WAY_DNA, "a new way into a ruin");
        Notify.chat(p, Notify.Tone.NEWS, "voyage.adventure.first_way", name(w), AdventureRules.WAY_DNA);
    }

    // ---- the front's guard -------------------------------------------------------------------------------------

    /** One of the planet's hunters keeps the front. It can be fought, won over, knocked out or slipped past. */
    private static Run guard(PlanetLevel level, Run r, SitePlan plan, Live l, boolean ship, @Nullable Entity hull, List<ServerPlayer> near) {
        if (open(r, 0)) return r;
        Vec3 post = ship ? mouth(r, plan, true, hull, 0) : spot(r, plan.in(0, 10, 0));
        CreatureEntity c = l.guard != null && level.getEntity(l.guard) instanceof CreatureEntity x ? x : null;
        AdventurePath how = null;
        if (l.guard != null && (l.guardFell || c != null && !c.isAlive())) how = AdventurePath.RED;
        else if (c != null && c.isKnockedOut()) how = AdventurePath.BLUE;
        else if (c != null ? calm(c, near) : l.guard != null && l.guardWooed) how = AdventurePath.GREEN;
        if (how != null) {
            if (c != null && c.isAlive()) c.getPersistentData().remove(Adventures.OF); // it may live, and is nobody's to put away
            l.guard = null;
            for (ServerPlayer p : near) if (p.position().distanceTo(post) < 24) {
                path(p, how);
                Notify.chat(p, Notify.Tone.NEWS, "voyage.adventure.guard." + how.id);
            }
            return r.opened(0);
        }
        if (c == null) {
            c = Adventures.make(level, level, Finds.guardianDesign(level, r.serial()), post, r);
            LairSites.settle(level, c, BlockPos.containing(post), BlockPos.containing(post));
            level.addFreshEntity(c);
            l.guard = c.getUUID();
            l.guardFell = l.guardWooed = false;
            return r;
        }
        l.guardWooed = c.impress().active();
        watch(c, post, near);
        return r;
    }

    /** Whether a creature has been won over by one of these, even if their pack was full. */
    static boolean calm(CreatureEntity c, List<ServerPlayer> by) {
        return c.isTame() || by.stream().anyMatch(p -> c.wasImpressedBy(p.getUUID()));
    }

    /** Whether somebody is trying to win this creature over, and nobody has hit it of late: it leaves them be. */
    static boolean courted(CreatureEntity c, List<ServerPlayer> by) {
        boolean hit = c.getLastHurtByMob() != null && c.tickCount - c.getLastHurtByMobTimestamp() < 200;
        return !hit && (c.impress().active() || by.stream().anyMatch(p -> Social.inStance(p) && p.distanceTo(c) < 12));
    }

    /** Whether a creature that is looking out sees somebody: less of who keeps low, and hardly who has faded. */
    static boolean sees(CreatureEntity c, LivingEntity who) {
        if (!who.isAlive() || who instanceof ServerPlayer p && (p.isCreative() || p.isSpectator())) return false;
        boolean hidden = who instanceof ServerPlayer p && Stealth.isHidden(p);
        double height = who instanceof ServerPlayer p ? Forms.genome(p).map(g -> Forms.fit(g).height()).orElse(1.8) : who.getBbHeight();
        return c.distanceTo(who) <= AdventureRules.notices(who.isShiftKeyDown(), hidden, height) && c.hasLineOfSight(who);
    }

    private static void watch(CreatureEntity c, Vec3 post, List<ServerPlayer> near) {
        if (courted(c, near)) {
            c.setTarget(null);
            return;
        }
        double off = c.position().distanceTo(post);
        if (c.getTarget() != null && off > LEASH) c.setTarget(null);
        if (c.getTarget() == null && off <= LEASH) for (ServerPlayer p : near) if (sees(c, p)) {
            c.setTarget(p);
            return;
        }
        if (c.getTarget() == null && off > 3) c.getNavigation().moveTo(post.x, post.y, post.z, 1);
    }

    /** Whether the ship's Bay door can be used now: not under the eyes of who watches it. Says so if not. */
    static boolean mayBoard(ServerPlayer p, Run r, SitePlan plan, Live l, Entity hull) {
        int arm = side(plan, p.getX() - hull.getX(), p.getZ() - hull.getZ());
        SitePlan.Piece w = plan.ways().get(arm);
        if (arm == 0) {
            boolean watched = !open(r, 0) && l.guard != null && p.serverLevel().getEntity(l.guard) instanceof CreatureEntity c && c.isAlive() && c.getTarget() == p;
            if (watched) Notify.bar(p, Notify.Tone.NOTE, "voyage.adventure.watched");
            else used(p, w);
            return !watched;
        }
        if (open(r, arm)) return true;
        // A heavy hatch has to be moved first, however strong the arm.
        if (w.way() != Way.DOOR && w.easy(body(p))) {
            used(p, w);
            return true;
        }
        Notify.bar(p, Notify.Tone.HINT, "voyage.adventure.hint.ship." + w.way().id);
        return false;
    }

    // ---- what is learnt ----------------------------------------------------------------------------------------

    static void path(ServerPlayer p, AdventurePath how) {
        Adventures.Data.get(p.server).update(b -> b.learned(p.getUUID(), b.learned(p.getUUID()).path(how.id)));
    }

    /** A step towards a part the planet's hunter wears: one already begun if it wears that, else the rarest the player hasn't got. */
    static void step(ServerPlayer p, PlanetLevel level, int serial) {
        Genome beast = Finds.guardianDesign(level, serial);
        if (beast != null) step(p, beast, "voyage.adventure.part");
    }

    /** The part of a body that somebody would learn next from it, or null if there is nothing in it for them. */
    @Nullable
    static String next(ServerPlayer p, Genome beast) {
        if (!Forms.isEvolved(p)) return null;
        var have = Evolution.get(p).unlockedParts();
        Map<String, Integer> begun = Adventures.Data.get(p.server).get().learned(p.getUUID()).parts();
        return beast.parts().stream().map(x -> PartTiers.baseOf(x.partId())).distinct().filter(id -> !have.contains(id) && PartTiers.worthFinding(id, have, PartDataLoader.INSTANCE))
                .filter(id -> !dev.primordia.core.progress.MobParts.isMobs(id, PartDataLoader.INSTANCE) && !dev.primordia.core.look.ApexLook.is(id))
                .max(java.util.Comparator.comparingInt((String id) -> begun.getOrDefault(id, 0)).thenComparing(id -> PartDataLoader.INSTANCE.get(id).filter(SurveyRules::apexOnly).isPresent())
                        .thenComparingInt(id -> PartDataLoader.INSTANCE.get(id).map(x -> x.cost()).orElse(0)).thenComparing(id -> id)).orElse(null);
    }

    /** One step towards {@link #next}; {@code says} is the line that tells of it. */
    static void step(ServerPlayer p, Genome beast, String says) {
        String part = next(p, beast);
        if (part != null) stepTo(p, part, says);
    }

    /** One step towards a part the player lacks. */
    static void stepTo(ServerPlayer p, String part, String says) {
        var d = Adventures.Data.get(p.server);
        int now = AdventureRules.step(d.get().learned(p.getUUID()).parts().getOrDefault(part, 0));
        d.update(b -> b.learned(p.getUUID(), b.learned(p.getUUID()).part(part, now >= AdventureRules.PART_STEPS ? 0 : now)));
        if (now >= AdventureRules.PART_STEPS) Samples.give(p, part, null);
        else Notify.chat(p, Notify.Tone.NEWS, says, Progression.prettyPart(part), now, AdventureRules.PART_STEPS);
    }

    // ---- old stone ---------------------------------------------------------------------------------------------

    /** The walls of a site are slow to break, so that going round is quicker than going through. */
    static void stone(ServerPlayer p, boolean near) {
        var speed = p.getAttribute(Attributes.BLOCK_BREAK_SPEED);
        if (speed == null || speed.hasModifier(STONE) == near) return;
        if (near) speed.addTransientModifier(new AttributeModifier(STONE, AdventureRules.OLD_STONE, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else speed.removeModifier(STONE);
    }

    static void chime(ServerPlayer p) {
        p.playNotifySound(PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.4f, 1.3f);
    }
}
