package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Glass;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** The Crossing board in words, in the galaxy map's panel while the Kiln is picked: the drive, then the four lines ({@code CrossingRules}). */
final class CrossingLines {
    private CrossingLines() {}

    private static final int GOOD = 0xFF8FE08A, WARN = 0xFFFF9A7A;

    static void draw(Glass.Column c, CompoundTag board) {
        if (board.isEmpty()) return;
        c.gap(3);
        c.words(tr("title"), Glass.GOLD);
        c.words(tr(board.getString("Drive"), args(board.getList("DriveArgs", Tag.TAG_STRING))), board.getBoolean("Open") ? GOOD : WARN);
        if (board.getInt("Warps") > 0) c.words(tr("away", board.getInt("Warps")), Glass.TEXT);
        for (Tag t : board.getList("Lines", Tag.TAG_COMPOUND)) {
            CompoundTag line = (CompoundTag) t;
            c.gap(2);
            c.words(tr("line." + line.getString("Id")), line.getBoolean("Strong") ? GOOD : WARN);
            c.words(tr(line.getString("Says"), args(line.getList("Args", Tag.TAG_STRING))), Glass.TEXT);
        }
        c.gap(2);
        c.words(tr("odds." + board.getString("Odds")), Glass.BRIGHT);
    }

    private static String tr(String key, Object... args) {
        return Tidepool.tr("voyage.crossing." + key, args);
    }

    private static Object[] args(ListTag l) {
        return l.stream().map(Tag::getAsString).toArray();
    }
}
