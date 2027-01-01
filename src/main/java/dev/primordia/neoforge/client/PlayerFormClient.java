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
 * Client side of playing as your creature: draws players as their creature, runs the ability keys (Z, X, C, G)
 * and the order wheel key (H), and shows a small DNA and ability HUD.
 */
public final class PlayerFormClient {
    private PlayerFormClient() {}

    static final String CATEGORY = "key.categories.primordia";
    /**
     * Fourth ability key (Spit) in combat stance and the fourth display (glow) in social stance, the way Z, X and C
     * double as call, dance and flare. Kept under its old id so players' rebinds survive.
     */
    public static final KeyMapping GLOW = new KeyMapping("key.primordia.display4", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, CATEGORY);
    public static final KeyMapping[] ABILITY = {
            new KeyMapping("key.primordia.ability1", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, CATEGORY),
            new KeyMapping("key.primordia.ability2", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_X, CATEGORY),
            new KeyMapping("key.primordia.ability3", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, CATEGORY),
            GLOW};

    /** Your body's heavy part move (plan C3); its hint is hidden when the body has none. */
    public static final KeyMapping HEAVY = new KeyMapping("key.primordia.heavy", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Y, CATEGORY);
    /** Held down, a body that digs tunnels through soft ground. */
    public static final KeyMapping BURROW = new KeyMapping("key.primordia.burrow", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY);
    private static boolean burrows;
    /** Client guess of when Heavy was last used, for the HUD. */
    static long heavyUsed = -100000;
    /** Ticks it takes to come again: a crafted tail's are its own, as the server says when one is used. */
    static int heavyTicks = dev.primordia.core.companion.HeavyMoves.COOLDOWN_TICKS;
    public static final KeyMapping STYLE_ABILITY = new KeyMapping("key.primordia.style_ability", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);
    /** The apex's move that is ready: a tap does it, holding it opens the ring of those you have ({@link ApexMoveClient}). */
    public static final KeyMapping APEX_MOVE = new KeyMapping("key.primordia.apex_move", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_GRAVE_ACCENT, CATEGORY);
    /** The mob's power that is ready ({@link MobPowerClient}): a tap does it, holding it opens the ring of those you have. */
    public static final KeyMapping MOB_POWER = new KeyMapping("key.primordia.mob_power", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, CATEGORY);
    public static final KeyMapping JOURNAL = new KeyMapping("key.primordia.journal", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, CATEGORY);
    /** Hold with the Bone Whistle in hand: the one order wheel, for the pack, the tribe or the town's guards. */
    public static final KeyMapping ORDERS = new KeyMapping("key.primordia.orders", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, CATEGORY);
    public static final KeyMapping STANCE = new KeyMapping("key.primordia.stance", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, CATEGORY);
    /** Your philosophy's ship power, from the pilot's seat (Voyage). */
    public static final KeyMapping SHIP_POWER = new KeyMapping("key.primordia.ship_power", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, CATEGORY);
    /** The team menu: name, members and where they are, and the leader's controls. */
    public static final KeyMapping TEAM = new KeyMapping("key.primordia.team", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, CATEGORY);
    /** The Party screen: your troops, and your town's garrison while you are near it. */
    public static final KeyMapping PARTY = new KeyMapping("key.primordia.party", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, CATEGORY);
    /** Your skills, and your heroes'. */
    public static final KeyMapping SKILLS = new KeyMapping("key.primordia.skills", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I, CATEGORY);
    /** The Test menu, for operators only: it does nothing for anyone else. */
    public static final KeyMapping TEST_MENU = new KeyMapping("key.primordia.test_menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, CATEGORY);
    /**
     * Hold for the action wheel ({@link ActionWheelScreen}): the journal, stance, play-style ability, heavy move, team
     * menu and camera on one held button. Unbound on the keyboard, which has a key for each; it is for controllers
     * (Controlify binds it to View/Back), which run out of buttons.
     */
    public static final KeyMapping ACTIONS = new KeyMapping("key.primordia.actions", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY);

    /** Client-side guess of when each ability was last used, for the HUD; the server has the real cooldown. */
    static final long[] lastUsed = {-100000, -100000, -100000, -100000};
    /** The same guess for the four social displays (call, dance, flare, glow). */
    static final long[] lastDisplay = {-100000, -100000, -100000, -100000};

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) {
            e.register(STANCE);
            e.register(ORDERS);
            e.register(JOURNAL);
            e.register(TEAM);
            e.register(PARTY);
            e.register(SKILLS);
            e.register(STYLE_ABILITY);
            e.register(APEX_MOVE);
            e.register(MOB_POWER);
            e.register(HEAVY);
            e.register(BURROW);
            e.register(SHIP_POWER);
            e.register(ACTIONS);
            e.register(TEST_MENU);
            for (KeyMapping k : ABILITY) e.register(k);
        }
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
    public static final class GameEvents {
        @SubscribeEvent
        public static void renderPlayer(RenderPlayerEvent.Pre e) {
            var player = e.getEntity();
            if (HelmClient.hides(player) || dev.primordia.neoforge.client.death.DeathView.hides(player) || ApexMoveClient.rolled(player) || dev.primordia.neoforge.client.moment.GrantMoment.hides(player) || dev.primordia.neoforge.client.moment.CityMoment.hides(player) || dev.primordia.neoforge.client.moment.VoyageMoment.hides(player) || dev.primordia.neoforge.client.moment.EndingMoment.hides(player)) {
                e.setCanceled(true);
                return;
            }
            var form = ClientForms.get(player).orElse(null);
            if (form == null || player.isSpectator()) return;
            e.setCanceled(true);
            float pt = e.getPartialTick();
            var shown = form.shown(MobPowerClient.bare(player));
            float scale = form.drawScale(player) * PoolJoys.swell(player, pt) * MobPowerClient.swell(player, pt);
            var cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            double stepOffset = form.animator.stepOffset(pt);
            e.getPoseStack().pushPose();
            HelmClient.sit(player, e.getPoseStack(), pt, (form.genome.spineLength() + 2 * form.genome.maxRadius()) * scale);
            VehicleFeel.sit(player, e.getPoseStack(), pt);
            CreatureRenderer.renderBody(player, shown.genome(), shown.rig(), form.animator.motion(pt), stepOffset, form.animator.pitch(pt),
                    Mth.rotLerp(pt, player.yBodyRotO, player.yBodyRot), form.downed && dev.primordia.neoforge.client.moment.GrantMoment.pose(player) == null, scale,
                    Mth.lerp(pt, player.xo, player.getX()), Mth.lerp(pt, player.yo, player.getY()) + stepOffset, Mth.lerp(pt, player.zo, player.getZ()),
                    cam, Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes(),
                    e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight(), player.deathTime > 6 ? net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY : LivingEntityRenderer.getOverlayCoords(player, MobPowerClient.flash(player, pt)));
            e.getPoseStack().popPose();
            BodyQueue.after(e.getPoseStack(), e.getMultiBufferSource(), stack -> nameTag(e, stack, pt));
        }

