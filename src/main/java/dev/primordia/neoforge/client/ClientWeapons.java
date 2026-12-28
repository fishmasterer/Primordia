package dev.primordia.neoforge.client;

import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.WeaponBookPayload;
import dev.primordia.neoforge.weapon.WeaponBlows;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;

import java.util.Optional;
import java.util.UUID;

/** This player's own weapons and what they know, as the server last told. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ClientWeapons {
    private ClientWeapons() {}

    private static WeaponBook book = WeaponBook.EMPTY;
    private static int openTier;
    /** What the server last answered to something asked of it, and about which weapon. {@link #answers} counts those and {@link #changes} every update, so a screen can tell a new one. */
    private static String event = "";
    private static Optional<UUID> about = Optional.empty();
    private static int changes, answers;

    static void set(WeaponBookPayload msg) {
        book = msg.book();
        openTier = msg.openTier();
        changes++;
        if (msg.event().equals("forge")) {
            dev.primordia.neoforge.client.editor.ShapeScreen.atForge();
            return;
        }
        if (msg.event().isEmpty() || msg.event().equals("won")) return;
        event = msg.event();
        about = msg.about();
        answers++;
    }

    /** Another player further off than a tier II weapon reaches isn't struck, when weapons are held to that between players. */
    @SubscribeEvent
    public static void strikes(InputEvent.InteractionKeyMappingTriggered e) {
        Minecraft mc = Minecraft.getInstance();
        if (!e.isAttack() || mc.player == null || !(mc.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof Player other)) return;
        double less = book.wornBy(mc.player.getUUID(), Piece.Way.BLOW).map(w -> WeaponBlows.tooFar(w, other)).orElse(0.0);
        if (less > 0 && !mc.player.canInteractWithEntity(other, -less)) e.setCanceled(true); // the arm still swings
    }

    static void clear() {
        book = WeaponBook.EMPTY;
        openTier = 0;
        event = "";
        about = Optional.empty();
    }

    public static WeaponBook book() { return book; }

    /** The crafted shooter this player shoots with now. */
    static Optional<dev.primordia.core.weapon.Weapon> shooter() {
        var g = ClientForms.self().map(f -> f.genome);
        return Minecraft.getInstance().player == null || !dev.primordia.neoforge.weapon.Weapons.fits(g, Piece.Family.SHOOTER) ? Optional.empty() : book.wornBy(Minecraft.getInstance().player.getUUID(), Piece.Way.SHOT);
    }

    /** The best tier they may make; 0 before they have a body of their own, when the Shape view isn't there. */
    public static int openTier() { return openTier; }

    public static String event() { return event; }

    public static Optional<UUID> about() { return about; }

    public static int changes() { return changes; }

    public static int answers() { return answers; }
}
