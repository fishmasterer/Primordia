package dev.primordia.neoforge.util;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.NotifyNewsPayload;
import dev.primordia.neoforge.network.NotifyToastPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;
import java.util.UUID;

/**
 * The one way Primordia tells a player something (cohesion design, proposal C; docs/glossary.md, "Messages"). Every
 * message is a lang key under {@code primordia.msg.}, never a sentence, and goes out on one of these channels:
 * <ul>
 *   <li>{@link #bar}: what just happened to you, gone in a moment (a hit landed, a cooldown, a refusal);</li>
 *   <li>{@link #news}: the action bar too, but kept on the Journal's News page (a step of a festival, a hint);</li>
 *   <li>{@link #toast}: something you earned or unlocked (a DNA first, a part, a level, a milestone);</li>
 *   <li>{@link #alert}: danger that needs you now (a raid, a siege, war): at the top of the screen, and it stays longer;</li>
 *   <li>{@link #title}: stage changes only;</li>
 *   <li>{@link #chat}: only other players' words and offers (with click-to-accept buttons), server-wide news, and
 *   messages kept for you while you were away. Not your own game events: those go above and stay on the News page.</li>
 * </ul>
 * Toasts, alerts and news lines are all kept on the Journal's News page, so nothing needs chat to be scrolled back to.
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

    /**
     * On the action bar, and kept on the Journal's News page: what just happened that you may want to read again. A
     * client without the mod gets it on the action bar only.
     */
    public static void news(ServerPlayer p, Tone tone, String key, Object... args) {
        news(p, text(tone, key, args));
    }

    public static void news(ServerPlayer p, Component line) {
        if (p == null) return;
        if (!Net.send(p, new NotifyNewsPayload(line, true))) p.displayClientMessage(line, true);
    }

    /** Kept on the Journal's News page only, with nothing on screen: detail behind a toast or a line just shown. */
    public static void log(ServerPlayer p, Component line) {
        if (p != null) Net.send(p, new NotifyNewsPayload(line, false));
    }

    /**
     * Danger that needs you now: a toast in the {@code alert} group, at the top of the screen, that stays longer, titled by
     * {@code key} with the message as its detail. A client without the mod gets it in chat.
     */
    public static void alert(ServerPlayer p, String key, Object... args) {
        Toast.of("alert").title(text("alert.title")).detail(text(Tone.DANGER, key, args)).alert().send(p);
    }

    /** {@link #alert} with a detail line already built (a warning with a countdown after it). */
    public static void alert(ServerPlayer p, Component detail) {
        Toast.of("alert").title(text("alert.title")).detail(detail).alert().send(p);
    }

    /** {@link #alert} about bodies: who comes, or who it happened to; the first is its picture. */
    public static void alert(ServerPlayer p, java.util.List<Genome> who, String key, Object... args) {
        Toast.of("alert").title(text("alert.title")).detail(text(Tone.DANGER, key, args)).about(who).alert().send(p);
    }

    /** {@link #alert} to every online member of a team, tribe or town. */
    public static void alertAll(MinecraftServer server, Iterable<UUID> members, String key, Object... args) {
        for (UUID id : members) alert(server.getPlayerList().getPlayer(id), key, args);
    }

    /**
     * Something that happened to your creature, pack, tribe or town that you'll want to notice: a toast in
     * {@code group} ("creature", "pack", "tidepool", "tribe" or "town"), which shows the message alone; the group's own
     * name is its title in the Journal and in chat. The same message again while it shows is one with a count.
     */
    public static void event(ServerPlayer p, String group, String key, Object... args) {
        Toast.of(group).title(text("toast.group." + group)).detail(text(key, args)).send(p);
    }

    /** {@link #event} with the message already built. */
    public static void event(ServerPlayer p, String group, Component detail) {
        Toast.of(group).title(text("toast.group." + group)).detail(detail).send(p);
    }

    /** {@link #event} about a creature, whose face is its picture. */
    public static void event(ServerPlayer p, String group, Optional<Genome> who, String key, Object... args) {
        event(p, group, who, text(key, args));
    }

    public static void event(ServerPlayer p, String group, Optional<Genome> who, Component detail) {
        Toast.of(group).title(text("toast.group." + group)).detail(detail).about(who.stream().toList()).send(p);
    }

    /** {@link #bar} with the message already built. */
    public static void bar(ServerPlayer p, Component line) {
        if (p != null) p.displayClientMessage(line, true);
    }

    /** {@link #event} to every online member of a team, tribe or town. */
    public static void eventAll(MinecraftServer server, Iterable<UUID> members, String group, String key, Object... args) {
        for (UUID id : members) event(server.getPlayerList().getPlayer(id), group, key, args);
    }

    /** {@link #bar} to every online member of a team, tribe or town. */
    public static void barAll(MinecraftServer server, Iterable<UUID> members, Tone tone, String key, Object... args) {
        for (UUID id : members) bar(server.getPlayerList().getPlayer(id), tone, key, args);
    }

    /** {@link #news} to every online member of a team, tribe or town. */
    public static void newsAll(MinecraftServer server, Iterable<UUID> members, Tone tone, String key, Object... args) {
        for (UUID id : members) news(server.getPlayerList().getPlayer(id), tone, key, args);
    }

    /** In chat: other players' words and offers, server-wide news, and messages kept while you were away. */
    public static void chat(ServerPlayer p, Tone tone, String key, Object... args) {
        if (p != null) p.sendSystemMessage(text(tone, key, args));
    }

    /** A toast in the corner: something earned or unlocked. Falls back to chat for a client without the mod. */
    public static void toast(ServerPlayer p, String key, Object... args) {
        Toast.of(key).title(text(key, args)).send(p);
    }

    /** A toast with a short title ({@code titleKey}) and the full message under it. */
    public static void toast(ServerPlayer p, String titleKey, Component detail) {
        Toast.of(titleKey).detail(detail).send(p);
    }

    /**
     * The one way to send a toast. A toast has a <b>group</b>: toasts of one group that arrive while one is still on
     * screen merge into it (the newest detail shows, with a count), so ten parts from one egg are one toast, not ten
     * in a queue. Give it an icon (the part, item or block it is about) so it reads at a glance.
     * <pre>{@code Notify.Toast.of("part_found").title("progress.toast.part").detail(name).icon(stack).send(p);}</pre>
     * A client without the mod gets the title and detail in chat instead.
     */
    public static final class Toast {
        private final String group;
        private Component title, detail = Component.empty();
        private ItemStack icon = ItemStack.EMPTY;
        private boolean alert;
        private java.util.List<Genome> who = java.util.List.of();
        private String part = "";
        private int seconds;

        private Toast(String group) {
            this.group = group;
        }

        /** A toast in {@code group}; its title defaults to the message key {@code group}. */
        public static Toast of(String group) {
            return new Toast(group);
        }

        /** The title, from the message key {@code key} and its arguments. */
        public Toast title(String key, Object... args) {
            return title(text(key, args));
        }

        public Toast title(Component title) {
            this.title = title;
            return this;
        }

        /** The line under the title (the newest one shows when toasts merge). */
        public Toast detail(Component detail) {
            this.detail = detail == null ? Component.empty() : detail;
            return this;
        }

        public Toast icon(ItemStack icon) {
            this.icon = icon == null ? ItemStack.EMPTY : icon.copyWithCount(1);
            return this;
        }

        public Toast icon(net.minecraft.world.level.ItemLike item) {
            return icon(new ItemStack(item));
        }

        /** Makes this a danger toast: red, and it stays longer. */
        public Toast alert() {
            this.alert = true;
            return this;
        }

        /** Whom it is about, up to {@link NotifyToastPayload.Scene#MOST}: the first one's face is its picture. With nobody it is the icon, or none. */
        public Toast about(java.util.List<Genome> bodies) {
            this.who = java.util.List.copyOf(bodies.subList(0, Math.min(bodies.size(), NotifyToastPayload.Scene.MOST)));
            return this;
        }

        /** The part of a body it is about, which is its picture. */
        public Toast part(String id) {
            this.part = id;
            return this;
        }

        /** For a danger on its way: how long until it is here. It counts down, with a bar that empties. */
        public Toast arrives(int ticks) {
            this.seconds = Math.max(0, ticks / 20);
            return this;
        }

        public void send(ServerPlayer p) {
            if (p == null) return;
            Component t = title != null ? title : text(group);
            if (Net.send(p, new NotifyToastPayload(group, t, detail, icon, alert, new NotifyToastPayload.Scene(who, part, seconds)))) return;
            MutableComponent fallback = t.copy().withStyle((alert ? Tone.DANGER : Tone.NEWS).colour);
            if (!detail.getString().isEmpty()) fallback.append(" ").append(detail.copy().withStyle(Tone.NOTE.colour));
            p.sendSystemMessage(fallback);
        }
    }

    /**
     * A list or status readout on its own small card instead of a wall of chat: who your citizens are, which towns
     * you've met, a menu of festivals. Lines keep their click events, so "[Make steward]" buttons still work.
     * <pre>{@code Notify.Readout r = Notify.readout("hall", title); r.line(...); r.send(p);}</pre>
     * A client without the mod gets the title and lines in chat.
     */
    public static Readout readout(String skin, Component title) {
        return new Readout(skin, title);
    }

    public static final class Readout {
        private final String skin;
        private final Component title;
        private final java.util.List<Component> lines = new java.util.ArrayList<>();

        private Readout(String skin, Component title) {
            this.skin = skin;
            this.title = title;
        }

        public Readout line(Component line) {
            if (line != null) lines.add(line);
            return this;
        }

        /** A message line from a lang key, as {@link #text(Tone, String, Object...)}. */
        public Readout line(Tone tone, String key, Object... args) {
            return line(text(tone, key, args));
        }

        public boolean isEmpty() {
            return lines.isEmpty();
        }

        public void send(ServerPlayer p) {
            if (p == null) return;
            if (Net.send(p, new dev.primordia.neoforge.network.ReadoutPayload(skin, title, java.util.List.copyOf(lines)))) return;
            p.sendSystemMessage(title.copy().withStyle(Tone.NEWS.colour));
            lines.forEach(p::sendSystemMessage);
        }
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
