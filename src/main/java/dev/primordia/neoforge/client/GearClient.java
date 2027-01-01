package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.GearMesh;
import dev.primordia.core.voyage.GearRules;
import dev.primordia.core.voyage.GearRules.Kind;
import dev.primordia.core.voyage.GearRules.Slot;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.CaptainGear;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * Captain's gear, client side: what players wear (drawn on their bodies), the jump pack and the glider (a player's own client
 * moves them), the small row by the hotbar, and the three slots by the armour in the inventory.
 */
public final class GearClient {
    private GearClient() {}

    /** What each player in sight wears, by entity id. */
    private static final Map<Integer, Map<Kind, Integer>> WORN = new HashMap<>();
    private static int charge, rest, jumped, aloft;
    private static boolean held;

    public static void receive(CaptainGear.Shown msg) {
        Map<Kind, Integer> m = new EnumMap<>(Kind.class);
        for (Kind k : Kind.values()) if (msg.tag().contains(k.id)) m.put(k, msg.tag().getInt(k.id));
        WORN.put(msg.entity(), m);
        if (msg.tag().contains("Charge")) {
            charge = msg.tag().getInt("Charge");
            rest = msg.tag().getInt("Rest");
        }
    }

    private static Map<Kind, Integer> worn(Entity e) {
        return e == null ? Map.of() : WORN.getOrDefault(e.getId(), Map.of());
    }

    /** The helper the player wears, or null: it is one of their moves ({@link Moves}). */
    @org.jetbrains.annotations.Nullable
    static Kind helperWorn() {
        for (Kind k : worn(Minecraft.getInstance().player).keySet()) if (k.slot == Slot.HELPER) return k;
        return null;
    }

    static net.minecraft.network.chat.Component helperName() { return stack(helperWorn(), worn(Minecraft.getInstance().player).get(helperWorn())).getHoverName(); }

    /** Ticks it rests after use, and how many are left. */
    static int helperRests() {
        Kind k = helperWorn();
        return k == null ? 0 : GearRules.rest(k, worn(Minecraft.getInstance().player).get(k));
    }

    static int helperLeft() { return rest * 20; }

    /** Whether a press of Jump in the air is a worn pack's. */
    static boolean takesJump(LocalPlayer p) { return CaptainGear.moves(p) && worn(p).containsKey(Kind.JUMP_PACK); }

    static void useHelper() {
        PacketDistributor.sendToServer(new CaptainGear.Act(CaptainGear.Act.HELP));
    }

    // ---- moving ------------------------------------------------------------------------------------------------

    /** In the air, a press of Jump fires the pack, and Jump held spreads the glider. */
    static void move(LocalPlayer p) {
        boolean jump = p.input.jumping, pressed = jump && !held;
        held = jump;
        aloft = p.onGround() ? 0 : aloft + 1;
        if (p.onGround()) jumped = 0;
        if (aloft < 3 || !CaptainGear.moves(p) || p.onClimbable() || p.isFallFlying()) return;
        Map<Kind, Integer> on = worn(p);
        int pack = on.getOrDefault(Kind.JUMP_PACK, 0), glider = on.getOrDefault(Kind.GLIDER, 0);
        // A creative player's second jump is for flying, and an elytra's is for its wings.
        if (pack > 0 && pressed && !WingsClient.takesJump(p) && jumped < GearRules.jumps(pack) && !p.getAbilities().mayfly && !p.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
            jumped++;
            Vec3 v = p.getDeltaMovement();
            p.setDeltaMovement(v.x, Math.max(v.y, GearRules.lift(pack)), v.z);
            p.resetFallDistance();
            PacketDistributor.sendToServer(new CaptainGear.Act(CaptainGear.Act.JUMP));
        }
        Vec3 v = p.getDeltaMovement();
        if (glider > 0 && jump && !dev.primordia.neoforge.form.Wings.isGliding(p) && !p.isShiftKeyDown() && v.y < -0.1) {
            Vec3 look = p.getLookAngle(), flat = new Vec3(look.x, 0, look.z);
            double hx = v.x, hz = v.z;
            if (flat.lengthSqr() > 1e-6) {
                flat = flat.normalize();
                if (hx * flat.x + hz * flat.z < GearRules.carry(glider)) {
                    hx += flat.x * 0.04;
                    hz += flat.z * 0.04;
                }
            }
            p.setDeltaMovement(hx, Math.max(v.y, -GearRules.sink(glider)), hz);
            p.resetFallDistance();
        }
    }

    // ---- on the body -------------------------------------------------------------------------------------------

