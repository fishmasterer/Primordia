package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.DrumRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeGear;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.Where;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Drum posts (docs/drum-posts.md, rules in {@link DrumRules}): redstone at an {@link AlarmDrumBlock} calls the tribe to that drum. In a
 * raid everyone's line moves there from the Totem, and back once the raid has gone another way. With no raid on those near by and the
 * guards come to look, while the rest go on working.
 */
public final class DrumPosts {
    private DrumPosts() {}

    private static final String TOLD = "PrimordiaDrumCrews", TOLD_NEXT = "PrimordiaDrumAmbush";

    /** A tribe called to one drum: everyone, or {@code many} of them, whose names are in {@code who}. */
    private static final class Call {
        final TribeGear.Spot drum;
        final Vec3 at;
        Vec3 face;
        final boolean raid, hand;
        final int many;
        Set<UUID> who = Set.of();
        final long since;
        long seen, rushUntil;
        boolean met;

        Call(TribeGear.Spot drum, Vec3 at, Vec3 face, boolean raid, boolean hand, int many, long now) {
            this.drum = drum;
            this.at = at;
            this.face = face;
            this.raid = raid;
            this.hand = hand;
            this.many = many;
            this.since = this.seen = now;
        }
    }

    /** A drum's calls for nothing in a row, until when nobody heeds it, and the day its owner was last told. */
    private record Heed(int falses, long until, long told) {}

    private static final ServerScoped<Map<UUID, List<Call>>> CALLS = ServerScoped.of(HashMap::new); // memory-only: a minute long, and raids end when the world closes
    private static final ServerScoped<Map<TribeGear.Spot, Heed>> HEEDS = ServerScoped.of(HashMap::new); // memory-only: minutes long

    static void register() {
        WorldClock.every(10, DrumPosts::tick);
    }

    /** Cleared between game tests. */
    public static void reset() {
        CALLS.get().clear();
        HEEDS.get().clear();
    }

    /** Whether the tribe is called to the drum here. */
    static boolean calledTo(TribeGear.Spot drum) {
        return CALLS.get().values().stream().flatMap(List::stream).anyMatch(c -> c.drum.equals(drum));
    }

    private static List<Call> calls(UUID tribe) {
        return CALLS.get().getOrDefault(tribe, List.of());
    }

    /** The call that takes everyone who isn't at a drum that calls a few; there is one at most. */
    private static Call main(UUID tribe) {
        return calls(tribe).stream().filter(c -> c.many == 0).findFirst().orElse(null);
    }

    /** Those who stand at drums that call only a few: everyone else's line does without them. */
    static Set<UUID> crewed(UUID tribe) {
        return others(tribe, null);
    }

    private static Set<UUID> others(UUID tribe, Call but) {
        Set<UUID> out = new HashSet<>();
        for (Call c : calls(tribe)) if (c != but) out.addAll(c.who);
        return out;
    }

    /** Redstone reached a drum. Returns whether anyone heeds it. */
    static boolean signal(ServerLevel level, BlockPos pos) {
        Optional<Tribe> t = TribeTools.tribeAt(level.getServer(), level, pos);
        return t.isPresent() && call(level, t.get(), pos, null);
    }

