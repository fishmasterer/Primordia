package dev.primordia.neoforge.civ;

import dev.primordia.neoforge.network.OpenTownHallPayload;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;

/**
 * What the Town Chest's screen shows beside its slots (0.24.6 playtest: "the town chest should have a better ui
 * because it's confusing what can be put in"): the town it feeds, today's intake of each good against its cap, and
 * the next town level's cost. Sent when the chest is opened, then again whenever it changes while open.
 *
 * @param town  the town whose land it stands on, or "" off town land (then it is a plain chest)
 * @param goods food, materials and wealth: held, taken in today, today's cap
 * @param level the town's level now; {@code next} the next level's cost lines, empty at the top
 * @param tribe the land is a tribe's with no town yet: only food goes in, to the tribe's store
 * @param note  why items are waiting in the chest now (store full, today's intake reached), or ""
 */
public record TownChestPanel(String town, List<OpenTownHallPayload.Good> goods, int level, List<OpenTownHallPayload.Check> next,
                             boolean tribe, String note) {
    public static final TownChestPanel EMPTY = new TownChestPanel("", List.of(), 0, List.of(), false, "");

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(town);
        buf.writeVarInt(goods.size());
        for (var g : goods) {
            buf.writeUtf(g.id());
            buf.writeVarLong(g.amount());
            buf.writeVarInt(g.today());
            buf.writeVarInt(g.cap());
        }
        buf.writeVarInt(level);
        buf.writeVarInt(next.size());
        for (var c : next) {
            buf.writeUtf(c.label());
            buf.writeBoolean(c.met());
        }
        buf.writeBoolean(tribe);
        buf.writeUtf(note);
    }

    public static TownChestPanel read(FriendlyByteBuf buf) {
        String town = buf.readUtf();
        int n = buf.readVarInt();
        List<OpenTownHallPayload.Good> goods = new ArrayList<>();
        for (int i = 0; i < n; i++) goods.add(new OpenTownHallPayload.Good(buf.readUtf(), buf.readVarLong(), buf.readVarInt(), buf.readVarInt()));
        int level = buf.readVarInt();
        int m = buf.readVarInt();
        List<OpenTownHallPayload.Check> next = new ArrayList<>();
        for (int i = 0; i < m; i++) next.add(new OpenTownHallPayload.Check(buf.readUtf(), buf.readBoolean()));
        boolean tribe = buf.readBoolean();
        String note = buf.readUtf();
        return new TownChestPanel(town, goods, level, next, tribe, note);
    }
}
