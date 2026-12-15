package dev.primordia.neoforge.team;

import dev.primordia.core.team.TeamRoster;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The world's Primordia teams (data/primordia_teams.dat in the overworld), plus each member's last known name and level. */
public final class TeamSavedData extends SavedData {
    public static final String NAME = "primordia_teams";
    public static final Factory<TeamSavedData> FACTORY = new Factory<>(TeamSavedData::new, TeamSavedData::load, null);

    final TeamRoster roster = new TeamRoster();
    final Map<UUID, String> names = new HashMap<>();
    final Map<UUID, Integer> levels = new HashMap<>();

    static TeamSavedData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.TEAMS);
        TeamSavedData d = new TeamSavedData();
        for (Tag t : tag.getList("Teams", Tag.TAG_COMPOUND)) {
            CompoundTag team = (CompoundTag) t;
            List<UUID> members = new ArrayList<>();
            for (Tag m : team.getList("Members", Tag.TAG_INT_ARRAY)) members.add(NbtUtils.loadUUID(m));
            d.roster.restore(team.getUUID("Id"), members);
        }
        for (Tag t : tag.getList("Known", Tag.TAG_COMPOUND)) {
            CompoundTag k = (CompoundTag) t;
            UUID id = k.getUUID("Id");
            d.names.put(id, k.getString("Name"));
            d.levels.put(id, k.getInt("Level"));
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag teams = new ListTag();
        roster.teams().forEach((id, members) -> {
            CompoundTag team = new CompoundTag();
            team.putUUID("Id", id);
            ListTag list = new ListTag();
            for (UUID m : members) list.add(NbtUtils.createUUID(m));
            team.put("Members", list);
            teams.add(team);
        });
        tag.put("Teams", teams);
        ListTag known = new ListTag();
        for (var members : roster.teams().values()) {
            for (UUID m : members) {
                CompoundTag k = new CompoundTag();
                k.putUUID("Id", m);
                k.putString("Name", names.getOrDefault(m, "?"));
                k.putInt("Level", levels.getOrDefault(m, 1));
                known.add(k);
            }
        }
        tag.put("Known", known);
        return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.TEAMS);
    }
}
