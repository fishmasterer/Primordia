package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.claim.Claimant;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Squads as they are saved, wherever they are kept. Whoever keeps them has the save format, and its version. */
public final class SquadNbt {
    private SquadNbt() {}

    public static CompoundTag write(Squad s) {
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", s.id());
        t.putString("Rank", s.rank().name());
        s.kind().ifPresent(k -> t.putString("Kind", k.name()));
        t.putInt("Size", s.size());
        t.putLongArray("Hurt", s.hurt());
        t.putUUID("Species", s.species());
        t.putString("Home", s.home().key());
        t.putInt("Wins", s.wins());
        t.putInt("Drill", s.drill());
        t.putInt("Unpaid", s.unpaid());
        if (s.branch() > 0) t.putInt("Branch", s.branch());
        return t;
    }

    /** The squad in a tag, or nothing if it doesn't say who it is or where from. A rank nobody knows is a Levy, a kind nobody knows is none yet. */
    public static Optional<Squad> read(CompoundTag t) {
        Optional<Claimant> home = Claimant.parse(t.getString("Home"));
        if (!t.hasUUID("Id") || !t.hasUUID("Species") || home.isEmpty()) return Optional.empty();
        Optional<GuardRules.Kit> kind = Arrays.stream(GuardRules.Kit.values()).filter(k -> k.name().equals(t.getString("Kind"))).findFirst();
        return Optional.of(new Squad(t.getUUID("Id"), Squad.Rank.byId(t.getString("Rank")), kind, t.getInt("Size"),
                Arrays.stream(t.getLongArray("Hurt")).boxed().toList(), t.getUUID("Species"), home.get(),
                t.getInt("Wins"), t.getInt("Drill"), t.getInt("Unpaid"), t.getInt("Branch")));
    }

    public static ListTag writeAll(Collection<Squad> squads) {
        ListTag l = new ListTag();
        for (Squad s : squads) l.add(write(s));
        return l;
    }

    public static List<Squad> readAll(CompoundTag tag, String key) {
        List<Squad> out = new ArrayList<>();
        for (Tag x : tag.getList(key, Tag.TAG_COMPOUND)) read((CompoundTag) x).ifPresent(out::add);
        return out;
    }
}
