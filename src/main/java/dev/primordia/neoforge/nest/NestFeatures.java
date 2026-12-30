package dev.primordia.neoforge.nest;

import dev.primordia.neoforge.Primordia;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

/**
 * Nest migration and raids (0.11.0). Kept in its own package with its own registrations so it stays clear of the
 * rest of the mod: {@code Primordia} calls {@link #register} once.
 */
public final class NestFeatures {
    private NestFeatures() {}

    static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Primordia.MODID);

    public static final Supplier<AttachmentType<NestProgress>> PROGRESS = ATTACHMENTS.register("nest_progress",
            () -> AttachmentType.builder(() -> NestProgress.NEW).serialize(NestProgress.CODEC).copyOnDeath().build());

    public static void register(IEventBus modBus, ModContainer container) {
        ATTACHMENTS.register(modBus);
        container.registerConfig(ModConfig.Type.SERVER, NestConfig.SPEC, "primordia-nest-server.toml");
        Migrations.register();
        Raids.register();
        NestDawnPay.register();
        NestScouts.register();
        PackSkills.register();
        CreatureStorage.register();
        Fainting.register();
        NestTravels.register();
    }

    public static NestProgress get(ServerPlayer p) {
        return p.getData(PROGRESS);
    }

    public static void set(ServerPlayer p, NestProgress progress) {
        p.setData(PROGRESS, progress);
    }
}
