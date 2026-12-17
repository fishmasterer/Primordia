package dev.primordia.neoforge.util;

import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.NotifyToastPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * The one way Primordia tells a player something (cohesion design, proposal C; docs/glossary.md, "Messages"). Every
 * message is a lang key under {@code primordia.msg.}, never a sentence, and goes out on one of four channels:
 * <ul>
 *   <li>{@link #bar}: what just happened to you (a hit landed, an order was taken, a cooldown);</li>
 *   <li>{@link #toast}: something you earned or unlocked (a DNA first, a part, a level, a milestone);</li>
 *   <li>{@link #title}: stage changes only;</li>
 *   <li>{@link #chat}: other players, and anything you may want to scroll back to (a raid warning, a trade offer).</li>
 * </ul>
 * A {@link Tone} sets the colour, so the same kind of news looks the same in every stage.
 */
public final class Notify {
    private Notify() {}

    /** Message colours. Four, not the sixteen chat colours. */
    public enum Tone {
        /** Plain text, no colour of its own. */
        PLAIN(null),
        /** Detail and refusals that are not dangerous: why something did not happen. */
        NOTE(ChatFormatting.GRAY),
        /** What to do next. */
        HINT(ChatFormatting.YELLOW),
        /** Something happened that matters: a town grew, a city answered, a festival began. */
        NEWS(ChatFormatting.GOLD),
        /** Danger and loss: raids, sieges, a route robbed. */
        DANGER(ChatFormatting.RED);

        public final ChatFormatting colour;

        Tone(ChatFormatting colour) { this.colour = colour; }
    }

    /** The lang key prefix every message key sits under. */
    public static final String PREFIX = "primordia.msg.";

    /**
     * A message as a component: the translation of {@code primordia.msg.<key>} with its arguments. Components and
     * plain values (strings, numbers, booleans) pass through as they are; anything else is turned into its string, as
     * string concatenation did, because the network can only carry those.
     */
    public static MutableComponent text(String key, Object... args) {
        Object[] safe = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            Object a = args[i];
            safe[i] = a instanceof Component || a instanceof String || a instanceof Integer || a instanceof Long
                    || a instanceof Boolean ? a : String.valueOf(a);
        }
        return Component.translatable(PREFIX + key, safe);
    }

    public static MutableComponent text(Tone tone, String key, Object... args) {
        MutableComponent c = text(key, args);
        return tone.colour == null ? c : c.withStyle(tone.colour);
    }

    /** Above the hotbar: what just happened to you. */
    public static void bar(ServerPlayer p, Tone tone, String key, Object... args) {
        if (p != null) p.displayClientMessage(text(tone, key, args), true);
    }

    /** In chat: news from other players, and anything worth scrolling back to. */
    public static void chat(ServerPlayer p, Tone tone, String key, Object... args) {
        if (p != null) p.sendSystemMessage(text(tone, key, args));
    }

    /** A toast in the corner: something earned or unlocked. Falls back to chat for a client without the mod. */
    public static void toast(ServerPlayer p, String key, Object... args) {
        if (p == null) return;
        if (!Net.send(p, new NotifyToastPayload(text(key, args), Component.empty()))) chat(p, Tone.NEWS, key, args);
    }

    /** A toast with a short title ({@code titleKey}) and the full message under it. */
    public static void toast(ServerPlayer p, String titleKey, Component detail) {
        if (p == null) return;
        if (!Net.send(p, new NotifyToastPayload(text(titleKey), detail))) p.sendSystemMessage(detail.copy().withStyle(Tone.NEWS.colour));
    }

    /** A title across the screen. Stage changes only. */
    public static void title(ServerPlayer p, Component title, Component subtitle) {
        if (p == null) return;
        p.connection.send(new ClientboundSetTitleTextPacket(title));
        p.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
    }

    /** {@link #chat} to every online member of a team, tribe or town. */
    public static void chatAll(MinecraftServer server, Iterable<UUID> members, Tone tone, String key, Object... args) {
        for (UUID id : members) chat(server.getPlayerList().getPlayer(id), tone, key, args);
    }
}
