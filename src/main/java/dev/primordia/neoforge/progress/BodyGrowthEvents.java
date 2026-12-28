package dev.primordia.neoforge.progress;

import dev.primordia.api.event.CityEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.progress.BodyGrowth;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.PlanetLife;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Optional;
import java.util.UUID;

/**
 * Your body keeps evolving after the Creature stage (Fable's gameplay review, step 1). A rival tribe won and each
 * town level raise the complexity cap, and so does each new kind of planet landed on; a rival city won gives tier IV of a part its species wears. Rules:
 * {@link BodyGrowth}. Wins are kept on the player ({@link EvolutionData#growth}) so each counts once, and a chief who
 * was away when a win happened catches up when they log in.
 */
public final class BodyGrowthEvents {
    private BodyGrowthEvents() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) catchUp(p);
        });
        NeoForge.EVENT_BUS.addListener((CityEvent.Joined e) -> cityWon(e.getServer(), e.getCity(), e.getTown()));
    }

    /** Which stage's allies hatch with your body, for the win message. */
    enum Who { KIN, CITIZENS, COLONISTS }

    /**
     * Adds growth keys and, if the cap rose, says so: the new cap, and that kin or citizens hatch with your body so
     * the whole tribe grows with you. Returns whether the cap rose.
     */
    static boolean grow(ServerPlayer p, Who who, String... keys) {
        EvolutionData before = Evolution.get(p), after = before;
        for (String k : keys) after = after.grow(k);
        if (after == before) return false;
        Evolution.set(p, after);
        int was = before.complexityCap(), now = after.complexityCap();
        if (now <= was) return false;
        // The last win of a stage's growth is an evolution level too, and the toast says that instead.
        int level = after.shownLevel();
        boolean rose = level > before.shownLevel() && level > dev.primordia.core.progress.DnaRewards.MAX_LEVEL;
        if (rose) dev.primordia.neoforge.data.Journals.note(p, dev.primordia.core.journal.Chronicle.Kind.LEVEL, String.valueOf(level), "");
        // One toast, not a "Your body grows" toast and a "Your creature" toast saying the same (tribe playtest, Dec 2026).
        Component detail = Notify.text("progress.body_growth.cap", was, now).append(Component.literal(" "))
                .append(Notify.text(switch (who) {
                    case KIN -> "progress.body_growth.kin";
                    case CITIZENS -> "progress.body_growth.citizens";
                    case COLONISTS -> "progress.body_growth.colonists";
                }).withStyle(ChatFormatting.GRAY));
        if (rose) Notify.Toast.of("evolution_level").title("progress.progression.evolution_level", level).detail(detail).send(p);
        else Notify.toast(p, "progress.body_growth.title", detail);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.MILESTONE.get(), SoundSource.PLAYERS, 0.8f, 1.2f);
        return true;
    }

    /** The chief won a rival tribe. */
    public static void rivalWon(ServerPlayer chief, UUID rival) {
        grow(chief, Who.KIN, BodyGrowth.rivalKey(rival));
    }

    /** A town reached {@code level}: every member online grows (levels below it count too, for a member who joined late). */
    public static void townRaised(MinecraftServer server, Town t) {
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null) grow(p, Who.CITIZENS, levelKeys(t.level()));
        }
    }

    static String[] levelKeys(int level) {
        int n = Math.max(0, Math.min(BodyGrowth.TOWN_LEVELS, level));
        String[] keys = new String[n];
        for (int l = 1; l <= n; l++) keys[l - 1] = BodyGrowth.townLevelKey(l);
        return keys;
    }

    /**
     * The kinds of planet a player has landed on grow their body, once their own Civilization is finished: a Creature
     * carried along in a friend's ship gains nothing yet. Every planet they ever landed on counts, so whoever landed
     * before this release, or as a passenger, gets it all at once.
     */
    public static void planets(ServerPlayer p) {
        if (!PlanetLife.tools(p)) return;
        String[] keys = PlanetLife.landedOn(p).stream().flatMap(planet -> BodyGrowth.planetKind(planet).stream()).distinct().map(BodyGrowth::planetKey).toArray(String[]::new);
        if (keys.length > 0) grow(p, Who.COLONISTS, keys);
    }

    /** Somebody stands on a planet: if it is a kind their body hasn't grown from, it does. Asked each second, so the common case is one look. */
    public static void on(ServerPlayer p, dev.primordia.core.voyage.Planet planet) {
        BodyGrowth.planetKind(planet).filter(k -> !Evolution.get(p).growth().contains(BodyGrowth.planetKey(k))).ifPresent(k -> planets(p));
    }

    /** A rival city joined a town: every member online gets tier IV of a part line its species wears. */
    static void cityWon(MinecraftServer server, UUID city, UUID town) {
        Optional<Town> t = TownSavedData.get(server).get(town);
        if (t.isEmpty()) return;
        var c = RivalCityData.get(server).get(city);
        for (UUID m : RivalCities.members(server, t.get())) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p == null) continue;
            if (c.isPresent() && !c.get().castle()) CivFirstEvents.city(p, city, c.get().name());
            tierFour(p, city);
        }
    }

    /** Tier IV from one city, once per player and city. Returns the part, if one was given. */
    public static Optional<String> tierFour(ServerPlayer p, UUID city) {
        String key = BodyGrowth.cityKey(city);
        EvolutionData d = Evolution.get(p);
        if (d.growth().contains(key) || !dev.primordia.neoforge.form.Forms.isEvolved(p)) return Optional.empty();
        var c = RivalCityData.get(p.server).get(city);
        if (c.isEmpty()) return Optional.empty();
        var species = dev.primordia.neoforge.species.SpeciesRegistry.get(p.server).find(c.get().species());
        if (species.isEmpty()) return Optional.empty();
        var worn = species.get().body().parts().stream().map(pl -> pl.partId()).toList();
        Optional<String> part = BodyGrowth.tierFour(worn, d.unlockedParts(), PartDataLoader.INSTANCE);
        Evolution.set(p, d.grow(key));
        if (part.isEmpty()) return part;
        Evolution.set(p, Evolution.get(p).unlock(part.get()));
        dev.primordia.neoforge.data.Journals.foundPart(p, part.get(), dev.primordia.core.journal.PartFind.CITY);
        Component name = Component.literal(Progression.prettyPart(part.get())).withStyle(ChatFormatting.YELLOW);
        Notify.toast(p, "progress.body_growth.title", Notify.text("progress.body_growth.tier_four", name, c.get().name())
                .append(Component.literal(" "))
                .append(Notify.text("progress.body_growth.citizens").withStyle(ChatFormatting.GRAY)));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.MILESTONE.get(), SoundSource.PLAYERS, 0.8f, 1.2f);
        return part;
    }

    /** At login: rivals your tribe won and town levels reached while you were away still grow your body, and so do planets landed on before this counted. */
    public static void catchUp(ServerPlayer p) {
        MinecraftServer server = p.server;
        TribeSavedData.get(server).ledBy(p.getUUID()).ifPresent(tribe -> {
            var won = RivalSavedData.get(server).of(tribe.id()).stream().filter(RivalTribe::won)
                    .map(r -> BodyGrowth.rivalKey(r.id())).toArray(String[]::new);
            if (won.length > 0) grow(p, Who.KIN, won);
        });
        RivalCities.townOf(server, p.getUUID()).ifPresent(t -> {
            if (t.level() > 0) grow(p, Who.CITIZENS, levelKeys(t.level()));
        });
        planets(p);
    }
}
