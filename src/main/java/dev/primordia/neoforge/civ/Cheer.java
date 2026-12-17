package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CheerRules;
import dev.primordia.core.civ.Town;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Cheer (research 9.2; cheer-design.md): citizens drop it when you help them in person, you pick it up by walking over
 * it, and ringing the Town Hall's bell spends it. Each drop is for one player only and fades after 5 minutes, so being
 * there is what earns it. Off-screen work earns stockpile goods but no cheer.
 */
public final class Cheer {
    private Cheer() {}

    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredItem<Item> CHEER = ITEMS.register("cheer", () -> new CheerItem(new Item.Properties()));

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        NeoForge.EVENT_BUS.addListener(Cheer::pickup);
    }

    // ---- the bank -----------------------------------------------------------------------------------------------

    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<UUID, Long> banked = new HashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_cheer");
        }

        public long of(UUID town) {
            return banked.getOrDefault(town, 0L);
        }

        public void add(UUID town, long n) {
            banked.merge(town, n, Long::sum);
            if (banked.get(town) <= 0) banked.remove(town);
            setDirty();
        }

        public void forget(UUID town) {
            if (banked.remove(town) != null) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            banked.forEach((t, n) -> tag.putLong(t.toString(), n));
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.CHEER);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.CHEER);
            Data d = new Data();
            for (String k : tag.getAllKeys()) if (!k.equals(dev.primordia.neoforge.save.Versioned.TAG)) d.banked.put(UUID.fromString(k), tag.getLong(k));
            return d;
        }
    }

    public static long banked(MinecraftServer server, UUID town) {
        return Data.get(server).of(town);
    }

    /** Spends cheer at the bell. */
    static void spend(MinecraftServer server, UUID town, long n) {
        if (n > 0) Data.get(server).add(town, -n);
    }

    // ---- dropping -----------------------------------------------------------------------------------------------

    /** Drops {@code n} cheer at a spot, for one player only. */
    public static void drop(ServerLevel level, BlockPos at, ServerPlayer forWhom, int n) {
        if (n <= 0) return;
        RandomSource r = level.getRandom();
        for (int i = 0; i < n; i++) {
            ItemEntity e = new ItemEntity(level, at.getX() + 0.5, at.getY() + 1.2, at.getZ() + 0.5, new ItemStack(CHEER.get()),
                    (r.nextDouble() - 0.5) * 0.3, 0.25, (r.nextDouble() - 0.5) * 0.3);
            e.setTarget(forWhom.getUUID());
            e.setPickUpDelay(10);
            e.lifespan = CheerRules.FADE_TICKS;
            e.setGlowingTag(true);
            level.addFreshEntity(e);
        }
        level.sendParticles(ParticleTypes.HEART, at.getX() + 0.5, at.getY() + 1.5, at.getZ() + 0.5, Math.min(8, n * 2), 0.6, 0.4, 0.6, 0);
    }

    /** Drops cheer for each member of the town within reach of a spot. Returns how many members got some. */
    public static int dropForMembers(ServerLevel level, Town t, BlockPos at, int n, int reach) {
        int got = 0;
        for (UUID id : RivalCities.members(level.getServer(), t)) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
            if (p == null || p.level() != level || !p.blockPosition().closerThan(at, reach)) continue;
            drop(level, at, p, n);
            got++;
        }
        return got;
    }

    /** Walking over cheer banks it with your town; it never goes into the inventory. */
    static void pickup(ItemEntityPickupEvent.Pre e) {
        ItemEntity item = e.getItemEntity();
        if (!item.getItem().is(CHEER.get()) || !(e.getPlayer() instanceof ServerPlayer p)) return;
        e.setCanPickup(TriState.FALSE);
        if (item.isRemoved() || item.hasPickUpDelay()) return;
        if (item.getTarget() != null && !item.getTarget().equals(p.getUUID())) return;
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        int n = item.getItem().getCount();
        item.discard();
        if (t.isEmpty()) return;
        Data.get(p.server).add(t.get().id(), n);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6f, 1.4f);
        p.displayClientMessage(Component.literal("+" + n + " cheer (" + banked(p.server, t.get().id()) + ")").withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    /** Cheer as an item: only ever seen lying on the ground. */
    public static class CheerItem extends Item {
        public CheerItem(Properties props) {
            super(props);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("item.primordia.cheer.tip").withStyle(ChatFormatting.GRAY));
        }
    }

    // ---- tests --------------------------------------------------------------------------------------------------

    public static void forTestsPickup(ServerPlayer p, ItemEntity e) {
        var ev = new ItemEntityPickupEvent.Pre(p, e);
        e.setNoPickUpDelay();
        pickup(ev);
    }
}
