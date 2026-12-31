package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.neoforge.client.ground.PackSky;
import dev.primordia.core.voyage.ship.Lamps;
import dev.primordia.core.voyage.ship.RideRules;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.DimensionSpecialEffectsManager;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * What a ship's windows show: the sky of the place the ship is in, turned the way the ship points, so that it swings past
 * as the pilot turns. In the Deep that is the Deep's own sky ({@link DeepSky}); over a planet it is the game's, drawn for
 * that planet's colours, time and weather. The rooms' world on this client takes those on ({@link #dress}), as nobody in
 * it sees any other sky.
 */
final class RideSky extends DimensionSpecialEffects {
    /** Light in the rooms away from the lamps when it is dark outside, as a share of what it is by day. */
    private static final float NIGHT = 0.75f;
    /**
     * How the rooms' lamps light them: as if each were this much dimmer, over this little light everywhere, so that light lies in pools
     * under them, and at the ship's night dimmer by this much more. Only how it looks: to the game a lamp gives all its light still, and what players grow aboard goes on growing.
     */
    private static final float DIMMER = 3.5f, LATE = 1.8f, EVERYWHERE = 0.13f;

    /** The rooms' own look on this client while it wears another world's, and the colours it had. */
    private static net.minecraft.world.level.biome.BiomeSpecialEffects worn;
    private static int ownSky, ownFog;

    /** The game's own drawing is under way, called from here. */
    private boolean within;

    RideSky() {
        super(Float.NaN, false, SkyType.NORMAL, true, false);
    }

    private static VoyagePayloads.Ride over() {
        VoyagePayloads.Ride r = RideClient.now();
        return r == null || r.is(VoyagePayloads.Ride.SPACE) ? null : r;
    }

    /** How the ship's world draws its own sky. */
    private static DimensionSpecialEffects there(VoyagePayloads.Ride r) {
        return DimensionSpecialEffectsManager.getForType(r.look());
    }

    /** Gives the rooms' world on this client the time, weather and colours of the one the ship is in. */
    static void dress(ClientLevel level) {
        VoyagePayloads.Ride r = over();
        if (r != null) level.setDayTime(r.time());
        level.setRainLevel(r == null ? 0 : r.rain());
        level.setThunderLevel(r == null ? 0 : r.thunder());
        // By name: the biome at a fixed place is only known to those whose ship's rooms are near it.
        var look = level.registryAccess().registryOrThrow(Registries.BIOME).getOrThrow(ResourceKey.create(Registries.BIOME, Interiors.KEY.location())).getSpecialEffects();
        if (worn != look) {
            undress();
            worn = look;
            ownSky = look.skyColor;
            ownFog = look.fogColor;
        }
        look.skyColor = r == null ? 0 : r.sky();
        look.fogColor = r == null ? 0 : r.fog();
    }

    /** Puts the colours back that {@link #dress} changed. */
    static void undress() {
        if (worn == null) return;
        worn.skyColor = ownSky;
        worn.fogColor = ownFog;
        worn = null;
    }

    @Override
    public SkyType skyType() {
        VoyagePayloads.Ride r = over();
        return r == null ? super.skyType() : there(r).skyType();
    }

    @Override
    public float getCloudHeight() {
        VoyagePayloads.Ride r = over();
        return r == null ? Float.NaN : there(r).getCloudHeight();
    }

    @Override
    public float[] getSunriseColor(float time, float partial) {
        VoyagePayloads.Ride r = over();
        return r == null ? null : there(r).getSunriseColor(time, partial);
    }

    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 colour, float brightness) {
        VoyagePayloads.Ride r = over();
        return r == null ? Vec3.ZERO : there(r).getBrightnessDependentFogColor(colour, brightness);
    }

    @Override
    public boolean isFoggyAt(int x, int y) {
        return false;
    }

    /** From the ship's own way of pointing, and of leaning, to the world's. */
    private static Matrix4f turned(Matrix4f view, RideRules.Place at) {
        RideRules.Lean lean = RideClient.lean();
        return new Matrix4f(view).rotateZ((float) -lean.bank() * Mth.DEG_TO_RAD).rotateX((float) lean.nose() * Mth.DEG_TO_RAD).rotateY(at.yaw() * Mth.DEG_TO_RAD);
    }

    @Override
    public boolean renderSky(ClientLevel level, int ticks, float partial, Matrix4f view, Camera camera, Matrix4f projection, boolean foggy, Runnable setupFog) {
        if (within) return false;
        RideRules.Place at = RideClient.place(partial);
        if (at == null || over() == null) {
            Runnable draw = () -> {
                DeepSky.draw(at == null ? view : turned(view, at), at == null ? 0 : at.x(), at == null ? 0 : at.y(), at == null ? 0 : at.z(), (ticks + partial) / 20.0, 0);
                if (at != null && RideClient.now() != null) RideOutside.draw(level, turned(view, at), projection, at, partial, true);
            };
            if (PackSky.on()) PackSky.paint(PackSky.Over.ALL, draw);
            else draw.run();
            return true;
        }
        dress(level);
        within = true;
        try {
            // A world that draws its own sky does so here too.
            if (!there(over()).renderSky(level, ticks, partial, turned(view, at), camera, projection, foggy, setupFog))
                Minecraft.getInstance().levelRenderer.renderSky(turned(view, at), projection, partial, camera, foggy, setupFog);
        } finally {
            within = false;
        }
        Runnable outside = () -> RideOutside.draw(level, turned(view, at), projection, at, partial, false);
        if (PackSky.on()) PackSky.paint(PackSky.Over.CLOUDS, outside);
        else outside.run();
        return true;
    }

    @Override
    public boolean renderClouds(ClientLevel level, int ticks, float partial, PoseStack pose, double x, double y, double z, Matrix4f view, Matrix4f projection) {
        if (within) return false;
        RideRules.Place at = RideClient.place(partial);
        if (at == null || over() == null) return true;
        within = true;
        try {
            if (!there(over()).renderClouds(level, ticks, partial, pose, at.x(), at.y(), at.z(), turned(view, at), projection))
                Minecraft.getInstance().levelRenderer.renderClouds(pose, turned(view, at), projection, partial, at.x(), at.y(), at.z());
        } finally {
            within = false;
        }
        return true;
    }

    /** How much of a day it is outside, 0 to 1, from how dark the game has its sky. */
    static float day(float skyDarken) {
        return Mth.clamp((skyDarken - 0.2f) / 0.8f, 0, 1);
    }

    /** The colour of the light in a ship's rooms: also of rooms seen from outside through an open door ({@link DoorView}), which must look the same. */
    static void lamps(Vector3f colours, int block, float blockLight, long time, float day) {
        float share = Math.max(0, block - DIMMER - LATE * Lamps.night(time)) / 15, lit = Mth.lerp(EVERYWHERE, share / (4 - 3 * share), 1) * blockLight;
        colours.set(lit, lit * ((lit * 0.6f + 0.4f) * 0.6f + 0.4f), lit * (lit * lit * 0.6f + 0.4f)).add(0.05f, 0.05f, 0.05f).lerp(new Vector3f(0.75f), 0.04f);
        float dim = Mth.lerp(day, NIGHT, 1);
        colours.mul(Mth.lerp(block / 15f, dim, 1));
    }

    /** The rooms are lit by their lamps, and a little darker away from their lamps when there is no daylight outside. */
    @Override
    public void adjustLightmapColors(ClientLevel level, float partial, float skyDarken, float blockLight, float skyLight, int block, int sky, Vector3f colours) {
        if (sky > 0) return; // no sky is ever let in, so this is what shines of itself: lamps, words and screens
        VoyagePayloads.Ride r = over();
        lamps(colours, block, blockLight, level.getDayTime(), r == null ? 0 : day(level.getSkyDarken(partial)));
        // Red while a system is out, coming and going slowly: never a flash.
        if (RideClient.boards().out().isPresent()) {
            float red = 0.45f + 0.2f * Mth.sin((level.getGameTime() % 60 + partial) / 60f * Mth.TWO_PI);
            colours.mul(1, 1 - red, 1 - red);
        }
    }
}
