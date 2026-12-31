package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ship.FindShelf;
import dev.primordia.core.voyage.ship.Inside;
import dev.primordia.core.voyage.ship.RoomTrim;
import dev.primordia.core.voyage.ship.Lamps;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.Side;
import dev.primordia.core.voyage.ship.Zone;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.RoomView;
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
    /** The tint of a trophy's cloth and studs. */
    private static final int DYE = 2;
    private static final Direction[] FLAT = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    /** What is on one block, and the room each of its sides is seen from. */
    private record On(List<RoomTrim.Part> parts, Map<Direction, Zone> rooms, Map<Direction, Lamps> lamps, @Nullable ShelfClient.Filled niche, List<TrophyClient.Seen> trophies, boolean middled) {
        On(List<RoomTrim.Part> parts, Map<Direction, Zone> rooms, Map<Direction, Lamps> lamps) {
            this(parts, rooms, lamps, null, List.of(), false);
        }

        /** How the lamps are set in the room on that side. */
        Lamps lamps(Direction side) {
            return lamps.getOrDefault(side, Lamps.ROOM);
        }

        /** The same for a part: what is on a deck is in the room over it, and what hangs from it in the one below. */
        Lamps lamps(BlockState s, RoomTrim.Part p) {
            return lamps(!(s.getBlock() instanceof Interiors.DeckBlock) ? RoomView.way(p.side()) : p.model().equals("rug") || p.model().equals("plant") || p.model().equals("azalea") ? Direction.UP : Direction.DOWN);
        }
    }

    private static final ModelProperty<On> ON = new ModelProperty<>();

    /** The parts as they were baked, and turned and coloured as they were first asked for. Read by the threads that draw chunks. */
    private static volatile Parts parts = new Parts(Map.of());

    private record Key(RoomTrim.Part part, Lamps lamps, @Nullable Direction side) {}

    private record Parts(Map<String, BakedModel> models, Map<Key, List<BakedQuad>> made) {
        Parts(Map<String, BakedModel> models) {
            this(models, new ConcurrentHashMap<>());
        }

        /** The faces of a part: those hidden by a block on a side of it, or with null the rest. */
        List<BakedQuad> of(RoomTrim.Part part, Lamps lamps, @Nullable Direction side) {
            return made.computeIfAbsent(new Key(part, lamps, side), k -> {
                BakedModel m = models.get(part.model());
                if (m == null) return List.of();
                int turns = turns(RoomView.way(part.side()));
                Direction from = side;
                if (side != null && side.getAxis() != Direction.Axis.Y) for (int i = 0; i < turns; i++) from = from.getCounterClockWise();
                List<BakedQuad> out = new ArrayList<>();
                for (BakedQuad q : m.getQuads(null, from, RandomSource.create(0), ModelData.EMPTY, null)) out.add(coloured(turned(q, turns), part.zone(), lamps));
                if (part.centre()) out.replaceAll(q -> middled(q, part.small() ? (float) RoomTrim.SMALL : 1));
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

    /** Quarter turns to the right from the north. */
    private static int turns(Direction d) {
        for (int i = 0; i < 4; i++) if (FLAT[i] == d) return i;
        return 0;
    }

    /** Whose inside a wall's or a window's side is. */
    private static Inside style(BlockState s, Direction side) {
        return s.getBlock() instanceof Interiors.WallBlock && side == s.getValue(Interiors.PanelBlock.FACING).getOpposite() ? s.getValue(Interiors.OTHER) : s.getValue(Interiors.STYLE);
    }

    private static On on(BlockAndTintGetter level, BlockPos pos, BlockState s) {
        int plot = Rooms.plotAt(pos.getX(), pos.getZ());
        if (plot == 0) return new On(List.of(), Map.of(), Map.of());
        Rooms.Corner from = Rooms.corner(plot);
        RoomView v = new RoomView(level, from);
        int x = pos.getX() - from.x(), y = pos.getY() - from.y(), z = pos.getZ() - from.z();
        Map<Direction, Zone> rooms = new EnumMap<>(Direction.class);
        Map<Direction, Lamps> lamps = new EnumMap<>(Direction.class);
        if (s.getBlock() instanceof Interiors.DeckBlock) {
            rooms.put(Direction.UP, s.getValue(Interiors.DeckBlock.ZONE));
            rooms.put(Direction.DOWN, v.zone(x, y - Rooms.UP, z));
            List<RoomTrim.Part> all = new ArrayList<>(RoomTrim.under(v, x, y, z));
            if (s.getValue(Interiors.STYLE) == Inside.PLAIN) all.addAll(RoomTrim.over(v, x, y, z));
            all.addAll(RoomTrim.lamp(v, x, y, z));
            if (s.getBlock() instanceof Interiors.LampBlock && s.getValue(Interiors.STYLE) == Inside.PLAIN) all.addAll(RoomTrim.centre(v, x, y, z));
            lamps.put(Direction.UP, v.lamps(x, y, z));
            lamps.put(Direction.DOWN, v.lamps(x, y - Rooms.UP, z));
            return new On(all, rooms, lamps, null, List.of(), s.getBlock() instanceof Interiors.LampBlock && RoomTrim.middled(v, x, y, z));
        }
        boolean window = s.getBlock() instanceof Interiors.WindowBlock;
        int up = window ? s.getValue(Interiors.WindowBlock.PANE) / 3 + 1 : s.is(Interiors.WALL_LOW.get()) ? RoomTrim.LOW : s.is(Interiors.WALL.get()) ? RoomTrim.MID : RoomTrim.HIGH;
        for (Direction d : FLAT) if ((window ? RoomTrim.room(v, x, y, z, RoomView.side(d), up) : RoomTrim.seen(v, x, y, z, RoomView.side(d), up)) instanceof Zone in && in != Zone.NONE) {
            rooms.put(d, in);
            lamps.put(d, v.lamps(x + d.getStepX(), y - up, z + d.getStepZ()));
        }
        if (window) return new On(s.getValue(Interiors.STYLE) == Inside.PLAIN ? RoomTrim.window(v, x, y, z, up) : List.of(), rooms, lamps);
        List<RoomTrim.Part> parts = RoomTrim.wall(v, x, y, z, up, side -> style(s, RoomView.way(side)) == Inside.PLAIN);
        List<TrophyClient.Seen> trophies = up != RoomTrim.MID ? List.of() : TrophyClient.at(pos).stream()
                .filter(t -> !v.shows(x, y, z, t.hung().side()) && rooms.containsKey(RoomView.way(t.hung().side()))).toList();
        // They take the place of what was put up on that side.
        if (!trophies.isEmpty()) return new On(parts.stream().filter(p -> !RoomTrim.KEPT.contains(p.model()) || trophies.stream().noneMatch(t -> t.hung().side() == p.side())).toList(), rooms, lamps, null, trophies, false);
        ShelfClient.Filled niche = up != RoomTrim.HIGH ? ShelfClient.at(pos) : null;
        if (niche == null || v.shows(x, y, z, niche.side()) || !rooms.containsKey(RoomView.way(niche.side()))) return new On(parts, rooms, lamps);
        // The niche takes the place of the panel, and of what was put up on it. The posts at the wall's ends stay.
        List<RoomTrim.Part> all = new ArrayList<>(parts.stream().filter(p -> p.side() != niche.side() || p.model().startsWith("post_")).toList());
        all.add(new RoomTrim.Part("niche", niche.side(), Zone.QUARTERS));
        for (int i = 0; i < niche.worlds().size(); i++) all.add(new RoomTrim.Part("niche_stand_" + i, niche.side(), Zone.QUARTERS));
        return new On(all, rooms, lamps, niche, List.of(), false);
    }

    /** The lamp over a cell was set: everything round that cell is drawn up again in its light. */
    public static void relit(BlockPos lamp) {
        int x = lamp.getX() - Lamps.X, y = lamp.getY() - Rooms.UP, z = lamp.getZ() - Lamps.Z;
        net.minecraft.client.Minecraft.getInstance().levelRenderer.setBlocksDirty(x, y, z, x + Rooms.ACROSS, y + Rooms.UP, z + Rooms.ACROSS);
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
            List<BakedQuad> own = type == RenderType.cutout() && !super.getRenderTypes(s, random, data).contains(type) ? List.of() : super.getQuads(s, side, random, data, type);
            On on = data.get(ON);
            if (on == null || s == null) return own;
            boolean window = s.getBlock() instanceof Interiors.WindowBlock, solid = type == null || type == RenderType.solid();
            List<BakedQuad> out = new ArrayList<>(own.size() + 8);
            // A plain wall's own face gives way to its room's panel. What is fixed to it stays, and looks as its room does.
            boolean bare = side != null && s.getBlock() instanceof Interiors.WallBlock && on.rooms.containsKey(side) && (style(s, side) == Inside.PLAIN || on.niche != null && RoomView.way(on.niche.side()) == side);
            // What stands out from a deck hangs below it, and from a wall it is on its first side.
            Direction of = side != null ? side : s.getBlock() instanceof Interiors.DeckBlock ? Direction.DOWN : s.getValue(Interiors.PanelBlock.FACING);
            Zone z = window ? null : on.rooms.get(of);
            boolean cut = side == null && on.niche != null && of == RoomView.way(on.niche.side()); // nothing stands out where the wall is open
            boolean lamp = side == null && on.middled; // the lamp itself, under the ceiling
            if (!bare && !cut) for (BakedQuad q : own) {
                BakedQuad as = z == null || z == Zone.NONE ? q : coloured(q, z, on.lamps(of));
                out.add(lamp ? middled(as, 1) : as);
            }
            for (RoomTrim.Part p : on.parts) if (type == null || type == (RoomTrim.LEAFY.contains(p.model()) ? RenderType.cutout() : RenderType.solid())) out.addAll(parts.of(p, on.lamps(s, p), side));
            if (solid && side == null && on.niche != null) out.addAll(globes(on.niche));
            // A lamp's own light is not what falls on its block (Interiors.LampBlock), so the game takes that to be in the ceiling's shade as any plate is.
            if (side == null && s.getBlock() instanceof Interiors.LampBlock) out.replaceAll(RoomDress::unshaded);
            if (solid && side == null) for (TrophyClient.Seen t : on.trophies) out.addAll(trophy(t, on.rooms.getOrDefault(RoomView.way(t.hung().side()), Zone.HALL), on.lamps(RoomView.way(t.hung().side()))));
            return out;
        }

        @Override
        public net.neoforged.neoforge.client.ChunkRenderTypeSet getRenderTypes(BlockState s, RandomSource random, ModelData data) {
            var own = super.getRenderTypes(s, random, data);
            On on = data.get(ON);
            if (on == null || on.parts.isEmpty()) return own;
            if (on.parts.stream().anyMatch(p -> RoomTrim.LEAFY.contains(p.model()))) own = net.neoforged.neoforge.client.ChunkRenderTypeSet.union(own, net.neoforged.neoforge.client.ChunkRenderTypeSet.of(RenderType.cutout()));
            return !(s.getBlock() instanceof Interiors.WindowBlock) ? own : net.neoforged.neoforge.client.ChunkRenderTypeSet.union(own, net.neoforged.neoforge.client.ChunkRenderTypeSet.of(RenderType.solid()));
        }
    }

    // ---- faces ----------------------------------------------------------------------------------------------------------

    /** A corner's numbers in a face: its place in the first three, its colour in the fourth, its way in the eighth. */
    private static final int STEP = 8, COLOUR = 3, NORMAL = 7;

    /** The faces of a pennant or a board of plates, dyed in the colours of whose they are. Made once for each telling, as the globes are. */
    private static List<BakedQuad> trophy(TrophyClient.Seen t, Zone zone, Lamps lamps) {
        Parts now = parts;
        return t.faces().computeIfAbsent(List.of(System.identityHashCode(now), lamps), k -> {
            List<BakedQuad> out = new ArrayList<>();
            if (t.hung().pennant()) dyed(now, "pennant", t.hung().side(), zone, lamps, t.hung().things().getFirst().colour(), out);
            else {
                dyed(now, "plates", t.hung().side(), zone, lamps, 0, out);
                for (int i = 0; i < t.hung().things().size(); i++) dyed(now, "plate_" + i, t.hung().side(), zone, lamps, t.hung().things().get(i).colour(), out);
            }
            return List.copyOf(out);
        });
    }

    private static void dyed(Parts now, String model, dev.primordia.core.voyage.ship.Side side, Zone zone, Lamps lamps, int rgb, List<BakedQuad> out) {
        BakedModel m = now.models.get(model);
        if (m != null) for (BakedQuad q : m.getQuads(null, null, RandomSource.create(0), ModelData.EMPTY, null)) {
            BakedQuad to = turned(q, turns(RoomView.way(side)));
            out.add(q.getTintIndex() == DYE ? washed(to, rgb) : coloured(to, zone, lamps));
        }
    }

    /** The globes of a niche. They are made once for each shelf that is told of ({@link ShelfClient}). */
    private static List<BakedQuad> globes(ShelfClient.Filled niche) {
        List<BakedQuad> kit = parts.of(new RoomTrim.Part("niche", Side.BACK, Zone.NONE), Lamps.ROOM, null);
        return kit.isEmpty() ? List.of() : niche.faces().computeIfAbsent(kit.getFirst().getSprite(), sprite -> {
            List<BakedQuad> out = new ArrayList<>();
            for (int i = 0; i < niche.worlds().size(); i++) {
                double[] m = FindShelf.middle(i);
                for (int k = 0; k < FindShelf.SPECKS.size(); k++) {
                    FindShelf.Speck s = FindShelf.SPECKS.get(k);
                    double x = m[0] + (s.x() - 0.5) * FindShelf.SPECK, y = m[1] + (s.y() - 0.5) * FindShelf.SPECK, z = m[2] + (s.z() - 0.5) * FindShelf.SPECK;
                    int rgb = niche.worlds().get(i).paint().get(k);
                    for (Direction d : Direction.values()) if (switch (d) {
                        case NORTH -> s.north();
                        case EAST -> s.east();
                        case WEST -> s.west();
                        case UP -> s.up();
                        case DOWN -> s.down();
                        case SOUTH -> false;
                    }) out.add(turned(speck(x / 16, y / 16, z / 16, FindShelf.SPECK / 16, d, rgb, sprite), turns(RoomView.way(niche.side()))));
                }
            }
            return List.copyOf(out);
        });
    }

    /** One face of a small cube, of the trim's white, in a colour of its own and the light of the strips over the boards. */
    private static BakedQuad speck(double x, double y, double z, double wide, Direction d, int rgb, net.minecraft.client.renderer.texture.TextureAtlasSprite sprite) {
        int[] v = new int[4 * STEP];
        var face = net.minecraft.client.renderer.FaceInfo.fromFacing(d);
        float[] ends = new float[6];
        ends[Direction.WEST.get3DDataValue()] = (float) x;
        ends[Direction.EAST.get3DDataValue()] = (float) (x + wide);
        ends[Direction.DOWN.get3DDataValue()] = (float) y;
        ends[Direction.UP.get3DDataValue()] = (float) (y + wide);
        ends[Direction.NORTH.get3DDataValue()] = (float) z;
        ends[Direction.SOUTH.get3DDataValue()] = (float) (z + wide);
        for (int c = 0; c < 4; c++) {
            var at = face.getVertexInfo(c);
            int i = c * STEP;
            v[i] = Float.floatToRawIntBits(ends[at.xFace]);
            v[i + 1] = Float.floatToRawIntBits(ends[at.yFace]);
            v[i + 2] = Float.floatToRawIntBits(ends[at.zFace]);
            v[i + COLOUR] = 0xFF000000 | (rgb & 255) << 16 | rgb & 0xFF00 | rgb >> 16 & 255;
            v[i + 4] = Float.floatToRawIntBits(sprite.getU(WHITE[0]));
            v[i + 5] = Float.floatToRawIntBits(sprite.getV(WHITE[1]));
            v[i + 6] = net.minecraft.client.renderer.LightTexture.pack(LIT, 0);
            v[i + NORMAL] = d.getStepX() * 127 & 0xFF | (d.getStepY() * 127 & 0xFF) << 8 | (d.getStepZ() * 127 & 0xFF) << 16;
        }
        return new BakedQuad(v, -1, d, sprite, true, false);
    }

    /** The middle of the trim's white on its picture (KIT in tools/art/make_ship_trim.py), and how bright a globe is at the least. */
    private static final float[] WHITE = {14 / 16f, 6 / 16f};
    private static final int LIT = 15;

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

    /** A face of a lamp or of what hangs round it, where the middle of the room is, and so many times as large as it hangs from there. */
    private static BakedQuad middled(BakedQuad q, float size) {
        int[] v = q.getVertices().clone();
        for (int c = 0; c < 4; c++) {
            int at = c * STEP;
            v[at] = Float.floatToRawIntBits((Float.intBitsToFloat(v[at]) - 0.5f) * size + 0.5f + (float) Lamps.OFF_X);
            v[at + 1] = Float.floatToRawIntBits(Float.intBitsToFloat(v[at + 1]) * size);
            v[at + 2] = Float.floatToRawIntBits((Float.intBitsToFloat(v[at + 2]) - 0.5f) * size + 0.5f + (float) Lamps.OFF_Z);
        }
        return new BakedQuad(v, q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade(), q.hasAmbientOcclusion());
    }

    /** A face that the blocks round it don't darken at its corners. */
    private static BakedQuad unshaded(BakedQuad q) {
        return !q.hasAmbientOcclusion() ? q : new BakedQuad(q.getVertices(), q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade(), false);
    }

    /** A face in the colours of a room: what shines in its light's, the rest washed with it. */
    private static BakedQuad coloured(BakedQuad q, Zone z, Lamps lamps) {
        return washed(q, q.getTintIndex() == GLOW ? lamps.glow(z) : lamps.tint(z));
    }

    private static BakedQuad washed(BakedQuad q, int rgb) {
        int[] v = q.getVertices().clone();
        for (int c = 0; c < 4; c++) {
            int was = v[c * STEP + COLOUR]; // alpha, blue, green, red
            v[c * STEP + COLOUR] = was & 0xFF000000 | (was >> 16 & 255) * (rgb & 255) / 255 << 16 | (was >> 8 & 255) * (rgb >> 8 & 255) / 255 << 8 | (was & 255) * (rgb >> 16 & 255) / 255;
        }
        return new BakedQuad(v, -1, q.getDirection(), q.getSprite(), q.isShade(), q.hasAmbientOcclusion());
    }
}
