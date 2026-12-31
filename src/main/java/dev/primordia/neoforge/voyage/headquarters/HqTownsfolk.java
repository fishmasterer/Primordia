package dev.primordia.neoforge.voyage.headquarters;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.look.Dress;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.species.GivenNames;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.headquarters.HqFolk;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.voyage.headquarters.HqRules;
import dev.primordia.core.voyage.headquarters.HqShops;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.HqMarket;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.EnchantmentInstance;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The people of a headquarters, in a station and a city alike ({@link HqFolk}): each has a name, a job, clothes for it and
 * something to say, true or their own. Two keep shops ({@link HqShops}) and one sells the way to a star.
 */
public final class HqTownsfolk {
    private HqTownsfolk() {}

    /** On an entity: which spot of its headquarters' plan it is at, and that it is an envoy, whose cloak isn't a lord's. */
    private static final String SPOT = "PrimordiaHqSpot", ENVOY = "PrimordiaHqEnvoy";
    private static final String BUY = "folk_buy:", CHART = "folk_chart:", ASK = "folk_ask", BYE = "folk_bye!";

    private static final ServerScoped<Map<UUID, Integer>> asked = ServerScoped.perPlayer(HashMap::new); // memory-only: how often each player has asked anybody something
    private static final ServerScoped<Map<UUID, Set<String>>> sold = ServerScoped.of(HashMap::new); // memory-only: the spice a player bought on a day, by place, day and spice

    // ---- who they are -----------------------------------------------------------------------------------------

    /** Dresses somebody who was just put at a spot, and gives them a name: for a station's people and a city's. {@code of} is whose body they have. */
    public static void dress(CreatureEntity m, HqKind kind, HqPlan plan, int spot, String of, String home) {
        HqPlan.Spot s = plan.spots().get(spot);
        int colour = Empires.get(of).map(Empire::colour).orElse(0x808080);
        long born = home.hashCode() * 31L + spot;
        HqFolk.Post post = HqFolk.at(plan, spot).orElse(null);
        Dress.Job job = switch (s.use()) {
            case GUARD -> Dress.Job.GUARD;
            case ENVOY -> Dress.Job.LORD;
            case KEEPER -> plan.placeAt(s.x(), s.y(), s.z()).orElse(null) == HqPlace.YARD ? Dress.Job.BUILDER : Dress.Job.TRADER;
            default -> post == null ? null : switch (post.job()) {
                case SELLER -> kind == HqKind.DEVOUT ? Dress.Job.HEALER : kind == HqKind.WARDEN ? Dress.Job.GATHERER : Dress.Job.TRADER;
                case HAND -> Dress.Job.BUILDER;
                case LOCAL -> post.which() % 2 == 1 ? null : switch (kind) {
                    case WARLIKE -> Dress.Job.GUARD;
                    case BUILDER -> Dress.Job.BUILDER;
                    case WARDEN -> Dress.Job.GATHERER;
                    case DEVOUT -> Dress.Job.HEALER;
                    case TRADER -> Dress.Job.TRADER;
                    default -> null;
                };
                default -> null;
            };
        };
        if (job == Dress.Job.LORD) {
            m.setDress(Dress.pack(job, colour, Dress.leader(born)));
            m.getPersistentData().putBoolean(ENVOY, true);
        } else if (job != null) m.setDress(Dress.pack(job, post == null ? 1 : 0, false, colour));
        if (post == null) return;
        m.getPersistentData().putInt(SPOT, spot);
        List<String> names = new ArrayList<>(); // each knows the ones before, so no two are called the same
        for (int i = 0; i <= spot; i++) if (HqFolk.at(plan, i).isPresent()) names.add(GivenNames.pick(of, home.hashCode() * 31L + i, names));
        String name = names.getLast();
        m.setCustomName(switch (post.job()) {
            case SELLER -> Notify.text("voyage.folk.named", name, Notify.text("voyage.shop." + HqShops.of(kind).get(post.which()).id()));
            case LOCAL -> Component.literal(name);
            default -> Notify.text("voyage.folk.named", name, Notify.text("voyage.folk.job." + post.job().id()));
        });
    }

    /** Whether somebody wears an envoy's cloak, which is no lord's. */
    public static boolean envoy(Entity e) {
        return e.getPersistentData().getBoolean(ENVOY);
    }

