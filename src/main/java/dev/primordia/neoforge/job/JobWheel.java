package dev.primordia.neoforge.job;

import dev.primordia.core.nest.NestWork;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RoleAssignment;
import dev.primordia.core.tribe.RoleSkills;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.work.Job;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.nest.NestJobs;
import dev.primordia.neoforge.network.JobWheelPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The Bone Whistle's job wheel (job system redesign, "Whistle"): sneak-use on a tribe member opens a wheel of the jobs
 * it may take, with its skill in each, instead of cycling blind; picking one pins it. On your own creature the wheel
 * holds the Nest roles its body can do, with its work pips, whether it is in your pack or lives at a Nest (Nest system
 * design, step 3).
 */
public final class JobWheel {
    private JobWheel() {}

    /** Further than this the player can't be pointing at it. */
    static final double RANGE = 16;

    /** The wheel for this creature, or empty if the player may not give it a job. */
    public static Optional<JobWheelPayload> wheel(ServerPlayer p, CreatureEntity c) {
        Optional<Tribe> t = TribeRoles.tribeOf(c).filter(x -> TribeRoles.mayCommand(p, x));
        String name = c.getName().getString();
        List<JobWheelPayload.Option> out = new ArrayList<>();
        if (t.isPresent()) {
            var skills = TribeRoles.skills(c);
            RoleAssignment.Unlocks u = TribeRoles.unlocks(p.server, t.get());
            boolean arms = RoleSkills.hasArms(RoleSkills.features(c.genome().orElse(null), dev.primordia.neoforge.data.PartDataLoader.INSTANCE));
            boolean kin = t.get().find(c.getUUID()).map(m -> m.kin()).orElse(false);
            for (String job : TribeRoles.work(p.server, t.get()).jobOrder()) {
                var member = new RoleAssignment.Member(c.getUUID(), Roles.IDLE, skills, arms, kin);
                if (RoleAssignment.eligible(member, job, u)) out.add(new JobWheelPayload.Option(job, (float) (double) skills.getOrDefault(job, 1.0)));
            }
            boolean pinned = TribeRoles.work(p.server, t.get()).pins().containsKey(c.getUUID());
            return Optional.of(new JobWheelPayload(c.getId(), name, TribeRoles.roleOf(t.get(), c.getUUID()), pinned, out));
        }
        if (!c.isOwnedBy(p) || c.isDowned()) return Optional.empty();
        // One wheel for pack and Nest: a resident's Nest says which roles are open; a pack creature may be given any.
        Optional<NestBlockEntity> nest = NestJobs.nestOf(c);
        List<String> roles = nest.map(n -> NestWork.open(n.nestLevel())).orElse(NestWork.WORKING);
        var ratings = NestJobs.ratings(c.genome(), c.work.days());
        if (nest.isEmpty()) out.add(new JobWheelPayload.Option(Roles.IDLE, 0));
        for (String r : roles) if (ratings.containsKey(r) && ratings.get(r).pips() > 0)
            out.add(new JobWheelPayload.Option(r, (float) ratings.get(r).skill(), ratings.get(r).pips()));
        String now = nest.isPresent() ? c.work.role() : !c.work.pin().isEmpty() ? c.work.pin() : c.work.job().id();
        return Optional.of(new JobWheelPayload(c.getId(), name, now, nest.isPresent() && !c.work.pin().isEmpty(), out));
    }

    private static net.minecraft.network.chat.Component roleName(String role) {
        return net.minecraft.network.chat.Component.translatable("primordia.ui.journal.pack.job." + role);
    }

    /** Opens the wheel on the player's screen. Returns false if there is no wheel for this creature. */
    public static boolean open(ServerPlayer p, CreatureEntity c) {
        if (TribeRoles.tribeOf(c).filter(t -> TribeRoles.mayCommand(p, t) && !TribeRoles.known(t, c.getUUID())).isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "job.job_wheel.own_choice", c.getName());
            return true;
        }
        Optional<JobWheelPayload> w = wheel(p, c);
        if (w.isEmpty()) return false;
        if (p.connection.hasChannel(w.get())) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, w.get());
        return true;
    }

    /** The player picked {@code job} on the wheel: a tribe member is pinned to it ("" unpins), a pack creature takes it. */
    public static boolean pick(ServerPlayer p, int entityId, String job) {
        if (!(p.serverLevel().getEntity(entityId) instanceof CreatureEntity c) || c.distanceTo(p) > RANGE) return false;
        Optional<Tribe> t = TribeRoles.tribeOf(c).filter(x -> TribeRoles.mayCommand(p, x));
        if (t.isPresent()) {
            boolean ok = TribeRoles.pin(p, t.get().id(), c.getUUID(), job);
            if (ok) p.displayClientMessage(job.isEmpty() ? Notify.text("job.job_wheel.unpinned", c.getName().getString())
                    : Notify.text("job.job_wheel.pinned", c.getName().getString(),
                    roleName(job)), true);
            return ok;
        }
        if (!c.isOwnedBy(p) || c.isDowned()) return false;
        var nest = NestJobs.nestOf(c);
        if (nest.isPresent()) {
            String role = job.equals(Roles.IDLE) ? "" : job;
            if (!nest.get().isOwner(p) || !NestJobs.pin(nest.get(), c.getUUID(), role)) return false;
            p.displayClientMessage(role.isEmpty() ? Notify.text("job.job_wheel.nest_auto", c.getName().getString())
                    : Notify.text("job.job_wheel.nest_pinned", c.getName().getString(), roleName(role)), true);
            return true;
        }
        boolean role = NestWork.WORKING.contains(job);
        if (role && c.genome().map(g -> Jobs.rate(g).get(job).pips()).orElse(0) == 0) return false;
        Job j = role ? Job.forNest(job) : Job.NONE;
        c.work.setPin(role ? job : "");
        if (role && j == Job.NONE) { // gathering and hunting are a Nest's work: it takes them up when it lives at one
            dev.primordia.neoforge.work.Work.setJob(c, Job.NONE);
            p.displayClientMessage(Notify.text("job.job_wheel.at_nest", c.getName().getString(), roleName(job)), true);
            return true;
        }
        dev.primordia.neoforge.work.Work.setJob(c, j);
        p.displayClientMessage(Notify.text("progress.bone_whistle_item.msg", c.getName().getString())
                .append(dev.primordia.neoforge.work.Work.describe(j)).withStyle(ChatFormatting.GOLD), true);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_CHIME.get(), SoundSource.PLAYERS, 0.8f, 0.8f + j.ordinal() * 0.2f);
        return true;
    }
}
