package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.anim.BodyMesher.ArmourSlot;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.look.Barding;
import dev.primordia.core.look.BardingPainter;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.WearPoints;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.look.CreatureLooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.world.item.component.DyedItemColor;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws worn armour on a creature body (docs/creature-armour.md): each piece is cut to the body once ({@link Barding}), painted in the
 * colours of the armour's own texture ({@link BardingPainter}), and then only moved. So iron looks like iron, and modded armour works.
 */
public final class ArmourRenderer {
    private ArmourRenderer() {}

    /** Default leather colour, as vanilla uses. */
    static final int LEATHER = 0xFFA06540;
    /** How many cut pieces are kept: the least recently drawn go first. */
    private static final int MAX = 256;
    private static final ArmourSlot[] SLOTS = ArmourSlot.values();
    private static final int[] PLAIN = {0x3A3A3A, 0x5C5C5C, 0x808080, 0xA2A2A2, 0xC6C6C6, 0xF0F0F0};

    /** A piece on a body. The look is compared as the one object it is. */
    private record Key(CreatureLook look, ArmourSlot slot, ArmorMaterial material, int dye, @Nullable ResourceLocation trim) {}

    private record Made(Barding.Piece piece, @Nullable ResourceLocation texture) {}

    private static final Map<Key, Made> MADE = new LinkedHashMap<>(16, 0.75f, true);
    private static int counter;

    static EquipmentSlot equipment(ArmourSlot slot) {
        return switch (slot) {
            case HEAD -> EquipmentSlot.HEAD;
            case CHEST -> EquipmentSlot.CHEST;
            case LEGS -> EquipmentSlot.LEGS;
            case FEET -> EquipmentSlot.FEET;
        };
    }

    /** Whether armour worn there is drawn. */
    static boolean shown(LivingEntity entity, EquipmentSlot slot) {
        return entity.getItemBySlot(slot).getItem() instanceof ArmorItem a && a.getEquipmentSlot() == slot && PrimordiaConfig.get(PrimordiaClientConfig.SHOW_ARMOUR);
    }

    /** @param wear what armour hangs on in this pose; without it, or without a look, none is drawn */
    public static void render(LivingEntity entity, CreatureRig rig, @Nullable CreatureLook look, @Nullable WearPoints wear, PoseStack.Pose last, MultiBufferSource buffers, int light, int overlay) {
        if (look == null || wear == null) return;
        for (ArmourSlot slot : SLOTS) {
            if (!shown(entity, equipment(slot))) continue;
            ItemStack stack = entity.getItemBySlot(equipment(slot));
            Made made = made(look, rig, slot, stack);
            if (made.texture == null) continue;
            List<OrientedBox> boxes = made.piece.in(wear);
            draw(buffers.getBuffer(RenderType.armorCutoutNoCull(made.texture)), last, boxes, made.piece, light, overlay);
            if (stack.hasFoil()) draw(buffers.getBuffer(RenderType.armorEntityGlint()), last, boxes, made.piece, light, overlay);
        }
    }

    private static void draw(VertexConsumer vc, PoseStack.Pose last, List<OrientedBox> boxes, Barding.Piece piece, int light, int overlay) {
        for (OrientedBox b : boxes) CreatureRenderer.drawSkinned(vc, last, b, piece.w(), piece.h(), light, overlay);
    }

    private static Made made(CreatureLook look, CreatureRig rig, ArmourSlot slot, ItemStack stack) {
        ArmorMaterial material = ((ArmorItem) stack.getItem()).getMaterial().value();
        boolean dyed = !material.layers().isEmpty() && material.layers().getFirst().dyeable();
        ArmorTrim trim = stack.get(DataComponents.TRIM);
        Key key = new Key(look, slot, material, dyed ? DyedItemColor.getOrDefault(stack, LEATHER) & 0xFFFFFF : 0xFFFFFF, trim == null ? null : palette(trim, (ArmorItem) stack.getItem()));
        Made made = MADE.get(key);
        if (made != null) return made;
        Barding.Style style = style(material, dyed);
        CreatureRig.Motion still = new CreatureRig.Motion(0, 0, 0, 0);
        CreatureLook.Mesh rest = look.mesh(CreatureLooks.PARTS, rig, rig.pose(still, CreatureRig.FLAT, look.lift()), still, 0, FaceInput.NONE);
        Barding.Piece piece = Barding.cut(rest.boxes(), rest.wear(), slot, style);
        made = new Made(piece, piece.plates().isEmpty() ? null : CreatureLooks.register("creature_armour/" + counter++, BardingPainter.paint(piece, style, colours(material, slot, key))));
        MADE.put(key, made);
        if (MADE.size() > MAX) {
            Iterator<Made> it = MADE.values().iterator();
            release(it.next());
            it.remove();
        }
        return made;
    }

