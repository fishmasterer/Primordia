package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.contest.RingSide;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.MeshLod;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * Draws a creature as oriented boxes built from its genome and procedural pose (see {@link BodyMesher}): every
 * frame up close, once per tick at mid range, and from the species' shared keyframes far away (see
 * {@link MeshLod}). With hitboxes shown (F3+B) it also draws the rig as lines, for debugging gaits.
 */
public class CreatureRenderer extends EntityRenderer<CreatureEntity> {
    /** What bodies are drawn with: every part, and those only troops grow. */
    static final dev.primordia.core.part.PartLookup PARTS = dev.primordia.core.look.WeaponLook.with(dev.primordia.core.look.TroopParts.with(PartDataLoader.INSTANCE));

    /** A 16x16 near-white texture with light noise, tinted per box by the genome's paint. */
    public static final ResourceLocation SKIN = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/entity/creature_skin.png");
    /** Beyond this many blocks (times body scale), feet stop raycasting and assume flat ground. */
    static final double IK_DISTANCE = 32;
    static final int EYE_WHITE = 0xF2EFE6;
    /** Keeps a crowd's cost down: full detail for the nearest few only. */
    private static final dev.primordia.core.anim.DetailBudget BUDGET = new dev.primordia.core.anim.DetailBudget();

    /** A new frame begins. */
    static void frame() {
        BUDGET.frame();
        BodyQueue.frame();
    }

