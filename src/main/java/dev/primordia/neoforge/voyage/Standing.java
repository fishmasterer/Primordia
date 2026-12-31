package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Bands;
import dev.primordia.core.faction.DeedKind;
import dev.primordia.core.faction.DeedTuning;
import dev.primordia.core.faction.Memories;
import dev.primordia.core.faction.Memory;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.faction.DeedKind;
import dev.primordia.core.faction.DeedTuning;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.talk.TalkRules;
import dev.primordia.core.faction.Bands;
import dev.primordia.core.faction.Memories;
import dev.primordia.core.faction.Memory;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Where a town stands with an empire, made of what that empire remembers of it ({@link Memories}): its nature, the
 * fit of the town's philosophy, and one memory for each kind of deed, each capped and fading by its row in
 * {@link DeedKind}. Every change to a town's meter with an empire comes through here, which writes the sum to the
 * relations ledger, so every line that reads the meter (stances, moods, the bar) reads the memories.
 *
 * <p>The memories belong to the town, never to one player: each row names who of it did the latest deed, and a deed
 * that costs standing tells the town. With nobody of a town on, its good memories don't fade.
 */
public final class Standing {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    /** News lines sent today, by player|empire|kind: a costly deed tells the town once a day. */
    private static final ServerScoped<Map<String, Long>> told = ServerScoped.of(HashMap::new); // memory-only: a restart may tell once more
    /** Set while the debug command takes in the meter, so that one decree isn't warned about. */
    private static boolean decreeing;

    private Standing() {}

    /** Town|empire pairs whose last deed would have moved them and moved nothing: the screen says so. */
    private static final ServerScoped<Set<String>> noEffect = ServerScoped.of(HashSet::new); // memory-only: lives for one act

    /** What a deed did to a town's standing. */
    public record Felt(int delta, Memories.Added added) {
        public static final Felt NONE = new Felt(0, Memories.Added.NOTHING);
    }

    /** How near a post's place a broken block counts as part of their post. */
    static final int POST_REACH = 10;

