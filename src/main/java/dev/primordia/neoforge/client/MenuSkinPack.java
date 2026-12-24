package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.BuiltInPackSource;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddPackFindersEvent;

/**
 * The vanilla widget sprites in the title look (buttons, sliders, tabs, text fields, scroll bars, list rules) live in a
 * built-in resource pack, {@code resourcepacks/menu_skin}, so the {@code menuSkin} client setting can leave vanilla's
 * own in place. The pack is looked for on every resource reload: while the setting is on it is always active, where
 * the mod's own resources sit; while it is off it isn't there at all.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class MenuSkinPack {
    private MenuSkinPack() {}

    static final String PATH = "resourcepacks/menu_skin";

    @SubscribeEvent
    public static void packs(AddPackFindersEvent e) {
        if (e.getPackType() != PackType.CLIENT_RESOURCES) return;
        e.addRepositorySource(add -> {
            if (!MenuSkin.on()) return;
            var info = ModList.get().getModContainerById(Primordia.MODID).map(c -> c.getModInfo()).orElse(null);
            if (info == null) return;
            var root = info.getOwningFile().getFile().findResource(PATH);
            String id = "mod/" + Primordia.MODID + ":menu_skin";
            Pack pack = Pack.readMetaAndCreate(
                    new PackLocationInfo(id, Component.translatable("pack.primordia.menu_skin"), PackSource.BUILT_IN,
                            Optional.of(new KnownPack("neoforge", id, info.getVersion().toString()))),
                    BuiltInPackSource.fromName(path -> new PathPackResources(path, root)),
                    PackType.CLIENT_RESOURCES,
                    // Always on, placed where the mod's own resources go (above vanilla); it can be moved under another pack.
                    new PackSelectionConfig(true, Pack.Position.TOP, false));
            if (pack != null) add.accept(pack);
        });
    }
}
