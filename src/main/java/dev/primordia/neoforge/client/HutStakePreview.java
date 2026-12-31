package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.work.Blueprint;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.tribe.HutStakeItem;
import dev.primordia.neoforge.tribe.TribeHuts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.List;
import java.util.Optional;

/**
 * The Hut Stake's and Building Plans' ghost (design list 06): while one is held, the finished hut is drawn where the
 * player looks as a see-through copy made of its real blocks ({@link GhostBlocks}), with a red box on any cell where
 * something built is in the way. The claim check happens on
 * the server when the stake goes down. Placeholder look until the design thread's art lands: plain line boxes.
 *
 * <p>Holding a Hut Stake also shows gold markers on good spots around the Totem ({@link TribeHuts#suggestions});
 * aiming near one snaps the ghost onto it, as the server snaps the stake. After staking, the ghost stays up over the
 * site, showing the blocks still to place and a "placed / total" label, until the hut is done. A builder stopped for
 * a material shows that item over its head.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class HutStakePreview {
    private HutStakePreview() {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        // AFTER_ENTITIES, where the sea flora draws: AFTER_TRANSLUCENT_BLOCKS fires from inside vanilla's section
        // renderer, which renderer mods such as Sodium replace, so there the outline never showed (0.16.0 playtest).
        // Drawing mid-way through the translucent layer's render state was fragile even without them.
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        renderSites(e, mc);
        if (CampView.on()) return; // its screen says it all
        renderWaiting(e, mc);
        if (PlannerView.on() || YardView.on()) return; // the player isn't looking at a block
        ItemStack held = mc.player.getMainHandItem();
        if (!(held.getItem() instanceof dev.primordia.neoforge.civ.TownBlueprintItem)) TieLines.after(e);
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        List<BlockPos> cells;
        Blueprint ghostBp;
        BlockPos ghostOrigin;
        int ghostTurns;
        List<BlockPos> spots = List.of();
        Blueprint spotBp = null;
        int spotTurns = 0;
        if (held.getItem() instanceof HutStakeItem) {
            TribeHuts.Stake s = held.get(TribeHuts.STAKE.get());
            Optional<Blueprint> bp = s == null ? Optional.empty() : s.blueprint();
            if (bp.isEmpty()) return;
            spots = suggestions(mc, s, bp.get());
            spotBp = bp.get();
            spotTurns = s.turns();
            ghostOrigin = HutStakeItem.origin(hit.getBlockPos(), hit.getDirection(), mc.level, spots);
            ghostBp = bp.get();
            ghostTurns = s.turns();
            cells = TribeHuts.footprint(bp.get(), ghostOrigin, s.turns());
        } else if (held.getItem() instanceof dev.primordia.neoforge.work.BuildingPlansItem) {
            // Building Plans get the same ghost (0.16.0 playtest: they showed only corner sparkles after placing).
            Optional<Blueprint> bp = dev.primordia.neoforge.work.Blueprints.get(dev.primordia.neoforge.work.BuildingPlansItem.blueprintOf(held));
            if (bp.isEmpty() || mc.player.isShiftKeyDown()) return; // sneak-use cancels a plan instead
            BlockPos origin = hit.getDirection() == net.minecraft.core.Direction.UP ? hit.getBlockPos().above() : hit.getBlockPos().relative(hit.getDirection());
            ghostOrigin = origin;
            ghostBp = bp.get();
            ghostTurns = dev.primordia.neoforge.work.Work.turnsToFace(mc.player.getDirection().getOpposite());
            cells = TribeHuts.footprint(bp.get(), origin, ghostTurns);
        } else if (held.getItem() instanceof dev.primordia.neoforge.civ.TownBlueprintItem) {
            renderTownBlueprint(e, mc, held, hit);
            return;
        } else return;

        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        // Gold markers: one flat frame around the hut's floor on each suggested spot, and a post at its anchor.
        for (BlockPos spot : spots) {
            AABB floor = null;
            for (BlockPos p : TribeHuts.footprint(spotBp, spot, spotTurns))
                if (p.getY() == spot.getY()) floor = floor == null ? new AABB(p) : floor.minmax(new AABB(p));
            if (floor != null) LevelRenderer.renderLineBox(pose, lines, floor.setMaxY(spot.getY() + 0.06), 1.0f, 0.82f, 0.25f, 0.9f);
            LevelRenderer.renderLineBox(pose, lines, new AABB(spot).deflate(0.35, 0, 0.35).setMaxY(spot.getY() + 1.6), 1.0f, 0.82f, 0.25f, 0.95f);
        }
        // Only cells where something built is in the way get a box now: red, just outside the block so it isn't hidden.
        // Everything else shows as the finished building itself, see-through (GhostBlocks).
        for (BlockPos p : cells)
            if (!TribeHuts.clearable(mc.level.getBlockState(p)))
                LevelRenderer.renderLineBox(pose, lines, new AABB(p).inflate(0.02), 1.0f, 0.25f, 0.2f, 0.9f);
        pose.popPose();
        buffers.endBatch(RenderType.lines());
        GhostBlocks.render(pose, cam, ghosts(ghostBp, ghostOrigin, ghostTurns, mc, false), GhostBlocks.ALPHA);
    }

    /**
     * The Town Blueprint's ghost: the plot under the crosshair is outlined, gold when the building can go there and red
     * when it can't (past the town's edge or already built on), and on a good plot the finished building stands on it
     * see-through. The server checks again, with the stockpile and the ground, when it is placed.
     */
    private static void renderTownBlueprint(RenderLevelStageEvent e, Minecraft mc, ItemStack held, BlockHitResult hit) {
        var plan = held.get(dev.primordia.neoforge.civ.TownBuildings.PLAN.get());
        if (plan == null) return;
        BlockPos ground = hit.getDirection() == net.minecraft.core.Direction.UP ? hit.getBlockPos().above() : hit.getBlockPos().relative(hit.getDirection());
        var plot = dev.primordia.neoforge.civ.TownBuildings.plotAt(plan.hall(), ground, dev.primordia.core.civ.CityPlan.MAX_RINGS);
        if (plot.isEmpty()) return;
        var kind = dev.primordia.neoforge.civ.TownBuildings.kindOf(held);
        // A colony's buildings fill a plot each, never a ward.
        boolean colony = mc.level.getBlockState(plan.hall()).is(dev.primordia.neoforge.voyage.Outposts.OUTPOST.get());
        var site = dev.primordia.neoforge.civ.TownBuildings.site(plan.hall(), plot.get(), kind, plan.wood(), plan.rings(), colony ? q -> true : plan::isTaken, ground.getY(),
                dev.primordia.neoforge.civ.TownBuildings.turnOf(held), held.getOrDefault(dev.primordia.neoforge.civ.TownBuildings.OWN.get(), java.util.Map.of()));
        Optional<Blueprint> bp = dev.primordia.neoforge.work.Blueprints.get(kind.id.equals(held.get(dev.primordia.neoforge.civ.TownBuildings.PACKED.get()))
                ? dev.primordia.core.civ.BuildingLevels.id(site.blueprint(), dev.primordia.neoforge.civ.TownBuildings.packedLevel(held), plot.get()) : site.blueprint());
        var built = plan.on(plot.get());
        boolean ok = plot.get().ex() < plan.rings() && plot.get().ez() < plan.rings() && !plan.isTaken(plot.get());
        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        int x0 = site.x0(), z0 = site.z0();
        AABB floor = new AABB(x0, ground.getY(), z0, x0 + site.size(), ground.getY() + 0.06, z0 + site.size());
        if (ok) LevelRenderer.renderLineBox(pose, lines, floor, 1.0f, 0.82f, 0.25f, 0.9f);
        else LevelRenderer.renderLineBox(pose, lines, floor.setMaxY(ground.getY() + 1.0), 1.0f, 0.25f, 0.2f, 0.9f);
        BlockPos origin = site.origin();
        int turns = site.turns();
        if (ok && bp.isPresent())
            for (BlockPos c : TribeHuts.footprint(bp.get(), origin, turns))
                if (!TribeHuts.clearable(mc.level.getBlockState(c)))
                    LevelRenderer.renderLineBox(pose, lines, new AABB(c).inflate(0.02), 1.0f, 0.25f, 0.2f, 0.9f);
        pose.popPose();
        buffers.endBatch(RenderType.lines());
        if (ok && bp.isPresent()) GhostBlocks.render(pose, cam, ghosts(bp.get(), origin, turns, mc, false), GhostBlocks.ALPHA);
        label(e, mc, Vec3.atBottomCenterOf(origin).add(0, (bp.map(Blueprint::sizeY).orElse(3)) + 0.8, 0),
                ok ? kind.displayName + ": " + kind.materials + " materials" + (kind.money() > 0 ? ", " + dev.primordia.neoforge.client.ui.Tidepool.money(kind.money()) : "")
                        : built.isPresent() ? stands(built.get(), kind) : "Past your town's edge", ok ? 0xFFFFE7A3 : 0xFFFF8060);
        if (!ok) {
            if (built.isPresent()) TieLines.after(e); // just placed, and the next blueprint is in hand
            return;
        }
        var placed = plan.placed();
        double y = (bp.map(Blueprint::sizeY).orElse(3)) + 0.5;
        String district = dev.primordia.core.civ.TownEffects.districtFor(placed, plot.get().quarter(), kind).map(d -> d.displayName + " district"
                + (site.ward() ? ", fills the ward" : "")).orElse("");
        if (!district.isEmpty()) label(e, mc, Vec3.atBottomCenterOf(origin).add(0, y, 0), district, 0xFFD8D0B8);
        var stands = site.ward() ? site.plot().ward().orElse(List.of(site.plot())) : List.of(site.plot());
        if (!colony) TieLines.point(e, mc, plan.hall(), placed, stands, kind, plan.rings(), ground.getY());
        for (var link : dev.primordia.core.civ.TownEffects.links(placed, stands, kind, plan.rings())) {
            y -= 0.3;
            List<String> gives = new java.util.ArrayList<>();
            if (link.cheer() != 0) gives.add(dev.primordia.neoforge.client.ui.Tidepool.tr("town.link.mood", signed(link.cheer())));
            int money = dev.primordia.core.civ.CivTuning.money(link.credits() + link.trade());
            if (money > 0) gives.add(dev.primordia.neoforge.client.ui.Tidepool.tr("town.link.money", dev.primordia.neoforge.client.ui.Tidepool.money(money)));
            label(e, mc, Vec3.atBottomCenterOf(origin).add(0, y, 0), String.join(", ", gives) + ": " + link.text(),
                    link.cheer() + link.trade() + link.credits() >= 0 ? 0xFF8CE08C : 0xFFFF8060);
        }
    }

    /** What a built plot says: what stands there, and that the same blueprint raises it. */
    private static String stands(dev.primordia.core.civ.TownBuilding.Placed b, dev.primordia.core.civ.TownBuilding held) {
        String is = b.kind().displayName + (b.level() > 1 ? ", level " + b.level() : "");
        return b.kind() == held && dev.primordia.core.civ.BuildingLevels.next(held, b.level()).isPresent() ? is + ": use it here to raise it" : is + " stands here";
    }

    private static String signed(double n) {
        return (n > 0 ? "+" : "") + (n == Math.rint(n) ? String.valueOf((int) n) : String.valueOf(n));
    }

    /**
     * The finished building's blocks at {@code origin}, turned. With {@code missingOnly}, blocks already right in the
     * world are left out (a site under construction shows only what is still to come).
     */
    static List<GhostBlocks.Ghost> ghosts(Blueprint bp, BlockPos origin, int turns, Minecraft mc, boolean missingOnly) {
        List<GhostBlocks.Ghost> out = new java.util.ArrayList<>();
        for (Blueprint.Placement p : dev.primordia.neoforge.work.Building.steps(bp, turns)) {
            if (p.isAir()) continue;
            Optional<net.minecraft.world.level.block.state.BlockState> want = dev.primordia.neoforge.work.Building.stateOf(p.block());
            if (want.isEmpty()) continue;
            BlockPos at = origin.offset(p.x(), p.y(), p.z());
            if (missingOnly && mc.level.getBlockState(at).is(want.get().getBlock())) continue;
            out.add(new GhostBlocks.Ghost(at, dev.primordia.neoforge.tribe.Land.of(mc.level, at, want.get())));
        }
        return out;
    }

    // ---- suggested spots (cached: they only change when the ground or the stake does) ------------------------------

    private static TribeHuts.Stake spotsFor;
    private static long spotsAt = -100;
    private static List<BlockPos> spotsCache = List.of();

    private static List<BlockPos> suggestions(Minecraft mc, TribeHuts.Stake s, Blueprint bp) {
        long now = mc.level.getGameTime();
        if (s.equals(spotsFor) && now - spotsAt < 20) return spotsCache;
        spotsFor = s;
        spotsAt = now;
        var tribe = ClientTribes.tribe(s.tribe());
        if (tribe.isEmpty()) return spotsCache = List.of();
        List<BlockPos> taken = new java.util.ArrayList<>();
        for (var site : ClientTribes.view().sites()) taken.add(site.origin());
        return spotsCache = TribeHuts.suggestions(mc.level, tribe.get().totem(), bp, s.turns(), taken);
    }

    // ---- hut sites: the ghost stays up while builders work -------------------------------------------------------

    /** Sites farther than this aren't drawn. */
    private static final double SITE_RANGE = 64;

    private static void renderSites(RenderLevelStageEvent e, Minecraft mc) {
        var sites = ClientTribes.view().sites();
        if (sites.isEmpty()) return;
        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        for (var site : sites) {
            if (site.origin().distToCenterSqr(cam) > SITE_RANGE * SITE_RANGE) continue;
            Optional<Blueprint> bp = dev.primordia.neoforge.work.Blueprints.get(site.blueprint());
            if (bp.isEmpty()) continue;
            int top = site.origin().getY();
            for (Blueprint.Placement p : dev.primordia.neoforge.work.Building.steps(bp.get(), site.turns()))
                if (!p.isAir()) top = Math.max(top, site.origin().getY() + p.y());
            // The blocks still to place, as a fainter ghost of the finished hut.
            GhostBlocks.render(pose, cam, ghosts(bp.get(), site.origin(), site.turns(), mc, true), GhostBlocks.ALPHA * 0.6f);
            String title = bp.get().name() + "  " + site.placed() + " / " + site.total();
            Vec3 at = Vec3.atBottomCenterOf(site.origin()).add(0, top - site.origin().getY() + 2.2, 0);
            label(e, mc, at, title, 0xFFFFFFFF);
            if (!site.waitingFor().isEmpty())
                label(e, mc, at.add(0, -0.3, 0), dev.primordia.neoforge.util.Notify.text("civ.hut_stake.needs_at_totem", itemName(site.waitingFor())).getString(), 0xFFFF8060);
        }
    }

    // ---- a creature that can't work shows why over its head ------------------------------------------------------

    /** Within this range the reason's words show under its mark; further out only the icon and mark. */
    static final double STATUS_WORDS_RANGE = 8;

    /**
     * Draws each creature's most urgent {@link dev.primordia.core.companion.StatusBoard} reason over its head: an icon
     * (the item a builder needs, food for a hungry tribe), a mark coloured by how urgent it is, and up close the words.
     */
    private static void renderWaiting(RenderLevelStageEvent e, Minecraft mc) {
        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        boolean any = false;
        for (net.minecraft.world.entity.Entity ent : mc.level.entitiesForRendering()) {
            if (!(ent instanceof dev.primordia.neoforge.entity.CreatureEntity c)) continue;
            var status = c.status();
            if (status.isNone() || c.distanceToSqr(cam) > 32 * 32) continue;
            ItemStack icon = statusIcon(status);
            Vec3 at = c.getPosition(pt).add(0, c.getBbHeight() + 0.7 + Math.sin((c.tickCount + pt) / 8.0) * 0.06, 0);
            if (!icon.isEmpty()) {
                pose.pushPose();
                pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
                pose.mulPose(e.getCamera().rotation());
                pose.scale(0.5f, 0.5f, 0.5f);
                mc.getItemRenderer().renderStatic(icon, net.minecraft.world.item.ItemDisplayContext.FIXED, 0xF000F0,
                        net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, c.getId());
                pose.popPose();
                any = true;
            }
            boolean blocking = status.reason().priority == dev.primordia.core.companion.StatusBoard.Priority.BLOCKING;
            int colour = blocking ? 0xFFFF6040 : 0xFFFFC040;
            label(e, mc, at.add(0, icon.isEmpty() ? 0 : 0.38, 0), icon.isEmpty() ? "?" : "!", colour);
            if (c.distanceToSqr(cam) < STATUS_WORDS_RANGE * STATUS_WORDS_RANGE)
                label(e, mc, at.add(0, -0.3, 0), statusWords(status), colour);
        }
        if (any) buffers.endBatch();
    }

    private static ItemStack statusIcon(dev.primordia.core.companion.StatusBoard.Entry status) {
        return switch (status.reason()) {
            case NEEDS_ITEM -> {
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.tryParse(status.detail()));
                yield item == net.minecraft.world.item.Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
            }
            case HUNGRY -> new ItemStack(net.minecraft.world.item.Items.COOKED_BEEF);
            case CANT_REACH -> ItemStack.EMPTY;
            case MOOD -> new ItemStack(switch (dev.primordia.core.civ.mood.TownMood.Source.byId(status.detail()).orElse(dev.primordia.core.civ.mood.TownMood.Source.LINKS)) {
                case FOOD -> net.minecraft.world.item.Items.BREAD;
                case HOMES -> net.minecraft.world.item.Items.RED_BED;
                case LEISURE -> net.minecraft.world.item.Items.NOTE_BLOCK;
                case SAFETY, WAYS -> net.minecraft.world.item.Items.SHIELD;
                default -> net.minecraft.world.item.Items.BRICKS;
            });
            case STUCK -> new ItemStack(switch (dev.primordia.core.job.Reason.code(status.detail())) {
                case dev.primordia.core.job.Reason.NOTHING_RIPE -> net.minecraft.world.item.Items.WHEAT_SEEDS;
                case dev.primordia.core.job.Reason.NO_PREY -> net.minecraft.world.item.Items.BONE;
                case dev.primordia.core.job.Reason.STORE_FULL -> net.minecraft.world.item.Items.CHEST;
                case dev.primordia.core.job.Reason.NO_PLANS -> net.minecraft.world.item.Items.PAPER;
                case dev.primordia.core.job.Reason.NO_ROUTE -> net.minecraft.world.item.Items.COMPASS;
                default -> net.minecraft.world.item.Items.CLOCK;
            });
        };
    }

    private static String statusWords(dev.primordia.core.companion.StatusBoard.Entry status) {
        if (status.reason() == dev.primordia.core.companion.StatusBoard.Reason.STUCK)
            return dev.primordia.neoforge.client.ui.Tidepool.tr("jobs.waiting", TotemScreen.reasonText(status.detail()));
        if (status.reason() == dev.primordia.core.companion.StatusBoard.Reason.MOOD)
            return dev.primordia.neoforge.client.ui.Tidepool.tr("town.mood.want." + status.detail());
        return status.reason() == dev.primordia.core.companion.StatusBoard.Reason.NEEDS_ITEM
                ? net.minecraft.network.chat.Component.translatable(status.reason().key(), itemName(status.detail())).getString()
                : net.minecraft.network.chat.Component.translatable(status.reason().key()).getString();
    }

    // ---- floating text ---------------------------------------------------------------------------------------------

    static void label(RenderLevelStageEvent e, Minecraft mc, Vec3 at, String text, int colour) { label(e, mc, at, text, colour, 0.025f); }

    static void label(RenderLevelStageEvent e, Minecraft mc, Vec3 at, String text, int colour, float size) {
        Vec3 cam = e.getCamera().getPosition();
        PoseStack pose = e.getPoseStack();
        pose.pushPose();
        pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
        pose.mulPose(e.getCamera().rotation());
        pose.scale(size, -size, size);
        var font = mc.font;
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        float x = -font.width(text) / 2f;
        font.drawInBatch(text, x, 0, colour, false, pose.last().pose(), buffers, net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH,
                0x55000000, 0xF000F0);
        pose.popPose();
        buffers.endBatch();
    }

    /** "minecraft:oak_planks" → "Oak Planks", in the player's language. */
    private static String itemName(String id) {
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.tryParse(id));
        return item == net.minecraft.world.item.Items.AIR ? id : net.minecraft.network.chat.Component.translatable(item.getDescriptionId()).getString();
    }
}
