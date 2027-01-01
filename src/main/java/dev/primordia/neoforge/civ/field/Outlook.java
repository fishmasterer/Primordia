package dev.primordia.neoforge.civ.field;

import dev.primordia.core.battle.Breed;
import dev.primordia.core.battle.Hour;
import dev.primordia.core.field.FieldPlace;
import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.field.FieldRules;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

/**
 * What a player is told before a battle of the ground, the hour and how the other people holds (docs/battle-ai.md, "Bodies, ground and hour"), so that
 * where and when to meet an army is a choice.
 */
public final class Outlook {
    private Outlook() {}

    /** Ticks between two looks at where a player's army stands, and how many squares are remembered. */
    private static final int LOOK = 100, KEPT = 64;

    private record Square(String dim, int x, int z) {}

    /** What squares are like, read ahead of time and off the server's thread: it takes a good part of a second. */
    private static final ServerScoped<Map<Square, CompletableFuture<FieldPlace>>> read = ServerScoped.of(() -> new LinkedHashMap<Square, CompletableFuture<FieldPlace>>() { // memory-only: read again when asked for
        @Override
        protected boolean removeEldestEntry(Map.Entry<Square, CompletableFuture<FieldPlace>> e) {
            return size() > KEPT;
        }
    });

    static void register() {
        WorldClock.every(LOOK, server -> {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) if (Meetings.ready(p).isPresent()) ground(p);
        });
    }

    /** What the battlefield here would be made from. Empty while it is still being read. */
    private static Optional<FieldPlace> ground(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        int x = FieldRules.square(p.getBlockX()), z = FieldRules.square(p.getBlockZ());
        String dim = level.dimension().location().toString();
        Optional<FieldPlace> known = FieldBook.get(p.server).find(dim, x, z).map(FieldBook.Field::place);
        if (known.isPresent()) return known;
        CompletableFuture<FieldPlace> f = read.get().computeIfAbsent(new Square(dim, x, z), k -> CompletableFuture.supplyAsync(() -> FieldReader.read(level, x, z), Util.backgroundExecutor()));
        return f.isCompletedExceptionally() ? Optional.empty() : Optional.ofNullable(f.getNow(null));
    }

    /** The lines for a talk before a battle: the ground, the hour, and how the other people breaks. */
    static List<Component> notes(ServerPlayer p, @Nullable FieldForce ours, @Nullable FieldForce foes) {
        if (ours == null || foes == null) return List.of();
        List<Component> out = new ArrayList<>();
        Map<FieldForce.Unit, Breed> us = breeds(p.server, ours), them = breeds(p.server, foes);
        ground(p).ifPresent(g -> {
            FieldPlan.Form form = FieldPlan.form(g);
            out.add(Notify.text("civ.outlook.ground." + form.name().toLowerCase(java.util.Locale.ROOT)));
            if (form == FieldPlan.Form.FORDS || form == FieldPlan.Form.MARSH || form == FieldPlan.Form.SHORE)
                out.add(Notify.text("civ.outlook.water", percent(us, Breed::swims), percent(them, Breed::swims)));
        });
        Hour hour = Hour.at(p.level().getDayTime());
        out.add(Notify.text("civ.outlook.hour." + hour.id(), Notify.text("civ.outlook.awake." + awake(us, hour)), Notify.text("civ.outlook.awake." + awake(them, hour))));
        WayOfLife way = way(them);
        boolean home = way == WayOfLife.HERD && foes.units().stream().anyMatch(u -> foes.home(p.server, u).filter(h -> h.near(p.getX(), p.getZ())).isPresent());
        out.add(Notify.text("civ.outlook.holds." + way.id() + (home ? "_home" : "")));
        return out;
    }

    /** What a player would be told now of a battle between these two. */
    public static List<String> forTestsNotes(ServerPlayer p, FieldForce ours, FieldForce foes) {
        return notes(p, ours, foes).stream().map(Component::getString).toList();
    }

    private static Map<FieldForce.Unit, Breed> breeds(MinecraftServer server, FieldForce f) {
        Map<FieldForce.Unit, Breed> out = new java.util.IdentityHashMap<>();
        for (FieldForce.Unit u : f.units()) out.put(u, f.breed(server, u, f.people(server, u)));
        return out;
    }

    /** What share of a side is so, in hundredths. */
    private static int percent(Map<FieldForce.Unit, Breed> of, Predicate<Breed> is) {
        int all = 0, n = 0;
        for (var e : of.entrySet()) {
            all += e.getKey().count();
            if (is.test(e.getValue())) n += e.getKey().count();
        }
        return all == 0 ? 0 : 100 * n / all;
    }

    /** How awake a side is at an hour: in its own hours, half out of them, or out of them. */
    private static String awake(Map<FieldForce.Unit, Breed> of, Hour hour) {
        double all = 0, off = 0;
        for (var e : of.entrySet()) {
            all += e.getKey().count();
            off += e.getKey().count() * hour.off(e.getValue().waking());
        }
        double n = all == 0 ? 0 : off / all;
        return n < 0.25 ? "own" : n < 0.75 ? "half" : "out";
    }

    /** How most of a side live. */
    private static WayOfLife way(Map<FieldForce.Unit, Breed> of) {
        Map<WayOfLife, Integer> n = new EnumMap<>(WayOfLife.class);
        of.forEach((u, b) -> n.merge(b.way(), u.count(), Integer::sum));
        return n.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(WayOfLife.HERD);
    }
}
