package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.civ.CityLife;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.CityRoutine;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.crowd.CrowdRules;
import dev.primordia.core.crowd.WalkGrid;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.civ.TownScenes;
import dev.primordia.neoforge.crowd.CrowdGround;
import dev.primordia.neoforge.crowd.CrowdMind;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The townsfolk of a city in the world, a pass every two seconds: who is out ({@link CityRoutine}), where each is and what
 * it does there ({@link CityLife}), and the walk between ({@link CrowdGround}). They live all over the city: at a trade
 * in its wards, at market, at a neighbour's door, on their way somewhere, and only a few at a time on the square.
 */
final class Townsfolk {
    private Townsfolk() {}

    private static final String TAG_SHELTER = "PrimordiaShelterBy";
    private static final int SHELTER_TICKS = 15 * 20;
    /** Nearer than this to a player nobody appears out of thin air: they come out by their door. */
    private static final int SEEN = 40;
    /** How near its spot a citizen counts as there, and how long before one that isn't is sent again, ticks. */
    private static final double THERE = 1.6;
    private static final int AGAIN = 400;
    /** Of the houses round a big city's old town, one in so many is called on. */
    private static final int CALLS = 3;
    /** Listeners round a preacher leave its first blocks clear. */
    private static final double LISTEN = 3;

    /** A city's places, moved to ground that can be reached: worked out again when the ground is read again. */
    private static final class Known {
        final CityLife.Town town;
        final List<int[]> homes;
        /** The player only just came: people are found wherever their day has them by now, a few more each pass. */
        boolean filling;

        Known(CityLife.Town town, List<int[]> homes) { this.town = town; this.homes = homes; }
    }

    private static final ServerScoped<Map<WalkGrid, Known>> known = ServerScoped.of(WeakHashMap::new); // memory-only: worked out from the world, and gone with the ground it was read from

    static void pass(ServerLevel level, RivalCityWorld.Streets c, long time) {
        CitySize built = c.built();
        BlockPos middle = new BlockPos(c.x(), c.y() + 1, c.z());
        int want = c.shown();
        Map<Integer, CreatureEntity> by = c.out();
        by.forEach((i, e) -> { if (i >= want) c.goIn(e); });
        CrowdGround ground = built == null ? null : CrowdGround.of(level, middle, CityLife.about(c.ground(), built));
        Known k = built == null ? null : known(c, built, ground);
        if (k != null && by.isEmpty()) k.filling = true;
        int room = CrowdRules.ARRIVE;
        for (int i = 0; i < want; i++) {
            CreatureEntity e = by.get(i);
            boolean hides = c.sheltering();
            if (e != null && TownScenes.holds(e.getUUID()) && !hides) { // acting in a scene
                if (e.crowd() != null) { e.crowd().errand = Integer.MIN_VALUE; e.crowd().far = false; e.crowd().facing = null; }
                continue;
            }
            if (e != null && e.crowd() != null) e.crowd().far = CrowdRules.far(nearest(level, e.position()));
            if (hides) {
                if (e != null && sheltered(level, e, k, ground)) c.goIn(e);
                continue;
            }
            if (e != null) e.getPersistentData().remove(TAG_SHELTER);
            int[] home = k == null || k.homes.isEmpty() ? null : k.homes.get(CityRoutine.home(i, k.homes.size()));
            BlockPos door = home == null ? null : ground.spot(home);
            BlockPos listens = c.called(i, want);
            if (listens != null) {
                if (e == null && (room <= 0 || (e = comeOut(level, c, i, door != null ? door : middle)) == null)) continue;
                if (!by.containsKey(i)) room--;
                listen(e, i, listens, middle, ground);
                continue;
            }
            var phase = home == null ? CityRoutine.Phase.OUT : CityRoutine.phase(time, i, level.isRaining() && c.rained());
            switch (phase) {
                case HOME -> { if (e != null) c.goIn(e); }
                case GOING_HOME -> {
                    if (e == null) continue;
                    if (e.position().distanceTo(Vec3.atBottomCenterOf(door)) <= CityRoutine.AT_DOOR) {
                        door(level, door, SoundEvents.WOODEN_DOOR_CLOSE);
                        c.goIn(e); // gone in for the night
                        continue;
                    }
                    lay(e);
                    if (e.getNavigation().isDone()) go(e, ground, home, null, i, 0.8);
                }
                case OUT -> {
                    if (k == null) { if (e == null && room-- > 0) comeOut(level, c, i, middle.offset(i % 9 - 4, 0, 3 + i / 9)); continue; }
                    int at = k.town.at(i, time, home == null ? new int[2] : home);
                    if (at < 0) continue;
                    CityLife.Place place = k.town.places.get(at);
                    int[] cell = {place.x(), place.z()}, own = own(ground, place, i);
                    if (e == null) {
                        if (room <= 0) continue;
                        BlockPos from = arrives(level, ground, home, cell, own, i, k.filling && !CityRoutine.justLeft(time, i));
                        e = comeOut(level, c, i, from);
                        if (e == null) continue;
                        room--;
                        if (from.equals(door)) door(level, door, SoundEvents.WOODEN_DOOR_OPEN);
                    }
                    live(level, e, i, at, place, cell, own, ground);
                }
            }
        }
        if (k != null && room > 0) k.filling = false;
    }

