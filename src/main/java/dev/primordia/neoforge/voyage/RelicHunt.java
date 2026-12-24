package dev.primordia.neoforge.voyage;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.Relics;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.common.NeoForge;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Relics on the planets ({@link Relics}): found at a generated planet's sites, at a story planet's Waymark, or dug up
 * where the Survey Lens points. Each spot gives a team its relic once. A relic is an item to keep, show in a Relic Case,
 * give to an empire as a rare gift or sell at a Trade Post; the team's collection remembers every relic it has found,
 * and a finished set pays once. A team is a town, or a player with none. Spots and paid sets are also kept under the
 * player's own id, so leaving a team or founding a new town never makes a spot fresh again: one copy per player, ever.
 */
public final class RelicHunt {
    private RelicHunt() {}

    /**
     * Every team's finds, and every player's own, kept in {@code primordia_voyage}. A town that disbands keeps its
     * records for ever: they are small, and dropping them would let its members find everything again.
     */
    static final class Record {
        /** Each team's relics, by id, with where each was first found ("planet name"). */
        final Map<UUID, Map<String, String>> found = new LinkedHashMap<>();
        /** Each team's spots already given up, as "planet|key". */
        final Map<UUID, Set<String>> spots = new LinkedHashMap<>();
        /** Each team's sets that have paid. */
        final Map<UUID, Set<String>> paid = new LinkedHashMap<>();

        CompoundTag write() {
            CompoundTag t = new CompoundTag();
            CompoundTag f = new CompoundTag();
            found.forEach((team, m) -> {
                CompoundTag e = new CompoundTag();
                m.forEach(e::putString);
                f.put(team.toString(), e);
            });
            t.put("Found", f);
            t.put("Spots", sets(spots));
            t.put("Paid", sets(paid));
            return t;
        }

        private static CompoundTag sets(Map<UUID, Set<String>> m) {
            CompoundTag t = new CompoundTag();
            m.forEach((team, s) -> {
                ListTag l = new ListTag();
                for (String x : s) l.add(StringTag.valueOf(x));
                t.put(team.toString(), l);
            });
            return t;
        }

        private static void sets(CompoundTag t, Map<UUID, Set<String>> into) {
            for (String k : t.getAllKeys()) {
                Set<String> s = new LinkedHashSet<>();
                for (Tag x : t.getList(k, Tag.TAG_STRING)) s.add(x.getAsString());
                uuid(k).ifPresent(id -> into.put(id, s));
            }
        }

        /** A saved key, or nothing for a bad one: a bad key must not stop the world loading. */
        private static Optional<UUID> uuid(String k) {
            try {
                return Optional.of(UUID.fromString(k));
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
        }

        /** Whether the team or the player has had this. */
        static boolean had(Map<UUID, Set<String>> m, UUID team, UUID player, String what) {
            return m.getOrDefault(team, Set.of()).contains(what) || m.getOrDefault(player, Set.of()).contains(what);
        }

        /** Marks this as had by the team and the player both. */
        static void mark(Map<UUID, Set<String>> m, UUID team, UUID player, String what) {
            m.computeIfAbsent(team, k -> new LinkedHashSet<>()).add(what);
            m.computeIfAbsent(player, k -> new LinkedHashSet<>()).add(what);
        }

        void read(CompoundTag t) {
            CompoundTag f = t.getCompound("Found");
            for (String k : f.getAllKeys()) {
                Map<String, String> m = new LinkedHashMap<>();
                for (String id : f.getCompound(k).getAllKeys()) m.put(id, f.getCompound(k).getString(id));
                uuid(k).ifPresent(id -> found.put(id, m));
            }
            sets(t.getCompound("Spots"), spots);
            sets(t.getCompound("Paid"), paid);
        }
    }

    static UUID team(MinecraftServer server, UUID player) {
        return RivalCities.townOf(server, player).map(Town::id).orElse(player);
    }

