package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.HeroActionPayload;
import dev.primordia.neoforge.network.HeroActionPayload.Action;
import dev.primordia.neoforge.network.HeroPickPayload;
import dev.primordia.neoforge.network.HeroPickPayload.Row;
import dev.primordia.neoforge.network.HeroPickPayload.Who;
import dev.primordia.neoforge.network.WarMapPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Something to pick for a hero to do ({@link HeroDutyScreen}), or somebody to pick for a place ({@link HeroLineScreen}): what both share. The
 * server says what there is ({@link HeroPickPayload}, docs/heroes.md).
 */
public abstract class HeroPickScreen extends WordsScreen {
    HeroPickPayload view;
    /** What it was opened from, and goes back to. */
    @Nullable private final Screen under;
    @Nullable Row picked;

    HeroPickScreen(HeroPickPayload view, @Nullable Screen under) {
        super(view.title());
        this.view = view;
        this.under = under;
    }

    // ---- opening it --------------------------------------------------------------------------------------------------

    /** Asks the server what a hero of the player's could do. */
    static void ask(UUID hero) { send(Action.DUTIES, hero, ""); }

    /** Asks the server who could govern a place: the town by its own id, or a city it holds. */
    public static void askGovernor(UUID place) { send(Action.GOVERNORS, place, ""); }

    /** Asks the server who could be sent to a city, and to do what. */
    public static void askSend(UUID city) { send(Action.SEND, city, ""); }

    /** The same for a city of which only the place is known, as on the Atlas. */
    static void askSend(int x, int z) { send(Action.SEND, HeroActionPayload.NOBODY, x + "," + z); }

    /** Asks the server which member of the town a place it holds could be given to. */
    static void askFief(UUID place) { send(Action.FIEFS, place, ""); }

    private static void send(Action what, UUID about, String duty) { PacketDistributor.sendToServer(new HeroActionPayload(what, about, duty)); }

    static void got(HeroPickPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        Screen under = mc.screen instanceof HeroPickScreen s ? s.under : mc.screen;
        mc.setScreen(msg.talk() ? new HeroDutyScreen(msg, under) : msg.city().isPresent() ? new HeroSendScreen(msg, under) : new HeroLineScreen(msg, under));
    }

    /** For the pictures: opens it over what is open now. */
    static void forShots(HeroPickPayload msg) { got(msg); }

    @Override
    public void onClose() { minecraft.setScreen(under); }

    // ---- what is picked ----------------------------------------------------------------------------------------------

    void pick(Row r) {
        picked = r;
        rebuildWidgets();
    }

    /** How the rows begin that set out with soldiers from home, before their number is chosen. */
    static final String HOME = HeroPickPayload.LEAD + ":0:";

    /** How many soldiers from home are chosen. */
    int troops() { return 0; }

    /** Does what the gold button says. */
    void done() {
        Row r = picked;
        if (r == null || !r.can()) return;
        onClose();
        if (r.duty().endsWith(HeroPickPayload.PLACE)) {
            int with = r.duty().equals(HeroPickPayload.PLACE) ? 0 : troops();
            if (under instanceof AtlasScreen map) map.placeFor(r.hero(), with);
            else AtlasScreen.openPlacing(r.hero(), with);
            return;
        }
        if (r.duty().startsWith(HeroPickPayload.SEND)) {
            askSend(UUID.fromString(r.duty().substring(HeroPickPayload.SEND.length())));
            return;
        }
        send(Action.DUTY, r.hero(), r.duty().startsWith(HOME) ? HeroPickPayload.LEAD + ":" + troops() + ":" + r.duty().substring(HOME.length()) : r.duty());
        // What it was opened from shows how things are now.
        if (under instanceof AtlasScreen) PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.AGAIN, 0, 0, ""));
        else if (under instanceof HeroScreen) HeroScreen.ask(r.hero());
        else if (under instanceof TownSheetScreen sheet) sheet.again();
    }

    /** The gold button for a row, named after what kind of thing it is. */
    FinePress gold(Row r) {
        String does = r.duty().equals("relieve") ? "relieve" : r.group();
        FinePress b = FinePress.gold(Tidepool.fit(font, Tidepool.tr("hero.pick.do." + does, who(r.hero()).map(Who::name).orElse("")), (int) (w * 0.55)), this::done);
        b.active = r.can() && !(r.now() && !does.equals("relieve"));
        return b;
    }

    /** The word that leads to a hero's page, or back to it where this was opened from there. */
    FinePress page(UUID hero) { return FinePress.word(Tidepool.tr("hero.pick.page"), () -> { if (under instanceof HeroScreen) onClose(); else HeroScreen.ask(hero); }); }

    FinePress leave() { return FinePress.word(Tidepool.tr("talk.leave"), this::onClose); }

    static String text(Component c) { return Tidepool.named(c.getString()); }

    // ---- who is in it ------------------------------------------------------------------------------------------------

    java.util.Optional<Who> who(UUID id) { return view.who().stream().filter(x -> x.id().equals(id)).findFirst(); }

    @Override
    BlockPos place() { return minecraft.player.blockPosition(); }

    @Override
    Set<UUID> people() { return view.who().stream().map(Who::id).collect(Collectors.toSet()); }

    /** The creature itself where this game can see it, with what it wears, or else one made to look like it. */
    @Nullable
    CreatureEntity body(Who who) {
        CreatureEntity c = bodies().get(who.id());
        return c != null ? c : made("hero:" + who.id(), who.body().orElse(null));
    }

    /** Leaves out of the picture who would stand among them. */
    void clear(Set<Integer> out, Vec3 middle, double within) {
        for (Entity e : minecraft.level.entitiesForRendering()) if (e instanceof CreatureEntity && e.position().closerThan(middle, within)) out.add(e.getId());
    }

    static double[] at(Vec3 v) { return TalkLook.at(v); }

    static List<Row> of(List<Row> rows, String group) { return rows.stream().filter(r -> r.group().equals(group)).toList(); }
}