    /** Whether whoever is at a spot stays right at it, as who keeps a shop does. */
    public static boolean stands(HqPlan plan, int spot) {
        return HqFolk.at(plan, spot).filter(x -> x.job() == HqFolk.Job.SELLER || x.job() == HqFolk.Job.PILOT || x.job() == HqFolk.Job.COURTIER).isPresent();
    }

    private static Optional<HqFolk.Post> post(HqVisits.Here h, Entity e) {
        CompoundTag t = e.getPersistentData();
        return t.contains(SPOT) ? HqFolk.at(h.plan(), t.getInt(SPOT)) : Optional.empty();
    }

    // ---- what they say ----------------------------------------------------------------------------------------

    /** A player speaks to one of a headquarters' people. Whether they are one. */
    public static boolean talk(ServerPlayer p, HqVisits.Here h, Entity m) {
        HqFolk.Post post = post(h, m).orElse(null);
        if (post == null) return false;
        int n = Math.floorMod(m.getPersistentData().getInt(SPOT) * 5 + asked.get().merge(p.getUUID(), 1, Integer::sum), 1 << 20);
        Component said = switch (post.job()) {
            case SELLER -> Notify.text("voyage.shop.said." + shop(h, post).id());
            case PILOT, HAND, COURTIER -> Notify.text("voyage.folk.says." + post.job().id() + "." + n % HqFolk.JOB_LINES);
            case LOCAL -> Notify.text("voyage.folk.says." + h.kind().trait + "." + n % HqFolk.LINES);
        };
        List<Component> notes = new ArrayList<>();
        if (post.job() == HqFolk.Job.COURTIER) notes.addAll(standing(p, h));
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        if (post.job() == HqFolk.Job.SELLER) acts.addAll(wares(p, h, post));
        if (post.job() == HqFolk.Job.PILOT) acts.addAll(charts(p, h));
        acts.add(new CityTalkPayload.Action(ASK, Notify.text("voyage.folk.ask").getString(), Notify.text("voyage.folk.ask_hint").getString(), true));
        send(p, h, m, said, notes, acts);
        return true;
    }

    private static void send(ServerPlayer p, HqVisits.Here h, Entity m, Component said, List<Component> notes, List<CityTalkPayload.Action> acts) {
        List<CityTalkPayload.Action> all = new ArrayList<>(acts);
        all.add(new CityTalkPayload.Action(BYE, Notify.text("voyage.commission.bye").getString(), "", true));
        Component title = m.getCustomName() == null ? m.getName() : m.getCustomName();
        if (!Net.send(p, new CityTalkPayload(m.getId(), "headquarters:" + h.star(), title, said, notes, all))) p.sendSystemMessage(said);
    }

    private static Relation relation(ServerPlayer p, String empire) {
        return RivalCities.townOf(p.server, p.getUUID()).map(t -> Empires.relation(p.server, t.id(), empire)).orElse(Relation.NEUTRAL);
    }

    /** What a courtier knows: how the leader thinks of the guest's town, and which door opens next. */
    private static List<Component> standing(ServerPlayer p, HqVisits.Here h) {
        if (h.taken() || town(p).isEmpty()) return List.of();
        Relation r = relation(p, h.empire());
        List<Component> out = new ArrayList<>(List.of(Notify.text("voyage.folk.standing", r.meter(), Notify.text("voyage.folk.stance." + r.stance().name().toLowerCase(java.util.Locale.ROOT)))));
        if (r.stance() != Stance.WAR) java.util.Arrays.stream(HqPlace.values()).filter(x -> !HqVisits.open(p, h.empire(), x)).min(Comparator.comparingInt(HqRules::opens))
                .ifPresent(x -> out.add(Notify.text("voyage.folk.next_door", HqVisits.name(h.kind(), x), HqRules.opens(x))));
        return out;
    }

    private static Optional<Town> town(ServerPlayer p) {
        return RivalCities.townOf(p.server, p.getUUID());
    }

