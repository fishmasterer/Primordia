package dev.primordia.neoforge.work;

import dev.primordia.core.work.Job;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** A creature's job, the spot it works around, and what a gatherer is carrying. Saved on the creature. */
public final class WorkState {
    private Job job = Job.NONE;
    private BlockPos post;
    final List<ItemStack> carried = new ArrayList<>();

    public Job job() { return job; }

    public Optional<BlockPos> post() { return Optional.ofNullable(post); }

    /** Sets the job; gatherers and guards work around {@code where}. A gatherer that changes job drops its load. */
    public void set(Entity self, Job job, BlockPos where) {
        if (this.job == Job.GATHERER && job != Job.GATHERER) dropCarried(self);
        this.job = job;
        this.post = job == Job.NONE ? null : where.immutable();
    }

    public int carriedCount() {
        int n = 0;
        for (ItemStack s : carried) n += s.getCount();
        return n;
    }

    public void dropCarried(Entity self) {
        for (ItemStack s : carried) Containers.dropItemStack(self.level(), self.getX(), self.getY(), self.getZ(), s);
        carried.clear();
    }

    /** What a gatherer carries, copied, for saving (empties left out). */
    public List<ItemStack> carriedCopy() {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : carried) if (!s.isEmpty()) out.add(s.copy());
        return out;
    }

    /** Restores saved work (the creature's {@code CreatureRecord.Work}). */
    public void load(String jobId, BlockPos post, List<ItemStack> carried) {
        job = Job.parse(jobId);
        this.post = post;
        this.carried.clear();
        for (ItemStack s : carried) this.carried.add(s.copy());
    }
}