    /**
     * Calls the tribe to the drum at {@code pos}: {@code by} struck it, or nobody did and it was a wire. The chief's word goes before
     * a wire, which moves nobody who follows, charges or holds a place for the chief.
     */
    static boolean call(ServerLevel level, Tribe t, BlockPos pos, String by) {
        MinecraftServer server = level.getServer();
        if (!level.dimension().location().toString().equals(t.totem().dim()) || TribeMove.underway(server, t.id())) return false;
        TribeGear.Spot drum = TribeTools.spot(level, pos);
        if (!TribeRoles.work(server, t).gear().drums().contains(drum)) TribeTools.drumPlaced(level, pos);
        boolean hand = by != null;
        TribeOrder order = TribeRoles.order(server, t.id());
        boolean arms = TribeRoles.work(server, t).gear().toArms();
        if (!hand && (arms ? order != TribeOrder.HOLD || Tactics.chiefHolds(t.id()) : order != TribeOrder.WORK)) return false;
        long now = server.overworld().getGameTime();
        for (Call c : calls(t.id())) if (c.drum.equals(drum)) {
            c.seen = now;
            if (c.raid) RivalRaids.drumSounds(server, t, Vec3.atBottomCenterOf(pos));
            return true;
        }
        int many = DrumRules.crew(level.getBlockState(pos).getValue(AlarmDrumBlock.CREW));
        Call had = many == 0 ? main(t.id()) : null; // a drum that calls a few leaves the others where they are
        Vec3 totem = Vec3.atBottomCenterOf(Tribes.totemPos(t));
        Vec3 off = Vec3.atBottomCenterOf(pos).subtract(totem).multiply(1, 0, 1);
        boolean inner = off.length() <= DrumRules.INNER;
        Optional<RivalRaids.Raid> raid = RivalRaids.raidOn(t.id());
        if (had != null && Tactics.foeNear(level, t, had.at, DrumRules.STAYS) != null) return false; // nobody leaves a fight for another drum
        if (raid.isPresent()) {
            Vec3 at = totem.add(off.normalize().scale(DrumRules.out(off.length()))).add(0, pos.getY() - totem.y, 0);
            if (!inner && raid.get().spawned() && slipped(raid.get(), totem, at)) return false;
            if (!arms) TribeTools.sound(server, t, hand ? by : Notify.text("tribe.tools.a_signal").getString());
            if (inner) { // everyone, to the Totem
                for (Call c : List.copyOf(calls(t.id()))) back(server, t, c);
                return true;
            }
            if (TribeRoles.order(server, t.id()) != TribeOrder.HOLD) TribeRoles.setOrder(server, t, TribeOrder.HOLD);
            if (had != null) end(server, t, had);
            if (Tactics.chiefHolds(t.id()) && many > 0) return false; // their chief has them hold a place: only a drum for everyone moves them
            Call c = new Call(drum, at, off.normalize(), true, hand, many, now);
            if (many > 0 && !crew(level, t, c)) return false;
            begin(server, t, c);
            if (many == 0) Tactics.post(server, t, at, off.normalize());
        } else {
            // A town has its own bell and guards (civ.war.TownRaids).
            if (dev.primordia.neoforge.civ.TownSavedData.get(server).get(t.id()).isPresent() || order != TribeOrder.WORK) return false;
            Heed heed = HEEDS.get().get(drum);
            if (!hand && heed != null && now < heed.until()) return false;
            LivingEntity foe = Tactics.foeNear(level, t, Vec3.atBottomCenterOf(pos), DrumRules.SEES);
            Vec3 way = inner && foe != null ? foe.position().subtract(totem).multiply(1, 0, 1) : off;
            way = way.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : way.normalize();
            if (had != null) end(server, t, had);
            Call c = new Call(drum, totem.add(way.scale(DrumRules.out(off.length()))).add(0, pos.getY() - totem.y, 0), way, false, hand, many, now);
            if (many > 0 && !crew(level, t, c)) return false;
            begin(server, t, c);
            stand(level, t, c);
        }
        if (raid.isPresent()) RivalRaids.drumSounds(server, t, Vec3.atBottomCenterOf(pos));
        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASEDRUM.value(), net.minecraft.sounds.SoundSource.BLOCKS, 2f, 0.5f);
        for (ServerPlayer p : TribeTools.side(server, t)) {
            if (many == 0) Notify.bar(p, Notify.Tone.NEWS, "tribe.tools.to_drum", t.name(), compass(t, drum));
            else Notify.bar(p, Notify.Tone.NEWS, "tribe.tools.few_to_drum", calls(t.id()).getLast().who.size(), t.name(), compass(t, drum));
        }
        return true;
    }

    /** Those a drum for a few calls take their places, or keep them. Whether there is anybody to call. */
    private static boolean crew(ServerLevel level, Tribe t, Call c) {
        c.who = Tactics.crew(level, t, c.at, c.face, c.many, c.who, others(t.id(), c), c.raid);
        return !c.who.isEmpty();
    }

    private static void stand(ServerLevel level, Tribe t, Call c) {
        if (level.getServer().overworld().getGameTime() < c.rushUntil) return;
        if (c.many > 0) crew(level, t, c);
        else Tactics.muster(level, t, c.at, c.face, crewed(t.id()));
    }

    /**
     * Redstone reached a drum from below: whoever stands in line there charges the nearest foe and those with it, by the rules of the
     * chief's own Charge and with its rest, and forms up again. Nobody stands there, or no foe is near: nothing.
     */
    static boolean charge(ServerLevel level, BlockPos pos) {
        MinecraftServer server = level.getServer();
        TribeGear.Spot drum = TribeTools.spot(level, pos);
        for (UUID id : List.copyOf(CALLS.get().keySet())) for (Call c : calls(id)) {
            Tribe t = c.drum.equals(drum) ? TribeSavedData.get(server).get(id).orElse(null) : null;
            if (t == null) continue;
            LivingEntity foe = Tactics.foeNear(level, t, c.at, dev.primordia.core.tribe.TribeTactics.SIGHT);
            Set<UUID> not = c.many > 0 ? Set.of() : crewed(id);
            if (foe == null || !Tactics.ambush(level, t, m -> c.many > 0 ? c.who.contains(m) : !not.contains(m), c.at, foe)) return false;
            c.rushUntil = server.overworld().getGameTime() + dev.primordia.core.tribe.TribeTactics.RUSH_TICKS;
            level.playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.TRIBE_HORN.get(), net.minecraft.sounds.SoundSource.BLOCKS, 1.2f, 1.3f);
            for (ServerPlayer p : TribeTools.side(server, t)) Notify.bar(p, Notify.Tone.NEWS, "tribe.tools.drum_charge", compass(t, drum));
            return true;
        }
        return false;
    }

    /** Whether everyone's line at a drum is out on its charge, so nobody is told to stand in it. */
    static boolean rushing(MinecraftServer server, UUID tribe) {
        Call c = main(tribe);
        return c != null && server.overworld().getGameTime() < c.rushUntil;
    }

    /** Whether some of the tribe hold a drum in the raid that is on. */
    static boolean heldInRaid(UUID tribe) {
        return calls(tribe).stream().anyMatch(c -> c.raid);
    }

    /** With no raid on, whether a blow on the drum here has anybody to call them to. */
    static boolean foeAbout(ServerLevel level, Tribe t, BlockPos pos) {
        return Tactics.foeNear(level, t, Vec3.atBottomCenterOf(pos), DrumRules.SEES) != null;
    }

    private static String compass(Tribe t, TribeGear.Spot d) {
        return Where.compass(d.x() - t.totem().x(), d.z() - t.totem().z());
    }

    private static void begin(MinecraftServer server, Tribe t, Call c) {
        CALLS.get().computeIfAbsent(t.id(), id -> new ArrayList<>()).add(c);
        TribeTools.drumSignal(server, c.drum, true);
    }

    /** Once a drum has been of use, its chief is told, once ever, that drums can call just a few; once one of those has, about ambushes. */
    private static void nextLesson(MinecraftServer server, Tribe t, boolean few) {
        String told = few ? TOLD_NEXT : TOLD;
        ServerPlayer p = server.getPlayerList().getPlayer(t.chief());
        if (p == null) return;
        var data = p.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
        if (data.getBoolean(told)) return;
        data.putBoolean(told, true);
        p.getPersistentData().put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, data);
        Notify.news(p, Notify.Tone.NEWS, few ? "tribe.tools.drum_ambush_lesson" : "tribe.tools.drum_lesson");
    }

    private static void end(MinecraftServer server, Tribe t, Call c) {
        if (c.met) nextLesson(server, t, c.many > 0);
        List<Call> all = CALLS.get().get(t.id());
        if (all != null && all.remove(c) && all.isEmpty()) CALLS.get().remove(t.id());
        TribeTools.drumSignal(server, c.drum, false);
        if (c.many > 0) c.who.forEach(Tactics::forget);
        else if (!c.raid) {
            Set<UUID> stay = crewed(t.id());
            t.members().stream().filter(m -> !stay.contains(m.id())).forEach(m -> Tactics.forget(m.id()));
        }
    }

    /** The raid went another way: the line goes back before the Totem. */
    private static void back(MinecraftServer server, Tribe t, Call c) {
        end(server, t, c);
        if (c.many > 0) { // the few go back to the others' line
            Tactics.hold(server, t);
            return;
        }
        Vec3 toward = RivalRaids.from(server, t).orElse(c.face);
        Tactics.home(server, t, toward);
    }

    /** The raid is over: nobody is called anywhere. */
    static void over(MinecraftServer server, Tribe t) {
        for (Call c : List.copyOf(calls(t.id()))) end(server, t, c);
    }

    static void tick(MinecraftServer server) {
        if (CALLS.get().isEmpty()) return;
        long now = server.overworld().getGameTime();
        for (UUID id : List.copyOf(CALLS.get().keySet())) {
            Tribe t = TribeSavedData.get(server).get(id).orElse(null);
            ServerLevel level = t == null ? null : Tribes.levelOf(server, t);
            if (level == null) {
                List<Call> gone = CALLS.get().remove(id);
                gone.forEach(c -> TribeTools.drumSignal(server, c.drum, false));
            } else for (Call c : List.copyOf(calls(id))) {
                if (c.raid) raid(server, level, t, c, now);
                else peace(server, level, t, c, now);
            }
        }
    }

    private static void raid(MinecraftServer server, ServerLevel level, Tribe t, Call c, long now) {
        Optional<RivalRaids.Raid> r = RivalRaids.raidOn(t.id());
        if (r.isEmpty()) return; // TribeTools.tick stands everyone down
        if (c.many == 0 ? !Tactics.postedAt(t.id(), c.at) : TribeRoles.order(server, t.id()) != TribeOrder.HOLD || Tactics.chiefHolds(t.id())) end(server, t, c); // the chief told them otherwise
        else if (r.get().spawned() ? slipped(r.get(), Vec3.atBottomCenterOf(Tribes.totemPos(t)), c.at) : !c.hand && now - c.since >= DrumRules.LOOKS) back(server, t, c);
        else if (c.many > 0) {
            c.met |= r.get().spawned();
            Tactics.foeWay(level, t, c.at, c.face).ifPresent(f -> c.face = f);
            stand(level, t, c);
        } else c.met |= r.get().spawned();
    }

    private static boolean slipped(RivalRaids.Raid r, Vec3 totem, Vec3 at) {
        var alive = r.raiders.stream().filter(e -> e.isAlive() && !e.isRemoved()).toList();
        return DrumRules.slipped(alive.stream().mapToDouble(e -> e.position().subtract(totem).horizontalDistance()).toArray(),
                alive.stream().mapToDouble(e -> e.position().subtract(at).horizontalDistance()).toArray(), at.subtract(totem).horizontalDistance());
    }

    private static void peace(MinecraftServer server, ServerLevel level, Tribe t, Call c, long now) {
        if (RivalRaids.raidOn(t.id()).isPresent() || TribeRoles.order(server, t.id()) != TribeOrder.WORK) {
            end(server, t, c); // the alarm or the chief has other work for them
            return;
        }
        LivingEntity foe = Tactics.foeNear(level, t, c.at, DrumRules.MEETS);
        if (foe != null) {
            c.met = true;
            c.seen = now;
            Vec3 to = foe.position().subtract(c.at).multiply(1, 0, 1);
            if (to.lengthSqr() > 1) c.face = to.normalize();
        }
        if (!DrumRules.over(now - c.since, now - c.seen)) {
            stand(level, t, c);
            return;
        }
        end(server, t, c);
        Heed had = HEEDS.get().getOrDefault(c.drum, new Heed(0, 0, -1));
        if (c.met) { // a foe nobody could get at doesn't keep them there: it ends, and the drum rests
            HEEDS.get().put(c.drum, new Heed(0, foe == null ? 0 : now + DrumRules.DEAF, had.told()));
            return;
        }
        long today = dev.primordia.core.nest.RaidRules.day(WorldClock.dayTime(server));
        int falses = had.falses() + 1;
        HEEDS.get().put(c.drum, new Heed(falses, now + DrumRules.deaf(falses), today));
        if (had.told() != today) for (ServerPlayer p : TribeTools.side(server, t)) Notify.news(p, Notify.Tone.NOTE, "tribe.tools.drum_for_nothing", compass(t, c.drum));
    }

    /** How far before the Totem a raid that comes from {@code out} (of length 1) forms its line: beyond the tribe's own, if that stands on this side. */
    static double raidLine(UUID tribe, Vec3 totem, Vec3 out) {
        double on = calls(tribe).stream().filter(c -> c.raid).mapToDouble(c -> c.at.subtract(totem).multiply(1, 0, 1).dot(out)).max().orElse(0);
        return DrumRules.raidLine(on);
    }
}
