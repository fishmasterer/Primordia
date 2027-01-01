package dev.primordia.neoforge.death;

import dev.primordia.core.death.Fate;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.List;

/** Tells a player who died as a creature about the life that ended, for its last scene (docs/death-scene.md). Nothing of how death works is changed here. */
public final class Deaths {
    private Deaths() {}

    /** Where a player hatches or wakes again. */
    public enum Home { NEST, BED, WORLD }

    /** What becomes of what they carried. */
    public enum Things { BONES, LIES, KEPT, NONE }

    /**
     * One life.
     *
     * @param by        whoever did it, or empty
     * @param killer    that one's entity, or -1
     * @param ticks     how long it lasted
     * @param walked    how far it went, in blocks
     * @param count     how many things were carried
     */
    public record Life(Fate fate, Component by, int killer, int ticks, int hunted, int befriended, int walked, Things things, int count, Home home) implements CustomPacketPayload {
        public static final Type<Life> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "life_ended"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Life> STREAM_CODEC = StreamCodec.of((b, l) -> {
            b.writeEnum(l.fate);
            ComponentSerialization.STREAM_CODEC.encode(b, l.by);
            b.writeVarInt(l.killer + 1);
            for (int n : new int[]{l.ticks, l.hunted, l.befriended, l.walked, l.count}) b.writeVarInt(n);
            b.writeEnum(l.things);
            b.writeEnum(l.home);
        }, b -> {
            Fate fate = b.readEnum(Fate.class);
            Component by = ComponentSerialization.STREAM_CODEC.decode(b);
            int killer = b.readVarInt() - 1, ticks = b.readVarInt(), hunted = b.readVarInt(), befriended = b.readVarInt(), walked = b.readVarInt(), count = b.readVarInt();
            return new Life(fate, by, killer, ticks, hunted, befriended, walked, b.readEnum(Things.class), count, b.readEnum(Home.class));
        });

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** What the player had done before this life, kept with them: the journal and the statistics only ever count up. */
    private static final String BEFORE = "primordia_lives_before";

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1").playToClient(Life.TYPE, Life.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.death.DeathView.told(msg))));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Deaths::died);
    }

    private static void died(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !Forms.isEvolved(p)) return;
        Net.send(p, ended(p, e.getSource().getMsgId(), e.getSource().getEntity()));
        begin(p);
    }

    /** The life that ends now. */
    public static Life ended(ServerPlayer p, String damage, @org.jetbrains.annotations.Nullable Entity by) {
        if (by == p) by = null;
        CompoundTag before = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(BEFORE);
        var journal = Journals.get(p);
        int count = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) count += p.getInventory().getItem(i).getCount();
        boolean keeps = p.serverLevel().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY);
        Things things = count == 0 ? Things.NONE : keeps ? Things.KEPT : PrimordiaConfig.get(PrimordiaConfig.OLD_BONES) ? Things.BONES : Things.LIES;
        return new Life(Fate.of(damage, by != null), by == null ? Component.empty() : by.getDisplayName(), by == null ? -1 : by.getId(),
                p.getStats().getValue(Stats.CUSTOM.get(Stats.TIME_SINCE_DEATH)), Math.max(0, journal.totalHunted() - before.getInt("hunted")),
                Math.max(0, journal.totalBefriended() - before.getInt("befriended")), Math.max(0, walked(p) - before.getInt("walked")), things, count, home(p));
    }

    /** From here on everything counts for the next life. */
    private static void begin(ServerPlayer p) {
        CompoundTag kept = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG), now = new CompoundTag();
        var journal = Journals.get(p);
        now.putInt("hunted", journal.totalHunted());
        now.putInt("befriended", journal.totalBefriended());
        now.putInt("walked", walked(p));
        kept.put(BEFORE, now);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
    }

    private static final List<ResourceLocation> WAYS = List.of(Stats.WALK_ONE_CM, Stats.SPRINT_ONE_CM, Stats.CROUCH_ONE_CM, Stats.SWIM_ONE_CM, Stats.WALK_UNDER_WATER_ONE_CM,
            Stats.WALK_ON_WATER_ONE_CM, Stats.CLIMB_ONE_CM, Stats.FLY_ONE_CM);

    /** How far its own body has carried a player, in blocks. */
    private static int walked(ServerPlayer p) {
        long cm = 0;
        for (ResourceLocation w : WAYS) cm += p.getStats().getValue(Stats.CUSTOM.get(w));
        return (int) Math.min(Integer.MAX_VALUE, cm / 100);
    }

    private static Home home(ServerPlayer p) {
        if (p.getRespawnPosition() == null) return Home.WORLD;
        var level = p.server.getLevel(p.getRespawnDimension());
        return level == null ? Home.WORLD : Nests.ownNear(level, p, p.getRespawnPosition()) ? Home.NEST : Home.BED;
    }
}