    /** The relics a player's team has found, and those they found themselves before, by id, with where. */
    public static Map<String, String> found(ServerPlayer p) {
        Record r = Voyage.Data.get(p.server).relics;
        Map<String, String> out = new LinkedHashMap<>(r.found.getOrDefault(team(p.server, p.getUUID()), Map.of()));
        r.found.getOrDefault(p.getUUID(), Map.of()).forEach(out::putIfAbsent);
        return out;
    }

    /** A planet's relics on this server. */
    static List<Relics.Placed> on(MinecraftServer server, String planetId) {
        Planet planet = Planets.get(planetId).orElse(null);
        if (planet == null) return List.of();
        int sites = dev.primordia.neoforge.worldgen.RuntimePlanets.recipe(server, planetId).map(r -> r.sites().size()).orElse(0);
        boolean waymark = planet.ring() != 0 && planet.life().hasWaymark();
        boolean made = dev.primordia.core.galaxy.PlanetId.ofDimension(planetId).isPresent();
        return Relics.on(server.overworld().getSeed(), planetId, sites, waymark, !made ? Relics.Ground.STORY : planet.life().isNone() ? Relics.Ground.DEAD : Relics.Ground.LIVING, dev.primordia.core.galaxy.PlanetRecipe.EDGE);
    }

    // ---- finding -----------------------------------------------------------------------------------------------

    /** A player reached one of a generated planet's sites. */
    static void site(ServerPlayer p, String planetId, int index) {
        on(p.server, planetId).stream().filter(x -> x.where() == Relics.Where.SITE && x.index() == index).findFirst().ifPresent(x -> {
            if (find(p, planetId, x)) Adventures.atRelic(p, planetId, index);
        });
    }

    /**
     * The story planets whose Waymark still holds a relic for this player's team, as planet name and relic id, nearest
     * ring first: what a Waymark Rubbing from a Minecraft chest points to ({@link dev.primordia.neoforge.vanilla.VanillaTies}).
     */
    public static List<Map.Entry<String, String>> waymarksLeft(ServerPlayer p) {
        Record r = Voyage.Data.get(p.server).relics;
        UUID team = team(p.server, p.getUUID());
        List<Map.Entry<String, Planet>> planets = new java.util.ArrayList<>(Planets.all().entrySet());
        planets.sort(java.util.Comparator.<Map.Entry<String, Planet>>comparingInt(e -> Math.abs(e.getValue().ring())).thenComparing(Map.Entry::getKey));
        List<Map.Entry<String, String>> out = new java.util.ArrayList<>();
        for (var e : planets) {
            if (e.getValue().ring() == 0 || !e.getValue().life().hasWaymark()) continue;
            for (Relics.Placed x : on(p.server, e.getKey()))
                if (x.where() == Relics.Where.WAYMARK && !Record.had(r.spots, team, p.getUUID(), e.getKey() + "|" + x.key()))
                    out.add(Map.entry(e.getValue().name(), x.relic()));
        }
        return out;
    }

    /** A player took a planet's Waymark mark. */
    static void waymark(ServerPlayer p, String planetId) {
        on(p.server, planetId).stream().filter(x -> x.where() == Relics.Where.WAYMARK).findFirst().ifPresent(x -> find(p, planetId, x));
    }

    /**
     * The Survey Lens near a buried relic the team hasn't dug up: close by it brings it up; further off, when asked,
     * it points. Returns whether it had anything to say.
     *
     * @param ask whether the player is looking for finds (crouched, or nothing else to point to)
     */
    static boolean lens(ServerPlayer p, String planetId, boolean ask) {
        if (!(p.level() instanceof PlanetLevel)) return false;
        Relics.Placed x = buried(p, planetId).stream().min(java.util.Comparator.comparingDouble(b -> Math.hypot(b.x() + 0.5 - p.getX(), b.z() + 0.5 - p.getZ()))).orElse(null);
        if (x == null) return false;
        double dx = x.x() + 0.5 - p.getX(), dz = x.z() + 0.5 - p.getZ(), d = Math.hypot(dx, dz);
        if (d <= Relics.DIG_RANGE) {
            find(p, planetId, x);
            return true;
        }
        if (!ask) return false;
        Notify.bar(p, Notify.Tone.HINT, "voyage.relic.lens", (int) Math.round(d), Notify.text("voyage.life.compass." + SurveyRules.compass(dx, dz)));
        return true;
    }

