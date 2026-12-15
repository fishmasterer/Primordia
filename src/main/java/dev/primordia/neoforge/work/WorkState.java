package dev.primordia.neoforge.work;

import dev.primordia.core.work.Job;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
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

    public void save(CompoundTag tag, HolderLookup.Provider registries) {
        if (job == Job.NONE) return;
        tag.putString("Job", job.id());
        if (post != null) tag.put("JobPost", NbtUtils.writeBlockPos(post));
        if (!carried.isEmpty()) {
            ListTag list = new ListTag();
            for (ItemStack s : carried) if (!s.isEmpty()) list.add(s.save(registries));
            tag.put("Carried", list);
        }
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        job = Job.parse(tag.getString("Job"));
        post = NbtUtils.readBlockPos(tag, "JobPost").orElse(null);
        carried.clear();
        for (Tag t : tag.getList("Carried", Tag.TAG_COMPOUND)) ItemStack.parse(registries, t).ifPresent(carried::add);
    }
}