    // ---- one citizen -------------------------------------------------------------------------------------------------

    /** Sends it to its place, or has it do there what the place is for. */
    private static void live(ServerLevel level, CreatureEntity e, int i, int at, CityLife.Place place, int[] cell, int[] own, CrowdGround ground) {
        CrowdMind mind = e.crowd();
        Vec3 stand = ground.stand(own);
        boolean there = Math.hypot(e.getX() - stand.x, e.getZ() - stand.z) <= THERE + e.getBbWidth() / 2;
        CityLife.Life life = CityLife.life(i);
        if (!there) {
            if (mind != null && mind.errand == at && !e.getNavigation().isDone()) return;
            if (mind != null && mind.errand == at && e.level().getGameTime() - mind.sentAt < AGAIN / 4) return; // something is in its way: a moment
            lay(e);
            if (mind == null && !e.getNavigation().isDone()) return;
            if (mind != null) {
                mind.errand = at;
                mind.sentAt = e.level().getGameTime();
                mind.facing = null;
            }
            e.restrictTo(ground.spot(own), 3);
            go(e, ground, cell, own, i, life == CityLife.Life.CHILD ? 1.1 : life == CityLife.Life.WATCH ? 0.7 : 0.75 + 0.05 * (i % 4));
            return;
        }
        if (mind == null) return;
        boolean works = life == CityLife.Life.WORKER && dev.primordia.core.anim.WorkMoves.has(place.use().does);
        e.setActivity(works || place.use().does == Activity.REST && i % 2 == 0 ? place.use().does : Activity.NONE);
        String tool = works || life == CityLife.Life.SHOPPER ? place.use().holds : "";
        if (life != CityLife.Life.CHILD) e.setTribeTool(tool);
        // Those who share a place turn to each other, now and then to what is there.
        long turn = level.getGameTime() / 160 + i;
        Vec3 look = new Vec3(ground.stand(cell).x, e.getEyeY(), ground.stand(cell).z);
        if (works || turn % 3 == 0 || look.distanceToSqr(e.getEyePosition()) < 0.8) {
            Vec3 middle = ground.stand(cell);
            look = new Vec3(middle.x + place.lookX() - place.x(), e.getEyeY(), middle.z + place.lookZ() - place.z());
        } else if (!mind.far && level.getRandom().nextInt(12) == 0) Voices.say(e, Voice.Utterance.IDLE);
        mind.facing = look;
        if (life == CityLife.Life.CHILD && !mind.far && level.getRandom().nextInt(3) == 0 && e.onGround()) e.getJumpControl().jump();
    }

    /** Puts down what it had in hand. */
    private static void lay(CreatureEntity e) {
        e.setActivity(Activity.NONE);
        if (e.crowd() != null) e.crowd().facing = null;
    }

