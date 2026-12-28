package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.math.Axis;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.journal.RulersPage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;

import java.util.HashMap;
import java.util.Map;

/** How the journal's Rulers tab draws who it tells of: a leader in cloak and crown as they are met in the world, and a civilization's banner. */
final class JournalRulers {
    private JournalRulers() {}

    /** Those drawn since the journal was opened, by the leader they are. */
    private static final Map<RulersPage.Leader, CreatureEntity> BODIES = new HashMap<>();

    /** Lets go of them: they belong to the world the player is in. */
    static void forget() { BODIES.clear(); }

    private static CreatureEntity body(RulersPage.Leader l) {
        Minecraft mc = Minecraft.getInstance();
        if (l.body().isEmpty() || mc.level == null || mc.player == null) return null;
        return BODIES.computeIfAbsent(l, k -> {
            CreatureEntity c = Primordia.CREATURE.get().create(mc.level);
            if (c == null) return null;
            c.setGenome(k.body().get());
            c.setDress(k.dress());
            c.setId(-7091);
            return c;
        });
    }

    /** Draws a leader standing on the line {@code feet}, turned by {@code turned} degrees from the three-quarter front. */
    static void draw(GuiGraphics g, RulersPage.Leader l, int cx, int feet, int tall, float turned) {
        CreatureEntity c = body(l);
        if (c == null) return;
        TroopLooks.Look look = TroopLooks.of(c);
        if (look == null || look.rig() == null) return;
        c.setPos(Minecraft.getInstance().player.position()); // near, so that it is drawn with all there is to see
        float yaw = -(dev.primordia.neoforge.client.ui.CreaturePortrait.FRONT + turned), scale = (float) (tall * 0.85 / look.rig().viewSize());
        c.yHeadRot = c.yHeadRotO = yaw;
        g.flush();
        var ps = g.pose();
        ps.pushPose();
        ps.translate(cx, feet, 150);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-10));
        Lighting.setupForEntityInInventory();
        CreatureRenderer.renderOn(CreatureRig.FLAT, c, look.genome(), look.rig(), new CreatureRig.Motion(0, Util.getMillis() / 1000.0, 0, 0), 0, yaw, 1, ps, g.bufferSource(), LightTexture.FULL_BRIGHT);
        g.flush();
        Lighting.setupFor3DItems();
        ps.popPose();
    }

    /** A banner in a civilization's colour, {@code size} high, with its middle at (cx, cy). */
    static void banner(GuiGraphics g, int cx, int cy, int size, int rgb) {
        int px = Math.max(1, size / 14), w = size * 5 / 7, x = cx - w / 2, y = cy - size / 2, colour = 0xFF000000 | rgb, dark = 0xFF000000 | rgb >> 1 & 0x7F7F7F;
        g.fill(x - 2 * px, y - px, x + w + 2 * px, y + 2 * px, 0xFF1A0F0A);
        g.fill(x - px, y, x + w + px, y + px, 0xFFC8924A);
        g.fill(x - px, y + px, x + w + px, y + size - 2 * px, 0xFF1A0F0A);
        g.fill(x, y + 2 * px, x + w, y + size - 3 * px, colour);
        g.fill(x + w - 2 * px, y + 2 * px, x + w, y + size - 3 * px, dark);
        // Its foot is cut in two tails.
        for (int side = 0; side < 2; side++) {
            int from = side == 0 ? x : x + w - w / 3;
            g.fill(from - px, y + size - 3 * px, from + w / 3 + px, y + size + px, 0xFF1A0F0A);
            g.fill(from, y + size - 3 * px, from + w / 3, y + size, side == 0 ? colour : dark);
        }
    }
}
