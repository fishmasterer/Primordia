package dev.primordia.neoforge.wild.events;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.wild.events.EventLedger;
import dev.primordia.core.wild.events.WildEventKind;
import dev.primordia.core.wild.events.WildEvents;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.server.MinecraftServer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * World data {@code primordia_wild_events}: the {@link EventLedger}. Kept with the overworld, so cooldowns hold for
 * places nobody is near, and an event cut short by a crash is ended cleanly on the next start.
 */
public final class WildEventData extends WorldStore<EventLedger> {
    public static final String NAME = "primordia_wild_events";

    private static final Codec<WildEventKind> KIND = WorldCodecs.byId(WildEventKind::byId, WildEventKind::id, "wild event");

    private static final Codec<EventLedger.Running> RUNNING = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(Codec.STRING, "Area", "0,0").forGetter(r -> WildEvents.key(r.area())),
            KIND.fieldOf("Kind").forGetter(EventLedger.Running::kind),
            WorldCodecs.field(Codec.STRING, "Dim", "minecraft:overworld").forGetter(EventLedger.Running::dim),
            WorldCodecs.field(WorldCodecs.XYZ, "Pos", new int[3]).forGetter(r -> new int[]{r.x(), r.y(), r.z()}),
            WorldCodecs.field(Codec.LONG, "Started", 0L).forGetter(EventLedger.Running::startedAt),
            WorldCodecs.field(Codec.LONG, "Ends", 0L).forGetter(EventLedger.Running::endsAt),
            WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID_TEXT), "Creatures", List.of()).forGetter(EventLedger.Running::creatures)
    ).apply(i, (area, kind, dim, pos, started, ends, creatures) -> {
        Long a = WildEvents.parse(area);
        return new EventLedger.Running(a == null ? 0 : a, kind, dim, pos[0], pos[1], pos[2], started, ends, creatures);
    }));

    private static final Codec<EventLedger.Shard> SHARD = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(Codec.STRING, "Dim", "minecraft:overworld").forGetter(EventLedger.Shard::dim),
            WorldCodecs.field(WorldCodecs.XYZ, "Pos", new int[3]).forGetter(s -> new int[]{s.x(), s.y(), s.z()}),
            WorldCodecs.field(Codec.LONG, "Placed", 0L).forGetter(EventLedger.Shard::placedAt)
    ).apply(i, (dim, pos, placed) -> new EventLedger.Shard(dim, pos[0], pos[1], pos[2], placed)));

    private static final Codec<EventLedger.Taken> TAKEN = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(Codec.STRING, "Species", "").forGetter(EventLedger.Taken::species),
            WorldCodecs.field(Codec.STRING, "Name", "").forGetter(EventLedger.Taken::name),
            dev.primordia.neoforge.data.GenomeCodecs.GENOME.fieldOf("Body").forGetter(EventLedger.Taken::body),
            WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(EventLedger.Taken::day),
            WorldCodecs.field(Codec.STRING, "Dim", "minecraft:overworld").forGetter(EventLedger.Taken::dim),
            WorldCodecs.field(Codec.INT, "X", 0).forGetter(EventLedger.Taken::x),
            WorldCodecs.field(Codec.INT, "Z", 0).forGetter(EventLedger.Taken::z)
    ).apply(i, EventLedger.Taken::new));

    static final Codec<EventLedger> CODEC = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, Codec.LONG), "LastDay", Map.of()).forGetter(EventLedger::lastDay),
            WorldCodecs.field(WorldCodecs.list(RUNNING), "Running", List.of()).forGetter(l -> List.copyOf(l.running().values())),
            WorldCodecs.field(WorldCodecs.list(SHARD), "Shards", List.of()).forGetter(EventLedger::shards),
            WorldCodecs.field(WorldCodecs.list(TAKEN), "Taken", List.of()).forGetter(EventLedger::taken)
    ).apply(i, (days, running, shards, taken) -> {
        Map<Long, EventLedger.Running> byArea = new HashMap<>();
        for (EventLedger.Running r : running) byArea.put(r.area(), r);
        return new EventLedger(days, byArea, shards, taken);
    }));

    /** Reads a saved ledger (for the save tests): an entry it can't read is dropped, never the whole ledger. */
    public static EventLedger read(net.minecraft.nbt.Tag tag) {
        return CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag).getOrThrow();
    }

    public static net.minecraft.nbt.Tag write(EventLedger l) {
        return CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, l).getOrThrow();
    }

    public static final Kind<EventLedger, WildEventData> KIND_OF = WorldStore.kind(NAME, SaveFormats.WILD_EVENTS, CODEC, () -> EventLedger.EMPTY, WildEventData::new);
    public static final Factory<WildEventData> FACTORY = KIND_OF.factory();

    private WildEventData(EventLedger ledger) {
        super(KIND_OF, ledger);
    }

    public static WildEventData get(MinecraftServer server) {
        return KIND_OF.get(server);
    }
}
