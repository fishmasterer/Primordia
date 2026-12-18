package dev.primordia.neoforge.work;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.work.WorkBoard;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The world's work orders (data/primordia_work.dat in the overworld). Orders change as they are built, so every change
 * to one goes through {@link #change} (or {@link #add}), which saves it; which worker is on which order is not saved.
 */
public final class WorkData extends WorldStore<WorkBoard> {
    public static final String NAME = "primordia_work";
    /** Finished and cancelled orders kept for the record. */
    static final int KEEP_CLOSED = 32;

    static final Codec<WorkOrder> ORDER = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Id").forGetter(WorkOrder::id),
            WorldCodecs.byId(Owner::parse, Owner::encode, "owner").fieldOf("Owner").forGetter(WorkOrder::owner),
            WorldCodecs.field(Codec.STRING, "Blueprint", "").forGetter(WorkOrder::blueprint),
            WorldCodecs.field(Codec.STRING, "Dimension", "").forGetter(WorkOrder::dimension),
            WorldCodecs.field(Codec.INT, "X", 0).forGetter(WorkOrder::x),
            WorldCodecs.field(Codec.INT, "Y", 0).forGetter(WorkOrder::y),
            WorldCodecs.field(Codec.INT, "Z", 0).forGetter(WorkOrder::z),
            WorldCodecs.field(Codec.INT, "Turns", 0).forGetter(WorkOrder::turns),
            WorldCodecs.field(Codec.BOOL, "Free", false).forGetter(WorkOrder::free),
            WorldCodecs.field(Codec.INT, "Cursor", 0).forGetter(WorkOrder::cursor),
            WorldCodecs.field(WorldCodecs.byName(WorkOrder.Status.class), "Status", WorkOrder.Status.ACTIVE).forGetter(WorkOrder::status),
            WorldCodecs.field(Codec.STRING, "WaitingFor", "").forGetter(WorkOrder::waitingFor),
            WorldCodecs.field(Codec.INT, "Placed", 0).forGetter(WorkOrder::placed)
    ).apply(i, WorkOrder::new));

    /** {@code Orders}: every open order and the newest {@value #KEEP_CLOSED} closed ones. */
    static final Codec<WorkBoard> CODEC = RecordCodecBuilder.<List<WorkOrder>>create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(ORDER), "Orders", List.of()).forGetter(l -> l)
    ).apply(i, l -> l)).xmap(l -> {
        WorkBoard b = new WorkBoard();
        l.forEach(b::restore);
        return b;
    }, b -> b.kept(KEEP_CLOSED));

    public static final Kind<WorkBoard, WorkData> KIND = WorldStore.kind(NAME, SaveFormats.WORK, CODEC, WorkBoard::new, WorkData::new)
            .copyOnWrite(WorkBoard::copy);
    public static final Factory<WorkData> FACTORY = KIND.factory();

    private WorkData(WorkBoard board) {
        super(KIND, board);
    }

    public static WorkData get(MinecraftServer server) {
        return KIND.get(server);
    }

    /** The board, to read and to assign workers (assignments are not saved). Change orders with {@link #change}. */
    public WorkBoard board() { return get(); }

    /** Places an order (see {@link WorkBoard#add}). */
    public Optional<WorkBoard.Refusal> add(WorkOrder order, int minSpacing) {
        return edit(b -> b.add(order, minSpacing));
    }

    /** Changes one order: a step built, waiting for materials, cancelled. */
    public void change(WorkOrder order, Consumer<WorkOrder> how) {
        edit(b -> {
            how.accept(order);
            return null;
        });
    }

    /** Changes the order with this id, if there is one. */
    public void change(UUID order, Consumer<WorkOrder> how) {
        get().get(order).ifPresent(o -> change(o, how));
    }
}
