package dev.primordia.neoforge.tribe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.PledgeRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.TribeMarket;
import dev.primordia.neoforge.civ.rival.ConquestTowns;
import dev.primordia.neoforge.civ.rival.Races;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * A town wins the tribes of a rival city over (docs/villages.md, "Winning them over"; the rules are {@link PledgeRules}'s): it plays for them
 * ({@link RivalMusic}), brings them what they are short of, or raids them ({@link VillageRaids}). Each one won moves the city's bar for that way.
 */
public final class Pledges {
    private Pledges() {}

    /** World data {@code primordia_pledges}. */
    public static final class Data extends WorldStore<PledgeRules.State> {
        public static final String NAME = "primordia_pledges";
        private static final Codec<Bar> BAR = Codec.STRING.comapFlatMap(s -> java.util.Arrays.stream(Bar.values()).filter(b -> b.name().equals(s)).findFirst()
                .map(com.mojang.serialization.DataResult::success).orElseGet(() -> com.mojang.serialization.DataResult.error(() -> "no bar " + s)), Bar::name);
        private static final Codec<PledgeRules.Pledge> PLEDGE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Tribe").forGetter(PledgeRules.Pledge::tribe),
                WorldCodecs.UUID.fieldOf("Town").forGetter(PledgeRules.Pledge::town),
                WorldCodecs.field(Codec.INT, "Songs", 0).forGetter(PledgeRules.Pledge::songs),
                WorldCodecs.field(Codec.INT, "Loads", 0).forGetter(PledgeRules.Pledge::loads),
                WorldCodecs.optional(BAR, "Way").forGetter(PledgeRules.Pledge::way)
        ).apply(i, PledgeRules.Pledge::new));
        static final Codec<PledgeRules.State> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(PLEDGE, () -> SaveBackups.unreadable(NAME)), "Pledges", List.<PledgeRules.Pledge>of()).forGetter(PledgeRules.State::pledges)
        ).apply(i, PledgeRules.State::new));
        public static final Kind<PledgeRules.State, Data> KIND = WorldStore.kind(NAME, SaveFormats.PLEDGES, CODEC, () -> PledgeRules.State.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(PledgeRules.State s) {
            super(KIND, s);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    // ---- asking -----------------------------------------------------------------------------------------------------

    /** What a town has done for a tribe. */
    public static PledgeRules.Pledge of(MinecraftServer server, UUID tribe, UUID town) {
        return Data.get(server).get().of(tribe, town);
    }

    /** How many of a city's tribes a town has won, by the bar each moved. */
    public static Map<Bar, Integer> won(MinecraftServer server, UUID city, UUID town) {
        return Data.get(server).get().won(town, Villages.of(server, city).stream().map(RivalTribe::id).toList());
    }

    /** The share of a city's tribes that a town has won so, 0 to 1. */
    public static double share(MinecraftServer server, UUID city, UUID town, Bar way) {
        int all = Villages.of(server, city).size();
        return all == 0 ? 0 : won(server, city, town).getOrDefault(way, 0) / (double) all;
    }

    /** What a tribe of a city is short of, which it takes loads of. */
    static Optional<String> lacks(MinecraftServer server, RivalTribe r) {
        // Always as on the world's first day: what they ask for doesn't change while somebody is on the way with it.
        return Villages.good(server, r.id()).flatMap(makes -> PledgeRules.lacks(TribeMarket.wants(r.kind(), r.seed(), List.of(makes), 0), makes));
    }

    /** Whether this tribe is won as a city's tribe is, rather than as a rival of the player's own. */
    static boolean open(MinecraftServer server, RivalTribe r) {
        return r.isFree() && Villages.city(server, r.id()).isPresent();
    }

    /** Why a player can't win a city's tribe over with songs or goods now; empty when they can. */
    static Optional<Component> refusal(ServerPlayer p, RivalTribe r) {
        MinecraftServer server = p.server;
        RivalCity c = Villages.city(server, r.id()).orElseThrow();
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        if (t == null) return Optional.of(Notify.text("tribe.pledge.no.town"));
        if (RivalCities.holder(server, c.id()).filter(t.id()::equals).isPresent()) return Optional.of(Notify.text("tribe.raid.no.yours"));
        if (of(server, r.id(), t.id()).won()) return Optional.of(Notify.text("tribe.pledge.no.won", r.name()));
        return ConquestTowns.refusal(server, t.id(), c.id());
    }

    /** How far a player's town is with a tribe, and what more it takes. */
    static List<Component> told(ServerPlayer p, RivalTribe r) {
        MinecraftServer server = p.server;
        RivalCity c = Villages.city(server, r.id()).orElse(null);
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        if (c == null || t == null || RivalCities.holder(server, c.id()).filter(t.id()::equals).isPresent()) return List.of();
        PledgeRules.Pledge g = of(server, r.id(), t.id());
        if (g.won()) return List.of(Notify.text("tribe.pledge.won_by." + g.way().get().name().toLowerCase(java.util.Locale.ROOT), c.name()));
        return List.of(Notify.text("tribe.pledge.how", c.name()), Notify.text("tribe.pledge.so_far", g.songs(), PledgeRules.SONGS, g.loads(), PledgeRules.LOADS));
    }

    // ---- winning them -----------------------------------------------------------------------------------------------

    /** Somebody uses a tribe's Totem with something in hand. Whether it was meant for this. */
    static boolean use(ServerPlayer p, RivalTribe r, ItemStack held) {
        if (!open(p.server, r) || held.isEmpty()) return false;
        if (RivalMusic.instrumentOf(held) != null) return play(p, r, held);
        return lacks(p.server, r).map(Pledges::item).filter(held::is).isPresent() && load(p, r);
    }

    /** A player plays for a city's tribe. */
    static boolean play(ServerPlayer p, RivalTribe r, ItemStack held) {
        Optional<Component> no = refusal(p, r);
        if (no.isPresent()) Notify.bar(p, no.get());
        else RivalMusic.offer(p, r, held);
        return true;
    }

    /** A player hands over a load of what they are short of, out of their pockets. */
    static boolean load(ServerPlayer p, RivalTribe r) {
        Optional<Component> no = refusal(p, r);
        String good = lacks(p.server, r).orElse(null);
        if (no.isPresent() || good == null) {
            no.ifPresent(x -> Notify.bar(p, x));
            return true;
        }
        Item item = item(good);
        int has = p.getInventory().items.stream().filter(s -> plain(s, item)).mapToInt(ItemStack::getCount).sum();
        if (has < PledgeRules.LOAD) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.pledge.too_few", PledgeRules.LOAD, RivalCityWorld.itemName(good), has);
            return true;
        }
        int left = PledgeRules.LOAD;
        for (ItemStack s : p.getInventory().items) {
            if (left == 0) break;
            if (!plain(s, item)) continue;
            int n = Math.min(left, s.getCount());
            s.shrink(n);
            left -= n;
        }
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_AGREE.get(), SoundSource.NEUTRAL, 0.8f, 1.2f);
        PledgeRules.Pledge now = change(p.server, r, RivalCities.townOf(p.server, p.getUUID()).orElseThrow(), PledgeRules.Pledge::brought);
        if (!now.won()) Notify.event(p, "tribe", "tribe.pledge.load", r.name(), now.loads(), PledgeRules.LOADS);
        return true;
    }

    /** A song went well at a city's tribe. */
    static void sang(ServerPlayer p, RivalTribe r) {
        if (refusal(p, r).isPresent()) return;
        PledgeRules.Pledge now = change(p.server, r, RivalCities.townOf(p.server, p.getUUID()).orElseThrow(), PledgeRules.Pledge::sang);
        if (!now.won()) Notify.event(p, "tribe", "tribe.pledge.song", r.name(), now.songs(), PledgeRules.SONGS);
    }

    /** A town has raided a city's tribe to the end. */
    static void beaten(MinecraftServer server, RivalTribe r, Town t) {
        change(server, r, t, PledgeRules.Pledge::beaten);
    }

    private static PledgeRules.Pledge change(MinecraftServer server, RivalTribe r, Town t, UnaryOperator<PledgeRules.Pledge> how) {
        PledgeRules.Pledge was = of(server, r.id(), t.id());
        Data.get(server).update(s -> s.change(r.id(), t.id(), how));
        PledgeRules.Pledge now = of(server, r.id(), t.id());
        if (now.won() && !was.won()) Villages.city(server, r.id()).ifPresent(c -> {
            Bar bar = now.way().orElseThrow();
            int all = Villages.of(server, c.id()).size(), ours = won(server, c.id(), t.id()).values().stream().mapToInt(Integer::intValue).sum();
            // Nothing moves where an ally of theirs leads that bar, and the bar's own words say so.
            boolean moves = moved(Races.tribeWon(server, c.id(), t.id(), bar, all));
            Notify.eventAll(server, RivalCities.members(server, t), "town", moves ? "tribe.pledge.won" : "tribe.pledge.won_only", r.name(), t.name(), Component.literal(bar.displayName), c.name(), ours, all);
        });
        return now;
    }

    private static boolean moved(CityRace.Push p) { return p.gained() > 0 || p.off() > 0; }

    /**
     * The nearest tribe of a city that a town can still win, so that the city's bar moves by it: the first step to that city. Empty where none is left,
     * at a city the town holds, and at one it can't win.
     */
    public static Optional<RivalTribe> next(MinecraftServer server, UUID city, Town t) {
        if (RivalCities.holder(server, city).filter(t.id()::equals).isPresent() || ConquestTowns.refusal(server, t.id(), city).isPresent()) return Optional.empty();
        return Villages.of(server, city).stream().filter(r -> !of(server, r.id(), t.id()).won())
                .min(java.util.Comparator.comparingDouble(r -> t.hall() == null ? 0 : Math.hypot(r.camp().x() - t.hall().x(), r.camp().z() - t.hall().z())));
    }

    /** A town or a tribe is gone. */
    public static void forget(MinecraftServer server, UUID gone) {
        Data.get(server).update(s -> s.without(gone));
    }

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
    }

    private static boolean plain(ItemStack s, Item item) {
        return s.is(item) && s.getComponentsPatch().isEmpty();
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    public static boolean forTestsReadsBack(MinecraftServer server) {
        PledgeRules.State s = Data.get(server).get();
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, s).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(s::equals).isPresent();
    }

    public static Optional<String> forTestsLacks(MinecraftServer server, RivalTribe r) { return lacks(server, r); }

    public static void forTestsLoad(ServerPlayer p, RivalTribe r) { load(p, r); }
}