    /** The buried relics of a planet that a player's team hasn't dug up. */
    static List<Relics.Placed> buried(ServerPlayer p, String planetId) {
        Record r = Voyage.Data.get(p.server).relics;
        UUID team = team(p.server, p.getUUID());
        return on(p.server, planetId).stream().filter(x -> x.where() == Relics.Where.BURIED && !Record.had(r.spots, team, p.getUUID(), planetId + "|" + x.key())).toList();
    }

    /** Gives a team its relic from a spot, once, and never twice to one player, whichever team they are in. Returns whether it did. */
    static boolean find(ServerPlayer p, String planetId, Relics.Placed x) {
        Record r = Voyage.Data.get(p.server).relics;
        UUID team = team(p.server, p.getUUID()), me = p.getUUID();
        String spot = planetId + "|" + x.key();
        if (Record.had(r.spots, team, me, spot)) return false;
        Record.mark(r.spots, team, me, spot);
        String where = Planets.get(planetId).map(Planet::name).orElse(planetId);
        boolean fresh = r.found.computeIfAbsent(team, k -> new LinkedHashMap<>()).putIfAbsent(x.relic(), where) == null;
        fresh |= r.found.computeIfAbsent(me, k -> new LinkedHashMap<>()).putIfAbsent(x.relic(), where) == null;
        Voyage.Data.get(p.server).setDirty();
        ItemStack item = RelicItem.of(x.relic());
        if (!p.getInventory().add(item)) p.drop(item, false);
        Notify.Toast.of("relics").title("voyage.relic.found", Component.translatable("primordia.relic." + x.relic()))
                .detail(Component.translatable("primordia.relic." + x.relic() + ".text")).icon(item).send(p);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.8f, 1.2f);
        if (fresh) settle(p, team);
        return true;
    }

