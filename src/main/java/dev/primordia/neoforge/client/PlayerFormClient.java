package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.network.UseAbilityPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.Set;

/**
 * Client side of playing as your creature: draws players as their creature, runs the ability keys (Z, X, C)
 * and the status screen key (B), and shows a small DNA and ability HUD.
 */
public final class PlayerFormClient {
    private PlayerFormClient() {}

    static final String CATEGORY = "key.categories.primordia";
    public static final KeyMapping STATUS = new KeyMapping("key.primordia.status", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY);
    public static final KeyMapping[] ABILITY = {
            new KeyMapping("key.primordia.ability1", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, CATEGORY),
            new KeyMapping("key.primordia.ability2", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_X, CATEGORY),
            new KeyMapping("key.primordia.ability3", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, CATEGORY)};

    public static final KeyMapping STYLE_ABILITY = new KeyMapping("key.primordia.style_ability", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);
    public static final KeyMapping JOURNAL = new KeyMapping("key.primordia.journal", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, CATEGORY);
    public static final KeyMapping TEAM = new KeyMapping("key.primordia.team", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, CATEGORY);
    public static final KeyMapping STANCE = new KeyMapping("key.primordia.stance", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, CATEGORY);
    /** Fourth display key (glow); Z, X and C double as call, dance and flare in social stance. */
    public static final KeyMapping GLOW = new KeyMapping("key.primordia.display4", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, CATEGORY);

