package dev.primordia.neoforge.home;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.home.HomeFindShapes;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.core.home.HomeFinds.Kind;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.wild.events.EventCreatureRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.job.Jobs;
import dev.primordia.neoforge.progress.LoopGoals;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.MobSpawnType;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The empty nest: a herd nest gone cold. A player who Calls within six blocks of it brings a straggler in twenty
 * seconds later, with two to four hunters on its heels ten seconds after that. It is held when the hunters are
 * beaten or fed, or the straggler has lived a minute; then it joins the caller's pack, or goes to their Nest. If it
 * falls, the nest is quiet until the next dawn.
 */
public final class HomeNests {
    private HomeNests() {}

    /** Where a find's cold nest is. */
    static BlockPos nest(HomeFindsWorld.Placed f) {
        for (HomeFindsWorld.At a : HomeFindsWorld.works(f)) if (a.work().look() == HomeFindShapes.Look.NEST) return a.pos();
        return f.centre();
    }

    /** A player used Call. Called from {@link dev.primordia.neoforge.social.Social#useDisplay}. */
    static void called(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        for (HomeFindsWorld.Placed f : HomeFindsWorld.near(level, p.getBlockX(), p.getBlockZ(), HomeFinds.CALL_RANGE)) {
            if (f.kind() != Kind.EMPTY_NEST) continue;
            BlockPos at = nest(f);
            if (p.distanceToSqr(at.getX() + 0.5, at.getY(), at.getZ() + 0.5) > HomeFinds.CALL_RANGE * HomeFinds.CALL_RANGE) continue;
            if (HomeFinds.has(HomeFindWork.bits(p, f.key()), HomeFinds.SETTLED_BIT)) {
                Notify.bar(p, Notify.Tone.NOTE, "home_finds.nest.held");
                return;
            }
            if (HomeFindWork.live().containsKey(f.key())) return;
            if (HomeFindWork.data(p.server).get().find(f.key()).quiet() == WorldClock.day(p.server)) {
                Notify.bar(p, Notify.Tone.NOTE, "home_finds.nest.quiet");
                return;
            }
            start(p, level, f);
            return;
        }
    }

    static HomeFindWork.Encounter start(ServerPlayer p, ServerLevel level, HomeFindsWorld.Placed f) {
        HomeFindWork.Encounter e = new HomeFindWork.Encounter(f.key(), Kind.EMPTY_NEST, level, nest(f));
        e.caller = p.getUUID();
        e.takers.add(p.getUUID());
        e.stragglerBody = straggler(p, level, f);
        HomeFindWork.remember(e);
        Notify.bar(p, Notify.Tone.HINT, "home_finds.nest.answered");
        return e;
    }

