package dev.primordia.neoforge.tribe;

import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.Dress;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.KinTalent;
import dev.primordia.core.tribe.RivalRoutineRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeCombatRules;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeWork;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.clock.WorldClock;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;

/**
 * What a tribe's people wear ({@link Dress}, docs/kin-look.md), read from what they do: the player's kin from their job, their
 * practice and whether the tribe is at arms, and a rival's from its role in the camp. It changes no number. A town's people wear
 * the town's clothes instead.
 */
public final class KinDress {
    private KinDress() {}

    /** How often the tribes' people are looked over, ticks: how soon war paint goes on after a raid is called. */
    static final int TICK = 40;

    static void register() {
        WorldClock.every(TICK, server -> TribeSavedData.get(server).all().forEach(t -> dress(server, t)));
    }

    /** Dresses the members that are about. */
    static void dress(MinecraftServer server, Tribe t) {
        ServerLevel level = Tribes.levelOf(server, t);
        if (level == null) return;
        boolean town = TownSavedData.get(server).get(t.id()).isPresent();
        boolean war = atArms(server, t);
        int colour = colour(t);
        for (TribeMember m : t.members())
            if (level.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive()) c.setDress(town ? 0 : of(c, m.role(), war, colour));
    }

    /** For tests: {@link #dress} for one tribe, now. */
    public static void forTestsDress(MinecraftServer server, Tribe t) { dress(server, t); }

    /** Under arms: raiders are on their way or here, or the chief has called everyone to them. */
    static boolean atArms(MinecraftServer server, Tribe t) {
        TribeWork w = TribeRoles.work(server, t);
        return RivalRaids.raidOn(t.id()).isPresent() || w.gear().toArms() || w.order() != TribeOrder.WORK;
    }

    private static int of(CreatureEntity c, String role, boolean war, int colour) {
        if (c.isBaby()) return Dress.pack(Dress.Job.PLAIN, 0, false, colour);
        // Healers keep another job: it is the staff that says so.
        Dress.Job job = c.tribeTool().equals(TribeCombatRules.HEALER_TOOL) ? Dress.Job.HEALER : Dress.Job.of(role);
        int marks = role.equals(Roles.IDLE) ? 0 : KinTalent.marks(TribeRoles.practice(c).getOrDefault(role, 0L));
        return Dress.pack(job, Math.max(marks, c.training()), war, colour);
    }

    /** The colour a tribe's kin wear: the second colour of its own hide, or red earth where that is no colour to see. */
    static int colour(Tribe t) {
        Paint paint = t.copy() == null || t.copy().body() == null ? null : t.copy().body().paint();
        return paint == null ? Dress.OCHRE : Dress.tribeColour(paint.base(), paint.accent());
    }

    /** The colour a rival tribe flies and wears. */
    static int colour(RivalTribe r) {
        return DyeColor.byName(CampPlan.colour(r.index()), DyeColor.YELLOW).getTextureDiffuseColor() & 0xFFFFFF;
    }

    /** One of a rival's people at its camp. A camp's people are all of one skill, set by who they are. */
    static void camp(RivalTribe r, CreatureEntity c, RivalRoutineRules.Role role) {
        c.setDress(Dress.pack(role == RivalRoutineRules.Role.FISHER ? Dress.Job.HUNTER : Dress.Job.of(role.id()), skill(c), false, colour(r)));
    }

    static void chief(RivalTribe r, CreatureEntity c) {
        c.setDress(Dress.pack(Dress.Job.CHIEF, 3, false, colour(r)));
    }

    /** One of a rival's fighters away from home, in war paint: every other one a guard. */
    static void fighter(RivalTribe r, CreatureEntity c, boolean lead) {
        c.setDress(Dress.pack((c.getUUID().hashCode() & 1) == 0 ? Dress.Job.GUARD : Dress.Job.HUNTER, lead ? 3 : skill(c), true, colour(r)));
    }

    private static int skill(CreatureEntity c) { return Math.floorMod(c.getUUID().hashCode() >> 4, 3); }
}
