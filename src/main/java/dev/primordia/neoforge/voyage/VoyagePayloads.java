package dev.primordia.neoforge.voyage;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Voyage's messages: the galaxy map and the exposure meter. The server checks every jump again. */
public final class VoyagePayloads {
    private VoyagePayloads() {}

    /**
     * Server → client: open the galaxy map. {@code chart} holds the energy, tank, drive level, where the ship is, each
     * planet's cover against the pilot's body ({@link Jumps#chart}) and the stars the pilot's team knows
     * ({@link Galaxies#chart}). The planets themselves are synced content.
     */
    public record Chart(CompoundTag chart) implements CustomPacketPayload {
        public static final Type<Chart> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "star_chart"));
        public static final StreamCodec<ByteBuf, Chart> STREAM_CODEC = ByteBufCodecs.TRUSTED_COMPOUND_TAG.map(Chart::new, Chart::chart);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: what the planets of the star the ship is at show from orbit ({@link Landings#scan}), once they are worked out. For a map that is open. */
    public record Scan(CompoundTag planets) implements CustomPacketPayload {
        public static final Type<Scan> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planet_scan"));
        public static final StreamCodec<ByteBuf, Scan> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(Scan::new, Scan::planets);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: the pilot at the ceiling asks for the chart (they climbed into the clouds). */
    public record AskChart(int unused) implements CustomPacketPayload {
        public static final Type<AskChart> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ask_star_chart"));
        public static final StreamCodec<ByteBuf, AskChart> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(AskChart::new, AskChart::unused);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: jump to this planet id, "home", or a star as "#" and its address ({@link Galaxies#STAR}). */
    public record Jump(String target) implements CustomPacketPayload {
        public static final Type<Jump> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "jump"));
        public static final StreamCodec<ByteBuf, Jump> STREAM_CODEC = ByteBufCodecs.stringUtf8(128).map(Jump::new, Jump::target);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the exposure meter, 0 to 1, and the hazard filling it ("" once it is empty and you are out of its reach). */
    public record Exposure(float meter, String hazard) implements CustomPacketPayload {
        public static final Type<Exposure> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "exposure"));
        public static final StreamCodec<ByteBuf, Exposure> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, Exposure::meter, ByteBufCodecs.stringUtf8(32), Exposure::hazard, Exposure::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: the Kiln's forge speaks ({@link Kiln#speak}). {@code scene} holds its {@code Lines}, each a lang
     * key under {@code primordia.kiln.voice.} with its {@code Args}, and the Kindling's charges {@code Left}.
     */
    public record KilnScene(CompoundTag scene) implements CustomPacketPayload {
        public static final Type<KilnScene> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "kiln_scene"));
        public static final StreamCodec<ByteBuf, KilnScene> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(KilnScene::new, KilnScene::scene);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the journal's Planets tab ({@link PlanetLife#page}), sent just before the journal's pages. */
    public record PlanetPages(CompoundTag pages) implements CustomPacketPayload {
        public static final Type<PlanetPages> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planet_pages"));
        public static final StreamCodec<ByteBuf, PlanetPages> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(PlanetPages::new, PlanetPages::pages);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: open the Shipyard at a pad, with the pilot's ship ({@code ShipLayout.encode}), what they have found
     * (the unlocks of modules and tools), the energy in the tank, who and what is aboard, and the yard: whose ship it is, what
     * it owes ({@code ShipRecord.owed}), a plan to start from, and for the owner the hangar and the crew ({@code Voyage.openEditor}).
     */
    public record ShipEditor(net.minecraft.core.BlockPos pos, String design, java.util.List<String> found, int fuel, Aboard aboard,
                             CompoundTag yard) implements CustomPacketPayload {
        public static final Type<ShipEditor> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_editor"));
        public static final StreamCodec<ByteBuf, ShipEditor> STREAM_CODEC = StreamCodec.composite(
                net.minecraft.core.BlockPos.STREAM_CODEC, ShipEditor::pos, ByteBufCodecs.stringUtf8(dev.primordia.core.voyage.ship.ShipLayout.MAX_CODE * 2), ShipEditor::design,
                ByteBufCodecs.stringUtf8(64).apply(ByteBufCodecs.list(64)), ShipEditor::found, ByteBufCodecs.VAR_INT, ShipEditor::fuel,
                Aboard.STREAM_CODEC, ShipEditor::aboard,
                ByteBufCodecs.COMPOUND_TAG, ShipEditor::yard, ShipEditor::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Who and what is aboard a parked ship: people in its seats, slots with items in, and slots its creatures take. */
    public record Aboard(int crew, int stacks, int creatures) {
        public static final StreamCodec<ByteBuf, Aboard> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Aboard::crew, ByteBufCodecs.VAR_INT, Aboard::stacks, ByteBufCodecs.VAR_INT, Aboard::creatures, Aboard::new);
    }

    /** Client → server: build this design on this ship, parked at this pad, or a new ship of mine. The server checks everything again. */
    public record Refit(net.minecraft.core.BlockPos pos, java.util.UUID owner, String design, boolean fresh) implements CustomPacketPayload {
        public static final Type<Refit> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_refit"));
        public static final StreamCodec<ByteBuf, Refit> STREAM_CODEC = StreamCodec.composite(
                net.minecraft.core.BlockPos.STREAM_CODEC, Refit::pos, net.minecraft.core.UUIDUtil.STREAM_CODEC, Refit::owner,
                ByteBufCodecs.stringUtf8(dev.primordia.core.voyage.ship.ShipLayout.MAX_CODE * 2), Refit::design, ByteBufCodecs.BOOL, Refit::fresh, Refit::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Client → server: something else done in the Shipyard or at the dry dock ({@link Hangars#act}).
     *
     * @param act   swap or scrap (row {@code n} of the hangar, {@code text} its design), plan ({@code text} the design to write
     *              down), fly or rebuild ({@code text} who may), name or unname ({@code text} a player), lay (the landing deck for class {@code text},
     *              with {@code n} 0 only shown in the world), or stop
     * @param owner whose ship is meant, for stop
     */
    public record Yard(net.minecraft.core.BlockPos pos, java.util.UUID owner, String act, String text, int n) implements CustomPacketPayload {
        public static final Type<Yard> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_yard"));
        public static final StreamCodec<ByteBuf, Yard> STREAM_CODEC = StreamCodec.composite(
                net.minecraft.core.BlockPos.STREAM_CODEC, Yard::pos, net.minecraft.core.UUIDUtil.STREAM_CODEC, Yard::owner, ByteBufCodecs.stringUtf8(16), Yard::act,
                ByteBufCodecs.stringUtf8(dev.primordia.core.voyage.ship.ShipLayout.MAX_CODE * 2), Yard::text, ByteBufCodecs.VAR_INT, Yard::n, Yard::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: who crews the ship someone is in and who else could ({@link Berths#open}). {@code Crew} and {@code Could} are rows
     * with Id, Name, Body, Job and Pips.
     */
    public record Shipmates(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Shipmates> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "shipmates"));
        public static final StreamCodec<ByteBuf, Shipmates> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Shipmates::tag, Shipmates::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: what the Galley's cooking screen shows ({@link Galleys}): the meal eaten, what the hold has of each need in the order of
     * {@code Meal.values()}, the world outside and what gets to the player there. {@code Open}: with where the stove is, for a screen that opens.
     */
    public record Kitchen(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Kitchen> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_kitchen"));
        public static final StreamCodec<ByteBuf, Kitchen> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Kitchen::tag, Kitchen::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: cook this meal at the stove and eat it. */
    public record CookMeal(String meal) implements CustomPacketPayload {
        public static final Type<CookMeal> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "cook_meal"));
        public static final StreamCodec<ByteBuf, CookMeal> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(16), CookMeal::meal, CookMeal::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: the Lab's study screen ({@link Labs#tell}): the creatures {@code Aboard}, the {@code Worlds} they are of, and the
     * species under study with how long it takes yet. {@code Open}: with where the bench is, for a screen that opens.
     */
    public record Study(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Study> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_study"));
        public static final StreamCodec<ByteBuf, Study> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Study::tag, Study::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the Ship Display's full view opens ({@code client.ShipStatusScreen}): the ship's design and its door's state. */
    public record ShipStatus(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<ShipStatus> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_status"));
        public static final StreamCodec<ByteBuf, ShipStatus> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, ShipStatus::tag, ShipStatus::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: study this species at the bench ({@link Labs#begin}). */
    public record StudyIt(String species) implements CustomPacketPayload {
        public static final Type<StudyIt> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_study_it"));
        public static final StreamCodec<ByteBuf, StudyIt> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(64), StudyIt::species, StudyIt::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: the Greenhouse's beds ({@link Beds#tell}): {@code Beds} against one wall from the left with what grows in each, {@code Hold}
     * what is aboard to plant, and {@code Worlds} the player's worlds that want for a plant. {@code Open}: with where the beds are, for a screen that opens.
     */
    public record Grow(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Grow> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_grow"));
        public static final StreamCodec<ByteBuf, Grow> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Grow::tag, Grow::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: plant one of a kind from the hold in a bed, or with no kind pick what is ripe there ({@link Beds#act}). */
    public record GrowIt(net.minecraft.core.BlockPos bed, String kind) implements CustomPacketPayload {
        public static final Type<GrowIt> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_grow_it"));
        public static final StreamCodec<ByteBuf, GrowIt> STREAM_CODEC = StreamCodec.composite(net.minecraft.core.BlockPos.STREAM_CODEC, GrowIt::bed, ByteBufCodecs.stringUtf8(128), GrowIt::kind, GrowIt::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: a change to who crews the ship they are in ({@link Berths#act}): give, home or list, whom to list (a job's id) and the page of them; or box and crew, to turn to that screen. */
    public record MateAct(String act, java.util.UUID who, String list, int page) implements CustomPacketPayload {
        public static final Type<MateAct> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "shipmate_act"));
        public static final StreamCodec<ByteBuf, MateAct> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(16), MateAct::act,
                net.minecraft.core.UUIDUtil.STREAM_CODEC, MateAct::who, ByteBufCodecs.stringUtf8(16), MateAct::list, ByteBufCodecs.VAR_INT, MateAct::page, MateAct::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: what a landing deck still wants, shown in the world for a while: ghosts where a plate can be laid, and
     * red outlines where something is in the way or the land isn't the town's ({@link Decks}).
     */
    public record DeckView(net.minecraft.core.BlockPos pad, java.util.List<net.minecraft.core.BlockPos> missing, java.util.List<net.minecraft.core.BlockPos> wrong)
            implements CustomPacketPayload {
        /** Places sent at most in each list: a whole deck. */
        public static final int MOST = 225;
        public static final Type<DeckView> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "deck_view"));
        private static final StreamCodec<ByteBuf, java.util.List<net.minecraft.core.BlockPos>> PLACES = net.minecraft.core.BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(MOST));
        public static final StreamCodec<ByteBuf, DeckView> STREAM_CODEC = StreamCodec.composite(
                net.minecraft.core.BlockPos.STREAM_CODEC, DeckView::pad, PLACES, DeckView::missing, PLACES, DeckView::wrong, DeckView::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: how the landing deck stands now, for a Shipyard that is open ({@link Decks#write}). */
    public record DeckNow(CompoundTag deck) implements CustomPacketPayload {
        public static final Type<DeckNow> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "deck_now"));
        public static final StreamCodec<ByteBuf, DeckNow> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(DeckNow::new, DeckNow::deck);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: how far the dry dock has got with a ship: steps done, of how many, and what it is short of. With no
     * steps the job is over. {@code open} shows the screen; without it an open one is brought up to date.
     */
    public record Dock(net.minecraft.core.BlockPos pos, java.util.UUID owner, String design, int done, int steps, java.util.Map<String, Integer> missing, boolean open)
            implements CustomPacketPayload {
        public static final Type<Dock> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_dock"));
        private static final StreamCodec<ByteBuf, java.util.Map<String, Integer>> ITEMS = ByteBufCodecs.map(java.util.HashMap::new, ByteBufCodecs.stringUtf8(256), ByteBufCodecs.VAR_INT);
        public static final StreamCodec<ByteBuf, Dock> STREAM_CODEC = StreamCodec.of((b, d) -> {
            net.minecraft.core.BlockPos.STREAM_CODEC.encode(b, d.pos());
            net.minecraft.core.UUIDUtil.STREAM_CODEC.encode(b, d.owner());
            ByteBufCodecs.STRING_UTF8.encode(b, d.design());
            ByteBufCodecs.VAR_INT.encode(b, d.done());
            ByteBufCodecs.VAR_INT.encode(b, d.steps());
            ITEMS.encode(b, d.missing());
            ByteBufCodecs.BOOL.encode(b, d.open());
        }, b -> new Dock(net.minecraft.core.BlockPos.STREAM_CODEC.decode(b), net.minecraft.core.UUIDUtil.STREAM_CODEC.decode(b), ByteBufCodecs.STRING_UTF8.decode(b),
                ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), ITEMS.decode(b), ByteBufCodecs.BOOL.decode(b)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: a crew member's button on a belt slot. The server checks seat, energy, cooldown and all else. {@code mode}: the Shaper's, or the Tinter's choice, else 0. */
    public record UseTool(int slot, int button, int mode) implements CustomPacketPayload {
        /** The attack button went down, the use button went down, or whichever was down came up. */
        public static final int ATTACK = 0, USE = 1, RELEASE = 2;
        public static final Type<UseTool> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_use_tool"));
        public static final StreamCodec<ByteBuf, UseTool> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, UseTool::slot, ByteBufCodecs.VAR_INT, UseTool::button, ByteBufCodecs.VAR_INT, UseTool::mode, UseTool::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the biomes the Tinter may paint here, the planet's own ("") first. Empty where it may paint none. */
    public record TintChoices(java.util.List<String> biomes) implements CustomPacketPayload {
        public static final Type<TintChoices> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_tint_choices"));
        public static final StreamCodec<ByteBuf, TintChoices> STREAM_CODEC = ByteBufCodecs.stringUtf8(128).apply(ByteBufCodecs.list(16)).map(TintChoices::new, TintChoices::biomes);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the colours a team gave the world you are in ({@code PlanetTint}); strength 0 for its own. {@code air}: whether it has air to carry sound. */
    public record Tint(ResourceLocation dimension, int sky, int water, int strength, int gauge, boolean air) implements CustomPacketPayload {
        public static final Type<Tint> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planet_tint"));
        public static final StreamCodec<ByteBuf, Tint> STREAM_CODEC = StreamCodec.composite(ResourceLocation.STREAM_CODEC, Tint::dimension,
                ByteBufCodecs.VAR_INT, Tint::sky, ByteBufCodecs.VAR_INT, Tint::water, ByteBufCodecs.VAR_INT, Tint::strength,
                ByteBufCodecs.VAR_INT, Tint::gauge, ByteBufCodecs.BOOL, Tint::air, Tint::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: where the River line's first point is, or that there is none any more. {@code sea}: the y of this
     * world's sea, or {@code Sculpt.NONE}, which only the server knows.
     */
    public record RiverFrom(boolean set, int x, int z, int sea) implements CustomPacketPayload {
        public static final Type<RiverFrom> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_river_from"));
        public static final StreamCodec<ByteBuf, RiverFrom> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, RiverFrom::set, ByteBufCodecs.INT, RiverFrom::x, ByteBufCodecs.INT, RiverFrom::z, ByteBufCodecs.INT, RiverFrom::sea, RiverFrom::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: move a pip of power into a system ({@code PowerSystem}'s number) or out of it. The server checks the seat and the sum. */
    public record ShiftPower(int system, boolean up) implements CustomPacketPayload {
        public static final Type<ShiftPower> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_shift_power"));
        public static final StreamCodec<ByteBuf, ShiftPower> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ShiftPower::system, ByteBufCodecs.BOOL, ShiftPower::up, ShiftPower::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: the pilot wants a boost. The server checks that they fly, that it is ready and that there is energy for it. */
    public record Boost() implements CustomPacketPayload {
        public static final Type<Boost> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_boost"));
        public static final StreamCodec<ByteBuf, Boost> STREAM_CODEC = StreamCodec.unit(new Boost());

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: a hulk to claim or strip. {@code claim} is whether there is room in the hangar, {@code teaches} the module stripping it teaches, or "".
     * One taken by boarding can be sold for {@code price} to {@code buyer}, or to scrappers if that is ""; at 0 nobody buys it.
     */
    public record Hulk(int hulk, String design, boolean claim, String teaches, int seconds, String buyer, int price) implements CustomPacketPayload {
        public static final Type<Hulk> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_hulk"));
        private static final StreamCodec<ByteBuf, String> DESIGN = ByteBufCodecs.stringUtf8(dev.primordia.core.voyage.ship.ShipLayout.MAX_CODE * 2), NAME = ByteBufCodecs.stringUtf8(256);
        public static final StreamCodec<ByteBuf, Hulk> STREAM_CODEC = StreamCodec.of((b, m) -> {
            ByteBufCodecs.VAR_INT.encode(b, m.hulk);
            DESIGN.encode(b, m.design);
            b.writeBoolean(m.claim);
            NAME.encode(b, m.teaches);
            ByteBufCodecs.VAR_INT.encode(b, m.seconds);
            NAME.encode(b, m.buyer);
            ByteBufCodecs.VAR_INT.encode(b, m.price);
        }, b -> new Hulk(ByteBufCodecs.VAR_INT.decode(b), DESIGN.decode(b), b.readBoolean(), NAME.decode(b), ByteBufCodecs.VAR_INT.decode(b), NAME.decode(b), ByteBufCodecs.VAR_INT.decode(b)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: claim this hulk, or strip it. */
    public record Salvage(int hulk, boolean claim) implements CustomPacketPayload {
        public static final Type<Salvage> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_salvage"));
        public static final StreamCodec<ByteBuf, Salvage> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Salvage::hulk, ByteBufCodecs.BOOL, Salvage::claim, Salvage::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: take me aboard my ship on this pad, from the Shipyard. */
    public record Board(net.minecraft.core.BlockPos pos) implements CustomPacketPayload {
        public static final Type<Board> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_board"));
        public static final StreamCodec<ByteBuf, Board> STREAM_CODEC = net.minecraft.core.BlockPos.STREAM_CODEC.map(Board::new, Board::pos);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: move me to the next free seat of the ship I sit in. */
    public record NextSeat() implements CustomPacketPayload {
        public static final Type<NextSeat> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_next_seat"));
        public static final StreamCodec<ByteBuf, NextSeat> STREAM_CODEC = StreamCodec.unit(new NextSeat());

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: take me inside the ship I sit in. */
    public record GoInside() implements CustomPacketPayload {
        public static final Type<GoInside> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_go_inside"));
        public static final StreamCodec<ByteBuf, GoInside> STREAM_CODEC = StreamCodec.unit(new GoInside());

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: what the ship round a player inside it is doing ({@link Rides}).
     *
     * @param dim    the world it is in
     * @param full   its full speed now, in blocks a tick; how fast it goes is seen from one of these to the next
     * @param flags  {@link #GROUND} and the others, added up
     * @param warp   ticks until its warp goes, or 0
     * @param of     how long that warp takes to charge
     * @param hit    the share of the hull lost since the last of these
     * @param rain   how hard it rains on it, 0 to 1
     * @param time   the time of day there, also where the sun stands still
     * @param hull   the share of its hull it has left, and {@code tank} that of its energy
     * @param at     the name of the place it is at, or nothing for the dark between stars or the home world
     * @param look   the kind of sky that world has, as its dimension type names it
     * @param sky    the colour of its sky by day, and {@code fog} that of its haze
     */
    public record Ride(ResourceLocation dim, double x, double y, double z, float yaw, float full, int flags,
                       int warp, int of, float hit, float hull, float tank, String at, float rain, float thunder, long time, ResourceLocation look, int sky, int fog) implements CustomPacketPayload {
        public static final int GROUND = 1, SPACE = 2, DOCKED = 4, BOOST = 8, PILOT = 16;
        public static final Type<Ride> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_ride"));
        public static final StreamCodec<ByteBuf, Ride> STREAM_CODEC = StreamCodec.of((b, r) -> {
            ResourceLocation.STREAM_CODEC.encode(b, r.dim);
            b.writeDouble(r.x).writeDouble(r.y).writeDouble(r.z);
            b.writeFloat(r.yaw).writeFloat(r.full);
            b.writeByte(r.flags);
            ByteBufCodecs.VAR_INT.encode(b, r.warp);
            ByteBufCodecs.VAR_INT.encode(b, r.of);
            b.writeFloat(r.hit).writeFloat(r.hull).writeFloat(r.tank);
            ByteBufCodecs.STRING_UTF8.encode(b, r.at);
            b.writeFloat(r.rain).writeFloat(r.thunder);
            b.writeLong(r.time);
            ResourceLocation.STREAM_CODEC.encode(b, r.look);
            b.writeInt(r.sky).writeInt(r.fog);
        }, b -> new Ride(ResourceLocation.STREAM_CODEC.decode(b), b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(),
                b.readByte(), ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), b.readFloat(), b.readFloat(), b.readFloat(),
                ByteBufCodecs.STRING_UTF8.decode(b), b.readFloat(), b.readFloat(), b.readLong(), ResourceLocation.STREAM_CODEC.decode(b), b.readInt(), b.readInt()));

        public boolean is(int flag) {
            return (flags & flag) != 0;
        }

        /** How far a warp has charged, 0 to 1; 0 when there is none. */
        public double warping() {
            return warp <= 0 ? 0 : Math.max(0.001, 1 - warp / (double) Math.max(warp, of));
        }

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: who is seen at work in the rooms of the ship you are inside. They sit in its seats, in the world outside.
     */
    public record Crew(java.util.List<Mate> mates) implements CustomPacketPayload {
        public static final Type<Crew> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_crew_seen"));
        public static final StreamCodec<ByteBuf, Crew> STREAM_CODEC = Mate.STREAM_CODEC.apply(ByteBufCodecs.list(8)).map(Crew::new, Crew::mates);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** One of a ship's crew: who, where they are seen, how big they are, and their creature if they have one. */
    public record Mate(java.util.UUID id, String name, double x, double y, double z, float yaw, float scale, java.util.Optional<dev.primordia.core.genome.Genome> body) {
        private static final StreamCodec<ByteBuf, java.util.Optional<dev.primordia.core.genome.Genome>> BODY =
                ByteBufCodecs.optional(ByteBufCodecs.fromCodec(dev.primordia.neoforge.data.GenomeCodecs.GENOME));
        public static final StreamCodec<ByteBuf, Mate> STREAM_CODEC = StreamCodec.of((b, m) -> {
            net.minecraft.core.UUIDUtil.STREAM_CODEC.encode(b, m.id);
            ByteBufCodecs.stringUtf8(64).encode(b, m.name);
            b.writeDouble(m.x).writeDouble(m.y).writeDouble(m.z).writeFloat(m.yaw).writeFloat(m.scale);
            BODY.encode(b, m.body);
        }, b -> new Mate(net.minecraft.core.UUIDUtil.STREAM_CODEC.decode(b), ByteBufCodecs.stringUtf8(64).decode(b), b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(), BODY.decode(b)));
    }

    /** Server → client: you are going through a ship's door ({@code shut}: the picture goes dark), or you are through and it clears. */
    public record Airlock(boolean shut) implements CustomPacketPayload {
        public static final Type<Airlock> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_airlock"));
        public static final StreamCodec<ByteBuf, Airlock> STREAM_CODEC = ByteBufCodecs.BOOL.map(Airlock::new, Airlock::shut);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: I am inside a ship and want to see the land and ships outside, or not ({@code shipOutlook}). */
    public record SeeOut(boolean on) implements CustomPacketPayload {
        public static final Type<SeeOut> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_see_out"));
        public static final StreamCodec<ByteBuf, SeeOut> STREAM_CODEC = ByteBufCodecs.BOOL.map(SeeOut::new, SeeOut::on);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: a tile of the land outside the ship you are inside ({@link dev.primordia.core.voyage.ship.Land}). */
    public record LandSeen(ResourceLocation dim, int ring, int x, int z, byte[] tile) implements CustomPacketPayload {
        public static final Type<LandSeen> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_land"));
        public static final StreamCodec<ByteBuf, LandSeen> STREAM_CODEC = StreamCodec.composite(ResourceLocation.STREAM_CODEC, LandSeen::dim, ByteBufCodecs.VAR_INT, LandSeen::ring,
                ByteBufCodecs.VAR_INT, LandSeen::x, ByteBufCodecs.VAR_INT, LandSeen::z, ByteBufCodecs.byteArray(4096), LandSeen::tile, LandSeen::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: what a ship near the one you are inside looks like, or that one itself. */
    public record HullSeen(int id, String design, int paint) implements CustomPacketPayload {
        public static final Type<HullSeen> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_hull_seen"));
        public static final StreamCodec<ByteBuf, HullSeen> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, HullSeen::id,
                ByteBufCodecs.stringUtf8(dev.primordia.core.voyage.ship.ShipLayout.MAX_CODE * 2), HullSeen::design, ByteBufCodecs.INT, HullSeen::paint, HullSeen::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Where one of the ships outside is. */
    public record ShipSeen(int id, double x, double y, double z, float yaw, boolean down) {
        static final StreamCodec<ByteBuf, ShipSeen> STREAM_CODEC = StreamCodec.of((b, s) -> {
            ByteBufCodecs.VAR_INT.encode(b, s.id);
            b.writeDouble(s.x).writeDouble(s.y).writeDouble(s.z).writeFloat(s.yaw).writeBoolean(s.down);
        }, b -> new ShipSeen(ByteBufCodecs.VAR_INT.decode(b), b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readBoolean()));
    }

    /** Server → client: the ships near the one you are inside, whose id is {@code own}, and which of them it is docked to, or 0. */
    public record ShipsSeen(int own, int docked, java.util.List<ShipSeen> ships) implements CustomPacketPayload {
        public static final Type<ShipsSeen> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ships_seen"));
        public static final StreamCodec<ByteBuf, ShipsSeen> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, ShipsSeen::own, ByteBufCodecs.VAR_INT, ShipsSeen::docked,
                ShipSeen.STREAM_CODEC.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.Land.MOST_SHIPS)), ShipsSeen::ships, ShipsSeen::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: what the Larder of the ship you are inside shows on its door ({@link dev.primordia.neoforge.voyage.LarderShown}). */
    public record Larder(dev.primordia.core.voyage.ship.LarderShelf shelf) implements CustomPacketPayload {
        public static final Type<Larder> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_larder"));
        private static final StreamCodec<ByteBuf, dev.primordia.core.voyage.ship.LarderShelf.Row> ROW = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(dev.primordia.core.voyage.ship.LarderShelf.NAME), dev.primordia.core.voyage.ship.LarderShelf.Row::item,
                ByteBufCodecs.VAR_INT, dev.primordia.core.voyage.ship.LarderShelf.Row::count, dev.primordia.core.voyage.ship.LarderShelf.Row::new);
        public static final StreamCodec<ByteBuf, Larder> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, l -> l.shelf().used(), ByteBufCodecs.VAR_INT, l -> l.shelf().slots(),
                ROW.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.LarderShelf.ROWS)), l -> l.shelf().rows(),
                (used, slots, rows) -> new Larder(new dev.primordia.core.voyage.ship.LarderShelf(used, slots, rows)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the shelf of finds of the ship you are inside, or plot 0 for none ({@link dev.primordia.neoforge.voyage.Shelves}). */
    public record Shelf(int plot, dev.primordia.core.voyage.ship.FindShelf shelf) implements CustomPacketPayload {
        public static final Type<Shelf> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_shelf"));
        private static final StreamCodec<ByteBuf, dev.primordia.core.voyage.ship.FindShelf.Niche> NICHE = StreamCodec.of(
                (b, n) -> b.writeShort(n.at().x()).writeShort(n.at().y()).writeShort(n.at().z()).writeByte(n.side().ordinal()),
                b -> new dev.primordia.core.voyage.ship.FindShelf.Niche(new dev.primordia.core.voyage.ship.Rooms.Spot(b.readShort(), b.readShort(), b.readShort()),
                        dev.primordia.core.voyage.ship.Side.values()[Math.floorMod(b.readByte(), dev.primordia.core.voyage.ship.Side.values().length)]));
        private static final StreamCodec<ByteBuf, java.util.List<Integer>> PAINT = StreamCodec.of((b, all) -> all.forEach(b::writeMedium), b -> {
            java.util.List<Integer> all = new java.util.ArrayList<>();
            for (int i = 0; i < dev.primordia.core.voyage.ship.FindShelf.SPECKS.size(); i++) all.add(b.readUnsignedMedium());
            return all;
        });
        private static final StreamCodec<ByteBuf, dev.primordia.core.voyage.ship.FindShelf.World> WORLD = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, dev.primordia.core.voyage.ship.FindShelf.World::id,
                ByteBufCodecs.STRING_UTF8, dev.primordia.core.voyage.ship.FindShelf.World::name, PAINT, dev.primordia.core.voyage.ship.FindShelf.World::paint, dev.primordia.core.voyage.ship.FindShelf.World::new);
        public static final StreamCodec<ByteBuf, Shelf> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Shelf::plot,
                NICHE.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.FindShelf.NICHES)), s -> s.shelf().niches(),
                WORLD.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.FindShelf.MOST)), s -> s.shelf().worlds(),
                (plot, niches, worlds) -> new Shelf(plot, new dev.primordia.core.voyage.ship.FindShelf(niches, worlds)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the pennants and plates on the walls of the ship you are inside, or plot 0 for none ({@link dev.primordia.neoforge.voyage.Shelves}). */
    public record Trophies(int plot, dev.primordia.core.voyage.ship.Trophies all) implements CustomPacketPayload {
        public static final Type<Trophies> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_trophies"));
        private static final StreamCodec<ByteBuf, dev.primordia.core.voyage.ship.Trophies.Thing> THING = StreamCodec.composite(ByteBufCodecs.BOOL, dev.primordia.core.voyage.ship.Trophies.Thing::ally,
                ByteBufCodecs.STRING_UTF8, dev.primordia.core.voyage.ship.Trophies.Thing::name, ByteBufCodecs.INT, dev.primordia.core.voyage.ship.Trophies.Thing::colour,
                ByteBufCodecs.VAR_INT, dev.primordia.core.voyage.ship.Trophies.Thing::day, dev.primordia.core.voyage.ship.Trophies.Thing::new);
        private static final StreamCodec<ByteBuf, dev.primordia.core.voyage.ship.Trophies.Hung> HUNG = StreamCodec.composite(Shelf.NICHE, h -> new dev.primordia.core.voyage.ship.FindShelf.Niche(h.at(), h.side()),
                THING.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.Trophies.EACH)), dev.primordia.core.voyage.ship.Trophies.Hung::things,
                (n, things) -> new dev.primordia.core.voyage.ship.Trophies.Hung(n.at(), n.side(), things));
        public static final StreamCodec<ByteBuf, Trophies> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Trophies::plot,
                HUNG.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.Trophies.MOST)), t -> t.all().hung(), (plot, hung) -> new Trophies(plot, new dev.primordia.core.voyage.ship.Trophies(hung)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: what the screens in the rooms of the ship you are inside show ({@link dev.primordia.neoforge.voyage.Boards}). */
    public record Boards(dev.primordia.core.voyage.ship.ShipBoards boards) implements CustomPacketPayload {
        public static final Type<Boards> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_boards"));
        private static final StreamCodec<ByteBuf, dev.primordia.core.voyage.ship.ShipBoards.Danger> DANGER = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, dev.primordia.core.voyage.ship.ShipBoards.Danger::hazard,
                ByteBufCodecs.BOOL, dev.primordia.core.voyage.ship.ShipBoards.Danger::kept, dev.primordia.core.voyage.ship.ShipBoards.Danger::new);
        private static final StreamCodec<ByteBuf, dev.primordia.core.voyage.ship.ShipBoards.Stop> STOP = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, dev.primordia.core.voyage.ship.ShipBoards.Stop::world,
                ByteBufCodecs.INT, dev.primordia.core.voyage.ship.ShipBoards.Stop::sky, dev.primordia.core.voyage.ship.ShipBoards.Stop::new);
        private static final StreamCodec<ByteBuf, dev.primordia.core.voyage.ship.ShipBoards.Health> HEALTH = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, dev.primordia.core.voyage.ship.ShipBoards.Health::name,
                ByteBufCodecs.VAR_INT, dev.primordia.core.voyage.ship.ShipBoards.Health::share, dev.primordia.core.voyage.ship.ShipBoards.Health::new);
        private static final StreamCodec<ByteBuf, dev.primordia.core.voyage.ship.ShipBoards.Block> BLOCK = StreamCodec.of((b, c) -> b.writeByte(c.along()).writeByte(c.across()).writeByte(c.system()),
                b -> new dev.primordia.core.voyage.ship.ShipBoards.Block(b.readUnsignedByte(), b.readUnsignedByte(), b.readByte()));
        public static final StreamCodec<ByteBuf, Boards> STREAM_CODEC = StreamCodec.of((b, m) -> {
            var x = m.boards;
            ByteBufCodecs.STRING_UTF8.encode(b, x.world());
            b.writeBoolean(x.space());
            DANGER.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.ShipBoards.DANGERS)).encode(b, x.dangers());
            Larder.STREAM_CODEC.encode(b, new Larder(x.cargo()));
            STOP.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.ShipBoards.STOPS)).encode(b, x.journey());
            ByteBufCodecs.VAR_INT.encode(b, x.days());
            ByteBufCodecs.VAR_INT.encode(b, x.found());
            ByteBufCodecs.VAR_INT.encode(b, x.species());
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.ShipBoards.NAMES)).encode(b, x.names());
            HEALTH.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.ShipBoards.CREW)).encode(b, x.crew());
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(16)).encode(b, x.knocked());
            BLOCK.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.ShipBoards.PLAN)).encode(b, x.plan());
            b.writeBoolean(x.bound());
            ByteBufCodecs.STRING_UTF8.encode(b, x.course());
        }, b -> new Boards(new dev.primordia.core.voyage.ship.ShipBoards(ByteBufCodecs.STRING_UTF8.decode(b), b.readBoolean(),
                DANGER.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.ShipBoards.DANGERS)).decode(b), Larder.STREAM_CODEC.decode(b).shelf(),
                STOP.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.ShipBoards.STOPS)).decode(b), ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.ShipBoards.NAMES)).decode(b), HEALTH.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.ShipBoards.CREW)).decode(b),
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(16)).decode(b), BLOCK.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.ShipBoards.PLAN)).decode(b), b.readBoolean(), ByteBufCodecs.STRING_UTF8.decode(b))));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the places the consoles of the ship you are in point to ({@link dev.primordia.neoforge.voyage.Charted}), in the world it is in. */
    public record Charted(ResourceLocation dim, java.util.List<dev.primordia.core.voyage.ship.Places.Poi> places) implements CustomPacketPayload {
        public static final Type<Charted> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_charted"));
        private static final StreamCodec<ByteBuf, dev.primordia.core.voyage.ship.Places.Poi> POI = StreamCodec.of((b, p) -> {
            b.writeByte(p.kind().ordinal());
            ByteBufCodecs.STRING_UTF8.encode(b, p.name());
            b.writeDouble(p.x()).writeDouble(p.y()).writeDouble(p.z());
        }, b -> {
            var kinds = dev.primordia.core.voyage.ship.Places.Kind.values();
            return new dev.primordia.core.voyage.ship.Places.Poi(kinds[Math.floorMod(b.readByte(), kinds.length)], ByteBufCodecs.STRING_UTF8.decode(b), b.readDouble(), b.readDouble(), b.readDouble());
        });
        public static final StreamCodec<ByteBuf, Charted> STREAM_CODEC = StreamCodec.composite(ResourceLocation.STREAM_CODEC, Charted::dim,
                POI.apply(ByteBufCodecs.list(dev.primordia.core.voyage.ship.Places.SHOWN)), Charted::places, Charted::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: ask the ship beside mine to dock, agree to it, or undock. */
    /** Client → server: the pilot pressed the mark key (the server finds what is on their line). */
    public record Mark() implements CustomPacketPayload {
        public static final Type<Mark> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_mark"));
        public static final StreamCodec<ByteBuf, Mark> STREAM_CODEC = StreamCodec.unit(new Mark());

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** @param boosts whether that key boosts too, where there is nothing to dock with */
    public record AskDock(boolean boosts) implements CustomPacketPayload {
        public static final Type<AskDock> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_ask_dock"));
        public static final StreamCodec<ByteBuf, AskDock> STREAM_CODEC = ByteBufCodecs.BOOL.map(AskDock::new, AskDock::boosts);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: a ship's shield held a hit that came from this way, a unit in the world. A hit on the hull is told by the game itself. */
    public record WardHit(int ship, float x, float y, float z) implements CustomPacketPayload {
        public static final Type<WardHit> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_ward_hit"));
        public static final StreamCodec<ByteBuf, WardHit> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, WardHit::ship,
                ByteBufCodecs.FLOAT, WardHit::x, ByteBufCodecs.FLOAT, WardHit::y, ByteBufCodecs.FLOAT, WardHit::z, WardHit::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: a tool on your ship's belt was used and is ready again after this many ticks. */
    public record ToolUsed(String part, int cooldown) implements CustomPacketPayload {
        public static final Type<ToolUsed> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_tool_used"));
        public static final StreamCodec<ByteBuf, ToolUsed> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(64), ToolUsed::part, ByteBufCodecs.VAR_INT, ToolUsed::cooldown, ToolUsed::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: the ship your crew has marked, on each hit and once a second while it is marked ({@link Strikes}).
     * Its name, hull and systems are the client's own to read off the ship; its shield's size isn't.
     *
     * @param aim   {@code AimRules.Aim} by number
     * @param state {@code FoeState} by number
     * @param strain how worn its next engine pip is, 0 to 1
     * @param event what your hit just did, or {@link #NOTHING}
     */
    public record Foe(int ship, int aim, int state, float shield, float shieldMax, boolean canDisable, float strain, int event) implements CustomPacketPayload {
        public static final int NOTHING = 0, SHIELD = 1, SHIELD_BROKE = 2, HULL = 3, SYSTEM = 4, DOWN = 5;
        public static final Type<Foe> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_foe"));
        public static final StreamCodec<ByteBuf, Foe> STREAM_CODEC = StreamCodec.of((b, f) -> {
            ByteBufCodecs.VAR_INT.encode(b, f.ship);
            b.writeByte(f.aim).writeByte(f.state).writeFloat(f.shield).writeFloat(f.shieldMax).writeBoolean(f.canDisable).writeFloat(f.strain).writeByte(f.event);
        }, b -> new Foe(ByteBufCodecs.VAR_INT.decode(b), b.readByte(), b.readByte(), b.readFloat(), b.readFloat(), b.readBoolean(), b.readFloat(), b.readByte()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: open (or refresh) the Specimens screen of a parked ship ({@link Specimens#open}). */
    public record SpecimenList(CompoundTag list) implements CustomPacketPayload {
        public static final Type<SpecimenList> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_specimens"));
        public static final StreamCodec<ByteBuf, SpecimenList> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(SpecimenList::new, SpecimenList::list);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: move this creature aboard from Storage, or the other way. */
    public record MoveSpecimen(java.util.UUID creature, boolean aboard) implements CustomPacketPayload {
        public static final Type<MoveSpecimen> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_move_specimen"));
        public static final StreamCodec<ByteBuf, MoveSpecimen> STREAM_CODEC = StreamCodec.composite(
                net.minecraft.core.UUIDUtil.STREAM_CODEC, MoveSpecimen::creature, ByteBufCodecs.BOOL, MoveSpecimen::aboard, MoveSpecimen::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: open (or refresh) an envoy's screen at a Trade Post ({@link Empires#screen}). */
    public record Envoy(CompoundTag screen) implements CustomPacketPayload {
        public static final Type<Envoy> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "envoy"));
        public static final StreamCodec<ByteBuf, Envoy> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(Envoy::new, Envoy::screen);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the calls from empires that wait for this pilot ({@link Talks}). */
    public record Calls(CompoundTag calls) implements CustomPacketPayload {
        public static final Type<Calls> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "empire_calls"));
        public static final StreamCodec<ByteBuf, Calls> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(Calls::new, Calls::calls);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: do this at the envoy of this planet's post ({@link Empires#act}). The server checks everything again. */
    public record EnvoyAct(String planet, String act, String arg) implements CustomPacketPayload {
        public static final Type<EnvoyAct> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "envoy_act"));
        public static final StreamCodec<ByteBuf, EnvoyAct> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), EnvoyAct::planet, ByteBufCodecs.stringUtf8(16), EnvoyAct::act, ByteBufCodecs.stringUtf8(32), EnvoyAct::arg, EnvoyAct::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
