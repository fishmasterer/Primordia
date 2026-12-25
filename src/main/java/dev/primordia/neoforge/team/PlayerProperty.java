package dev.primordia.neoforge.team;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.breeding.EggBlockEntity;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * ARK's PvE rule (0.15.7): unless creature PvP is on, nobody can break another player's Nest or eggs or hurt their
 * pack. Owners and their teammates can; so can an op in creative mode.
 */
public final class PlayerProperty {
    private PlayerProperty() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(PlayerProperty::breakBlock);
        NeoForge.EVENT_BUS.addListener(PlayerProperty::incomingDamage);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> {
            String line = mismatch(e.getServer());
            if (line != null) org.slf4j.LoggerFactory.getLogger("Primordia").warn(line);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !p.hasPermissions(2)) return;
            String line = mismatch(p.server);
            if (line != null) p.sendSystemMessage(net.minecraft.network.chat.Component.literal(line).withStyle(net.minecraft.ChatFormatting.YELLOW));
        });
    }

    static boolean pvp() {
        return PrimordiaConfig.creaturePvp();
    }

    /** At start-up, and to each operator who joins: fighting was asked for, but the server's own PvP is off. */
    private static String mismatch(net.minecraft.server.MinecraftServer server) {
        return dev.primordia.core.team.Hostility.mismatch(PrimordiaConfig.creaturePvp(), PrimordiaConfig.townWar(), server.isPvpAllowed());
    }

    /** Whether {@code p} may harm what {@code owner} owns. */
    public static boolean mayHarm(ServerPlayer p, @Nullable UUID owner) {
        if (owner == null || owner.equals(p.getUUID()) || pvp()) return true;
        if (p.isCreative() && p.hasPermissions(2)) return true;
        return Teams.allied(p.server, owner, p.getUUID());
    }

    private static void breakBlock(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p)) return;
        if (!dev.primordia.neoforge.tribe.Rivals.mayBreakTotem(p, e.getPos())) {
            e.setCanceled(true);
            p.displayClientMessage(dev.primordia.neoforge.tribe.Rivals.whyNoTopple(p, e.getPos()), true);
            return;
        }
        var be = e.getLevel().getBlockEntity(e.getPos());
        UUID owner = be instanceof NestBlockEntity nest ? nest.owner() : be instanceof EggBlockEntity egg ? egg.keeper() : null;
        if (!mayHarm(p, owner)) {
            e.setCanceled(true);
            p.displayClientMessage(Notify.text("team.player_property.that_belongs_another_player"), true);
        }
    }

    private static void incomingDamage(LivingIncomingDamageEvent e) {
        if (!(e.getEntity() instanceof CreatureEntity c) || !c.isTame() || c.getOwnerUUID() == null) return;
        ServerPlayer attacker = playerBehind(e.getSource().getEntity());
        if (attacker != null && !mayHarm(attacker, c.getOwnerUUID())) e.setCanceled(true);
    }

    @Nullable
    private static ServerPlayer playerBehind(@Nullable Entity e) {
        if (e instanceof ServerPlayer p) return p;
        if (e instanceof CreatureEntity c && c.getOwner() instanceof ServerPlayer o) return o;
        return null;
    }
}
