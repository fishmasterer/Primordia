package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.clan.Clan;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroHeart;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.roam.Leader;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.roam.WinOverRules;
import dev.primordia.core.civ.war.CaptiveRules;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.contest.TrialTuning;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.SkillParts;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.DoubleSupplier;

/**
 * Lords who were won over ({@code docs/winning-a-lord-over.md}, rules in {@link WinOverRules}). A town's leader asks a lord met on the
 * road; one who says yes is a hero of the leader's from then, their troops offer to serve the town, and somebody else leads their city.
 * Kept in {@code primordia_won_over}: when each lord last said no, and which heroes were lords.
 */
public final class WonOver {
    private WonOver() {}

    /**
     * @param asked the day each lord, by their own id, last said no
     * @param lords the lord each hero was, by the hero's id: one of them never leads anything again
     * @param duels the lords who were challenged at their people's contest not long ago, by their own id
     */
    public record Kept(Map<UUID, Long> asked, Map<UUID, UUID> lords, Map<UUID, Duelled> duels) {
        static final Kept NONE = new Kept(Map.of(), Map.of(), Map.of());

        public Kept {
            asked = Map.copyOf(asked);
            lords = Map.copyOf(lords);
            duels = Map.copyOf(duels);
        }

        Kept asked(UUID lord, long day) {
            Map<UUID, Long> m = new LinkedHashMap<>(asked);
            m.put(lord, day);
            return new Kept(m, lords, duels);
        }

        Kept won(UUID hero, UUID lord) {
            Map<UUID, UUID> m = new LinkedHashMap<>(lords);
            m.put(hero, lord);
            Map<UUID, Long> a = new LinkedHashMap<>(asked);
            a.remove(lord);
            return new Kept(a, m, WorldCodecs.without(duels, lord));
        }

        Kept duelled(UUID lord, Duelled d) { return new Kept(asked, lords, WorldCodecs.with(duels, lord, d)); }
    }

