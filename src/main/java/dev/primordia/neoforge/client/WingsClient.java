package dev.primordia.neoforge.client;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.SkidRules;
import dev.primordia.core.companion.WingRules;
import dev.primordia.core.wild.NetherRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.Movement;
import dev.primordia.neoforge.form.Wings;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Your own wings: flying them ({@link WingRules}), what the view and the wind do with your speed, and the three feathers that show the
 * wingbeats you have left. Jump in the air beats them, the way you look is the way you go, back brakes and sneak folds them.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class WingsClient {
    private WingsClient() {}

    /** How far the view leans into a turn and widens at full speed, degrees. */
    private static final double LEAN = 7, WIDER = 9;
    /** How much further off the view from outside stands while you glide: room for the wings. */
    private static final double FURTHER = 0.6;
    /** And higher, to look down on their backs; to the outside of a turn, so that you see into it. Blocks. */
    private static final double HIGHER = 1.1, OUTSIDE = 0.9;

    private static WingRules.Flight flight;
    /** Whether the feet are on water and the glide has become a skid ({@link SkidRules}). */
    private static boolean skid;
    /** What the game had left of the flight after the last tick: any difference is a push from something else. */
    private static Vec3 after = Vec3.ZERO;
    private static int left = WingRules.FLAPS, rested, aloft, gap, since = 99;
    private static double leftFrom = Double.NaN;
    private static boolean held;
    private static double lean, leanWas, rush, rushWas, out, outWas, shown, shownWas;
    private static Wind wind;

    /** Whether Jump in the air is the body's own wings' now, and not a jump pack's. */
    static boolean takesJump(Player p) {
        return Forms.has(p, Abilities.GLIDE) && (left > 0 || since < 3);
    }

    /** Every wingbeat is there again. */
    static void rested() { left = WingRules.FLAPS; }

    // ---- flying ------------------------------------------------------------------------------------------------

    /** Just after the keys or the stick are read and just before the body moves by them, so a wingbeat comes the moment Jump goes down. */
    @SubscribeEvent
    public static void fly(MovementInputUpdateEvent e) {
        if (!(e.getEntity() instanceof LocalPlayer p) || p != Minecraft.getInstance().player) return;
        boolean jump = e.getInput().jumping, pressed = jump && !held;
        held = jump;
        since = Math.min(99, since + 1);
        gap = Math.max(0, gap - 1);
        if (WallFeel.on()) { // Jump is for leaping off it
            leftFrom = p.getY();
            fold(p);
            return;
        }
        if (Wings.rests(p)) {
            leftFrom = p.getY();
            aloft = 0;
            if (left < WingRules.FLAPS && ++rested >= WingRules.REST_TICKS) {
                rested = 0;
                left++;
            }
            fold(p);
            return;
        }
        aloft++;
        rested = 0;
        if (Double.isNaN(leftFrom)) leftFrom = p.getY();
        if (!Wings.free(p) || Movement.localSiegeGround) {
            fold(p);
            return;
        }
        Vec3 v = p.getDeltaMovement();
        boolean switches = pressed && WingRules.switchesFlying(p.mayFly(), flight != null, p.jumpTriggerTime);
        if (pressed && flight != null) p.jumpTriggerTime = 0; // the game looks at it next
        boolean flap = pressed && !switches && aloft >= WingRules.AIR_TICKS && gap == 0 && left > 0 && !p.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
        if (flight == null) {
            boolean falls = v.y < -0.1 && p.getY() < leftFrom - WingRules.OPENS_BELOW;
            if (!flap && !falls && !Movement.updraft) return;
            flight = WingRules.Flight.open(p.getYRot(), v.x, v.y, v.z);
            Wings.SEEN.add(p.getId());
            if (!flap) {
                PacketDistributor.sendToServer(new Wings.Act(Wings.OPEN));
                p.playSound(SoundEvents.ARMOR_EQUIP_ELYTRA.value(), 0.35f, 1.1f);
            }
        } else if (v.equals(Vec3.ZERO)) flight = flight.stopped(0, true); // put back by the server, which is no push upwards
        else {
            Vec3 push = v.subtract(after);
            if (push.lengthSqr() > 1e-6) flight = flight.pushed(push.x, push.y, push.z);
        }
        Movement.updraft = false;
        WingRules.Wings w = new WingRules.Wings(Forms.abilityLevel(p, Abilities.GLIDE), NetherRules.glideSinkCut(Forms.abilityLevel(p, Abilities.HOLLOW_BONES)));
        if (flap) {
            flight = flight.flap(w);
            left--;
            gap = WingRules.FLAP_GAP;
            since = 0;
            beat(p);
            PacketDistributor.sendToServer(new Wings.Act(Wings.FLAP));
            p.playSound(PrimordiaSounds.WING_BEAT.get(), 0.7f, 1.06f - 0.05f * left);
        }
        boolean brake = e.getInput().forwardImpulse < -0.3f;
        if (flight.up() > 0.05) skid = false; // a wingbeat, a pack or a push takes it off the water
        if (skid) {
            flight = SkidRules.step(flight, p.getYRot(), brake, hold(p));
            if (SkidRules.over(flight)) { // its speed is spent: it sinks in and swims
                double dx = flight.dx(), dz = flight.dz();
                fold(p);
                p.setDeltaMovement(dx, -0.1, dz);
                return;
            }
        } else flight = WingRules.step(flight, p.getYRot(), -p.getXRot(), brake, w);
        p.setDeltaMovement(flight.dx(), onWater(p), flight.dz());
        p.resetFallDistance();
    }

    /** How fast it goes up or down this tick, with the water under it reckoned in: the glide meets it, or the skid goes on over it, or ends at a shore or a fall. */
    private static double onWater(LocalPlayer p) {
        double x = p.getX() + flight.dx(), z = p.getZ() + flight.dz(), y = p.getY();
        double top = WaterSkid.surface(p.level(), x, y + (skid ? 0.3 : 0), y + (skid ? -0.3 : flight.up() - SkidRules.OVER_WATER), z);
        if (!Double.isNaN(top)) {
            if (!skid) {
                if (!SkidRules.begins(flight)) return flight.up(); // straight in
                flight = SkidRules.touch(flight);
                skid = true;
            }
            return top + SkidRules.OVER_WATER - y;
        }
        if (!skid) return flight.up();
        skid = false;
        // Up onto a low shore, or on through the air where the water falls away.
        if (!p.level().noCollision(p, p.getBoundingBox().move(flight.dx(), 0, flight.dz()))) flight = new WingRules.Flight(flight.yaw(), flight.fore(), 0.22, 0);
        return flight.up();
    }

    private static double hold(LocalPlayer p) {
        return ClientForms.get(p).map(f -> SkidRules.hold(f.genome.spineLength() / (2 * f.genome.maxRadius()), Movement.drawnHeight(p))).orElse(1.0);
    }

    private static void fold(LocalPlayer p) {
        Movement.updraft = false;
        skid = false;
        if (flight == null) return;
        if (p.onGround()) for (int i = 0; i < 8; i++) // the air they came down on blows the dust away
            p.level().addParticle(ParticleTypes.POOF, p.getX(), p.getY() + 0.1, p.getZ(), 0.12 * Math.cos(i * Math.PI / 4), 0.01, 0.12 * Math.sin(i * Math.PI / 4));
        flight = null;
        Wings.SEEN.remove(p.getId());
        PacketDistributor.sendToServer(new Wings.Act(Wings.FOLD));
    }

    /** What the world did to the flight this tick, and what the view and the wind make of it. */
    @SubscribeEvent
    public static void moved(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof LocalPlayer p) || p != Minecraft.getInstance().player) return;
        leanWas = lean;
        rushWas = rush;
        shownWas = shown;
        outWas = out;
        double turn = 0, speed = 0;
        if (flight != null) {
            flight = Wings.met(p, flight);
            after = p.getDeltaMovement();
            turn = Mth.clamp(Mth.wrapDegrees(p.getYRot() - flight.yaw()) / 30, -1, 1);
            speed = flight.speed();
            if (wind == null || wind.isStopped()) Minecraft.getInstance().getSoundManager().play(wind = new Wind());
        }
        lean += (turn - lean) * 0.18;
        rush += (WingRules.rush(speed) - rush) * 0.2;
        out += ((flight != null ? 1 : 0) - out) * 0.1;
        shown += Mth.clamp((flight != null || left < WingRules.FLAPS ? 1 : 0) - shown, -0.06, 0.25);
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
        reset();
        Wings.SEEN.clear();
    }

    /** Another body and another world (a death, a portal): the server has let go of the old one's wings too. */
    @SubscribeEvent
    public static void cloned(ClientPlayerNetworkEvent.Clone e) {
        Wings.SEEN.remove(e.getOldPlayer().getId());
        reset();
    }

    private static void reset() {
        flight = null;
        skid = false;
        left = WingRules.FLAPS;
        leftFrom = Double.NaN;
        aloft = rested = gap = 0;
        lean = leanWas = rush = rushWas = out = outWas = shown = shownWas = 0;
        Movement.updraft = false;
    }

    // ---- what others' wings do -----------------------------------------------------------------------------------

    public static void told(Wings.Shown msg) {
        var level = Minecraft.getInstance().level;
        if (msg.what() == Wings.FOLD) Wings.SEEN.remove(msg.entity());
        else Wings.SEEN.add(msg.entity());
        if (msg.what() == Wings.FLAP && level != null && level.getEntity(msg.entity()) instanceof Player p) beat(p);
    }

    /** One wingbeat as it is seen: the stroke, and the air it throws down. */
    private static void beat(Player p) {
        ClientForms.get(p).ifPresent(f -> f.animator.flap());
        if (p != Minecraft.getInstance().player || !Minecraft.getInstance().options.getCameraType().isFirstPerson())
            p.level().addParticle(ParticleTypes.SMALL_GUST, p.getX(), p.getY() - 0.2, p.getZ(), 0, -0.1, 0);
    }

    // ---- the view and the wind -------------------------------------------------------------------------------------

    /** The view leans a little into a turn. */
    @SubscribeEvent
    public static void angles(ViewportEvent.ComputeCameraAngles e) {
        if (Math.abs(lean) + Math.abs(leanWas) < 1e-3 || !PrimordiaConfig.get(PrimordiaClientConfig.GLIDE_LEANS)) return;
        e.setRoll((float) (e.getRoll() + Mth.lerp(e.getPartialTick(), leanWas, lean) * LEAN));
    }

    @SubscribeEvent
    public static void distance(CalculateDetachedCameraDistanceEvent e) {
        if (out + outWas < 1e-2 || e.getCamera().getEntity() != Minecraft.getInstance().player) return;
        double k = Mth.lerp(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false), outWas, out);
        // The event comes with the camera still at the eyes: it moves up and aside first, then back from there as the game does it.
        var camera = e.getCamera();
        if (!e.isCameraFlipped()) {
            double aside = !PrimordiaConfig.get(PrimordiaClientConfig.GLIDE_LEANS) ? 0 : Mth.lerp(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false), leanWas, lean);
            Vec3 at = camera.getPosition(), to = at.add(new Vec3(camera.getUpVector()).scale(HIGHER * k)).add(new Vec3(camera.getLeftVector()).scale(OUTSIDE * aside * k));
            Player p = Minecraft.getInstance().player;
            var hit = p.level().clip(new ClipContext(at, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p));
            camera.setPosition(hit.getType() == HitResult.Type.MISS ? to : at.lerp(hit.getLocation(), 0.8));
        }
        e.setDistance((float) (e.getDistance() * (1 + FURTHER * k)));
    }

    /** It widens with speed, by the game's own FOV effects. */
    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov e) {
        if (!e.usedConfiguredFov() || rush + rushWas < 1e-3) return;
        e.setFOV(e.getFOV() + Mth.lerp(e.getPartialTick(), rushWas, rush) * WIDER * Minecraft.getInstance().options.fovEffectScale().get());
    }

    /** The wind past your ears: nothing in a slow glide, and a rush in a dive. */
    private static final class Wind extends AbstractTickableSoundInstance {
        Wind() {
            super(SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            looping = true;
            delay = 0;
            volume = 0.0001f; // a sound at volume 0 is never started
            relative = true;
            attenuation = Attenuation.NONE;
        }

        @Override
        public boolean canStartSilent() { return true; }

        @Override
        public void tick() {
            double want = flight == null ? 0 : 0.06 + 0.5 * rush * rush;
            volume += (float) ((want - volume) * 0.15);
            pitch = (float) (0.85 + 0.35 * rush);
            if (flight == null && volume < 0.005f) stop();
        }
    }

    // ---- the feathers ------------------------------------------------------------------------------------------------

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        /** Over the health and food rows, whatever their height, under the stamina bar. */
        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            e.registerAbove(VanillaGuiLayers.AIR_LEVEL, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "feathers"), WingsClient::feathers);
        }
    }

    private static final int FEATHER = 9, ROW = 12;

    /** One feather for each wingbeat left, shown only in the air and until they are all back. */
    private static void feathers(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        double k = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), shownWas, shown);
        if (k < 0.02 || mc.options.hideGui || mc.player == null || mc.player.isSpectator()) return;
        int above = Math.max(mc.gui.leftHeight, mc.gui.rightHeight);
        try (Fine f = Fine.open(g)) {
            double x = f.w / 2 - (FEATHER * WingRules.FLAPS - 1) / 2.0, y = f.h - (above + ROW - 4) / f.unit;
            f.alpha(Math.min(1, k * 1.2));
            for (int i = 0; i < WingRules.FLAPS; i++) f.sprite(i < left ? "feather" : "feather_off", x + i * FEATHER, y, 16, 20);
        }
        mc.gui.leftHeight = mc.gui.rightHeight = above + ROW;
    }

    /** For pictures: the wingbeats left and the speed, blocks a second. */
    static String devState() {
        return flight == null ? "folded, " + left : String.format(java.util.Locale.ROOT, "%.1f blocks/s, %+.2f up, %d left", flight.speed() * 20, flight.up() * 20, left);
    }
}