    public CreatureRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.5f;
    }

    /** None while bodies cast a shadow of their own shape ({@link dev.primordia.neoforge.client.ground.Grounding}). */
    @Override
    protected float getShadowRadius(CreatureEntity entity) {
        return dev.primordia.neoforge.client.ground.Grounding.shadows() ? 0 : super.getShadowRadius(entity);
    }

    /** A blow throws a troop back from its place for a moment. */
    @Override
    public net.minecraft.world.phys.Vec3 getRenderOffset(CreatureEntity entity, float partialTick) {
        return super.getRenderOffset(entity, partialTick).add(entity.shoved(partialTick)).add(ClearOfWalls.offset(entity, partialTick));
    }

    /** Red for as long as it is hurt, but never a troop on a battlefield: there the shove, the pause and the chips tell of a blow. */
    private static int overlay(CreatureEntity e, float pale) {
        boolean troop = e.squadMarks() != 0 && dev.primordia.neoforge.civ.field.FieldLevel.is(e.level().dimension());
        boolean red = !troop && (e.hurtTime > 0 || e.deathTime > 0 && !e.fallsDead());
        return net.minecraft.client.renderer.texture.OverlayTexture.pack(net.minecraft.client.renderer.texture.OverlayTexture.u(pale), net.minecraft.client.renderer.texture.OverlayTexture.v(red));
    }

    @Override
    public boolean shouldRender(CreatureEntity e, net.minecraft.client.renderer.culling.Frustum view, double x, double y, double z) {
        return !dev.primordia.neoforge.client.moment.GrantMoment.leavesOut(e) && !dev.primordia.neoforge.client.moment.CityMoment.leavesOut(e) && !dev.primordia.neoforge.client.moment.VoyageMoment.leavesOut(e) && !dev.primordia.neoforge.client.moment.EndingMoment.leavesOut(e) && super.shouldRender(e, view, x, y, z);
    }

    @Override
    public void render(CreatureEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight) {
        // A stalking creature (stealth) is hidden like any invisible mob; spectators still see it.
        var viewer = net.minecraft.client.Minecraft.getInstance().player;
        if (viewer != null && entity.isInvisibleTo(viewer) || CampView.without(entity)) return;
        packedLight = dev.primordia.neoforge.client.ground.LairPresence.light(entity, PoolMeetings.light(entity, packedLight));
        // Its name's plate is tested against nothing, so a body drawn after it would be over it: if bodies wait, the name waits behind them.
        int nameLight = packedLight;
        if (!dev.primordia.neoforge.client.moment.GrantMoment.actor(entity) && !dev.primordia.neoforge.client.moment.CityMoment.actor(entity) && !dev.primordia.neoforge.client.moment.VoyageMoment.actor(entity) && !dev.primordia.neoforge.client.moment.Ground.actor(entity) && !dev.primordia.neoforge.client.moment.EndingMoment.actor(entity)) BodyQueue.after(poseStack, buffers, stack -> super.render(entity, entityYaw, partialTick, stack, buffers, nameLight));
        TroopLooks.Look look = TroopLooks.of(entity);
        if (look == null || look.rig() == null) return;
        Genome genome = look.genome();
        CreatureRig rig = look.rig();

        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        double stepOffset = entity.stepOffset(partialTick);
        var clear = ClearOfWalls.offset(entity, partialTick); // its feet, shadow and light go where the body is drawn
        double x = Mth.lerp(partialTick, entity.xo, entity.getX()) + clear.x;
        double y = Mth.lerp(partialTick, entity.yo, entity.getY()) + stepOffset;
        double z = Mth.lerp(partialTick, entity.zo, entity.getZ()) + clear.z;

        long key = look.key();
        CreatureMeshes.Species species = key != 0 ? CreatureMeshes.get(key, genome, rig, look.body()) : null;
        int gone = entity.isApex() && key != 0 ? (int) (entity.faded(partialTick) * RemainsClient.STEPS) : 0;
        if (gone > 0) { // the colour goes out of it, down to what its Remains have
            genome = RemainsClient.grey(key, genome, gone);
            species = null;
        }
        // Wholly behind walls, and with nothing that lights the ground about it: its body is left out, and what is over its head is drawn.
        boolean unseen = BodySight.hides(entity, entityRenderDispatcher.camera.getPosition(), buffers)
                && !lights(species != null ? species.look() : dev.primordia.neoforge.client.look.CreatureLooks.get(genome, rig));
        float rug = unseen ? 0 : LivedIn.rug(entity, partialTick, poseStack, buffers, packedLight);
        poseStack.pushPose();
        if (rug > 0) poseStack.translate(0, rug, 0);
        VehicleFeel.sit(entity, poseStack, partialTick);
        if (!unseen) renderBody(entity, genome, rig, species, entity.lodCache(), entity.liesStill(), entity.motion(partialTick), stepOffset, entity.bodyPitch(partialTick), bodyYaw,
                entity.isDowned() && !entity.fallsDead(), entity.getScale() * entity.getAgeScale() * (float) look.body().size(), x, y, z, entityRenderDispatcher.camera.getPosition(), entityRenderDispatcher.shouldRenderHitBoxes(),
                poseStack, buffers, packedLight, overlay(entity, entity.paleness(partialTick)));
        poseStack.popPose();
        if (entity.rapport() >= 0 && ClientState.hud.impressId() != entity.getId() && entity.talk() == dev.primordia.core.anim.BodyTalk.NONE && !entity.wishIcon().isEmpty()) {
            int light = packedLight;
            BodyQueue.after(poseStack, buffers, stack -> renderWish(entity, stack, buffers, light));
        }
    }

    /** Whether a body has parts that glow, and so light the ground about it where the body itself can't be seen. */
    private static boolean lights(@javax.annotation.Nullable dev.primordia.neoforge.client.look.CreatureLooks.Entry look) {
        return look != null && look.glow() != null;
    }

    /**
     * The name over a creature you point at, in the mod's own look (tribe playtest, Dec 2026: "better design for
     * hovering names"): the body face on a dark plate with a coloured rule under it, in place of vanilla's grey box.
     * The colour says whose it is: teal for yours, sand for another's companion or kin, coral for a rival tribe's, cream for the wild,
     * red when downed, and a colosseum's fighter has its side's colour, with an arrow over the player's own. A hurt creature shows its health as a thin bar under the rule.
     */
    @Override
    protected boolean shouldShowName(CreatureEntity e) {
        if (LookCard.names(e)) return false; // its label is over its head already
        if (Befriending.shows()) return false; // the picture on top tells you of the one you are befriending, and the others keep out of it
        return super.shouldShowName(e) || FriendTags.job(e) != null && net.minecraft.client.Minecraft.renderNames() && !e.isVehicle();
    }

    @Override
    protected void renderNameTag(CreatureEntity e, net.minecraft.network.chat.Component name, PoseStack pose, MultiBufferSource buffers,
                                 int light, float partialTick) {
        if (!net.neoforged.neoforge.client.ClientHooks.isNameplateInRenderDistance(e, entityRenderDispatcher.distanceToSqr(e))) return;
        var at = e.getAttachments().getNullable(net.minecraft.world.entity.EntityAttachment.NAME_TAG, 0, e.getViewYRot(partialTick));
        if (at == null) return;
        var viewer = net.minecraft.client.Minecraft.getInstance().player;
        boolean mine = viewer != null && e.isTame() && viewer.getUUID().equals(e.getOwnerUUID());
        var belongs = e.belonging();
        RingSide side = e.ringSide();
        int ink = e.isDowned() ? dev.primordia.neoforge.client.ui.Tidepool.BAD_LIGHT : side != RingSide.NONE ? 0xFF000000 | side.rgb : mine ? dev.primordia.neoforge.client.ui.Tidepool.DNA
                : belongs == dev.primordia.core.tribe.Belonging.RIVAL ? dev.primordia.neoforge.client.ui.Tidepool.ATTACK
                : e.isTame() || belongs == dev.primordia.core.tribe.Belonging.KIN ? dev.primordia.neoforge.client.ui.Tidepool.SAND
                : dev.primordia.neoforge.client.ui.Tidepool.TEXT;
        var font = dev.primordia.neoforge.client.ui.Tidepool.font();
        String text = name.getString();
        // A friend of the town has a heart before its name and its job's medal after it.
        String job = FriendTags.job(e);
        int left = job == null ? 0 : FriendTags.HEART + 2, right = job == null || job.isEmpty() ? 0 : FriendTags.MEDAL - 1;
        int w = font.width(text) + left + right, half = w / 2 + 4;
        float frac = e.getMaxHealth() <= 0 ? 1 : Mth.clamp(e.getHealth() / e.getMaxHealth(), 0, 1);
        boolean hurt = e.isDowned() || frac < 0.999f;
        boolean seeThrough = !e.isDiscrete();
        pose.pushPose();
        pose.translate(at.x, at.y + (e.armyFlag() > 0 ? dev.primordia.core.anim.ArmyFlag.POLE + 0.7 : 0.5), at.z); // over a flag, whose pole would cut it in two
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        pose.scale(0.025f, -0.025f, 0.025f);
        org.joml.Matrix4f m = pose.last().pose();
        var plate = buffers.getBuffer(seeThrough ? net.minecraft.client.renderer.RenderType.textBackgroundSeeThrough()
                : net.minecraft.client.renderer.RenderType.textBackground());
        plate(plate, m, -half, -3, half, 10, 0x9C0B1216, light);
        plate(plate, m, -half, 10, half, 11, (ink & 0xFFFFFF) | 0xD0000000, light);
        if (hurt) {
            plate(plate, m, -half, 11, half, 14, 0xC00B1216, light);
            int fill = Math.round((2 * half - 2) * (e.isDowned() ? 0 : frac));
            int bar = frac < 0.34f ? dev.primordia.neoforge.client.ui.Tidepool.BAD : dev.primordia.neoforge.client.ui.Tidepool.GOOD;
            if (fill > 0) plate(plate, m, -half + 1, 12, -half + 1 + fill, 13, (bar & 0xFFFFFF) | 0xE0000000, light);
        }
        if (side.ours()) for (int i = 0; i < 6; i++) plate(plate, m, i - 6, 2 * i - 17, 6 - i, 2 * i - 15, ink, light);
        float x = -w / 2f + left;
        if (seeThrough) font.drawInBatch(text, x, 0, (ink & 0xFFFFFF) | 0x30000000, false, m, buffers, net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH, 0, light);
        font.drawInBatch(text, x, 0, ink, false, m, buffers, net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, light);
        if (job != null) FriendTags.draw(m, buffers, job, -w / 2f, half, light);
        pose.popPose();
    }

    /** One flat quad of a name plate, just behind its text. */
    private static void plate(com.mojang.blaze3d.vertex.VertexConsumer vc, org.joml.Matrix4f m, float x0, float y0, float x1, float y1, int argb, int light) {
        vc.addVertex(m, x0, y1, 0.01f).setColor(argb).setLight(light);
        vc.addVertex(m, x1, y1, 0.01f).setColor(argb).setLight(light);
        vc.addVertex(m, x1, y0, 0.01f).setColor(argb).setLight(light);
        vc.addVertex(m, x0, y0, 0.01f).setColor(argb).setLight(light);
    }

    /**
     * Draws a creature body at the pose stack's origin. Shared by creature entities and by players who play as
     * their creature.
     */
    /** The marks of use on a body: only players, who learn by doing, have any. */
    private static int marks(net.minecraft.world.entity.Entity entity) {
        return entity instanceof net.minecraft.world.entity.player.Player p ? ClientForms.get(p).map(ClientForms.Form::marks).orElse(0) : 0;
    }

    /** The ground feet stand on while {@link #renderStill} or {@link #renderOn} draws, not the world's own; or null. */
    private static CreatureRig.GroundHeight given;
    private static final CreatureRig.Motion STANDING = new CreatureRig.Motion(0, 0, 0, 0);

    /**
     * A body standing still on flat ground, for displays (a Species Card in an item frame or on an armour stand): built
     * once per detail tier into {@code cache}, never fitted to the blocks around it.
     */
    public static void renderStill(net.minecraft.world.entity.Entity entity, Genome genome, CreatureRig rig, MeshLod.TickCache cache,
                                   float bodyYaw, float scale, PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        given = CreatureRig.FLAT;
        try {
            renderBody(entity, genome, rig, null, cache, true, STANDING, 0, 0, bodyYaw, false, scale,
                    entity.getX(), entity.getY(), entity.getZ(), net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(),
                    false, poseStack, buffers, packedLight, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
        } finally {
            given = null;
        }
    }

    /** A body on ground the caller knows, in the body's own size and place: a staged moment's giant crosses a lake that only its own picture has frozen. */
    public static void renderOn(CreatureRig.GroundHeight ground, net.minecraft.world.entity.Entity entity, Genome genome, CreatureRig rig, CreatureRig.Motion motion, double pitch, float bodyYaw, float scale,
                                    PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        given = ground;
        try {
            renderBody(entity, genome, rig, motion, 0, pitch, bodyYaw, false, scale, entity.getX(), entity.getY(), entity.getZ(),
                    net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), false, poseStack, buffers, packedLight, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
        } finally {
            given = null;
        }
    }

    /** Whatever {@code draws} draws stands on flat ground, where a picture has a floor that is not in the world. */
    static void onFlat(Runnable draws) {
        given = CreatureRig.FLAT;
        try {
            draws.run();
        } finally {
            given = null;
        }
    }

    public static void renderBody(net.minecraft.world.entity.Entity entity, Genome genome, CreatureRig rig, CreatureRig.Motion motion,
                                  double stepOffset, double pitch, float bodyYaw, boolean downed, float scale, double x, double y, double z,
                                  net.minecraft.world.phys.Vec3 camera, boolean hitboxes,
                                  PoseStack poseStack, MultiBufferSource buffers, int packedLight, int overlay) {
        renderBody(entity, genome, rig, null, null, motion, stepOffset, pitch, bodyYaw, downed, scale, x, y, z, camera, hitboxes,
                poseStack, buffers, packedLight, overlay);
    }

    /**
     * @param species the design's shared caches, or null (players' bodies): then the body is always built fresh
     * @param cache   this creature's mid-distance mesh, or null to rebuild every frame
     */
    public static void renderBody(net.minecraft.world.entity.Entity entity, Genome genome, CreatureRig rig,
                                  CreatureMeshes.Species species, MeshLod.TickCache cache, CreatureRig.Motion motion,
                                  double stepOffset, double pitch, float bodyYaw, boolean downed, float scale, double x, double y, double z,
                                  net.minecraft.world.phys.Vec3 camera, boolean hitboxes,
                                  PoseStack poseStack, MultiBufferSource buffers, int packedLight, int overlay) {
        renderBody(entity, genome, rig, species, cache, false, motion, stepOffset, pitch, bodyYaw, downed, scale, x, y, z, camera, hitboxes,
                poseStack, buffers, packedLight, overlay);
    }

    /**
     * As above. {@code still}: the body never moves (Remains), so its mesh is built once per detail tier and kept in
     * {@code cache} instead of being rebuilt every frame.
     *
     * <p>A body among the world's own is not drawn here and now but kept for {@link #flush} ({@link Body}); any other is drawn at once.
     */
    public static void renderBody(net.minecraft.world.entity.Entity entity, Genome genome, CreatureRig rig,
                                  CreatureMeshes.Species species, MeshLod.TickCache cache, boolean still, CreatureRig.Motion motion,
                                  double stepOffset, double pitch, float bodyYaw, boolean downed, float scale, double x, double y, double z,
                                  net.minecraft.world.phys.Vec3 camera, boolean hitboxes,
                                  PoseStack poseStack, MultiBufferSource buffers, int packedLight, int overlay) {
        Body b = new Body(entity, genome, rig, species, cache, still, motion, stepOffset, pitch, bodyYaw, downed, scale, x, y, z, camera, hitboxes, buffers, packedLight, overlay);
        if (BodyQueue.takes(b)) {
            // The stack goes on to the next body: this one keeps where it stood.
            PoseStack own = new PoseStack();
            own.mulPose(poseStack.last().pose());
            own.last().normal().set(poseStack.last().normal());
            b.stack = own;
            BodyQueue.add(b);
            return;
        }
        if (b.posed == null) b.posed = b.build();
        b.stack = poseStack;
        poseStack.pushPose();
        b.place();
        b.items();
        b.plain();
        b.skinned();
        b.glow();
        b.rest();
        poseStack.popPose();
    }

    /**
     * One body on its way to the screen, in the steps {@link #renderBody} always took: what is known as it comes ({@code new}), its boxes
     * ({@link #build}, the only step that may run off the game's thread), where it stands ({@link #place}), and then what is drawn of it.
     * Drawn at once, the steps follow each other. Kept for {@link BodyQueue}, each step is taken for every body before the next, so that
     * boxes drawn alike go to the graphics card together. Nothing that is drawn hides or shows through another by the order it came in:
     * all of it is tested against depth.
     */
    static final class Body {
        final net.minecraft.world.entity.Entity entity;
        final Genome genome;
        final CreatureRig rig;
        final CreatureMeshes.Species species;
        final MeshLod.TickCache cache;
        final boolean still, downed, hitboxes;
        CreatureRig.Motion motion;
        double stepOffset, pitch, attack;
        float bodyYaw, scale;
        final double x, y, z;
        final net.minecraft.world.phys.Vec3 camera;
        final MultiBufferSource buffers;
        final int packedLight, overlay;
        final MeshLod.Tier tier;
        final float pt;
        final dev.primordia.core.anim.Seated.Sitting seated;
        /** Where its seat is from where it stands, and how far the seat's front edge is from its middle, in blocks. */
        private net.minecraft.world.phys.Vec3 seat;
        private double edge;
        final dev.primordia.neoforge.client.look.CreatureLooks.Entry look;
        /** The ground a caller gave ({@link #renderStill}, {@link #renderOn}), as it was when this body came. */
        final CreatureRig.GroundHeight given;
        final boolean near;
        /** Its face, for a pose that has to be built: read from the entity on the game's thread. */
        final dev.primordia.core.look.FaceInput face;
        MeshLod.Posed posed;
        PoseStack stack;
        // From place() on.
        CreatureRig.Pose pose;
        List<OrientedBox> boxes;
        PoseStack.Pose last;
        dev.primordia.neoforge.client.ground.Grounding.Wear wear;
        int tint, glowing;

        Body(net.minecraft.world.entity.Entity entity, Genome genome, CreatureRig rig, CreatureMeshes.Species species, MeshLod.TickCache cache, boolean still,
             CreatureRig.Motion motion, double stepOffset, double pitch, float bodyYaw, boolean downed, float scale, double x, double y, double z,
             net.minecraft.world.phys.Vec3 camera, boolean hitboxes, MultiBufferSource buffers, int packedLight, int overlay) {
            this.entity = entity;
            this.genome = genome;
            this.rig = rig;
            this.species = species;
            this.cache = cache;
            this.still = still;
            this.downed = downed;
            this.hitboxes = hitboxes;
            this.x = x;
            this.y = y;
            this.z = z;
            this.camera = camera;
            this.buffers = buffers;
            this.packedLight = packedLight;
            this.overlay = overlay;
            this.given = CreatureRenderer.given;
            double distSq = camera.distanceToSqr(x, y, z); // where it is drawn: a page's stand-in for a creature is itself somewhere else
            MeshLod.Tier tier = species != null ? BUDGET.tier(distSq, scale) : MeshLod.tier(distSq, scale);
            pt = net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
            seated = VehicleFeel.seated(entity, rig, motion, scale, genome, pt);
            if (seated != null) { // whatever it was doing on its feet, it sits
                motion = dev.primordia.core.anim.Seated.still(motion, VehicleFeel.ride(entity, pt));
                scale *= (float) seated.size();
                stepOffset = pitch = 0;
                bodyYaw = VehicleFeel.faces(entity, pt);
                seat = VehicleFeel.seat(entity);
                edge = VehicleFeel.edge(entity);
            }
            if ((species == null || seated != null) && tier == MeshLod.Tier.KEYFRAME) tier = MeshLod.Tier.REDUCED;
            if (!downed) bodyYaw += (float) CreatureRig.spin(motion); // a troop that whirls round with its club, or turns its flank
            double attack = entity instanceof net.minecraft.world.entity.LivingEntity l ? l.getAttackAnim(pt) : 0;
            look = species != null ? species.look() : dev.primordia.neoforge.client.look.CreatureLooks.get(genome, rig, marks(entity));
            MeshLod.Posed posed = null;
            if (tier == MeshLod.Tier.KEYFRAME) {
                posed = species.keyframes.get(motion);
                attack = 0;
            } else if (still && cache != null) {
                posed = cache.still(tier);
            } else if (tier == MeshLod.Tier.REDUCED && cache != null) {
                posed = cache.get(entity.tickCount);
            }
            if (tier != MeshLod.Tier.KEYFRAME && entity instanceof net.minecraft.world.entity.LivingEntity l) motion = HeldItems.closed(motion, l, l instanceof CreatureEntity c && dev.primordia.core.look.KinWear.SCULPTED.contains(toolShown(c)));
            this.tier = tier;
            this.motion = motion;
            this.stepOffset = stepOffset;
            this.pitch = pitch;
            this.bodyYaw = bodyYaw;
            this.scale = scale;
            this.attack = attack * (1 - Math.max(0, Math.min(1, motion.life().fight(dev.primordia.core.anim.FightPose.Ch.OWN)))); // it has a motion of its own for that
            this.posed = posed;
            // Feet follow the ground at any body size: the raycasts work in world blocks and convert to rig units.
            near = posed == null && given == null && distSq < IK_DISTANCE * IK_DISTANCE * Math.max(1, scale) * Math.max(1, scale);
            face = posed != null ? null : CreatureRenderer.face(entity, bodyYaw - (downed ? 0 : (float) CreatureRig.spin(motion)), downed || entity instanceof net.minecraft.world.entity.LivingEntity l && l.isDeadOrDying() && !(l instanceof CreatureEntity c && c.fallsDead()))
                    .watching(near && entity.isAlive() ? seenFrom(x, y, z, bodyYaw, scale) : null);
        }

        /**
         * Its boxes in the pose it has now. Reads only: the body's design, which nothing changes once it is made, and, under a near body's
         * feet, the blocks of the world. So several may be built at once while the game's own thread waits for them and changes nothing.
         */
        MeshLod.Posed build() {
            CreatureRig.GroundHeight ground = near ? new LevelGround(entity, x, y, z, bodyYaw, scale) : given != null ? given : CreatureRig.FLAT;
            CreatureRig.Pose p = seated != null ? seated.pose() : rig.pose(motion, ground, look == null ? 0 : look.lift());
            BodyMesher.Built built = BodyMesher.built(genome, PARTS, rig, p, motion, attack, look.look(), face);
            MeshLod.Posed out = MeshLod.posed(p, built.boxes(), built.mesh() != null ? built.mesh().bodyBoxes() : -1, tier != MeshLod.Tier.FULL);
            return built.mesh() == null ? out : out.with(dev.primordia.core.look.Grasp.of(genome, PARTS, rig, p, motion, attack, look.look(), built.mesh())).wearing(built.mesh().wear());
        }

        /** Stands the body on {@link #stack}, which is left where things in its hands are drawn; {@link #last} is where its boxes are. */
        void place() {
            if (face != null) { // it was built for this frame
                if (still && cache != null) cache.putStill(tier, posed);
                else if (tier == MeshLod.Tier.REDUCED && cache != null) cache.put(entity.tickCount, posed);
            }
            pose = rig.neckPose(posed.pose(), motion, attack, downed);
            boxes = posed.boxes();
            PoseStack poseStack = stack;
            poseStack.translate(0, stepOffset, 0);
            if (seated != null) { // a rider's own place may be under the seat, by as much as its feet would be
                double over = scale * dev.primordia.core.anim.Seated.over(boxes, posed.bodyBoxes(), edge / scale);
                poseStack.translate(seat.x, seat.y - over, seat.z);
            }
            // Rig space has +z forward; Minecraft yaw 0 faces +z, so rotate by -yaw.
            poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
            if (entity instanceof CreatureEntity c && c.isHanging()) { // head down, its feet to the roof
                poseStack.translate(0, entity.getBbHeight(), 0);
                poseStack.mulPose(Axis.ZP.rotationDegrees(180));
            }
            double[] over = downed && entity instanceof CreatureEntity c ? c.tumble(pt) : null;
            if (over != null) { // a troop that is knocked down goes over in its own way
                poseStack.mulPose(Axis.YP.rotationDegrees((float) -over[1]));
                poseStack.mulPose(Axis.ZP.rotationDegrees((float) over[0]));
            } else if (downed) poseStack.mulPose(Axis.ZP.rotationDegrees(80)); // knocked down: lies on its side
            else if (CreatureRig.keel(motion) != 0) { // it falls over, and comes to lie on its flank and not in the ground
                poseStack.translate(0, scale * rig.flank(motion), 0);
                poseStack.mulPose(Axis.ZP.rotationDegrees((float) CreatureRig.keel(motion)));
            }
            if (scale != 1.0f) poseStack.scale(scale, scale, scale);
            CreatureRig.Hang hang = downed ? null : rig.hang(motion, entity.getBbWidth() / 2 / scale);
            if (hang != null) { // on a ladder it is tipped up to walk on it
                poseStack.translate(0, pose.bodyHeight() + hang.up(), -hang.back());
                poseStack.mulPose(Axis.XP.rotation((float) -hang.pitch()));
                poseStack.translate(0, -pose.bodyHeight(), 0);
            }
            double lean = downed ? 0 : rig.lean(motion);
            if (Math.abs(lean) > 1e-3) poseStack.mulPose(Axis.ZP.rotation((float) lean)); // into a turn, about its feet
            // Winged bodies ride their wingbeats in flight (nose up on each downstroke, a flare to land) and bank into turns.
            double pitch = this.pitch + rig.flightPitch(motion);
            double roll = rig.flightRoll(motion);
            if (Math.abs(pitch) > 1e-3 || Math.abs(roll) > 1e-3) {
                // Swimmers and gliders tip nose up or down about the body's middle.
                double mid = pose.bodyHeight();
                poseStack.translate(0, mid, 0);
                // Rig +x (the creature's right) is Minecraft -x here, so a positive roll dips the right side.
                if (Math.abs(roll) > 1e-3) poseStack.mulPose(Axis.ZP.rotation((float) roll));
                poseStack.mulPose(Axis.XP.rotation((float) -pitch));
                poseStack.translate(0, -mid, 0);
            }
            // Rig +x is the creature's right, which is -x in Minecraft's frame: mirror. The render type has no
            // back-face culling, so the flipped winding is harmless. What is held is drawn before the mirror, so the stack goes back to there.
            // A copy: with Sodium a stack hands out a popped pose again at its next push, which would be what the body holds.
            poseStack.pushPose();
            poseStack.scale(-1, 1, 1);
            last = poseStack.last().copy();
            poseStack.popPose();
            wear = dev.primordia.neoforge.client.ground.Grounding.wear(entity, pt);
            int morph = entity instanceof dev.primordia.neoforge.entity.CreatureEntity ce ? dev.primordia.core.genome.ColourMorph.tint(ce.colourVariant()) : 0xFFFFFFFF;
            tint = net.minecraft.util.FastColor.ARGB32.multiply(morph, wear.tint());
            glowing = net.minecraft.util.FastColor.ARGB32.multiply(wear.glow(), alight(entity, pt));
        }

        /** What it holds, carries and has just got. */
        void items() {
            if (entity instanceof net.minecraft.world.entity.LivingEntity living) renderHeldItem(living, genome, rig, look, posed.grasp(), pose, motion, attack, stack, buffers, packedLight);
            if (entity instanceof dev.primordia.neoforge.entity.CreatureEntity c && !toolShown(c).isEmpty())
                renderTribeTool(c, genome, rig, look, posed.grasp(), pose, motion, attack, stack, buffers, packedLight);
            if (entity instanceof dev.primordia.neoforge.entity.CreatureEntity c && !c.crates().isEmpty()) renderCrates(c.crates(), genome, pose, stack, buffers, packedLight);
            if (entity instanceof dev.primordia.neoforge.entity.CreatureEntity c) renderGot(c, genome, rig, look, posed.grasp(), pose, motion, attack, stack, buffers, packedLight);
        }

        void plain() { drawPlain(boxes, genome, last, buffers, packedLight, overlay, tint); }

        void skinned() { drawSkin(boxes, look, last, buffers, packedLight, overlay, tint, wear.light()); }

        void glow() { drawGlow(boxes, look, last, buffers, overlay, glowing); }

        /** All that is drawn on and about its boxes. */
        void rest() {
            if ((alight(entity, pt) & 255) > 128) GlowLightClient.drawn(entity, boxes, look, last, scale, bodyYaw, x, y, z, camera);
            dev.primordia.neoforge.client.ground.Grounding.body(entity, genome, rig, pose, boxes, posed.bodyBoxes(), tier, look, last, buffers, packedLight, overlay,
                    scale, bodyYaw, x, y, z, camera);
            // Kin training's marks: a crest, then war paint (the larger build is the entity's own scale).
            if (entity instanceof dev.primordia.neoforge.entity.CreatureEntity c && c.training() > 0 && c.dress() == 0) { // in clothes, it is told by the marks of skill
                VertexConsumer marks = buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN));
                for (OrientedBox box : dev.primordia.core.anim.TrainingMarks.boxes(c.training(), rig, pose))
                    drawBox(marks, last, box, colour(genome, box.paint()), packedLight, overlay);
                for (var band : dev.primordia.core.anim.TrainingMarks.warPaint(c.training(), pose, boxes, posed.bodyBoxes()))
                    drawFace(marks, last, band.box(), band.face(), dev.primordia.core.anim.TrainingMarks.paint(genome.paint().base()), packedLight, overlay);
            }
            if (entity instanceof dev.primordia.neoforge.entity.CreatureEntity c && c.squadMarks() != 0 && !dev.primordia.core.look.Dress.unpack(c.dress(), 0).noble()) {
                VertexConsumer marks = buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN));
                for (OrientedBox box : dev.primordia.core.anim.SquadMarks.boxes(c.squadMarks(), rig, pose))
                    drawBox(marks, last, box, dev.primordia.core.anim.SquadMarks.colour(c.squadMarks(), box.paint()), packedLight, overlay);
            }
            if (entity instanceof CreatureEntity c && c.ringSide() != RingSide.NONE) { // not red with the rest of it when it is hurt, so its side can always be told
                VertexConsumer marks = buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN));
                for (OrientedBox box : dev.primordia.core.anim.SquadMarks.ringCloth(rig, pose, boxes.subList(0, Math.clamp(posed.bodyBoxes(), 0, boxes.size()))))
                    drawBox(marks, last, box, 0xFF000000 | (box.paint() == OrientedBox.Paint.BASE ? c.ringSide().rgb : 0xF4EFE2), packedLight, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
            }
            boolean cloaked = entity instanceof CreatureEntity c && cloak(c, genome, rig, pose, motion, tier, look, scale, last, buffers, packedLight, overlay);
            if (entity instanceof dev.primordia.neoforge.entity.CreatureEntity c && c.armyFlag() > 0) armyFlag(c, genome, rig, look, pose, scale, cloaked, last, buffers, packedLight);
            if (entity instanceof net.minecraft.world.entity.LivingEntity living && !cloaked) {
                ArmourRenderer.render(living, rig, look.look(), posed.wear(), last, buffers, packedLight, overlay);
                if (living instanceof net.minecraft.world.entity.player.Player pl) {
                    GearClient.render(pl, rig, pose, last, buffers, SKIN, packedLight, overlay);
                    CrestClient.render(pl, rig, pose, boxes, posed.bodyBoxes(), last, buffers, SKIN, packedLight, overlay);
                }
            }
            WingTrails.drawn(entity, motion, boxes, last, camera);
            if (seated != null && seated.helm() != null) VehicleFeel.helm(seated.helm(), last, scale, buffers, packedLight);
            if (hitboxes) drawRig(buffers.getBuffer(RenderType.lines()), last, pose);
        }
    }

    /** The cloth of a {@link dev.primordia.core.anim.Cloak}, grey, to be tinted. */
    public static final ResourceLocation CLOAK = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/entity/cloak.png");
    /** Each body's cloak, cut once. Render thread only. */
    private static final java.util.Map<CreatureRig, dev.primordia.core.anim.Cloak> CLOAKS = new java.util.WeakHashMap<>();

    /** The cloak of a lord or a ruler; still and plain once it is far away. Returns whether this is one. */
    private static boolean cloak(CreatureEntity c, Genome genome, CreatureRig rig, CreatureRig.Pose pose, CreatureRig.Motion motion, MeshLod.Tier tier,
                                 dev.primordia.neoforge.client.look.CreatureLooks.Entry look, float scale, PoseStack.Pose last, MultiBufferSource buffers, int light, int overlay) {
        var dress = dev.primordia.core.look.Dress.unpack(c.dress(), 0);
        if (!dress.noble() || look == null || look.look() == null) return false;
        if (LordShots.bare) return true;
        long from = DevShots.LORDS ? System.nanoTime() : 0;
        var cut = CLOAKS.computeIfAbsent(rig, r -> {
            CreatureRig.Motion rest = new CreatureRig.Motion(0, 0, 0, 0);
            CreatureRig.Pose stands = r.pose(rest, CreatureRig.FLAT, look.look().lift());
            List<OrientedBox> body = BodyMesher.build(genome, PARTS, r, stands, rest, 0, look.look(), dev.primordia.core.look.FaceInput.NONE);
            return dev.primordia.core.anim.Cloak.cut(stands, body.subList(0, look.look().bodyBoxes()), body, scale);
        });
        boolean far = tier == MeshLod.Tier.KEYFRAME;
        VertexConsumer cloth = buffers.getBuffer(RenderType.entityCutout(CLOAK)); // only the side that is seen of each sheet
        int tint = dev.primordia.core.anim.Cloak.tint(dress.cloth());
        for (var sheet : cut.cloth(pose, motion, scale, far)) drawSheet(cloth, last, sheet, light, overlay, tint);
        if (far) return true;
        VertexConsumer plain = buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN));
        for (OrientedBox box : cut.clasp(pose, scale)) drawBox(plain, last, box, dev.primordia.core.anim.Cloak.colour(dress.cloth(), box.paint()), light, overlay);
        if (DevShots.LORDS) LordShots.took(System.nanoTime() - from);
        return true;
    }

    /** Both sides of a piece of a cloak, the inside darker. */
    private static void drawSheet(VertexConsumer vc, PoseStack.Pose pose, dev.primordia.core.anim.Cloak.Sheet sheet, int light, int overlay, int tint) {
        float size = dev.primordia.core.anim.Cloak.TEXTURE;
        org.joml.Vector3f out = pose.transformNormal((float) sheet.out().x(), (float) sheet.out().y(), (float) sheet.out().z(), new org.joml.Vector3f());
        int inside = net.minecraft.util.FastColor.ARGB32.multiply(tint, 0xFF000000 | (int) (255 * dev.primordia.core.anim.Cloak.Sheet.INSIDE) * 0x010101);
        for (int side = 0; side < 2; side++) for (int k = 0; k < 4; k++) {
            int i = side == 0 ? k : dev.primordia.core.anim.Cloak.Sheet.BACK[k], way = side == 0 ? 1 : -1;
            Vec3 at = sheet.corners()[i];
            org.joml.Vector3f p = pose.pose().transformPosition((float) at.x(), (float) at.y(), (float) at.z(), TURNED);
            vc.addVertex(p.x, p.y, p.z, side == 0 ? tint : inside, sheet.uv()[i * 2] / size, sheet.uv()[i * 2 + 1] / size, overlay, light, out.x * way, out.y * way, out.z * way);
        }
    }

    /** Each body's belt for an army's flag, fitted once. Render thread only. */
    private static final java.util.Map<CreatureRig, dev.primordia.core.anim.ArmyFlag> FLAGS = new java.util.WeakHashMap<>();

    /** The army's flag: its pole on the body, and the cloth turned to whoever looks, so that the number reads from every side. */
    private static void armyFlag(CreatureEntity c, Genome genome, CreatureRig rig, dev.primordia.neoforge.client.look.CreatureLooks.Entry look, CreatureRig.Pose pose, float scale, boolean cloaked, PoseStack.Pose body, MultiBufferSource buffers, int light) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN));
        int none = net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY;
        var belt = FLAGS.computeIfAbsent(rig, r -> {
            var drawn = look == null ? null : look.look();
            CreatureRig.Motion rest = new CreatureRig.Motion(0, 0, 0, 0);
            CreatureRig.Pose stands = r.pose(rest, CreatureRig.FLAT, drawn == null ? 0 : drawn.lift());
            List<OrientedBox> all = BodyMesher.build(genome, PARTS, r, stands, rest, 0, drawn, dev.primordia.core.look.FaceInput.NONE);
            return dev.primordia.core.anim.ArmyFlag.cut(stands, all, drawn == null ? all.size() : drawn.bodyBoxes(), scale);
        });
        for (OrientedBox box : belt.pole(pose, scale, cloaked)) drawBox(vc, body, box, dev.primordia.core.anim.ArmyFlag.pole(box.paint()), light, none);
        Vec3 top = belt.top(pose, scale);
        org.joml.Vector3f at = body.pose().transformPosition(new org.joml.Vector3f((float) top.x(), (float) top.y(), (float) top.z())); // from the camera
        PoseStack flag = new PoseStack();
        flag.translate(at.x, at.y, at.z);
        flag.mulPose(Axis.YP.rotation((float) Mth.atan2(-at.x, -at.z)));
        int rgb = cloaked ? dev.primordia.core.look.Dress.unpack(c.dress(), 0).cloth() : dev.primordia.core.anim.SquadMarks.rgb(c.squadMarks());
        for (OrientedBox box : dev.primordia.core.anim.ArmyFlag.cloth(c.armyFlag(), c.tickCount / 20.0))
            drawBox(vc, flag.last(), box, dev.primordia.core.anim.ArmyFlag.cloth(rgb, box.paint()), light, none);
    }

    /** Where the viewer's eye is, seen from a body: to its right, up and ahead, in the body's own size. */
    private static Vec3 seenFrom(double x, double y, double z, float bodyYaw, float scale) {
        net.minecraft.world.phys.Vec3 eye = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double dx = eye.x - x, dz = eye.z - z, sin = Mth.sin(bodyYaw * Mth.DEG_TO_RAD), cos = Mth.cos(bodyYaw * Mth.DEG_TO_RAD);
        return new Vec3(-(dx * cos + dz * sin) / scale, (eye.y - y) / scale, (dz * cos - dx * sin) / scale);
    }

    /** How much of its own light a body still gives, as a grey: it goes out as it dies. */
    private static int alight(net.minecraft.world.entity.Entity e, float pt) {
        int k = e instanceof dev.primordia.neoforge.remains.RemainsEntity ? 0 : e instanceof CreatureEntity c ? Math.round(255 * (1 - c.faded(pt))) : 255;
        return net.minecraft.util.FastColor.ARGB32.color(255, k, k, k);
    }

    /** What the face is doing: head turn and tilt relative to the body, a stable seed for blink timers. */
    static dev.primordia.core.look.FaceInput face(net.minecraft.world.entity.Entity entity, float bodyYaw, boolean downed) {
        if (entity instanceof dev.primordia.neoforge.remains.RemainsEntity || entity instanceof CreatureEntity c && c.fallsDead() && c.eyesShut())
            return dev.primordia.core.look.FaceInput.NONE.withEyes(dev.primordia.core.look.Quirks.Eye.CLOSED);
        if (!(entity instanceof net.minecraft.world.entity.LivingEntity l)) return dev.primordia.core.look.FaceInput.NONE;
        float pt = net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        double yaw = Math.toRadians(Mth.wrapDegrees(Mth.rotLerp(pt, l.yHeadRotO, l.yHeadRot) - bodyYaw));
        double pitch = Math.toRadians(Mth.lerp(pt, l.xRotO, l.getXRot()));
        long seed = entity.getUUID().getMostSignificantBits() ^ entity.getUUID().getLeastSignificantBits();
        var talk = l instanceof CreatureEntity c ? c.talk() : l instanceof net.minecraft.world.entity.player.Player p ? ClientForms.talk(p) : dev.primordia.core.anim.BodyTalk.NONE;
        var eyes = CampView.eyes != null ? CampView.eyes : switch (talk) {
            case TOUCH, PLAYFUL, DANCE -> dev.primordia.core.look.Quirks.Eye.HAPPY;
            case SHY, ASIDE -> dev.primordia.core.look.Quirks.Eye.HALF;
            default -> null;
        };
        return new dev.primordia.core.look.FaceInput(yaw, pitch, seed, downed, false, eyes).inDark(dev.primordia.neoforge.client.ground.Grounding.dark(l));
    }

    /**
     * Draws a posed creature: skinned boxes from its look atlas (plus a full-bright pass for glow accents), and
     * the plain tinted boxes for parts that have no hand-built art yet.
     */
    public static void drawLook(List<OrientedBox> boxes, Genome genome, dev.primordia.neoforge.client.look.CreatureLooks.Entry look,
                                PoseStack.Pose last, MultiBufferSource buffers, int light, int overlay) {
        drawLook(boxes, genome, look, last, buffers, light, overlay, 0xFFFFFFFF);
    }

    /** As above, with an individual's colour morph ({@link dev.primordia.core.genome.ColourMorph}) tinted over its body (not its eyes or glow). */
    public static void drawLook(List<OrientedBox> boxes, Genome genome, dev.primordia.neoforge.client.look.CreatureLooks.Entry look,
                                PoseStack.Pose last, MultiBufferSource buffers, int light, int overlay, int tint) {
        drawLook(boxes, genome, look, last, buffers, light, overlay, tint, 0xFFFFFFFF);
    }

    /** As above. {@code glowing}: how bright the glow is, as a grey (white: full). */
    public static void drawLook(List<OrientedBox> boxes, Genome genome, dev.primordia.neoforge.client.look.CreatureLooks.Entry look,
                                PoseStack.Pose last, MultiBufferSource buffers, int light, int overlay, int tint, int glowing) {
        drawLook(boxes, genome, look, last, buffers, light, overlay, tint, glowing, null);
    }

    /** As above. {@code sun}: the way to the light that shows in the eyes, in the space it is drawn in, or null: from ahead and above on one side. */
    public static void drawLook(List<OrientedBox> boxes, Genome genome, dev.primordia.neoforge.client.look.CreatureLooks.Entry look,
                                PoseStack.Pose last, MultiBufferSource buffers, int light, int overlay, int tint, int glowing, @javax.annotation.Nullable org.joml.Vector3f sun) {
        drawPlain(boxes, genome, last, buffers, light, overlay, tint);
        drawSkin(boxes, look, last, buffers, light, overlay, tint, sun);
        drawGlow(boxes, look, last, buffers, overlay, glowing);
    }

    /** The boxes of a body that have no art of their own, tinted over the plain skin. */
    static void drawPlain(List<OrientedBox> boxes, Genome genome, PoseStack.Pose last, MultiBufferSource buffers, int light, int overlay, int tint) {
        VertexConsumer plain = null;
        for (OrientedBox box : boxes) if (box.skin() == null) {
            if (plain == null) plain = buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN));
            drawBox(plain, last, box, box.paint() == OrientedBox.Paint.WHITE ? colour(genome, box.paint()) : dev.primordia.core.genome.ColourMorph.apply(colour(genome, box.paint()), tint), light, overlay);
        }
    }

    /** The boxes that are cut from its look's atlas, and the light in its eyes. */
    static void drawSkin(List<OrientedBox> boxes, dev.primordia.neoforge.client.look.CreatureLooks.Entry look, PoseStack.Pose last, MultiBufferSource buffers,
                         int light, int overlay, int tint, @javax.annotation.Nullable org.joml.Vector3f sun) {
        VertexConsumer skinned = buffers.getBuffer(RenderType.entityCutoutNoCull(look.atlas()));
        for (OrientedBox box : boxes) if (box.skin() != null) drawSkinned(skinned, last, box, look.width(), look.height(), light, overlay, tint);
        if (look.skin() != null) for (var g : look.skin().glints(boxes, sun == null ? SIDE_LIGHT : within(last, sun)))
            eyePixel(skinned, last, g.eye(), g.at(), dev.primordia.core.look.LivingSkin.WHITE_U / look.width(), (look.height() - 0.5f) / look.height(), light, overlay, -1);
    }

    /** What glows of it, a second time and full-bright. */
    static void drawGlow(List<OrientedBox> boxes, dev.primordia.neoforge.client.look.CreatureLooks.Entry look, PoseStack.Pose last, MultiBufferSource buffers, int overlay, int glowing) {
        if (look.glow() == null) return;
        VertexConsumer glow = null;
        for (OrientedBox box : boxes) {
            if (box.skin() != null && box.skin().glow()) {
                if (glow == null) glow = buffers.getBuffer(RenderType.eyes(look.glow()));
                drawSkinned(glow, last, box, look.width(), look.height(), net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, overlay, glowing);
            }
        }
    }

    /** A direction turned back into the body's own space. Only its sides matter, so a scaled body needs no care. */
    private static Vec3 within(PoseStack.Pose last, org.joml.Vector3f way) {
        org.joml.Vector3f v = new org.joml.Vector3f();
        return new Vec3(last.pose().transformDirection(v.set(1, 0, 0)).dot(way), last.pose().transformDirection(v.set(0, 1, 0)).dot(way), last.pose().transformDirection(v.set(0, 0, 1)).dot(way));
    }

    /** From ahead, above and one side: the light in the eyes where there is no sun. */
    private static final Vec3 SIDE_LIGHT = new Vec3(0.5, 1, 0.5);

    /** One pixel of an eye's front, just before it. */
    public static void eyePixel(VertexConsumer vc, PoseStack.Pose last, OrientedBox eye, dev.primordia.core.look.LivingSkin.Spot s, float u, float v, int light, int overlay, int colour) {
        Vec3 n = eye.az(), o = eye.center().add(n.scale(eye.hz() + 0.003)).add(eye.ax().scale(s.x() * eye.hx())).add(eye.ay().scale(s.y() * eye.hy()));
        Vec3 x = eye.ax().scale(s.halfX() * eye.hx()), y = eye.ay().scale(s.halfY() * eye.hy());
        // One eye of a pair is the mirror image of the other: gone round the same way, its pixel would face into the head and not be drawn.
        double turn = eye.ax().cross(eye.ay()).dot(n) * last.pose().determinant3x3() < 0 ? -1 : 1;
        for (int k = 0; k < 4; k++) {
            Vec3 c = o.add(x.scale(k == 1 || k == 2 ? turn : -turn)).add(y.scale(k > 1 ? 1 : -1));
            vc.addVertex(last, (float) c.x(), (float) c.y(), (float) c.z()).setColor(colour).setUv(u, v).setOverlay(overlay).setLight(light)
                    .setNormal(last, (float) n.x(), (float) n.y(), (float) n.z());
        }
    }

    /** A box textured from an atlas: each face takes its own rectangle, 16 texture pixels per block. */
    public static void drawSkinned(VertexConsumer vc, PoseStack.Pose pose, OrientedBox box, int texW, int texH, int light, int overlay) {
        drawSkinned(vc, pose, box, texW, texH, light, overlay, 0xFFFFFFFF);
    }

    public static void drawSkinned(VertexConsumer vc, PoseStack.Pose pose, OrientedBox box, int texW, int texH, int light, int overlay, int tint) {
        float[] c = corners(box, pose, CORNERS), n = normals(box, pose, NORMALS), uv = CORNER_UV;
        dev.primordia.core.look.Skin skin = box.skin();
        for (int f = 0; f < 6; f++) {
            if (skin.bare(f)) continue;
            int[] idx = OrientedBox.FACES.get(f);
            for (int k = 0; k < 4; k++) {
                int ci = idx[k];
                skin.corner(f, (ci & 1) != 0 ? 1 : -1, (ci & 2) != 0 ? 1 : -1, (ci & 4) != 0 ? 1 : -1, uv);
                vc.addVertex(c[ci * 3], c[ci * 3 + 1], c[ci * 3 + 2], tint, uv[0] / texW, uv[1] / texH, overlay, light, n[f * 3], n[f * 3 + 1], n[f * 3 + 2]);
            }
        }
    }

    /** The Impress wish bubble: the wished-for item over the creature's head, with a rapport bar under it. */
    void renderWish(CreatureEntity entity, PoseStack poseStack, MultiBufferSource buffers, int light) {
        poseStack.pushPose();
        poseStack.translate(0, entity.getBbHeight() + 0.7, 0);
        poseStack.mulPose(entityRenderDispatcher.cameraOrientation());
        var icon = entity.wishIcon();
        if (!icon.isEmpty()) {
            poseStack.pushPose();
            poseStack.scale(0.5f, 0.5f, 0.5f);
            net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(icon, net.minecraft.world.item.ItemDisplayContext.GUI,
                    net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
                    poseStack, buffers, entity.level(), entity.getId());
            poseStack.popPose();
            // Your own encounter's bubble names the key that answers it (onboarding step 2).
            var wished = ClientState.hud.impressId() == entity.getId()
                    ? dev.primordia.neoforge.social.ImpressEncounter.displayOf(icon) : java.util.Optional.<dev.primordia.core.social.Display>empty();
            if (wished.isPresent()) {
                String k = PadKeys.named(PlayerFormClient.ABILITY[wished.get().ordinal()]);
                poseStack.pushPose();
                poseStack.translate(0.32, -0.12, 0);
                poseStack.scale(0.03f, -0.03f, 0.03f);
                getFont().drawInBatch(k, -getFont().width(k) / 2f, 0, 0xFFFFFFFF, true, poseStack.last().pose(), buffers,
                        net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH, 0x80000000, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
                poseStack.popPose();
            }
        }
        // Rapport bar: 20 "pixels" wide, filled in pink.
        poseStack.translate(0, -0.32, 0);
        poseStack.scale(0.025f, -0.025f, 0.025f);
        var font = getFont();
        int filled = Math.max(0, Math.min(20, entity.rapport() / 5));
        String bar = "|".repeat(filled);
        String rest = "|".repeat(20 - filled);
        var m = poseStack.last().pose();
        float x0 = -(font.width(bar) + font.width(rest)) / 2f;
        font.drawInBatch(bar, x0, 0, 0xFFFF77CC, false, m, buffers, net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0x40000000,
                net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
        font.drawInBatch(rest, x0 + font.width(bar), 0, 0xFF555555, false, m, buffers, net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0x40000000,
                net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }

    /** How well its eyes are seen past the rest of it and what it carries. */
    static dev.primordia.core.look.EyeSight eyes(CreatureEntity c, TroopLooks.Look look) {
        return dev.primordia.core.look.EyeSight.of(look.genome(), PARTS, look.rig(), dev.primordia.neoforge.client.look.CreatureLooks.get(look.genome(), look.rig(), look.body()).look(), toolShown(c));
    }

    /** How each body has each tool, found once ({@link dev.primordia.core.look.ToolHold}). Render thread only. */
    private static final java.util.Map<CreatureRig, java.util.Map<String, dev.primordia.core.look.ToolHold>> HOLDS = new java.util.WeakHashMap<>();

    /** Where a tool is now; an item that isn't one of a tribe's has no name here. */
    private static dev.primordia.core.look.ToolHold.Held grip(Genome genome, CreatureRig rig, dev.primordia.neoforge.client.look.CreatureLooks.Entry look, String tool,
                                                              BodyMesher.Hold hold, CreatureRig.Pose pose, CreatureRig.Motion motion) {
        var art = look == null ? null : look.look();
        return HOLDS.computeIfAbsent(rig, r -> new java.util.HashMap<>())
                .computeIfAbsent(art == null ? tool + "?" : tool, k -> dev.primordia.core.look.ToolHold.of(genome, PARTS, rig, art, tool)).now(hold, pose, motion);
    }

    /** Draws what is in each hand, so other players can see what you hold ({@link HeldItems}). Called in rig space before the x mirror. */
    static void renderHeldItem(net.minecraft.world.entity.LivingEntity entity, Genome genome, CreatureRig rig,
                               dev.primordia.neoforge.client.look.CreatureLooks.Entry look, dev.primordia.core.look.Grasp grasp, CreatureRig.Pose pose,
                               CreatureRig.Motion motion, double attack, PoseStack poseStack, MultiBufferSource buffers, int light) {
        var stack = entity.getMainHandItem();
        var other = entity.getOffhandItem();
        if (stack.isEmpty() && other.isEmpty() || grasp == null || entity instanceof net.minecraft.world.entity.player.Player p && dev.primordia.neoforge.client.moment.GrantMoment.pose(p) != null) return;
        if (!stack.isEmpty()) {
            var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (id.getNamespace().equals(dev.primordia.neoforge.Primordia.MODID) && dev.primordia.core.look.KinWear.SCULPTED.contains(id.getPath()))
                renderSculpted(entity, stack, dev.primordia.core.look.KinWear.toolSize(genome.maxRadius()),
                        grip(genome, rig, look, id.getPath(), grasp.hold(BodyMesher.holdPoint(genome, PARTS, rig, pose, motion, attack), rig), pose, motion), poseStack, buffers, light);
            else HeldItems.draw(entity, stack, false, grasp, genome.maxRadius(), motion, poseStack, buffers, light);
        }
        if (!other.isEmpty()) HeldItems.draw(entity, other, true, grasp, genome.maxRadius(), motion, poseStack, buffers, light);
    }

    /** Where its tool is: in the hand it is drawn with, or before its mouth. */
    private static BodyMesher.Hold held(dev.primordia.core.look.Grasp grasp, Genome genome, CreatureRig rig, CreatureRig.Pose pose, CreatureRig.Motion motion, double attack) {
        BodyMesher.Hold plain = BodyMesher.holdPoint(genome, PARTS, rig, pose, motion, attack);
        return grasp == null ? plain : grasp.hold(plain, rig);
    }

    /** What a creature is seen to carry: its tool, unless its clothes have it already, and a rival's fighter the arms of its trade. */
    private static String toolShown(dev.primordia.neoforge.entity.CreatureEntity c) {
        String tool = c.tribeTool();
        var job = dev.primordia.core.look.Dress.unpack(c.dress(), 0).job();
        if (!tool.isEmpty() && !dev.primordia.core.look.KinWear.wears(job, tool)) return tool;
        return c.belonging() == dev.primordia.core.tribe.Belonging.RIVAL ? dev.primordia.core.look.KinWear.tool(job) : "";
    }

    /** A sculpted tool, stood in the hand or the jaw ({@link dev.primordia.core.look.ToolHold}). */
    private static void renderSculpted(net.minecraft.world.entity.LivingEntity entity, net.minecraft.world.item.ItemStack stack, double size, dev.primordia.core.look.ToolHold.Held held,
                                       PoseStack poseStack, MultiBufferSource buffers, int light) {
        Vec3[] lie = held.lie();
        poseStack.pushPose();
        poseStack.translate(-held.at().x(), held.at().y(), held.at().z());
        // The rig's +x is -x here. Turning the third axis round as well keeps the turn a turn: the tools are the same on both sides.
        poseStack.mulPose(new org.joml.Matrix4f(
                (float) -lie[0].x(), (float) lie[0].y(), (float) lie[0].z(), 0,
                (float) -lie[1].x(), (float) lie[1].y(), (float) lie[1].z(), 0,
                (float) lie[2].x(), (float) -lie[2].y(), (float) -lie[2].z(), 0,
                0, 0, 0, 1));
        poseStack.scale((float) size, (float) size, (float) size);
        Vec3 grip = dev.primordia.core.look.KinWear.GRIP;
        poseStack.translate(0.5 - grip.x() / 16, 0.5 - grip.y() / 16, 0.5 - grip.z() / 16); // an item is drawn about its middle
        net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(entity, stack, net.minecraft.world.item.ItemDisplayContext.NONE, false,
                poseStack, buffers, entity.level(), light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, entity.getId());
        poseStack.popPose();
    }

    /** What its work got it just now: a fish on the end of the spear, or what it plucked, in the hand. */
    private static void renderGot(dev.primordia.neoforge.entity.CreatureEntity entity, Genome genome, CreatureRig rig,
                               dev.primordia.neoforge.client.look.CreatureLooks.Entry look, dev.primordia.core.look.Grasp grasp, CreatureRig.Pose pose,
                                  CreatureRig.Motion motion, double attack, PoseStack poseStack, MultiBufferSource buffers, int light) {
        var got = entity.inHand();
        if (got.isEmpty()) return;
        BodyMesher.Hold hold = held(grasp, genome, rig, pose, motion, attack);
        double size = dev.primordia.core.look.KinWear.toolSize(genome.maxRadius());
        String tool = toolShown(entity);
        boolean sculpted = dev.primordia.core.look.KinWear.SCULPTED.contains(tool);
        var held = grip(genome, rig, look, sculpted ? tool : "", hold, pose, motion);
        Vec3 at = sculpted ? dev.primordia.core.look.KinWear.tip(held.at(), held.lie(), size) : held.at();
        poseStack.pushPose();
        poseStack.translate(-at.x(), at.y(), at.z());
        poseStack.mulPose(Axis.YP.rotationDegrees(90)); // its flat side to whoever stands beside
        poseStack.scale((float) (0.75 * size), (float) (0.75 * size), (float) (0.75 * size));
        net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(entity, got, net.minecraft.world.item.ItemDisplayContext.FIXED, false,
                poseStack, buffers, entity.level(), light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, entity.getId());
        poseStack.popPose();
    }

    /**
     * A tribe member's role tool (design list, "Members"): the basket or pack sits on the back, the shield on the left
     * flank, and the mallet or spear is held where the creature holds items, unless it already holds one.
     */
    static void renderTribeTool(dev.primordia.neoforge.entity.CreatureEntity entity, Genome genome, CreatureRig rig,
                               dev.primordia.neoforge.client.look.CreatureLooks.Entry look, dev.primordia.core.look.Grasp grasp, CreatureRig.Pose pose,
                                CreatureRig.Motion motion, double attack, PoseStack poseStack, MultiBufferSource buffers, int light) {
        String tool = toolShown(entity);
        var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(tool.equals("water_bucket") ? "minecraft" : dev.primordia.neoforge.Primordia.MODID, tool);
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id);
        if (item == net.minecraft.world.item.Items.AIR) return;
        var stack = new net.minecraft.world.item.ItemStack(item);
        // The design from the Armoury is drawn on the arm itself.
        if (dev.primordia.core.tribe.Weapon.ofTool(tool).filter(w -> !w.giantTool().equals(tool)).isPresent() && dev.primordia.core.weapon.Design.parse(entity.weaponDesign()).filter(d -> d.family() == dev.primordia.core.weapon.Piece.Family.CLAW).isPresent()
                && dev.primordia.core.look.WeaponLook.place(genome, dev.primordia.core.weapon.Piece.Family.CLAW, PARTS) >= 0) return;
        boolean sculpted = dev.primordia.core.look.KinWear.SCULPTED.contains(tool);
        boolean held = sculpted || tool.equals("protest_sign") || tool.equals("raid_torch") || tool.equals("water_bucket");
        if (held && !entity.getMainHandItem().isEmpty()) return;
        double r = genome.maxRadius();
        if (sculpted) {
            renderSculpted(entity, stack, dev.primordia.core.look.KinWear.toolSize(r), grip(genome, rig, look, tool, held(grasp, genome, rig, pose, motion, attack), pose, motion), poseStack, buffers, light);
            return;
        }
        poseStack.pushPose();
        if (held) {
            BodyMesher.Hold hold = held(grasp, genome, rig, pose, motion, attack);
            Vec3 d = hold.inMouth() ? hold.forward().add(new Vec3(0, -0.6, 0)).normalize() : hold.forward();
            Vec3 at = grip(genome, rig, look, tool, hold, pose, motion).at();
            poseStack.translate(-at.x(), at.y(), at.z());
            poseStack.mulPose(new org.joml.Quaternionf().rotationTo(0, -1, 0, (float) -d.x(), (float) d.y(), (float) d.z()));
            if (hold.inMouth() && tool.equals("raid_torch")) poseStack.mulPose(Axis.YP.rotationDegrees(90)); // its flame out to the side
            poseStack.mulPose(Axis.XP.rotationDegrees(-90));
            poseStack.mulPose(Axis.YP.rotationDegrees(180));
            poseStack.scale(0.7f, 0.7f, 0.7f);
            net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(entity, stack,
                    net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, false, poseStack, buffers, entity.level(), light,
                    net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, entity.getId());
        } else if (tool.equals("tribe_shield")) {
            poseStack.translate(r + 0.03, pose.bodyHeight(), 0);
            poseStack.mulPose(Axis.YP.rotationDegrees(90));
            poseStack.scale(0.6f, 0.6f, 0.6f);
            net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(entity, stack,
                    net.minecraft.world.item.ItemDisplayContext.FIXED, false, poseStack, buffers, entity.level(), light,
                    net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, entity.getId());
        } else {
            poseStack.translate(0, pose.bodyHeight() + r + 0.12, -r * 0.3);
            poseStack.scale(0.55f, 0.55f, 0.55f);
            net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(entity, stack,
                    net.minecraft.world.item.ItemDisplayContext.FIXED, false, poseStack, buffers, entity.level(), light,
                    net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, entity.getId());
        }
        poseStack.popPose();
    }

    /** The goods a Trader or a saddled companion has with it: a crate at each side, and two more behind them, with what is in them on top. */
    private static void renderCrates(java.util.List<String> goods, Genome genome, CreatureRig.Pose pose, PoseStack poseStack, MultiBufferSource buffers, int light) {
        double r = genome.maxRadius(), size = Mth.clamp(1.1 * r, 0.24, 0.56);
        var mc = net.minecraft.client.Minecraft.getInstance();
        var barrel = net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState().setValue(net.minecraft.world.level.block.BarrelBlock.FACING, net.minecraft.core.Direction.UP);
        int none = net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY;
        for (int i = 0; i < goods.size(); i++) {
            poseStack.pushPose();
            poseStack.translate((i % 2 == 0 ? -1 : 1) * (r + size * 0.45), pose.bodyHeight() - size * 0.35, (i < 2 ? 0.1 : -1) * size * 1.05);
            if (!dev.primordia.core.tribe.TribeMarket.GOODS.contains(goods.get(i))) { // carried loose on its back, such as an egg it stole
                poseStack.translate(r + size * 0.45, size * 1.05, -0.1 * size * 1.05);
                poseStack.scale((float) size * 1.6f, (float) size * 1.6f, (float) size * 1.6f);
                mc.getItemRenderer().renderStatic(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(goods.get(i)))),
                        net.minecraft.world.item.ItemDisplayContext.FIXED, light, none, poseStack, buffers, mc.level, 0);
                poseStack.popPose();
                continue;
            }
            poseStack.pushPose();
            poseStack.scale((float) size, (float) size, (float) size);
            poseStack.translate(-0.5, 0, -0.5);
            mc.getBlockRenderer().renderSingleBlock(barrel, poseStack, buffers, light, none, net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);
            poseStack.popPose();
            var what = new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(goods.get(i))));
            boolean block = what.getItem() instanceof net.minecraft.world.item.BlockItem && mc.getItemRenderer().getModel(what, mc.level, null, 0).isGui3d();
            poseStack.translate(0, size * (block ? 1.12 : 1.03), 0);
            if (!block) poseStack.mulPose(Axis.XP.rotationDegrees(90)); // it lies flat
            float k = (float) (size * (block ? 1.3 : 0.8));
            poseStack.scale(k, k, k);
            mc.getItemRenderer().renderStatic(what, net.minecraft.world.item.ItemDisplayContext.FIXED, light, none, poseStack, buffers, mc.level, 0);
            poseStack.popPose();
        }
    }

    public static int colour(Genome g, OrientedBox.Paint paint) {
        int rgb = switch (paint) {
            case BASE -> g.paint().base();
            case ACCENT -> g.paint().accent();
            case DETAIL -> g.paint().detail();
            case WHITE -> EYE_WHITE;
        };
        return 0xFF000000 | rgb;
    }

    private static final float[][] UV = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};

    public static void drawBox(VertexConsumer vc, PoseStack.Pose pose, OrientedBox box, int argb, int light, int overlay) {
        drawBox(vc, pose, box, argb, light, overlay, FULL_UV);
    }

    static final float[] FULL_UV = {0, 0, 1, 1};

    /** @param uv texture region {u0, v0, u1, v1} stretched over every face */
    public static void drawBox(VertexConsumer vc, PoseStack.Pose pose, OrientedBox box, int argb, int light, int overlay, float[] uv) {
        float[] c = corners(box, pose, CORNERS), n = normals(box, pose, NORMALS);
        for (int f = 0; f < 6; f++) {
            int[] idx = OrientedBox.FACES.get(f);
            for (int k = 0; k < 4; k++) {
                int ci = idx[k] * 3;
                vc.addVertex(c[ci], c[ci + 1], c[ci + 2], argb, uv[0] + (uv[2] - uv[0]) * UV[k][0], uv[1] + (uv[3] - uv[1]) * UV[k][1], overlay, light, n[f * 3], n[f * 3 + 1], n[f * 3 + 2]);
            }
        }
    }

    /**
     * What a box is drawn from, kept between boxes. A town's bodies are some ten thousand boxes a frame, and a new vector for every
     * corner, side and place on the skin was a gigabyte of rubbish a second. The game draws on one thread only, and no box is drawn within another.
     */
    private static final float[] CORNERS = new float[24], NORMALS = new float[18], CORNER_UV = new float[2];

    private static final org.joml.Vector3f TURNED = new org.joml.Vector3f();

    /**
     * A box's 8 corners as x, y, z, where {@code pose} puts them: what {@link OrientedBox#corner} gives, turned as the game turns a vertex.
     * Each is turned once here and not once for each of the three sides that meet at it, and a whole vertex then goes to the game in
     * one call, which it writes straight into its buffer.
     */
    private static float[] corners(OrientedBox b, PoseStack.Pose pose, float[] out) {
        Vec3 o = b.center(), ax = b.ax(), ay = b.ay(), az = b.az();
        org.joml.Matrix4f m = pose.pose();
        for (int i = 0; i < 8; i++) {
            double sx = (i & 1) != 0 ? b.hx() : -b.hx(), sy = (i & 2) != 0 ? b.hy() : -b.hy(), sz = (i & 4) != 0 ? b.hz() : -b.hz();
            m.transformPosition((float) (o.x() + ax.x() * sx + ay.x() * sy + az.x() * sz), (float) (o.y() + ax.y() * sx + ay.y() * sy + az.y() * sz),
                    (float) (o.z() + ax.z() * sx + ay.z() * sy + az.z() * sz), TURNED);
            out[i * 3] = TURNED.x;
            out[i * 3 + 1] = TURNED.y;
            out[i * 3 + 2] = TURNED.z;
        }
        return out;
    }

    /** The way each of a box's six sides faces where {@code pose} puts it, in the order of {@link OrientedBox#FACES}, from what {@link OrientedBox#faceNormal} gives. */
    private static float[] normals(OrientedBox b, PoseStack.Pose pose, float[] out) {
        Vec3 ax = b.ax(), ay = b.ay(), az = b.az();
        side(out, 0, pose, ax, -1);
        side(out, 1, pose, ax, 1);
        side(out, 2, pose, ay, -1);
        side(out, 3, pose, ay, 1);
        side(out, 4, pose, az, -1);
        side(out, 5, pose, az, 1);
        return out;
    }

    private static void side(float[] out, int face, PoseStack.Pose pose, Vec3 axis, double k) {
        pose.transformNormal((float) (axis.x() * k), (float) (axis.y() * k), (float) (axis.z() * k), TURNED);
        out[face * 3] = TURNED.x;
        out[face * 3 + 1] = TURNED.y;
        out[face * 3 + 2] = TURNED.z;
    }

    /** One side of a box in one flat colour, from the middle of the plain skin so that no grain is stretched over it. */
    static void drawFace(VertexConsumer vc, PoseStack.Pose pose, OrientedBox box, int face, int argb, int light, int overlay) {
        Vec3 n = box.faceNormal(face);
        for (int i : OrientedBox.FACES.get(face)) {
            Vec3 c = box.corner(i);
            vc.addVertex(pose, (float) c.x(), (float) c.y(), (float) c.z()).setColor(argb).setUv(0.5f, 0.5f).setOverlay(overlay).setLight(light)
                    .setNormal(pose, (float) n.x(), (float) n.y(), (float) n.z());
        }
    }

    static void drawRig(VertexConsumer lines, PoseStack.Pose pose, CreatureRig.Pose rigPose) {
        int spine = 0xFFFFFFFF, limb = 0xFFFFD040, planted = 0xFF40FF60;
        for (int i = 1; i < rigPose.spine().size(); i++) line(lines, pose, rigPose.spine().get(i - 1), rigPose.spine().get(i), spine);
        for (CreatureRig.LegPose leg : rigPose.legs()) {
            line(lines, pose, leg.shoulder(), leg.hip(), spine);
            line(lines, pose, leg.hip(), leg.knee(), limb);
            line(lines, pose, leg.knee(), leg.foot(), limb);
            if (leg.planted()) {
                Vec3 f = leg.foot();
                line(lines, pose, f.add(new Vec3(-0.08, 0.01, 0)), f.add(new Vec3(0.08, 0.01, 0)), planted);
                line(lines, pose, f.add(new Vec3(0, 0.01, -0.08)), f.add(new Vec3(0, 0.01, 0.08)), planted);
            }
        }
    }

    private static void line(VertexConsumer vc, PoseStack.Pose pose, Vec3 a, Vec3 b, int argb) {
        Vec3 n = b.sub(a).normalize();
        vc.addVertex(pose, (float) a.x(), (float) a.y(), (float) a.z()).setColor(argb)
                .setNormal(pose, (float) n.x(), (float) n.y(), (float) n.z());
        vc.addVertex(pose, (float) b.x(), (float) b.y(), (float) b.z()).setColor(argb)
                .setNormal(pose, (float) n.x(), (float) n.y(), (float) n.z());
    }

    @Override
    public ResourceLocation getTextureLocation(CreatureEntity entity) {
        return SKIN;
    }
}
