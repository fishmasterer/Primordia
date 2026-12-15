package dev.primordia.neoforge.client;

import dev.primordia.core.journal.JournalGuide;
import dev.primordia.core.journal.JournalPages;
import dev.primordia.neoforge.network.SyncJournalPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * The client's copy of the journal. The server sends the pages when the player uses the book or presses the
 * journal key; {@link #opener} then shows them. The journal screen sets the opener once it is built.
 */
public final class ClientJournal {
    private ClientJournal() {}

    private static JournalPages.Snapshot latest;

    /** Shows the journal. Until the screen exists this only reports that the pages arrived. */
    public static Consumer<JournalPages.Snapshot> opener = s -> {
        var player = Minecraft.getInstance().player;
        if (player != null) {
            player.displayClientMessage(Component.literal("Journal: " + s.progress().speciesMet() + " species met, "
                    + s.progress().partsFound() + "/" + s.progress().partsTotal() + " parts found, level " + s.progress().level()
                    + ". The journal screen is coming in the next build."), true);
        }
    };

    public static Optional<JournalPages.Snapshot> latest() {
        return Optional.ofNullable(latest);
    }

    public static void receive(SyncJournalPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            latest = msg.snapshot();
            opener.accept(latest);
        });
    }

    /** A guide paragraph with each key token replaced by the key the player has bound, e.g. "V". */
    public static String guideText(String paragraph) {
        return JournalGuide.resolve(paragraph, ClientJournal::keyName);
    }

    static String keyName(String token) {
        KeyMapping k = switch (token) {
            case "status" -> PlayerFormClient.STATUS;
            case "journal" -> PlayerFormClient.JOURNAL;
            case "team" -> PlayerFormClient.TEAM;
            case "stance" -> PlayerFormClient.STANCE;
            case "ability1" -> PlayerFormClient.ABILITY[0];
            case "ability2" -> PlayerFormClient.ABILITY[1];
            case "ability3" -> PlayerFormClient.ABILITY[2];
            case "display4" -> PlayerFormClient.GLOW;
            default -> null;
        };
        return k == null ? token : k.getTranslatedKeyMessage().getString();
    }
}