    /** Pays any set the team and the player have finished between them, once: not again to the team, nor to the player. */
    static void settle(ServerPlayer p, UUID team) {
        Record r = Voyage.Data.get(p.server).relics;
        for (Relics.Set s : Relics.finished(found(p).keySet())) {
            if (Record.had(r.paid, team, p.getUUID(), s.id())) continue;
            Record.mark(r.paid, team, p.getUUID(), s.id());
            Voyage.Data.get(p.server).setDirty();
            Progression.giveDna(p, Relics.SET_DNA, "a finished set of relics");
            NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.RELIC_SET, s.id()));
            if (s.reward == Relics.Reward.LICENCE) {
                List<UUID> members = new java.util.ArrayList<>(Voyage.town(p).map(t -> RivalCities.members(p.server, t)).orElse(List.of()));
                if (!members.contains(p.getUUID())) members.add(p.getUUID());
                for (String module : dev.primordia.core.voyage.ship.Makers.line(s.gives))
                    dev.primordia.core.voyage.ship.Modules.get(module).ifPresent(v -> members.forEach(m -> Voyage.Data.get(p.server).addDrive(m, v.unlock())));
            }
            Notify.chat(p, Notify.Tone.NEWS, "voyage.relic.set_done", Component.translatable("primordia.relic.set." + s.id()), Relics.SET_DNA,
                    Component.translatable("primordia.relic.set." + s.id() + ".gives"));
        }
    }

    /** The Forgeheart's extra lines for a player's team. */
    static List<String> kilnLines(ServerPlayer p) {
        return Relics.kilnLines(found(p).keySet());
    }

    // ---- what they are worth -----------------------------------------------------------------------------------

    /** Sells or gives the relic in a player's main hand to an empire they are talking with. */
    static boolean trade(ServerPlayer p, UUID town, String empireId, Empire e, boolean gift) {
        ItemStack held = p.getItemInHand(InteractionHand.MAIN_HAND);
        Optional<String> relic = RelicItem.id(held);
        if (relic.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.relic.hold_one");
            return false;
        }
        var r = Empires.relation(p.server, town, empireId);
        if (gift) {
            if (!EmpireRules.takesGifts(e, r.stance())) {
                Notify.bar(p, Notify.Tone.DANGER, "voyage.empire.no_gifts", e.name());
                return false;
            }
            held.shrink(1);
            // A relic is a rare gift, worth more to some temperaments than others; standing remembers it and it fades.
            var felt = Standing.feel(p.server, town, empireId, EmpireDeeds.RARE_GIFT, Relics.giftWorth(e.trait()), p);
            Notify.bar(p, Notify.Tone.NEWS, "voyage.relic.given", e.name(), felt.delta(), Empires.relation(p.server, town, empireId).meter());
            NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.GIFT_GIVEN, empireId));
            return true;
        }
        if (!EmpireRules.trades(r.stance())) {
            Notify.bar(p, Notify.Tone.DANGER, "voyage.empire.no_trade", e.name());
            return false;
        }
        int price = Relics.price(e.trait());
        held.shrink(1);
        Money.earn(p, price, dev.primordia.core.money.MoneyRules.RELIC_SOLD);
        Standing.feel(p.server, town, empireId, EmpireDeeds.TRADE_DONE, 1, p);
        Notify.bar(p, Notify.Tone.NEWS, "voyage.relic.sold", Component.translatable("primordia.relic." + relic.get()), Money.text(price));
        return true;
    }

    // ---- the page ----------------------------------------------------------------------------------------------

    /** The Journal's Relics tab: every relic the team has found, with where. */
    static CompoundTag page(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        found(p).forEach(t::putString);
        return t;
    }

    // ---- the item ----------------------------------------------------------------------------------------------

    /** A relic: which one is kept on the stack. */
    public static class RelicItem extends Item {
        public RelicItem(Properties props) {
            super(props);
        }

        public static ItemStack of(String relic) {
            ItemStack s = new ItemStack(Voyage.RELIC.get());
            CompoundTag t = new CompoundTag();
            t.putString("Relic", relic);
            s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
            return s;
        }

        public static Optional<String> id(ItemStack s) {
            if (!(s.getItem() instanceof RelicItem)) return Optional.empty();
            String id = s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getString("Relic");
            return Relics.valid(id) ? Optional.of(id) : Optional.empty();
        }

        @Override
        public Component getName(ItemStack s) {
            return id(s).<Component>map(id -> Component.translatable("primordia.relic." + id)).orElseGet(() -> super.getName(s));
        }

        @Override
        public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            id(s).ifPresent(id -> {
                Relics.setOf(id).ifPresent(set -> lines.add(Component.translatable("primordia.relic.set." + set.id()).withStyle(ChatFormatting.GOLD)));
                lines.add(Component.translatable("primordia.relic." + id + ".text").withStyle(ChatFormatting.GRAY));
            });
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static List<Relics.Placed> forTestsOn(MinecraftServer server, String planetId) {
        return on(server, planetId);
    }

    public static void forTestsFind(ServerPlayer p, String planetId, Relics.Placed x) {
        find(p, planetId, x);
    }

    public static boolean forTestsTrade(ServerPlayer p, String empireId, boolean gift) {
        var town = Voyage.town(p).orElseThrow();
        return trade(p, town.id(), empireId, Empires.get(empireId).orElseThrow(), gift);
    }

    public static void forTestsForget(MinecraftServer server, UUID player) {
        Record r = Voyage.Data.get(server).relics;
        for (UUID id : List.of(team(server, player), player)) {
            r.found.remove(id);
            r.spots.remove(id);
            r.paid.remove(id);
        }
        Voyage.Data.get(server).setDirty();
    }
}
