package dev.primordia.neoforge.client;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** What every player looks like on this client: their creature body (if any), its rig and its animation. */
public final class ClientForms {
    private ClientForms() {}

    public static final class Form {
        public final Genome genome;
        public final boolean downed;
        /** The designs of the weapons it wears ({@code Design.codes}); "" for none. */
        public final String weapon;
        private Shown shown;
        private CreatureRig rig;
        private dev.primordia.core.anim.FightStyle.Kit kit;
        public final RigAnimator animator = new RigAnimator();
        private final UsesHands uses = new UsesHands();
        private boolean does;
        /** How practised it looks ({@link dev.primordia.core.skill.Bearing#pack}). */
        private int bearing;

        /** The marks that use has left on it ({@link dev.primordia.core.look.UseMarks#of}). */
        int marks() { return dev.primordia.core.look.UseMarks.of(bearing); }

        /** How the body fights with what it wears. */
        dev.primordia.core.anim.FightStyle.Kit kit() {
            if (kit == null) kit = dev.primordia.core.anim.FightStyle.of(genome, KIT_TIER, dev.primordia.core.weapon.Design.parseAll(weapon).stream().findFirst().map(dev.primordia.core.weapon.Design::family).orElse(null));
            return kit;
        }

        /** How many of its blows a player's body knows, by a troop's tier. */
        private static final int KIT_TIER = 4;

        Form(Genome genome, boolean downed, String weapon) {
            this.genome = genome;
            this.weapon = weapon;
            this.downed = downed;
        }

        /** How much bigger the body is drawn than its rig, to stand at the player's scaled height. */
        public float drawScale(Player player) {
            double height = rig().bodyHeight() + genome.maxRadius();
            float scale = (float) (player.getScale() * 1.8 / Math.max(0.2, height));
            return Math.abs(scale - 1) < 0.03 ? 1.0f : scale;
        }

        /** The body as it is drawn: with its weapon on. Only for drawing. */
        public Shown shown() {
            if (shown == null) shown = weapon.isEmpty() ? new Shown(genome, rig()) : Shown.of(genome, weapon);
            return shown;
        }

        private Shown without;
        private int lacks;

        /** The same without the parts that a mob's power has spent for now, a bit for each ({@link dev.primordia.core.companion.MobPower}). */
        Shown shown(int bare) {
            if (bare == 0) return shown();
            if (without != null && lacks == bare) return without;
            lacks = bare;
            java.util.Set<String> gone = new java.util.HashSet<>();
            for (var m : dev.primordia.core.companion.MobPower.values()) if ((bare & 1 << m.ordinal()) != 0) gone.add(m.part);
            return without = Shown.of(genome.withParts(genome.parts().stream().filter(x -> !gone.contains(dev.primordia.core.part.PartTiers.baseOf(x.partId()))).toList()), weapon);
        }

        public CreatureRig rig() {
            if (rig == null) rig = new CreatureRig(genome, PartDataLoader.INSTANCE);
            return rig;
        }
    }

    /** A body to draw and its bones. */
    public record Shown(Genome genome, CreatureRig rig) {
        private static final dev.primordia.core.part.PartLookup PARTS = dev.primordia.core.look.WeaponLook.with(PartDataLoader.INSTANCE);

        public static Shown of(Genome g, String weapon) {
            Genome with = dev.primordia.core.look.WeaponLook.on(g, dev.primordia.core.weapon.Design.parseAll(weapon), PartDataLoader.INSTANCE);
            return new Shown(with, new CreatureRig(with, PARTS));
        }
    }

    private static final Map<Integer, Form> forms = new HashMap<>();

    /** A body that nobody learns with. */
    public static void set(int entityId, Optional<Genome> genome, boolean downed, String weapon) {
        set(entityId, genome, downed, weapon, 0);
    }

    public static void set(int entityId, Optional<Genome> genome, boolean downed, String weapon, int bearing) {
        if (genome.isEmpty()) forms.remove(entityId);
        else {
            Form old = forms.get(entityId);
            if (old != null && old.genome.equals(genome.get()) && old.downed == downed && old.weapon.equals(weapon)) {
                old.bearing = bearing;
                return;
            }
            Form now = new Form(genome.get(), downed, weapon);
            now.bearing = bearing;
            forms.put(entityId, now);
        }
    }

    public static Optional<Form> get(Player p) {
        return Optional.ofNullable(forms.get(p.getId()));
    }

