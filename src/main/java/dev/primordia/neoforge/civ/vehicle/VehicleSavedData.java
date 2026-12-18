package dev.primordia.neoforge.civ.vehicle;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Each town's vehicles, readable with nobody online: the blueprint book of named designs (research 14.3: "Saved
 * designs sit in the team's blueprint book"), and every vehicle it owns, for the daily upkeep.
 */
public final class VehicleSavedData extends WorldStore<Map<UUID, VehicleSavedData.Garage>> {
    public static final String NAME = "primordia_vehicles";

    /** One town's book of designs (newest first) and its vehicles (entity id to the design's name). */
    public record Garage(List<VehicleDesign> book, Map<UUID, String> fleet) {
        static final Garage EMPTY = new Garage(List.of(), Map.of());
    }

    static final Codec<Map<UUID, Garage>> CODEC = WorldCodecs.root("Towns", WorldCodecs.keyed(
            WorldCodecs.UUID.fieldOf("Town"),
            RecordCodecBuilder.mapCodec(i -> i.group(
                    WorldCodecs.field(WorldCodecs.list(WorldCodecs.byId(VehicleDesign::decode, VehicleDesign::encode, "vehicle design")),
                            "Book", List.of()).forGetter(Garage::book),
                    WorldCodecs.field(WorldCodecs.keyed(WorldCodecs.UUID.fieldOf("Id"), WorldCodecs.field(Codec.STRING, "Name", "")),
                            "Fleet", Map.of()).forGetter(Garage::fleet)
            ).apply(i, Garage::new))), Map.of());

    public static final Kind<Map<UUID, Garage>, VehicleSavedData> KIND =
            WorldStore.kind(NAME, SaveFormats.VEHICLES, CODEC, Map::of, VehicleSavedData::new);
    public static final Factory<VehicleSavedData> FACTORY = KIND.factory();

    private VehicleSavedData(Map<UUID, Garage> towns) {
        super(KIND, towns);
    }

    public static VehicleSavedData get(MinecraftServer server) {
        return KIND.get(server);
    }

    private Garage garage(UUID town) {
        return get().getOrDefault(town, Garage.EMPTY);
    }

    public List<VehicleDesign> book(UUID town) {
        return garage(town).book();
    }

    /** Saves a design under its name, replacing one of the same name; the oldest drops off past the cap. */
    public void saveDesign(UUID town, VehicleDesign d) {
        Garage g = garage(town);
        List<VehicleDesign> b = new ArrayList<>(g.book());
        b.removeIf(x -> x.name().equalsIgnoreCase(d.name()));
        b.add(0, d);
        while (b.size() > VehicleRules.BOOK_SIZE) b.remove(b.size() - 1);
        update(m -> WorldCodecs.with(m, town, new Garage(List.copyOf(b), g.fleet())));
    }

    /** The vehicles a town owns: entity id to the design's name. */
    public Map<UUID, String> fleet(UUID town) {
        return garage(town).fleet();
    }

    public void addVehicle(UUID town, UUID vehicle, String name) {
        Garage g = garage(town);
        if (name.equals(g.fleet().get(vehicle))) return;
        update(m -> WorldCodecs.with(m, town, new Garage(g.book(), WorldCodecs.with(g.fleet(), vehicle, name))));
    }

    public void removeVehicle(UUID town, UUID vehicle) {
        Garage g = garage(town);
        if (!g.fleet().containsKey(vehicle)) return;
        Garage left = new Garage(g.book(), WorldCodecs.without(g.fleet(), vehicle));
        update(m -> left.equals(Garage.EMPTY) ? WorldCodecs.without(m, town) : WorldCodecs.with(m, town, left));
    }
}
