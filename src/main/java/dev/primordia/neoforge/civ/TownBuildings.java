package dev.primordia.neoforge.civ;

import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.Minerals;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.crew.Specialty;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.Work;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * City buildings (civilization-stage-research.md sections 10 and 12): the Town Blueprint is an item. Held, it shows
 * the chosen building as a see-through ghost snapped to the plot you look at; used on that plot by the town's leader,
 * it pays the building's cost from the stockpile and opens a work order the town's builders raise block by block
 * (the blocks themselves are free: the stockpile paid for them). Effects, districts and links come with the next step.
 */
public final class TownBuildings {
    private TownBuildings() {}

    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Primordia.MODID);

    /** Which building a Town Blueprint is set to. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> KIND =
            COMPONENTS.registerComponentType("town_blueprint", b -> b.persistent(com.mojang.serialization.Codec.STRING)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8));

    /**
     * Where the holder's town plan is: the Hall and how many plot rings its size reaches. Written by the server while
     * the leader holds it, so the client can snap the ghost to plots without asking.
     */
    public record Plan(BlockPos hall, int rings, List<Long> taken, List<String> kinds, List<Long> wards, String wood) {
        public Plan(BlockPos hall, int rings, List<Long> taken, List<String> kinds) {
            this(hall, rings, taken, kinds, List.of(), dev.primordia.core.civ.TownForms.wood(null));
        }

        public static final com.mojang.serialization.Codec<Plan> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("hall").forGetter(Plan::hall),
                com.mojang.serialization.Codec.INT.fieldOf("rings").forGetter(Plan::rings),
                com.mojang.serialization.Codec.LONG.listOf().fieldOf("taken").forGetter(Plan::taken),
                com.mojang.serialization.Codec.STRING.listOf().optionalFieldOf("kinds", List.of()).forGetter(Plan::kinds),
                com.mojang.serialization.Codec.LONG.listOf().optionalFieldOf("wards", List.of()).forGetter(Plan::wards),
                com.mojang.serialization.Codec.STRING.optionalFieldOf("wood", "oak").forGetter(Plan::wood)
        ).apply(i, Plan::new));
        public static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, Plan> STREAM = net.minecraft.network.codec.StreamCodec.composite(
                BlockPos.STREAM_CODEC, Plan::hall,
                net.minecraft.network.codec.ByteBufCodecs.VAR_INT, Plan::rings,
                net.minecraft.network.codec.ByteBufCodecs.VAR_LONG.apply(net.minecraft.network.codec.ByteBufCodecs.list()), Plan::taken,
                net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8.apply(net.minecraft.network.codec.ByteBufCodecs.list()), Plan::kinds,
                net.minecraft.network.codec.ByteBufCodecs.VAR_LONG.apply(net.minecraft.network.codec.ByteBufCodecs.list()), Plan::wards,
                net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8, Plan::wood,
                Plan::new);

        /** Whether a plot already has a building, its own or a ward building over it. */
        public boolean isTaken(CityPlan.Plot p) {
            if (taken.contains(key(p))) return true;
            for (CityPlan.Plot w : p.ward().orElse(List.of())) if (wards.contains(key(w))) return true;
            return false;
        }

        /** Between a kind and its level in {@link #kinds}: "house@2". A building at level 1 is the kind alone. */
        static final String LEVEL = "@";

        /** The building standing on a plot, or on the ward it is part of. */
        public Optional<TownBuilding.Placed> on(CityPlan.Plot p) {
            return placed().stream().filter(b -> b.plots().contains(p)).findFirst();
        }

        /** The buildings in the order placed, for the links shown on the ghost. */
        public List<TownBuilding.Placed> placed() {
            List<TownBuilding.Placed> out = new java.util.ArrayList<>();
            for (int i = 0; i < taken.size() && i < kinds.size(); i++) {
                long k = taken.get(i);
                CityPlan.Plot plot = new CityPlan.Plot(CityPlan.Quarter.values()[(int) (k >> 16)], (int) (k >> 8) & 0xFF, (int) k & 0xFF);
                int at = i;
                String[] kind = kinds.get(i).split(LEVEL, 2);
                int level = kind.length == 2 && kind[1].matches("[1-9]") ? kind[1].charAt(0) - '0' : 1;
                TownBuilding.byId(kind[0]).ifPresent(b -> out.add(new TownBuilding.Placed(b, plot, new UUID(0, at), true, wards.contains(k)).atLevel(level)));
            }
            return out;
        }
    }

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Plan>> PLAN =
            COMPONENTS.registerComponentType("town_plan", b -> b.persistent(Plan.CODEC).networkSynchronized(Plan.STREAM));

    /**
     * The building a Town Blueprint carries packed up (its kind's id): placing that kind again costs nothing. Set by
     * {@link #packUp}, cleared when it is placed.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> PACKED =
            COMPONENTS.registerComponentType("town_blueprint_packed", b -> b.persistent(com.mojang.serialization.Codec.STRING)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8));

    /** The town's own plans, by where it keeps them ({@link dev.primordia.core.civ.OwnPlan#slot}), for the ghost and the card. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Map<String, String>>> OWN =
            COMPONENTS.registerComponentType("town_own_plans", b -> b.persistent(com.mojang.serialization.Codec.unboundedMap(com.mojang.serialization.Codec.STRING, com.mojang.serialization.Codec.STRING))
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.map(java.util.HashMap::new, net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8, net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8)));

    /** Brings what a blueprint knows of its holder's town up to date: the plan, and the town's own plans. */
    static void refresh(ServerPlayer p, ItemStack blueprint) {
        Optional<Plan> plan = planOf(p);
        if (plan.isEmpty()) blueprint.remove(PLAN.get());
        else if (!plan.get().equals(blueprint.get(PLAN.get()))) blueprint.set(PLAN.get(), plan.get());
        Map<String, String> own = Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD).map(t -> OwnPlans.of(p.server, t.id())).orElse(Map.of());
        if (own.isEmpty()) blueprint.remove(OWN.get());
        else if (!own.equals(blueprint.get(OWN.get()))) blueprint.set(OWN.get(), own);
    }

    /** The level of the building it carries packed up; absent for level 1. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> PACKED_LEVEL =
            COMPONENTS.registerComponentType("town_blueprint_packed_level", b -> b.persistent(com.mojang.serialization.Codec.INT)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    /** The level of the building a blueprint carries, 1 when it carries none. */
    public static int packedLevel(ItemStack stack) {
        return stack.has(PACKED.get()) ? stack.getOrDefault(PACKED_LEVEL.get(), 1) : 1;
    }

    /** Puts a building on the blueprint, to be placed again as it was. */
    private static void carry(ItemStack blueprint, TownBuilding.Placed b) {
        blueprint.set(PACKED.get(), b.kind().id);
        blueprint.set(KIND.get(), b.kind().id);
        if (b.level() > 1) blueprint.set(PACKED_LEVEL.get(), b.level());
        else blueprint.remove(PACKED_LEVEL.get());
    }

    /**
     * Quarter turns the leader has added to the building the blueprint places, 0 to 3 (playtest 19 Dec: "cannot rotate
     * the structure before placing"). Sneak-use on an empty plot turns it; the ghost shows it.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> TURN =
            COMPONENTS.registerComponentType("town_blueprint_turn", b -> b.persistent(com.mojang.serialization.Codec.INT)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    /** The extra quarter turns a blueprint carries. */
    public static int turnOf(ItemStack stack) {
        Integer t = stack.get(TURN.get());
        return t == null ? 0 : Math.floorMod(t, 4);
    }

    public static final DeferredItem<TownBlueprintItem> TOWN_BLUEPRINT = ITEMS.registerItem("town_blueprint",
            TownBlueprintItem::new, new net.minecraft.world.item.Item.Properties().stacksTo(1));

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        modBus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(TOWN_BLUEPRINT.get());
        });
        WorldClock.every(100, TownBuildings::checkFinished);
        WorldClock.every(INTACT_PERIOD, TownBuildings::checkIntact);
        TownGroundLayer.register();
        WorldClock.every(100, TownStreetLayer::lay);
        WorldClock.every(100, TownWallLayer::lay);
        WorldClock.every(100, TownGardenLayer::plant);
        WorldClock.every(100, TownDressLayer::lay);
        WorldClock.every(20, TownLeaves::sweep);
        WorldClock.every(100, TownPlaceLayer::lay);
        WorldClock.every(100, TownRefits::tick);
        Arrivals.register();
        GreatCities.register();
        TownLooks.register();
        OwnPlans.register();
        TownDrafts.register();
        HandBuilts.register();
    }

    /** A plot as one number, for the item's taken list. */
    public static long key(CityPlan.Plot p) {
        return ((long) p.quarter().ordinal() << 16) | ((long) p.ex() << 8) | p.ez();
    }

    public static TownBuilding kindOf(ItemStack stack) {
        String id = stack.get(KIND.get());
        return id == null ? TownBuilding.HOUSE : TownBuilding.byId(id).orElse(TownBuilding.HOUSE);
    }

    /** The plan the holder's town has now, or empty if they lead none. */
    public static Optional<Plan> planOf(ServerPlayer p) {
        // On a planet where their town has an outpost, the plan is the outpost's (the same plots, round its block).
        Optional<Plan> colony = dev.primordia.neoforge.voyage.Outposts.planOf(p);
        if (colony.isPresent()) return colony;
        Optional<Town> town = Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD);
        if (town.isEmpty()) return Optional.empty();
        Town t = town.get();
        var built = TownSavedData.get(p.server).buildings(t.id());
        List<Long> taken = built.stream().map(b -> key(b.plot())).toList();
        List<String> kinds = built.stream().map(b -> b.level() > 1 ? b.kind().id + Plan.LEVEL + b.level() : b.kind().id).toList();
        List<Long> wards = built.stream().filter(TownBuilding.Placed::ward).map(b -> key(b.plot())).toList();
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        return Optional.of(new Plan(hall, Towns.size(p.server, t).rings, taken, kinds, wards, palette(p.server, t, p.serverLevel(), hall)));
    }

    /** The plot at a block, relative to a Hall, for a grid of {@code rings} rings. */
    public static Optional<CityPlan.Plot> plotAt(BlockPos hall, BlockPos at, int rings) {
        return CityPlan.plotAt(at.getX() - hall.getX(), at.getZ() - hall.getZ(), rings);
    }

    /** Where a plot's building stands: the plot's centre, on the ground at {@code y}. */
    public static BlockPos origin(BlockPos hall, CityPlan.Plot plot, int y) {
        return new BlockPos(hall.getX() + plot.minX() + CityPlan.PLOT / 2, y, hall.getZ() + plot.minZ() + CityPlan.PLOT / 2);
    }

    /** A town's wood: its biome's, in the timber look (city-design spec decision 4). */
    public static String wood(net.minecraft.world.level.Level level, BlockPos hall) {
        return palette(level, hall, dev.primordia.core.civ.CityKit.Look.HEARTH);
    }

    /** A town's palette in a look: the look and its wood in the Hall's biome (just the wood in the timber look). */
    public static String palette(net.minecraft.world.level.Level level, BlockPos hall, dev.primordia.core.civ.CityKit.Look look) {
        return palette(level, hall, look, null);
    }

    /** The same, flying {@code colour} (null for the look's own). */
    public static String palette(net.minecraft.world.level.Level level, BlockPos hall, dev.primordia.core.civ.CityKit.Look look, String colour) {
        return dev.primordia.core.civ.TownForms.paletteIn(biome(level, hall), look, colour);
    }

    private static String biome(net.minecraft.world.level.Level level, BlockPos hall) {
        return level.getBiome(hall).unwrapKey().map(k -> k.location().toString()).orElse("minecraft:plains");
    }

    /** The land whose style a town or city here may build in, or "" where there is none. Only the home world has them, whatever a planet calls its biomes. */
    public static String landAt(net.minecraft.world.level.Level level, BlockPos hall) {
        return level.dimension() != net.minecraft.world.level.Level.OVERWORLD ? "" : dev.primordia.core.civ.Land.at(biome(level, hall));
    }

    /** A town's own palette: the look and colour its leader picked (the timber look until then), in its land's style if it builds in one, else in its biome's wood. */
    public static String palette(MinecraftServer server, Town town, net.minecraft.world.level.Level level, BlockPos hall) {
        TownSavedData data = TownSavedData.get(server);
        String land = data.dress(town.id()).land(); // as saved, never as the biome has it: a land that ships later changes no town by itself
        if (!land.isEmpty()) return dev.primordia.core.civ.TownForms.paletteOn(land, data.look(town.id()), data.colour(town.id()));
        return palette(level, hall, data.look(town.id()), data.colour(town.id()));
    }

    /**
     * Where and how a building goes when aimed at a plot: on the plot itself, or (a Granary, Market, Barracks,
     * Workshop, Temple, Playhouse or Works aimed into a free ward) across the whole ward; its blueprint, origin and turns, and the
     * outline it fills.
     */
    public record Site(CityPlan.Plot plot, boolean ward, String blueprint, BlockPos origin, int turns, int x0, int z0, int size) {}

    public static Site site(BlockPos hall, CityPlan.Plot plot, TownBuilding kind, String wood, int rings,
                            java.util.function.Predicate<CityPlan.Plot> taken, int y) {
        return site(hall, plot, kind, wood, rings, taken, y, 0, Map.of());
    }

    /** As above, turned {@code extra} more quarter turns by the leader, still on the same plot or ward, and to the town's {@code own} plan if it has one. */
    public static Site site(BlockPos hall, CityPlan.Plot plot, TownBuilding kind, String wood, int rings,
                            java.util.function.Predicate<CityPlan.Plot> taken, int y, int extra, Map<String, String> own) {
        boolean ward = dev.primordia.core.civ.TownForms.wardSized(kind) && plot.ward().isPresent()
                && plot.ward().get().stream().allMatch(p -> p.ex() < rings && p.ez() < rings && !taken.test(p));
        String copied = own.get(dev.primordia.core.civ.OwnPlan.slot(kind, ward));
        if (copied != null && Blueprints.get(copied).isPresent()) {
            CityPlan.Plot at = ward ? plot.ward().get().get(0) : plot;
            int size = ward ? dev.primordia.core.civ.CityGrid.WARD : CityPlan.PLOT, turns = Math.floorMod(facing(plot, ward) + extra, 4);
            int[] low = ward ? at.wardMin() : new int[]{at.minX(), at.minZ()}, mid = dev.primordia.core.civ.OwnPlan.middle(size, turns);
            int x0 = hall.getX() + low[0], z0 = hall.getZ() + low[1];
            return new Site(at, ward, copied, new BlockPos(x0 + mid[0], y, z0 + mid[1]), turns, x0, z0, size);
        }
        if (ward) {
            CityPlan.Plot anchor = plot.ward().get().get(0);
            String id = dev.primordia.core.civ.TownForms.form(kind, wood, true, anchor).id();
            int[] f = anchor.wardFront().orElse(anchor.front()), m = anchor.wardMin();
            int turns = Math.floorMod(Work.turnsToFace(face(f)) + extra, 4);
            int size = dev.primordia.core.civ.CityGrid.WARD;
            BlockPos origin = new BlockPos(hall.getX() + m[0] + size / 2, y, hall.getZ() + m[1] + size / 2);
            // Line the turned blueprint's footprint up with the ward (an even width turns a block off centre).
            Optional<Blueprint> bp = Blueprints.get(id);
            if (bp.isPresent()) {
                int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
                for (BlockPos c : TribeHuts.footprint(bp.get(), origin, turns)) {
                    minX = Math.min(minX, c.getX());
                    minZ = Math.min(minZ, c.getZ());
                }
                origin = origin.offset(hall.getX() + m[0] - minX, 0, hall.getZ() + m[1] - minZ);
            }
            return new Site(anchor, true, id, origin, turns, hall.getX() + m[0], hall.getZ() + m[1], size);
        }
        String id = dev.primordia.core.civ.TownForms.plotForm(kind) ? dev.primordia.core.civ.TownForms.form(kind, wood, false, plot).id() : kind.blueprint();
        BlockPos origin = origin(hall, plot, y);
        int turns = turns(plot);
        if (Math.floorMod(extra, 4) != 0) {
            // Turned by hand: keep the footprint's middle where the unturned one's was, so it stays on its plot.
            Optional<Blueprint> bp = Blueprints.get(id);
            int[] before = bp.map(b -> middle(b, origin, turns)).orElse(null);
            int turned = Math.floorMod(turns + extra, 4);
            int[] after = bp.map(b -> middle(b, origin, turned)).orElse(null);
            BlockPos at = before == null ? origin : origin.offset(Math.floorDiv(before[0] - after[0], 2), 0, Math.floorDiv(before[1] - after[1], 2));
            return new Site(plot, false, id, at, turned, hall.getX() + plot.minX(), hall.getZ() + plot.minZ(), CityPlan.PLOT);
        }
        return new Site(plot, false, id, origin, turns, hall.getX() + plot.minX(), hall.getZ() + plot.minZ(), CityPlan.PLOT);
    }

    /** Twice the middle of a blueprint's footprint, x and z (twice, so an even width stays whole). */
    private static int[] middle(Blueprint bp, BlockPos origin, int turns) {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos c : TribeHuts.footprint(bp, origin, turns)) {
            minX = Math.min(minX, c.getX());
            maxX = Math.max(maxX, c.getX());
            minZ = Math.min(minZ, c.getZ());
            maxZ = Math.max(maxZ, c.getZ());
        }
        return minX == Integer.MAX_VALUE ? new int[] {0, 0} : new int[] {minX + maxX, minZ + maxZ};
    }

    /** Where a placed building stands: its plot's centre, or its ward's. */
    public static BlockPos origin(BlockPos hall, TownBuilding.Placed b, int y) {
        if (!b.ward()) return origin(hall, b.plot(), y);
        int[] m = b.plot().wardMin();
        int half = dev.primordia.core.civ.CityGrid.WARD / 2;
        return new BlockPos(hall.getX() + m[0] + half, y, hall.getZ() + m[1] + half);
    }

    static Direction face(int[] f) {
        return f[0] > 0 ? Direction.EAST : f[0] < 0 ? Direction.WEST : f[1] > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** A building's front faces its plot's street: the square for a frame lot, the avenue or a street for a ward's. */
    public static int turns(CityPlan.Plot plot) {
        return Work.turnsToFace(face(plot.front()));
    }

    /** How a building on a plot, or filling its whole ward, faces the street, in quarter turns. */
    static int facing(CityPlan.Plot plot, boolean ward) {
        if (!ward) return turns(plot);
        CityPlan.Plot anchor = plot.ward().orElseThrow().get(0);
        return Work.turnsToFace(face(anchor.wardFront().orElse(anchor.front())));
    }

    /** " and " with an amount of money, for a message that has named the materials; nothing for no money. */
    static net.minecraft.network.chat.MutableComponent andMoney(int n) {
        return n > 0 ? Component.literal(" and ").append(Money.text(n)) : Component.empty();
    }

    /** One chat line for a refusal. */
    static String describe(TownBuilding.Refusal r, TownBuilding kind) {
        return switch (r) {
            case NOT_LEADER -> "Only your town's leader or a steward places buildings.";
            case NO_PLOT -> "Aim at a plot: a 7x7 square round the square or in a ward.";
            case OUTSIDE_GRID -> "That plot is past the edge of your town. Grow the town to reach it.";
            case TAKEN -> "That plot already has a building.";
            case ONE_ONLY -> "Your town already has a " + kind.displayName + ".";
            case SMALL -> "A " + kind.displayName + " needs a town of Town size or larger.";
            case NO_BONE -> "A Bone Arch needs a Great Bone. Lift one from the skull of a bone field you settled, and use it on your Town Hall.";
            case NO_MINERALS -> "A World Garden needs one piece of each of the eight planet minerals in your pack.";
            case SHORT -> kind.displayName + " needs " + kind.materials + " materials" + (kind.money() > 0 ? " from the stockpile and " + Money.text(kind.money()).getString() + "." : " from the stockpile.");
            case BLOCKED -> "Something built is in the way. Clear the plot first.";
        };
    }

    /**
     * Places a building where the leader aimed: the checks, the payment and the work order. Returns the order, or
     * empty with the reason sent to the player.
     */
    public static Optional<WorkOrder> place(ServerPlayer p, ServerLevel level, TownBuilding kind, BlockPos ground) {
        return place(p, level, kind, ground, false);
    }

    /**
     * As {@link #place}; a {@code packed} building (one packed up to move) was paid for when it was first built: the
     * stockpile pays nothing, and it goes up as a repair, with no second celebration.
     */
    public static Optional<WorkOrder> place(ServerPlayer p, ServerLevel level, TownBuilding kind, BlockPos ground, boolean packed) {
        return place(p, level, kind, ground, packed, 0);
    }

    /** As above, turned {@code extra} quarter turns by the leader ({@link #TURN}). */
    public static Optional<WorkOrder> place(ServerPlayer p, ServerLevel level, TownBuilding kind, BlockPos ground, boolean packed, int extra) {
        return place(p, level, kind, ground, packed, extra, 1);
    }

    /** As above; a {@code packed} building goes up again at the level it had, or the highest the town may hold if that is less. */
    public static Optional<WorkOrder> place(ServerPlayer p, ServerLevel level, TownBuilding kind, BlockPos ground, boolean packed, int extra, int packedLevel) {
        var colony = dev.primordia.neoforge.voyage.Outposts.here(p, level);
        if (colony.isPresent()) return dev.primordia.neoforge.voyage.Outposts.place(p, level, colony.get(), kind, ground, extra);
        Optional<Town> led = Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD);
        if (led.isEmpty()) return refuse(p, TownBuilding.Refusal.NOT_LEADER, kind);
        Town town = led.get();
        int stands = packed ? Math.min(dev.primordia.core.civ.BuildingLevels.clamp(kind, packedLevel), dev.primordia.core.civ.BuildingLevels.most(kind, town.level())) : 1;
        if (!level.dimension().location().toString().equals(town.hall().dim())) return refuse(p, TownBuilding.Refusal.NO_PLOT, kind);
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        int rings = Towns.size(p.server, town).rings;
        Optional<CityPlan.Plot> aimed = plotAt(hall, ground, CityPlan.MAX_RINGS);
        TownSavedData data = TownSavedData.get(p.server);
        var ledger = data.ledger(town.id());
        var built = data.buildings(town.id());
        Optional<Site> site = aimed.map(pl -> site(hall, pl, kind, palette(p.server, town, level, hall), rings,
                q -> built.stream().anyMatch(b -> b.plots().contains(q)), TownGroundLayer.floor(p.server, level, town, pl, ground.getY()), extra, OwnPlans.of(p.server, town.id())));
        Optional<CityPlan.Plot> plot = site.map(Site::plot);
        boolean ward = site.map(Site::ward).orElse(false);
        Optional<TownBuilding.Refusal> no = TownBuilding.refusal(kind, plot, ward, rings, built,
                packed ? Long.MAX_VALUE : ledger.amount(Resource.MATERIALS), packed ? Long.MAX_VALUE : Money.reach(p, town.id()))
                .or(() -> noBone(p.server, town, kind)).or(() -> packed ? Optional.empty() : noMinerals(p, kind));
        Optional<Blueprint> bp = site.flatMap(st -> Blueprints.get(st.blueprint()));
        if (no.isEmpty() && bp.isEmpty()) return refuse(p, TownBuilding.Refusal.NO_PLOT, kind);
        BlockPos origin = site.map(Site::origin).orElse(ground);
        int turns = site.map(Site::turns).orElse(0);
        java.util.Set<BlockPos> trees = java.util.Set.of();
        if (no.isEmpty()) {
            dev.primordia.core.claim.Claimant land = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, town.id());
            List<BlockPos> footprint = TribeHuts.footprint(bp.get(), origin, turns);
            trees = TownClearing.standing(level, town, footprint, origin.getY(), built);
            for (BlockPos c : footprint) {
                if (Claims.ownerAt(p.server, level.dimension(), c).filter(land::equals).isEmpty()) { no = Optional.of(TownBuilding.Refusal.OUTSIDE_GRID); break; }
                if (!TribeHuts.clearable(level.getBlockState(c)) && !trees.contains(c) && !TownGroundLayer.cuts(p.server, level, town, c)) { no = Optional.of(TownBuilding.Refusal.BLOCKED); break; }
            }
            if (no.isEmpty()) {
                TownGroundLayer.stake(p.server, level, town, site.get().x0() - hall.getX(), site.get().z0() - hall.getZ(), site.get().size());
                for (BlockPos c : footprint) if (!TribeHuts.clearable(level.getBlockState(c)) && !trees.contains(c)) { no = Optional.of(TownBuilding.Refusal.BLOCKED); break; }
            }
        }
        if (no.isPresent()) return refuse(p, no.get(), kind);

        WorkOrder o = new WorkOrder(UUID.randomUUID(), Owner.settlement(town.id()), dev.primordia.core.civ.BuildingLevels.id(site.get().blueprint(), stands, site.get().plot()), town.hall().dim(),
                origin.getX(), origin.getY(), origin.getZ(), turns, true);
        if (WorkData.get(p.server).board().add(o, 3).isPresent()) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.town_buildings.builders_already_have_too");
            return Optional.empty();
        }
        WorkData.get(p.server).setDirty();
        if (!trees.isEmpty()) TownClearing.fell(level, town, trees, built);
        if (!packed) TownStores.spend(p, town.id(), kind.materials, kind.money(), MoneyRules.BUILDING);
        if (!packed && kind == TownBuilding.WORLD_GARDEN) Minerals.takeSet(p);
        data.addBuilding(town.id(), new TownBuilding.Placed(kind, plot.get(), o.id(), false, ward, packed).atLevel(stands));
        level.playSound(null, origin, PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        Notify.news(p, Notify.Tone.NEWS, packed ? "civ.town_buildings.moved_builders_raise" : "civ.town_buildings.planned_builders_raise_from", kind.displayName);
        return Optional.of(o);
    }

    // ---- moving -------------------------------------------------------------------------------------------------

    /** A second sneak-use within this many ticks packs the building up (the first only asks). */
    static final int CONFIRM_TICKS = 100;

    private record Asked(UUID order, long at) {}
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Asked>> ASKED =
            dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new java.util.HashMap<>()); // memory-only: which building each leader was just asked about

    /** The building of the player's town on the plot at {@code ground}, with its town. */
    static Optional<Map.Entry<Town, TownBuilding.Placed>> buildingAt(ServerPlayer p, ServerLevel level, BlockPos ground) {
        Optional<Town> led = Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD);
        if (led.isEmpty() || !level.dimension().location().toString().equals(led.get().hall().dim())) return Optional.empty();
        Town town = led.get();
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        Optional<CityPlan.Plot> plot = plotAt(hall, ground, CityPlan.MAX_RINGS);
        if (plot.isEmpty()) return Optional.empty();
        for (TownBuilding.Placed b : TownSavedData.get(p.server).buildings(town.id()))
            if (b.plots().contains(plot.get())) return Optional.of(Map.entry(town, b));
        return Optional.empty();
    }

    /**
     * Sneak-use of the Town Blueprint on a plot with a building: the first time asks, the second packs it up. Returns
     * whether there was a building to ask about.
     */
    static boolean packUpClick(ServerPlayer p, ServerLevel level, BlockPos ground, ItemStack blueprint) {
        var at = buildingAt(p, level, ground);
        if (at.isEmpty()) return false;
        TownBuilding.Placed b = at.get().getValue();
        Asked asked = ASKED.get().get(p.getUUID());
        long now = level.getGameTime();
        boolean plan = !b.done();
        if (asked == null || !asked.order().equals(b.order()) || now - asked.at() > CONFIRM_TICKS) {
            ASKED.get().put(p.getUUID(), new Asked(b.order(), now));
            Notify.bar(p, Notify.Tone.NEWS, plan ? "civ.town_buildings.cancel_ask" : "civ.town_buildings.pack_up_ask", b.kind().displayName);
            return true;
        }
        ASKED.get().remove(p.getUUID());
        if (plan) cancel(p, level, ground, blueprint);
        else packUp(p, level, ground, blueprint);
        return true;
    }

    /**
     * Packs a building up so it can be placed on another plot: its blocks come down, its plot is freed, it stops
     * counting, and the blueprint carries it: placing that kind again is free and the builders raise it there. The
     * Unity Spire stays where it is (its Stone and banners belong to the spot). Returns whether it was packed up.
     */
    public static boolean packUp(ServerPlayer p, ServerLevel level, BlockPos ground, ItemStack blueprint) {
        var at = buildingAt(p, level, ground);
        if (at.isEmpty()) return false;
        Town town = at.get().getKey();
        TownBuilding.Placed b = at.get().getValue();
        Optional<WorkOrder> o = WorkData.get(p.server).board().get(b.order());
        if (o.isEmpty()) return false;
        if (b.kind() == TownBuilding.SPIRE) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.town_buildings.spire_stays");
            return false;
        }
        if (b.refitting()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.town_refits.busy", b.kind().displayName);
            return false;
        }
        String carried = blueprint.get(PACKED.get());
        if (carried != null) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.town_buildings.place_packed_first", TownBuilding.byId(carried).map(k -> k.displayName).orElse(carried));
            return false;
        }
        Building.takeDown(level, o.get());
        o.get().retire();
        WorkData.get(p.server).setDirty();
        TownSavedData.get(p.server).removeBuilding(town.id(), b.order());
        TownWards.handsOff(p.server, town.id(), b.plot());
        carry(blueprint, b);
        level.playSound(null, new BlockPos(o.get().x(), o.get().y(), o.get().z()), PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 0.8f);
        Notify.news(p, Notify.Tone.NEWS, "civ.town_buildings.packed_up", b.kind().displayName);
        return true;
    }

    /**
     * Cancels a building still being built (playtest 19 Dec: "cannot cancel plan to build"): what the builders put
     * up comes down, its plot is freed, and the town gets its materials and money back. A packed-up building
     * being raised again goes back onto the blueprint instead. Returns whether it was cancelled.
     */
    public static boolean cancel(ServerPlayer p, ServerLevel level, BlockPos ground, ItemStack blueprint) {
        var at = buildingAt(p, level, ground);
        if (at.isEmpty() || at.get().getValue().done()) return false;
        Town town = at.get().getKey();
        TownBuilding.Placed b = at.get().getValue();
        Optional<WorkOrder> o = WorkData.get(p.server).board().get(b.order());
        if (b.repairing() && blueprint.get(PACKED.get()) != null) {
            String carried = blueprint.get(PACKED.get());
            Notify.bar(p, Notify.Tone.DANGER, "civ.town_buildings.place_packed_first", TownBuilding.byId(carried).map(k -> k.displayName).orElse(carried));
            return false;
        }
        if (o.isPresent()) {
            Building.takeDown(level, o.get());
            o.get().retire();
            WorkData.get(p.server).setDirty();
        }
        TownSavedData data = TownSavedData.get(p.server);
        data.removeBuilding(town.id(), b.order());
        TownWards.handsOff(p.server, town.id(), b.plot());
        if (b.repairing()) {
            carry(blueprint, b);
            Notify.news(p, Notify.Tone.NEWS, "civ.town_buildings.packed_up", b.kind().displayName);
        } else {
            TownStores.refund(p.server, town.id(), b.kind().materials, b.kind().money());
            if (b.kind() == TownBuilding.WORLD_GARDEN) Minerals.giveSet(p);
            Notify.news(p, Notify.Tone.NEWS, "civ.town_buildings.cancelled", b.kind().displayName, b.kind().materials, andMoney(b.kind().money()));
        }
        o.ifPresent(w -> level.playSound(null, new BlockPos(w.x(), w.y(), w.z()), PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 0.7f));
        return true;
    }

    /** Sneak-use of the blueprint on an empty plot: the next building it places is turned a quarter more. */
    public static void turnClick(ServerPlayer p, ItemStack blueprint) {
        int t = Math.floorMod(turnOf(blueprint) + 1, 4);
        if (t == 0) blueprint.remove(TURN.get());
        else blueprint.set(TURN.get(), t);
        p.playNotifySound(PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 0.6f, 1.4f);
        Notify.bar(p, Notify.Tone.NEWS, t == 0 ? "civ.town_buildings.turned_back" : "civ.town_buildings.turned", t * 90);
    }

    /** Why the player's town can't place a building here, if the grid, the prices or the plot are why; {@link #place} checks the ground. */
    static Optional<net.minecraft.network.chat.Component> whyNot(ServerPlayer p, ServerLevel level, TownBuilding kind, BlockPos ground) {
        Optional<Town> led = Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD);
        if (led.isEmpty()) return Optional.of(Component.literal(describe(TownBuilding.Refusal.NOT_LEADER, kind)));
        Town town = led.get();
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        int rings = Towns.size(p.server, town).rings;
        var built = TownSavedData.get(p.server).buildings(town.id());
        var ledger = TownSavedData.get(p.server).ledger(town.id());
        Optional<Site> site = plotAt(hall, ground, CityPlan.MAX_RINGS).map(pl -> site(hall, pl, kind, palette(p.server, town, level, hall), rings,
                q -> built.stream().anyMatch(b -> b.plots().contains(q)), ground.getY(), 0, OwnPlans.of(p.server, town.id())));
        return TownBuilding.refusal(kind, site.map(Site::plot), site.map(Site::ward).orElse(false), rings, built, ledger.amount(Resource.MATERIALS), Money.reach(p, town.id()))
                .or(() -> noBone(p.server, town, kind)).or(() -> noMinerals(p, kind))
                .map(r -> Component.literal(describe(r, kind)));
    }

    /**
     * Starts on a building of a town's draft with nobody there to order it: its price comes from the stockpile and the town's fund.
     * Why not, or empty when it is ordered. Without {@code go} it only looks.
     */
    static Optional<Component> raise(MinecraftServer server, ServerLevel level, Town town, dev.primordia.core.civ.TownDraft.Entry e, boolean go) {
        TownBuilding kind = e.kind();
        BlockPos hall = Towns.hallOf(town);
        int rings = Towns.size(server, town).rings;
        TownSavedData data = TownSavedData.get(server);
        var built = data.buildings(town.id());
        Optional<BlockPos> ground = TownChanges.ground(level, town, e.plot());
        if (ground.isEmpty()) return Optional.of(Notify.text("civ.draft.blocked", kind.displayName));
        int y = ground.get().getY();
        // One pencilled on a single plot stays on it, even where its whole ward has come free since.
        Site site = site(hall, e.plot(), kind, palette(server, town, level, hall), rings,
                q -> !e.plots().contains(q) || built.stream().anyMatch(b -> b.plots().contains(q)), y, 0, OwnPlans.of(server, town.id()));
        Optional<TownBuilding.Refusal> no = TownBuilding.refusal(kind, Optional.of(site.plot()), site.ward(), rings, built,
                data.ledger(town.id()).amount(Resource.MATERIALS), Money.fund(server, town.id())).or(() -> noBone(server, town, kind)).or(() -> noMinerals(null, kind));
        if (no.equals(Optional.of(TownBuilding.Refusal.SHORT))) return Optional.of(Notify.text("civ.draft.short", kind.displayName, kind.materials, andMoney(kind.money())));
        Optional<Blueprint> bp = Blueprints.get(site.blueprint());
        if (no.isEmpty() && bp.isEmpty()) no = Optional.of(TownBuilding.Refusal.NO_PLOT);
        if (no.isPresent()) return Optional.of(Component.literal(describe(no.get(), kind)));
        var land = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, town.id());
        List<BlockPos> footprint = TribeHuts.footprint(bp.get(), site.origin(), site.turns());
        for (BlockPos c : footprint) if (!level.isLoaded(c)) return Optional.of(Notify.text("civ.draft.far"));
        if (go) TownGroundLayer.stake(server, level, town, site.x0() - hall.getX(), site.z0() - hall.getZ(), site.size());
        java.util.Set<BlockPos> trees = TownClearing.standing(level, town, footprint, y, built);
        for (BlockPos c : footprint) {
            if (Claims.ownerAt(server, level.dimension(), c).filter(land::equals).isEmpty()) return Optional.of(Notify.text("civ.draft.land", kind.displayName));
            if (!TribeHuts.clearable(level.getBlockState(c)) && !trees.contains(c) && (go || !TownGroundLayer.cuts(server, level, town, c))) return Optional.of(Notify.text("civ.draft.blocked", kind.displayName));
        }
        if (!go) return Optional.empty();
        WorkOrder o = new WorkOrder(UUID.randomUUID(), Owner.settlement(town.id()), dev.primordia.core.civ.BuildingLevels.id(site.blueprint(), 1), town.hall().dim(),
                site.origin().getX(), site.origin().getY(), site.origin().getZ(), site.turns(), true);
        if (WorkData.get(server).board().add(o, 3).isPresent()) return Optional.of(Notify.text("civ.draft.busy"));
        if (kind.money() > 0 && !Money.charge(server, town.id(), kind.money(), MoneyRules.BUILDING)) {
            o.retire();
            WorkData.get(server).setDirty();
            return Optional.of(Notify.text("civ.draft.short", kind.displayName, kind.materials, andMoney(kind.money())));
        }
        WorkData.get(server).setDirty();
        if (!trees.isEmpty()) TownClearing.fell(level, town, trees, built);
        data.putLedger(town.id(), data.ledger(town.id()).spend(Map.of(Resource.MATERIALS, (long) kind.materials)));
        data.addBuilding(town.id(), new TownBuilding.Placed(kind, site.plot(), o.id(), false, site.ward()));
        level.playSound(null, site.origin(), PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        return Optional.empty();
    }

    /** A Bone Arch waits for the Great Bone its town's leader carries to the Hall. */
    private static Optional<TownBuilding.Refusal> noBone(MinecraftServer server, Town town, TownBuilding kind) {
        return kind == TownBuilding.BONE_ARCH && !dev.primordia.neoforge.home.HomeGreatBone.atHall(server, town.id())
                ? Optional.of(TownBuilding.Refusal.NO_BONE) : Optional.empty();
    }

    /** A World Garden is raised from the minerals whoever orders it carries. Nobody carries any for a building of the town's draft. */
    private static Optional<TownBuilding.Refusal> noMinerals(@org.jetbrains.annotations.Nullable ServerPlayer p, TownBuilding kind) {
        return kind == TownBuilding.WORLD_GARDEN && (p == null || !Minerals.hasSet(p)) ? Optional.of(TownBuilding.Refusal.NO_MINERALS) : Optional.empty();
    }

    private static Optional<WorkOrder> refuse(ServerPlayer p, TownBuilding.Refusal r, TownBuilding kind) {
        p.displayClientMessage(Component.literal(describe(r, kind)).withStyle(ChatFormatting.RED), true);
        return Optional.empty();
    }

    /** Marks finished buildings done. A cancelled order frees its plot (the cost is not refunded: blocks may stand). */
    public static void checkFinished(MinecraftServer server) {
        TownSavedData data = TownSavedData.get(server);
        var board = WorkData.get(server).board();
        for (Town t : data.all()) {
            for (TownBuilding.Placed b : data.buildings(t.id())) {
                if (b.done() && !b.refitting()) continue;
                Optional<WorkOrder> o = board.get(b.order());
                if (o.isEmpty() || o.get().status() == WorkOrder.Status.CANCELLED) data.removeBuilding(t.id(), b.order());
                else if (o.get().status() == WorkOrder.Status.DONE) {
                    int stands = Math.max(b.level(), dev.primordia.core.civ.BuildingLevels.levelOf(o.get().blueprint())); // a level paid for is never lost
                    data.putBuilding(t.id(), b.finished(stands));
                    if (stands > b.level()) TownRefits.raised(server, t, b, stands);
                    if (b.refitting()) continue; // the same building in another form: it never stopped counting
                    if (b.repairing()) { // a repair gets its effect back, not a second celebration
                        ServerPlayer leader = server.getPlayerList().getPlayer(t.leader());
                        if (leader != null) Notify.event(leader, "town", "civ.town_buildings.repaired", t.name(), b.kind().displayName);
                        continue;
                    }
                    ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(Registries.DIMENSION,
                            net.minecraft.resources.ResourceLocation.parse(o.get().dimension())));
                    if (Crews.has(server, t.id(), Specialty.MASONS)) TownStores.refund(server, t.id(), (long) (b.kind().materials * Specialty.LEFT_OVER), 0);
                    Crews.built(server, t.id(), b.plot().key());
                    if (level != null) TownClearing.round(level, t, b, o.get().y(), data.buildings(t.id()));
                    if (b.kind().civic()) continue; // it costs next to nothing, so it drops no Cheer
                    // Cheer for the members who are there to see it (cheer-design.md).
                    int mood = dev.primordia.core.civ.TownEffects.cheer(data.buildings(t.id()), Towns.size(server, t).rings, TownWards.of(server, t.id()));
                    if (level != null) Cheer.dropForMembers(level, t, new BlockPos(o.get().x(), o.get().y(), o.get().z()),
                            dev.primordia.core.civ.CheerRules.building(mood), dev.primordia.core.civ.CheerRules.REACH);
                }
            }
        }
    }

    /** Finished buildings are checked against their real blocks every this many ticks (10 seconds, as tribe huts). */
    static final int INTACT_PERIOD = 200;

    /**
     * The tribe huts' rule for town buildings ({@link TribeHuts#checkIntact}): a finished building that lost blocks
     * goes back to the builders, who patch it; with {@link TribeHuts#WRECKED_SHARE} or more gone it stops counting
     * (its effect, town size, Renown, cheer) until it is repaired. Fire on and around a building is put out.
     */
    public static void checkIntact(MinecraftServer server) {
        TownSavedData data = TownSavedData.get(server);
        var board = WorkData.get(server).board();
        for (Town t : data.all()) {
            for (TownBuilding.Placed b : data.buildings(t.id())) {
                Optional<WorkOrder> found = board.get(b.order());
                if (found.isEmpty()) continue;
                WorkOrder o = found.get();
                ServerLevel level = TribeHuts.levelOf(server, o);
                if (level == null) continue;
                if (b.done() || b.repairing()) TribeHuts.douse(level, t.id(), o);
                if (!b.done() || b.refitting()) continue; // its builders are at it already
                int gone = gone(level, o);
                if (gone <= 0) continue;
                o.reopen();
                WorkData.get(server).setDirty();
                if (gone < TribeHuts.hutBlocks(o).size() * TribeHuts.WRECKED_SHARE) continue;
                data.putBuilding(t.id(), b.damaged());
                ServerPlayer leader = server.getPlayerList().getPlayer(t.leader());
                if (leader != null) Notify.alert(leader, "civ.town_buildings.wrecked_stops_counting_until", t.name(), b.kind().displayName);
            }
        }
    }

    /**
     * How many of a building's blocks are missing or burning; -1 if any of it is not loaded (not checked now). None where
     * all that is missing has nothing to hold on to, as the lamp under a House's hollow roof: it would fall again, and the
     * town's builders would mend that House for ever.
     */
    public static int gone(ServerLevel level, WorkOrder o) {
        Optional<Blueprint> bp = Blueprints.get(o.blueprint());
        if (bp.isEmpty()) return 0;
        int gone = 0;
        boolean holds = false;
        for (Blueprint.Placement step : Building.steps(bp.get(), o.turns())) {
            var want = step.isAir() ? Optional.<net.minecraft.world.level.block.state.BlockState>empty() : Building.stateOf(step.block());
            if (want.isEmpty()) continue; // as TribeHuts.hutBlocks
            BlockPos p = Building.posOf(o, step);
            if (!level.isLoaded(p)) return -1;
            net.minecraft.world.level.block.state.BlockState s = level.getBlockState(p);
            if (!s.isAir() && !s.is(net.minecraft.tags.BlockTags.FIRE)) continue;
            gone++;
            holds |= want.get().canSurvive(level, p);
        }
        return holds ? gone : 0;
    }

    /** Blocks still to place, for a status line. */
    static int remaining(WorkOrder o) {
        return Blueprints.get(o.blueprint()).map(bp -> Building.steps(bp, o.turns()).size() - o.placed()).orElse(0);
    }
}