    /** The local player's own body, if they've hatched. */
    public static Optional<Form> self() {
        var mc = Minecraft.getInstance();
        return mc.player == null ? Optional.empty() : get(mc.player);
    }

    public static void clear() {
        forms.clear();
        curled.clear();
        talking.clear();
        SKIDDING.clear();
    }

    /** Players lying curled up to travel between Nests: entity id to the game time they get up. */
    private static final java.util.Map<Integer, Long> curled = new java.util.HashMap<>();

    static void curl(int player, int ticks) {
        var level = Minecraft.getInstance().level;
        if (level == null || ticks <= 0) curled.remove(player);
        else curled.put(player, level.getGameTime() + ticks);
    }

    private static boolean curledUp(Player p) { return curled.getOrDefault(p.getId(), 0L) > p.level().getGameTime(); }

    /** What a player's body says just now, and the game times it began and ends. */
    private record Talk(dev.primordia.core.anim.BodyTalk what, long from, long to) {}

    private static final java.util.Map<Integer, Talk> talking = new java.util.HashMap<>();

    static void talk(int player, dev.primordia.core.anim.BodyTalk what, int ticks) {
        var level = Minecraft.getInstance().level;
        if (level != null) talking.put(player, new Talk(what, level.getGameTime(), level.getGameTime() + ticks));
    }

    /** What a player's body says now. */
    public static dev.primordia.core.anim.BodyTalk talk(Player p) {
        Talk t = talking.get(p.getId());
        long now = p.level().getGameTime();
        return t == null || now >= t.to || now < t.from ? dev.primordia.core.anim.BodyTalk.NONE : t.what;
    }

    /** For how many ticks it has said that. */
    static int talkTicks(Player p) {
        Talk t = talking.get(p.getId());
        return t == null ? 0 : (int) Math.max(0, p.level().getGameTime() - t.from);
    }

    /**
     * The life-layer cues for a player's body: flinch when hurt, head down and chewing while eating food, lying down
     * in a bed or curled up to travel. Players never get self-driven idles (their head is theirs to point).
     */
    static RigAnimator.Cues cues(Player p, RigAnimator.Combat move, boolean does) {
        boolean eating = !does && p.isUsingItem() && p.getUseItem().get(net.minecraft.core.component.DataComponents.FOOD) != null
                || !does && grazes(p);
        return new RigAnimator.Cues(p.hurtTime, p.isSleeping() || curledUp(p) || MobPowerClient.lies(p) ? dev.primordia.core.anim.Activity.REST : dev.primordia.core.anim.Activity.NONE,
                eating, false, p.getHealth() / Math.max(1, p.getMaxHealth()), false, false, false, move == RigAnimator.Combat.NONE ? HandsClient.cue(p) : move);
    }

    /** The head goes down to the grass while the player holds the button. Only their own game knows that they do. */
    private static boolean grazes(Player p) {
        Minecraft mc = Minecraft.getInstance();
        return p == mc.player && mc.screen == null && mc.options.keyUse.isDown() && dev.primordia.neoforge.form.Grazes.looksAtFood(p);
    }

    /** The players who skid on water now, by entity id, so that the first touch splashes. */
    private static final java.util.Set<Integer> SKIDDING = new java.util.HashSet<>();

    /** On its wings a body points the way it goes, wherever the game would turn it, and its feet reach for ground that comes near. */
    private static void glide(Player p, RigAnimator a) {
        double dx = p.getX() - p.xo, dy = p.getY() - p.yo, dz = p.getZ() - p.zo;
        float to = Math.hypot(dx, dz) > 0.05 ? (float) Math.toDegrees(Math.atan2(-dx, dz)) : p.getYRot();
        p.yBodyRot = p.yBodyRotO + Mth.clamp(Mth.wrapDegrees(to - p.yBodyRotO) * 0.6f, -12, 12);
        boolean skids = WaterSkid.skids(p);
        a.ploughs(skids ? Math.hypot(dx, dz) : 0);
        if (skids) {
            if (!SKIDDING.contains(p.getId())) WaterSkid.splash(p, Math.hypot(dx, dz));
            SKIDDING.add(p.getId());
            WaterSkid.spray(p);
        } else SKIDDING.remove(p.getId());
        // On the water it stands on its feet, held out before it, with its wings spread.
        a.landing(skids || dy < 0 && !Double.isNaN(WaterSkid.surface(p.level(), p.getX() + dx * 6, p.getY(), p.getY() + Math.min(-2, dy * 7), p.getZ() + dz * 6)) || dy < 0 && !p.level().noCollision(p, p.getBoundingBox().expandTowards(dx * 6, Math.min(-2, dy * 7), dz * 6)));
    }