    static void render(Player p, CreatureRig rig, CreatureRig.Pose pose, PoseStack.Pose last, MultiBufferSource buffers, ResourceLocation skin, int light, int overlay) {
        Map<Kind, Integer> on = worn(p);
        if (on.isEmpty()) return;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(skin));
        boolean open = !p.onGround() && p.getY() < p.yo;
        on.forEach((k, tier) -> {
            for (GearMesh.Piece b : GearMesh.boxes(k, tier, rig, pose, open)) CreatureRenderer.drawBox(vc, last, b.box(), 0xFF000000 | b.rgb(), light, overlay);
        });
    }

    // ---- on the screen -----------------------------------------------------------------------------------------

    /** What is worn, right of the hotbar: the shield's charge, the jumps left and the helper's rest. */
    private static void hud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.player.isSpectator() || mc.player.isPassenger()) return;
        Map<Kind, Integer> on = worn(mc.player);
        int x = g.guiWidth() / 2 + 118, y = g.guiHeight() - 19;
        for (var e : on.entrySet()) {
            Kind k = e.getKey();
            int n = switch (k) {
                case SHIELD_BAND -> charge;
                case JUMP_PACK -> GearRules.jumps(e.getValue()) - jumped;
                case MENDER, PACK_CALLER -> rest;
                default -> 0;
            };
            if (x + 16 > g.guiWidth()) return;
            g.renderItem(stack(k, e.getValue()), x, y);
            boolean resting = k.slot == Slot.HELPER && rest > 0;
            if (resting) g.fill(x, y, x + 16, y + 16, 200, 0x90000000);
            if (n > 0) {
                String s = String.valueOf(n);
                g.pose().pushPose();
                g.pose().translate(0, 0, 250);
                g.drawString(mc.font, s, x + 17 - mc.font.width(s), y + 9, resting ? 0xFFB0B0B0 : 0xFFFFFFFF, true);
                g.pose().popPose();
            }
            x += 18;
        }
    }

    private static final Map<String, ItemStack> STACKS = new HashMap<>();

    private static ItemStack stack(Kind k, int tier) {
        return STACKS.computeIfAbsent(k.id + tier, i -> CaptainGear.of(k, tier));
    }

    /** The name an empire's Shipyard shows for "gear:kind:tier". */
    static ItemStack good(String id) {
        String[] f = id.split(":");
        return Kind.byId(f.length == 3 ? f[1] : "").map(k -> stack(k, Integer.parseInt(f[2]))).orElse(ItemStack.EMPTY);
    }

    /** What a piece does, as its tooltip says it. */
    static String about(ItemStack s) {
        var lines = new java.util.ArrayList<Component>();
        s.getItem().appendHoverText(s, net.minecraft.world.item.Item.TooltipContext.EMPTY, lines, net.minecraft.world.item.TooltipFlag.NORMAL);
        return String.join("\n", lines.stream().map(Component::getString).toList());
    }

    /** One gear slot, left of the armour in the survival inventory. */
    private static final class SlotButton extends AbstractWidget {
        private final InventoryScreen screen;
        private final Slot slot;

        SlotButton(InventoryScreen screen, Slot slot) {
            super(0, 0, 18, 18, Component.translatable("primordia.gear.slot." + slot.name().toLowerCase(java.util.Locale.ROOT)));
            this.screen = screen;
            this.slot = slot;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            // The recipe book moves the inventory over, and lies where the slots are.
            active = !screen.getRecipeBookComponent().isVisible();
            if (!active) return;
            setPosition(screen.getGuiLeft() - 20, screen.getGuiTop() + 7 + slot.ordinal() * 18);
            g.fill(getX() - 1, getY() - 1, getX() + 19, getY() + 19, 0xFF373737);
            g.fill(getX(), getY(), getX() + 18, getY() + 18, 0xFF8B8B8B);
            var mc = Minecraft.getInstance();
            var on = worn(mc.player).entrySet().stream().filter(e -> e.getKey().slot == slot).findFirst();
            on.ifPresent(e -> g.renderItem(stack(e.getKey(), e.getValue()), getX() + 1, getY() + 1));
            if (isMouseOver(mx, my)) {
                g.fill(getX() + 1, getY() + 1, getX() + 17, getY() + 17, 200, 0x60FFFFFF);
                if (screen.getMenu().getCarried().isEmpty()) {
                    if (on.isPresent()) g.renderTooltip(mc.font, stack(on.get().getKey(), on.get().getValue()), mx, my);
                    else g.renderTooltip(mc.font, getMessage(), mx, my);
                }
            }
        }

        @Override
        public void onClick(double mx, double my) {
            PacketDistributor.sendToServer(new CaptainGear.Act(CaptainGear.Act.SLOT + slot.ordinal()));
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            e.registerAboveAll(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "gear"), (g, dt) -> hud(g));
        }
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
    public static final class GameEvents {
        @SubscribeEvent
        public static void tick(PlayerTickEvent.Pre e) {
            if (e.getEntity() instanceof LocalPlayer p && p.isControlledByLocalInstance()) move(p);
        }

        /** The slots show once there is something to put in them: from Voyage on, or with a piece worn. */
        @SubscribeEvent
        public static void screen(ScreenEvent.Init.Post e) {
            if (!(e.getScreen() instanceof InventoryScreen s) || ShipClient.deeds().isEmpty() && worn(Minecraft.getInstance().player).isEmpty()) return;
            for (Slot slot : Slot.values()) e.addListener(new SlotButton(s, slot));
        }

        /** Letting go of the mouse beside the inventory throws what it holds: not over a slot. */
        @SubscribeEvent
        public static void released(ScreenEvent.MouseButtonReleased.Pre e) {
            if (!(e.getScreen() instanceof InventoryScreen s) || s.children().stream().noneMatch(c -> c instanceof SlotButton b && b.isMouseOver(e.getMouseX(), e.getMouseY()))) return;
            s.setDragging(false);
            e.setCanceled(true);
        }

        @SubscribeEvent
        public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
            WORN.clear();
            charge = rest = jumped = 0;
        }
    }
}
