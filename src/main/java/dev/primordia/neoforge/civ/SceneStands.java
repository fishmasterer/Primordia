package dev.primordia.neoforge.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Scene;
import dev.primordia.core.civ.Scenes;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Scene Stands: a town pins one scene to a spot, played by its free citizens once a day at the hour chosen, for the look of
 * the place. Use a stand to choose the scene, sneak and use it to choose the hour. Setting one takes the town's build right.
 */
public final class SceneStands {
    private SceneStands() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    public static final DeferredBlock<StandBlock> SCENE_STAND = BLOCKS.register("scene_stand",
            () -> new StandBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.5f, 3f).sound(SoundType.WOOD).ignitedByLava().noOcclusion()));
    public static final DeferredItem<BlockItem> SCENE_STAND_ITEM = ITEMS.register("scene_stand", () -> new BlockItem(SCENE_STAND.get(), new Item.Properties()));

    /** A stand plays near itself: this far south, clear of the block. */
    private static final int CLEAR = 3;
    private static final List<String> HOURS = List.of("day", "dusk", "night", "dawn");

    /** @param key where it stands, as {@code dimension x y z} */
    public record Pin(String key, UUID town, String scene, String time) {
        static final Codec<Pin> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("At").forGetter(Pin::key),
                WorldCodecs.UUID_TEXT.fieldOf("Town").forGetter(Pin::town),
                Codec.STRING.fieldOf("Scene").forGetter(Pin::scene),
                WorldCodecs.field(Codec.STRING, "Time", "day").forGetter(Pin::time)
        ).apply(i, Pin::new));
    }

    public record Pins(List<Pin> all) {
        static final Codec<Pins> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(Pin.CODEC), "Stands", List.<Pin>of()).forGetter(Pins::all)
        ).apply(i, Pins::new));
    }

    public static final class Data extends WorldStore<Pins> {
        public static final String NAME = "primordia_scenes";
        public static final Kind<Pins, Data> KIND = WorldStore.kind(NAME, SaveFormats.SCENES, Pins.CODEC, () -> new Pins(List.of()), Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Pins p) {
            super(KIND, p);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    private static final ServerScoped<Map<String, Long>> played = ServerScoped.of(HashMap::new); // memory-only: the day each stand last played; after a restart it may play once more that day

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(SCENE_STAND_ITEM.get());
        });
        TownScenes.register();
    }

    private static String key(ServerLevel level, BlockPos pos) {
        return level.dimension().location() + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static Optional<BlockPos> pos(ServerLevel level, Pin p) {
        String[] s = p.key.split(" ");
        try {
            return s.length == 4 && s[0].equals(level.dimension().location().toString()) ? Optional.of(new BlockPos(Integer.parseInt(s[1]), Integer.parseInt(s[2]), Integer.parseInt(s[3]))) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    public static Optional<Pin> at(ServerLevel level, BlockPos pos) {
        String k = key(level, pos);
        return Data.get(level.getServer()).get().all().stream().filter(p -> p.key.equals(k)).findFirst();
    }

    private static void put(ServerLevel level, BlockPos pos, Optional<Pin> pin) {
        String k = key(level, pos);
        Data.get(level.getServer()).update(all -> {
            List<Pin> out = new java.util.ArrayList<>(all.all());
            out.removeIf(p -> p.key.equals(k));
            pin.ifPresent(out::add);
            return new Pins(List.copyOf(out));
        });
        played.get().remove(k);
    }

    /** The next scene, or the next hour, if the stand is on the player's own town's land and they may build there. */
    public static boolean set(ServerPlayer p, BlockPos pos, boolean hour) {
        ServerLevel level = p.serverLevel();
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID())
                .filter(x -> dev.primordia.neoforge.claim.Claims.ownerAt(p.server, level.dimension(), pos).filter(new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, x.id())::equals).isPresent());
        if (t.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.scene_stand.not_yours");
            return false;
        }
        if (!Roles.check(p, t.get(), TownRoles.Act.BUILD)) return false;
        List<String> ids = List.copyOf(new TreeSet<>(TownScenes.REGISTRY.all().entrySet().stream().filter(e -> e.getValue().staged()).map(java.util.Map.Entry::getKey).toList()));
        if (ids.isEmpty()) return false;
        Pin now = at(level, pos).orElse(null);
        String scene = now == null ? ids.get(0) : hour ? now.scene : ids.get((ids.indexOf(now.scene) + 1) % ids.size());
        String time = now == null ? HOURS.get(0) : hour ? HOURS.get((HOURS.indexOf(now.time) + 1) % HOURS.size()) : now.time;
        put(level, pos, Optional.of(new Pin(key(level, pos), t.get().id(), scene, time)));
        Notify.bar(p, Notify.Tone.HINT, "civ.scene_stand.set", name(scene), Component.translatable("primordia.ui.scene.time." + time), Optional.ofNullable(TownScenes.REGISTRY.all().get(scene)).map(s -> s.places().size()).orElse(0));
        return true;
    }

    /** A scene's name: a data pack's own scenes go by their id. */
    static Component name(String id) {
        return Component.translatableWithFallback("primordia.ui.scene." + id.substring(id.indexOf(':') + 1), id);
    }

    /** Plays what this town's stands have for this hour, those with a player near. */
    static void look(MinecraftServer server, ServerLevel level, UUID town) {
        String hour = Scenes.time(level.getDayTime());
        long day = WorldClock.day(server);
        for (Pin p : Data.get(server).get().all()) {
            if (!p.town.equals(town) || !p.time.equals(hour) || played.get().getOrDefault(p.key, -1L) == day) continue;
            Optional<BlockPos> at = pos(level, p);
            if (at.isEmpty() || !level.isLoaded(at.get()) || !level.hasNearbyAlivePlayer(at.get().getX(), at.get().getY(), at.get().getZ(), Scenes.NEAR)) continue;
            if (!level.getBlockState(at.get()).is(SCENE_STAND.get())) {
                put(level, at.get(), Optional.empty());
                continue;
            }
            Scene s = TownScenes.REGISTRY.all().get(p.scene);
            if (s != null && TownScenes.play(server, town, p.scene, at.get().south(CLEAR + 1))) played.get().put(p.key, day);
        }
    }

    /** The stand itself: a low board on two legs. */
    public static final class StandBlock extends Block {
        public static final MapCodec<StandBlock> CODEC = simpleCodec(StandBlock::new);
        private static final VoxelShape SHAPE = box(1, 0, 5, 15, 13, 11);

        public StandBlock(Properties props) {
            super(props);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return SHAPE;
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("block.primordia.scene_stand.tip").withStyle(ChatFormatting.GRAY));
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p) set(p, pos, p.isShiftKeyDown());
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
            if (!now.is(this) && level instanceof ServerLevel l && at(l, pos).isPresent()) put(l, pos, Optional.empty());
            super.onRemove(state, level, pos, now, moved);
        }
    }
}
