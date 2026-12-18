package dev.primordia.neoforge.tribe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Every rival tribe in the world ({@code primordia_rivals}), by rival id, plus DNA owed to chiefs who were offline
 * when a rival was won. Kept apart from {@link TribeSavedData} so the player's tribe record stays unchanged.
 */
public final class RivalSavedData extends WorldStore<RivalSavedData.Rivals> {
    public static final String NAME = "primordia_rivals";

    /**
     * Every rival by id, DNA owed to offline chiefs, and each tribe's last day a rival raided it (never two nights
     * running).
     */
    public record Rivals(Map<UUID, RivalTribe> rivals, Map<UUID, Integer> owedDna, Map<UUID, Long> lastRaid) {
        static final Rivals EMPTY = new Rivals(Map.of(), Map.of(), Map.of());
    }

    static final Codec<Rivals> CODEC = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(WorldCodecs.compound(RivalSavedData::read, RivalSavedData::write, "rival")), "Rivals", List.of())
                    .forGetter(r -> List.copyOf(r.rivals().values())),
            WorldCodecs.field(WorldCodecs.keyed(WorldCodecs.UUID.fieldOf("Player"), WorldCodecs.field(Codec.INT, "Dna", 0)), "Owed", Map.of())
                    .forGetter(Rivals::owedDna),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.LONG), "LastRaid", Map.of()).forGetter(Rivals::lastRaid),
            WorldCodecs.field(Codec.INT, "Version", 1).forGetter(r -> 1)
    ).apply(i, (list, owed, raids, version) -> {
        Map<UUID, RivalTribe> rivals = new LinkedHashMap<>();
        for (RivalTribe r : list) rivals.put(r.id(), r);
        return new Rivals(java.util.Collections.unmodifiableMap(rivals), owed, raids);
    }));

    public static final Kind<Rivals, RivalSavedData> KIND = WorldStore.kind(NAME, SaveFormats.RIVALS, CODEC, () -> Rivals.EMPTY, RivalSavedData::new);
    public static final Factory<RivalSavedData> FACTORY = KIND.factory();

    private RivalSavedData(Rivals rivals) {
        super(KIND, rivals);
    }

    public static RivalSavedData get(MinecraftServer server) {
        return KIND.get(server);
    }

    public Optional<RivalTribe> get(UUID id) {
        return Optional.ofNullable(get().rivals().get(id));
    }

    /** A tribe's rivals in the order they appeared. */
    public List<RivalTribe> of(UUID tribe) {
        List<RivalTribe> out = new ArrayList<>();
        for (RivalTribe r : get().rivals().values()) if (r.tribe().equals(tribe)) out.add(r);
        out.sort((a, b) -> Integer.compare(a.index(), b.index()));
        return out;
    }

    public List<RivalTribe> all() {
        return List.copyOf(get().rivals().values());
    }

    /** The rival whose camp Totem stands at this block, if any. */
    public Optional<RivalTribe> at(String dim, int x, int y, int z) {
        for (RivalTribe r : get().rivals().values()) {
            Tribe.Totem c = r.camp();
            if (c.dim().equals(dim) && c.x() == x && c.y() == y && c.z() == z) return Optional.of(r);
        }
        return Optional.empty();
    }

    public void put(RivalTribe r) {
        update(d -> r.equals(d.rivals().get(r.id())) ? d : new Rivals(WorldCodecs.with(d.rivals(), r.id(), r), d.owedDna(), d.lastRaid()));
    }

    /** Drops every rival of a tribe that no longer exists. */
    public void forgetTribe(UUID tribe) {
        update(d -> {
            if (d.rivals().values().stream().noneMatch(r -> r.tribe().equals(tribe)) && !d.lastRaid().containsKey(tribe)) return d;
            Map<UUID, RivalTribe> left = new LinkedHashMap<>(d.rivals());
            left.values().removeIf(r -> r.tribe().equals(tribe));
            return new Rivals(java.util.Collections.unmodifiableMap(left), d.owedDna(), WorldCodecs.without(d.lastRaid(), tribe));
        });
    }

    public long lastRaidDay(UUID tribe) {
        return get().lastRaid().getOrDefault(tribe, Long.MIN_VALUE / 2);
    }

    public void raided(UUID tribe, long day) {
        update(d -> new Rivals(d.rivals(), d.owedDna(), WorldCodecs.with(d.lastRaid(), tribe, day)));
    }

    public void owe(UUID player, int dna) {
        update(d -> new Rivals(d.rivals(), WorldCodecs.with(d.owedDna(), player, d.owedDna().getOrDefault(player, 0) + dna), d.lastRaid()));
    }

    public int takeOwed(UUID player) {
        Integer v = get().owedDna().get(player);
        if (v == null) return 0;
        update(d -> new Rivals(d.rivals(), WorldCodecs.without(d.owedDna(), player), d.lastRaid()));
        return v;
    }

    // ---- saving -----------------------------------------------------------------------------------------------

    static CompoundTag write(RivalTribe r) {
        CompoundTag c = new CompoundTag();
        c.putUUID("Id", r.id());
        c.putUUID("Tribe", r.tribe());
        c.putInt("Index", r.index());
        c.putString("Name", r.name());
        c.putLong("Seed", r.seed());
        c.putUUID("Species", r.species());
        c.putString("Diet", r.diet().name());
        c.putInt("Colour", r.colour());
        c.putString("Dim", r.camp().dim());
        c.putIntArray("Camp", new int[]{r.camp().x(), r.camp().y(), r.camp().z()});
        c.putInt("Members", r.members());
        c.putInt("Size", r.size());
        c.putInt("Food", r.food());
        c.putBoolean("Totem", r.totemStanding());
        c.putLong("ChiefDownUntil", r.chiefDownUntil());
        c.putInt("Goodwill", r.goodwill());
        c.putIntArray("Raid", new int[]{r.raid().guardsDefeated(), r.raid().chiefDefeats()});
        CompoundTag trade = new CompoundTag();
        trade.putInt("Deliveries", r.trade().deliveries());
        trade.putLong("LastDay", r.trade().lastDay());
        trade.putInt("Missed", r.trade().missedInARow());
        trade.putBoolean("Started", r.trade().started());
        trade.putLong("LastTick", r.trade().lastTick());
        c.put("Trade", trade);
        c.putInt("TrialsPassed", r.trials().passed());
        c.putLong("TrialRetryAt", r.trials().retryAt());
        r.wonBy().ifPresent(w -> c.putString("WonBy", w.name()));
        return c;
    }

    static RivalTribe read(CompoundTag c) {
        if (!c.hasUUID("Id") || !c.hasUUID("Tribe") || !c.hasUUID("Species")) return null;
        int[] pos = c.getIntArray("Camp");
        if (pos.length != 3) return null;
        Diet diet;
        try {
            diet = Diet.valueOf(c.getString("Diet"));
        } catch (IllegalArgumentException e) {
            diet = Diet.OMNIVORE;
        }
        int[] raid = c.getIntArray("Raid");
        CompoundTag tr = c.getCompound("Trade");
        Optional<RivalTribe.Route> won = Optional.empty();
        if (c.contains("WonBy")) {
            try {
                won = Optional.of(RivalTribe.Route.valueOf(c.getString("WonBy")));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return new RivalTribe(c.getUUID("Id"), c.getUUID("Tribe"), c.getInt("Index"), c.getString("Name"), c.getLong("Seed"),
                c.getUUID("Species"), diet, c.getInt("Colour"), new Tribe.Totem(c.getString("Dim"), pos[0], pos[1], pos[2]),
                c.getInt("Members"), c.getInt("Size"), c.getInt("Food"), c.getBoolean("Totem"), c.getLong("ChiefDownUntil"),
                c.getInt("Goodwill"), raid.length == 2 ? new RivalTribe.Raid(raid[0], raid[1]) : RivalTribe.Raid.NONE,
                new RivalTribe.Trade(tr.getInt("Deliveries"), tr.contains("LastDay") ? tr.getLong("LastDay") : -1,
                        tr.getInt("Missed"), tr.getBoolean("Started"), tr.contains("LastTick") ? tr.getLong("LastTick") : Long.MIN_VALUE),
                new RivalTribe.Trials(c.getInt("TrialsPassed"), c.contains("TrialRetryAt") ? c.getLong("TrialRetryAt") : c.contains("TrialDay") && c.getLong("TrialDay") >= 0 ? 0 : -1), won);
    }
}
