package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ship.FirstShip;
import dev.primordia.core.voyage.ship.FlightCheck;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.ShipPalettes;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashSet;
import java.util.Set;

/**
 * What each player has learnt of the Shipyard: how far they are in the First ship guide ({@link FirstShip}), and which of the
 * modules opened to them they haven't looked at yet. Kept with the player's ships, so it is the same from any pad.
 */
final class ShipLessons {
    private ShipLessons() {}

    /**
     * What is kept: {@code step:<id>} for a step done, {@code off} while the guide is put away, {@code new:<module>} and
     * {@code seen:<module>}, and the paints kept to use again ({@link ShipPalettes}).
     */
    private static final String STEP = "step:", OFF = "off", NEW = "new:", SEEN = "seen:";

    /** For the Shipyard: the steps done, whether the guide is put away, and what is new in the list. */
    static CompoundTag write(ServerPlayer p) {
        Set<String> all = Voyage.Data.get(p.server).learnt(p.getUUID());
        CompoundTag out = new CompoundTag();
        out.putBoolean("Off", all.contains(OFF));
        out.put("Steps", list(all, STEP));
        out.put("New", list(all, NEW));
        ListTag palettes = new ListTag();
        for (var pal : ShipPalettes.read(all)) palettes.add(StringTag.valueOf(pal.map(ShipPalettes.Palette::encode).orElse("")));
        out.put("Palettes", palettes);
        return out;
    }

    private static ListTag list(Set<String> all, String kind) {
        ListTag out = new ListTag();
        all.stream().filter(s -> s.startsWith(kind)).sorted().forEach(s -> out.add(StringTag.valueOf(s.substring(kind.length()))));
        return out;
    }

    /** Looks for modules opened since the last time and says so once. The first time, what a player had already isn't new. */
    static void announce(ServerPlayer p) {
        Voyage.Data d = Voyage.Data.get(p.server);
        Set<String> all = new HashSet<>(d.learnt(p.getUUID())), found = Voyage.found(p);
        boolean first = all.stream().noneMatch(s -> s.startsWith(SEEN) || s.startsWith(NEW));
        String name = "";
        int more = -1;
        for (String id : Modules.ids()) {
            ModuleVariant v = Modules.get(id).orElseThrow();
            if (all.contains(SEEN + id) || all.contains(NEW + id) || !FlightCheck.available(v, found)) continue;
            // What anyone may build from the start is never news.
            boolean news = !first && !v.unlock().isEmpty();
            if (!first && !news) continue;
            all.add((news ? NEW : SEEN) + id);
            if (!news) continue;
            if (name.isEmpty()) name = v.name();
            more++;
        }
        d.learnt(p.getUUID(), all);
        if (more == 0) Notify.chat(p, Notify.Tone.NEWS, "voyage.modules.new", name);
        else if (more > 0) Notify.chat(p, Notify.Tone.NEWS, "voyage.modules.new.more", name, more);
    }

    /**
     * What the player did in the Shipyard, or asked for in the Journal. A step is their game's word for it, which is fine while
     * it only moves the guide on: before a step earns anything, the server has to work it out for itself.
     *
     * @param what a step's id once it is done, {@code off} or {@code on} to put the guide away or take it out, {@code again}
     *             to start it over, or {@code looked:<module>}
     */
    static void act(ServerPlayer p, String what) {
        Voyage.Data d = Voyage.Data.get(p.server);
        Set<String> all = new HashSet<>(d.learnt(p.getUUID()));
        switch (what) {
            case "off" -> all.add(OFF);
            case "on" -> all.remove(OFF);
            case "again" -> all.removeIf(s -> s.equals(OFF) || s.startsWith(STEP));
            default -> {
                if (what.startsWith("palette:")) { // keep a paint to use again, or empty its slot
                    var keep = ShipPalettes.keep(what.substring("palette:".length()));
                    if (keep.isEmpty()) return;
                    all.removeIf(s -> s.startsWith(ShipPalettes.KEY + keep.get().slot() + "="));
                    keep.get().palette().ifPresent(pal -> all.add(ShipPalettes.line(keep.get().slot(), pal)));
                } else if (what.startsWith("looked:")) {
                    String id = what.substring("looked:".length());
                    if (!all.remove(NEW + id)) return;
                    all.add(SEEN + id);
                } else if (FirstShip.Step.byId(what).isPresent()) all.add(STEP + what);
                else return;
            }
        }
        d.learnt(p.getUUID(), all);
    }
}
