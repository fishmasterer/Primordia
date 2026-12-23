package dev.primordia.core.galaxy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The stars a team knows, as the server sends them to the galaxy map: about 25 bytes for a star that is only seen, so a
 * team that knows thousands still gets its map in one go. Both sides are the same version, so there is no number for it.
 */
public final class StarChart {
    private StarChart() {}

    /**
     * What the map is told of one star.
     *
     * @param role   its part in the story ({@link Star.Role#id}), "" for most
     * @param name   "" until the team has charted it; then what follows is known too
     * @param holder the empire or town that holds it, or ""
     * @param link   the black hole this one leads to, or -1
     * @param worlds what can be landed on there ({@link StarSystem#packWorlds})
     * @param giants its gas giants ({@link StarSystem#packGiants})
     * @param by     who charted it first, and {@code day} when; "" if nobody is written down
     * @param people some team has seen a people there
     * @param sick   the sickness a planet there has, or ""
     * @param gone   the planets there that were broken for good, by index
     */
    public record Row(int address, double x, double y, Star.Kind kind, String role, String name, String holder, int link, int[] worlds, int[] giants, String by, long day,
                      boolean people, String sick, int[] gone) {
        public boolean charted() {
            return !name.isEmpty();
        }
    }

    public static byte[] write(List<Row> rows) {
        Map<String, Integer> words = new HashMap<>(Map.of("", 0));
        List<String> list = new ArrayList<>(List.of(""));
        for (Star.Role role : Star.Role.values()) if (words.putIfAbsent(role.id, list.size()) == null) list.add(role.id); // the roles, then the holders: both are short numbers below
        for (Row r : rows) if (words.putIfAbsent(r.holder, list.size()) == null) list.add(r.holder);
        for (Row r : rows) for (String s : new String[]{r.by, r.sick}) if (words.putIfAbsent(s, list.size()) == null) list.add(s);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(rows.size() * 28 + 64);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(list.size());
            for (String s : list) out.writeUTF(s);
            out.writeInt(rows.size());
            for (Row r : rows) {
                out.writeInt(r.address);
                out.writeDouble(r.x); // whole, so the map finds the same distances as the server
                out.writeDouble(r.y);
                out.writeByte(r.kind.ordinal() | (r.charted() ? 0x80 : 0));
                out.writeByte(words.get(r.role));
                out.writeShort(words.get(r.holder));
                if (!r.charted()) continue;
                out.writeUTF(r.name);
                out.writeInt(r.link);
                for (int[] some : new int[][]{r.worlds, r.giants}) {
                    out.writeByte(some.length);
                    for (int o : some) out.writeInt(o);
                }
                out.writeInt(words.get(r.by));
                out.writeLong(r.day);
                out.writeBoolean(r.people);
                out.writeInt(words.get(r.sick));
                out.writeByte(r.gone.length);
                for (int g : r.gone) out.writeByte(g);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    public static List<Row> read(byte[] bytes) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            String[] words = new String[in.readInt()];
            for (int i = 0; i < words.length; i++) words[i] = in.readUTF();
            int n = in.readInt();
            List<Row> out = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                int address = in.readInt();
                double x = in.readDouble(), y = in.readDouble();
                int kind = in.readByte();
                String role = words[in.readUnsignedByte()], holder = words[in.readUnsignedShort()];
                Star.Kind k = Star.Kind.values()[kind & 0x7F];
                if (kind >= 0) {
                    out.add(new Row(address, x, y, k, role, "", holder, -1, new int[0], new int[0], "", 0, false, "", new int[0]));
                    continue;
                }
                String name = in.readUTF();
                int link = in.readInt();
                int[][] some = new int[2][];
                for (int which = 0; which < 2; which++) {
                    some[which] = new int[in.readUnsignedByte()];
                    for (int j = 0; j < some[which].length; j++) some[which][j] = in.readInt();
                }
                String by = words[in.readInt()];
                long day = in.readLong();
                boolean people = in.readBoolean();
                String sick = words[in.readInt()];
                int[] gone = new int[in.readUnsignedByte()];
                for (int j = 0; j < gone.length; j++) gone[j] = in.readUnsignedByte();
                out.add(new Row(address, x, y, k, role, name, holder, link, some[0], some[1], by, day, people, sick, gone));
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