    /** On a ladder or a vine a body faces what it climbs. */
    private static void climb(Player p) {
        var at = p.getInBlockState();
        net.minecraft.core.Direction to = null;
        if (at.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)) to = at.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING).getOpposite();
        else if (at.getBlock() instanceof net.minecraft.world.level.block.VineBlock) {
            double least = 360;
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                double off = Math.abs(Mth.wrapDegrees(d.toYRot() - p.yBodyRotO));
                if (at.getValue(net.minecraft.world.level.block.VineBlock.getPropertyForFace(d)) && off < least) {
                    least = off;
                    to = d;
                }
            }
        }
        if (to != null) p.yBodyRot = p.yBodyRotO + Mth.clamp(Mth.wrapDegrees(to.toYRot() - p.yBodyRotO) * 0.4f, -30, 30);
    }

    /** Creative flight slower than this, blocks a tick, hovers on beating wings. */
    private static final double CRUISE = 0.2;

    /** Whether a player with wings flies ahead in creative: that looks like a glide. Only their own game knows that they fly. */
    private static boolean cruises(Player p) {
        double dx = p.getX() - p.xo, dz = p.getZ() - p.zo;
        var look = net.minecraft.world.phys.Vec3.directionFromRotation(0, p.getYRot());
        return p.getAbilities().flying && !p.isPassenger() && !p.isSpectator() && dx * look.x + dz * look.z > CRUISE
                && dev.primordia.neoforge.form.Forms.has(p, dev.primordia.core.companion.Abilities.GLIDE);
    }

    /** Advances every visible player's animation by one tick. */
    public static void tick() {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        for (var e : forms.entrySet()) {
            if (level.getEntity(e.getKey()) instanceof Player p) {
                Form f = e.getValue();
                f.animator.seed(p.getUUID().getMostSignificantBits() ^ p.getUUID().getLeastSignificantBits());
                Talk t = talking.get(p.getId());
                f.animator.talks(talk(p), t == null ? 0 : level.getGameTime() - t.from);
                boolean glides = dev.primordia.neoforge.form.Movement.isGliding(p) || cruises(p);
                if (glides) glide(p, f.animator);
                else SKIDDING.remove(p.getId());
                boolean climbs = p.onClimbable() && !p.onGround() && !p.isPassenger() && !p.getAbilities().flying;
                boolean scrambles = !climbs && !glides && ScrambleFeel.goesUp(p);
                f.animator.scrambles(scrambles);
                double slides = glides ? 0 : PounceFeel.slides(p);
                f.animator.slides(slides > 0);
                if (slides > 0) PounceFeel.dust(p);
                if (climbs) climb(p);
                f.animator.bears(f.bearing);
                var kit = HandsClient.kit(p, f);
                f.animator.fights(kit, kit != null, false, false);
                var staged = dev.primordia.neoforge.client.moment.GrantMoment.pose(p);
                f.animator.staged(staged != null ? staged : dev.primordia.neoforge.client.moment.ActMoment.pose(p));
                f.animator.holds(!p.getMainHandItem().isEmpty(), !p.getOffhandItem().isEmpty());
                var does = f.uses.now(p, f);
                f.does = does != null;
                f.animator.does(does);
                f.animator.dies(p.deathTime > 0 ? p.deathTime : -1, false); // its legs go and it tips onto its side, as any creature's
                var move = ApexMoveClient.borrow(p, f.animator);
                f.animator.tick(f.rig().plan(), f.genome.spineLength(), new RigAnimator.Move(
                        p.getX() - p.xo, p.getZ() - p.zo, p.getY() - p.yo, p.onGround() || p.getVehicle() instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v && v.walks(p), Mth.wrapDegrees(p.yBodyRot - p.yBodyRotO),
                        f.drawScale(p), p.isInWater(), p.isCrouching(), glides,
                        RigAnimator.Move.ahead(p.getX() - p.xo, p.getZ() - p.zo, p.yBodyRot), climbs || scrambles),
                        cues(p, move, f.does));
            }
        }
    }
}