    /** Something true that is worth knowing, another each time. */
    static Component news(ServerPlayer p, HqVisits.Here h, int n) {
        MinecraftServer server = p.server;
        UUID town = town(p).map(Town::id).orElse(null);
        List<Component> all = new ArrayList<>();
        if (!h.taken()) best(server, town, h.empire()).ifPresent(all::add);
        for (String other : Empires.all().keySet().stream().sorted().toList()) {
            Empire e = Empires.get(other).orElseThrow();
            if (other.equals(h.empire()) || h.taken()) continue;
            Stance s = Empires.between(server, h.empire(), other);
            if (s == Stance.WAR) all.add(Notify.text("voyage.folk.news.war", e.name()));
            else if (s == Stance.ALLIED) all.add(Notify.text("voyage.folk.news.ally", e.name()));
            if (town != null && EmpireRealms.Data.get(server).contact(town, other).isPresent()) best(server, town, other).ifPresent(all::add);
        }
        for (HqKind k : HqKind.values()) if (k != h.kind()) Empires.all().keySet().stream().filter(x -> HqKind.of(Empires.get(x).orElseThrow().trait()).filter(k::equals).isPresent()).sorted().findFirst()
                .ifPresent(x -> all.add(Notify.text("voyage.folk.news.shop", Empires.get(x).orElseThrow().name(), Notify.text("voyage.shop." + HqShops.of(k).get(n % HqShops.EACH).id()))));
        return all.get(Math.floorMod(n, all.size()));
    }

    /** An envoy's own news: who their empire fights, and what it pays most for today. */
    public static Component wants(ServerPlayer p, String empire) {
        List<Component> all = new ArrayList<>();
        best(p.server, town(p).map(Town::id).orElse(null), empire).ifPresent(all::add);
        for (String other : Empires.all().keySet().stream().sorted().toList())
            if (!other.equals(empire) && Empires.between(p.server, empire, other) == Stance.WAR) all.add(Notify.text("voyage.folk.news.war", Empires.get(other).orElseThrow().name()));
        return all.isEmpty() ? Notify.text("voyage.folk.news.quiet") : all.get(asked.get().merge(p.getUUID(), 1, Integer::sum) % all.size());
    }

    /** Where an empire pays most for a spice today, among the stars it holds. */
    private static Optional<Component> best(MinecraftServer server, UUID town, String empire) {
        if (town == null) return Optional.empty();
        int most = 0;
        Spice of = null;
        int at = 0;
        for (var e : new java.util.TreeMap<>(EmpireRealms.land(server)).entrySet()) if (e.getValue().equals(empire)) for (Spice s : Spice.values()) {
            int pays = Empires.pays(server, town, Galaxies.STAR + e.getKey(), s);
            if (pays <= most) continue;
            most = pays;
            of = s;
            at = e.getKey();
        }
        if (of == null) return Optional.empty();
        String star = Galaxies.galaxy(server).star(at).map(dev.primordia.core.galaxy.Star::name).orElse("?");
        return Optional.of(Notify.text("voyage.folk.news.price", star, Money.text(most), Component.translatable(Empires.item(of).getDescriptionId())));
    }

    // ---- what they sell ---------------------------------------------------------------------------------------

    private static HqShops.Shop shop(HqVisits.Here h, HqFolk.Post post) {
        return HqShops.of(h.kind()).get(post.which());
    }

    private static List<HqShops.Ware> stock(ServerPlayer p, HqVisits.Here h, HqFolk.Post post) {
        HqShops.Shop s = shop(h, post);
        return s.id().equals("dealer") ? HqShops.deals(h.star(), WorldClock.day(p.server)) : s.wares();
    }

