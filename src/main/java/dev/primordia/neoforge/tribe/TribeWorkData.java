package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeGear;
import dev.primordia.core.tribe.TribeWork;
import dev.primordia.core.tribe.Weapon;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Each tribe's work settings ({@code primordia_tribe_work}): job counts, the current order, staked huts, and Auto, locked
 * counts, pins and the job order (v2). Kept apart from
 * {@link TribeSavedData} so the shared tribe record keeps its shape. A tribe with no entry gets the defaults.
 */
public final class TribeWorkData extends SavedData {
    public static final String NAME = "primordia_tribe_work";
    public static final Factory<TribeWorkData> FACTORY = new Factory<>(TribeWorkData::new, TribeWorkData::load, null);

    private final Map<UUID, TribeWork> work = new LinkedHashMap<>();

    public static TribeWorkData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** Tribes loaded from a save made before starting tools; they get theirs on first use. */
    private final java.util.Set<UUID> noStartTool = new java.util.HashSet<>();

    public TribeWork of(Tribe t) {
        if (noStartTool.remove(t.id())) {
            TribeWork old = work.get(t.id());
            if (old != null) put(old.withStartTool(HutKind.startingRole(t.copy().diet())));
        }
        return work.computeIfAbsent(t.id(), id -> TribeWork.fresh(id, t.copy().diet()));
    }

    /** Tribes with a giant's meat waiting for their next dusk feast ({@link TribeGiants#felled}). */
    private final java.util.Set<UUID> greatFeast = new java.util.HashSet<>();

    public boolean greatFeast(UUID tribe) { return greatFeast.contains(tribe); }

    /** Sets or takes away the great feast. The tribe has an entry here from its first work on. */
    public void greatFeast(UUID tribe, boolean waits) {
        if (waits ? greatFeast.add(tribe) : greatFeast.remove(tribe)) setDirty();
    }

