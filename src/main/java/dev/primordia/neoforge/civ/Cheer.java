package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CheerRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Citizens' thanks: hearts where you helped them in person. They are only to be seen. Until December 2026 they were
 * Cheer, a second currency the bell spent; an old world's Cheer becomes money in its town's fund, once ({@link #fold}),
 * and the town's leader is told once.
 */
public final class Cheer {
    private Cheer() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    /** Nothing makes this any more. It stays registered so that an old world with some on the ground still loads. */
    public static final DeferredItem<Item> CHEER = ITEMS.register("cheer", () -> new Item(new Item.Properties()));

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        NeoForge.EVENT_BUS.addListener(Cheer::pickup);
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> fold(e.getServer()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) tell(p);
        });
    }

    // ---- old worlds ---------------------------------------------------------------------------------------------

    /** What an old world had banked, until it is paid out, and what each leader has yet to be told was paid. */
    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<UUID, Long> banked = new HashMap<>();
        final Map<UUID, Integer> untold = new HashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_cheer");
        }

        public long of(UUID town) {
            return banked.getOrDefault(town, 0L);
        }

        public int untold(UUID town) {
            return untold.getOrDefault(town, 0);
        }

        public void bank(UUID town, long n) {
            banked.put(town, n);
            setDirty();
        }

        public void forget(UUID town) {
            if (banked.remove(town) != null | untold.remove(town) != null) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            CompoundTag bank = new CompoundTag(), paid = new CompoundTag();
            banked.forEach((t, n) -> bank.putLong(t.toString(), n));
            untold.forEach((t, n) -> paid.putInt(t.toString(), n));
            tag.put("Banked", bank);
            tag.put("Untold", paid);
            return Versioned.stamp(tag, SaveFormats.CHEER);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.CHEER);
            Data d = new Data();
            CompoundTag bank = tag.getCompound("Banked"), paid = tag.getCompound("Untold");
            for (String k : bank.getAllKeys()) d.banked.put(UUID.fromString(k), bank.getLong(k));
            for (String k : paid.getAllKeys()) d.untold.put(UUID.fromString(k), paid.getInt(k));
            return d;
        }
    }

    /** Every town's old Cheer becomes money in its fund. The bank is empty afterwards, so it happens once. */
    public static void fold(MinecraftServer server) {
        Data data = Data.get(server);
        if (data.banked.isEmpty()) return;
        for (var e : Map.copyOf(data.banked).entrySet()) {
            Town t = TownSavedData.get(server).get(e.getKey()).orElse(null);
            data.banked.remove(e.getKey());
            int pays = t == null ? 0 : CheerRules.worth(e.getValue(), t.level());
            if (pays <= 0) continue;
            Money.earnFund(server, t.id(), pays, MoneyRules.CHEER);
            data.untold.put(t.id(), pays);
            LOG.info("{} Cheer of {} is {} money in its fund now", e.getValue(), t.name(), pays);
        }
        data.setDirty();
    }

    /** A leader hears once what their town was paid. */
    public static void tell(ServerPlayer p) {
        Data data = Data.get(p.server);
        if (data.untold.isEmpty()) return;
        Towns.ledBy(p).ifPresent(t -> {
            Integer paid = data.untold.remove(t.id());
            if (paid == null) return;
            data.setDirty();
            Notify.news(p, Notify.Tone.NEWS, "civ.cheer.folded", t.name(), Money.text(paid));
        });
    }

    /** Old Cheer still lying about goes when it is walked over, and never into the inventory. */
    static void pickup(ItemEntityPickupEvent.Pre e) {
        if (!e.getItemEntity().getItem().is(CHEER.get())) return;
        e.setCanPickup(TriState.FALSE);
        if (!e.getItemEntity().level().isClientSide) e.getItemEntity().discard();
    }

    // ---- thanks -------------------------------------------------------------------------------------------------

    /** Citizens show their thanks at a spot. */
    public static void thanks(ServerLevel level, BlockPos at, int hearts) {
        if (hearts <= 0) return;
        level.sendParticles(ParticleTypes.HEART, at.getX() + 0.5, at.getY() + 1.5, at.getZ() + 0.5, Math.min(12, hearts), 0.6, 0.4, 0.6, 0);
        level.playSound(null, at, PrimordiaSounds.CHEER.get(), SoundSource.NEUTRAL, 0.6f, 1.4f);
    }

    /** The same, only when a member of the town is within reach to see it. Whether one was. */
    public static boolean thankMembers(ServerLevel level, Town t, BlockPos at, int hearts, int reach) {
        for (UUID id : RivalCities.members(level.getServer(), t)) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
            if (p == null || p.level() != level || !p.blockPosition().closerThan(at, reach)) continue;
            thanks(level, at, hearts);
            return true;
        }
        return false;
    }
}
