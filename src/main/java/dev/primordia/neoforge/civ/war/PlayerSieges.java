package dev.primordia.neoforge.civ.war;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDiplomacy;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.war.PlayerSiegeRules;
import dev.primordia.core.civ.war.TownRaidRules;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.Diplomacy;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Sieges on player towns at war (rival multiplayer design, step 8), behind the {@code townWar} switch. A town raid
 * with players as the raiders: an attacker declares by day near the defender's Hall; the siege is fought at the next
 * dusk after a defender was online at midday, or against the guards alone at half stakes after
 * {@link PlayerSiegeRules#ABSENT_DAYS} days without one. Attackers win by holding the square until its meter fills;
 * dawn means the defenders held, and either result ends the war. Only players count in the square, since attackers can't
 * hurt a town's guards on its own land. A fighter of either side who would die is knocked out instead, drops nothing and
 * gets up at once. Only tribute is at stake; chests, buildings, land and the Hall are never touched. A war for a city is
 * fought at that city instead ({@link Sieges}).
 */
public final class PlayerSieges {
    private PlayerSieges() {}

    static final int SECOND = 20;
    /** player → when a knocked-out fighter counts in the square again */
    private static final ServerScoped<Map<UUID, Long>> benched = ServerScoped.perPlayer(HashMap::new); // memory-only: seconds

    /** A siege waiting for dusk: who, when declared, where the attackers gather, and the last day a defender was seen at midday. */
    public record Pending(UUID attacker, long declaredDay, BlockPos gather, long seenDay) {}

    /** A siege being fought tonight: who attacks whom, where the attackers gather, and the square's meter. */
    public record Active(UUID attacker, UUID defender, BlockPos gather, double meter) {
        Active withMeter(double m) { return new Active(attacker, defender, gather, m); }
    }

    /**
     * Sieges being fought, by defending town ({@code primordia_player_siege_fights}). Saved, so a restart in the middle
     * of the night picks the fight up where it was; dawn still ends it.
     */
    public static final class Fights extends dev.primordia.neoforge.save.WorldStore<Map<UUID, Active>> {
        public static final String NAME = "primordia_player_siege_fights";
        static final com.mojang.serialization.Codec<Active> ACTIVE = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
                dev.primordia.neoforge.save.WorldCodecs.UUID.fieldOf("Attacker").forGetter(Active::attacker),
                dev.primordia.neoforge.save.WorldCodecs.UUID.fieldOf("Defender").forGetter(Active::defender),
                BlockPos.CODEC.fieldOf("Gather").forGetter(Active::gather),
                dev.primordia.neoforge.save.WorldCodecs.field(com.mojang.serialization.Codec.DOUBLE, "Meter", 0.0).forGetter(Active::meter)
        ).apply(i, Active::new));
        static final com.mojang.serialization.Codec<Map<UUID, Active>> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.<Map<UUID, Active>>create(i -> i.group(
                dev.primordia.neoforge.save.WorldCodecs.field(dev.primordia.neoforge.save.WorldCodecs.list(ACTIVE), "Fights", java.util.List.of())
                        .forGetter(m -> java.util.List.copyOf(m.values()))
        ).apply(i, l -> {
            Map<UUID, Active> m = new java.util.LinkedHashMap<>();
            l.forEach(a -> m.put(a.defender(), a));
            return java.util.Collections.unmodifiableMap(m);
        }));
        public static final Kind<Map<UUID, Active>, Fights> KIND = dev.primordia.neoforge.save.WorldStore.kind(NAME,
                dev.primordia.neoforge.save.SaveFormats.PLAYER_SIEGE_FIGHTS, CODEC, Map::of, Fights::new);
        public static final Factory<Fights> FACTORY = KIND.factory();

        private Fights(Map<UUID, Active> fights) {
            super(KIND, fights);
        }

        static Fights get(MinecraftServer server) {
            return KIND.get(server);
        }

        void put(Active a) {
            update(m -> dev.primordia.neoforge.save.WorldCodecs.with(m, a.defender(), a));
        }

        void remove(UUID defender) {
            update(m -> dev.primordia.neoforge.save.WorldCodecs.without(m, defender));
        }

        void removeAll(java.util.function.Predicate<Active> which) {
            update(m -> {
                if (m.values().stream().noneMatch(which)) return m;
                Map<UUID, Active> out = new java.util.LinkedHashMap<>(m);
                out.values().removeIf(which);
                return java.util.Collections.unmodifiableMap(out);
            });
        }
    }

    static boolean wasNight;

    public static void register() {
        WorldClock.every(SECOND, PlayerSieges::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, PlayerSieges::dying);
        NeoForge.EVENT_BUS.addListener(PlayerSieges::commands);
    }

    public static Optional<Pending> pending(MinecraftServer server, UUID defender) {
        return Optional.ofNullable(Data.get(server).pending.get(defender));
    }

    public static Optional<Active> active(MinecraftServer server, UUID defender) {
        return Optional.ofNullable(Fights.get(server).get().get(defender));
    }

    /** Whether a siege at either town's Hall by the other is set or being fought. */
    static boolean set(MinecraftServer server, UUID a, UUID b) {
        return pending(server, b).filter(x -> x.attacker().equals(a)).isPresent() || pending(server, a).filter(x -> x.attacker().equals(b)).isPresent()
                || opposed(server, a, b);
    }

    /** Why the defender is safe from this attacker for now ({@link PlayerSiegeRules#safe}), or empty. */
    static Optional<String> safe(MinecraftServer server, UUID attacker, UUID defender) {
        Data d = Data.get(server);
        return PlayerSiegeRules.safe(TownSavedData.get(server).onlineDays(defender), d.immune.getOrDefault(defender, 0L),
                d.sameAttacker.getOrDefault(key(attacker, defender), 0L));
    }

    /** Whether two towns are the two sides of a siege being fought now. */
    public static boolean opposed(MinecraftServer server, UUID a, UUID b) {
        return active(server, a).filter(x -> x.attacker().equals(b)).isPresent() || active(server, b).filter(x -> x.attacker().equals(a)).isPresent();
    }

    /** Whether a siege between towns that this town is a side of is being fought round here. */
    public static boolean around(MinecraftServer server, UUID town, net.minecraft.world.level.Level level, net.minecraft.world.phys.Vec3 at) {
        for (Active a : Fights.get(server).get().values())
            if ((a.attacker().equals(town) || a.defender().equals(town))
                    && TownSavedData.get(server).get(a.defender()).filter(t -> TownRaids.near(t, level, at)).isPresent()) return true;
        return false;
    }

    // ---- declaring ---------------------------------------------------------------------------------------------

    public static boolean declare(ServerPlayer p, UUID defender) {
        return declare(p, defender, !WorldClock.isNight(p.server));
    }

    /** {@link #declare(ServerPlayer, UUID)} as if it were day or night. */
    public static boolean declare(ServerPlayer p, UUID defender, boolean byDay) {
        MinecraftServer server = p.server;
        Optional<Town> t = RivalCities.townOf(server, p.getUUID());
        Optional<Town> o = TownSavedData.get(server).get(defender);
        if (t.isEmpty() || o.isEmpty() || defender.equals(t.get().id())) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return false; }
        if (!TownWars.switchOn()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.refused", "War between towns is off on this server."); return false; }
        if (!Roles.check(p, t.get(), TownRoles.Act.WAR_BANNER)) return false;
        Optional<String> no = refusal(p, t.get(), o.get(), byDay);
        if (no.isPresent()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.refused", no.get()); return false; }
        Data d = Data.get(server);
        d.pending.put(defender, new Pending(t.get().id(), WorldClock.day(server), p.blockPosition(), -1));
        d.setDirty();
        List<UUID> both = new ArrayList<>(RivalCities.members(server, t.get()));
        both.addAll(RivalCities.members(server, o.get()));
        Notify.alertAll(server, both, "civ.player_sieges.declared", t.get().name(), o.get().name(), aimWords(server, t.get().id(), defender),
                p.blockPosition().getX(), p.blockPosition().getZ());
        Diplomacy.tellAllies(server, defender, Notify.Tone.DANGER, "civ.player_sieges.ally_besieged", o.get().name(), t.get().name());
        return true;
    }

    /** Why this player's town can't besiege the other's Hall now, or empty. */
    public static Optional<String> refusal(ServerPlayer p, Town t, Town o, boolean byDay) {
        MinecraftServer server = p.server;
        Optional<TownWars.War> war = TownWars.between(server, t.id(), o.id());
        if (war.isPresent() && war.get().aim() != TownDiplomacy.Aim.TRIBUTE)
            return Optional.of("This war is for " + aimWords(server, t.id(), o.id()) + ". Only that city can be besieged, with a War Banner.");
        Data d = Data.get(server);
        double dist = p.level().dimension().location().toString().equals(o.hall().dim())
                ? Math.hypot(p.getX() - o.hall().x(), p.getZ() - o.hall().z()) : Double.MAX_VALUE;
        return PlayerSiegeRules.refusal(war.isPresent(), war.map(w -> PlayerSiegeRules.warned(w.since(), WorldClock.day(server))).orElse(false), byDay, dist,
                d.pending.containsKey(o.id()) || Fights.get(server).get().containsKey(o.id()), TownSavedData.get(server).onlineDays(o.id()),
                d.immune.getOrDefault(o.id(), 0L), d.sameAttacker.getOrDefault(key(t.id(), o.id()), 0L));
    }

    static String aimWords(MinecraftServer server, UUID a, UUID b) {
        return TownWars.war(server, a, b).map(w -> w.aim() == TownDiplomacy.Aim.CITY
                ? RivalCityData.get(server).get(w.city()).map(c -> c.name()).orElse("a city")
                : w.aim().description).orElse("tribute");
    }

    // ---- the clock ----------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        boolean night = WorldClock.isNight(server);
        long today = WorldClock.day(server);
        long time = Math.floorMod(WorldClock.dayTime(server), 24000L);
        Data d = Data.get(server);
        TownSavedData towns = TownSavedData.get(server);
        // Midday: note each besieged town with a defender online.
        if (time >= 5000 && time < 7000)
            for (Map.Entry<UUID, Pending> e : new ArrayList<>(d.pending.entrySet())) {
                if (e.getValue().seenDay() == today) continue;
                boolean online = towns.get(e.getKey()).map(t -> RivalCities.members(server, t).stream()
                        .anyMatch(m -> server.getPlayerList().getPlayer(m) != null)).orElse(false);
                if (online) { d.pending.put(e.getKey(), new Pending(e.getValue().attacker(), e.getValue().declaredDay(), e.getValue().gather(), today)); d.setDirty(); }
            }
        if (night && !wasNight) dusk(server);
        wasNight = night;
        for (Active a : List.copyOf(Fights.get(server).get().values())) step(server, a, night);
    }

    /** Dusk: each set siege is fought, fought against the guards alone, or waits for a defender. */
    public static void dusk(MinecraftServer server) {
        Data d = Data.get(server);
        long today = WorldClock.day(server);
        for (Map.Entry<UUID, Pending> e : new ArrayList<>(d.pending.entrySet())) {
            UUID defender = e.getKey();
            Pending p = e.getValue();
            if (!forTribute(server, p.attacker(), defender)) {
                d.pending.remove(defender);
                d.setDirty();
                continue;
            }
            switch (PlayerSiegeRules.atDusk(p.seenDay() == today, p.declaredDay(), today)) {
                case FIGHT -> {
                    d.pending.remove(defender);
                    d.setDirty();
                    Fights.get(server).put(new Active(p.attacker(), defender, p.gather(), 0));
                    tellBoth(server, p.attacker(), defender, Notify.Tone.DANGER, "civ.player_sieges.begins");
                }
                case GUARDS_ONLY -> {
                    d.pending.remove(defender);
                    d.setDirty();
                    Optional<Town> t = TownSavedData.get(server).get(defender);
                    int attackers = t.flatMap(x -> TownRaids.level(server, x)).map(l -> present(server, l, p.attacker(), t.get()).size()).orElse(0);
                    boolean held = attackers == 0 || PlayerSiegeRules.guardsHold(TownRaids.guards(server, t.get()), attackers);
                    finish(server, p.attacker(), defender, !held, true);
                }
                case WAIT -> {}
            }
        }
    }

    /** Whether two towns are at war for tribute, the only war fought at a Hall. */
    static boolean forTribute(MinecraftServer server, UUID a, UUID b) {
        return TownWars.between(server, a, b).filter(w -> w.aim() == TownDiplomacy.Aim.TRIBUTE).isPresent();
    }

    /** One second of a siege: dawn ends it for the defenders; the square's meter fills while only attackers hold it. */
    static void step(MinecraftServer server, Active a, boolean night) {
        Optional<Town> t = TownSavedData.get(server).get(a.defender());
        Optional<ServerLevel> level = t.flatMap(x -> TownRaids.level(server, x));
        if (t.isEmpty() || level.isEmpty() || !forTribute(server, a.attacker(), a.defender())) { Fights.get(server).remove(a.defender()); return; }
        if (!night) { Fights.get(server).remove(a.defender()); finish(server, a.attacker(), a.defender(), false, false); return; }
        Town town = t.get();
        List<ServerPlayer> square = level.get().getEntitiesOfClass(ServerPlayer.class, TownRaids.squareBox(town), e -> !benched(server, e.getUUID()));
        boolean attackerIn = square.stream().anyMatch(e -> fighter(server, a.attacker(), e, true));
        boolean defenderIn = square.stream().anyMatch(e -> fighter(server, a.defender(), e, true));
        Active now = a.withMeter(TownRaidRules.meterTick(a.meter(), attackerIn, defenderIn, SECOND));
        Fights.get(server).put(now);
        for (ServerPlayer p : level.get().players())
            if (p.position().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(TownRaids.hall(town))) <= TownRaidRules.PRESENT)
                Notify.bar(p, Notify.Tone.DANGER, "civ.player_sieges.meter", Math.round(now.meter() * 100));
        if (now.meter() >= 1) { Fights.get(server).remove(now.defender()); finish(server, now.attacker(), now.defender(), true, false); }
    }

    /** A member of {@code town} able to fight ({@code alive}: still up, as one whose death is being settled isn't). */
    static boolean fighter(MinecraftServer server, UUID town, ServerPlayer p, boolean alive) {
        return (!alive || p.isAlive()) && p.gameMode.isSurvival()
                && TownSavedData.get(server).get(town).map(t -> RivalCities.members(server, t).contains(p.getUUID())).orElse(false);
    }

    static List<ServerPlayer> present(MinecraftServer server, ServerLevel level, UUID town, Town at) {
        List<ServerPlayer> out = new ArrayList<>();
        net.minecraft.world.phys.Vec3 h = net.minecraft.world.phys.Vec3.atCenterOf(TownRaids.hall(at));
        for (ServerPlayer p : level.players()) if (fighter(server, town, p, true) && p.position().distanceTo(h) <= TownRaidRules.PRESENT) out.add(p);
        return out;
    }

    /**
     * Nobody dies in a siege between towns: whatever kills a fighter of either side near it (not the void or /kill) only
     * knocks them out, back to their side's ground.
     */
    static void dying(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        MinecraftServer server = p.server;
        for (Active a : Fights.get(server).get().values()) {
            Optional<Town> t = TownSavedData.get(server).get(a.defender());
            if (t.isEmpty() || TownWars.between(server, a.attacker(), a.defender()).isEmpty() || !TownRaids.near(t.get(), p.level(), p.position())) continue;
            boolean defends = fighter(server, a.defender(), p, false);
            if (!defends && !fighter(server, a.attacker(), p, false)) continue;
            e.setCanceled(true);
            knockOut(server, p, defends ? TownRaids.hall(t.get()) : a.gather());
            return;
        }
        Sieges.knockedOutAt(p).ifPresent(at -> {
            e.setCanceled(true);
            knockOut(server, p, at);
        });
    }

    /** Whether a fighter was knocked out so lately that they don't count in the square yet. */
    static boolean benched(MinecraftServer server, UUID player) {
        return WorldClock.now(server) < benched.get().getOrDefault(player, 0L);
    }

    /** Public for tests: a fighter goes down and gets up again at {@code at}, whole, with everything they carried. */
    public static void knockOut(MinecraftServer server, ServerPlayer p, BlockPos at) {
        p.setHealth(p.getMaxHealth());
        p.clearFire();
        p.teleportTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
        benched.get().put(p.getUUID(), WorldClock.now(server) + PlayerSiegeRules.BENCHED);
        Notify.bar(p, Notify.Tone.NOTE, "civ.player_sieges.knocked_out", PlayerSiegeRules.BENCHED / SECOND);
    }

    // ---- the result ---------------------------------------------------------------------------------------------

    /** Moves the tribute, starts the safe days and ends the war. Public for tests. */
    public static void finish(MinecraftServer server, UUID attacker, UUID defender, boolean attackerWon, boolean half) {
        TownSavedData towns = TownSavedData.get(server);
        String what = attackerWon ? pay(server, defender, attacker, half)
                : repulsed(server, attacker, defender, half);
        String a = towns.get(attacker).map(Town::name).orElse("?"), b = towns.get(defender).map(Town::name).orElse("?");
        tellBoth(server, attacker, defender, attackerWon ? Notify.Tone.DANGER : Notify.Tone.NEWS,
                attackerWon ? "civ.player_sieges.attackers_won" : "civ.player_sieges.defenders_held", a, b, what, half ? " (half stakes: no defender came)" : "");
        settle(server, attacker, defender, attackerWon);
    }

    /**
     * After any siege of a war: this attacker leaves the defender be for a while, everyone does if the defender lost (a
     * siege lost on purpose must not buy its target safe days), and the war is over.
     */
    static void settle(MinecraftServer server, UUID attacker, UUID defender, boolean attackerWon) {
        Data d = Data.get(server);
        long online = TownSavedData.get(server).onlineDays(defender);
        if (attackerWon) d.immune.put(defender, online + PlayerSiegeRules.IMMUNE_ANY);
        d.sameAttacker.put(key(attacker, defender), online + PlayerSiegeRules.IMMUNE_SAME);
        d.setDirty();
        TownWars.end(server, attacker, defender);
    }

    /** A beaten attacker pays a share of its money. Returns what it paid, in words. */
    static String repulsed(MinecraftServer server, UUID attacker, UUID defender, boolean half) {
        return money(server, attacker, defender, PlayerSiegeRules.repulsed(Money.fund(server, attacker), half)).orElse("nothing");
    }

    /** Money from one town's fund to another's. In words, or empty for none. */
    private static java.util.Optional<String> money(MinecraftServer server, UUID from, UUID to, long n) {
        if (n <= 0 || !Money.charge(server, from, (int) n, MoneyRules.LOOT)) return java.util.Optional.empty();
        Money.earnFund(server, to, (int) n, MoneyRules.LOOT);
        return java.util.Optional.of(Money.text((int) n).getString());
    }

    /** A beaten defender pays a share of each good and of its money. Returns what it paid, in words. */
    private static String pay(MinecraftServer server, UUID from, UUID to, boolean half) {
        TownSavedData towns = TownSavedData.get(server);
        var src = towns.ledger(from);
        var dst = towns.ledger(to);
        List<String> parts = new ArrayList<>();
        for (Resource r : Resource.values()) {
            long n = PlayerSiegeRules.tribute(src.amount(r), half);
            if (n <= 0) continue;
            src = src.receive(r, -n);
            dst = dst.receive(r, n);
            parts.add(n + " " + r.name().toLowerCase());
        }
        towns.putLedger(from, src);
        towns.putLedger(to, dst);
        money(server, from, to, PlayerSiegeRules.tributeMoney(Money.fund(server, from), half)).ifPresent(parts::add);
        return parts.isEmpty() ? "nothing" : String.join(", ", parts);
    }

    static void tellBoth(MinecraftServer server, UUID a, UUID b, Notify.Tone tone, String key, Object... args) {
        TownSavedData towns = TownSavedData.get(server);
        List<UUID> both = new ArrayList<>();
        towns.get(a).ifPresent(t -> both.addAll(RivalCities.members(server, t)));
        towns.get(b).ifPresent(t -> both.addAll(RivalCities.members(server, t)));
        Object[] full = args.length > 0 ? args : new Object[]{towns.get(a).map(Town::name).orElse("?"), towns.get(b).map(Town::name).orElse("?")};
        Notify.chatAll(server, both, tone, key, full);
    }

    static String key(UUID attacker, UUID defender) {
        return attacker + ">" + defender;
    }

    /** For tests: a siege being fought, as dusk starts one. */
    public static void forTestsFight(MinecraftServer server, UUID attacker, UUID defender, BlockPos gather, double meter) {
        Fights.get(server).put(new Active(attacker, defender, gather, meter));
    }

    /** For tests: one second of a siege being fought. */
    public static void forTestsStep(MinecraftServer server, UUID defender, boolean night) {
        active(server, defender).ifPresent(a -> step(server, a, night));
    }

    /** For tests: forgets a town's sieges and safe days. */
    public static void forTestsForget(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        d.pending.remove(town);
        d.pending.values().removeIf(p -> p.attacker().equals(town));
        d.immune.remove(town);
        d.sameAttacker.keySet().removeIf(k -> k.contains(town.toString()));
        d.setDirty();
        Fights.get(server).removeAll(a -> a.defender().equals(town) || a.attacker().equals(town));
    }

    // ---- commands -----------------------------------------------------------------------------------------------

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("town").then(Commands.literal("siege")
                .then(Commands.argument("town", StringArgumentType.greedyString()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Optional<UUID> town = Diplomacy.resolve(p.server, StringArgumentType.getString(c, "town"));
                    if (town.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.no_such_town"); return 0; }
                    return declare(p, town.get()) ? 1 : 0;
                }))));
    }

    // ---- saved ---------------------------------------------------------------------------------------------------

    public static final class Data extends SavedData {
        public static final String NAME = "primordia_player_sieges";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);

        final Map<UUID, Pending> pending = new HashMap<>();
        /** defender → its online day from which it can be besieged again */
        final Map<UUID, Long> immune = new HashMap<>();
        /** "attacker>defender" → the defender's online day from which that attacker may besiege again */
        final Map<String, Long> sameAttacker = new HashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag list = new ListTag();
            for (Map.Entry<UUID, Pending> e : pending.entrySet()) {
                CompoundTag c = new CompoundTag();
                c.putUUID("Defender", e.getKey());
                c.putUUID("Attacker", e.getValue().attacker());
                c.putLong("Declared", e.getValue().declaredDay());
                c.putLong("Seen", e.getValue().seenDay());
                c.putLong("Gather", e.getValue().gather().asLong());
                list.add(c);
            }
            tag.put("Pending", list);
            CompoundTag im = new CompoundTag();
            immune.forEach((k, v) -> im.putLong(k.toString(), v));
            tag.put("Immune", im);
            CompoundTag same = new CompoundTag();
            sameAttacker.forEach(same::putLong);
            tag.put("SameAttacker", same);
            return Versioned.stamp(tag, SaveFormats.PLAYER_SIEGES);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.PLAYER_SIEGES);
            Data d = new Data();
            for (Tag x : tag.getList("Pending", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                if (!c.hasUUID("Defender") || !c.hasUUID("Attacker")) continue;
                d.pending.put(c.getUUID("Defender"), new Pending(c.getUUID("Attacker"), c.getLong("Declared"), BlockPos.of(c.getLong("Gather")), c.getLong("Seen")));
            }
            CompoundTag im = tag.getCompound("Immune");
            for (String k : im.getAllKeys()) {
                try { d.immune.put(UUID.fromString(k), im.getLong(k)); } catch (IllegalArgumentException ignored) {}
            }
            CompoundTag same = tag.getCompound("SameAttacker");
            for (String k : same.getAllKeys()) d.sameAttacker.put(k, same.getLong(k));
            return d;
        }
    }
}
