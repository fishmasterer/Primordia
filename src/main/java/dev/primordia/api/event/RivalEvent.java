package dev.primordia.api.event;

import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.MoveRules;
import dev.primordia.core.civ.rival.RivalMove;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;

import javax.annotation.Nullable;
import java.util.UUID;

/** What a rival nation means to do and how far it has come (Civilization stage). Posted once it is saved. */
public abstract class RivalEvent extends Event {
    private final MinecraftServer server;
    private final UUID nation, from;

    protected RivalEvent(MinecraftServer server, UUID nation, UUID from) {
        this.server = server;
        this.nation = nation;
        this.from = from;
    }

    public MinecraftServer getServer() { return server; }

    /** The nation's id: its civilization's, or its only city's. */
    public UUID getNation() { return nation; }

    /** The city of that nation it starts from. */
    public UUID getFrom() { return from; }

    /** A move against a town's side is at another stage. */
    public static final class Moved extends RivalEvent {
        /** The move's own id, the town it is against, and the city it is for, which is the town's id for a first town. */
        public final UUID move, town, target;
        public final Bar way;
        /** Null for one that has only just been chosen. */
        @Nullable
        public final RivalMove.Stage was;
        public final RivalMove.Stage now;
        /** How much of what it had there at most the nation still has, 0 to 1. */
        public final double left;

        public Moved(MinecraftServer s, UUID nation, RivalMove m, @Nullable RivalMove.Stage was, RivalMove.Stage now, double left) {
            super(s, nation, m.from());
            this.move = m.id();
            this.town = m.town();
            this.target = m.target();
            this.way = m.way();
            this.was = was;
            this.now = now;
            this.left = left;
        }
    }

    /** A nation's ruler, who sits in {@link #getFrom()}, has set it against another side, or against nobody any more. A side is a town's id, or its first city's. */
    public static final class NemesisChosen extends RivalEvent {
        @Nullable
        public final UUID was, now;

        public NemesisChosen(MinecraftServer s, UUID nation, UUID seat, @Nullable UUID was, @Nullable UUID now) {
            super(s, nation, seat);
            this.was = was;
            this.now = now;
        }
    }

    /** The ruler of a nation with one city left, {@link #getFrom()}, has come to a town with an offer, or it is over. */
    public static final class Offered extends RivalEvent {
        /** The offer's own id, and the town it is made to. */
        public final UUID id, town;
        public final MoveRules.Offer offer;
        /** Whether it stands now. {@code agreed} says of one that is over that there is a treaty now, or the city is the town's. */
        public final boolean open, agreed;

        public Offered(MinecraftServer s, UUID nation, UUID city, UUID id, UUID town, MoveRules.Offer offer, boolean open, boolean agreed) {
            super(s, nation, city);
            this.id = id;
            this.town = town;
            this.offer = offer;
            this.open = open;
            this.agreed = agreed;
        }
    }

    /** The city {@link #getFrom()} shores up against the way a city near it was won, once or twice over; {@code times} 0 says it has stopped. */
    public static final class Shored extends RivalEvent {
        /** What it is shown under, the same for a city every time. */
        public final UUID id;
        public final Bar way;
        public final int times;

        public Shored(MinecraftServer s, UUID nation, UUID city, UUID id, Bar way, int times) {
            super(s, nation, city);
            this.id = id;
            this.way = way;
            this.times = times;
        }
    }
}