    static void register() {
        // A block of one of their posts broken by a pilot of a town they know.
        // Last, and only for a break nothing refused (a claim that stops it is not remembered as a break).
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, false, (net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e) -> {
            if (e.isCanceled() || !(e.getPlayer() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel level) || p.isCreative()) return;
            UUID town = Voyage.town(p).map(Town::id).orElse(null);
            if (town == null) return;
            postNear(level, e.getPos(), POST_REACH).filter(id -> Relations.ledger(p.server).known(Side.town(town), Empire.side(id)))
                    .ifPresent(id -> feel(p.server, town, id, EmpireDeeds.BUILDING_BROKEN, 1, p));
        });
    }

    // ---- the bond ---------------------------------------------------------------------------------------------

    /**
     * What an empire keeps of a town, made the first time it is asked for: a pair from before memories brings its
     * whole meter in as one slowly fading memory ({@link Memories#migrate}), so nothing changes on the day a world
     * is updated. A meter changed from outside since it was last written (a debug command, a test) is kept as a
     * {@code decree}, so the sum is always the meter.
     */
    static Memories.Bond bond(MinecraftServer server, UUID town, String empireId) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        String key = Empires.key(town, empireId);
        Relation r = Empires.relation(server, town, empireId);
        Memories.Bond b = d.bonds.get(key);
        Empire e = Empires.get(empireId).orElse(null);
        if (b == null) {
            b = new Memories.Bond();
            if (e != null) {
                b.fit = philosophy(server, town).map(f -> TalkRules.fit(f, e.trait(), e.temperament())).orElse(null);
                // A meter an old philosophy already leaned has the fit in it; otherwise the fit comes on top.
                int felt = Deeds.leaned(server, key) ? b.fitOr0() : 0;
                b.memories.putAll(Memories.migrate(r.meter(), nature(e) + felt, WorldClock.day(server), EmpireDeeds.OLD_STANDING, EmpireDeeds.OLD_GRUDGE));
            }
            b.synced = r.meter();
            d.bonds.put(key, b);
            d.setDirty();
        } else if (b.synced != null && b.synced != r.meter()) {
            // Only the debug command should get here: anything else that moves an empire's meter should feel a kind.
            if (!decreeing) LOGGER.warn("Empire meter {} moved outside Standing by {}; kept as a decree", key, r.meter() - b.synced);
            double was = b.memories.containsKey(EmpireDeeds.DECREE) ? b.memories.get(EmpireDeeds.DECREE).value() : 0;
            b.memories.put(EmpireDeeds.DECREE, new Memory(EmpireDeeds.DECREE, was + r.meter() - b.synced, WorldClock.day(server)));
            if (b.memories.get(EmpireDeeds.DECREE).value() == 0) b.memories.remove(EmpireDeeds.DECREE);
            b.synced = r.meter();
            d.setDirty();
        }
        return b;
    }

    static int nature(Empire e) {
        return e.temperament().start();
    }

    /** The standing the memories make, before the ledger has it. */
    static int total(Empire e, Memories.Bond b) {
        return Memories.total(nature(e) + b.fitOr0(), b.memories.values());
    }

    /** Writes the sum to the ledger: returns how far the meter moved. An alliance that falls far enough ends there. */
    private static int sync(MinecraftServer server, UUID town, String empireId, Memories.Bond b) {
        Empire e = Empires.get(empireId).orElse(null);
        Side a = Side.town(town), s = Empire.side(empireId);
        int before = Relations.get(server, a, s).meter();
        if (e != null) {
            int want = total(e, b);
            if (want != before) Relations.change(server, a, s, want - before);
        }
        int after = Relations.get(server, a, s).meter();
        b.synced = after;
        EmpireRealms.Data.get(server).setDirty();
        return after - before;
    }

    static DeedTuning row(String kind, Empire e) {
        return DeedKind.row(kind, e.trait());
    }

    // ---- deeds ------------------------------------------------------------------------------------------------

    /** A deed of size 1 with nobody named. */
    public static Felt feel(MinecraftServer server, UUID town, String empireId, String kind) {
        return feel(server, town, empireId, kind, 1, null);
    }

    /**
     * An empire hears of a deed of a town's: it is added to its memory of that kind, as far as the kind's caps allow,
     * and the meter moves by what was really added. A deed that costs standing tells the town who did it.
     *
     * @param size 1 for most; a gift's worth, a job's standing, a tool's number
     * @param by   the member who did it, or null for the town as a whole
     */
    public static Felt feel(MinecraftServer server, UUID town, String empireId, String kind, double size, @Nullable ServerPlayer by) {
        Empire e = Empires.get(empireId).orElse(null);
        if (e == null || size == 0) return Felt.NONE;
        // Goodwill (ours, beside Green Keeper): a town's gifts count a quarter more.
        if ((kind.equals(EmpireDeeds.GIFT) || kind.equals(EmpireDeeds.RARE_GIFT)) && Deeds.townHolds(server, town, dev.primordia.core.voyage.StagePower.GREEN_KEEPER))
            size = dev.primordia.core.voyage.StagePower.gift(size, true);
        Memories.Bond b = bond(server, town, empireId);
        // A stingy empire takes a gift to heart less, a generous one more (empires with minds).
        if (kind.equals(EmpireDeeds.GIFT) || kind.equals(EmpireDeeds.RARE_GIFT)) size *= EmpireMinds.means(server, empireId).quirk().gifts;
        Memories.Added added = Memories.add(b.memories, kind, row(kind, e), size, WorldClock.day(server), by == null ? "" : by.getGameProfile().getName());
        String key = Empires.key(town, empireId);
        if (added.noEffect()) noEffect.get().add(key);
        else if (added.added() != 0) noEffect.get().remove(key);
        int delta = sync(server, town, empireId, b);
        if (delta < 0 && by != null && toldToday(server, by, empireId, kind))
            Empires.tell(server, town, Notify.Tone.NOTE, "voyage.standing.cost", by.getGameProfile().getName(), Component.translatable("primordia.ui.voyage.heard." + kind), e.name(), delta);
        Talks.felt(server, town, empireId, kind, delta);
        return new Felt(delta, added);
    }

    /** Whether a costly deed may send its news line: once a day for each player, empire and kind. */
    private static boolean toldToday(MinecraftServer server, ServerPlayer by, String empireId, String kind) {
        long today = WorldClock.day(server);
        Map<String, Long> t = told.get();
        t.values().removeIf(day -> day != today);
        return t.put(by.getUUID() + "|" + empireId + "|" + kind, today) == null;
    }

    /** Whether the last deed toward this empire would have moved it and moved nothing. Asked once. */
    static boolean noEffect(UUID town, String empireId) {
        return noEffect.get().remove(Empires.key(town, empireId));
    }

    /**
     * Changes a town's stance with an empire. The ledger's own change to the meter is put back: what a stance does
     * to standing is a memory, recorded by whoever changed it.
     */
    static RelationLedger.StanceResult setStance(MinecraftServer server, UUID town, String empireId, Stance to) {
        return setStance(server, town, empireId, to, false);
    }

    static RelationLedger.StanceResult setStance(MinecraftServer server, UUID town, String empireId, Stance to, boolean agreed) {
        Memories.Bond b = bond(server, town, empireId);
        RelationLedger.StanceResult res = Relations.setStance(server, Side.town(town), Empire.side(empireId), to, agreed);
        if (res == RelationLedger.StanceResult.CHANGED) sync(server, town, empireId, b);
        return res;
    }

    /** An alliance they offered on a call and the town accepted: made from peace whatever the meter (brief I2). */
    static RelationLedger.StanceResult alliedOnOffer(MinecraftServer server, UUID town, String empireId) {
        Memories.Bond b = bond(server, town, empireId);
        Side a = Side.town(town), e = Empire.side(empireId);
        dev.primordia.core.faction.Relation r = Relations.get(server, a, e);
        if (r.stance() != dev.primordia.core.faction.Stance.NEUTRAL) return RelationLedger.StanceResult.ALREADY;
        long now = dev.primordia.neoforge.clock.WorldClock.now(server);
        if (r.stanceSince() > 0 && now - r.stanceSince() < dev.primordia.core.faction.RelationRules.STANCE_COOLDOWN_TICKS) return RelationLedger.StanceResult.TOO_SOON;
        Relations.restore(server, a, e, r.withStance(dev.primordia.core.faction.Stance.ALLIED, Math.max(1, now)));
        sync(server, town, empireId, b);
        return RelationLedger.StanceResult.CHANGED;
    }

    /** Peace wipes the slate: every memory goes, and the war is left as one grudge. */
    static void peace(MinecraftServer server, UUID town, String empireId) {
        Empire e = Empires.get(empireId).orElse(null);
        if (e == null) return;
        // A war's warnings and demands end with it: the next war needs fresh ones.
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        if (d.marks.remove(Talks.mark("demand", town, empireId)) != null | d.marks.remove(Talks.mark("warn", town, empireId)) != null) d.setDirty();
        EmpireDeals.peace(server, town, empireId);
        EmpireFleets.peace(town, empireId);
        StarWars.afresh(server, town, empireId);
        Memories.Bond b = bond(server, town, empireId);
        Memories.peace(b.memories, EmpireDeeds.WAS_AT_WAR, row(EmpireDeeds.WAS_AT_WAR, e), WorldClock.day(server),
                nature(e) + b.fitOr0(), dev.primordia.core.faction.RelationRules.PEACE_MIN);
        sync(server, town, empireId, b);
    }

    /** The debug command: the meter set outright, kept as a decree. */
    static void setMeter(MinecraftServer server, UUID town, String empireId, int meter) {
        Empire e = Empires.get(empireId).orElse(null);
        if (e == null) return;
        Memories.Bond b;
        decreeing = true;
        try { b = bond(server, town, empireId); } finally { decreeing = false; }
        double was = b.memories.containsKey(EmpireDeeds.DECREE) ? b.memories.get(EmpireDeeds.DECREE).value() : 0;
        double to = was + meter - total(e, b);
        if (to == 0) b.memories.remove(EmpireDeeds.DECREE);
        else b.memories.put(EmpireDeeds.DECREE, new Memory(EmpireDeeds.DECREE, to, WorldClock.day(server)));
        sync(server, town, empireId, b);
    }

    // ---- philosophy -------------------------------------------------------------------------------------------

    /** The town's philosophy: that of its first member, in the town's own order, who has one. */
    static Optional<Philosophy> philosophy(MinecraftServer server, UUID town) {
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (t == null) return Optional.empty();
        for (UUID m : RivalCities.members(server, t)) {
            Optional<Philosophy> f = Deeds.philosophy(server, m);
            if (f.isPresent()) return f;
        }
        return Optional.empty();
    }

    /** Once a member of a town has a philosophy, every empire of the core takes the measure of it, once, and of the Reach's thousands each it has met. */
    static void settleFit(MinecraftServer server, UUID town) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        Optional<Philosophy> f = philosophy(server, town);
        if (f.isEmpty()) return;
        java.util.Set<Side> met = Relations.ledger(server).relationsOf(Side.town(town)).keySet();
        for (var x : EmpireRealms.everyone(server).entrySet()) {
            // This is asked every few seconds, so the thousands nobody has met are passed over first.
            if (x.getKey().startsWith(dev.primordia.core.galaxy.EmpireGen.REACH) && !met.contains(Empire.side(x.getKey()))) continue;
            Memories.Bond b = d.bonds.get(Empires.key(town, x.getKey()));
            if (b != null && b.fit != null) continue;
            b = bond(server, town, x.getKey());
            if (b.fit == null) b.fit = TalkRules.fit(f.get(), x.getValue().trait(), x.getValue().temperament());
            d.setDirty();
            sync(server, town, x.getKey(), b);
        }
    }

    // ---- dawn -------------------------------------------------------------------------------------------------

    /**
     * A dawn for every bond: memories fade (a town with nobody on keeps its good ones), and an embassy adds its day's
     * worth, which does not fade the same dawn.
     */
    static void dawn(MinecraftServer server) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        Map<UUID, Boolean> on = new HashMap<>();
        for (String key : List.copyOf(d.bonds.keySet())) {
            int bar = key.indexOf('|');
            if (bar < 0) continue;
            UUID town;
            try { town = UUID.fromString(key.substring(0, bar)); } catch (IllegalArgumentException ex) { continue; }
            String empireId = key.substring(bar + 1);
            Empire e = Empires.get(empireId).orElse(null);
            if (e == null || TownSavedData.get(server).get(town).isEmpty()) continue;
            Memories.Bond b = bond(server, town, empireId);
            boolean embassy = d.embassies.contains(key) && Relations.get(server, Side.town(town), Empire.side(empireId)).stance() != Stance.WAR;
            // "Anyone on" is read at the moment of dawn only: a town whose members play at other hours still counts as away.
            boolean anyoneOn = on.computeIfAbsent(town, t -> !EmpireHails.online(server, t).isEmpty());
            boolean gloam = GloamPeace.held(server, town, empireId);
            Set<String> fed = new HashSet<>();
            if (embassy) fed.add(EmpireDeeds.EMBASSY);
            if (gloam) fed.add(EmpireDeeds.GLOAM_PEACE);
            Memories.fade(b.memories, kind -> row(kind, e), anyoneOn, fed);
            if (gloam) Memories.add(b.memories, EmpireDeeds.GLOAM_PEACE, row(EmpireDeeds.GLOAM_PEACE, e), 1, WorldClock.day(server), ""); // also for one met since
            if (embassy) Memories.add(b.memories, EmpireDeeds.EMBASSY, row(EmpireDeeds.EMBASSY, e), 1, WorldClock.day(server), "");
            sync(server, town, empireId, b);
        }
        d.setDirty();
    }

    // ---- tools near a post ------------------------------------------------------------------------------------

    /**
     * A ship's tool was used here: the empire whose post is within the tool's reach feels it, by the tool's own
     * number ({@link ShipPart#standing}), friendly or harmful as {@code good} says. A tool with a galactic number is
     * heard by every empire holding a star within its radius of the town's home star.
     */
    static void toolUsed(ServerPlayer p, ShipPart part, BlockPos at, boolean good) {
        MinecraftServer server = p.server;
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        if (town == null) return;
        int n = Math.abs(part.standing());
        if (n > 0) postNear(p.serverLevel(), at, part.standingReach()).ifPresent(empireId -> {
            if (Relations.ledger(server).known(Side.town(town), Empire.side(empireId)))
                feel(server, town, empireId, good ? EmpireDeeds.TOOL_GOOD : EmpireDeeds.TOOL_BAD, n, p);
        });
        if (part.galactic() != 0) {
            Galaxy g = Galaxies.galaxy(server);
            Star home = g.home();
            Set<String> heard = new HashSet<>();
            EmpireRealms.land(server).forEach((star, holder) -> {
                if (holder.startsWith(EmpireLand.TOWN) || heard.contains(holder)) return;
                if (g.star(star).filter(s -> s.distance(home) <= part.galacticRadius()).isPresent()) heard.add(holder);
            });
            for (String empireId : heard)
                if (Relations.ledger(server).known(Side.town(town), Empire.side(empireId)))
                    feel(server, town, empireId, part.galactic() > 0 ? EmpireDeeds.TOOL_GOOD : EmpireDeeds.GALACTIC_BAD, Math.abs(part.galactic()), p);
        }
    }

    /** An empire forgets these kinds of what a town did to it (a Mind wipe). Whether it remembered any. */
    public static boolean forget(MinecraftServer server, UUID town, String empireId, Set<String> kinds) {
        Memories.Bond b = bond(server, town, empireId);
        if (!b.memories.keySet().removeAll(kinds)) return false;
        sync(server, town, empireId, b);
        return true;
    }

    static Optional<String> postNear(ServerLevel level, BlockPos at, int reach) {
        return postNear(level, at, reach, false);
    }

    /** The empire whose Trade Post stands within this many blocks of a place in this level, if any: straight, or over the ground whatever the height. */
    public static Optional<String> postNear(ServerLevel level, BlockPos at, int reach, boolean flat) {
        MinecraftServer server = level.getServer();
        for (var x : Empires.Data.get(server).sites.entrySet()) {
            Voyage.Site site = x.getValue();
            if (!site.dim().equals(level.dimension().location().toString()) || (flat ? site.pos().distSqr(at.atY(site.pos().getY())) : site.pos().distSqr(at)) > (double) reach * reach) continue;
            Optional<String> holder = Empires.postEmpire(server, x.getKey());
            if (holder.isPresent()) return holder;
        }
        return Optional.empty();
    }

    // ---- the screen -------------------------------------------------------------------------------------------

    /** Puts how the empire's standing is made on the hail screen: its band, nature, fit, and every memory, strongest first. */
    static void screen(CompoundTag talk, MinecraftServer server, UUID town, String empireId, Empire e) {
        Memories.Bond b = bond(server, town, empireId);
        int meter = Relations.get(server, Side.town(town), Empire.side(empireId)).meter();
        talk.putString("Band", Bands.current().band(meter).name().toLowerCase(java.util.Locale.ROOT));
        talk.putInt("Nature", nature(e));
        talk.putInt("Fit", b.fitOr0());
        philosophy(server, town).ifPresent(f -> talk.putString("Philosophy", f.id()));
        ListTag list = new ListTag();
        for (Memory m : Memories.strongest(b.memories.values())) {
            DeedTuning t = row(m.kind(), e);
            CompoundTag x = new CompoundTag();
            x.putString("What", m.kind());
            x.putDouble("Value", m.value());
            x.putLong("Day", m.day());
            x.putString("By", m.by());
            x.putBoolean("Fading", t.decay() > 0);
            x.putBoolean("Capped", Memories.capped(m, t));
            list.add(x);
        }
        talk.put("Memories", list);
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static Map<String, Memory> forTestsMemories(MinecraftServer server, UUID town, String empireId) {
        return Map.copyOf(bond(server, town, empireId).memories);
    }

    public static void forTestsForgetMemories(MinecraftServer server, UUID town, String empireId) {
        Memories.Bond b = bond(server, town, empireId);
        b.memories.clear();
        EmpireRealms.Data.get(server).setDirty();
    }

    public static int forTestsTotal(MinecraftServer server, UUID town, String empireId) {
        return total(Empires.get(empireId).orElseThrow(), bond(server, town, empireId));
    }

    public static Felt forTestsFeel(MinecraftServer server, UUID town, String empireId, String kind, double size) {
        return feel(server, town, empireId, kind, size, null);
    }

    public static void forTestsDawn(MinecraftServer server) {
        dawn(server);
    }

    public static void forTestsPeace(MinecraftServer server, UUID town, String empireId) {
        peace(server, town, empireId);
    }
}
