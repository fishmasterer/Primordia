package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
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
        s.troop().ifPresent(k -> t.putString("Troop", k.id()));
        t.putInt("Size", s.size());
        t.putLongArray("Hurt", s.hurt());
        t.putUUID("Species", s.species());
        t.putString("Home", s.home().key());
        t.putInt("Xp", s.xp());
        t.putInt("Unpaid", s.unpaid());
        return t;
    }

    /** The squad in a tag, or nothing if it doesn't say who it is or where from. A rank nobody knows is a Levy, a troop nobody knows is worked out again. */
    public static Optional<Squad> read(CompoundTag t) {
        Optional<Claimant> home = Claimant.parse(t.getString("Home"));
        if (!t.hasUUID("Id") || !t.hasUUID("Species") || home.isEmpty()) return Optional.empty();
        Optional<Troop> troop = Troop.byId(t.getString("Troop"));
        Squad.Rank rank = Squad.Rank.byId(t.getString("Rank"));
        return Optional.of(new Squad(t.getUUID("Id"), rank, troop, t.getInt("Size"),
                Arrays.stream(t.getLongArray("Hurt")).boxed().toList(), t.getUUID("Species"), home.get(),
                t.contains("Xp") ? t.getInt("Xp") : learnt(rank, t.getInt("Wins"), t.getInt("Drill")), t.getInt("Unpaid")));
    }

    /** What a squad saved with the fights it had won and the days it had drilled has learnt: as far as it was on its way to the next rank. */
    private static int learnt(Squad.Rank rank, int wins, int drill) {
        double way = Math.max(wins / (1.0 + 2 * rank.ordinal()), rank == Squad.Rank.LEVY ? drill / 3.0 : 0);
        return (int) Math.round(SquadRules.needs(rank) * Math.max(0, Math.min(1, way)));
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