    /** What a ware is, in the hand, or empty if this world has no such thing. */
    public static ItemStack stack(MinecraftServer server, HqShops.Ware w) {
        String[] of = w.item().split("#");
        ItemStack s = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(of[0])), w.count());
        if (of.length < 2) return s;
        ResourceLocation in = ResourceLocation.parse(of[1]);
        if (of[0].endsWith("potion")) {
            BuiltInRegistries.POTION.getHolder(in).ifPresent(x -> s.set(DataComponents.POTION_CONTENTS, new PotionContents(x)));
            return s.has(DataComponents.POTION_CONTENTS) ? s : ItemStack.EMPTY;
        }
        Optional<? extends Holder<net.minecraft.world.item.enchantment.Enchantment>> e = server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(ResourceKey.create(Registries.ENCHANTMENT, in));
        return e.map(x -> EnchantedBookItem.createForEnchantment(new EnchantmentInstance(x, x.value().getMaxLevel()))).orElse(ItemStack.EMPTY);
    }

    private static Component named(MinecraftServer server, HqShops.Ware w) {
        ItemStack s = stack(server, w);
        var in = s.get(DataComponents.STORED_ENCHANTMENTS);
        if (in == null || in.isEmpty()) return s.getHoverName();
        var one = in.entrySet().iterator().next();
        return net.minecraft.world.item.enchantment.Enchantment.getFullname(one.getKey(), one.getIntValue());
    }

    private static String mark(ServerPlayer p, HqVisits.Here h, Spice s) {
        return h.star() + "|" + WorldClock.day(p.server) + "|" + s.id;
    }

    private static List<CityTalkPayload.Action> wares(ServerPlayer p, HqVisits.Here h, HqFolk.Post post) {
        List<CityTalkPayload.Action> out = new ArrayList<>();
        int money = Money.balance(p);
        if (shop(h, post).id().equals("spices")) {
            for (Spice s : Spice.values()) {
                int price = HqShops.spice(s);
                boolean had = sold.get().getOrDefault(p.getUUID(), Set.of()).contains(mark(p, h, s));
                String no = had ? Notify.text("voyage.shop.tomorrow").getString() : money < price ? Notify.text("voyage.empire.no_money", Money.text(price)).getString() : HqMarket.hold(p) == null ? Notify.text("voyage.exchange.no_ship").getString() : "";
                out.add(new CityTalkPayload.Action(BUY + s.id, label(SpiceRules.LOT, Component.translatable(Empires.item(s).getDescriptionId()), price), no.isEmpty() ? Notify.text("voyage.shop.spice_hint").getString() : no, no.isEmpty()));
            }
            return out;
        }
        List<HqShops.Ware> stock = stock(p, h, post);
        for (HqShops.Ware w : stock) {
            boolean can = money >= w.price();
            out.add(new CityTalkPayload.Action(BUY + w.item() + "#" + w.price(), label(w.count(), named(p.server, w), w.price()),
                    can ? "" : Notify.text("voyage.empire.no_money", Money.text(w.price())).getString(), can));
        }
        return out;
    }

    private static String label(int count, Component name, int price) {
        return (count == 1 ? Notify.text("voyage.shop.one", name, Money.text(price)) : Notify.text("voyage.shop.some", count, name, Money.text(price))).getString();
    }

    private static void buy(ServerPlayer p, HqVisits.Here h, HqFolk.Post post, String what) {
        if (shop(h, post).id().equals("spices")) {
            Spice s = Spice.byId(what).orElse(null);
            var hold = HqMarket.hold(p);
            if (s == null || hold == null || sold.get().getOrDefault(p.getUUID(), Set.of()).contains(mark(p, h, s))) return;
            var item = Empires.item(s);
            int before = dev.primordia.neoforge.voyage.Cargo.count(hold, item), left = dev.primordia.neoforge.voyage.Cargo.put(hold, item, SpiceRules.LOT);
            boolean fits = left == 0;
            if (!fits || !Money.pay(p, HqShops.spice(s), MoneyRules.SPICE_BOUGHT)) {
                dev.primordia.neoforge.voyage.Cargo.take(hold, item, dev.primordia.neoforge.voyage.Cargo.count(hold, item) - before);
                Notify.bar(p, Notify.Tone.NOTE, fits ? "voyage.shop.no_money" : "voyage.shop.hold_full");
                return;
            }
            Set<String> had = sold.get().computeIfAbsent(p.getUUID(), k -> new HashSet<>());
            had.removeIf(x -> !x.contains("|" + WorldClock.day(p.server) + "|")); // other days' are of no more use
            had.add(mark(p, h, s));
            return;
        }
        stock(p, h, post).stream().filter(w -> what.equals(w.item() + "#" + w.price())).findFirst().ifPresent(w -> {
            ItemStack s = stack(p.server, w);
            if (!s.isEmpty() && Money.pay(p, w.price(), MoneyRules.MARKET)) {
                // More than one that don't stack, as potions, come one by one.
                for (int left = s.getCount(); left > 0; left -= s.getMaxStackSize()) p.getInventory().placeItemBackInInventory(s.copyWithCount(Math.min(left, s.getMaxStackSize())));
            }
        });
    }

    /** The nearest stars the guest's town doesn't have on its map. */
    private static List<CityTalkPayload.Action> charts(ServerPlayer p, HqVisits.Here h) {
        var here = Galaxies.galaxy(p.server).star(h.star()).orElse(null);
        if (here == null) return List.of();
        Set<Integer> had = Galaxies.Data.get(p.server).charted(Galaxies.team(p));
        int centre = Galaxies.galaxy(p.server).centre().address();
        boolean can = Money.balance(p) >= HqFolk.CHART;
        return Galaxies.galaxy(p.server).stars().stream().filter(s -> !had.contains(s.address()) && s.address() != centre && s.role() != dev.primordia.core.galaxy.Star.Role.NONE)
                .sorted(Comparator.comparingDouble(s -> s.distance(here))).limit(HqFolk.JOB_LINES)
                .map(s -> new CityTalkPayload.Action(CHART + s.address(), Notify.text("voyage.folk.chart", s.name(), Money.text(HqFolk.CHART)).getString(),
                        (can ? Notify.text("voyage.folk.chart_hint") : Notify.text("voyage.empire.no_money", Money.text(HqFolk.CHART))).getString(), can)).toList();
    }

    /** A button on one of these talks was pressed: checked again here. Whether it was one. */
    public static boolean act(ServerPlayer p, Entity m, String action) {
        if (action.equals(BYE)) return true;
        if (!action.startsWith(BUY) && !action.startsWith(CHART) && !action.equals(ASK)) return false;
        HqVisits.Here h = HqVisits.here(p).orElse(null);
        HqFolk.Post post = h == null ? null : post(h, m).orElse(null);
        if (post == null || !HqVisits.open(p, h.empire(), HqPlace.EXCHANGE)) return true; // nobody deals with an enemy
        if (action.equals(ASK)) {
            List<CityTalkPayload.Action> acts = post.job() == HqFolk.Job.SELLER ? wares(p, h, post) : post.job() == HqFolk.Job.PILOT ? charts(p, h) : List.of();
            acts = new ArrayList<>(acts);
            acts.add(new CityTalkPayload.Action(ASK, Notify.text("voyage.folk.ask_more").getString(), "", true));
            send(p, h, m, news(p, h, asked.get().merge(p.getUUID(), 1, Integer::sum)), List.of(), acts);
            return true;
        }
        if (action.startsWith(BUY) && post.job() == HqFolk.Job.SELLER) buy(p, h, post, action.substring(BUY.length()));
        else if (action.startsWith(CHART) && post.job() == HqFolk.Job.PILOT && charts(p, h).stream().anyMatch(a -> a.enabled() && a.id().equals(action)) && Money.pay(p, HqFolk.CHART, MoneyRules.HEADQUARTERS)) {
            int star = Integer.parseInt(action.substring(CHART.length()));
            Galaxies.Data.get(p.server).chart(Galaxies.team(p), star);
            Notify.chat(p, Notify.Tone.NEWS, "voyage.folk.charted", Galaxies.galaxy(p.server).star(star).map(dev.primordia.core.galaxy.Star::name).orElse("?"));
        }
        talk(p, h, m);
        return true;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** The ids of the buttons one of them has for a player now. */
    public static List<String> forTestsOffers(ServerPlayer p, Entity m) {
        HqVisits.Here h = HqVisits.here(p).orElseThrow();
        HqFolk.Post post = post(h, m).orElseThrow();
        return (post.job() == HqFolk.Job.SELLER ? wares(p, h, post) : post.job() == HqFolk.Job.PILOT ? charts(p, h) : List.<CityTalkPayload.Action>of()).stream().map(CityTalkPayload.Action::id).toList();
    }

    public static Component forTestsNews(ServerPlayer p, int n) {
        return news(p, HqVisits.here(p).orElseThrow(), n);
    }

    public static HqFolk.Job forTestsJob(ServerPlayer p, Entity m) {
        return post(HqVisits.here(p).orElseThrow(), m).map(HqFolk.Post::job).orElse(null);
    }
}
