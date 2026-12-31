package dev.primordia.neoforge.remains;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A player's old bones ({@code docs/old-bones.md}): the body they died in stays where it fell as a skeleton with all they
 * carried, until they dig it up. Nothing drops, despawns or burns, and nobody else can take any of it.
 *
 * <p>The things are kept with the player ({@code primordia:old_bones}), never in the world. They leave the bag and come back to it
 * in one and the same file, so no crash, unloaded chunk or removed entity can lose or double them. The {@link BonesEntity} is only
 * what is seen: it is put back whenever it is missing, and goes when its owner's list doesn't have it.
 */
public final class OldBones {
    private OldBones() {}

    /** One thing and the slot of the bag it was in, or -1. */
    public record Kept(int slot, ItemStack stack) {
        static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.INT, "slot", -1).forGetter(Kept::slot),
                ItemStack.CODEC.fieldOf("stack").forGetter(Kept::stack)
        ).apply(i, Kept::new));
    }

    /** One skeleton: whose body it was (the encoded design and how big it was), where it lies, and what is in it. */
    public record Bones(UUID id, GlobalPos at, double y, float yaw, float scale, CompoundTag body, List<Kept> kept, int xp) {
        static final Codec<Bones> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.STRING_CODEC.fieldOf("id").forGetter(Bones::id),
                GlobalPos.CODEC.fieldOf("at").forGetter(Bones::at),
                Codec.DOUBLE.fieldOf("y").forGetter(Bones::y),
                Codec.FLOAT.optionalFieldOf("yaw", 0f).forGetter(Bones::yaw),
                Codec.FLOAT.optionalFieldOf("scale", 1f).forGetter(Bones::scale),
                CompoundTag.CODEC.optionalFieldOf("body", new CompoundTag()).forGetter(Bones::body),
                Kept.CODEC.listOf().promotePartial(OldBones::unreadable).optionalFieldOf("kept", List.of()).forGetter(Bones::kept),
                Codec.INT.optionalFieldOf("xp", 0).forGetter(Bones::xp)
        ).apply(i, Bones::new));

        public Vec3 place() { return new Vec3(at.pos().getX() + 0.5, y, at.pos().getZ() + 0.5); }

        Bones movedTo(Vec3 to) { return new Bones(id, GlobalPos.of(at.dimension(), BlockPos.containing(to)), to.y, yaw, scale, body, kept, xp); }
    }

    public static final Codec<List<Bones>> CODEC = Versioned.codec(RecordCodecBuilder.create(i -> i.group(
            Bones.CODEC.listOf().promotePartial(OldBones::unreadable).fieldOf("bones").forGetter((List<Bones> l) -> l)
    ).apply(i, List::copyOf)), SaveFormats.OLD_BONES);

    /** One thing that can't be read, say from a mod that is gone, doesn't take the rest with it. */
    private static void unreadable(String why) { LogUtils.getLogger().warn("Some of what lies in a player's old bones can't be read and is lost: {}", why); }

    /** Server to client: where its player's bones lie in the world they are in, nearest first, for the scent and the birds; and whether any lie anywhere. */
    public record Places(List<Vec3> at, boolean any) implements CustomPacketPayload {
        public static final Type<Places> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "old_bones"));
        private static final StreamCodec<ByteBuf, Vec3> POINT = StreamCodec.composite(ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new);
        public static final StreamCodec<ByteBuf, Places> STREAM_CODEC = StreamCodec.composite(POINT.apply(ByteBufCodecs.list(SENT)), Places::at, ByteBufCodecs.BOOL, Places::any, Places::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** At most so many places are told to a client. */
    private static final int SENT = 4;
    /** How often a player's bones are looked after, in ticks, and how near they have to be to be put back. */
    private static final int EVERY = 10;
    private static final double SEEN = 96;

    /** What was in each slot when its player died: only to know where a dropped thing had its place. */
    private static final ServerScoped<Map<UUID, List<ItemStack>>> SLOTS = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: within one tick
    private static final ServerScoped<Map<UUID, Integer>> XP = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: within one tick
    /** The last ground each player stood on that would do for bones. */
    private static final ServerScoped<Map<UUID, GlobalPos>> SAFE = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: the ground of a moment ago

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1").playToClient(Places.TYPE, Places.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.OldBonesClient.receive(msg))));
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, OldBones::dying);
        bus.addListener(EventPriority.LOWEST, OldBones::drops);
        bus.addListener(EventPriority.LOWEST, OldBones::xp);
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) tell(p); });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) tell(p); });
        bus.addListener((PlayerEvent.PlayerRespawnEvent e) -> { if (e.getEntity() instanceof ServerPlayer p && !e.isEndConquered()) back(p); });
        WorldClock.everyPlayer(EVERY, OldBones::look);
        BoneFetch.register();
    }

    public static List<Bones> of(ServerPlayer p) { return p.getData(Primordia.OLD_BONES); }

    private static void set(ServerPlayer p, List<Bones> all) {
        p.setData(Primordia.OLD_BONES, List.copyOf(all));
        tell(p);
    }

    public static Optional<Bones> find(ServerPlayer p, UUID id) { return of(p).stream().filter(b -> b.id().equals(id)).findFirst(); }

    // ---- dying ---------------------------------------------------------------------------------------------------

    private static void dying(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Inventory inv = p.getInventory();
        List<ItemStack> was = new ArrayList<>();
        for (int i = 0; i < inv.getContainerSize(); i++) was.add(inv.getItem(i).copy());
        SLOTS.get().put(p.getUUID(), was);
    }

    /** What would lie on the ground goes into the bones instead: exactly that, whatever the game's rules or another mod kept back. */
    private static void drops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !PrimordiaConfig.get(PrimordiaConfig.OLD_BONES)) return;
        List<ItemStack> was = SLOTS.get().remove(p.getUUID());
        List<Kept> kept = new ArrayList<>();
        for (ItemEntity it : e.getDrops()) {
            ItemStack s = it.getItem();
            if (s.isEmpty()) continue;
            int slot = -1;
            if (was != null) for (int i = 0; i < was.size() && slot < 0; i++) if (!was.get(i).isEmpty() && ItemStack.matches(was.get(i), s)) slot = i;
            if (slot >= 0) was.set(slot, ItemStack.EMPTY);
            kept.add(new Kept(slot, s.copy()));
        }
        int xp = Optional.ofNullable(XP.get().remove(p.getUUID())).orElse(0);
        if (kept.isEmpty() && xp == 0) return;
        e.getDrops().clear();
        Vec3 at = rest(p);
        List<Bones> all = new ArrayList<>(of(p));
        all.add(new Bones(UUID.randomUUID(), GlobalPos.of(p.level().dimension(), BlockPos.containing(at)), at.y, p.yBodyRot, scale(p), body(p), List.copyOf(kept), xp));
        set(p, all);
    }

    /** The experience a death leaves lies in the bones too. The game asks for it just before the things. */
    private static void xp(LivingExperienceDropEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !PrimordiaConfig.get(PrimordiaConfig.OLD_BONES) || !SLOTS.get().containsKey(p.getUUID()) || e.getDroppedExperience() <= 0) return;
        XP.get().put(p.getUUID(), e.getDroppedExperience());
        e.setCanceled(true);
    }

    private static CompoundTag body(ServerPlayer p) {
        var g = Forms.genome(p).orElseGet(() -> Presets.ALL.get("starter").apply(p.getUUID()));
        return GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, g).result().filter(t -> t instanceof CompoundTag).map(t -> (CompoundTag) t).orElseGet(CompoundTag::new);
    }

    /** How big the body was drawn, over its design's own size. */
    private static float scale(ServerPlayer p) {
        return Forms.genome(p).map(g -> {
            double height = new dev.primordia.core.anim.CreatureRig(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE).bodyHeight() + g.maxRadius();
            return (float) (p.getScale() * 1.8 / Math.max(0.2, height));
        }).orElse(1f);
    }

    // ---- where they lie --------------------------------------------------------------------------------------------

    /** The ground under where a player died; for one who fell out of the world or into lava, the last good ground they stood on. */
    private static Vec3 rest(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Vec3 at = settle(level, p.position());
        if (at != null) return at;
        GlobalPos safe = SAFE.get().get(p.getUUID());
        if (safe != null && safe.dimension() == level.dimension() && (at = settle(level, Vec3.atBottomCenterOf(safe.pos()))) != null) return at;
        for (int r = 1; r <= 24; r++) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            BlockPos by = p.blockPosition().offset(dx, 0, dz);
            if (!level.isLoaded(by)) continue;
            int top = level.dimensionType().hasCeiling() ? Math.clamp(by.getY() + 12, level.getMinBuildHeight() + 1, level.getMaxBuildHeight() - 1) : level.getHeight(Heightmap.Types.MOTION_BLOCKING, by.getX(), by.getZ());
            at = settle(level, new Vec3(by.getX() + 0.5, top, by.getZ() + 0.5));
            if (at != null) return at;
        }
        return Vec3.atBottomCenterOf(p.level().getSharedSpawnPos()); // nothing but void or lava all round
    }

    /** Straight down from a point to the first ground, through water; null if lava or the end of the world comes first. */
    @Nullable
    static Vec3 settle(ServerLevel level, Vec3 from) {
        BlockPos.MutableBlockPos at = BlockPos.containing(from.x, Math.min(from.y + 0.5, level.getMaxBuildHeight() - 1), from.z).mutable();
        // Out of a block it is stuck in, first.
        for (int i = 0; i < 3 && !level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at).isCollisionShapeFullBlock(level, at); i++) at.move(0, 1, 0);
        for (; at.getY() >= level.getMinBuildHeight(); at.move(0, -1, 0)) {
            var s = level.getBlockState(at);
            if (s.getFluidState().is(FluidTags.LAVA)) return null;
            var shape = s.getCollisionShape(level, at);
            if (!shape.isEmpty()) return new Vec3(at.getX() + 0.5, at.getY() + shape.max(net.minecraft.core.Direction.Axis.Y), at.getZ() + 0.5);
        }
        return null;
    }

    // ---- every so often ------------------------------------------------------------------------------------------

    private static void look(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        if (p.isAlive() && p.onGround() && !p.isInLava() && !p.isPassenger()) {
            BlockPos on = p.blockPosition();
            if (!level.getFluidState(on).is(FluidTags.LAVA) && !level.getFluidState(on.below()).is(FluidTags.LAVA)) SAFE.get().put(p.getUUID(), GlobalPos.of(level.dimension(), on));
        }
        if (of(p).isEmpty() || p.deathTime > 0 && p.deathTime < 15) return; // the body goes first
        List<Bones> moved = null;
        for (Bones b : of(p)) {
            if (b.at().dimension() != level.dimension() || b.place().distanceToSqr(p.position()) > SEEN * SEEN
                    || !level.isLoaded(b.at().pos()) || !level.areEntitiesLoaded(ChunkPos.asLong(b.at().pos()))) continue;
            Bones now = b;
            Vec3 ground = settle(level, b.place()); // someone may have dug under them, or built over them
            if (ground != null && Math.abs(ground.y - b.y()) > 0.01) {
                now = b.movedTo(ground);
                if (moved == null) moved = new ArrayList<>(of(p));
                moved.set(moved.indexOf(b), now);
            }
            if (level.getEntity(b.id()) instanceof BonesEntity e) {
                if (now != b) e.moveTo(now.place());
            } else level.addFreshEntity(BonesEntity.of(level, p, now));
        }
        if (moved != null) set(p, moved);
    }

    /** Whoever hatches again is told that their things are safe, and which way they lie. */
    private static void back(ServerPlayer p) {
        tell(p);
        if (of(p).isEmpty()) return;
        Bones b = of(p).getLast();
        if (b.at().dimension() == p.level().dimension()) Notify.news(p, Notify.Tone.NOTE, "remains.bones.back");
        else Notify.news(p, Notify.Tone.NOTE, "remains.bones.back_elsewhere");
        if (BoneFetch.has(p)) Notify.news(p, Notify.Tone.HINT, "remains.bones.can_fetch", dev.primordia.neoforge.progress.Keys.orders());
    }

    /** The nearest of a player's bones in the world they are in, or null. */
    @Nullable
    public static Bones nearest(ServerPlayer p) {
        return of(p).stream().filter(b -> b.at().dimension() == p.level().dimension()).min(Comparator.comparingDouble(b -> b.place().distanceToSqr(p.position()))).orElse(null);
    }

    private static void tell(ServerPlayer p) {
        Net.send(p, new Places(of(p).stream().filter(b -> b.at().dimension() == p.level().dimension())
                .map(Bones::place).sorted(Comparator.comparingDouble(v -> v.distanceToSqr(p.position()))).limit(SENT).toList(), !of(p).isEmpty()));
    }

    // ---- getting it back -------------------------------------------------------------------------------------------

    /** Everything in these bones goes back to its player: each thing to the slot it was in if that is free, and at their feet if the bag is full. */
    public static boolean giveBack(ServerPlayer p, UUID id) {
        Bones b = find(p, id).orElse(null);
        if (b == null || !p.isAlive()) return false;
        set(p, of(p).stream().filter(o -> o != b).toList());
        Inventory inv = p.getInventory();
        List<ItemStack> rest = new ArrayList<>();
        // The scent pouch is one to a player, and their Nest has given them another if they went by it.
        boolean scents = inv.contains(dev.primordia.neoforge.progress.GoalScent::is);
        for (Kept k : b.kept()) {
            if (dev.primordia.neoforge.progress.GoalScent.is(k.stack())) {
                if (scents) continue;
                scents = true;
            }
            if (k.slot() >= 0 && k.slot() < inv.getContainerSize() && inv.getItem(k.slot()).isEmpty()) inv.setItem(k.slot(), k.stack().copy());
            else rest.add(k.stack().copy());
        }
        boolean full = false;
        for (ItemStack s : rest) {
            inv.add(s); // leaves in the stack what didn't fit, and says true if any of it did
            if (s.isEmpty()) continue;
            full = true;
            ItemEntity it = p.drop(s, false);
            if (it != null) {
                it.setNoPickUpDelay();
                it.setTarget(p.getUUID()); // nobody else picks it up
                it.setUnlimitedLifetime();
            }
        }
        if (b.xp() > 0) p.giveExperiencePoints(b.xp());
        p.inventoryMenu.broadcastChanges();
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.REMAINS_PICK.get(), SoundSource.PLAYERS, 1, 0.8f);
        Notify.news(p, Notify.Tone.NOTE, full ? "remains.bones.got_back_full" : "remains.bones.got_back");
        return true;
    }
}