    /**
     * A lord who was challenged ({@code civ.field.LordDuels}).
     *
     * @param day   the day of it
     * @param peace the town his party leaves alone because he lost, until the day {@code until}
     */
    public record Duelled(long day, Optional<UUID> peace, long until) {
        private static final Codec<Duelled> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(Duelled::day),
                WorldCodecs.UUID.lenientOptionalFieldOf("Peace").forGetter(Duelled::peace),
                WorldCodecs.field(Codec.LONG, "Until", 0L).forGetter(Duelled::until)
        ).apply(i, Duelled::new));
    }

    public static final class Data extends WorldStore<Kept> {
        public static final String NAME = "primordia_won_over";
        static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.unboundedMap(WorldCodecs.UUID_TEXT, Codec.LONG), "Asked", Map.<UUID, Long>of()).forGetter(Kept::asked),
                WorldCodecs.field(Codec.unboundedMap(WorldCodecs.UUID_TEXT, WorldCodecs.UUID), "Lords", Map.<UUID, UUID>of()).forGetter(Kept::lords),
                WorldCodecs.unless(Codec.unboundedMap(WorldCodecs.UUID_TEXT, Duelled.CODEC), "Duels", Map.<UUID, Duelled>of()).forGetter(Kept::duels)
        ).apply(i, Kept::new));
        public static final Kind<Kept, Data> KIND = WorldStore.kind(NAME, SaveFormats.WON_OVER, CODEC, () -> Kept.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Kept kept) {
            super(KIND, kept);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    /** What asking a lord would come to. */
    public record Offer(Leader lord, int price, double chance, boolean peace, boolean beaten, Optional<Component> no) {}

    private static boolean busy(Roamer r) {
        return switch (r.purpose().goal()) {
            case BESIEGE, MUSTER, FOLLOW, FLEE -> true;
            default -> false;
        };
    }

    /** Whether a lord has other things to do than to speak of himself: a siege, an army, his way home after he was beaten, or hiding, or he is held. */
    public static boolean taken(MinecraftServer server, Roamer r) {
        return busy(r) || Leaders.of(server, r.city()).filter(Leader::hiding).isPresent() || LordCaptives.captive(server, r.city());
    }

    /** The day a lord was last challenged, if it was not long ago; else -1. */
    public static long challenged(MinecraftServer server, UUID lord) {
        Duelled d = Data.get(server).get().duels().get(lord);
        return d == null ? -1 : d.day();
    }

    public static void challenge(MinecraftServer server, UUID lord) {
        Data.get(server).update(k -> k.duelled(lord, new Duelled(WorldClock.day(server), Optional.empty(), 0)));
    }

    /** His party leaves a town's alone until a day. */
    public static void peace(MinecraftServer server, UUID lord, UUID town, long until) {
        Data.get(server).update(k -> k.duelled(lord, new Duelled(WorldClock.day(server), Optional.of(town), until)));
    }

    /** Whether a lord's party leaves a town's parties alone, because he lost to one of its people. */
    public static boolean spares(MinecraftServer server, Roamer r, UUID town) {
        Map<UUID, Duelled> duels = Data.get(server).get().duels();
        if (duels.isEmpty() || !r.lord()) return false;
        Duelled d = Leaders.of(server, r.city()).map(l -> duels.get(l.id())).orElse(null);
        return d != null && d.peace().filter(town::equals).isPresent() && WorldClock.day(server) < d.until();
    }

    /** The town attacked him: he owes it nothing any more. */
    public static void attacked(MinecraftServer server, Roamer r, UUID town) {
        if (spares(server, r, town)) Leaders.of(server, r.city()).ifPresent(l -> Data.get(server).update(k -> k.duelled(l.id(), new Duelled(k.duels().get(l.id()).day(), Optional.empty(), 0))));
    }

    /** What a player's town would have to give a lord's party to win its lord over, and why it can't now. Empty for anybody who is no lord with a name of their own. */
    public static Optional<Offer> offer(ServerPlayer p, Roamer r, Town t) {
        MinecraftServer server = p.server;
        RivalCity c = r.lord() && !Roamers.leaderless(server, r) ? Clans.home(server, r.city()).orElse(null) : null;
        Leader l = c == null ? null : Leaders.of(server, r.city()).orElse(null);
        if (l == null) return Optional.empty();
        long day = WorldClock.day(server);
        int level = Clans.of(server, r.city()).map(Clan::level).orElse(c.level()), price = Heroes.cost(WinOverRules.price(level));
        boolean war = TownSides.enabled() && TownSides.war(server, c, t).isPresent();
        Long asked = Data.get(server).get().asked().get(l.id());
        Optional<Component> no = !t.leader().equals(p.getUUID()) ? Optional.of(Notify.text("civ.town_war.leader", t.name()))
                : WinOverRules.refusal(Civilizations.isSeat(server, r.city()), l.since() <= 0 ? Long.MAX_VALUE : day - l.since(), /* a city's first has always led it */ asked == null ? -1 : day - asked, taken(server, r),
                        !r.pack().captives().isEmpty(), Heroes.room(server, p.getUUID(), Hero.Kind.COMPANION) > 0, Money.fund(server, t.id()), price)
                .map(x -> Notify.text("civ.won_over.no." + x.name().toLowerCase(Locale.ROOT), l.name(), WinOverRules.NEW, WinOverRules.ASK_AGAIN, Money.number(price)));
        boolean beaten = dev.primordia.neoforge.contest.Champions.hasBeaten(server, p.getUUID(), l.id());
        return Optional.of(new Offer(l, price, WinOverRules.chance(RivalCities.relation(server, c, t), war, l.trait(), beaten), !war, beaten, no));
    }

    /**
     * The town's leader asks. Returns whether the lord said yes, or empty if they could not be asked. A lord of a side the town is
     * at peace with: his ruler hears of it and thinks less of the town, whatever the answer.
     */
    public static Optional<Boolean> ask(ServerPlayer p, Roamer r, Town t, DoubleSupplier luck) {
        MinecraftServer server = p.server;
        Offer o = offer(p, r, t).orElse(null);
        RivalCity c = o == null ? null : Clans.home(server, r.city()).orElse(null);
        if (c == null || o.no().isPresent()) return Optional.empty();
        long day = WorldClock.day(server);
        UUID seat = Civilizations.seat(server, c.id());
        boolean yes = luck.getAsDouble() < o.chance();
        if (o.peace() || yes) RivalCities.addRelation(server, seat, t.id(), -(yes ? WinOverRules.TAKEN : WinOverRules.ASKED), yes ? "you took one of its lords" : "you tried to take one of its lords");
        if (!yes) {
            Data.get(server).update(k -> k.asked(o.lord().id(), day));
            return Optional.of(false);
        }
        CreatureEntity body = Primordia.CREATURE.get().create(p.serverLevel());
        Genome genome = dev.primordia.neoforge.species.SpeciesRegistry.get(server).find(c.species()).map(x -> x.body()).orElse(null);
        if (body == null || genome == null || !Money.charge(server, t.id(), o.price(), MoneyRules.RECRUITS)) return Optional.empty();
        boolean stored = CreatureEntity.packSize(p) >= CreatureEntity.packLimit(p);
        body.setGenome(genome);
        body.setDwelling(c.dwelling());
        CreatureEntity bearer = Roamers.bearer(r.id()).orElse(null);
        if (bearer != null) body.moveTo(bearer.getX(), bearer.getY(), bearer.getZ(), bearer.getYRot(), 0);
        else body.moveTo(p.getX(), p.getY(), p.getZ(), p.getYRot(), 0);
        body.tame(p);
        body.setGivenName(o.lord().name());
        Roamers.dress(server, r.city(), body); // as they looked at the head of their troops, while they are still that city's lord
        body.setHealth(body.getMaxHealth());
        p.serverLevel().addFreshEntity(body);
        long seed = o.lord().lookSeed();
        Sheet knows = HeroRules.wanderer(seed, SkillParts.fights(Optional.of(genome), dev.primordia.neoforge.data.PartDataLoader.INSTANCE));
        Hero h = Heroes.wonOver(server, p.getUUID(), body, knows, HeroHeart.Temper.of(seed));
        Data.get(server).update(k -> k.won(h.id(), o.lord().id()));
        // His troops offer to serve, as many as the Jail keeps until somebody takes them in. The rest go home with his party.
        int room = WinOverRules.troops(r.roster().size(), Garrisons.jailRoom(server, t.id()));
        List<Squad> come = new ArrayList<>();
        for (Squad s : r.roster().stacks()) {
            int n = Math.min(room, s.size());
            if (n > 0) come.add(CaptiveRules.captive(s).withSize(n));
            room -= n;
        }
        if (!come.isEmpty()) Garrisons.jail(server, t.id(), j -> j.with(new Captives(Roster.NONE, new Roster(come))));
        int came = come.stream().mapToInt(Squad::size).sum();
        Leaders.leaves(server, c, o.lord(), t.name());
        RivalActs.tell(server, t, Notify.text("civ.won_over.won", o.lord().name(), c.name(), t.name(), came, Money.number(o.price())).withStyle(ChatFormatting.GOLD));
        if (stored) Nests.sendHome(p, body);
        return Optional.of(true);
    }

    /** A dawn: who is no hero any more is forgotten, and no lord who was won over leads anything, whatever a save that was cut short says. */
    static void newDay(MinecraftServer server) {
        Kept k = Data.get(server).get();
        if (k.equals(Kept.NONE)) return;
        long day = WorldClock.day(server);
        Map<UUID, Long> asked = new LinkedHashMap<>(k.asked());
        asked.values().removeIf(d -> day - d >= WinOverRules.ASK_AGAIN);
        Map<UUID, UUID> lords = new LinkedHashMap<>(k.lords());
        lords.keySet().removeIf(hero -> Heroes.get(server, hero).isEmpty());
        for (UUID lord : lords.values())
            for (Leader l : Leaders.all(server))
                if (l.id().equals(lord)) Clans.home(server, l.city()).ifPresent(c -> Leaders.leaves(server, c, l, "a town"));
        Map<UUID, Duelled> duels = new LinkedHashMap<>(k.duels());
        duels.values().removeIf(d -> day - d.day() >= TrialTuning.now().of(TrialTuning.Key.LORD_RESTS) && day >= d.until());
        Kept now = new Kept(asked, lords, duels);
        if (!now.equals(k)) Data.get(server).update(x -> now);
    }

    /** Whether a hero was a lord. */
    public static boolean was(MinecraftServer server, UUID hero) {
        return Data.get(server).get().lords().containsKey(hero);
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    public static void forTestsForget(MinecraftServer server) {
        Data.get(server).update(k -> Kept.NONE);
    }

    public static void forTestsDawn(MinecraftServer server) {
        newDay(server);
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        Kept k = Data.get(server).get();
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, k).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(k::equals).isPresent();
    }
}
