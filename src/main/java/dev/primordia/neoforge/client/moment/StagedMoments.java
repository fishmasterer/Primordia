package dev.primordia.neoforge.client.moment;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.Staged;
import dev.primordia.core.moment.View;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.client.ClientForms;
import dev.primordia.neoforge.client.ClientJournal;
import dev.primordia.neoforge.client.ClientState;
import dev.primordia.neoforge.client.GiveUpClient;
import dev.primordia.neoforge.client.editor.EditorScreen;
import dev.primordia.neoforge.client.ground.LivePlants;
import dev.primordia.neoforge.client.ground.MoteParticle;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tidepool.MicroSwimmer;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Creature stage's own staged moments ({@link Staged}): a new body, the first sight of a species, an alpha or an apex, a new
 * brain level, and the grey of lying downed. This client works out by itself when each begins. The first of a kind in a world is
 * shown in full, later ones for a second or so. None begins in a fight, but for the sight of an apex, which leaves the controls alone.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class StagedMoments {
    private StagedMoments() {}

    /** Ticks without a blow before one may begin, between two sightings, and that a new body may take to arrive once the editor is shut. */
    private static final int CALM = 100, APART = 300, ARRIVES = 60;
    /** How far off a species and an apex are met. */
    private static final double SEES = 24, SEES_APEX = 40;

    private static Genome before;
    private static int shut, level = -1, lastHurt = -CALM, lastMet = -APART;
    /** What was met this time, so the list in the settings isn't searched for every creature in sight. */
    private static final Set<String> met = new HashSet<>();
    private static double grey, wasGrey;
    private static boolean dulled;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        if (me == null || mc.level == null || mc.isPaused()) return;
        downed(mc);
        if (me.hurtTime > 0) lastHurt = me.tickCount;
        if (me.tickCount < lastHurt || me.tickCount < lastMet) { // a new life, or a new dimension, counts from nothing
            lastHurt = -CALM;
            lastMet = -APART;
        }
        newBody(mc, me);
        int now = DnaRewards.level(ClientState.lifetimeDna()), was = level;
        boolean free = !me.isSpectator() && !MomentPlayer.playing() && mc.screen == null && me.tickCount > CALM && !GiveUpClient.downed();
        if (me.tickCount < CALM || now < was) level = now; // what the server tells on joining isn't news
        else if (now > was && free && calm(mc, me)) {
            level = now;
            MomentPlayer.play(new Level(me, first("level")), 0);
        } else if (free && me.tickCount % 5 == 0) look(mc, me);
    }

    private static boolean calm(Minecraft mc, LocalPlayer me) {
        if (me.tickCount - lastHurt < CALM) return false;
        for (Entity e : mc.level.entitiesForRendering())
            if (e instanceof net.minecraft.world.entity.Mob m && m.isAggressive() && m.distanceToSqr(me) < 24 * 24) return false;
        return true;
    }

    // ---- what was seen --------------------------------------------------------------------------------------------

    /** Whether this is the first of a kind in this world, for this player; from now on it isn't. */
    private static boolean first(String what) {
        String entry = Staged.entry(world(), what);
        List<String> seen = List.copyOf(PrimordiaClientConfig.MOMENTS_SEEN.get()), now = Staged.with(seen, entry);
        if (now == seen) return false;
        PrimordiaClientConfig.MOMENTS_SEEN.set(now);
        PrimordiaClientConfig.MOMENTS_SEEN.save();
        return true;
    }

    private static String world() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() != null) return mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toString();
        return mc.getCurrentServer() == null ? "" : mc.getCurrentServer().ip;
    }

    private static boolean whole(boolean first) { return first && MomentPlayer.length() == Opening.Length.FULL; }

    // ---- a new body -----------------------------------------------------------------------------------------------

    private static void newBody(Minecraft mc, LocalPlayer me) {
        Genome body = ClientForms.self().map(f -> f.genome).orElse(null);
        if (mc.screen instanceof EditorScreen) {
            if (shut == 0) before = body;
            shut = ARRIVES;
            return;
        }
        if (shut == 0) return;
        shut--;
        if (body == null || before == null || same(body, before)) return;
        Genome old = before;
        shut = 0;
        if (mc.screen != null || MomentPlayer.playing() || me.isPassenger() || me.isSleeping() || !calm(mc, me)) return;
        MomentPlayer.play(new Body(me, old, first("body")), 0);
    }

    private static boolean same(Genome a, Genome b) {
        return a.parts().equals(b.parts()) && a.paint().equals(b.paint()) && a.segments().equals(b.segments()) && a.spineLength() == b.spineLength() && a.build().equals(b.build());
    }

    private static final class Body implements Moment {
        private final LocalPlayer me;
        private final Genome old;
        private final double far;
        private final boolean full;

        Body(LocalPlayer me, Genome old, boolean first) {
            this.me = me;
            this.old = old;
            double size = Math.max(me.getBbHeight(), me.getBbWidth()), want = 1.6 + size * 1.5, room = want;
            // The view goes round in front: it has to have room all the way.
            for (double t = 0; t <= Staged.Kind.BODY.full; t += 0.4) {
                Vec3 from = middle(1), to = from.add(way(t).scale(want));
                var hit = me.level().clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, me));
                if (hit.getType() != HitResult.Type.MISS) room = Math.min(room, hit.getLocation().distanceTo(from) - 0.25);
            }
            far = room;
            full = whole(first) && far > 0.8 + size * 0.8;
        }

        private Vec3 middle(float partial) { return me.getPosition(partial).add(0, me.getBbHeight() * 0.55, 0); }

        private Vec3 way(double t) {
            double a = Math.toRadians(me.yBodyRot + Staged.round(t));
            return new Vec3(-Math.sin(a), 0.28, Math.cos(a));
        }

        @Override
        public double length() { return Staged.length(Staged.Kind.BODY, full); }

        @Override
        public View view(double t, float partial) {
            if (!full) return null;
            Vec3 to = middle(partial), eye = to.add(way(t).scale(far * Staged.near(t)));
            double bars = Ease.soft(0, 0.4, t) * (1 - Ease.soft(length() - 0.4, length(), t));
            return View.at(new double[]{eye.x, eye.y, eye.z}, new double[]{to.x, to.y, to.z}, 55).outside().bars(bars).faded(0, 0.7 * (1 - Ease.out(0, 0.5, t)));
        }

        @Override
        public boolean holds() { return full; }

        @Override
        public void tick(double t) {
            int tick = (int) Math.round(t * 20);
            if (tick == 1) {
                MoteParticle.shed(me, old, full ? 46 : 24, true);
                me.playSound(PrimordiaSounds.REWARD_CHIME.get(), 0.7f, 0.9f);
            } else if (full && tick < 34 && tick % 3 == 0) MoteParticle.shed(me, old, 5, false);
        }

        @Override
        public boolean canSkip(double t) { return true; }

        @Override
        public void skip() { MomentPlayer.stop(); }

        @Override
        public boolean alive() { return me == Minecraft.getInstance().player && (!holds() || me.hurtTime == 0); }
    }

    // ---- who is met ----------------------------------------------------------------------------------------------

    /** The first creature the player looks at that they have not met, if there is one. */
    private static void look(Minecraft mc, LocalPlayer me) {
        if (me.tickCount - lastMet < APART || me.tickCount - lastHurt < CALM || FieldLevel.is(mc.level.dimension())) return;
        Vec3 eye = me.getEyePosition(), ahead = me.getViewVector(1);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof CreatureEntity c) || c instanceof MicroSwimmer || !c.isAlive() || c.isTame() || c.isDoorWidth() || c.genome().isEmpty()) continue;
            boolean apex = c.isApex(), alpha = c.isAlpha();
            String id = c.genome().get().id().toString(), what = (apex ? "apex " : alpha ? "alpha " : "species ") + id;
            if (met.contains(what)) continue;
            Vec3 to = c.getEyePosition().subtract(eye);
            double d = to.length();
            if (d > (apex ? SEES_APEX : SEES) || d < 1 || to.dot(ahead) < d * 0.9 || c.isInvisible() || !me.hasLineOfSight(c)) continue;
            if (!apex && !calm(mc, me)) return;
            met.add(what);
            if (!apex && !alpha && journalled(id) || !first(what)) continue;
            lastMet = me.tickCount;
            Staged.Kind kind = apex ? Staged.Kind.APEX : alpha ? Staged.Kind.ALPHA : Staged.Kind.MEETING;
            MomentPlayer.play(new Meeting(me, c, kind, first(kind.name())), 0);
            return;
        }
    }

    private static boolean journalled(String id) {
        return ClientJournal.latest().map(j -> j.species().stream().anyMatch(s -> s.id().equals(id) && s.firstMetDay() >= 0)).orElse(false);
    }

    /** The player's own view, left as it is: a moment with no view has nothing drawn over the screen. */
    private static View own() {
        Vec3 at = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return new View(at.x, at.y, at.z, 0, 0, 0, 0, 1, true, false, 0, 0, 0, 0);
    }

    private static final class Meeting implements Moment {
        private final LocalPlayer me;
        private final CreatureEntity who;
        private final Staged.Kind kind;
        private final boolean full, grand;
        private final String name;

        Meeting(LocalPlayer me, CreatureEntity who, Staged.Kind kind, boolean first) {
            this.me = me;
            this.who = who;
            this.kind = kind;
            full = whole(first);
            grand = kind != Staged.Kind.MEETING;
            name = grand ? who.getName().getString() : who.speciesName();
        }

        @Override
        public double length() { return Staged.length(kind, full); }

        @Override
        public View view(double t, float partial) {
            if (!full) return own(); // the name is still written
            double pull = Staged.pull(t, length());
            Vec3 eye = me.getEyePosition(partial), to = who.getPosition(partial).add(0, who.getBbHeight() * 0.7, 0);
            // place() goes from here to where the camera would be, so what is put here is how far it moves.
            Vec3 at = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().add(0, grand ? -0.7 * me.getEyeHeight() : 0, 0);
            double shake = grand ? 0.8 * Ease.soft(0.3, 0.5, t) * Staged.gusts(t - 0.3) : 0;
            return View.toward(new double[]{at.x, at.y, at.z}, new double[]{to.x - eye.x, to.y - eye.y, to.z - eye.z}, 0).own(1 - pull).bars(0).shaken(shake);
        }

        @Override
        public boolean holds() { return false; }

        @Override
        public boolean alive() { return who.isAlive() && !who.isRemoved(); }

        @Override
        public void tick(double t) {
            int tick = (int) Math.round(t * 20);
            if (!grand && tick == 5) me.playSound(PrimordiaSounds.REWARD_CHIME.get(), 0.35f, 1.5f);
            if (!grand) return;
            if (tick == 6 && who.activity() != Activity.REST) roar(who);
            if (full && tick >= 6) LivePlants.gust(who.position(), Staged.gust(t - 0.3), Staged.gusts(t - 0.3));
        }

        @Override
        public void overlay(GuiGraphics g, double t) {
            int w = g.guiWidth(), h = g.guiHeight();
            double k = Staged.shown(t, length());
            if (grand && full) edges(g, w, h, 0x000000, 0.75 * k);
            int a = (int) (255 * k);
            if (a < 8) return;
            Font font = Tidepool.font();
            String all = name, now = Staged.written(all, t, full);
            float big = grand ? 2 : 1.5f, top = h * (grand ? 0.3f : 0.2f); // below the bars of a great one
            int x = Math.round(-font.width(Tidepool.title(all)) / 2f);
            g.pose().pushPose();
            g.pose().translate(w / 2f, top, 0);
            g.pose().scale(big, big, 1);
            g.drawString(font, Tidepool.title(now), x + 1, 1, a << 24 | 0x0B1414, false);
            g.drawString(font, Tidepool.title(now), x, 0, a << 24 | (kind == Staged.Kind.APEX ? 0xFF9A7A : 0xFFE9C4), false);
            g.pose().popPose();
            if (grand) return;
            String line = Tidepool.tr("moment.new_species");
            g.drawString(font, line, (w - font.width(line)) / 2, Math.round(top - 15), a << 24 | 0x9FD8C6, true);
        }
    }

    /** The creature's own roar, for this player only. */
    private static void roar(CreatureEntity c) {
        for (Voice.Layer l : Voice.speak(Voices.profile(c), Voice.Utterance.ROAR, new java.util.SplittableRandom(c.getId()))) {
            SoundEvent s = Voices.sound(l.sound());
            if (s != null) c.level().playLocalSound(c.getX(), c.getY(), c.getZ(), s, SoundSource.HOSTILE, l.volume() * 1.5f, l.pitch(), false);
        }
    }

    // ---- a new brain level --------------------------------------------------------------------------------------

    private static final class Level implements Moment {
        private final LocalPlayer me;
        private final boolean full;

        Level(LocalPlayer me, boolean first) {
            this.me = me;
            full = whole(first);
        }

        @Override
        public double length() { return Staged.length(Staged.Kind.LEVEL, full); }

        @Override
        public View view(double t, float partial) {
            Minecraft mc = Minecraft.getInstance();
            Vec3 at = mc.gameRenderer.getMainCamera().getPosition();
            double k = Ease.soft(0, 1.4, t) * (1 - Ease.soft(length() - 1.2, length(), t)), flash = Ease.soft(1.1, 1.5, t) * (1 - Ease.soft(1.6, length(), t));
            // The player's own view, a little narrower: the light it brings is what shows.
            return new View(at.x, at.y, at.z, 0, 0, 0, full ? mc.options.fov().get() * (1 - 0.3 * k) : 0, full ? 0.5 : 1, true, false, 0, 0, 0, full ? 0.22 * flash : 0);
        }

        @Override
        public boolean holds() { return false; }

        @Override
        public void tick(double t) {
            if (t < (full ? 1.5 : 0.5)) MoteParticle.gather(me, full ? 4 : 2);
        }
    }

    // ---- lying downed --------------------------------------------------------------------------------------------

    /** The world goes grey and quiet while the player lies downed, and comes back with them. It leaves every control alone. */
    private static void downed(Minecraft mc) {
        boolean lies = GiveUpClient.downed() && MomentPlayer.length() != Opening.Length.OFF;
        wasGrey = grey;
        grey = Mth.clamp(grey + (lies ? 0.03 : -0.06), 0, 1);
        if (grey > 0 || dulled) {
            dulled = grey > 0;
            float own = mc.options.getSoundSourceVolume(SoundSource.MASTER);
            mc.getSoundManager().updateSourceVolume(SoundSource.MASTER, own * (float) (1 - 0.6 * grey));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void grey(RenderGuiEvent.Pre e) {
        double k = Mth.lerp(e.getPartialTick().getGameTimeDeltaPartialTick(false), wasGrey, grey);
        if (k < 0.01) return;
        GuiGraphics g = e.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight();
        g.fill(0, 0, w, h, (int) (130 * k) << 24 | 0x6A6E72);
        edges(g, w, h, 0x101214, 0.85 * k);
        g.flush();
    }

    /** Shade that comes in from the edges of the screen. */
    private static void edges(GuiGraphics g, int w, int h, int rgb, double k) {
        int dark = (int) (255 * Ease.clamp(k)) << 24 | rgb, deep = h * 2 / 5;
        g.fillGradient(0, 0, w, deep, dark, rgb);
        g.fillGradient(0, h - deep, w, h, rgb, dark);
        int steps = 24, wide = w / 5;
        for (int i = 0; i < steps; i++) {
            double far = 1 - (i + 0.5) / steps;
            int c = (int) (255 * Ease.clamp(k) * far * far) << 24 | rgb, x0 = wide * i / steps, x1 = wide * (i + 1) / steps;
            g.fill(x0, 0, x1, h, c);
            g.fill(w - x1, 0, w - x0, h, c);
        }
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        before = null;
        shut = 0;
        level = -1;
        lastHurt = -CALM;
        lastMet = -APART;
        met.clear();
        grey = wasGrey = 0;
        if (dulled) Minecraft.getInstance().getSoundManager().updateSourceVolume(SoundSource.MASTER, Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.MASTER));
        dulled = false;
    }
}
