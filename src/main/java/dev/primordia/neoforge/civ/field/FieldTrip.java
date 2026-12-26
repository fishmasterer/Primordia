package dev.primordia.neoforge.civ.field;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * Where someone on a battlefield goes back to: the dimension, by id, the spot, and the way they faced. It is kept on the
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

    public static Optional<FieldTrip> of(ServerPlayer p) {
        return p.getExistingData(TRIP);
    }

    /** Keeps where a player is now as the place to go back to. */
    static void start(ServerPlayer p) {
        p.setData(TRIP, new FieldTrip(p.level().dimension().location().toString(), p.getX(), p.getY(), p.getZ(), p.getYRot()));
    }

    static void forget(ServerPlayer p) {
        p.removeData(TRIP);
    }

    /** The world it leads to, opened if it is a planet's. Empty if there is no such world any more. */
    Optional<ServerLevel> level(ServerPlayer p) {
        ResourceLocation id = ResourceLocation.tryParse(dim);
        return id == null || FieldLevel.is(dim) ? Optional.empty() : Optional.ofNullable(RuntimePlanets.level(p.server, ResourceKey.create(Registries.DIMENSION, id)));
    }

    /** Takes a player off the battlefield, to where they came from, or home if that is gone or they came from nowhere. False if they could not be moved. */
    static boolean back(ServerPlayer p) {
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
        if (p.level() instanceof FieldLevel) return false;
        forget(p);
        return true;
    }
}
