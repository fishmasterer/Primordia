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

    /** Shows the journal. */
    public static Consumer<JournalPages.Snapshot> opener = JournalScreen::open;

    public static Optional<JournalPages.Snapshot> latest() {
        return Optional.ofNullable(latest);
    }

    private static dev.primordia.core.journal.HomePage home = dev.primordia.core.journal.HomePage.NONE;

    /** The Tribe or Town tab, sent just before the pages. */
    public static dev.primordia.core.journal.HomePage home() {
        return home;
    }

    private static dev.primordia.core.journal.RulersPage rulers = dev.primordia.core.journal.RulersPage.NONE;

    /** The Rulers tab, sent just before the pages. */
    public static dev.primordia.core.journal.RulersPage rulers() { return rulers; }

    /** For {@link JournalShots}. */
    static void devRulers(dev.primordia.core.journal.RulersPage page) { rulers = page; }

    public static void receiveRulers(dev.primordia.neoforge.network.SyncRulersPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> rulers = msg.page());
    }

    private static dev.primordia.core.journal.LifeStats stats = dev.primordia.core.journal.LifeStats.NONE;

    /** The Records page's numbers of every stage, sent just before the pages. */
    public static dev.primordia.core.journal.LifeStats stats() { return stats; }

    /** For {@link JournalShots}. */
    static void devStats(dev.primordia.core.journal.LifeStats page) { stats = page; }

    public static void receiveStats(dev.primordia.neoforge.network.SyncStatsPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> stats = msg.stats());
    }

    private static dev.primordia.core.crown.Crown.Page crown = dev.primordia.core.crown.Crown.Page.NONE;

    /** The crown page, sent just before the pages and whenever something on it changed. */
    public static dev.primordia.core.crown.Crown.Page crown() { return crown; }

    /** For {@link JournalShots}. */
    static void devCrown(dev.primordia.core.crown.Crown.Page page) { crown = page; }

    public static void receiveCrown(dev.primordia.neoforge.network.SyncCrownPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> crown = msg.page());
    }

    /** For {@link JournalShots}: a tribe or a town with no server behind it. */
    static void devHome(dev.primordia.core.journal.HomePage page) { home = page; }

    public static void receiveHome(dev.primordia.neoforge.network.SyncHomePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> home = msg.page());
    }

    public static void receive(SyncJournalPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            latest = msg.snapshot();
            opener.accept(latest);
        });
    }

    /** A guide paragraph with each key token replaced by the key the player has bound, e.g. "V", and each price by what it is in this world. */
    public static String guideText(String paragraph) {
        return dev.primordia.core.civ.vehicle.FleetRules.costs(JournalGuide.resolve(paragraph, ClientJournal::keyName));
    }

    static String keyName(String token) {
        KeyMapping k = switch (token) {
            case "journal" -> PlayerFormClient.JOURNAL;
            case "evade" -> EvadeClient.EVADE;
            case "giveup" -> GiveUpClient.GIVE_UP;
            case "stance" -> PlayerFormClient.STANCE;
            case "team" -> PlayerFormClient.TEAM;
            case "burrow" -> PlayerFormClient.BURROW;
            case "testmenu" -> PlayerFormClient.TEST_MENU;
            case "ability1" -> PlayerFormClient.ABILITY[0];
            case "ability2" -> PlayerFormClient.ABILITY[1];
            case "ability3" -> PlayerFormClient.ABILITY[2];
            case "ability4", "display4" -> PlayerFormClient.GLOW;
            case "apex" -> PlayerFormClient.APEX_MOVE;
            case "style" -> PlayerFormClient.STYLE_ABILITY;
            case "map" -> DeepClient.MAP;
            case "jump" -> net.minecraft.client.Minecraft.getInstance().options.keyJump;
            case "orders" -> PlayerFormClient.ORDERS;
            case "party" -> PlayerFormClient.PARTY;
            case "skills" -> PlayerFormClient.SKILLS;
            case "power" -> PlayerFormClient.SHIP_POWER;
            case "look" -> HelmClient.LOOK;
            case "cut" -> HelmClient.CUT;
            case "boost" -> HelmClient.BOOST;
            case "autopilot" -> HelmClient.AUTO;
            case "powerleft" -> ShipPowerClient.LEFT;
            case "powerright" -> ShipPowerClient.RIGHT;
            case "powermore" -> ShipPowerClient.MORE;
            case "powerless" -> ShipPowerClient.LESS;
            case "seat" -> ShipPowerClient.SEAT;
            case "inside" -> ShipPowerClient.INSIDE;
            case "dock" -> ShipPowerClient.DOCK;
            case "mark" -> ShipPowerClient.MARK;
            case "hail" -> ShipPowerClient.HAIL;
            default -> null;
        };
        if (token.equals("sneak")) k = net.minecraft.client.Minecraft.getInstance().options.keyShift;
        if (token.equals("swaphands")) k = net.minecraft.client.Minecraft.getInstance().options.keySwapOffhand;
        return k == null ? token : k.getTranslatedKeyMessage().getString();
    }
}
