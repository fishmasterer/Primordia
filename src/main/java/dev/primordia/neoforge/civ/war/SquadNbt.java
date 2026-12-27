package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Troop;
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
        return Optional.of(new Squad(t.getUUID("Id"), Squad.Rank.byId(t.getString("Rank")), troop, t.getInt("Size"),
                Arrays.stream(t.getLongArray("Hurt")).boxed().toList(), t.getUUID("Species"), home.get(),
                t.getInt("Xp"), t.getInt("Unpaid")));
    }

    public static ListTag writeAll(Collection<Squad> squads) {
        ListTag l = new ListTag();
        for (Squad s : squads) l.add(write(s));
        return l;
    }

    /** What recent events add to morale. It was a whole number before 0.42, and one that is whole is still saved as one. */
    public static void writeSpirit(CompoundTag tag, double spirit) {
        if (spirit == Math.rint(spirit)) tag.putInt("Spirit", (int) spirit);
        else tag.putDouble("Spirit", spirit);
    }

    /** Captives beside the troops who hold them. */
    public static void writeCaptives(CompoundTag tag, Captives c) {
        if (!c.held().isEmpty()) tag.put("Captives", writeAll(c.held().stacks()));
        if (!c.willing().isEmpty()) tag.put("Willing", writeAll(c.willing().stacks()));
    }

    public static Captives readCaptives(CompoundTag tag) {
        return new Captives(new Roster(readAll(tag, "Captives")), new Roster(readAll(tag, "Willing")));
    }

    public static List<Squad> readAll(CompoundTag tag, String key) {
        List<Squad> out = new ArrayList<>();
        for (Tag x : tag.getList(key, Tag.TAG_COMPOUND)) read((CompoundTag) x).ifPresent(out::add);
        return out;
    }
}
