package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.sheet.SheetRow;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.data.GenomeCodecs;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** How a sheet's numbers cross to the client: its rows with their causes, and who runs the place. */
public final class SheetTags {
    private SheetTags() {}

    /**
     * A row as it is shown.
     *
     * @param most what a full bar is, or 0 for a row with none
     * @param sub  the line under its name: the end of its lang key, and its number
     * @param note what to know about it, under its causes: the end of a lang key, and its number; "" for none
     * @param word what it looks like from outside, a lang key, where the town doesn't know the number; else ""
     */
    public record Shown(SheetRow row, double most, String sub, int subN, String note, int noteN, String word) {
        public Shown(SheetRow row, double most, String sub, int subN, String note, int noteN) {
            this(row, most, sub, subN, note, noteN, "");
        }

        /** One that is only seen from outside. */
        public static Shown rough(SheetRow.Kind kind, String word) {
            return new Shown(new SheetRow(kind, 0, 0, SheetRow.NOWHERE, List.of()), 0, "", 0, "", 0, word);
        }
    }

    public static ListTag rows(List<Shown> rows) {
        ListTag l = new ListTag();
        for (Shown s : rows) {
            CompoundTag c = new CompoundTag();
            c.putString("Kind", s.row().kind().name());
            c.putDouble("Value", s.row().value());
            c.putDouble("Change", s.row().change());
            c.putDouble("Heading", s.row().heading());
            c.put("Causes", causes(s.row().causes()));
            c.putDouble("Most", s.most());
            c.putString("Sub", s.sub());
            c.putInt("SubN", s.subN());
            c.putString("Note", s.note());
            c.putInt("NoteN", s.noteN());
            c.putString("Word", s.word());
            l.add(c);
        }
        return l;
    }

    public static List<Shown> rows(CompoundTag sheet) {
        List<Shown> out = new ArrayList<>();
        for (Tag x : sheet.getList("Rows", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            out.add(new Shown(new SheetRow(SheetRow.Kind.valueOf(c.getString("Kind")), c.getDouble("Value"), c.getDouble("Change"), c.getDouble("Heading"), causes(c, "Causes")),
                    c.getDouble("Most"), c.getString("Sub"), c.getInt("SubN"), c.getString("Note"), c.getInt("NoteN"), c.getString("Word")));
        }
        return out;
    }

    public static ListTag causes(List<SheetRow.Cause> causes) {
        ListTag l = new ListTag();
        for (SheetRow.Cause x : causes) {
            CompoundTag c = new CompoundTag();
            c.putString("Key", x.key());
            c.putDouble("N", x.n());
            c.putIntArray("Args", x.args());
            l.add(c);
        }
        return l;
    }

    public static List<SheetRow.Cause> causes(CompoundTag from, String key) {
        List<SheetRow.Cause> out = new ArrayList<>();
        for (Tag x : from.getList(key, Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            out.add(SheetRow.Cause.of(c.getString("Key"), c.getDouble("N"), c.getIntArray("Args")));
        }
        return out;
    }

    /** Somebody with a name and a body. */
    public static CompoundTag person(String name, Optional<Genome> body) {
        CompoundTag c = new CompoundTag();
        c.putString("Name", name);
        body.flatMap(b -> GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, b).result()).ifPresent(b -> c.put("Body", b));
        return c;
    }

    public static Optional<Genome> body(CompoundTag person) {
        return person.contains("Body") ? GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, person.get("Body")).result() : Optional.empty();
    }
}