    /** Its own spot at a place: a step or two from the middle, never the same as the next one's. */
    private static int[] own(CrowdGround ground, CityLife.Place place, int i) {
        int turn = CrowdRules.mix(i, 5);
        for (int n = 0; n < 4; n++) {
            int[] o = CrowdRules.gathered((turn + n) % 7, 1.2);
            if (ground.grid().walkable(place.x() + o[0], place.z() + o[1])
                    && Math.abs(ground.grid().height(place.x() + o[0], place.z() + o[1]) - ground.grid().height(place.x(), place.z())) <= 1) return new int[] {place.x() + o[0], place.z() + o[1]};
        }
        return new int[] {place.x(), place.z()};
    }

    private static void go(CreatureEntity e, CrowdGround ground, int[] cell, @Nullable int[] own, int i, double speed) {
        if (ground.walk(e, cell, own, i % 3, speed)) return;
        Vec3 to = ground.stand(own == null ? cell : own); // off the known ground: it finds its own way back
        e.getNavigation().moveTo(to.x, to.y, to.z, speed);
    }

    /** Where one is first seen: by its door, or, in a city the player only just came to, somewhere along its day. */
    private static BlockPos arrives(ServerLevel level, CrowdGround ground, @Nullable int[] home, int[] cell, int[] own, int i, boolean filling) {
        BlockPos door = home == null ? ground.spot(own) : ground.spot(home);
        if (!filling) return door;
        BlockPos at = ground.spot(own);
        if (home != null && i % 2 == 0) {
            List<int[]> way = ground.way(home, cell);
            if (!way.isEmpty()) at = ground.spot(way.get(CrowdRules.mix(i, 3) % way.size()));
        }
        return nearest(level, Vec3.atBottomCenterOf(at)) < SEEN * SEEN ? door : at;
    }

    @Nullable
    private static CreatureEntity comeOut(ServerLevel level, RivalCityWorld.Streets c, int i, BlockPos at) {
        CreatureEntity e = c.comeOut(i, at);
        if (e == null || !c.onlySeen()) return e;
        e.joinCrowd();
        if (CityLife.life(i) == CityLife.Life.CHILD) e.setBaby(true);
        return e;
    }

    private static void listen(CreatureEntity e, int i, BlockPos to, BlockPos middle, @Nullable CrowdGround ground) {
        int[] o = CrowdRules.gathered(i, LISTEN);
        int[] cell = ground == null ? null : ground.nearest(to.getX() - middle.getX() + o[0], to.getZ() - middle.getZ() + o[1], 2);
        Vec3 stand = cell == null ? Vec3.atBottomCenterOf(to.offset(o[0], 0, o[1])) : ground.stand(cell);
        e.restrictTo(BlockPos.containing(stand), 2);
        CrowdMind mind = e.crowd();
        if (Math.hypot(e.getX() - stand.x, e.getZ() - stand.z) <= THERE + e.getBbWidth() / 2) {
            lay(e);
            if (mind != null) mind.facing = new Vec3(to.getX() + 0.5, e.getEyeY(), to.getZ() + 0.5);
            return;
        }
        // Whatever it was on its way to, it comes here now.
        int errand = Integer.MIN_VALUE + 1 + (CrowdRules.mix(to.getX(), to.getZ()) >>> 1);
        if (!e.getNavigation().isDone() && (mind == null || mind.errand == errand)) return;
        lay(e);
        if (mind != null) mind.errand = errand;
        if (cell == null || !ground.walk(e, cell, null, i % 3, 1.0)) e.getNavigation().moveTo(stand.x, stand.y, stand.z, 1.0);
    }

    /** Runs a citizen to the nearest door; true once it is in. One that can't get there is let in where it stands after {@link #SHELTER_TICKS}. */
    private static boolean sheltered(ServerLevel level, CreatureEntity e, @Nullable Known k, @Nullable CrowdGround ground) {
        int[] best = null;
        double least = Double.MAX_VALUE;
        if (k != null) for (int[] h : k.homes) {
            double d = ground.stand(h).distanceToSqr(e.position());
            if (d < least) { least = d; best = h; }
        }
        if (e.crowd() != null && !e.getPersistentData().contains(TAG_SHELTER)) e.getNavigation().stop(); // whatever it was about, it runs now
        BlockPos door = best == null ? null : ground.spot(best);
        if (due(level, e, door)) return true;
        lay(e);
        e.setTribeTool("");
        if (e.getNavigation().isDone()) go(e, ground, best, null, 0, 1.3);
        return false;
    }

