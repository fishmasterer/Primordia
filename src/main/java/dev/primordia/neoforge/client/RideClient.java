package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ship.RideRules;
import dev.primordia.core.voyage.ship.SpeedFeel;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionTransitionScreenEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

/**
 * Inside a ship on the client: what the server says the ship is doing ({@link VoyagePayloads.Ride}), smoothed; its engines,
 * the wind, rain and hits on its hull as they sound and feel in there; and the doors, which go dark for a moment instead
 * of showing a loading screen.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class RideClient {
    private RideClient() {}

    private static VoyagePayloads.Ride now;
    private static dev.primordia.core.voyage.ship.RideTrack track;
    /** Ticks since the last message, and since the last hit. */
    private static int age, hitAge = 1000;
    private static double jolt, speed, warp;
    private static Loop hum, wind;
    /** How long the engines have burned without a rest ({@link SpeedFeel#droned}). */
    private static int droned;
    private static RideRules.Lean leaned = RideRules.Lean.NONE, leans = RideRules.Lean.NONE;
    /** Holds the ship at a lean for a picture. */
    private static RideRules.Lean devLean;

    // ---- what the ship does -----------------------------------------------------------------------------------

    public static void ride(VoyagePayloads.Ride r) {
        RideRules.Place next = new RideRules.Place(r.x(), r.y(), r.z(), r.yaw());
        boolean same = now != null && track != null && now.dim().equals(r.dim());
        RideRules.Place to = same ? track.told() : next;
        double[] d = same ? new double[]{next.x() - to.x(), next.y() - to.y(), next.z() - to.z()} : new double[3];
        double far = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        if (same && far <= RideRules.JUMP) {
            track.tell(next);
            speed = far / Math.max(1, age);
        } else {
            if (now != null && now.warp() > 0) felt(0.6); // out of the fold
            track = new dev.primordia.core.voyage.ship.RideTrack(next);
            speed = 0;
        }
        now = r;
        age = 0;
        // At once, so that the first picture of someone who has just come in already has the day outside.
        if (Minecraft.getInstance().level instanceof net.minecraft.client.multiplayer.ClientLevel l && Interiors.is(l)) RideSky.dress(l);
        if (r.hit() > 0) {
            felt(RideRules.jolt(r.hit()));
            sound(PrimordiaSounds.SHIP_HIT.get(), 0.8f, 0.6f);
        }
    }

    private static VoyagePayloads.Charted charted;
    private static dev.primordia.core.voyage.ship.LarderShelf larder = dev.primordia.core.voyage.ship.LarderShelf.EMPTY;

    public static void larder(dev.primordia.core.voyage.ship.LarderShelf shelf) {
        larder = shelf;
    }

    /** What the Larder of the ship this player is inside shows on its door. */
    static dev.primordia.core.voyage.ship.LarderShelf larder() {
        return larder;
    }

    private static dev.primordia.core.voyage.ship.ShipBoards boards = dev.primordia.core.voyage.ship.ShipBoards.EMPTY;

    public static void boards(dev.primordia.core.voyage.ship.ShipBoards told) {
        boards = told;
    }

    /** What the room screens of the ship this player is inside show. */
    static dev.primordia.core.voyage.ship.ShipBoards boards() {
        return boards;
    }

    public static void charted(VoyagePayloads.Charted c) {
        charted = c;
    }

    /** The places a ship's consoles show while it is in this world. */
    static java.util.List<dev.primordia.core.voyage.ship.Places.Poi> places(ResourceLocation dim) {
        return charted != null && charted.dim().equals(dim) ? charted.places() : java.util.List.of();
    }

    private static void felt(double strength) {
        jolt = strength;
        hitAge = 0;
        CameraShake.start(strength);
    }

    /** What the ship round the player is doing, or null when they aren't inside one or nothing has been heard of it lately. */
    static VoyagePayloads.Ride now() {
        return now;
    }

    /** Where that ship is, this far into the tick. */
    static RideRules.Place place(float partial) {
        return track == null ? null : track.place(partial);
    }

    /** How that ship leans in this frame. */
    static RideRules.Lean lean() {
        if (devLean != null) return devLean;
        if (!PrimordiaConfig.get(PrimordiaClientConfig.SHIP_LEANS)) return RideRules.Lean.NONE;
        return leaned.toward(leans, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
    }

    /** How fast that ship goes, in blocks a second. */
    static double speed() {
        return speed * 20;
    }

    private static void leaning() {
        RideRules.Place a = track == null ? null : track.was(), b = track == null ? null : track.is();
        leaned = leans;
        boolean flies = a != null && now != null && !now.is(VoyagePayloads.Ride.GROUND);
        leans = leans.toward(!flies ? RideRules.Lean.NONE : RideRules.lean(Mth.wrapDegrees(b.yaw() - a.yaw()), b.y() - a.y(), Math.hypot(b.x() - a.x(), b.z() - a.z())), RideRules.LEAN);
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        forget();
        larder = dev.primordia.core.voyage.ship.LarderShelf.EMPTY;
        boards = dev.primordia.core.voyage.ship.ShipBoards.EMPTY;
        RideCrew.clear();
        RideOutside.forget();
        RideSky.undress();
        out = in = 0;
    }

    private static void forget() {
        now = null;
        track = null;
        speed = warp = 0;
        droned = 0;
        leaned = leans = RideRules.Lean.NONE;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !Interiors.is(mc.level)) {
            if (now != null) forget();
            RideCrew.clear();
            RideOutside.forget();
            RideSky.undress();
            return;
        }
        if (mc.isPaused()) return;
        RideSky.dress(mc.level);
        RideOutside.tick();
        hitAge++;
        if (now != null && ++age > RideRules.STALE) forget();
        if (track != null) track.tick();
        leaning();
        warp = now == null ? 0 : now.warping();
        droned = SpeedFeel.droned(droned, thrust() > 0.3);
        double shake = now == null ? 0 : RideRules.rumble(now.is(VoyagePayloads.Ride.BOOST), thrust(), warp);
        if (shake > 0 && mc.level.getGameTime() % 3 == 0) CameraShake.start(shake);
        boolean check = mc.level.getGameTime() % 10 == 0;
        if (hum == null || check && hum.over()) mc.getSoundManager().play(hum = new Loop(PrimordiaSounds.SHIP_HUM.get(),
                () -> now == null ? 0 : RideRules.hum(thrust()) * (warp > 0 ? 1 : SpeedFeel.heard(droned)), () -> now == null ? 0.55 : RideRules.pitch(thrust(), now.is(VoyagePayloads.Ride.BOOST), warp)));
        if (wind == null || check && wind.over()) mc.getSoundManager().play(wind = new Loop(PrimordiaSounds.SHIP_WIND.get(),
                () -> now == null ? 0 : RideRules.wind(speed * 20, !now.is(VoyagePayloads.Ride.SPACE)), () -> 0.8));
        if (now == null) return;
        RandomSource r = mc.level.random;
        if (now.rain() > 0.2 && mc.level.getGameTime() % 8 == 0) sound(PrimordiaSounds.SHIP_RAIN.get(), 0.16f * now.rain(), 0.5f + r.nextFloat() * 0.1f);
        if (now.thunder() > 0.5 && r.nextInt(400) == 0) sound(PrimordiaSounds.SHIP_THUNDER.get(), 0.35f, 0.5f + r.nextFloat() * 0.15f);
    }

    /** How hard the engines push, 0 to 1. */
    static double thrust() {
        return now == null || !now.is(VoyagePayloads.Ride.PILOT) ? 0 : Mth.clamp(0.2 + speed / Math.max(0.01, now.full()), 0, 1);
    }

    /** How much of the engines is heard now, for the log of the release pictures. */
    static double heardForShots() {
        return SpeedFeel.heard(droned);
    }

    private static void sound(SoundEvent s, float volume, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, volume));
    }

    /** A sound that goes on for as long as the player is inside, all round them. */
    private static final class Loop extends AbstractTickableSoundInstance {
        private final DoubleSupplier loud, high;

        Loop(SoundEvent s, DoubleSupplier loud, DoubleSupplier high) {
            super(s, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.loud = loud;
            this.high = high;
            looping = true;
            delay = 0;
            relative = true;
            attenuation = Attenuation.NONE;
            volume = 0.0001f; // a sound at volume 0 is never started
        }

        /** The game stops every sound as it changes worlds. */
        boolean over() {
            return isStopped() || !Minecraft.getInstance().getSoundManager().isActive(this);
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            if (!Interiors.is(Minecraft.getInstance().level)) {
                stop();
                return;
            }
            volume = Math.max(0.0001f, Mth.lerp(0.1f, volume, (float) loud.getAsDouble()));
            pitch = Mth.lerp(0.1f, pitch, (float) high.getAsDouble());
        }
    }

    // ---- the doors --------------------------------------------------------------------------------------------

    /** When the picture began to go dark, and when it began to clear, in milliseconds; 0 for neither. */
    private static long out, in;
    /** A door that never opened, should the server not answer. */
    private static final long LOST = 5000;

    public static void airlock(boolean shut) {
        long t = Util.getMillis();
        if (shut) {
            out = t;
            in = 0;
            sound(PrimordiaSounds.AIRLOCK_OUT.get(), 0.7f, 0.8f);
        } else if (!(Minecraft.getInstance().screen instanceof Dark)) clear();
    }

    private static void clear() {
        if (in != 0) return;
        in = Util.getMillis();
        sound(PrimordiaSounds.AIRLOCK_IN.get(), 0.7f, 0.8f);
    }

    private static double shade() {
        if (out == 0 && in == 0) return 0;
        long t = Util.getMillis();
        if (in == 0 && t - out > LOST) in = t;
        double k = RideRules.shade((t - out) / 50.0, in == 0 ? -1 : (t - in) / 50.0);
        if (in != 0 && k <= 0) out = in = 0;
        return k;
    }

    /** In place of the game's own loading screen, going in and coming out: nothing but the dark of the door. */
    private static final class Dark extends ReceivingLevelScreen {
        Dark(BooleanSupplier there, Reason why) {
            super(there, why);
        }

        @Override
        public void render(GuiGraphics g, int x, int y, float partial) {
            g.fill(0, 0, width, height, 0xFF000000);
        }

        @Override
        public void onClose() {
            super.onClose();
            in = 0;
            clear();
        }
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Setup {
        @SubscribeEvent
        public static void screens(RegisterDimensionTransitionScreenEvent e) {
            e.registerIncomingEffect(Interiors.KEY, Dark::new);
            e.registerOutgoingEffect(Interiors.KEY, Dark::new);
            e.registerConditionalEffect(Deep.KEY, Interiors.KEY, Dark::new); // the Deep has a screen of its own, for ships that fly there
        }

        @SubscribeEvent
        public static void sky(net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent e) {
            e.register(Interiors.KEY.location(), new RideSky());
        }

        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            e.registerAboveAll(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_door"), RideClient::draw);
        }
    }

    private static void draw(GuiGraphics g, DeltaTracker dt) {
        double lamps = Interiors.is(Minecraft.getInstance().level) && PrimordiaConfig.get(PrimordiaClientConfig.SCREEN_SHAKE)
                ? RideRules.dark(hitAge + dt.getGameTimeDeltaPartialTick(false), jolt) : 0;
        double k = Math.max(shade(), lamps);
        if (k > 0) g.fill(0, 0, g.guiWidth(), g.guiHeight(), (int) (255 * k) << 24);
    }

    // ---- for development screenshots (DevShots) ---------------------------------------------------------------

    static void devLean(RideRules.Lean l, double fast) {
        devLean = l;
        speed = fast;
    }

    /** Holds the picture this far into the dark of a door: ticks since it began, until {@link #airlock} clears it. */
    static void devDoor(int ticks) {
        out = Util.getMillis() - ticks * 50L;
        in = 0;
    }
}
