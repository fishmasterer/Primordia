package dev.primordia.neoforge.work;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.work.WorkBoard;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** The world's work orders (data/primordia_work.dat in the overworld). */
public final class WorkData extends SavedData {
    public static final String NAME = "primordia_work";
    public static final Factory<WorkData> FACTORY = new Factory<>(WorkData::new, WorkData::load, null);
    /** Finished and cancelled orders kept for the record. */
    static final int KEEP_CLOSED = 32;

    final WorkBoard board = new WorkBoard();

    public static WorkData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public WorkBoard board() { return board; }

    static WorkData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = Versioned.upgrade(saved, SaveFormats.WORK);
        WorkData d = new WorkData();
        for (Tag t : tag.getList("Orders", Tag.TAG_COMPOUND)) {
            CompoundTag o = (CompoundTag) t;
            var owner = Owner.parse(o.getString("Owner"));
            if (owner.isEmpty()) continue;
            WorkOrder.Status status;
            try {
                status = WorkOrder.Status.valueOf(o.getString("Status"));
            } catch (IllegalArgumentException e) {
                status = WorkOrder.Status.ACTIVE;
            }
            d.board.restore(new WorkOrder(o.getUUID("Id"), owner.get(), o.getString("Blueprint"), o.getString("Dimension"),
                    o.getInt("X"), o.getInt("Y"), o.getInt("Z"), o.getInt("Turns"), o.getBoolean("Free"),
                    o.getInt("Cursor"), status, o.getString("WaitingFor"), o.getInt("Placed")));
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        board.prune(KEEP_CLOSED);
        ListTag list = new ListTag();
        for (WorkOrder o : board.all()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", o.id());
            t.putString("Owner", o.owner().encode());
            t.putString("Blueprint", o.blueprint());
            t.putString("Dimension", o.dimension());
            t.putInt("X", o.x());
            t.putInt("Y", o.y());
            t.putInt("Z", o.z());
            t.putInt("Turns", o.turns());
            t.putBoolean("Free", o.free());
            t.putInt("Cursor", o.cursor());
            t.putString("Status", o.status().name());
            t.putString("WaitingFor", o.waitingFor());
            t.putInt("Placed", o.placed());
            list.add(t);
        }
        tag.put("Orders", list);
        return Versioned.stamp(tag, SaveFormats.WORK);
    }
}
