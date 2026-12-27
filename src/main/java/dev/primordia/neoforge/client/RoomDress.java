package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ship.Inside;
import dev.primordia.core.voyage.ship.RoomTrim;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.Side;
import dev.primordia.core.voyage.ship.Zone;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Interiors;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Draws the shell of a ship's rooms with what dresses it ({@link RoomTrim}): the parts go into the same piece of the world the walls
 * are in, so they cost what more of a wall would, once, as it is drawn up. The rooms' own colours go on as each part does.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class RoomDress {
    private RoomDress() {}

    /** A lamp's or a strip's own faces: they shine in their room's colour. */
    private static final int GLOW = 1;
    private static final Direction[] FLAT = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    /** What is on one block, and the room each of its sides is seen from. */
    private record On(List<RoomTrim.Part> parts, Map<Direction, Zone> rooms) {}

    private static final ModelProperty<On> ON = new ModelProperty<>();

    /** The parts as they were baked, and turned and coloured as they were first asked for. Read by the threads that draw chunks. */
    private static volatile Parts parts = new Parts(Map.of());

    private record Key(RoomTrim.Part part, @Nullable Direction side) {}

    private record Parts(Map<String, BakedModel> models, Map<Key, List<BakedQuad>> made) {
        Parts(Map<String, BakedModel> models) {
            this(models, new ConcurrentHashMap<>());
        }

        /** The faces of a part: those hidden by a block on a side of it, or with null the rest. */
        List<BakedQuad> of(RoomTrim.Part part, @Nullable Direction side) {
            return made.computeIfAbsent(new Key(part, side), k -> {
                BakedModel m = models.get(part.model());
                if (m == null) return List.of();
                int turns = turns(way(part.side()));
                Direction from = side;
                if (side != null && side.getAxis() != Direction.Axis.Y) for (int i = 0; i < turns; i++) from = from.getCounterClockWise();
                List<BakedQuad> out = new ArrayList<>();
                for (BakedQuad q : m.getQuads(null, from, RandomSource.create(0), ModelData.EMPTY, null)) out.add(coloured(turned(q, turns), part.zone()));
                return List.copyOf(out);
            });
        }
    }

    @SubscribeEvent
    public static void models(ModelEvent.RegisterAdditional e) {
        for (String name : RoomTrim.models()) e.register(model(name));
    }

    private static ModelResourceLocation model(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "block/ship_trim_" + name));
    }

    @SubscribeEvent
    public static void baked(ModelEvent.ModifyBakingResult e) {
        Map<String, BakedModel> made = new HashMap<>();
        for (String name : RoomTrim.models()) if (e.getModels().get(model(name)) instanceof BakedModel m) made.put(name, m);
        parts = new Parts(made);
        for (Block b : new Block[]{Interiors.WALL_LOW.get(), Interiors.WALL.get(), Interiors.WALL_HIGH.get(), Interiors.WINDOW.get(), Interiors.DECK.get(), Interiors.DECK_COCKPIT.get(),
                Interiors.DECK_CABIN.get(), Interiors.DECK_HOLD.get(), Interiors.DECK_ENGINE.get(), Interiors.LAMP.get()})
            for (BlockState s : b.getStateDefinition().getPossibleStates()) e.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(s), (k, own) -> new Dressed(own));
    }

    private static Direction way(Side s) {
        return Direction.getNearest(s.x, s.y, s.z);
    }

    private static Side side(Direction d) {
        return switch (d) {
            case NORTH -> Side.BACK;
            case SOUTH -> Side.FRONT;
            case EAST -> Side.RIGHT;
            case WEST -> Side.LEFT;
            case UP -> Side.UP;
            case DOWN -> Side.DOWN;
        };
    }

    /** Quarter turns to the right from the north. */
    private static int turns(Direction d) {
        for (int i = 0; i < 4; i++) if (FLAT[i] == d) return i;
        return 0;
    }

    /** What is seen of a ship's plot, as {@link RoomTrim} asks for it. */
    private record Round(BlockAndTintGetter level, Rooms.Corner from) implements RoomTrim.View {
        private BlockState state(int x, int y, int z) {
            return level.getBlockState(new BlockPos(from.x() + x, from.y() + y, from.z() + z));
        }

        @Override
        public RoomTrim.What at(int x, int y, int z) {
            BlockState s = state(x, y, z);
            if (s.isAir()) return RoomTrim.What.AIR;
            Block b = s.getBlock();
            if (b instanceof Interiors.WallBlock) return RoomTrim.What.WALL;
            if (b instanceof Interiors.DeckBlock) return RoomTrim.What.DECK;
            if (b instanceof Interiors.WindowBlock) return RoomTrim.What.WINDOW;
            if (b == Interiors.LADDER.get()) return RoomTrim.What.LADDER;
            if (b == Interiors.DOOR.get() || b == Interiors.HATCH.get()) return RoomTrim.What.SHUT;
            return b instanceof Interiors.PanelBlock ? RoomTrim.What.PANEL : RoomTrim.What.OPEN;
        }

        @Override
        public Zone zone(int x, int y, int z) {
            BlockState s = state(x, y, z);
            return s.getBlock() instanceof Interiors.DeckBlock ? s.getValue(Interiors.DeckBlock.ZONE) : Zone.NONE;
        }

        @Override
        public boolean shows(int x, int y, int z, Side side) {
            BlockState s = state(x, y, z);
            return s.getBlock() instanceof Interiors.WallBlock && way(side) == s.getValue(Interiors.PanelBlock.FACING)
                    && (s.getValue(Interiors.WallBlock.DETAIL).live() || s.getValue(Interiors.WallBlock.DETAIL) == Inside.Detail.BURST);
        }
    }

    /** Whose inside a wall's or a window's side is. */
    private static Inside style(BlockState s, Direction side) {
        return s.getBlock() instanceof Interiors.WallBlock && side == s.getValue(Interiors.PanelBlock.FACING).getOpposite() ? s.getValue(Interiors.OTHER) : s.getValue(Interiors.STYLE);
    }

    private static On on(BlockAndTintGetter level, BlockPos pos, BlockState s) {
        int plot = Rooms.plotAt(pos.getX(), pos.getZ());
        if (plot == 0) return new On(List.of(), Map.of());
        Rooms.Corner from = Rooms.corner(plot);
        Round v = new Round(level, from);
        int x = pos.getX() - from.x(), y = pos.getY() - from.y(), z = pos.getZ() - from.z();
        Map<Direction, Zone> rooms = new EnumMap<>(Direction.class);
        if (s.getBlock() instanceof Interiors.DeckBlock) {
            rooms.put(Direction.UP, s.getValue(Interiors.DeckBlock.ZONE));
            rooms.put(Direction.DOWN, v.zone(x, y - Rooms.UP, z));
            List<RoomTrim.Part> all = new ArrayList<>(RoomTrim.under(v, x, y, z));
            if (s.getValue(Interiors.STYLE) == Inside.PLAIN) all.addAll(RoomTrim.over(v, x, y, z));
            return new On(all, rooms);
        }
        boolean window = s.getBlock() instanceof Interiors.WindowBlock;
        int up = window ? s.getValue(Interiors.WindowBlock.PANE) / 3 + 1 : s.is(Interiors.WALL_LOW.get()) ? RoomTrim.LOW : s.is(Interiors.WALL.get()) ? RoomTrim.MID : RoomTrim.HIGH;
        for (Direction d : FLAT) if ((window ? RoomTrim.room(v, x, y, z, side(d), up) : RoomTrim.seen(v, x, y, z, side(d), up)) instanceof Zone in && in != Zone.NONE) rooms.put(d, in);
        if (window) return new On(s.getValue(Interiors.STYLE) == Inside.PLAIN ? RoomTrim.window(v, x, y, z, up) : List.of(), rooms);
        return new On(RoomTrim.wall(v, x, y, z, up, side -> style(s, way(side)) == Inside.PLAIN), rooms);
    }

    /** A block of the shell, with what is on it. */
    private static final class Dressed extends BakedModelWrapper<BakedModel> {
        Dressed(BakedModel own) {
            super(own);
        }

        @Override
        public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState s, ModelData data) {
            ModelData own = super.getModelData(level, pos, s, data);
            On on = on(level, pos, s);
            return on.rooms.isEmpty() ? own : own.derive().with(ON, on).build();
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState s, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
            List<BakedQuad> own = super.getQuads(s, side, random, data, type);
            On on = data.get(ON);
            if (on == null || s == null) return own;
            boolean window = s.getBlock() instanceof Interiors.WindowBlock, solid = type == null || type == RenderType.solid();
            List<BakedQuad> out = new ArrayList<>(own.size() + 8);
            // A plain wall's own face gives way to its room's panel. What is fixed to it stays, and looks as its room does.
            boolean bare = side != null && s.getBlock() instanceof Interiors.WallBlock && on.rooms.containsKey(side) && style(s, side) == Inside.PLAIN;
            // What stands out from a deck hangs below it, and from a wall it is on its first side.
            Direction of = side != null ? side : s.getBlock() instanceof Interiors.DeckBlock ? Direction.DOWN : s.getValue(Interiors.PanelBlock.FACING);
            Zone z = window ? null : on.rooms.get(of);
            if (!bare) for (BakedQuad q : own) {
                out.add(z == null || z == Zone.NONE ? q : coloured(q, z));
            }
            if (solid) for (RoomTrim.Part p : on.parts) out.addAll(parts.of(p, side));
            return out;
        }

        @Override
        public net.neoforged.neoforge.client.ChunkRenderTypeSet getRenderTypes(BlockState s, RandomSource random, ModelData data) {
            var own = super.getRenderTypes(s, random, data);
            On on = data.get(ON);
            return on == null || on.parts.isEmpty() || !(s.getBlock() instanceof Interiors.WindowBlock) ? own
                    : net.neoforged.neoforge.client.ChunkRenderTypeSet.union(own, net.neoforged.neoforge.client.ChunkRenderTypeSet.of(RenderType.solid()));
        }
    }

    // ---- faces ----------------------------------------------------------------------------------------------------------

    /** A corner's numbers in a face: its place in the first three, its colour in the fourth, its way in the eighth. */
    private static final int STEP = 8, COLOUR = 3, NORMAL = 7;

    /** A face turned to the right about the middle of its block. */
    private static BakedQuad turned(BakedQuad q, int turns) {
        if (turns == 0) return q;
        int[] v = q.getVertices().clone();
        for (int c = 0; c < 4; c++) {
            int at = c * STEP;
            float x = Float.intBitsToFloat(v[at]) - 0.5f, z = Float.intBitsToFloat(v[at + 2]) - 0.5f;
            int n = v[at + NORMAL];
            byte nx = (byte) n, nz = (byte) (n >> 16);
            for (int i = 0; i < turns; i++) {
                float was = x;
                x = -z;
                z = was;
                byte b = nx;
                nx = (byte) -nz;
                nz = b;
            }
            v[at] = Float.floatToRawIntBits(x + 0.5f);
            v[at + 2] = Float.floatToRawIntBits(z + 0.5f);
            v[at + NORMAL] = n & 0xFF00FF00 | nx & 0xFF | (nz & 0xFF) << 16;
        }
        Direction d = q.getDirection();
        if (d.getAxis() != Direction.Axis.Y) for (int i = 0; i < turns; i++) d = d.getClockWise();
        return new BakedQuad(v, q.getTintIndex(), d, q.getSprite(), q.isShade(), q.hasAmbientOcclusion());
    }

    /** A face in the colours of a room: what shines in its light's, the rest washed with it. */
    private static BakedQuad coloured(BakedQuad q, Zone z) {
        int rgb = q.getTintIndex() == GLOW ? z.look.glow : z.look.tint;
        int[] v = q.getVertices().clone();
        for (int c = 0; c < 4; c++) {
            int was = v[c * STEP + COLOUR]; // alpha, blue, green, red
            v[c * STEP + COLOUR] = was & 0xFF000000 | (was >> 16 & 255) * (rgb & 255) / 255 << 16 | (was >> 8 & 255) * (rgb >> 8 & 255) / 255 << 8 | (was & 255) * (rgb >> 16 & 255) / 255;
        }
        return new BakedQuad(v, -1, q.getDirection(), q.getSprite(), q.isShade(), q.hasAmbientOcclusion());
    }
}
