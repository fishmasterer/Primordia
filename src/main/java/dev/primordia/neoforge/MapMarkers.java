package dev.primordia.neoforge;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Primordia's own map markers (0.23.0), drawn on herd nest and apex lair maps instead of Minecraft's banners and
 * red X. Textures are in assets/primordia/textures/map/decorations/.
 */
public final class MapMarkers {
    private MapMarkers() {}

    static final DeferredRegister<MapDecorationType> TYPES = DeferredRegister.create(Registries.MAP_DECORATION_TYPE, Primordia.MODID);

    /** A herd nest whose herd lets you rest there. */
    public static final DeferredHolder<MapDecorationType, MapDecorationType> NEST_RING = marker("nest_ring");
    /** A herd that defends its nest from you, or an apex lair (on a lair map from before they were painted): the tusked face stands for threat. */
    public static final DeferredHolder<MapDecorationType, MapDecorationType> TUSKED_SKULL = marker("tusked_skull");
    /** A herd that watches you warily. */
    public static final DeferredHolder<MapDecorationType, MapDecorationType> PAW_PRINT = marker("paw_print");

    private static DeferredHolder<MapDecorationType, MapDecorationType> marker(String name) {
        return TYPES.register(name, () -> new MapDecorationType(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, name), true, -1, false, false));
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }
}