        /** Cancelling the player model also skips its name tag, so draw it here with vanilla's own rules. */
        static void nameTag(RenderPlayerEvent.Pre e, com.mojang.blaze3d.vertex.PoseStack stack, float pt) {
            var player = e.getEntity();
            var renderer = e.getRenderer();
            var event = new RenderNameTagEvent(player, player.getDisplayName(), renderer, stack, e.getMultiBufferSource(), e.getPackedLight(), pt);
            NeoForge.EVENT_BUS.post(event);
            if (event.canRender().isTrue() || event.canRender().isDefault() && shouldShowName(player)) {
                renderer.renderNameTag((net.minecraft.client.player.AbstractClientPlayer) player, event.getContent(),
                        stack, e.getMultiBufferSource(), e.getPackedLight(), pt);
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

        /** In first person your own forelimb or jaw replaces the human arm. Last, after every view that shows no hand has said so. */
        @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOW)
        public static void hand(RenderHandEvent e) {
            var self = ClientForms.self().orElse(null);
            if (self == null) return;
            if (!e.getItemStack().isEmpty()) return; // held items draw as usual
            e.setCanceled(true);
            if (e.getHand() != InteractionHand.MAIN_HAND) return;
            if (!dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaClientConfig.FIRST_PERSON_LIMB)) return;
            Minecraft mc = Minecraft.getInstance();
            boolean right = mc.player.getMainArm() == HumanoidArm.RIGHT;
            var shown = self.shown(MobPowerClient.bare(mc.player));
            FirstPersonBody.render(shown.genome(), shown.rig(), e.getSwingProgress(), e.getEquipProgress(), right,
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
            Befriending.tick(Minecraft.getInstance());
            Minecraft mc = Minecraft.getInstance();
            boolean burrow = mc.player != null && mc.screen == null && BURROW.isDown() && mc.player.getVehicle() == null && selfAbilities().contains(dev.primordia.core.companion.Abilities.DIG);
            if (mc.player != null && burrow != burrows) PacketDistributor.sendToServer(new dev.primordia.neoforge.dwell.Burrowing.Held(burrow));
            burrows = burrow;
            if (mc.player == null || mc.screen != null) return;
            while (STYLE_ABILITY.consumeClick()) useStyleAbility();
            ApexMoveClient.keys(mc);
            MobPowerClient.keys(mc);
            while (SHIP_POWER.consumeClick()) useShipPower();
            while (JOURNAL.consumeClick()) openJournal();
            while (TEAM.consumeClick()) openTeam();
            while (PARTY.consumeClick()) PartyScreen.ask();
            while (SKILLS.consumeClick()) SkillScreen.ask();
            while (TEST_MENU.consumeClick()) TestMenuScreen.key();
            while (ACTIONS.consumeClick()) mc.setScreen(new ActionWheelScreen());
            while (ORDERS.consumeClick()) {
                if (BattleOrdersClient.on()) continue; // it is held down there, for your groups
                if (orders()) openOrders();
                else mc.player.displayClientMessage(net.minecraft.network.chat.Component.translatable("primordia.ui.wheel.need_whistle"), true);
            }
            while (STANCE.consumeClick()) toggleStance();
            if (RhythmClient.active()) {
                // During a song Z, X and C play the drum, flute and horn (RhythmClient), not abilities or displays.
                // A key or mouse press is heard as it comes; a controller's only shows here.
                for (int i = 0; i < 3; i++) while (ABILITY[i].consumeClick()) if (PadKeys.pressedOnPad(ABILITY[i])) RhythmClient.press(i, mc.level.getGameTime());
                while (HEAVY.consumeClick()) { }
                return;
            }
            if (ClientForms.self().isEmpty()) ClientState.socialStance = false;
            if (ClientState.socialStance) {
                for (int i = 0; i < ABILITY.length; i++) {
                    while (ABILITY[i].consumeClick()) {
                        long now = mc.level.getGameTime();
                        if (now - lastDisplay[i] >= dev.primordia.core.social.SocialRules.DISPLAY_COOLDOWN_TICKS) lastDisplay[i] = now;
                        KeyLearning.pressed(4 + i, now);
                        PacketDistributor.sendToServer(new dev.primordia.neoforge.network.UseDisplayPayload(i));
                    }
                }
                return;
            }
            while (HEAVY.consumeClick()) useHeavy();
            for (int i = 0; i < ABILITY.length; i++) {
                while (ABILITY[i].consumeClick()) {
                    if (ClientForms.self().isEmpty()) continue;
                    if (dev.primordia.neoforge.stage.Stages.isSpawnling(mc.player)) {
                        // In the Tide Pool the keys work the water parts (spark gland, ink sac); the server checks them.
                        TidePoolHud.pressed(i);
                        PacketDistributor.sendToServer(new UseAbilityPayload(i));
                        continue;
                    }
                    var ability = ActiveAbility.slot(i, selfAbilities()).orElse(null);
                    if (ability == null) continue; // a datapack moved this key's ability off it
                    long now = mc.level.getGameTime();
                    if (i == ShotClient.KEY && ShotClient.toggle(mc)) { // ranged mode: attack fires and use aims
                        KeyLearning.pressed(i, now);
                        continue;
                    }
                    if (ability.availableWith(selfAbilities()) && !ability.effect.equals(ActiveAbility.DASH.effect) // a Dash costs stamina instead
                            && ability.cooldownLeft(lastUsed[i], now) == 0) lastUsed[i] = now;
                    if (ability.availableWith(selfAbilities())) KeyLearning.pressed(i, now);
                    PacketDistributor.sendToServer(new UseAbilityPayload(i));
                }
            }
        }

        @SubscribeEvent
        public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
            ClientForms.clear();
            ClientSkills.clear();
            TracksClient.clear();
            ClientWeapons.clear();
            ClientContest.clear();
            ClientState.downed = dev.primordia.neoforge.network.DownedAlliesPayload.EMPTY;
            ClientState.rivalMoods = dev.primordia.neoforge.network.RivalMoodsPayload.EMPTY;
            dev.primordia.neoforge.form.Forms.localDowned = false;
            dev.primordia.neoforge.form.Movement.localSiegeGround = false;
            dev.primordia.neoforge.species.ClientGenomes.clear();
            dev.primordia.neoforge.client.CreatureMeshes.clear();
            dev.primordia.neoforge.client.ui.HudAnim.clear();
            dev.primordia.neoforge.client.ui.FaceStills.clear();
            BodyHud.clear();
            dev.primordia.neoforge.client.ui.BodyStills.clear();
            dev.primordia.neoforge.client.ui.Toasts.clear();
            dev.primordia.neoforge.client.ui.SideBody.clear();
            ClientNews.clear();
            ClientState.party = dev.primordia.neoforge.network.PartyHudPayload.NONE;
            ClientState.tribe = dev.primordia.neoforge.network.TribeHudPayload.NONE;
            PoolMeetings.clear();
            JournalCatalogue.forget();
            JournalRulers.forget();
            MoneyClient.clear();
        }