    /** The species that comes: a biome species good at the role the caller's pack has fewest of. */
    static Genome straggler(ServerPlayer p, ServerLevel level, HomeFindsWorld.Placed f) {
        Map<String, Integer> have = new HashMap<>();
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(64),
                c -> c.isAlive() && c.isTame() && c.isOwnedBy(p) && c.order().inPack()))
            c.genome().ifPresent(g -> Jobs.rate(g).forEach((role, r) -> { if (r.pips() >= HomeFinds.STRAGGLER_PIPS) have.merge(role, 1, Integer::sum); }));
        String role = HomeFinds.scarceRole(NestRoles.ALL, have);
        List<Genome> bodies = new ArrayList<>();
        List<Integer> pips = new ArrayList<>();
        for (int slot = 0; slot < WildSpawns.SPECIES_PER_BIOME; slot++) {
            Genome g = WildSpawns.designForSlot(level, nest(f), f.seed(), slot, false);
            bodies.add(g);
            var r = Jobs.rate(g).get(role);
            pips.add(r == null ? 0 : r.pips());
        }
        boolean first = !HomeFinds.has(HomeFindWork.bits(p, HomeFindWork.NESTS), HomeFinds.SHARE_BIT);
        int pick = HomeFinds.straggler(pips, first ? HomeFinds.FIRST_PIPS : HomeFinds.STRAGGLER_PIPS, HomeFinds.shareSeed(level.getSeed(), f.key(), p.getUUID()));
        return bodies.get(pick);
    }

    static void tick(HomeFindWork.Encounter e) {
        ServerLevel level = e.level;
        ServerPlayer caller = e.caller == null ? null : level.getServer().getPlayerList().getPlayer(e.caller);
        BlockPos at = e.centre;
        if (caller == null || caller.level() != level || caller.distanceToSqr(at.getX(), at.getY(), at.getZ()) > 48 * 48) {
            HomeFindWork.ended(e);
            return;
        }
        long age = level.getGameTime() - e.started;
        if (e.phase == 0 && age >= HomeFinds.COMES) {
            comes(e, caller);
            e.phase = 1;
        }
        if (e.phase >= 1 && (e.straggler == null || !e.straggler.isAlive() || e.straggler.isRemoved())) {
            fell(e);
            return;
        }
        if (e.phase == 1 && age >= HomeFinds.COMES + HomeFinds.HUNTERS) {
            hunters(e, caller);
            e.phase = 2;
            e.huntersAt = level.getGameTime();
        }
        if (e.phase == 2) {
            e.guards.removeIf(c -> !c.isAlive() || c.isRemoved() || c.isDowned());
            if (e.guards.isEmpty() || level.getGameTime() - e.huntersAt >= HomeFinds.HOLD) {
                held(e, caller);
                return;
            }
            for (CreatureEntity h : e.guards)
                if (!(h.getTarget() instanceof ServerPlayer t && e.takers.contains(t.getUUID()))) h.setTarget(e.straggler);
        }
        CreatureEntity s = e.straggler;
        if (s != null && s.distanceToSqr(at.getX() + 0.5, at.getY(), at.getZ() + 0.5) > 9) s.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 1.1);
    }

    /** The straggler comes in from fourteen blocks out. */
    static void comes(HomeFindWork.Encounter e, ServerPlayer caller) {
        ServerLevel level = e.level;
        double a = level.random.nextDouble() * Math.PI * 2;
        BlockPos spot = HomeFindWork.ground(level, e.centre.getX() + (int) Math.round(Math.cos(a) * 14), e.centre.getZ() + (int) Math.round(Math.sin(a) * 14));
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null || e.stragglerBody == null) return;
        c.setGenome(e.stragglerBody);
        c.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, level.random.nextFloat() * 360, 0);
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.EVENT, null);
        c.getPersistentData().putString(HomeFindWork.GUARD, e.key);
        c.setPersistenceRequired();
        e.straggler = c;
        level.addFreshEntity(c);
        Notify.bar(caller, Notify.Tone.HINT, "home_finds.nest.comes", c.getName().getString());
    }

    /** Two to four hunters in a pincer, as the creature attack sends them; none of a species the caller is Allied with. */
    static void hunters(HomeFindWork.Encounter e, ServerPlayer caller) {
        ServerLevel level = e.level;
        Genome body = WildSpawns.designForEvent(level, e.centre, "runner", "home_nest|" + e.key, false);
        String species = body.id().toString();
        if (LoopGoals.bond(caller, species) != CreatureGoals.Bond.NONE || Relations.band(caller, species) == Reputation.Band.ALLIED) {
            Notify.bar(caller, Notify.Tone.NOTE, "home_finds.nest.no_hunters", body.name());
            return;
        }
        List<Double> mights = new ArrayList<>();
        for (ServerPlayer p : level.players())
            if (e.takers.contains(p.getUUID()) || p.distanceToSqr(e.centre.getX(), e.centre.getY(), e.centre.getZ()) <= HomeFinds.WAKE * HomeFinds.WAKE) mights.add(HomeFindWork.might(p));
        int n = EventCreatureRules.attackPack(Math.max(1, mights.size()), level.random.nextDouble());
        double might = EventCreatureRules.attackMight(HomeFindWork.might(caller), mights);
        double a = level.random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < n; i++) {
            double side = a + (i % 2 == 0 ? 0 : Math.PI);
            BlockPos spot = HomeFindWork.ground(level, e.centre.getX() + (int) Math.round(Math.cos(side) * 18) + i / 2, e.centre.getZ() + (int) Math.round(Math.sin(side) * 18));
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.setGenome(body);
            c.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, level.random.nextFloat() * 360, 0);
            c.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.EVENT, null);
            HomeFindWork.toughen(c, HomeFindWork.strength(might, c));
            e.own(c);
            level.addFreshEntity(c);
            c.setTarget(e.straggler);
        }
        level.playSound(null, e.centre, SoundEvents.WOLF_HOWL, SoundSource.HOSTILE, 3.0f, 0.7f);
    }

    /** Held: each taker who hadn't held it is paid, and the straggler joins the caller (and one like it each other taker). */
    static void held(HomeFindWork.Encounter e, ServerPlayer caller) {
        ServerLevel level = e.level;
        boolean first = true;
        for (ServerPlayer p : level.players()) {
            if (!e.takers.contains(p.getUUID()) || p.distanceToSqr(e.centre.getX(), e.centre.getY(), e.centre.getZ()) > HomeFinds.WAKE * HomeFinds.WAKE) continue;
            if (HomeFinds.has(HomeFindWork.bits(p, e.key), HomeFinds.SETTLED_BIT)) continue;
            HomeFindWork.mark(p, e.key, HomeFinds.SETTLED_BIT | HomeFinds.SHARE_BIT);
            HomeFindWork.mark(p, HomeFindWork.NESTS, HomeFinds.SHARE_BIT);
            Progression.giveDna(p, HomeFinds.NEST_HELD, "held an empty nest");
            CreatureEntity c = p == caller && e.straggler != null ? e.straggler : copy(e, p);
            if (c != null) HomeFindWork.toNest(p, c);
            first = false;
        }
        if (first) Notify.bar(caller, Notify.Tone.NOTE, "home_finds.nest.held");
        for (CreatureEntity h : e.guards) h.setTarget(null);
        HomeFindWork.ended(e);
    }

    @Nullable
    private static CreatureEntity copy(HomeFindWork.Encounter e, ServerPlayer p) {
        if (e.stragglerBody == null) return null;
        CreatureEntity c = Primordia.CREATURE.get().create(e.level);
        if (c == null) return null;
        c.setGenome(e.stragglerBody);
        c.moveTo(e.centre.getX() + 0.5, e.centre.getY(), e.centre.getZ() + 0.5, 0, 0);
        c.finalizeSpawn(e.level, e.level.getCurrentDifficultyAt(e.centre), MobSpawnType.EVENT, null);
        e.level.addFreshEntity(c);
        return c;
    }

    /** The straggler fell: the nest is quiet until the next dawn. */
    static void fell(HomeFindWork.Encounter e) {
        long today = WorldClock.day(e.level.getServer());
        HomeFindWork.data(e.level.getServer()).update(b -> b.with(e.key, b.find(e.key).quieted(today)));
        for (ServerPlayer p : e.level.players()) if (e.takers.contains(p.getUUID())) Notify.bar(p, Notify.Tone.DANGER, "home_finds.nest.fell");
        HomeFindWork.ended(e);
    }

    /** The empty nests a player has held on the grid, as places to arrive by Nest travel: the nest's own block. */
    public static java.util.List<net.minecraft.core.GlobalPos> travelSpots(ServerPlayer p) {
        java.util.List<net.minecraft.core.GlobalPos> out = new java.util.ArrayList<>();
        ServerLevel level = p.server.overworld();
        for (var e : HomeFindWork.data(p.server).get().finds().entrySet()) {
            if (!HomeFinds.has(e.getValue().player(p.getUUID()), HomeFinds.SETTLED_BIT)) continue;
            HomeFindsWorld.byKey(level, e.getKey()).filter(f -> f.kind() == HomeFinds.Kind.EMPTY_NEST)
                    .ifPresent(f -> out.add(net.minecraft.core.GlobalPos.of(level.dimension(), f.centre())));
        }
        return out;
    }
}