    public void put(TribeWork w) {
        work.put(w.tribe(), w);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (TribeWork w : work.values()) {
            CompoundTag c = new CompoundTag();
            c.putUUID("Tribe", w.tribe());
            c.putString("Order", w.order().saved());
            CompoundTag targets = new CompoundTag();
            w.targets().forEach(targets::putInt);
            c.put("Targets", targets);
            ListTag huts = new ListTag();
            for (HutPlan h : w.huts()) {
                CompoundTag ht = new CompoundTag();
                ht.putString("Kind", h.kind().id());
                ht.putUUID("Order", h.order());
                ht.putBoolean("Done", h.done());
                if (h.repairing()) ht.putBoolean("Repair", true);
                if (h.helped() != 0) ht.putInt("Helped", h.helped());
                huts.add(ht);
            }
            c.put("Huts", huts);
            c.putString("StartTool", w.startTool());
            c.putBoolean("Auto", w.auto());
            ListTag locked = new ListTag();
            for (String j : w.locked()) locked.add(net.minecraft.nbt.StringTag.valueOf(j));
            c.put("Locked", locked);
            ListTag pins = new ListTag();
            w.pins().forEach((member, job) -> {
                CompoundTag pt = new CompoundTag();
                pt.putUUID("Member", member);
                pt.putString("Job", job);
                pins.add(pt);
            });
            c.put("Pins", pins);
            ListTag jobOrder = new ListTag();
            for (String j : w.savedJobOrder()) jobOrder.add(net.minecraft.nbt.StringTag.valueOf(j));
            c.put("JobOrder", jobOrder);
            if (!w.gear().equals(dev.primordia.core.tribe.TribeGear.NONE)) c.put("Gear", writeGear(w.gear()));
            if (greatFeast.contains(w.tribe())) c.putBoolean("GreatFeast", true);
            list.add(c);
        }
        tag.put("Work", list);
        tag.putInt("Version", 1);
        return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.TRIBE_WORK);
    }

    public static TribeWorkData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.TRIBE_WORK);
        TribeWorkData d = new TribeWorkData();
        for (Tag t : tag.getList("Work", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (!c.hasUUID("Tribe")) continue;
            Map<String, Integer> targets = new HashMap<>();
            CompoundTag tt = c.getCompound("Targets");
            for (String k : tt.getAllKeys()) targets.put(k, tt.getInt(k));
            List<HutPlan> huts = new ArrayList<>();
            for (Tag h : c.getList("Huts", Tag.TAG_COMPOUND)) {
                CompoundTag ht = (CompoundTag) h;
                if (!ht.hasUUID("Order")) continue;
                HutKind.parse(ht.getString("Kind")).ifPresent(k -> huts.add(new HutPlan(k, ht.getUUID("Order"), ht.getBoolean("Done"), ht.getBoolean("Repair"), ht.getInt("Helped"))));
            }
            java.util.Set<String> locked = new java.util.HashSet<>();
            for (Tag j : c.getList("Locked", Tag.TAG_STRING)) locked.add(j.getAsString());
            Map<UUID, String> pins = new HashMap<>();
            for (Tag pt : c.getList("Pins", Tag.TAG_COMPOUND)) {
                CompoundTag pc = (CompoundTag) pt;
                if (pc.hasUUID("Member") && !pc.getString("Job").isEmpty()) pins.put(pc.getUUID("Member"), pc.getString("Job"));
            }
            List<String> jobOrder = new ArrayList<>();
            for (Tag j : c.getList("JobOrder", Tag.TAG_STRING)) jobOrder.add(j.getAsString());
            d.work.put(c.getUUID("Tribe"), new TribeWork(c.getUUID("Tribe"), targets, TribeOrder.parse(c.getString("Order")), huts,
                    c.getString("StartTool"), c.getBoolean("Auto"), locked, pins, jobOrder, readGear(c.getCompound("Gear"))));
            if (c.getBoolean("GreatFeast")) d.greatFeast.add(c.getUUID("Tribe"));
            if (!c.contains("StartTool")) d.noStartTool.add(c.getUUID("Tribe"));
        }
        return d;
    }

    static CompoundTag writeGear(TribeGear g) {
        CompoundTag c = new CompoundTag();
        CompoundTag jobs = new CompoundTag();
        g.jobs().forEach((job, w) -> jobs.putString(job, w.id()));
        if (!jobs.isEmpty()) c.put("Jobs", jobs);
        CompoundTag designs = new CompoundTag();
        g.designs().forEach((w, d) -> designs.putString(w.id(), d));
        if (!designs.isEmpty()) c.put("Designs", designs);
        if (g.staff()) c.putBoolean("Staff", true);
        if (g.freeSpear()) c.putBoolean("FreeSpear", true);
        if (!g.drums().isEmpty()) {
            ListTag drums = new ListTag();
            for (TribeGear.Spot s : g.drums()) {
                CompoundTag d = new CompoundTag();
                d.putString("Dim", s.dim());
                d.putIntArray("Pos", new int[]{s.x(), s.y(), s.z()});
                drums.add(d);
            }
            c.put("Drums", drums);
        }
        if (g.toArms()) {
            c.putBoolean("ToArms", true);
            c.putString("Before", g.before().saved());
        }
        if (!g.demanded().isEmpty()) {
            CompoundTag d = new CompoundTag();
            g.demanded().forEach((r, day) -> d.putLong(r.toString(), day));
            c.put("Demanded", d);
        }
        // The firepit's last fed day (brief T4). Absent in older saves, which read as never fed: the fire is fed at the
        // next dusk if the stores hold logs, so no format step is needed.
        if (g.fueled() >= 0) c.putLong("Fueled", g.fueled());
        // The Tribe extras: pinned fishing spots, the Smoke Rack's stock and hunters' kill counts. All optional: an older
        // save has none and loads with no pins, an empty rack and no kills counted, so no format step is needed.
        if (!g.pins().isEmpty()) c.put("Pins", spots(g.pins()));
        if (g.smoked() > 0) c.putInt("Smoked", g.smoked());
        if (!g.hunts().isEmpty()) {
            CompoundTag h = new CompoundTag();
            g.hunts().forEach((m, n) -> h.putInt(m.toString(), n));
            c.put("Hunts", h);
        }
        g.champion().ifPresent(x -> {
            CompoundTag h = new CompoundTag();
            h.putUUID("Member", x.member());
            h.putString("Giant", x.giant());
            c.put("Champion", h);
        });
        return c;
    }

    private static ListTag spots(List<TribeGear.Spot> spots) {
        ListTag out = new ListTag();
        for (TribeGear.Spot s : spots) {
            CompoundTag d = new CompoundTag();
            d.putString("Dim", s.dim());
            d.putIntArray("Pos", new int[]{s.x(), s.y(), s.z()});
            out.add(d);
        }
        return out;
    }

    private static List<TribeGear.Spot> readSpots(CompoundTag c, String key) {
        List<TribeGear.Spot> out = new ArrayList<>();
        for (Tag t : c.getList(key, Tag.TAG_COMPOUND)) {
            CompoundTag d = (CompoundTag) t;
            int[] p = d.getIntArray("Pos");
            if (p.length == 3) out.add(new TribeGear.Spot(d.getString("Dim"), p[0], p[1], p[2]));
        }
        return out;
    }

    /** For tests: the gear as it is saved. */
    public static CompoundTag writeGearForTests(TribeGear g) {
        return writeGear(g);
    }

    public static TribeGear readGear(CompoundTag c) {
        Map<String, Weapon> jobs = new HashMap<>();
        CompoundTag jt = c.getCompound("Jobs");
        for (String k : jt.getAllKeys()) Weapon.parse(jt.getString(k)).ifPresent(w -> jobs.put(k, w));
        java.util.Map<Weapon, String> designs = new java.util.EnumMap<>(Weapon.class);
        CompoundTag gt = c.getCompound("Designs");
        for (String k : gt.getAllKeys()) Weapon.parse(k).ifPresent(w -> designs.put(w, gt.getString(k)));
        List<TribeGear.Spot> drums = new ArrayList<>();
        for (Tag t : c.getList("Drums", Tag.TAG_COMPOUND)) {
            CompoundTag d = (CompoundTag) t;
            int[] p = d.getIntArray("Pos");
            if (p.length == 3) drums.add(new TribeGear.Spot(d.getString("Dim"), p[0], p[1], p[2]));
        }
        Map<UUID, Long> demanded = new HashMap<>();
        CompoundTag dt = c.getCompound("Demanded");
        for (String k : dt.getAllKeys()) {
            try {
                demanded.put(UUID.fromString(k), dt.getLong(k));
            } catch (IllegalArgumentException ignored) {
                // a hand-edited key: skip it
            }
        }
        Map<UUID, Integer> hunts = new HashMap<>();
        CompoundTag ht = c.getCompound("Hunts");
        for (String k : ht.getAllKeys()) {
            try {
                hunts.put(UUID.fromString(k), ht.getInt(k));
            } catch (IllegalArgumentException ignored) {
                // a hand-edited key: skip it
            }
        }
        CompoundTag ch = c.getCompound("Champion");
        var champion = ch.hasUUID("Member") ? java.util.Optional.of(new TribeGear.Champion(ch.getUUID("Member"), ch.getString("Giant"))) : java.util.Optional.<TribeGear.Champion>empty();
        return new TribeGear(jobs, c.getBoolean("Staff"), c.getBoolean("FreeSpear"), drums, c.getBoolean("ToArms"),
                TribeOrder.parse(c.getString("Before")), demanded, c.contains("Fueled") ? c.getLong("Fueled") : -1,
                readSpots(c, "Pins"), c.getInt("Smoked"), hunts, designs, champion);
    }
}