        @SubscribeEvent
        public static void hud(RenderGuiEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.options.hideGui || mc.player == null || WalkClient.on() || dev.primordia.neoforge.client.death.DeathView.on()) return; // the builder's HUD has the screen
            if (ClientForms.self().isEmpty()) Hud.renderUnhatched(e.getGuiGraphics(), mc);
            else Hud.render(e.getGuiGraphics(), mc);
            RecapCard.render(e.getGuiGraphics(), mc); // before the look card, which goes under it
            if (!BattleHud.on()) LookCard.render(e.getGuiGraphics(), mc); // marks there are for groups, never for one troop
        }
    }

    // The actions behind the keys, shared with the action wheel (ActionWheelScreen).

    /** Whether there is anything on the order wheel now. */
    static boolean orders() { return WhistleOrdersScreen.whistle() || ClientState.packFight.fighting() || OldBonesClient.any(); }

    static void openOrders() {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(WhistleOrdersScreen.whistle() && dev.primordia.core.stage.Stage.CIVILIZATION.equals(dev.primordia.neoforge.form.Forms.get(mc.player).stage())
                ? new TownWheelScreen() : new WhistleOrdersScreen());
    }

    static void useStyleAbility() {
        PacketDistributor.sendToServer(dev.primordia.neoforge.network.UseStyleAbilityPayload.INSTANCE);
    }

    /** The one power key: aboard a ship its power, aboard a vehicle that preaches a set for the crowd, and on foot the helper you wear. */
    static void useShipPower() {
        var me = Minecraft.getInstance().player;
        if (me != null && !me.isPassenger() && GearClient.helper()) {
            GearClient.useHelper();
            return;
        }
        if (me != null && me.getVehicle() instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v && ActionWheelScreen.aboard(v)) return;
        useVoice();
    }

    /** The power of what they ride. */
    static void useVoice() {
        var me = Minecraft.getInstance().player;
        if (me != null && me.getVehicle() instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v && v.stats().voice() > 0) {
            PacketDistributor.sendToServer(dev.primordia.neoforge.network.PlaySetPayload.INSTANCE);
            return;
        }
        PacketDistributor.sendToServer(dev.primordia.neoforge.voyage.DeedPayloads.UsePower.INSTANCE);
    }

    static void openJournal() {
        if (!ClientNews.waiting().isEmpty()) JournalScreen.requestNews(); // what waits at the edge of the screen says it opens there
        else PacketDistributor.sendToServer(dev.primordia.neoforge.network.OpenJournalPayload.INSTANCE);
    }

    static void openTeam() {
        Minecraft.getInstance().setScreen(new TeamScreen());
    }

    static void toggleStance() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        // A Spawnling's call key calls a mate (it has no social stance yet).
        if (dev.primordia.neoforge.stage.Stages.isSpawnling(mc.player)) {
            PacketDistributor.sendToServer(dev.primordia.neoforge.network.CallMatePayload.INSTANCE);
            return;
        }
        if (ClientForms.self().isEmpty()) return;
        ClientState.socialStance = !ClientState.socialStance;
        PacketDistributor.sendToServer(new dev.primordia.neoforge.network.SetStancePayload(ClientState.socialStance));
    }

    /** The heavy part move, only in combat stance and only for a body that has one (as the key). */
    static void useHeavy() {
        Minecraft mc = Minecraft.getInstance();
        var self = ClientForms.self().orElse(null);
        if (mc.level == null || self == null || ClientState.socialStance || !hasHeavy(self.genome)) return;
        long now = mc.level.getGameTime();
        if (now - heavyUsed >= heavyTicks) heavyUsed = now;
        PacketDistributor.sendToServer(new UseAbilityPayload(dev.primordia.neoforge.form.PlayerHeavy.SLOT));
    }

    /** The server says how long an ability really has left (e.g. a missed lunge refunded half). */
    static void syncCooldown(int slot, int ticksLeft) {
        var mc = Minecraft.getInstance();
        if (slot == dev.primordia.neoforge.form.PlayerHeavy.SLOT && mc.level != null) {
            heavyUsed = mc.level.getGameTime();
            heavyTicks = ticksLeft;
            return;
        }
        var ability = ActiveAbility.slot(slot, selfAbilities()).orElse(null);
        if (mc.level == null || ability == null || slot < 0 || slot >= lastUsed.length) return;
        lastUsed[slot] = mc.level.getGameTime() + ticksLeft - ability.cooldownTicks;
    }

    static Set<String> selfAbilities() {
        return ClientForms.self().map(f -> StatCalculator.profile(f.genome, PartDataLoader.INSTANCE).abilities()).orElse(Set.of());
    }

    /** Whether a body has a heavy part move (the Heavy key does nothing, and its hint hides, without one). */
    static boolean hasHeavy(dev.primordia.core.genome.Genome g) {
        return dev.primordia.core.companion.HeavyMoves.has(dev.primordia.core.companion.MoveRules.Body.of(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE));
    }
}
