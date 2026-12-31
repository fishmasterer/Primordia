package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.errand.Captains;
import dev.primordia.core.voyage.errand.Errand;
import dev.primordia.core.voyage.errand.ErrandBook;
import dev.primordia.core.voyage.errand.ErrandRules;
import dev.primordia.core.voyage.fight.FleetRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.Voids.CorsairEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Hailing an empire's ship in flight: what it is out for and where to, a freighter's load at the post's price, a true piece of
 * news, and making one that is beaten give up its load or turn back. The key (or the action wheel) hails the one on the pilot's line, else the
 * nearest; "use" does on foot. Everything is checked again here at every press.
 */
public final class ShipHails {
    private ShipHails() {}

    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, Integer>> asked = dev.primordia.neoforge.util.ServerScoped.perPlayer(java.util.HashMap::new); // memory-only: which piece of news comes next

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getTarget() instanceof CorsairEntity c) || c.adrift() || e.getHand() != InteractionHand.MAIN_HAND || !(e.getEntity() instanceof ServerPlayer p) || !hails(c)) return;
            e.setCanceled(true); // adrift, "use" boards it
            e.setCancellationResult(InteractionResult.CONSUME);
            open(p, c, null);
        });
    }

    static void payloads(PayloadRegistrar r) {
        r.playToServer(Ask.TYPE, Ask.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) press(p); }));
        r.playToServer(Act.TYPE, Act.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) act(p, msg.ship(), msg.act()); }));
        r.playToServer(Radio.TYPE, Radio.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            ErrandRules.Radio[] all = ErrandRules.Radio.values();
            if (ctx.player() instanceof ServerPlayer p) Errands.radio(p, all[Math.clamp(msg.set(), 0, all.length - 1)]);
        }));
        r.playToClient(Talk.TYPE, Talk.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipHailScreen.open(msg)));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, path);
    }

    /** Which ships this player lets call them ({@code shipRadio}). */
    public record Radio(int set) implements CustomPacketPayload {
        public static final Type<Radio> TYPE = new Type<>(id("ship_radio"));
        public static final StreamCodec<ByteBuf, Radio> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(Radio::new, Radio::set);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** The hail key: whichever freighter is meant, the server finds. */
    public record Ask() implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(id("ship_hail_ask"));
        public static final StreamCodec<ByteBuf, Ask> STREAM_CODEC = StreamCodec.unit(new Ask());

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Something said to the ship that is hailed. */
    public record Act(int ship, String act) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(id("ship_hail_act"));
        public static final StreamCodec<ByteBuf, Act> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Act::ship, ByteBufCodecs.stringUtf8(32), Act::act, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * A ship answers: who speaks ({@code look} is their body and colour), what they say, what there is to know, and the
     * buttons, in the city talk's own form.
     */
    public record Talk(int ship, CompoundTag look, Component title, Component said, List<Component> notes, List<CityTalkPayload.Action> actions) implements CustomPacketPayload {
        public static final Type<Talk> TYPE = new Type<>(id("ship_hail"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Talk> STREAM_CODEC = StreamCodec.of((b, t) -> {
            CityTalkPayload.STREAM_CODEC.encode(b, new CityTalkPayload(t.ship, "", t.title, t.said, t.notes, t.actions));
            ByteBufCodecs.COMPOUND_TAG.encode(b, t.look);
        }, b -> {
            CityTalkPayload t = CityTalkPayload.STREAM_CODEC.decode(b);
            return new Talk(t.entity(), ByteBufCodecs.COMPOUND_TAG.decode(b), t.title(), t.said(), t.notes(), t.actions());
        });

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Whether a ship is one to talk to: an empire's freighter or another ship on an errand, still flying. */
    static boolean hails(CorsairEntity c) {
        return (c.duty == CorsairEntity.Duty.TRADE || c.duty == CorsairEntity.Duty.WING) && !c.corsair() && c.isAlive() && !c.leaving() && !c.gaveUp();
    }

    /** The hail key was pressed. */
    static void press(ServerPlayer p) {
        ShipEntity ship = p.getVehicle() instanceof ShipEntity s ? s : null;
        if (ship == null) return;
        CorsairEntity c = ShipTools.aim(p, ship, ErrandRules.HAIL).target() instanceof CorsairEntity t && hails(t) ? t
                : p.serverLevel().getEntitiesOfClass(CorsairEntity.class, ship.getBoundingBox().inflate(ErrandRules.HAIL), o -> hails(o) && o.distanceTo(ship) <= ErrandRules.HAIL)
                .stream().min(Comparator.comparingDouble(ship::distanceToSqr)).orElse(null);
        if (c == null) Notify.bar(p, Notify.Tone.NOTE, "voyage.ship_hail.nobody", (int) ErrandRules.HAIL);
        else if (c.adrift()) Notify.bar(p, Notify.Tone.NOTE, "voyage.ship_hail.adrift");
        else open(p, c, null);
    }

    // ---- what is said -----------------------------------------------------------------------------------------

    private static boolean open(ServerPlayer p, CorsairEntity c, @Nullable Component said) {
        Town town = Voyage.town(p).orElse(null);
        Empire e = Empires.get(c.empire()).orElse(null);
        if (town == null || e == null) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.empire.no_town");
            return false;
        }
        EmpireHails.meet(p, town.id(), c.empire(), e, EmpireDeeds.SPOKE);
        Net.send(p, talk(p, town, c, e, said));
        return true;
    }

    private static Talk talk(ServerPlayer p, Town town, CorsairEntity c, Empire e, @Nullable Component said) {
        MinecraftServer server = p.server;
        Errand x = Errands.of(c).orElse(null), waits = Harbour.waiting(c).orElse(null);
        Relation r = Empires.relation(server, town.id(), c.empire());
        boolean foe = EmpireFleets.hostile(server, town.id(), c.empire()) || Errands.fights(c, town.id());
        CompoundTag look = new CompoundTag();
        look.putInt("Colour", e.colour());
        Genome body = EmpireRealms.body(server.overworld(), c.empire());
        dev.primordia.neoforge.data.GenomeCodecs.GENOME.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, body).result().ifPresent(g -> look.put("Body", g));
        List<Component> notes = new ArrayList<>();
        if (x != null) {
            notes.add(Notify.text("voyage.ship_hail.captain", Errands.captain(server, x)));
            notes.add(x.freight() ? Notify.text("voyage.ship_hail.load", x.lots(), Errands.spice(x))
                    : Notify.text("voyage.ship_hail.out." + x.kind().id, Empires.get(x.other()).map(Empire::name).orElse("")));
            notes.add(Notify.text("voyage.ship_hail.way", Errands.star(server, x.from()), Errands.star(server, x.to())));
            Errands.load(server, x).filter(l -> l.town().equals(town.id().toString())).ifPresent(l -> notes.add(Notify.text("voyage.ship_hail.yours", Climates.name(l.planet()), Money.text(l.paid()))));
        } else if (waits != null) {
            notes.add(Notify.text("voyage.ship_hail.captain", Errands.captain(server, waits)));
            notes.add(waits.kind() == Errand.Kind.HOME ? Notify.text("voyage.ship_hail.waits") : Notify.text("voyage.ship_hail.waits_for", Errands.what(waits), Errands.star(server, waits.to())));
        } else notes.add(Notify.text("voyage.ship_hail.local"));
        if (said == null) said = waits != null && !foe ? home(p, town, waits) : greeting(p, town, x, foe);

        List<CityTalkPayload.Action> out = new ArrayList<>();
        ErrandBook.Taken t = x == null || x.kind() != Errand.Kind.PATROL ? null : Errands.wanted(p, c.empire()).orElse(null);
        if (t != null) {
            int have = have(p, t), fine = fine(t);
            notes.add(Notify.text("voyage.ship_hail.stolen", t.count(), Errands.spice(t)));
            out.add(button("give_back", "give_back", true, have, Errands.spice(t)));
            out.add(button("pay_back", Money.balance(p) < fine ? "no_money" : "pay_back", Money.balance(p) >= fine, Money.text(fine).getString()));
        }
        if (!foe) {
            if (x != null && x.freight() && Spice.byId(x.spice()).isPresent() && Errands.load(server, x).isEmpty()) {
                int price = price(server, town, x);
                String no = x.lots() <= 0 ? "empty" : !EmpireRules.trades(r.stance()) ? "no_trade" : Cargo.shipOf(p).filter(s -> Cargo.fits(s, item(x), SpiceRules.LOT)).isEmpty() ? "no_room"
                        : Money.balance(p) < price ? "no_money" : "";
                out.add(button("buy", no.isEmpty() ? "buy" : no, no.isEmpty(), Money.text(price).getString(), SpiceRules.LOT));
            }
            if (x != null) {
                out.add(button("bound", x.freight() ? "bound" : "bound_other", true));
                if (x.kind() != Errand.Kind.PATROL && ErrandRules.joinable(x, Errands.book(server).clock())) {
                    boolean far = Galaxies.galaxy(server).star(x.to()).filter(to -> to.distance(Galaxies.at(p)) > Jumps.reach(p)).isPresent();
                    String hint = !Errands.wantsEscort(server, x) ? "escorted" : far ? "escort_far" : "escort";
                    out.add(button("escort", hint, hint.equals("escort"), Errands.star(server, x.to())));
                }
            }
            out.add(button("news", "news", true));
        }
        if (x == null || x.freight() || x.kind() == Errand.Kind.HOME) out.add(button("demand", "demand", true, FleetRules.HELP_SECONDS));
        else if (!x.kind().armed() && c.duty == CorsairEntity.Duty.TRADE) out.add(button("turn_back", "turn_back", true, FleetRules.HELP_SECONDS));
        return new Talk(c.getId(), look, x == null || x.freight() ? Notify.text("voyage.fleet.merchant", Errands.bare(e)) : Notify.text("voyage.fleet.of", Errands.bare(e), Errands.what(x)), said, notes, out);
    }

    /** What a captain opens with: trouble first, then what this town last did to them, then where they are going. */
    private static Component greeting(ServerPlayer p, Town town, @Nullable Errand x, boolean foe) {
        String you = p.getGameProfile().getName();
        if (x != null && !foe && Errands.troubled(x)) return Notify.text("voyage.ship_hail.help", you);
        if (x == null) return Notify.text(foe ? "voyage.ship_hail.foe" : "voyage.ship_hail.hello_local", you);
        if (!foe && x.kind() == Errand.Kind.PATROL && Errands.wanted(p, x.empire()).isPresent()) return Notify.text("voyage.ship_hail.hello.wanted", you);
        String to = Errands.star(p.server, x.to());
        return Errands.book(p.server).remembered(town.id().toString(), x).map(d -> (Component) Notify.text("voyage.ship_hail." + (foe ? "foe." : "again.") + d.id, you, to))
                .orElseGet(() -> foe ? Notify.text("voyage.ship_hail.foe", you) : Notify.text(x.freight() ? "voyage.ship_hail.hello" : "voyage.ship_hail.hello." + x.kind().id, you, to));
    }

    /** What a captain says at their own place, at the headquarters. */
    private static Component home(ServerPlayer p, Town town, Errand x) {
        Captains.Deed d = Errands.book(p.server).remembered(town.id().toString(), x).orElse(null);
        String you = p.getGameProfile().getName();
        if (d == Captains.Deed.ROBBED || d == Captains.Deed.DOWNED) return Notify.text("voyage.ship_hail.again." + d.id, you, "");
        return Notify.text(d == Captains.Deed.HELPED ? "voyage.ship_hail.home_helped" : "voyage.ship_hail.home", you);
    }

    /** A button and what it does, or why it can't be pressed now. */
    private static CityTalkPayload.Action button(String id, String hint, boolean on, Object... args) {
        return new CityTalkPayload.Action(id, Notify.text("voyage.ship_hail.do." + id, args).getString(), Notify.text("voyage.ship_hail.hint." + hint, args).getString(), on);
    }

    private static net.minecraft.world.item.Item item(Errand x) {
        return Empires.item(Spice.byId(x.spice()).orElseThrow());
    }

    /** A lot out of its hold costs what the post it was loaded at asks. */
    private static int price(MinecraftServer server, Town town, Errand x) {
        return SpiceRules.asks(Spice.byId(x.spice()).orElseThrow(), Empires.relation(server, town.id(), x.empire()).stance() == Stance.ALLIED);
    }

    // ---- what is done -----------------------------------------------------------------------------------------

    static void act(ServerPlayer p, int ship, String act) {
        Town town = Voyage.town(p).orElse(null);
        if (town == null || !(p.serverLevel().getEntity(ship) instanceof CorsairEntity c) || !hails(c) || c.adrift() || c.distanceTo(p) > ErrandRules.HAIL * 1.5) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.ship_hail.gone");
            return;
        }
        Errand x = Errands.of(c).orElse(null);
        boolean foe = EmpireFleets.hostile(p.server, town.id(), c.empire()) || Errands.fights(c, town.id());
        switch (act) {
            case "give_back", "pay_back" -> {
                ErrandBook.Taken t = x == null || x.kind() != Errand.Kind.PATROL ? null : Errands.wanted(p, c.empire()).orElse(null);
                if (t != null) settle(p, town, c, t, act.equals("pay_back"));
            }
            case "buy" -> { if (x != null && Errands.load(p.server, x).isEmpty() && x.freight() && Spice.byId(x.spice()).isPresent() && !foe) open(p, c, buy(p, town, c, x)); }
            case "bound" -> {
                if (x == null || foe) return;
                Talks.tell(p.server, town.id(), x.to());
                open(p, c, x.freight() && Spice.byId(x.spice()).isPresent() ? bound(p, town, x) : Notify.text("voyage.ship_hail.bound_other", Errands.star(p.server, x.to())));
            }
            case "escort" -> { if (x != null && !foe) open(p, c, Notify.text(Errands.escort(p, town.id(), x) ? "voyage.ship_hail.escort_yes" : "voyage.ship_hail.escort_no")); }
            case "news" -> { if (!foe) open(p, c, news(p, c)); }
            case "demand", "turn_back" -> { if (c.duty == CorsairEntity.Duty.TRADE) demand(p, town, c, x); }
            default -> { }
        }
    }

    /** How much of what was stolen is in the pilot's hold, and what it costs to keep it. */
    private static int have(ServerPlayer p, ErrandBook.Taken t) {
        return Math.min(t.count(), Jumps.piloting(p).map(s -> Cargo.count(s, Empires.item(Spice.byId(t.spice()).orElseThrow()))).orElse(0));
    }

    private static int fine(ErrandBook.Taken t) {
        return ErrandRules.fine(Spice.byId(t.spice()).orElseThrow().base, t.count());
    }

    /** The patrol has its empire's spice back out of the hold, or is paid for it. */
    private static void settle(ServerPlayer p, Town town, CorsairEntity c, ErrandBook.Taken t, boolean money) {
        int have = have(p, t);
        if (money && !Money.pay(p, fine(t), MoneyRules.SPICE_BOUGHT)) return;
        if (!money) Jumps.piloting(p).ifPresent(s -> Cargo.take(s, Empires.item(Spice.byId(t.spice()).orElseThrow()), have));
        Errands.update(p.server, b -> money ? b.back(t.town(), t.empire(), t.spice()) : b.gave(t.town(), t.empire(), t.spice(), have));
        Errands.settled(c, town.id());
        open(p, c, Notify.text(money ? "voyage.ship_hail.paid_back" : "voyage.ship_hail.gave_back"));
    }

    @Nullable
    private static Component buy(ServerPlayer p, Town town, CorsairEntity c, Errand x) {
        ShipEntity hold = Cargo.shipOf(p).orElse(null);
        int price = price(p.server, town, x);
        if (x.lots() <= 0 || hold == null || !Cargo.fits(hold, item(x), SpiceRules.LOT) || !EmpireRules.trades(Empires.relation(p.server, town.id(), c.empire()).stance())
                || !Money.pay(p, price, MoneyRules.SPICE_BOUGHT)) return null; // the button now says why
        Cargo.put(hold, item(x), SpiceRules.LOT);
        dev.primordia.neoforge.civ.rival.Markets.spice(p, item(x), 1, price);
        Errands.sold(c, x, 1);
        Errands.remember(p.server, town.id(), x, Captains.Deed.TRADED);
        Standing.feel(p.server, town.id(), c.empire(), EmpireDeeds.TRADE_DONE, 1, p);
        return Notify.text("voyage.ship_hail.sold", SpiceRules.LOT, Errands.spice(x), Money.text(price));
    }

    /** Where it is going, and what the load fetches there today. The star is on the town's map from now on. */
    private static Component bound(ServerPlayer p, Town town, Errand x) {
        Star here = Galaxies.at(p), to = Galaxies.galaxy(p.server).star(x.to()).orElse(here);
        int pays = Empires.pays(p.server, town.id(), Galaxies.STAR + x.to(), Spice.byId(x.spice()).orElseThrow());
        if (to == here) return Notify.text("voyage.ship_hail.bound_here", to.name(), Errands.spice(x), Money.text(pays));
        return Notify.text(pays > 0 ? "voyage.ship_hail.bound" : "voyage.ship_hail.bound_unpaid", to.name(), Errands.spice(x), Money.text(pays));
    }

    /** One true thing, and another at the next asking. */
    private static Component news(ServerPlayer p, CorsairEntity c) {
        MinecraftServer server = p.server;
        List<Component> all = new ArrayList<>();
        for (ErrandBook.Short s : Errands.book(server).shorts())
            if (s.on()) Spice.byId(s.spice()).ifPresent(q -> all.add(Notify.text("voyage.ship_hail.news.short", Errands.star(server, s.star()),
                    Component.translatable(Empires.item(q).getDescriptionId()))));
        for (var r : EmpireRealms.Data.get(server).raids)
            if (Empires.get(r.raider()).isPresent() && Empires.get(r.victim()).isPresent())
                all.add(Notify.text("voyage.ship_hail.news.raid", Empires.get(r.raider()).get().name(), Empires.get(r.victim()).get().name(), Errands.star(server, r.star())));
        for (String other : EmpireRealms.realms(server).keySet())
            if (!other.equals(c.empire()) && Empires.between(server, c.empire(), other) == Stance.WAR)
                Empires.get(other).filter(e -> !e.core()).ifPresent(e -> all.add(Notify.text("voyage.ship_hail.news.war", e.name())));
        for (Errand e : Errands.book(server).out())
            if (e.freight() && e.empire().equals(c.empire()) && !Errands.of(c).filter(e::equals).isPresent())
                all.add(Notify.text("voyage.ship_hail.news.load", Errands.spice(e), Errands.star(server, e.to())));
        for (Errand e : Errands.book(server).out())
            if (e.kind().act && !Errands.of(c).filter(e::equals).isPresent())
                all.add(Notify.text("voyage.ship_hail.news." + e.kind().id, Empires.get(e.empire()).map(Errands::first).orElse(""), Errands.star(server, e.to()),
                        Empires.get(e.other()).map(Empire::name).orElse("")));
        if (all.isEmpty()) return Notify.text("voyage.ship_hail.news.quiet");
        return all.get(Math.floorMod(asked.get().merge(p.getUUID(), 1, Integer::sum), all.size()));
    }

    /**
     * Its load, or else. It gives up half, and its strongbox, once it has struck: alone, its shield down and its hull under
     * {@link dev.primordia.core.voyage.fight.ShipMind#STRIKE_UNDER}. Before that it refuses, and near home it calls for help.
     */
    private static void demand(ServerPlayer p, Town town, CorsairEntity c, @Nullable Errand x) {
        if (c.struck()) {
            if (!c.takeTerms(p)) return;
            if (x != null) Errands.paid(p.server, x, town.id(), p);
            else {
                Harbour.waiting(c).ifPresent(w -> Errands.remember(p.server, town.id(), w, Captains.Deed.ROBBED));
                Errands.robbed(p.server, c.empire(), town.id(), p);
            }
            return;
        }
        boolean home = EmpireFleets.holder(p.server, c.level(), c.position(), town.id()).filter(c.empire()::equals).isPresent();
        EmpireFleets.struck(c, p); // where nobody would come, it calls nobody
        open(p, c, Notify.text(home ? "voyage.ship_hail.refuses" : "voyage.ship_hail.refuses_far", FleetRules.HELP_SECONDS));
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static Talk forTestsTalk(ServerPlayer p, CorsairEntity c) {
        return talk(p, Voyage.town(p).orElseThrow(), c, Empires.get(c.empire()).orElseThrow(), null);
    }

    public static void forTestsAct(ServerPlayer p, CorsairEntity c, String act) {
        act(p, c.getId(), act);
    }
}
