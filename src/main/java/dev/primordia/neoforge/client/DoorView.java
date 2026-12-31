package dev.primordia.neoforge.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.primordia.core.look.ScreenShape;
import dev.primordia.core.voyage.ShipDoor;
import dev.primordia.core.voyage.ship.Land;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ground.PackPicture;
import dev.primordia.neoforge.client.ground.ShaderPack;
import dev.primordia.neoforge.voyage.DoorPayloads;
import dev.primordia.neoforge.voyage.Doorways;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.ShipEntity;
import io.netty.buffer.Unpooled;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A ship's open doorway on this client ({@link Doorways}): what lies behind it is kept in a world of its own that the game
 * never draws or ticks, built into this class's own buffers, and drawn into the doorway, turned as the two doorways lie. When the
 * server takes the player through, the new world starts with the blocks that were already seen, and they stand, look and move
 * on as they did, so that nothing jumps.
 *
 * <p>Anything that goes wrong in drawing turns the view off for the session and says so in the log; the door then takes
 * people through with the screen dark, as it always did.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class DoorView {
    private DoorView() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    /** How far above and below the doorway the other side is built, in blocks. */
    private static final int REACH = 64;
    /** How long drawing may go on filling in for a world that has just been come into, and a way through be waited for, in ticks. */
    private static final int BRIDGE = 60, WAIT = 40;
    private static final RenderType[] FIRM = {RenderType.solid(), RenderType.cutoutMipped(), RenderType.cutout()}, CLEAR = {RenderType.translucent()};

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    // ---- the other side, as this client has it ------------------------------------------------------------------

    /** What is built of one section. */
    private record Built(Map<RenderType, VertexBuffer> layers, List<BlockEntity> things) {
        void close() {
            layers.values().forEach(VertexBuffer::close);
        }
    }

    private record Done(Far far, SectionPos at, SectionCompiler.Results results, SectionBufferBuilderPack pack) {}

    /** The other side of one doorway. */
    private static final class Far {
        final DoorPayloads.View view;
        final FarLevel level;
        final Map<Long, ClientboundLevelChunkWithLightPacket> chunks = new LinkedHashMap<>();
        final Map<SectionPos, Built> built = new HashMap<>();
        final Set<SectionPos> todo = new LinkedHashSet<>(), flying = new HashSet<>();
        final Map<Integer, Entity> puppets = new HashMap<>();
        final Map<Integer, double[]> aims = new HashMap<>();
        volatile boolean closed;

        Far(DoorPayloads.View view, FarLevel level) {
            this.view = view;
            this.level = level;
            level.owner = this;
        }

        void dirty(int x, int y, int z) {
            SectionPos at = SectionPos.of(x, y, z);
            if (chunks.containsKey(ChunkPos.asLong(x, z)) && Math.abs(at.minBlockY() + 8 - view.there().y()) <= REACH) todo.add(at);
        }

        void close() {
            closed = true;
            built.values().forEach(Built::close);
            built.clear();
            todo.clear();
            puppets.clear();
        }
    }

    /** A world that only holds what is behind a doorway: nothing it does reaches the screen, the speakers or the game's own drawing. */
    private static final class FarLevel extends ClientLevel {
        @Nullable Far owner;

        FarLevel(ClientPacketListener c, ResourceKey<Level> key, Holder<DimensionType> type, long seed) {
            super(c, new ClientLevelData(Difficulty.PEACEFUL, false, false), key, type, 6, 6, mc()::getProfiler, mc().levelRenderer, false, seed);
        }

        private void near(BlockPos p) {
            if (owner == null) return;
            for (int x = p.getX() - 1 >> 4; x <= p.getX() + 1 >> 4; x++) for (int y = p.getY() - 1 >> 4; y <= p.getY() + 1 >> 4; y++) for (int z = p.getZ() - 1 >> 4; z <= p.getZ() + 1 >> 4; z++)
                owner.dirty(x, y, z);
        }

        @Override public void onChunkLoaded(ChunkPos p) {}
        @Override public void sendBlockUpdated(BlockPos p, BlockState a, BlockState b, int flags) { near(p); }
        @Override public void setBlocksDirty(BlockPos p, BlockState a, BlockState b) { near(p); }
        @Override public void setSectionDirtyWithNeighbors(int sx, int sy, int sz) {
            if (owner != null) for (int x = sx - 1; x <= sx + 1; x++) for (int y = sy - 1; y <= sy + 1; y++) for (int z = sz - 1; z <= sz + 1; z++) owner.dirty(x, y, z);
        }
        @Override public void destroyBlockProgress(int id, BlockPos p, int progress) {}
        @Override public void globalLevelEvent(int id, BlockPos p, int data) {}
        @Override public void levelEvent(@Nullable Player player, int type, BlockPos p, int data) {}
        @Override public void addParticle(ParticleOptions o, double x, double y, double z, double vx, double vy, double vz) {}
        @Override public void addParticle(ParticleOptions o, boolean force, double x, double y, double z, double vx, double vy, double vz) {}
        @Override public void addAlwaysVisibleParticle(ParticleOptions o, double x, double y, double z, double vx, double vy, double vz) {}
        @Override public void addAlwaysVisibleParticle(ParticleOptions o, boolean force, double x, double y, double z, double vx, double vy, double vz) {}
        @Override public void playSeededSound(@Nullable Player player, double x, double y, double z, Holder<SoundEvent> s, SoundSource src, float vol, float pitch, long seed) {}
        @Override public void playSeededSound(@Nullable Player player, Entity e, Holder<SoundEvent> s, SoundSource src, float vol, float pitch, long seed) {}
        @Override public void playLocalSound(Entity e, SoundEvent s, SoundSource src, float vol, float pitch) {}
        @Override public void playLocalSound(double x, double y, double z, SoundEvent s, SoundSource src, float vol, float pitch, boolean far) {}
    }

    @Nullable private static Far far;
    /** The world just come into is filled in from this until the game has built its own. */
    @Nullable private static Far bridge;
    private static int bridged;
    /** The door of the rooms this player is in. */
    @Nullable private static DoorPayloads.Here here;
    private static boolean nearShut;
    private static int saidState, sayAgain;
    /** The step the server said is coming. */
    @Nullable private static DoorPayloads.Go go;
    private static int goFor;
    /** Where the player stands, moves and looks once the server's own place for them has come: theirs, a moment further on. */
    @Nullable private static double[] kept;
    /** They walked through, the way that was, and wait for the other side. */
    private static int transit;
    private static boolean transitOut;
    @Nullable private static double[] last;
    /** Just through: nothing is drawn in the doorway behind until the eye is clear of it. */
    private static boolean settling;
    /** Just through into the rooms: for so many ticks the door behind is open without the server's word, which is on its way. */
    private static int grace;
    private static boolean broken;
    @Nullable private static DoorPayloads.Ask asked;

    // ---- what the server says -----------------------------------------------------------------------------------

    /** The line for the docking hatch of the rooms this player is in, or empty while the server hasn't said. */
    static java.util.Optional<String> hatchLine() {
        return here == null ? java.util.Optional.empty() : java.util.Optional.of("primordia.ui.voyage.look.hatch" + switch (here.hatch()) {
            case DoorPayloads.Here.STATION -> ".station";
            case DoorPayloads.Here.SHUT -> ".shut";
            default -> "";
        });
    }

    public static void here(DoorPayloads.Here msg) {
        here = msg;
    }

    public static void view(DoorPayloads.View msg) {
        // A door that is open and stays so is never shut between: the threads that draw chunks would see it, and show it for a moment.
        int on = msg.fade() || broken ? Doorways.NOTHING : msg.hereOpen();
        drop();
        if (on != Doorways.clientOpen) open(Doorways.NOTHING);
        ClientPacketListener c = mc().getConnection();
        if (c == null || mc().level == null) {
            open(Doorways.NOTHING);
            return;
        }
        if (msg.fade()) return;
        try {
            var type = c.registryAccess().registryOrThrow(Registries.DIMENSION_TYPE).getHolderOrThrow(ResourceKey.create(Registries.DIMENSION_TYPE, msg.kind()));
            FarLevel level = new FarLevel(c, ResourceKey.create(Registries.DIMENSION, msg.far()), type, msg.seed());
            level.getChunkSource().updateViewCenter(SectionPos.blockToSectionCoord(msg.there().x()), SectionPos.blockToSectionCoord(msg.there().z()));
            // Its clock goes with this world's: by a clock that stood at nought, a ship that ever boosted would still be at it, and shake.
            level.setGameTime(mc().level.getGameTime());
            far = new Far(msg, level);
            stencil();
            open(on);
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** The game's own picture gets what {@link #cutIn} needs. With a shader pack the view is put in another way, and the pack's depth is left alone. */
    private static void stencil() {
        if (!ShaderPack.on() && !mc().getMainRenderTarget().isStencilEnabled()) mc().getMainRenderTarget().enableStencil();
    }

    public static void stay(DoorPayloads.Stay msg) {
        if (far != null && far.view.view() == msg.view()) transit = 0;
    }

    public static void shut(DoorPayloads.Shut msg) {
        if (far != null && far.view.view() == msg.view()) shut();
    }

    private static void shut() {
        drop();
        open(Doorways.NOTHING);
    }

    private static void drop() {
        if (far != null && far != bridge) far.close();
        far = null;
        grace = 0;
    }

    /** The door's outline is not drawn while it stands open: there is nothing to see there but the way through. */
    @SubscribeEvent
    public static void outline(RenderHighlightEvent.Block e) {
        if (mc().level != null && Doorways.openHere(mc().level.getBlockState(e.getTarget().getBlockPos()))) e.setCanceled(true);
    }

    /** The door's own blocks are there or not, for walking and for the eye. */
    private static void open(int now) {
        if (Doorways.clientOpen == now) return;
        Doorways.clientOpen = now;
        if (far != null && far.view.inside()) redraw(far.view.here());
        else if (opened != null) redraw(opened);
        if (here != null) redraw(here.door());
        opened = now == Doorways.NOTHING ? null : far != null && far.view.inside() ? far.view.here() : opened;
    }

    /** The doorway that was opened last, to be drawn again when it shuts. */
    @Nullable private static ShipDoor.Frame opened;

    private static void redraw(ShipDoor.Frame f) {
        if (mc().level == null) return;
        double[] a = f.at(-1, -1, 0), b = f.at(0, 1, 3);
        mc().levelRenderer.setBlocksDirty((int) Math.floor(Math.min(a[0], b[0])) - 1, (int) a[1] - 1, (int) Math.floor(Math.min(a[2], b[2])) - 1,
                (int) Math.floor(Math.max(a[0], b[0])) + 1, (int) b[1] + 1, (int) Math.floor(Math.max(a[2], b[2])) + 1);
    }

    private static RegistryFriendlyByteBuf read(byte[] data) {
        ClientPacketListener c = mc().getConnection();
        return new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(data), c.registryAccess(), c.getConnectionType());
    }

    public static void far(DoorPayloads.Far msg) {
        Far f = far;
        if (f == null || f.view.view() != msg.view() || mc().getConnection() == null) return;
        try {
            switch (msg.kind()) {
                case DoorPayloads.Far.CHUNK -> {
                    var p = ClientboundLevelChunkWithLightPacket.STREAM_CODEC.decode(read(msg.data()));
                    f.chunks.put(ChunkPos.asLong(p.getX(), p.getZ()), p);
                    LevelChunk c = feed(f.level, p);
                    f.level.getLightEngine().runLightUpdates();
                    // Its own sections, and its neighbours' again: their edges were built against nothing, and lit by nothing.
                    if (c != null) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
                        for (int i = 0; i < c.getSections().length; i++) f.dirty(p.getX() + x, f.level.getSectionYFromSectionIndex(i), p.getZ() + z);
                    PacketDistributor.sendToServer(new DoorPayloads.Got(msg.view(), 1));
                }
                case DoorPayloads.Far.BLOCKS -> ClientboundSectionBlocksUpdatePacket.STREAM_CODEC.decode(read(msg.data())).runUpdates((pos, state) -> f.level.setServerVerifiedBlockState(pos, state, 19));
                case DoorPayloads.Far.LIGHT -> {
                    var p = ClientboundLightUpdatePacket.STREAM_CODEC.decode(read(msg.data()));
                    light(f.level, p.getX(), p.getZ(), p.getLightData(), true);
                    f.level.getLightEngine().runLightUpdates();
                }
                case DoorPayloads.Far.BLOCK_ENTITY -> {
                    var p = ClientboundBlockEntityDataPacket.STREAM_CODEC.decode(read(msg.data()));
                    f.level.getBlockEntity(p.getPos(), p.getType()).ifPresent(be -> be.onDataPacket(mc().getConnection().getConnection(), p, mc().getConnection().registryAccess()));
                    f.level.near(p.getPos());
                }
                default -> {}
            }
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** Puts a chunk as the server sent it into a world of this client, with its light. */
    @Nullable
    private static LevelChunk feed(ClientLevel l, ClientboundLevelChunkWithLightPacket p) {
        int x = p.getX(), z = p.getZ();
        LevelChunk c = l.getChunkSource().replaceWithPacketData(x, z, p.getChunkData().getReadBuffer(), p.getChunkData().getHeightmaps(), p.getChunkData().getBlockEntitiesTagsConsumer(x, z));
        if (c == null) return null;
        light(l, x, z, p.getLightData(), false);
        LevelLightEngine le = l.getLightEngine();
        for (int i = 0; i < c.getSections().length; i++) le.updateSectionStatus(SectionPos.of(x, l.getSectionYFromSectionIndex(i), z), c.getSections()[i].hasOnlyAir());
        return c;
    }

    private static void light(ClientLevel l, int x, int z, ClientboundLightUpdatePacketData d, boolean mark) {
        LevelLightEngine le = l.getLightEngine();
        light(l, le, x, z, LightLayer.SKY, d.getSkyYMask(), d.getEmptySkyYMask(), d.getSkyUpdates().iterator(), mark);
        light(l, le, x, z, LightLayer.BLOCK, d.getBlockYMask(), d.getEmptyBlockYMask(), d.getBlockUpdates().iterator(), mark);
        le.setLightEnabled(new ChunkPos(x, z), true);
    }

    private static void light(ClientLevel l, LevelLightEngine le, int x, int z, LightLayer layer, BitSet full, BitSet empty, Iterator<byte[]> it, boolean mark) {
        for (int i = 0; i < le.getLightSectionCount(); i++) {
            boolean f = full.get(i), e = empty.get(i);
            if (!f && !e) continue;
            le.queueSectionData(layer, SectionPos.of(x, le.getMinLightSection() + i, z), f ? new DataLayer(it.next().clone()) : new DataLayer());
            if (mark) l.setSectionDirtyWithNeighbors(x, le.getMinLightSection() + i, z);
        }
    }

    public static void bodies(DoorPayloads.Bodies msg) {
        Far f = far;
        if (f == null || f.view.view() != msg.view()) return;
        Set<Integer> ids = new HashSet<>();
        for (DoorPayloads.Body b : msg.all()) {
            try {
                ids.add(b.id());
                Entity e = f.puppets.get(b.id());
                if (e == null) {
                    EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.byId(b.kind());
                    e = type == EntityType.PLAYER ? new RemotePlayer(f.level, new GameProfile(b.uuid(), b.name())) : type.create(f.level);
                    if (e == null) continue;
                    e.setId(b.id());
                    e.setUUID(b.uuid());
                    e.moveTo(b.x(), b.y(), b.z(), b.yaw(), b.pitch());
                    e.setOldPosAndRot();
                    f.puppets.put(b.id(), e);
                }
                if (b.data().length > 0) e.getEntityData().assignValues(ClientboundSetEntityDataPacket.STREAM_CODEC.decode(read(b.data())).packedItems());
                if (b.worn().length > 0 && e instanceof LivingEntity living)
                    for (var slot : ClientboundSetEquipmentPacket.STREAM_CODEC.decode(read(b.worn())).getSlots()) living.setItemSlot(slot.getFirst(), slot.getSecond());
                e.setOnGround(b.ground());
                f.aims.put(b.id(), new double[]{b.x(), b.y(), b.z(), b.yaw(), b.pitch(), b.head()});
            } catch (RuntimeException x) {
                f.puppets.remove(b.id()); // one that can't be shown is left out; the rest are
            }
        }
        f.puppets.keySet().retainAll(ids);
        f.aims.keySet().retainAll(ids);
    }

    public static void go(DoorPayloads.Go msg) {
        if (far == null || far.view.view() != msg.view()) return;
        go = msg;
        goFor = WAIT;
        // From one ship's rooms into another's the world stays the same: nothing is made anew, so it is done now, before the server's own place comes.
        LocalPlayer p = mc().player;
        if (p != null && mc().level != null && mc().level.dimension().location().equals(msg.to())) arrive(mc().level, p, null);
    }

    private static void fail(Throwable e) {
        if (!broken) LOG.error("Ship doors: the view through an open doorway is off until the game is started again", e);
        broken = true;
        shut();
    }

    // ---- the clock ----------------------------------------------------------------------------------------------

    /** Whether this client is on its way through a doorway, and the game should show no loading screen for the change of world. */
    public static boolean seamless() {
        return go != null;
    }

    /** Whether the player has walked through and waits for the other side: the hull behind the doorway is no wall to them. */
    public static boolean inTransit() {
        return transit > 0;
    }

    @SubscribeEvent
    public static void screen(ScreenEvent.Opening e) {
        if (seamless() && e.getNewScreen() instanceof ReceivingLevelScreen) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        shut();
        if (bridge != null) bridge.close();
        bridge = null;
        here = null;
        go = null;
        kept = null;
        asked = null;
        transit = grace = 0;
    }

    private static DoorPayloads.Ask want() {
        var mode = PrimordiaConfig.get(PrimordiaClientConfig.SHIP_DOORS);
        boolean see = !broken && mode != PrimordiaClientConfig.ShipDoors.SIMPLE && mc().options.graphicsMode().get() != GraphicsStatus.FABULOUS;
        return new DoorPayloads.Ask(see, mode == PrimordiaClientConfig.ShipDoors.SEE_THROUGH ? 4 : 2, true);
    }

    @SubscribeEvent
    public static void ticked(ClientTickEvent.Post e) {
        LocalPlayer p = mc().player;
        if (p == null || mc().level == null || mc().getConnection() == null) return;
        DoorPayloads.Ask want = want();
        if (!want.equals(asked)) PacketDistributor.sendToServer(asked = want);
        if (go != null && --goFor <= 0) go = null;
        if (bridge != null && ++bridged > BRIDGE) {
            if (bridge != far) bridge.close();
            bridge = null;
        }
        if (here != null && !Interiors.is(mc().level)) here = null;
        if (grace > 0 && --grace == 0 && far == null) open(Doorways.NOTHING);
        said(p);
        Far f = far;
        if (f != null) {
            stencil(); // a pack may have been turned off since
            f.level.setGameTime(mc().level.getGameTime());
            for (var en : f.puppets.entrySet()) step(en.getValue(), f.aims.get(en.getKey()));
            walked(p, f);
        } else {
            last = null;
            transit = 0;
        }
    }

    /** Says why the door is shut to someone who walks up to it, or stands at it as it shuts: twice, as other lines come over it. */
    private static void said(LocalPlayer p) {
        int state = here == null ? -1 : here.state();
        boolean near = state >= 0 && state != ShipDoor.State.OPEN.ordinal() && state != ShipDoor.State.NONE.ordinal() && state < ShipDoor.State.values().length
                && here.door().apart(p.getX(), p.getY(), p.getZ()) < 3;
        if (near && (!nearShut || state != saidState)) sayAgain = 50;
        if (near && (sayAgain == 50 || sayAgain == 1)) mc().gui.setOverlayMessage(Component.translatable("primordia.msg." + ShipDoor.State.values()[state].key()), false);
        if (sayAgain > 0) sayAgain--;
        nearShut = near;
        saidState = state;
    }

    /** A body over there goes on towards where it was last said to be. */
    private static void step(Entity e, @Nullable double[] to) {
        if (to == null) return;
        e.setOldPosAndRot();
        double dx = (to[0] - e.getX()) * 0.5, dy = (to[1] - e.getY()) * 0.5, dz = (to[2] - e.getZ()) * 0.5;
        e.setPos(e.getX() + dx, e.getY() + dy, e.getZ() + dz);
        e.setYRot(e.getYRot() + net.minecraft.util.Mth.wrapDegrees((float) to[3] - e.getYRot()) * 0.5f);
        e.setXRot((float) to[4]);
        e.tickCount++;
        if (e instanceof ShipEntity ship) ship.seen();
        if (e instanceof LivingEntity l) {
            l.yBodyRotO = l.yBodyRot;
            l.yHeadRotO = l.yHeadRot;
            l.yBodyRot = e.getYRot();
            l.yHeadRot = l.yHeadRot + net.minecraft.util.Mth.wrapDegrees((float) to[5] - l.yHeadRot) * 0.5f;
            l.walkAnimation.update(Math.min(1, (float) Math.sqrt(dx * dx + dz * dz) * 4), 0.4f);
        }
    }

    /** Sees the player walk through, and keeps them in the passage until the other side answers. */
    private static void walked(LocalPlayer p, Far f) {
        ShipDoor.Frame door = f.view.here();
        double[] at = {p.getX(), p.getY(), p.getZ()}, was = last;
        last = at;
        // Back on their own side, nothing keeps them any more.
        if (transit > 0 && (transitOut ? door.out(at[0], at[2]) < -0.3 : door.out(at[0], at[2]) > 0.3)) transit = 0;
        if (transit > 0 && --transit > 0) {
            double[] in = door.held(at[0], at[1], at[2], transitOut);
            if (in[0] != at[0] || in[1] != at[1] || in[2] != at[2]) {
                p.setPos(in[0], in[1], in[2]);
                if (in[1] > at[1]) {
                    p.setDeltaMovement(p.getDeltaMovement().multiply(1, 0, 1));
                    p.setOnGround(true);
                }
                last = in;
            }
            return;
        }
        if (was != null && !p.isPassenger() && door.crossed(was, at, f.view.inside())) {
            transit = WAIT;
            transitOut = f.view.inside();
        }
    }

    // ---- going through ------------------------------------------------------------------------------------------

    /**
     * The game has made the new world and the player in it, and nothing has been drawn yet: if this is the step through the
     * doorway that the server announced, the world gets the blocks already seen, and the player their place, speed and look.
     */
    @SubscribeEvent
    public static void cloned(ClientPlayerNetworkEvent.Clone e) {
        DoorPayloads.Go step = go;
        if (far == null || step == null || far.view.view() != step.view() || !(e.getNewPlayer().level() instanceof ClientLevel l) || !l.dimension().location().equals(step.to())) return;
        arrive(l, e.getOldPlayer(), e.getNewPlayer());
    }

    /**
     * Gives the place they come to the blocks already seen, and works out where they stand, look and move there.
     *
     * @param n the player as they are made anew in another world, or null when it is the same one
     */
    private static void arrive(ClientLevel l, LocalPlayer o, @Nullable LocalPlayer n) {
        Far f = far;
        try {
            ShipDoor.Frame a = f.view.here(), b = f.view.there();
            int cx = SectionPos.blockToSectionCoord(b.x()), cz = SectionPos.blockToSectionCoord(b.z()), reach = mc().options.getEffectiveRenderDistance() - 1;
            l.getChunkSource().updateViewCenter(cx, cz);
            for (var p : f.chunks.values()) {
                if (Math.max(Math.abs(p.getX() - cx), Math.abs(p.getZ() - cz)) > reach) continue;
                LevelChunk c = feed(l, p);
                if (c != null) for (int i = 0; i < c.getSections().length; i++) l.setSectionDirtyWithNeighbors(p.getX(), l.getSectionYFromSectionIndex(i), p.getZ());
            }
            l.getLightEngine().runLightUpdates();
            double[] at = a.lands(b, o.getX(), o.getY(), o.getZ()), was = a.lands(b, o.xo, o.yo, o.zo);
            Vec3 v = o.getDeltaMovement();
            double[] speed = a.turned(b, v.x, v.y, v.z);
            float yaw = a.yaw(b, o.getYRot()), yawO = a.yaw(b, o.yRotO);
            kept = new double[]{at[0], at[1], at[2], was[0], was[1], was[2], speed[0], speed[1], speed[2], yaw, yawO, o.getXRot(), o.xRotO};
            place(n != null ? n : o); // and again when the server's own place has come
            if (bridge != null && bridge != f) bridge.close();
            bridge = f;
            bridged = 0;
            far = null; // the world it showed is the one stood in now
            // Into the rooms they stand in the door's own blocks: those stay open until the server says how it is.
            int behind = f.view.farOpen();
            grace = behind == Doorways.NOTHING ? 0 : WAIT;
            opened = b;
            open(behind);
            redraw(b);
            settling = true;
            transit = 0;
            last = null;
        } catch (RuntimeException x) {
            fail(x);
        }
    }

    /** Puts the player where going through put them on this client. */
    private static void place(LocalPlayer n) {
        double[] k = kept;
        if (k == null) return;
        n.setPos(k[0], k[1], k[2]);
        n.xo = n.xOld = k[3];
        n.yo = n.yOld = k[4];
        n.zo = n.zOld = k[5];
        n.setDeltaMovement(k[6], k[7], k[8]);
        n.setYRot((float) k[9]);
        n.yRotO = (float) k[10];
        n.setYHeadRot((float) k[9]);
        n.yHeadRotO = (float) k[10];
        n.yBodyRot = (float) k[9];
        n.yBodyRotO = (float) k[10];
        n.setXRot((float) k[11]);
        n.xRotO = (float) k[12];
    }

    /**
     * The server's own place for the player has just been taken ({@code ClientPacketListenerMixin}). After a step through a
     * doorway that is where they were a moment ago, so they are put back where they have walked to since: a hand's breadth on.
     */
    public static void placed() {
        if (kept == null || mc().player == null) return;
        place(mc().player);
        kept = null;
        go = null;
    }

    // ---- building -----------------------------------------------------------------------------------------------

    @Nullable private static ExecutorService worker;
    @Nullable private static SectionCompiler compiler;
    private static final ArrayBlockingQueue<SectionBufferBuilderPack> packs = new ArrayBlockingQueue<>(2);
    private static int made;
    private static final ConcurrentLinkedQueue<Done> done = new ConcurrentLinkedQueue<>();

    /** Takes what the worker has built, and gives it more to do: nothing of it waits on this thread. */
    private static void build(Far f) {
        for (Done d; (d = done.poll()) != null; ) {
            d.far.flying.remove(d.at);
            if (d.far.closed) d.results.release();
            else {
                Map<RenderType, VertexBuffer> layers = new HashMap<>();
                for (var en : d.results.renderedLayers.entrySet()) {
                    VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
                    vb.bind();
                    vb.upload(en.getValue());
                    layers.put(en.getKey(), vb);
                }
                VertexBuffer.unbind();
                List<BlockEntity> things = new ArrayList<>(d.results.blockEntities);
                things.addAll(d.results.globalBlockEntities);
                Built was = d.far.built.put(d.at, new Built(layers, things));
                if (was != null) was.close();
            }
            d.pack.clearAll();
            packs.add(d.pack);
        }
        if (f.todo.isEmpty()) return;
        if (worker == null) {
            worker = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "Primordia ship door");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                Doorways.meshing = t;
                return t;
            });
            compiler = new SectionCompiler(mc().getBlockRenderer(), mc().getBlockEntityRenderDispatcher());
        }
        // A cache of its own each time: it keeps chunks as they were when it first saw them.
        RenderRegionCache regions = new RenderRegionCache();
        while (!f.todo.isEmpty()) {
            SectionBufferBuilderPack pack = packs.poll();
            if (pack == null && made < 2) {
                pack = new SectionBufferBuilderPack();
                made++;
            }
            if (pack == null) return;
            SectionPos next = null;
            double least = Double.MAX_VALUE;
            for (SectionPos s : f.todo) {
                double far = s.center().distToCenterSqr(f.view.there().x(), f.view.there().y(), f.view.there().z());
                if (far < least && !f.flying.contains(s)) {
                    least = far;
                    next = s;
                }
            }
            if (next == null) {
                packs.add(pack);
                return;
            }
            f.todo.remove(next);
            RenderChunkRegion region = regions.createRegion(f.level, next);
            if (region == null) {
                Built was = f.built.remove(next);
                if (was != null) was.close();
                packs.add(pack);
                continue;
            }
            f.flying.add(next);
            SectionPos at = next;
            SectionBufferBuilderPack with = pack;
            worker.execute(() -> {
                SectionCompiler.Results r;
                Doorways.farOpen = f.view.farOpen();
                try {
                    r = compiler.compile(at, region, VertexSorting.DISTANCE_TO_ORIGIN, with);
                } catch (Throwable t) {
                    LOG.error("Ship doors: a piece of the other side could not be built", t);
                    with.discardAll();
                    r = new SectionCompiler.Results();
                }
                done.add(new Done(f, at, r, with));
            });
        }
    }

    // ---- drawing ------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void stage(RenderLevelStageEvent e) {
        if (broken || ShaderPack.shadowPass()) return;
        try {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) PICTURE.drop();
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) PICTURE.add();
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS && bridge != null) bridge(e);
            if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
            Far f = far;
            if (f == null) {
                if (!done.isEmpty() && bridge != null) build(bridge);
                return;
            }
            build(f);
            doorway(e, f);
        } catch (RuntimeException x) {
            fail(x);
        }
    }

    /** With a shader pack on: what is seen through the doorway, and where on the screen the doorway is. */
    private static final PackPicture PICTURE = new PackPicture();
    private static List<float[]> shape = List.of();

    /** All that is solid is drawn: with a shader pack on, what stands before the doorway is taken out of the view through it ({@code PackSkyMixin}). */
    public static void solidDone() {
        if (broken || !PICTURE.drawn()) return;
        try {
            PICTURE.hide(shape, true);
        } catch (RuntimeException x) {
            PICTURE.drop();
            fail(x);
        }
    }

    /** Draws what was seen of this world through the doorway where the game has not built it yet. */
    private static void bridge(RenderLevelStageEvent e) {
        LevelRenderer lr = mc().levelRenderer;
        Far b = bridge;
        int[] missing = {0};
        java.util.function.Predicate<SectionPos> which = p -> {
            if (lr.isSectionCompiled(p.origin())) return false;
            missing[0]++;
            return true;
        };
        try {
            draw(b, e.getModelViewMatrix(), e.getProjectionMatrix(), e.getCamera().getPosition(), 0, null, which, FIRM);
            draw(b, e.getModelViewMatrix(), e.getProjectionMatrix(), e.getCamera().getPosition(), 0, null, which, CLEAR);
        } finally {
            VertexBuffer.unbind();
        }
        if (missing[0] == 0 && bridged > 2) {
            if (b != far) b.close();
            bridge = null;
        }
    }

    private static void draw(Far f, Matrix4f view, Matrix4f proj, Vec3 eye, int light, @Nullable FrustumIntersection cone, @Nullable java.util.function.Predicate<SectionPos> which, RenderType... types) {
        for (RenderType r : types) {
            r.setupRenderState();
            if (light != 0) RenderSystem.setShaderTexture(2, light);
            ShaderInstance sh = RenderSystem.getShader();
            sh.setDefaultUniforms(VertexFormat.Mode.QUADS, view, proj, mc().getWindow());
            sh.apply();
            for (var en : f.built.entrySet()) {
                VertexBuffer v = en.getValue().layers.get(r);
                if (v == null || which != null && !which.test(en.getKey())) continue;
                BlockPos o = en.getKey().origin();
                float x = (float) (o.getX() - eye.x), y = (float) (o.getY() - eye.y), z = (float) (o.getZ() - eye.z);
                if (cone != null && !cone.testAab(x, y, z, x + 16, y + 16, z + 16)) continue;
                if (sh.CHUNK_OFFSET != null) {
                    sh.CHUNK_OFFSET.set(x, y, z);
                    sh.CHUNK_OFFSET.upload();
                }
                v.bind();
                v.draw();
            }
            if (sh.CHUNK_OFFSET != null) sh.CHUNK_OFFSET.set(0f, 0f, 0f);
            sh.clear();
            VertexBuffer.unbind();
            r.clearRenderState();
        }
    }

    private static Vec3 vec(double[] a) {
        return new Vec3(a[0], a[1], a[2]);
    }

    private static double[][] corners(ShipDoor.Frame door) {
        double w = ShipDoor.WIDE / 2, h = ShipDoor.HIGH;
        return new double[][]{door.at(0, -w, 0), door.at(0, w, 0), door.at(0, w, h), door.at(0, -w, h)};
    }

    /** A rectangle over the doorway, or over the whole picture. */
    private static void quad(ShipDoor.Frame door, Matrix4f view, Matrix4f proj, Vec3 eye, boolean fill, float z) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        if (fill) for (float[] c : new float[][]{{-1, -1}, {1, -1}, {1, 1}, {-1, 1}}) b.addVertex(c[0], c[1], z).setColor(0xFF000000);
        else for (double[] c : corners(door))
            b.addVertex((float) (c[0] - eye.x), (float) (c[1] - eye.y), (float) (c[2] - eye.z)).setColor(0xFF000000);
        try (VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.DYNAMIC)) {
            vb.bind();
            vb.upload(b.buildOrThrow());
            vb.drawWithShader(fill ? new Matrix4f() : view, fill ? new Matrix4f() : proj, RenderSystem.getShader());
            VertexBuffer.unbind();
        }
    }

    /** The projection with its near plane laid in the doorway over there, so that nothing between the eye and it is drawn. */
    private static Matrix4f cut(Matrix4f p, Matrix4f view, Vector3f n, Vector3f through) {
        Vector3f nv = view.transformDirection(new Vector3f(n)), pv = view.transformPosition(new Vector3f(through));
        Vector4f c = new Vector4f(nv.x, nv.y, nv.z, -nv.dot(pv));
        Vector4f q = new Matrix4f(p).invert().transform(new Vector4f(Math.signum(c.x), Math.signum(c.y), 1, 1));
        c.mul(2 / c.dot(q));
        Matrix4f m = new Matrix4f(p);
        return m.m02(c.x - m.m03()).m12(c.y - m.m13()).m22(c.z - m.m23()).m32(c.w - m.m33());
    }

    /** What can be seen through the doorway from here. */
    private static FrustumIntersection cone(Matrix4f v, Matrix4f proj, Vec3 eye, ShipDoor.Frame b, boolean in) {
        Matrix4f m = new Matrix4f(proj).mul(v);
        if (in) return new FrustumIntersection(m);
        float x0 = 1, x1 = -1, y0 = 1, y1 = -1;
        for (double[] c : corners(b)) {
            Vector4f q = m.transform(new Vector4f((float) (c[0] - eye.x), (float) (c[1] - eye.y), (float) (c[2] - eye.z), 1));
            if (q.w < 0.05f) return new FrustumIntersection(m);
            x0 = Math.min(x0, q.x / q.w);
            x1 = Math.max(x1, q.x / q.w);
            y0 = Math.min(y0, q.y / q.w);
            y1 = Math.max(y1, q.y / q.w);
        }
        x0 = Math.max(-1, x0);
        y0 = Math.max(-1, y0);
        x1 = Math.min(1, x1);
        y1 = Math.min(1, y1);
        if (x1 <= x0 || y1 <= y0) return new FrustumIntersection(new Matrix4f().scaling(1000).translate(1e6f, 0, 0));
        Matrix4f crop = new Matrix4f().scale(2 / (x1 - x0), 2 / (y1 - y0), 1).translate(-(x0 + x1) / 2, -(y0 + y1) / 2, 0);
        return new FrustumIntersection(crop.mul(m));
    }

    @Nullable private static DynamicTexture lightmap;

    /** While what stands on the other side is drawn: the light it is drawn by, as a texture. */
    private static int lit;

    /** What the game is to light things by just now instead of its own light, or 0 ({@code DoorLightMixin}). */
    public static int litBy() {
        return lit;
    }

    /**
     * The light of the other side: its own daylight and lamps, never those of the place stood in. Worked out step by step as
     * {@code LightTexture} does for the world someone stands in, so that nothing changes colour as they go through.
     */
    private static int lightmap(Far f, boolean land) {
        if (lightmap == null) {
            lightmap = new DynamicTexture(16, 16, false);
            lightmap.setFilter(true, false);
        }
        var type = f.level.dimensionType();
        float day = mc().level.getSkyDarken(1), sky = land ? day * 0.95f + 0.05f : 0, gamma = mc().options.gamma().get().floatValue();
        float lamp = mc().gameRenderer.lightTexture().blockLightRedFlicker + 1.5f;
        float night = mc().player != null && mc().player.hasEffect(MobEffects.NIGHT_VISION) ? GameRenderer.getNightVisionScale(mc().player, 1) : 0;
        for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) {
            float f8 = LightTexture.getBrightness(type, i) * sky, f9 = LightTexture.getBrightness(type, j) * lamp;
            Vector3f c = new Vector3f(f9, f9 * ((f9 * 0.6f + 0.4f) * 0.6f + 0.4f), f9 * (f9 * f9 * 0.6f + 0.4f));
            boolean bright = f.level.effects().forceBrightLightmap();
            if (bright) clamp(c.lerp(new Vector3f(0.99f, 1.12f, 1), 0.25f));
            else c.add(new Vector3f(day, day, 1).lerp(new Vector3f(1, 1, 1), 0.35f).mul(f8)).lerp(new Vector3f(0.75f), 0.04f);
            if (land) f.level.effects().adjustLightmapColors(f.level, 1, day, lamp, f8, j, i, c);
            else if (i == 0) RideSky.lamps(c, j, lamp, mc().level.getDayTime(), RideSky.day(day)); // what shines of itself stays as it is, as in there
            float most = Math.max(c.x, Math.max(c.y, c.z));
            if (night > 0 && most > 0 && most < 1) c.lerp(new Vector3f(c).div(most), night);
            if (!bright) clamp(c);
            int[] v = new int[3];
            for (int q = 0; q < 3; q++) {
                float x = c.get(q), y = 1 - x;
                y = 1 - y * y * y * y;
                x = x + (y - x) * gamma;
                x += (0.75f - x) * 0.04f;
                v[q] = (int) (Math.max(0, Math.min(1, x)) * 255);
            }
            lightmap.getPixels().setPixelRGBA(j, i, 0xFF000000 | v[2] << 16 | v[1] << 8 | v[0]);
        }
        lightmap.upload();
        return lightmap.getId();
    }

    private static void clamp(Vector3f c) {
        c.set(Math.max(0, Math.min(1, c.x)), Math.max(0, Math.min(1, c.y)), Math.max(0, Math.min(1, c.z)));
    }

    private static void doorway(RenderLevelStageEvent e, Far f) {
        Matrix4f view = new Matrix4f(e.getModelViewMatrix()), proj = new Matrix4f(e.getProjectionMatrix());
        Vec3 eye = e.getCamera().getPosition();
        ShipDoor.Frame a = f.view.here(), b = f.view.there();
        boolean outward = f.view.inside(), land = outward && !f.level.dimension().equals(Interiors.KEY);
        double side = a.out(eye.x, eye.z) * (outward ? -1 : 1); // how far this side of the doorway the eye is
        if (settling && side > 0.12) settling = false;
        boolean in = !settling && ShipDoor.fills(side, transit > 0, a.holds(eye.x, eye.y - 1.6, eye.z, 0.1));
        if (settling || side <= 0 && !in) return;
        if (f.built.isEmpty()) return; // nothing of it has come yet
        mc().renderBuffers().bufferSource().endBatch();
        boolean pack = ShaderPack.on();
        if (!pack && !mc().getMainRenderTarget().isStencilEnabled()) return; // the pack went off this moment
        float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
        RenderSystem.getModelViewStack().pushMatrix().identity();
        RenderSystem.applyModelViewMatrix();
        try {
            if (pack) beside(e, f, view, proj, eye, in, outward, land);
            else cutIn(e, f, view, proj, eye, in, outward, land);
        } finally {
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderFogEnd(fogEnd);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.enableCull();
            VertexBuffer.unbind();
            RenderSystem.getModelViewStack().popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /** With a shader pack on the other place is drawn beside this one, in its own light, and shown in the doorway ({@link PackPicture}). */
    private static void beside(RenderLevelStageEvent e, Far f, Matrix4f view, Matrix4f proj, Vec3 eye, boolean in, boolean outward, boolean land) {
        if (in) shape = PackPicture.screen(0.2f); // an eighth of a block off: behind what is held in the hand
        else {
            Matrix4f m = new Matrix4f(proj).mul(view);
            List<float[]> corners = new ArrayList<>();
            for (double[] c : corners(f.view.here())) {
                Vector4f q = m.transform(new Vector4f((float) (c[0] - eye.x), (float) (c[1] - eye.y), (float) (c[2] - eye.z), 1));
                corners.add(new float[]{q.x, q.y, q.z, q.w});
            }
            shape = ScreenShape.of(corners);
        }
        if (shape.isEmpty()) return;
        PICTURE.begin();
        try {
            // Where there is only sky out there the rooms' own sky shows it already. Into the rooms, what isn't there is dark.
            other(e, f, view, proj, eye, in, outward, land, land ? PackPicture::firm : PackPicture::fill);
        } finally {
            PICTURE.end();
        }
        PICTURE.lay(shape, true);
    }

    /** With the game's own drawing the other place is drawn straight into the doorway. */
    private static void cutIn(RenderLevelStageEvent e, Far f, Matrix4f view, Matrix4f proj, Vec3 eye, boolean in, boolean outward, boolean land) {
        ShipDoor.Frame a = f.view.here();
        GL11.glEnable(GL11.GL_STENCIL_TEST);
        try {
            RenderSystem.stencilMask(255);
            RenderSystem.clearStencil(0);
            RenderSystem.clear(GL11.GL_STENCIL_BUFFER_BIT, false);
            RenderSystem.disableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
            // 1. Where the doorway shows.
            RenderSystem.stencilFunc(GL11.GL_ALWAYS, 1, 255);
            RenderSystem.stencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_REPLACE);
            RenderSystem.depthMask(false);
            RenderSystem.colorMask(!land, !land, !land, !land); // the rooms' own sky already shows the sky out there
            if (in) {
                RenderSystem.disableDepthTest();
                quad(a, view, proj, eye, true, 0);
                RenderSystem.enableDepthTest();
            } else quad(a, view, proj, eye, false, 0);
            // 2. Nothing is near there any more.
            RenderSystem.stencilFunc(GL11.GL_EQUAL, 1, 255);
            RenderSystem.stencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP);
            emptied(a, view, proj, eye);
            // 3. The other place, turned as its doorway lies.
            other(e, f, view, proj, eye, in, outward, land, () -> {});
            // 4. The doorway is a thing of this place again.
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_ALWAYS);
            RenderSystem.colorMask(false, false, false, false);
            RenderSystem.disableCull();
            if (!in) quad(a, view, proj, eye, false, 0);
        } finally {
            RenderSystem.stencilFunc(GL11.GL_ALWAYS, 0, 255);
            GL11.glDisable(GL11.GL_STENCIL_TEST);
        }
    }

    /** What has been drawn stays, and nothing of it is near any more. */
    private static void emptied(ShipDoor.Frame a, Matrix4f view, Matrix4f proj, Vec3 eye) {
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.depthMask(true);
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        RenderSystem.disableCull();
        quad(a, view, proj, eye, true, 1);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.enableCull();
    }

    /**
     * Draws the place behind the doorway.
     *
     * @param solid run each time something solid of it is done
     */
    private static void other(RenderLevelStageEvent e, Far f, Matrix4f view, Matrix4f proj, Vec3 eye, boolean in, boolean outward, boolean land, Runnable solid) {
        ShipDoor.Frame a = f.view.here(), b = f.view.there();
        Matrix4f v = new Matrix4f(view).rotateY((float) -a.turn(b));
        Vec3 there = vec(a.through(b, eye.x, eye.y, eye.z));
        Vector3f n = new Vector3f((float) b.ox(), 0, (float) b.oz()).mul(outward ? 1 : -1);
        Vector3f through = new Vector3f((float) (b.x() - there.x), (float) (b.y() - there.y), (float) (b.z() - there.z));
        if (land && f.level.dimension().location().equals(FarLand.over())) {
            // The land far off, behind the land that was sent: then nothing of it is near either.
            RenderSystem.setShaderFogStart(Land.HAZE);
            RenderSystem.setShaderFogEnd(Land.END);
            FarLand.draw(mc().level, v, RideOutside.reaching(proj), there, e.getPartialTick().getGameTimeDeltaPartialTick(false), sent(f));
            solid.run();
            emptied(a, view, proj, eye);
            RenderSystem.disableBlend();
        }
        Matrix4f p = in ? proj : cut(proj, v, n, through);
        FrustumIntersection cone = cone(v, proj, there, b, in);
        RenderSystem.setShaderFogStart(200);
        RenderSystem.setShaderFogEnd(240);
        int light = lightmap(f, land);
        draw(f, v, p, there, light, cone, null, FIRM);
        bodies(f, v, p, there, light);
        solid.run();
        draw(f, v, p, there, light, cone, null, CLEAR);
    }

    /** Who and what stands over there. */
    private static void bodies(Far f, Matrix4f v, Matrix4f p, Vec3 eye, int light) {
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(p, VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.getModelViewStack().pushMatrix().set(v);
        RenderSystem.applyModelViewMatrix();
        var buf = mc().renderBuffers().bufferSource();
        var er = mc().getEntityRenderDispatcher();
        var br = mc().getBlockEntityRenderDispatcher();
        PoseStack pose = new PoseStack();
        float part = mc().getTimer().getGameTimeDeltaPartialTick(false);
        boolean shadows = mc().options.entityShadows().get();
        er.setRenderShadow(false);
        try {
            lit = light;
            for (Iterator<Entity> it = f.puppets.values().iterator(); it.hasNext(); ) {
                Entity q = it.next();
                // Another ship's hull is not known here as its own client knows it: only the ship this doorway belongs to is drawn.
                if (q instanceof ShipEntity && q.getId() != f.view.ship()) continue;
                Vec3 at = q.getPosition(part);
                try {
                    er.render(q, at.x - eye.x, at.y - eye.y, at.z - eye.z, q.getViewYRot(part), part, pose, buf, er.getPackedLightCoords(q, part));
                } catch (RuntimeException x) {
                    it.remove();
                    f.aims.remove(q.getId());
                }
            }
            for (Built built : f.built.values()) for (Iterator<BlockEntity> it = built.things.iterator(); it.hasNext(); ) {
                BlockEntity be = it.next();
                var renderer = br.getRenderer(be);
                if (renderer == null) continue;
                BlockPos at = be.getBlockPos();
                pose.pushPose();
                pose.translate(at.getX() - eye.x, at.getY() - eye.y, at.getZ() - eye.z);
                try {
                    renderer.render(be, part, pose, buf, LevelRenderer.getLightColor(f.level, at), OverlayTexture.NO_OVERLAY);
                } catch (RuntimeException x) {
                    it.remove();
                }
                pose.popPose();
            }
            buf.endBatch();
        } finally {
            lit = 0;
            er.setRenderShadow(shadows);
            RenderSystem.getModelViewStack().popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
        }
    }

    /** The square of land that is drawn as it really is, which the land far off leaves out: null when no square of it is whole. */
    @Nullable
    private static BoundingBox sent(Far f) {
        int x = SectionPos.blockToSectionCoord(f.view.there().x()), z = SectionPos.blockToSectionCoord(f.view.there().z()), r = 0;
        Set<Long> have = new HashSet<>();
        for (SectionPos s : f.built.keySet()) have.add(ChunkPos.asLong(s.x(), s.z()));
        if (!have.contains(ChunkPos.asLong(x, z))) return null;
        grow:
        for (; r < 16; r++) for (int i = -r - 1; i <= r + 1; i++) for (int j = -r - 1; j <= r + 1; j++)
            if (!have.contains(ChunkPos.asLong(x + i, z + j))) break grow;
        return new BoundingBox((x - r) * 16, 0, (z - r) * 16, (x + r) * 16 + 15, 0, (z + r) * 16 + 15);
    }

    // ---- for what else draws the land outside a ship ------------------------------------------------------------

    /** The chunks of the land outside that the open doorway draws as they really are, by {@link ChunkPos#asLong}: empty when none is. */
    public static Set<Long> landDrawn() {
        Far f = far;
        if (f == null || !f.view.inside() || f.level.dimension().equals(Interiors.KEY)) return Set.of();
        Set<Long> out = new HashSet<>();
        for (SectionPos s : f.built.keySet()) out.add(ChunkPos.asLong(s.x(), s.z()));
        return out;
    }
}
