package dev.primordia.neoforge.tribe;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeThanks;
import dev.primordia.core.tribe.TribeThanks.Offer;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.api.event.WorldClockEvent;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.OpenOffersPayload;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Offers from saved tribes ({@link TribeThanks} has the rules): each answered call for help is remembered, and now
 * and then a tribe that remembers sends the town a gift or a champion. Offers wait at the Town Hall for its leader or
 * a steward to accept or decline; every member is told one came and can read it there.
 */
public final class TribeOffers {
    private TribeOffers() {}

    static final ResourceLocation CHAMPION_HEALTH = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "champion_health");
    static final ResourceLocation CHAMPION_DAMAGE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "champion_damage");

    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        /** ally tribe → times the town answered its call. */
        final Map<UUID, Integer> saves = new HashMap<>();
        /** town → the day its last offer came. */
        final Map<UUID, Long> lastOffer = new HashMap<>();
        final Map<UUID, List<Offer>> offers = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_tribe_offers");
        }

        public List<Offer> of(UUID town) {
            return List.copyOf(offers.getOrDefault(town, List.of()));
        }

        public int saves(UUID rival) {
            return saves.getOrDefault(rival, 0);
        }

        void add(UUID town, Offer o) {
            offers.computeIfAbsent(town, k -> new ArrayList<>()).add(o);
            lastOffer.put(town, o.day());
            setDirty();
        }

        Optional<Offer> take(UUID town, UUID offer) {
            List<Offer> list = offers.get(town);
            if (list == null) return Optional.empty();
            Optional<Offer> found = list.stream().filter(o -> o.id().equals(offer)).findFirst();
            found.ifPresent(o -> {
                list.remove(o);
                if (list.isEmpty()) offers.remove(town);
                setDirty();
            });
            return found;
        }

        public void forget(UUID town) {
            boolean a = offers.remove(town) != null, b = lastOffer.remove(town) != null;
            if (a || b) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            CompoundTag s = new CompoundTag();
            saves.forEach((id, n) -> s.putInt(id.toString(), n));
            tag.put("Saves", s);
            CompoundTag l = new CompoundTag();
            lastOffer.forEach((id, d) -> l.putLong(id.toString(), d));
            tag.put("LastOffer", l);
            ListTag list = new ListTag();
            offers.forEach((town, os) -> {
                for (Offer o : os) {
                    CompoundTag e = new CompoundTag();
                    e.putUUID("Town", town);
                    e.putUUID("Id", o.id());
                    e.putUUID("From", o.from());
                    e.putString("FromName", o.fromName());
                    e.putString("Kind", o.kind().id);
                    e.putInt("Amount", o.amount());
                    e.putLong("Day", o.day());
                    list.add(e);
                }
            });
            tag.put("Offers", list);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.TRIBE_OFFERS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.TRIBE_OFFERS);
            Data d = new Data();
            CompoundTag s = tag.getCompound("Saves");
            for (String k : s.getAllKeys()) d.saves.put(UUID.fromString(k), s.getInt(k));
            CompoundTag l = tag.getCompound("LastOffer");
            for (String k : l.getAllKeys()) d.lastOffer.put(UUID.fromString(k), l.getLong(k));
            for (Tag t : tag.getList("Offers", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                boolean old = e.getString("Kind").equals("wealth"); // from before a town had one money
                d.offers.computeIfAbsent(e.getUUID("Town"), k -> new ArrayList<>()).add(new Offer(e.getUUID("Id"), e.getUUID("From"),
                        e.getString("FromName"), old ? TribeThanks.Kind.MONEY : TribeThanks.Kind.byId(e.getString("Kind")),
                        e.getInt("Amount") * (old ? dev.primordia.core.civ.WellspringRules.MONEY_A_GOOD : 1), e.getLong("Day")));
            }
            return d;
        }
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((WorldClockEvent.NewDay e) -> newDay(e.getServer()));
    }

    /** The town answered this ally's call: it remembers. */
    static void saved(MinecraftServer server, RivalTribe ally) {
        Data d = Data.get(server);
        d.saves.merge(ally.id(), 1, Integer::sum);
        d.setDirty();
    }

    /** Each day: unanswered offers go home, and a tribe that remembers may send a town one. */
    public static void newDay(MinecraftServer server) {
        Data d = Data.get(server);
        long today = WorldClock.day(server);
        var rng = server.overworld().getRandom();
        for (Town t : TownSavedData.get(server).all()) {
            List<Offer> waiting = d.offers.get(t.id());
            if (waiting != null && waiting.removeIf(o -> o.expired(today))) {
                if (waiting.isEmpty()) d.offers.remove(t.id());
                d.setDirty();
            }
            List<RivalTribe> grateful = new ArrayList<>();
            for (RivalTribe r : RivalSavedData.get(server).all())
                if (r.tribe().equals(t.id()) && d.saves(r.id()) > 0 && Alliances.isAlly(server, r)) grateful.add(r);
            if (grateful.isEmpty()) continue;
            RivalTribe from = grateful.get(rng.nextInt(grateful.size()));
            if (!TribeThanks.due(d.saves(from.id()), d.lastOffer.getOrDefault(t.id(), Long.MIN_VALUE / 2), today, d.of(t.id()).size(), rng.nextDouble())) continue;
            send(server, t, from, rng.nextDouble());
        }
    }

    static Offer send(MinecraftServer server, Town t, RivalTribe from, double roll) {
        Data d = Data.get(server);
        Offer o = TribeThanks.offer(from.id(), from.name(), d.saves(from.id()), WorldClock.day(server), roll);
        d.add(t.id(), o);
        Notify.eventAll(server, RivalCities.members(server, t), "town", "tribe.offers.arrived", from.name(), TribeThanks.EXPIRE_DAYS);
        return o;
    }

    public static int waiting(MinecraftServer server, UUID town) {
        return Data.get(server).of(town).size();
    }

    // ---- the Town Hall ------------------------------------------------------------------------------------------

    /** Shows the town's offers to one of its members. */
    public static void open(ServerPlayer p, BlockPos hall) {
        view(p, hall).ifPresent(v -> Net.send(p, v));
    }

    public static Optional<OpenOffersPayload> view(ServerPlayer p, BlockPos hall) {
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        if (town.isEmpty()) return Optional.empty();
        Town t = town.get();
        long today = WorldClock.day(p.server);
        boolean may = Roles.may(p.server, t, p.getUUID(), TownRoles.Act.BUILD);
        List<OpenOffersPayload.Offer> out = new ArrayList<>();
        for (Offer o : Data.get(p.server).of(t.id()))
            out.add(new OpenOffersPayload.Offer(o.id().toString(), o.title(), o.detail(), o.kind().id, (int) o.daysLeft(today),
                    blocked(p.server, t, o).orElse("")));
        return Optional.of(new OpenOffersPayload(hall, may ? "" : "Only " + t.name() + "'s leader or a steward answers offers.", out));
    }

    /** Why an offer can't be accepted now, or empty. */
    static Optional<String> blocked(MinecraftServer server, Town t, Offer o) {
        if (o.kind() != TribeThanks.Kind.CHAMPION) return Optional.empty();
        Optional<Tribe> tribe = TribeSavedData.get(server).get(t.id());
        if (tribe.isEmpty()) return Optional.of("Your town has no citizens' roll to add it to.");
        if (tribe.get().population() >= tribe.get().cap(Tribes.maxMembers(server, t.id())))
            return Optional.of("No room: your town is at its citizen cap. Build a House or decline.");
        Optional<RivalTribe> from = RivalSavedData.get(server).get(o.from());
        if (from.isEmpty() || SpeciesRegistry.get(server).find(from.get().species()).isEmpty()) return Optional.of("That tribe is gone.");
        return Optional.empty();
    }

    /** The leader or a steward accepts an offer: goods go to the stores, a champion comes to stand by them. */
    public static boolean accept(ServerPlayer p, UUID offer) {
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        if (town.isEmpty() || !Roles.check(p, town.get(), TownRoles.Act.BUILD)) return false;
        Town t = town.get();
        Data d = Data.get(p.server);
        Optional<Offer> found = d.of(t.id()).stream().filter(o -> o.id().equals(offer)).findFirst();
        if (found.isEmpty()) return false;
        Offer o = found.get();
        Optional<String> no = blocked(p.server, t, o);
        if (no.isPresent()) { Notify.bar(p, Component.literal(no.get()).withStyle(ChatFormatting.RED)); return false; }
        switch (o.kind()) {
            case FOOD -> Tribes.storeFood(p.server, t.id(), o.amount());
            case MATERIALS -> dev.primordia.neoforge.civ.TownStores.add(p.server, t.id(), Resource.MATERIALS, o.amount(), "");
            case MONEY -> dev.primordia.neoforge.money.Money.earnFund(p.server, t.id(), CivTuning.money(o.amount()), dev.primordia.core.money.MoneyRules.TRIBUTE);
            case CHAMPION -> { if (champion(p, t, o) == null) return false; }
        }
        d.take(t.id(), offer);
        Notify.eventAll(p.server, RivalCities.members(p.server, t), "town", "tribe.offers.accepted", p.getName().getString(), o.title());
        return true;
    }

    /** Sends an offer back with thanks. Nothing is lost by it. */
    public static boolean decline(ServerPlayer p, UUID offer) {
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        if (town.isEmpty() || !Roles.check(p, town.get(), TownRoles.Act.BUILD)) return false;
        Optional<Offer> o = Data.get(p.server).take(town.get().id(), offer);
        o.ifPresent(x -> Notify.eventAll(p.server, RivalCities.members(p.server, town.get()), "town", "tribe.offers.declined", p.getName().getString(), x.title()));
        return o.isPresent();
    }

    /** The champion: one of the ally's kind, half again as strong, who joins the town's citizens beside the player. */
    static CreatureEntity champion(ServerPlayer p, Town t, Offer o) {
        Optional<Genome> body = RivalSavedData.get(p.server).get(o.from()).flatMap(r -> SpeciesRegistry.get(p.server).find(r.species())).map(s -> s.body());
        return fighter(p, t.id(), t.leader(), body, o.fromName() + " champion");
    }

    /** One half again as strong as its kind joins a tribe or town beside the player. Null if there is no room. */
    public static CreatureEntity fighter(ServerPlayer p, UUID home, UUID leader, Optional<Genome> body, String name) {
        MinecraftServer server = p.server;
        ServerLevel level = p.serverLevel();
        TribeSavedData tribes = TribeSavedData.get(server);
        Optional<Tribe> tribe = tribes.get(home);
        if (body.isEmpty() || tribe.isEmpty()) return null;
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        c.moveTo(p.getX() + 1.5, p.getY(), p.getZ() + 0.5, p.getYRot() + 180, 0);
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(c.blockPosition()), MobSpawnType.EVENT, null);
        c.setGenome(body.get());
        var health = c.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) health.addPermanentModifier(new AttributeModifier(CHAMPION_HEALTH, TribeThanks.CHAMPION_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        var damage = c.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage != null) damage.addPermanentModifier(new AttributeModifier(CHAMPION_DAMAGE, TribeThanks.CHAMPION_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        c.setHealth(c.getMaxHealth());
        c.setCustomName(Component.literal(name).withStyle(ChatFormatting.GOLD));
        c.setPersistenceRequired();
        Tribe after = tribe.get().join(c.getUUID(), TribeMember.Kind.COMPANION, Tribes.maxMembers(server, home));
        if (after == tribe.get() || !level.addFreshEntity(c)) return null;
        c.setTame(true, false);
        c.setOwnerUUID(leader);
        Ownership.assign(c, Owner.settlement(home));
        tribes.put(after);
        return c;
    }

    // ---- tests ----------------------------------------------------------------------------------------------------

    public static Offer forTestsSend(MinecraftServer server, Town t, RivalTribe from, int saves, double roll) {
        Data d = Data.get(server);
        d.saves.put(from.id(), saves);
        d.setDirty();
        return send(server, t, from, roll);
    }

    public static void forTestsForget(MinecraftServer server, Town t) {
        Data d = Data.get(server);
        d.forget(t.id());
        for (RivalTribe r : RivalSavedData.get(server).all()) if (r.tribe().equals(t.id())) d.saves.remove(r.id());
        d.setDirty();
    }
}
