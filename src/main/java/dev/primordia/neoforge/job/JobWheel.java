package dev.primordia.neoforge.job;

import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RoleAssignment;
import dev.primordia.core.tribe.RoleSkills;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.work.Job;
import dev.primordia.neoforge.entity.CreatureEntity;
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
 * it may take, with its skill in each, instead of cycling blind; picking one pins it. On a pack creature the wheel
 * holds its creature jobs.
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
        for (Job j : Job.values()) out.add(new JobWheelPayload.Option(j.id(), 0));
        return Optional.of(new JobWheelPayload(c.getId(), name, c.work.job().id(), false, out));
    }

    /** Opens the wheel on the player's screen. Returns false if there is no wheel for this creature. */
    public static boolean open(ServerPlayer p, CreatureEntity c) {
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
                    net.minecraft.network.chat.Component.translatable("primordia.ui.journal.pack.job." + job)), true);
            return ok;
        }
        if (!c.isOwnedBy(p) || c.isDowned()) return false;
        Job j = Job.parse(job);
        dev.primordia.neoforge.work.Work.setJob(c, j);
        p.displayClientMessage(Notify.text("progress.bone_whistle_item.msg", c.getName().getString())
                .append(dev.primordia.neoforge.work.Work.describe(j)).withStyle(ChatFormatting.GOLD), true);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_CHIME.get(), SoundSource.PLAYERS, 0.8f, 0.8f + j.ordinal() * 0.2f);
        return true;
    }
}
