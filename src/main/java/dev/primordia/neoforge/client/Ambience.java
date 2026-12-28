package dev.primordia.neoforge.client;

import dev.primordia.core.voice.Places;
import dev.primordia.core.voice.Places.Bed;
import dev.primordia.core.voice.Places.Land;
import dev.primordia.core.voice.Places.Life;
import dev.primordia.core.voice.Places.Spot;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.Tags;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Plays the sound of where you are: {@link Places} says which beds and lives fit, this looks at the world, fades the beds
 * into each other and plays a far-off life now and then. Only the player's own game does any of it.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class Ambience {
    private Ambience() {}

    /** Ticks between looks at the world, and how much a bed's loudness may change in one tick (a full fade takes seven seconds). */
    private static final int LOOK = 10;
    private static final float FADE = 0.0022f;
    /** How far off a town's people are counted, and how far round the ground is measured, in blocks. */
    private static final int TOWN_RANGE = 32, ROUND = 16;

    private static final Map<Bed, Loop> PLAYING = new EnumMap<>(Bed.class);
    private static ClientLevel level;
    private static int age, lifeAt, turnAt;
    /** Whether the beds are in a spell of being heard, and the last life that was. */
    private static boolean heard;
    private static Life last;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) {
            PLAYING.values().forEach(Loop::end);
            PLAYING.clear();
            level = mc.level;
            age = 0;
            lifeAt = Places.LIFE_MIN;
            turnAt = 0;
            heard = false;
            last = null;
        }
        if (mc.level == null || mc.player == null || mc.isPaused() || age++ % LOOK != 0) return;
        Spot spot = spot(mc, mc.player);
        Map<Bed, Float> beds = Places.beds(spot);
        RandomSource r = mc.level.random;
        if (age >= turnAt) {
            heard = !heard;
            turnAt = age + (heard ? Mth.nextInt(r, Places.SPELL_MIN, Places.SPELL_MAX) : Mth.nextInt(r, Places.REST_MIN, Places.REST_MAX));
        }
        Map<Bed, Float> now = heard ? beds : Map.of();
        PLAYING.values().removeIf(l -> l.isStopped() || !mc.getSoundManager().isActive(l));
        float hush = (float) (1 - 0.85 * dev.primordia.neoforge.client.ground.LairPresence.near()); // the land falls silent near an apex
        PLAYING.forEach((bed, loop) -> loop.want = now.getOrDefault(bed, 0f) * hush);
        now.forEach((bed, loud) -> {
            if (PLAYING.containsKey(bed)) return;
            Loop loop = new Loop(event(bed.sound()), loud * hush);
            PLAYING.put(bed, loop);
            mc.getSoundManager().play(loop);
        });
        if (age >= lifeAt) {
            lifeAt = age + Mth.nextInt(r, Places.LIFE_MIN, Places.LIFE_MAX);
            if (hush > 0.6f) life(mc, mc.player, spot, beds, r);
        }
    }

    private static SoundEvent event(String path) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, path));
    }

    /** One sound from something unseen, somewhere round the player. */
    private static void life(Minecraft mc, LocalPlayer p, Spot spot, Map<Bed, Float> beds, RandomSource r) {
        List<Life> fit = new ArrayList<>();
        beds.keySet().forEach(b -> b.lives().stream().filter(l -> Places.lively(spot, b, l)).forEach(fit::add));
        Life life = Places.next(fit, last, new java.util.SplittableRandom(r.nextLong())).orElse(null);
        last = life; // a silent turn also lets the one before it be heard again
        if (life == null) return;
        double turn = r.nextDouble() * Math.PI * 2, far = Mth.lerp(r.nextDouble(), Places.LIFE_NEAR, Places.LIFE_FAR);
        mc.getSoundManager().play(new SimpleSoundInstance(event(life.sound()), SoundSource.AMBIENT, 0.3f + 0.2f * r.nextFloat(), 0.88f + 0.24f * r.nextFloat(),
                SoundInstance.createUnseededRandom(), p.getX() + Math.cos(turn) * far, p.getEyeY() + r.nextDouble() * 6 - 1, p.getZ() + Math.sin(turn) * far));
    }

    // ---- looking at the world ------------------------------------------------------------------------------------

    private static Spot spot(Minecraft mc, LocalPlayer p) {
        ClientLevel l = mc.level;
        BlockPos at = BlockPos.containing(p.getEyePosition());
        // A Spawnling has its own sound, and space and a ship's rooms have the ship's.
        Land land = !PrimordiaConfig.get(PrimordiaClientConfig.PLACE_SOUND) || PoolView.spawnling(mc) != null || Deep.is(l) || Interiors.is(l)
                ? Land.NONE : land(l.getBiome(at));
        if (land == Land.NONE) return new Spot(land, false, 1, 0, at.getY(), false, false, 0);
        float day = l.getTimeOfDay(1);
        boolean night = !l.dimensionType().hasFixedTime() && day > 0.27f && day < 0.73f;
        int settled = l.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(TOWN_RANGE, 12, TOWN_RANGE),
                o -> o instanceof AbstractVillager || o instanceof CreatureEntity c && c.isDoorWidth()).size();
        return new Spot(land, night, l.getBrightness(LightLayer.SKY, at) / 15.0, ground(l, at) - p.getEyeY(), p.getEyeY(), p.isUnderWater(), l.isRaining(), settled);
    }

    /** The lowest ground here and a little way off on each side, so a tall house isn't taken for a hill with a cave in it. */
    private static int ground(ClientLevel l, BlockPos at) {
        int low = l.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
        for (int[] d : new int[][]{{ROUND, 0}, {-ROUND, 0}, {0, ROUND}, {0, -ROUND}})
            if (l.hasChunkAt(at.offset(d[0], 0, d[1]))) low = Math.min(low, l.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX() + d[0], at.getZ() + d[1]));
        return low;
    }

    /** What a biome sounds like. One that already has a background loop of its own keeps it. */
    static Land land(Holder<Biome> b) {
        if (b.value().getAmbientLoop().isPresent()) return Land.NONE;
        var key = b.unwrapKey().orElse(null);
        if (key != null && key.location().getNamespace().equals(Primordia.MODID)) return Places.ownLand(key.location().getPath());
        if (b.is(Tags.Biomes.IS_OCEAN)) return Land.SEA;
        if (b.is(BiomeTags.IS_BEACH)) return Land.COAST;
        if (b.is(Tags.Biomes.IS_MUSHROOM)) return Land.SPORES;
        if (b.is(Tags.Biomes.IS_SNOWY) || b.is(Tags.Biomes.IS_ICY)) return Land.SNOW;
        if (b.is(Tags.Biomes.IS_SWAMP)) return Land.SWAMP;
        if (b.is(Tags.Biomes.IS_JUNGLE)) return Land.JUNGLE;
        if (b.is(Tags.Biomes.IS_DESERT) || b.is(Tags.Biomes.IS_BADLANDS)) return Land.DESERT;
        if (b.is(Tags.Biomes.IS_FOREST) || b.is(Tags.Biomes.IS_TAIGA)) return Land.FOREST;
        if (b.is(Tags.Biomes.IS_MOUNTAIN_PEAK)) return Land.HEIGHTS;
        return b.is(BiomeTags.IS_OVERWORLD) ? Land.MEADOW : Land.NONE;
    }

    /** One bed, all round the player, always moving towards the loudness wanted of it and gone once that is nothing. */
    private static final class Loop extends AbstractTickableSoundInstance {
        private float want;

        Loop(SoundEvent e, float want) {
            super(e, SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
            this.want = want;
            looping = true;
            delay = 0;
            pitch = 0.92f + 0.16f * random.nextFloat(); // a little different each spell
            volume = 0.0001f; // a sound at volume 0 is never started
            relative = true;
            attenuation = Attenuation.NONE;
        }

        void end() {
            stop();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            volume = Math.max(0.0001f, volume + Mth.clamp(want - volume, -FADE, FADE));
            if (want <= 0 && volume <= 0.001f) stop();
        }
    }
}
