package dev.primordia.neoforge.client;

import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;
import dev.primordia.core.field.FieldWork;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.FieldDefences;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.FieldDefencesPayload;
import dev.primordia.neoforge.network.FieldSidesPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Laying defences before the horn (docs/battlefields.md, "Defences"): where the one in hand would stand, how many are laid, and each side's colour on its barricades. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class BattleDefences {
    private BattleDefences() {}

    /** The cloth of one that stands on no battlefield, and what the one in hand is tinted with where it can be laid and where it can't. */
    private static final int CLOTH = 0xB08D5B, YES = 0xE4FF70, NO = 0xFF6A5A;
    /** Blocks above or below the one looked at that the ends of a row may stand. */
    private static final int STEP = 1;

    @Nullable private static FieldDefencesPayload told;
    private static int ours = CLOTH, theirs = CLOTH;

    static void accept(FieldDefencesPayload msg) {
        boolean first = told == null || told.middle() != msg.middle();
        told = msg;
        if (first) anew();
    }

    static void accept(FieldSidesPayload msg) {
        ours = msg.ours().colour();
        theirs = msg.theirs().colour();
        anew();
    }

    /** The other side's stood there before the colours were known: only what lies round the two fronts is drawn anew. */
    private static void anew() {
        Minecraft mc = Minecraft.getInstance();
        if (told == null || mc.level == null) return;
        int front = told.size().between / 2, deep = front + FieldSize.ZONE_DEEP, half = FieldSize.ZONE_HALF;
        for (FieldSide s : new FieldSide[]{told.side(), told.side().across()}) {
            int x = told.middle() + s.x * front, z = s.z * front, toX = told.middle() + s.x * deep, toZ = s.z * deep, asideX = Math.abs(s.z) * half, asideZ = Math.abs(s.x) * half;
            mc.levelRenderer.setBlocksDirty(Math.min(x, toX) - asideX, 56, Math.min(z, toZ) - asideZ, Math.max(x, toX) + asideX, 96, Math.max(z, toZ) + asideZ);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        var level = Minecraft.getInstance().level;
        if (told != null && (level == null || !FieldLevel.is(level.dimension()))) {
            told = null;
            ours = theirs = CLOTH;
        }
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Colours {
        @SubscribeEvent
        public static void blocks(RegisterColorHandlersEvent.Block e) {
            e.register((state, level, pos, tint) -> 0xFF000000 | cloth(pos), FieldDefences.BARRICADE.get());
        }

        @SubscribeEvent
        public static void items(RegisterColorHandlersEvent.Item e) {
            e.register((stack, tint) -> 0xFF000000 | CLOTH, FieldDefences.BARRICADE_ITEM.get());
        }
    }

    private static int cloth(@Nullable BlockPos pos) {
        FieldDefencesPayload t = told; // asked from the threads that build chunks
        if (t == null || pos == null) return CLOTH;
        return (pos.getX() - t.middle()) * t.side().x + pos.getZ() * t.side().z > 0 ? ours : theirs;
    }

    // ---- where it would stand ---------------------------------------------------------------------------------

    /** Which kind the player holds and may lay now, or null. */
    @Nullable
    private static FieldWork.Kind held(Minecraft mc) {
        return told == null || !BattleHud.forming() || mc.player == null ? null : FieldDefences.held(mc.player.getMainHandItem()).or(() -> FieldDefences.held(mc.player.getOffhandItem())).orElse(null);
    }

    @SubscribeEvent
    public static void ghost(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || CampView.picture() || told == null) return;
        Minecraft mc = Minecraft.getInstance();
        FieldWork.Kind kind = held(mc);
        if (kind == null || mc.options.hideGui || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK || mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof FieldDefences.Row) return;
        BlockPos at = mc.level.getBlockState(hit.getBlockPos()).canBeReplaced() ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
        FieldWork w = new FieldWork(kind, told.side(), at.getX() - told.middle(), at.getZ(), FieldWork.way(mc.player.getYRot()));
        boolean may = w.inZone(told.size()) && told.laid() < FieldWork.most(told.size());
        List<GhostBlocks.Ghost> parts = new ArrayList<>();
        for (int i = 0; i < FieldWork.LONG; i++) {
            BlockPos p = foot(mc, new BlockPos(told.middle() + w.x(i), at.getY(), w.z(i)));
            may &= p != null;
            parts.add(new GhostBlocks.Ghost(p != null ? p : new BlockPos(told.middle() + w.x(i), at.getY(), w.z(i)), FieldDefences.state(w, i)));
        }
        GhostBlocks.render(e.getPoseStack(), e.getCamera().getPosition(), parts, 0.6f, may ? YES : NO);
    }

    /** The open block over the ground at or near a height, or null. */
    @Nullable
    private static BlockPos foot(Minecraft mc, BlockPos near) {
        for (int up : new int[]{0, -STEP, STEP}) {
            BlockPos p = near.above(up);
            BlockState s = mc.level.getBlockState(p);
            if (s.canBeReplaced() && s.getFluidState().isEmpty() && mc.level.getBlockState(p.below()).isSolid()) return p;
        }
        return null;
    }

    // ---- words ------------------------------------------------------------------------------------------------

    /** How many are laid, for whoever has any to lay, and with one in hand which button does what. */
    static void draw(Fine f, Minecraft mc) {
        if (told == null || mc.screen != null || BattleOrdersClient.showsOrders()) return;
        FieldWork.Kind kind = held(mc);
        if (kind == null && told.laid() == 0 && mc.player.getInventory().items.stream().noneMatch(BattleDefences::is)) return;
        double c = f.w / 2, y = f.h * (1 - 22.0 / mc.getWindow().getGuiScaledHeight()) - 12; // right over the hotbar
        int most = FieldWork.most(told.size());
        f.say(Component.literal(Tidepool.tr("battle.defences.laid", told.laid(), most)), c, y, told.laid() < most ? Fine.NEWS : 0xFFC9C2B2, 0.5);
        if (kind == null) return;
        String lay = Tidepool.tr("battle.defences.lay"), take = Tidepool.tr("battle.defences.take"), use = button(mc.options.keyUse, "right"), hit = button(mc.options.keyAttack, "left");
        double x = Math.round(c - (Fine.keyWide(use) + Tidepool.font().width(lay) + Fine.keyWide(hit) + Tidepool.font().width(take) + 20) / 2.0);
        x += key(f, use, lay, x, y - 15) + 12;
        key(f, hit, take, x, y - 15);
    }

    /** "Right click", or whatever key it has been moved to. */
    private static String button(KeyMapping key, String usual) {
        return key.isDefault() && !Touch.on() ? Tidepool.tr("battle.key." + usual) : key.getTranslatedKeyMessage().getString();
    }

    private static boolean is(ItemStack s) {
        return FieldDefences.held(s).isPresent();
    }

    private static double key(Fine f, String key, String says, double x, double y) {
        double wide = f.key(key, x, y, false) + 4;
        f.say(Component.literal(says), x + wide, y + 1, 0xFFC9C2B2, 0);
        return wide + Tidepool.font().width(says);
    }
}