    /** Client-side guess of when each ability was last used, for the HUD; the server has the real cooldown. */
    static final long[] lastUsed = {-100000, -100000, -100000};

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) {
            e.register(STATUS);
            e.register(TEAM);
            e.register(STANCE);
            e.register(JOURNAL);
            e.register(STYLE_ABILITY);
            e.register(GLOW);
            for (KeyMapping k : ABILITY) e.register(k);
        }
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
    public static final class GameEvents {
        @SubscribeEvent
        public static void renderPlayer(RenderPlayerEvent.Pre e) {
            var player = e.getEntity();
            var form = ClientForms.get(player).orElse(null);
            if (form == null || player.isSpectator()) return;
            e.setCanceled(true);
            float pt = e.getPartialTick();
            var rig = form.rig();
            float scale = form.drawScale(player);
            var cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            double stepOffset = form.animator.stepOffset(pt);
            CreatureRenderer.renderBody(player, form.genome, rig, form.animator.motion(pt), stepOffset, form.animator.pitch(pt),
                    Mth.rotLerp(pt, player.yBodyRotO, player.yBodyRot), form.downed, scale,
                    Mth.lerp(pt, player.xo, player.getX()), Mth.lerp(pt, player.yo, player.getY()) + stepOffset, Mth.lerp(pt, player.zo, player.getZ()),
                    cam, Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes(),
                    e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight(), LivingEntityRenderer.getOverlayCoords(player, 0));
            nameTag(e, pt);
        }

        /** Cancelling the player model also skips its name tag, so draw it here with vanilla's own rules. */
        static void nameTag(RenderPlayerEvent.Pre e, float pt) {
            var player = e.getEntity();
            var renderer = e.getRenderer();
            var event = new RenderNameTagEvent(player, player.getDisplayName(), renderer, e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight(), pt);
            NeoForge.EVENT_BUS.post(event);
            if (event.canRender().isTrue() || event.canRender().isDefault() && shouldShowName(player)) {
                renderer.renderNameTag((net.minecraft.client.player.AbstractClientPlayer) player, event.getContent(),
                        e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight(), pt);
            }
        }

        /** Vanilla's rule for player name tags (distance, sneaking, team visibility, F1, not yourself). */
        static boolean shouldShowName(net.minecraft.world.entity.player.Player p) {
            Minecraft mc = Minecraft.getInstance();
            var local = mc.player;
            if (local == null) return false;
            double range = p.isDiscrete() ? 32 : 64;
            if (mc.getEntityRenderDispatcher().distanceToSqr(p) >= range * range) return false;
            boolean visible = !p.isInvisibleTo(local);
            if (p != local && p.getTeam() != null) {
                var team = p.getTeam();
                var mine = local.getTeam();
                switch (team.getNameTagVisibility()) {
                    case ALWAYS: return visible;
                    case NEVER: return false;
                    case HIDE_FOR_OTHER_TEAMS: return mine == null ? visible : team.isAlliedTo(mine) && (team.canSeeFriendlyInvisibles() || visible);
                    case HIDE_FOR_OWN_TEAM: return mine == null ? visible : !team.isAlliedTo(mine) && visible;
                    default: return true;
                }
            }
            return Minecraft.renderNames() && p != mc.getCameraEntity() && visible && !p.isVehicle();
        }

        /** In first person your own forelimb or jaw replaces the human arm. */
        @SubscribeEvent
        public static void hand(RenderHandEvent e) {
            var self = ClientForms.self().orElse(null);
            if (self == null) return;
            if (!e.getItemStack().isEmpty()) return; // held items draw as usual
            e.setCanceled(true);
            if (e.getHand() != InteractionHand.MAIN_HAND) return;
            if (!dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaClientConfig.FIRST_PERSON_LIMB)) return;
            Minecraft mc = Minecraft.getInstance();
            var style = FirstPersonBody.style(self.genome);
            boolean teeth = selfAbilities().contains(dev.primordia.core.companion.Abilities.BITE);
            boolean right = mc.player.getMainArm() == HumanoidArm.RIGHT;
            FirstPersonBody.render(self.genome, style, teeth, e.getSwingProgress(), e.getEquipProgress(), right,
                    e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight());
        }

        /** Maps and the like draw human arms; hide them for creature bodies. */
        @SubscribeEvent
        public static void arm(RenderArmEvent e) {
            if (ClientForms.get(e.getPlayer()).isPresent()) e.setCanceled(true);
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post e) {
            ClientForms.tick();
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.screen != null) return;
            while (STATUS.consumeClick()) {
                if (ClientForms.self().isPresent()) mc.setScreen(new StatusScreen());
            }
            while (STYLE_ABILITY.consumeClick()) PacketDistributor.sendToServer(dev.primordia.neoforge.network.UseStyleAbilityPayload.INSTANCE);
            while (JOURNAL.consumeClick()) PacketDistributor.sendToServer(dev.primordia.neoforge.network.OpenJournalPayload.INSTANCE);
            while (TEAM.consumeClick()) mc.setScreen(new TeamScreen());
            while (STANCE.consumeClick()) {
                if (ClientForms.self().isEmpty()) continue;
                ClientState.socialStance = !ClientState.socialStance;
                PacketDistributor.sendToServer(new dev.primordia.neoforge.network.SetStancePayload(ClientState.socialStance));
            }
            if (ClientForms.self().isEmpty()) ClientState.socialStance = false;
            if (ClientState.socialStance) {
                KeyMapping[] keys = {ABILITY[0], ABILITY[1], ABILITY[2], GLOW};
                for (int i = 0; i < keys.length; i++) {
                    while (keys[i].consumeClick()) PacketDistributor.sendToServer(new dev.primordia.neoforge.network.UseDisplayPayload(i));
                }
                return;
            }
            while (GLOW.consumeClick()) { /* only used in social stance */ }
            for (int i = 0; i < ABILITY.length; i++) {
                while (ABILITY[i].consumeClick()) {
                    if (ClientForms.self().isEmpty()) continue;
                    var ability = ActiveAbility.slot(i).orElseThrow();
                    long now = mc.level.getGameTime();
                    if (ability.availableWith(selfAbilities()) && ability.cooldownLeft(lastUsed[i], now) == 0) lastUsed[i] = now;
                    PacketDistributor.sendToServer(new UseAbilityPayload(i));
                }
            }
        }

        @SubscribeEvent
        public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
            ClientForms.clear();
            dev.primordia.neoforge.species.ClientGenomes.clear();
            dev.primordia.neoforge.client.CreatureMeshes.clear();
        }

        @SubscribeEvent
        public static void hud(RenderGuiEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.options.hideGui || mc.player == null || ClientForms.self().isEmpty()) return;
            GuiGraphics g = e.getGuiGraphics();
            var font = mc.font;
            String dnaLine = "DNA " + ClientState.dna() + "  Lv " + dev.primordia.core.progress.DnaRewards.level(ClientState.lifetimeDna());
            g.drawString(font, dnaLine, 6, 6, 0x7FE8FF, true);
            if (ClientState.socialStance) {
                var powers = dev.primordia.core.social.SocialRules.powers(ClientForms.self().get().genome, PartDataLoader.INSTANCE);
                KeyMapping[] keys = {ABILITY[0], ABILITY[1], ABILITY[2], GLOW};
                g.drawString(font, "Social stance [" + STANCE.getTranslatedKeyMessage().getString() + " to leave]", 6, 18, 0xF0A0FF, true);
                int y = 30;
                for (var d : dev.primordia.core.social.Display.values()) {
                    int power = powers.get(d);
                    String pips = "\u25A0".repeat(power) + "\u25A1".repeat(dev.primordia.core.social.SocialRules.MAX_POWER - power);
                    g.drawString(font, "[" + keys[d.ordinal()].getTranslatedKeyMessage().getString() + "] " + d.displayName + " " + pips, 6, y,
                            power > 0 ? 0xFFFFFF : 0x777777, true);
                    y += 10;
                }
                return;
            }
            Set<String> abilities = selfAbilities();
            long now = mc.level.getGameTime();
            int y = 18;
            for (int i = 0; i < ABILITY.length; i++) {
                ActiveAbility a = ActiveAbility.slot(i).orElseThrow();
                if (!a.availableWith(abilities)) continue;
                int left = a.cooldownLeft(lastUsed[i], now);
                String key = ABILITY[i].getTranslatedKeyMessage().getString();
                String text = "[" + key + "] " + a.displayName + (left > 0 ? "  " + (left + 19) / 20 + "s" : "");
                g.drawString(font, text, 6, y, left > 0 ? 0x888888 : 0xFFE080, true);
                y += 10;
            }
        }
    }

    /** The server says how long an ability really has left (e.g. a missed lunge refunded half). */
    static void syncCooldown(int slot, int ticksLeft) {
        var mc = Minecraft.getInstance();
        var ability = ActiveAbility.slot(slot).orElse(null);
        if (mc.level == null || ability == null) return;
        lastUsed[slot] = mc.level.getGameTime() + ticksLeft - ability.cooldownTicks;
    }

    static Set<String> selfAbilities() {
        return ClientForms.self().map(f -> StatCalculator.profile(f.genome, PartDataLoader.INSTANCE).abilities()).orElse(Set.of());
    }
}