    private static BardingPainter.Colours colours(ArmorMaterial material, ArmourSlot slot, Key key) {
        boolean inner = slot == ArmourSlot.LEGS;
        List<ArmorMaterial.Layer> layers = material.layers();
        int[] tones = layers.isEmpty() ? null : tones(layers.getFirst().texture(inner), key.dye), edge = key.trim == null ? null : tones(key.trim, 0xFFFFFF);
        if (tones == null) tones = PLAIN;
        // What lies over a dyed layer and takes no dye: our own Hide's beads and feathers.
        int[] beads = layers.size() > 1 && !layers.get(1).dyeable() ? tones(layers.get(1).texture(inner), 0xFFFFFF) : null;
        return new BardingPainter.Colours(tones, edge == null ? tones : edge, beads);
    }

    private static final Map<Key, dev.primordia.core.body.BodyBar.Plate> PLATES = new java.util.HashMap<>();

    /** A piece as it lies on the body over the hotbar ({@link BodyHud}): worked as it is on the creature, and in the same colours. Null for what is no armour. */
    @Nullable
    static dev.primordia.core.body.BodyBar.Plate plate(ItemStack stack, boolean worn) {
        if (!(stack.getItem() instanceof ArmorItem a)) return null;
        ArmorMaterial material = a.getMaterial().value();
        boolean dyed = !material.layers().isEmpty() && material.layers().getFirst().dyeable();
        Key key = new Key(null, a.getEquipmentSlot() == EquipmentSlot.LEGS ? ArmourSlot.LEGS : ArmourSlot.CHEST, material, dyed ? DyedItemColor.getOrDefault(stack, LEATHER) & 0xFFFFFF : 0xFFFFFF, null);
        var made = PLATES.computeIfAbsent(key, k -> new dev.primordia.core.body.BodyBar.Plate(style(material, dyed), colours(material, k.slot, k).tones(), false));
        return worn ? new dev.primordia.core.body.BodyBar.Plate(made.style(), made.tones(), true) : made;
    }

    /** The colours of a trim, a shade darker on armour of its own metal, as Minecraft has it. */
    private static ResourceLocation palette(ArmorTrim trim, ArmorItem on) {
        var m = trim.material().value();
        return ResourceLocation.withDefaultNamespace("textures/trims/color_palettes/" + m.overrideArmorMaterials().getOrDefault(on.getMaterial(), m.assetName()) + ".png");
    }

    @Nullable
    private static int[] tones(ResourceLocation texture, int dye) {
        var found = Minecraft.getInstance().getResourceManager().getResource(texture);
        if (found.isEmpty()) return null;
        try (var in = found.get().open(); NativeImage n = NativeImage.read(in)) {
            Img img = new Img(n.getWidth(), n.getHeight());
            for (int y = 0; y < img.h(); y++) for (int x = 0; x < img.w(); x++) {
                int c = n.getPixelRGBA(x, y); // alpha, blue, green, red
                img.set(x, y, c & 0xFF00FF00 | (c & 255) << 16 | c >> 16 & 255);
            }
            return BardingPainter.tones(img, dye);
        } catch (IOException e) {
            return null;
        }
    }

    /** How a material is worked, by the name of its texture. One nobody knows is leather if it takes dye, and plate if not. */
    private static Barding.Style style(ArmorMaterial material, boolean dyed) {
        String name = material.layers().isEmpty() ? "" : material.layers().getFirst().texture(false).toString();
        name = name.substring(name.lastIndexOf('/') + 1);
        return Barding.Style.of(name.replaceAll("_layer_.*", ""), dyed);
    }

    private static void release(Made m) {
        if (m.texture != null) Minecraft.getInstance().getTextureManager().release(m.texture);
    }

    /** Forgets every piece: the bodies or the textures they were made from have changed. Call it on the game's own thread. */
    public static void clear() {
        MADE.values().forEach(ArmourRenderer::release);
        MADE.clear();
        PLATES.clear();
    }
}
