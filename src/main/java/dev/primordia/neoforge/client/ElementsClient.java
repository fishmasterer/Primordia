package dev.primordia.neoforge.client;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.Elements;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.ElementsPayload;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;

import java.util.HashSet;
import java.util.Set;

/** What the elements ({@code docs/elements.md}) do to this game's own player: names lost in the dark, and the echo of antennae. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ElementsClient {
    private ElementsClient() {}

    private static Elements.Sense sense = Elements.Sense.CLEAR;
    /** Who the last echo found, by entity id, and the ticks it still shows. */
    private static final Set<Integer> echoed = new HashSet<>();
    private static int showing, untilEcho = Elements.ECHO_EVERY;

    public static void receive(ElementsPayload msg) {
        sense = Elements.Sense.byId(msg.sense());
        HazardHud.elements(msg.dry(), sense);
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        sense = Elements.Sense.CLEAR;
        quiet();
    }

    /** Names, and the health bars drawn with them, are lost past what the light lets you see. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void nameplate(RenderNameTagEvent e) {
        var me = Minecraft.getInstance().player;
        if (me != null && e.getEntity() != me && sense.hides(e.getEntity().distanceTo(me))) e.setCanRender(TriState.FALSE);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.isPaused()) return;
        if (showing > 0 && --showing == 0) echoed.clear();
        if (!PrimordiaConfig.get(PrimordiaConfig.ELEMENTS) || !Forms.isEvolved(mc.player) || Stages.isSpawnling(mc.player) || !Forms.has(mc.player, Abilities.ECHO)
                || mc.player.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS)) { // nothing comes back through that roar
            quiet();
            return;
        }
        if (--untilEcho > 0) return;
        untilEcho = Elements.ECHO_EVERY;
        showing = Elements.ECHO_TICKS;
        echoed.clear();
        for (LivingEntity o : mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(Elements.ECHO_RANGE), o -> heard(mc.player, o))) echoed.add(o.getId());
    }

    /** An echo finds what lives and isn't yours to begin with; another player hidden from sight stays hidden. */
    private static boolean heard(Player me, LivingEntity o) {
        if (o == me || !o.isAlive() || o instanceof net.minecraft.world.entity.decoration.ArmorStand || o.distanceTo(me) > Elements.ECHO_RANGE) return false;
        if (o instanceof CreatureEntity c && c.isTame() && me.getUUID().equals(c.getOwnerUUID())) return false;
        return !(o instanceof Player) || !o.isInvisible() && !o.isCrouching();
    }

    /** For pictures: the next echo comes now. */
    static void echoSoon() { untilEcho = 1; }

    private static void quiet() {
        echoed.clear();
        showing = 0;
        untilEcho = Elements.ECHO_EVERY;
    }

    /** Whether an entity is outlined by the echo now (MinecraftMixin). */
    public static boolean echoes(Entity o) { return showing > 0 && echoed.contains(o.getId()); }
}
