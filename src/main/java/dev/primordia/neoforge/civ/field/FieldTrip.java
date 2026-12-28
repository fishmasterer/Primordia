package dev.primordia.neoforge.civ.field;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * Where someone on a battlefield or in an apex's arena goes back to: the dimension, by id, the spot, and the way they faced. It is kept on the
 * player, so it is always saved together with the place it leads away from.
 */
public record FieldTrip(String dim, double x, double y, double z, float turn) {
    public static final Codec<FieldTrip> CODEC = Versioned.codec(RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("dim").forGetter(FieldTrip::dim),
            Codec.DOUBLE.fieldOf("x").forGetter(FieldTrip::x),
            Codec.DOUBLE.fieldOf("y").forGetter(FieldTrip::y),
            Codec.DOUBLE.fieldOf("z").forGetter(FieldTrip::z),
            Codec.FLOAT.fieldOf("turn").forGetter(FieldTrip::turn)
    ).apply(i, FieldTrip::new)), SaveFormats.BATTLE_TRIP);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Primordia.MODID);
    private static final Supplier<AttachmentType<FieldTrip>> TRIP = ATTACHMENTS.register("battle_trip",
            () -> AttachmentType.builder(() -> new FieldTrip("minecraft:overworld", 0, 0, 0, 0)).serialize(CODEC).build());

    static void register(IEventBus bus) {
        ATTACHMENTS.register(bus);
    }

    /** Whether a dimension is one that people are only brought to for a fight: a battle world or the apexes' arenas. */
    static boolean apart(ResourceLocation dimension) {
        return FieldLevel.is(dimension.toString()) || dimension.equals(ArenaLevel.KEY.location());
    }

    public static Optional<FieldTrip> of(ServerPlayer p) {
        return p.getExistingData(TRIP);
    }

    /** Keeps a spot in the world a player is in as the place to go back to. */
    public static void start(ServerPlayer p, Vec3 at) {
        p.setData(TRIP, new FieldTrip(p.level().dimension().location().toString(), at.x, at.y, at.z, p.getYRot()));
    }

    /** The ground or water right below someone in mid-air. Empty over lava, fire or nothing at all. */
    public static Optional<Vec3> below(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        BlockPos.MutableBlockPos at = p.blockPosition().mutable();
        for (; at.getY() > level.getMinBuildHeight(); at.move(0, -1, 0)) {
            if (level.getFluidState(at).is(FluidTags.WATER)) return Optional.of(new Vec3(p.getX(), at.getY(), p.getZ()));
            if (!level.getFluidState(at).isEmpty() || level.getBlockState(at).is(BlockTags.FIRE)) return Optional.empty();
            var shape = level.getBlockState(at).getCollisionShape(level, at);
            if (!shape.isEmpty()) return level.getBlockState(at).is(Blocks.MAGMA_BLOCK) ? Optional.empty() : Optional.of(new Vec3(p.getX(), at.getY() + shape.max(Direction.Axis.Y), p.getZ()));
        }
        return Optional.empty();
    }

    public static void forget(ServerPlayer p) {
        p.removeData(TRIP);
    }

    /** The world it leads to, opened if it is a planet's. Empty if there is no such world any more. */
    public Optional<ServerLevel> level(ServerPlayer p) {
        ResourceLocation id = ResourceLocation.tryParse(dim);
        return id == null || apart(id) ? Optional.empty() : Optional.ofNullable(RuntimePlanets.level(p.server, ResourceKey.create(Registries.DIMENSION, id)));
    }

    /** Takes a player off the battlefield or out of the arena, to where they came from, or home if that is gone or they came from nowhere. False if they could not be moved. */
    public static boolean back(ServerPlayer p) {
        Optional<FieldTrip> trip = of(p);
        ServerLevel to = trip.flatMap(t -> t.level(p)).orElse(null);
        p.resetFallDistance();
        if (to == null) {
            Planets.sendHome(p);
        } else {
            FieldTrip t = trip.get();
            double y = t.y;
            // Something may have been built there since: up out of it, if it isn't deep.
            for (int up = 1; up <= 16 && !to.noCollision(p.getDimensions(p.getPose()).makeBoundingBox(t.x, y, t.z)); up++) y = Math.floor(t.y) + up;
            p.teleportTo(to, t.x, y, t.z, t.turn, 0);
        }
        if (apart(p.level().dimension().location())) return false;
        forget(p);
        return true;
    }
}
