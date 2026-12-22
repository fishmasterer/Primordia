package dev.primordia.neoforge.client;

import dev.primordia.core.galaxy.Clues;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.Jobs;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.List;

/**
 * A hunt's clues in words, for the hail screen and the galaxy map. The server sends each clue with the stars it names
 * ({@code Marks}): a name for those the team has charted, else the kind of landmark and which way it lies.
 */
final class ClueLines {
    private ClueLines() {}

    static List<String> of(CompoundTag row) {
        EmpireJob j = Jobs.read(row).orElse(null);
        if (j == null) return List.of();
        CompoundTag marks = row.getCompound("Marks");
        List<String> out = new ArrayList<>();
        for (Clues.Clue c : j.clues()) out.add(line(c, marks));
        return out;
    }

    static String line(Clues.Clue c, CompoundTag marks) {
        return switch (c.type()) {
            case RANGE -> Tidepool.tr("voyage.clue.range", c.lo(), c.hi(), star(c.a(), marks));
            case ABOUT -> Tidepool.tr("voyage.clue.about", c.lo(), star(c.a(), marks));
            case BETWEEN -> Tidepool.tr("voyage.clue.between", star(c.a(), marks), star(c.b(), marks));
            case CORE -> Tidepool.tr(c.lo() == 1 ? "voyage.clue.core_near" : "voyage.clue.core_far", star(c.a(), marks));
            case KIND -> Tidepool.tr("voyage.clue.kind", Tidepool.tr("voyage.star." + c.what()));
            case ORBIT -> Tidepool.tr("voyage.clue.orbit", c.lo());
            case CLIMATE -> Tidepool.tr("voyage.clue.climate." + c.what());
        };
    }

    /** A star a clue names: "the black hole Vey", or, uncharted, "an uncharted black hole, coreward". */
    private static String star(int address, CompoundTag marks) {
        CompoundTag m = marks.getCompound(String.valueOf(address));
        String mark = m.getString("Mark"), name = m.getString("Name");
        boolean landmark = java.util.Arrays.stream(Clues.Mark.values()).anyMatch(k -> k.id().equals(mark));
        if (!name.isEmpty()) return landmark ? Tidepool.tr("voyage.clue.mark." + mark, name) : name;
        String what = Tidepool.tr("voyage.clue.unnamed." + (landmark ? mark : "star"));
        return m.contains("Coreward") ? Tidepool.tr(m.getBoolean("Coreward") ? "voyage.clue.coreward" : "voyage.clue.rimward", what) : what;
    }
}
