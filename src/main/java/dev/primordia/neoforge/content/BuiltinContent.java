package dev.primordia.neoforge.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.AbilityDef;
import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.content.LoadReport;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartSlots;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.data.PartDataLoader;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** The content kinds Primordia ships with, registered in load order: slots, then abilities, then parts, then ship modules. */
public final class BuiltinContent {
    private BuiltinContent() {}

    /** A slot file: {@code {"kind": "leg", "name": "Tentacle", "order": 20, "max": 4}}. */
    public record SlotJson(PartSlot.Kind kind, String name, Optional<Boolean> locomotion, int order, int max) {}

    static final Codec<PartSlot.Kind> KIND = Codec.STRING.comapFlatMap(s -> {
        try {
            return DataResult.success(PartSlot.Kind.valueOf(s.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return DataResult.error(() -> "Unknown slot kind: " + s + " (use one of mouth, eyes, leg, arm, wing, fin, body, detail)");
        }
    }, k -> k.name().toLowerCase(Locale.ROOT));

    public static final Codec<SlotJson> SLOT = RecordCodecBuilder.create(i -> i.group(
            KIND.fieldOf("kind").forGetter(SlotJson::kind),
            Codec.STRING.fieldOf("name").forGetter(SlotJson::name),
            Codec.BOOL.optionalFieldOf("locomotion").forGetter(SlotJson::locomotion),
            Codec.INT.optionalFieldOf("order", 100).forGetter(SlotJson::order),
            Codec.INT.optionalFieldOf("max", 0).forGetter(SlotJson::max)
    ).apply(i, SlotJson::new));

    /** The "active" block of an ability file. */
    public record ActiveJson(String requires, String effect, int cooldown, int key) {}

    public record AbilityJson(String name, String description, Optional<ActiveJson> active) {}

    static final Codec<ActiveJson> ACTIVE = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("requires").forGetter(ActiveJson::requires),
            Codec.STRING.fieldOf("effect").forGetter(ActiveJson::effect),
            Codec.INT.fieldOf("cooldown").forGetter(ActiveJson::cooldown),
            Codec.INT.fieldOf("key").forGetter(ActiveJson::key)
    ).apply(i, ActiveJson::new));

    public static final Codec<AbilityJson> ABILITY = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(AbilityJson::name),
            Codec.STRING.optionalFieldOf("description", "").forGetter(AbilityJson::description),
            ACTIVE.optionalFieldOf("active").forGetter(AbilityJson::active)
    ).apply(i, AbilityJson::new));

    /** A ship module file, read by the core's own reader so the game and its tests agree. Modules are only ever read. */
    public static final Codec<dev.primordia.core.voyage.ship.ModuleVariant> MODULE = net.minecraft.util.ExtraCodecs.JSON.comapFlatMap(json -> {
        try {
            return DataResult.success(dev.primordia.core.voyage.ship.ModuleVariant.read(json));
        } catch (IllegalArgumentException e) {
            return DataResult.error(e::getMessage);
        }
    }, m -> {
        throw new UnsupportedOperationException("Ship modules are not written");
    });

    /** A vehicle part file, as above. */
    public static final Codec<dev.primordia.core.civ.vehicle.VehicleParts.Part> VEHICLE_PART = net.minecraft.util.ExtraCodecs.JSON.comapFlatMap(json -> {
        try {
            return DataResult.success(dev.primordia.core.civ.vehicle.VehicleParts.read(json));
        } catch (IllegalArgumentException e) {
            return DataResult.error(e::getMessage);
        }
    }, p -> {
        throw new UnsupportedOperationException("Vehicle parts are not written");
    });

    /** A maker of modules. The core reads the file, as with modules. */
    public static final Codec<dev.primordia.core.voyage.fight.NpcShip> NPC_SHIP = net.minecraft.util.ExtraCodecs.JSON.comapFlatMap(json -> {
        try {
            return DataResult.success(dev.primordia.core.voyage.fight.NpcShip.read(json));
        } catch (IllegalArgumentException e) {
            return DataResult.error(e::getMessage);
        }
    }, s -> {
        throw new UnsupportedOperationException("Ship kinds are not written");
    });

    public static final Codec<dev.primordia.core.voyage.ship.Maker> MAKER = net.minecraft.util.ExtraCodecs.JSON.comapFlatMap(json -> {
        try {
            return DataResult.success(dev.primordia.core.voyage.ship.Maker.read(json));
        } catch (IllegalArgumentException e) {
            return DataResult.error(e::getMessage);
        }
    }, m -> {
        throw new UnsupportedOperationException("Ship makers are not written");
    });

    /** An adventure, read by the core. */
    public static final Codec<dev.primordia.core.voyage.adventure.Adventure> ADVENTURE = net.minecraft.util.ExtraCodecs.JSON.comapFlatMap(json -> {
        try {
            return DataResult.success(dev.primordia.core.voyage.adventure.Adventure.read(json));
        } catch (RuntimeException e) { // a field of the wrong shape is the file's fault, not the game's
            return DataResult.error(() -> String.valueOf(e.getMessage()));
        }
    }, a -> {
        throw new UnsupportedOperationException("Adventures are not written");
    });

    public static void register() {
        ContentPipeline.register(new ContentType<>("slots", SLOT, BuiltinContent::acceptSlots));
        ContentPipeline.register(new ContentType<>("abilities", ABILITY, BuiltinContent::acceptAbilities));
        ContentPipeline.register(new ContentType<>("parts", GenomeCodecs.PART_JSON, PartDataLoader.INSTANCE::accept));
        ContentPipeline.register(ContentType.of("ship_makers", MAKER, dev.primordia.core.voyage.ship.Makers.REGISTRY));
        ContentPipeline.register(ContentType.of("ship_modules", MODULE, dev.primordia.core.voyage.ship.Modules.REGISTRY));
        ContentPipeline.register(ContentType.of("vehicle_parts", VEHICLE_PART, dev.primordia.core.civ.vehicle.VehicleParts.REGISTRY));
        ContentPipeline.register(ContentType.of("adventures", ADVENTURE, dev.primordia.core.voyage.adventure.Adventure.REGISTRY));
        ContentPipeline.register(ContentType.of("ships/npc", NPC_SHIP, dev.primordia.core.voyage.fight.NpcShips.REGISTRY));
    }

    static LoadReport acceptSlots(Map<String, SlotJson> loaded, List<String> problems) {
        Map<String, PartSlot> slots = new LinkedHashMap<>();
        loaded.forEach((id, j) -> slots.put(id, new PartSlot(id, j.kind(), j.name(),
                j.locomotion().orElse(PartSlot.byId(j.kind().name()).orElseThrow().isLocomotion()),
                Math.max(PartSlot.Kind.values().length, j.order()), j.max())));
        return PartSlots.REGISTRY.load(slots, problems);
    }

    static LoadReport acceptAbilities(Map<String, AbilityJson> loaded, List<String> problems) {
        Map<String, AbilityDef> defs = new LinkedHashMap<>();
        loaded.forEach((id, j) -> defs.put(id, new AbilityDef(id, j.name(), j.description(), j.active().map(a ->
                new ActiveAbility(id, j.name(), a.requires(), a.effect(), a.cooldown(), a.key())))));
        return Abilities.REGISTRY.load(defs, problems);
    }
}
