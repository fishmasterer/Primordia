package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.Vents;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.network.Net;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.List;
import java.util.Optional;

/**
 * Where an Outpost Kit in the hand would found its colony, and what its holder is told of that spot: whether one can stand there, whether it is on
 * a vent, and where the nearest vent is. The player's game draws it ({@code client/KitSpotClient}); this side alone decides.
 */
public final class KitSpot {
    private KitSpot() {}

    /** How far off a block may be looked at, how far ahead the spot is when none is, and how far up and down ground is looked for there. */
    private static final double LOOK = 8;
    private static final int AHEAD = 6, UP = 5, DOWN = 10;
    /** Ticks between two words to one who holds a kit. */
    static final int EVERY = 5;

    /** The block above the ground where the colony's block would go; empty over a hole or a wall. The same on both sides. */
    public static Optional<BlockPos> of(Player p) {
        Level level = p.level();
        if (p.pick(LOOK, 1, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) return Optional.of(of(level, hit.getBlockPos(), hit.getDirection()));
        double yaw = Math.toRadians(p.getYRot());
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(Mth.floor(p.getX() - Math.sin(yaw) * AHEAD), p.getBlockY() + UP, Mth.floor(p.getZ() + Math.cos(yaw) * AHEAD));
        if (!level.hasChunk(SectionPos.blockToSectionCoord(at.getX()), SectionPos.blockToSectionCoord(at.getZ()))) return Optional.empty();
        for (int i = 0; i < UP + DOWN; i++, at.move(Direction.DOWN))
            if (free(level, at) && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) return Optional.of(at.immutable());
        return Optional.empty();
    }

    /** The same for a block that was clicked: on a Nest, in place of a plant, or beside the face. */
    static BlockPos of(Level level, BlockPos clicked, Direction face) {
        if (level.getBlockEntity(clicked) instanceof NestBlockEntity) return clicked.above();
        return free(level, clicked) ? clicked : clicked.relative(face);
    }

    private static boolean free(Level level, BlockPos at) {
        var s = level.getBlockState(at);
        return s.canBeReplaced() && s.getFluidState().isEmpty();
    }

    /**
     * Server to client, a few times a second to one who holds a kit on a planet.
     *
     * @param no    why no colony can stand at the spot, as its line's key; "" if one can
     * @param others the home star's other planets by name, for the line that sends its holder there
     * @param vent  whether it is on a vent
     * @param dawn  the spice its colonists would gather a dawn
     * @param spice the planet's spice, or ""
     * @param near  the x and z of the nearest vent, if {@code vents}
     * @param first whether it would be the town's first
     */
    public record Word(String planet, String no, String others, boolean vent, int dawn, String spice, boolean vents, BlockPos near, boolean first) implements CustomPacketPayload {
        public static final Type<Word> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "kit_spot"));
        public static final StreamCodec<ByteBuf, Word> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(Word::read, Word::write);

        private static Word read(CompoundTag t) {
            return new Word(t.getString("Planet"), t.getString("No"), t.getString("Others"), t.getBoolean("Vent"), t.getInt("Dawn"), t.getString("Spice"), t.contains("Near"), BlockPos.of(t.getLong("Near")), t.getBoolean("First"));
        }

        private CompoundTag write() {
            CompoundTag t = new CompoundTag();
            t.putString("Planet", planet);
            t.putString("No", no);
            t.putString("Others", others);
            t.putBoolean("Vent", vent);
            t.putInt("Dawn", dawn);
            t.putString("Spice", spice);
            if (vents) t.putLong("Near", near.asLong());
            t.putBoolean("First", first);
            return t;
        }

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void payloads(PayloadRegistrar r) {
        r.playToClient(Word.TYPE, Word.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.KitSpotClient.told(msg)));
    }

    static void tell(ServerPlayer p) {
        word(p).ifPresent(w -> Net.send(p, w));
    }

    /** What a player with a kit in the hand is told now; empty where there is no planet to found on. */
    public static Optional<Word> word(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        var planet = Planets.entryAt(level);
        if (planet.isEmpty()) return Optional.empty();
        String id = planet.get().getKey();
        BlockPos at = of(p).orElse(null);
        String no = at == null ? "voyage.outpost.no.ground" : why(p, level, at).orElse("");
        List<int[]> vents = Climates.vents(p.server, id);
        int[] near = Vents.nearest(vents, p.getX(), p.getZ());
        Optional<Spice> spice = Climates.spice(p.server, id);
        return Optional.of(new Word(planet.get().getValue().name(), no, no.isEmpty() ? "" : Outposts.otherHomePlanets(level), at != null && Vents.reaches(vents, at.getX(), at.getZ()), SpiceRules.gathers(spice, Climates.stageAt(level)),
                spice.map(s -> s.id).orElse(""), near != null, near == null ? BlockPos.ZERO : new BlockPos(near[0], 0, near[1]),
                Voyage.town(p).map(t -> Voyage.Data.get(p.server).outposts(t.id()).isEmpty()).orElse(true)));
    }

    private static Optional<String> why(ServerPlayer p, ServerLevel level, BlockPos at) {
        if (level.getBlockEntity(at.below()) instanceof NestBlockEntity nest && !PlanetNests.mayFound(p, nest)) return Optional.of("voyage.outpost.no.nest");
        if (!free(level, at)) return Optional.of("voyage.outpost.no.ground");
        Optional<ColonyRules.Refusal> no = Outposts.refusal(p, level, at);
        return no.map(Outposts::refusalKey);
    }

    /** Founds the colony at the spot a kit is held over, or says why not. */
    static boolean use(ServerPlayer p, BlockPos at) {
        ServerLevel level = p.serverLevel();
        Optional<String> no = at == null ? Optional.of("voyage.outpost.no.ground") : why(p, level, at).or(() -> Outposts.found(p, level, at).map(Outposts::refusalKey));
        no.ifPresent(key -> dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.DANGER, key, Outposts.otherHomePlanets(level)));
        return no.isEmpty();
    }
}
