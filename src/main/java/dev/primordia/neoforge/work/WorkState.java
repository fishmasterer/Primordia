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

    /** Its role at the Nest it lives at ({@code NestRoles}), "" for none, and the role its owner pinned it to, "" for none. */
    private String role = "", pin = "";

    /** Fed days worked in each Nest role ({@code NestService}). */
    private java.util.Map<String, Integer> days = java.util.Map.of();

    public java.util.Map<String, Integer> days() { return days; }

    public void setDays(java.util.Map<String, Integer> days) { this.days = java.util.Map.copyOf(days); }

    public Job job() { return job; }

    /** The Nest role it is working at now. */
    public String role() { return role; }

    public void setRole(String role) { this.role = role == null ? "" : role; }

    /** The Nest role its owner picked for it; it goes with the creature between pack, Nest and storage. */
    public String pin() { return pin; }

    public void setPin(String pin) { this.pin = pin == null ? "" : pin; }

    public Optional<BlockPos> post() { return Optional.ofNullable(post); }

    /** Sets the job; gatherers and guards work around {@code where}. A gatherer that changes job drops its load. */
    public void set(Entity self, Job job, BlockPos where) {
        if (this.job == Job.HAULER && job != Job.HAULER) dropCarried(self);
        this.job = job;
        this.post = job == Job.NONE ? null : where.immutable();
    }

    /** Adds a stack to what it carries, on top of stacks of the same thing. */
    public void carry(ItemStack stack) {
        ItemStack add = stack.copy();
        for (ItemStack s : carried) {
            if (add.isEmpty()) return;
            if (!ItemStack.isSameItemSameComponents(s, add) || s.getCount() >= s.getMaxStackSize()) continue;
            int m = Math.min(add.getCount(), s.getMaxStackSize() - s.getCount());
            s.grow(m);
            add.shrink(m);
        }
        if (!add.isEmpty()) carried.add(add);
    }

    /** Hands each carried stack to {@code taker}, which returns what it didn't take. */
    public void unload(java.util.function.UnaryOperator<ItemStack> taker) {
        carried.replaceAll(taker);
        carried.removeIf(ItemStack::isEmpty);
    }

    public boolean carries(java.util.function.Predicate<ItemStack> which) {
        return carried.stream().anyMatch(which);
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