    /** As {@link #sheltered(ServerLevel, CreatureEntity, Known, CrowdGround)} for one with a door of its own to run to (the city's workers). */
    static boolean sheltered(ServerLevel level, CreatureEntity e, @Nullable BlockPos door) {
        if (due(level, e, door)) return true;
        e.restrictTo(door, 1);
        e.getNavigation().moveTo(door.getX() + 0.5, door.getY(), door.getZ() + 0.5, 1.3);
        return false;
    }

    private static boolean due(ServerLevel level, CreatureEntity e, @Nullable BlockPos door) {
        var t = e.getPersistentData();
        long now = level.getGameTime();
        if (!t.contains(TAG_SHELTER)) t.putLong(TAG_SHELTER, now + SHELTER_TICKS);
        return door == null || now >= t.getLong(TAG_SHELTER) || e.position().distanceTo(Vec3.atBottomCenterOf(door)) <= CityRoutine.AT_DOOR;
    }

    private static void door(ServerLevel level, BlockPos at, SoundEvent sound) {
        level.playSound(null, at, sound, SoundSource.NEUTRAL, 0.6f, 1f);
    }

    /** How far the nearest player is, squared. */
    private static double nearest(ServerLevel level, Vec3 at) {
        double least = Double.MAX_VALUE;
        for (ServerPlayer p : level.players()) if (!p.isSpectator()) least = Math.min(least, p.position().distanceToSqr(at));
        return least;
    }

    // ---- the city's places -------------------------------------------------------------------------------------------

    private static Known known(RivalCityWorld.Streets c, CitySize built, CrowdGround ground) {
        Known k = known.get().get(ground.grid());
        if (k != null) return k;
        List<CityLife.Place> places = new ArrayList<>();
        for (CityLife.Place p : c.places(built)) {
            int[] at = ground.nearest(p.x(), p.z(), 3);
            if (at == null || places.stream().anyMatch(q -> q.use() == p.use() && q.x() == at[0] && q.z() == at[1])) continue;
            places.add(new CityLife.Place(p.use(), at[0], at[1], p.lookX(), p.lookZ()));
        }
        // The houses round the square, then every other door onto the streets: not the Hall's, which is nobody's home.
        List<int[]> homes = new ArrayList<>();
        for (List<int[]> some : List.of(c.doors(built), ground.doors()))
            for (int[] d : some) {
                int[] at = ground.nearest(d[0], d[1], 2);
                if (at == null || dev.primordia.core.civ.CityGrid.partAt(at[0], at[1]) == dev.primordia.core.civ.CityGrid.Part.HALL
                        || homes.stream().anyMatch(o -> Math.abs(o[0] - at[0]) + Math.abs(o[1] - at[1]) < 3)) continue;
                homes.add(at);
            }
        // People of a big city call on each other round the old town too, not only at the houses by the square.
        if (c.ground().planned()) for (int i = 0; i < homes.size(); i += CALLS) {
            int[] at = homes.get(i);
            if (Math.max(Math.abs(at[0]), Math.abs(at[1])) > dev.primordia.core.civ.CityShape.OLD_TOWN) places.add(new CityLife.Place(CityLife.Use.HOMES, at[0], at[1], 0, 0));
        }
        k = new Known(new CityLife.Town(places), homes);
        known.get().put(ground.grid(), k);
        return k;
    }

    /** Where its people are to be found and live (tests). */
    static CityLife.Town forTestsTown(ServerLevel level, RivalCityWorld.Streets c) {
        BlockPos middle = new BlockPos(c.x(), c.y() + 1, c.z());
        return known(c, c.built(), CrowdGround.of(level, middle, CityLife.about(c.ground(), c.built()))).town;
    }
}
