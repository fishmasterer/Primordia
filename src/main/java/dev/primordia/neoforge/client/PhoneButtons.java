package dev.primordia.neoforge.client;

import com.google.gson.JsonObject;
import dev.primordia.core.tribe.MusicRules;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.tidepool.PartOffers;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the phone's ability buttons do now (docs/phone.md, "The buttons"): the same thumb roars in a fight, dances for a creature and blows the horn in a song.
 * The phone draws them where the HUD's own dials are, so what those show goes to it as well: how long until it works again, and the one that is asked for.
 */
final class PhoneButtons {
    private PhoneButtons() {}

    /** One button: what it says, whether it does anything now, whether it is the one asked for, and the seconds until it works again. */
    record Button(String name, boolean on, boolean lit, int seconds) {}

    private static Map<KeyMapping, Button> now = Map.of();

    /** What a key's button says now, or null for what it always says. */
    @Nullable
    static String label(KeyMapping k) {
        Button b = PhoneBridge.connected() ? now.get(k) : null;
        return b == null || b.name.isEmpty() ? null : b.name;
    }

    static JsonObject json(Minecraft mc) {
        now = read(mc);
        JsonObject out = new JsonObject();
        now.forEach((k, b) -> {
            JsonObject o = new JsonObject();
            if (!b.name.isEmpty()) o.addProperty("name", b.name);
            o.addProperty("on", b.on);
            if (b.lit) o.addProperty("lit", true);
            if (b.seconds > 0) o.addProperty("wait", b.seconds);
            out.add(k.getName(), o);
        });
        return out;
    }

    private static Map<KeyMapping, Button> read(Minecraft mc) {
        Map<KeyMapping, Button> out = new LinkedHashMap<>();
        if (mc.level == null || mc.player == null) return out;
        Button none = new Button("", false, false, 0);
        for (KeyMapping k : PlayerFormClient.ABILITY) out.put(k, none);
        out.put(PlayerFormClient.HEAVY, none);
        out.put(PlayerFormClient.STYLE_ABILITY, none);
        out.put(LookoutClient.LOOKOUT, new Button("", LookoutClient.usable(mc), LookoutClient.up(), 0));
        if (RhythmClient.active()) {
            for (var i : MusicRules.Instrument.values()) out.put(PlayerFormClient.ABILITY[i.ordinal()], new Button(tr(i.name()), true, false, 0));
            return out;
        }
        boolean young = dev.primordia.neoforge.stage.Stages.isSpawnling(mc.player), social = ClientState.socialStance;
        long tick = mc.level.getGameTime();
        List<Hud.Power> all = young ? TidePoolHud.powers(mc) : social ? Hud.displays(mc, tick) : Hud.abilities(tick);
        for (Hud.Power p : all) {
            // The displays' dials show no seconds, only how much is left.
            int wait = social && !young ? (int) Math.ceil(p.left() * dev.primordia.core.social.SocialRules.DISPLAY_COOLDOWN_TICKS / 20) : p.seconds();
            out.put(p.of(), new Button(p.says(), p.usable(), p.lit(), wait));
        }
        if (young) {
            int offered = Touch.card ? 0 : TidePoolHud.offered(); // else the parts themselves are touched
            for (int i = 0; i < offered; i++) out.put(PlayerFormClient.ABILITY[PartOffers.FIRST_KEY + i], new Button(Tidepool.tr("phone.offer", i + 1), true, true, 0));
            boolean mate = ClientState.dna() >= dev.primordia.core.tidepool.TidePoolRules.MATE_CALL_DNA;
            out.put(PlayerFormClient.STANCE, new Button(tr("mate"), mate, mate && MateMark.mine(mc) == null, 0));
        } else out.put(PlayerFormClient.STANCE, new Button("", true, social, 0));
        return out;
    }

    private static String tr(String key) { return Tidepool.tr("phone." + key.toLowerCase(Locale.ROOT)); }
}
