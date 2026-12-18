package dev.primordia.neoforge.nest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.journal.JournalPages;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Every owned Nest in the world, with what it held when last loaded ({@code data/primordia_nests.dat}). The journal's
 * Nests page reads it, so a far-off Nest is listed without loading its chunk. A Nest is recorded when it is claimed
 * or changes, and when its chunk loads (Nests from before this ledger appear once visited); breaking it removes it.
 */
public final class NestLedger extends WorldStore<Map<GlobalPos, NestLedger.Entry>> {
    public static final String NAME = "primordia_nests";

    /** One Nest as last seen. */
    public record Entry(UUID owner, int food, int waiting, int waitCapacity, List<String> residents, int residentCapacity) {}

    private static final MapCodec<GlobalPos> AT = RecordCodecBuilder.mapCodec(i -> i.group(
            Level.RESOURCE_KEY_CODEC.fieldOf("Dim").forGetter(GlobalPos::dimension),
            WorldCodecs.field(Codec.LONG.xmap(BlockPos::of, BlockPos::asLong), "Pos", BlockPos.ZERO).forGetter(GlobalPos::pos)
    ).apply(i, GlobalPos::of));

    static final Codec<Map<GlobalPos, Entry>> CODEC = WorldCodecs.root("Nests", WorldCodecs.keyed(AT,
            RecordCodecBuilder.mapCodec(i -> i.group(
                    WorldCodecs.UUID.fieldOf("Owner").forGetter(Entry::owner),
                    WorldCodecs.field(Codec.INT, "Food", 0).forGetter(Entry::food),
                    WorldCodecs.field(Codec.INT, "Waiting", 0).forGetter(Entry::waiting),
                    WorldCodecs.field(Codec.INT, "WaitCap", 0).forGetter(Entry::waitCapacity),
                    WorldCodecs.field(WorldCodecs.list(Codec.STRING), "Residents", List.of()).forGetter(Entry::residents),
                    WorldCodecs.field(Codec.INT, "ResidentCap", 0).forGetter(Entry::residentCapacity)
            ).apply(i, Entry::new))), Map.of());

    public static final Kind<Map<GlobalPos, Entry>, NestLedger> KIND = WorldStore.kind(NAME, SaveFormats.NESTS, CODEC, Map::of, NestLedger::new);
    public static final Factory<NestLedger> FACTORY = KIND.factory();

    private NestLedger(Map<GlobalPos, Entry> nests) {
        super(KIND, nests);
    }

    public static NestLedger get(MinecraftServer server) {
        return KIND.get(server);
    }

    /** Records an owned Nest's current state (an unowned one is dropped). */
    public static void record(NestBlockEntity nest) {
        if (!(nest.getLevel() instanceof ServerLevel level)) return;
        NestLedger l = get(level.getServer());
        GlobalPos at = GlobalPos.of(level.dimension(), nest.getBlockPos().immutable());
        if (nest.owner() == null) {
            l.update(m -> WorldCodecs.without(m, at));
            return;
        }
        Entry e = new Entry(nest.owner(), nest.food(), nest.herdSize(), nest.herdCapacity(), nest.residentNames(), nest.residentCapacity());
        l.update(m -> e.equals(m.get(at)) ? m : WorldCodecs.with(m, at, e));
    }

    /** The Nest at {@code pos} was broken. */
    public static void forget(ServerLevel level, BlockPos pos) {
        NestLedger l = get(level.getServer());
        GlobalPos at = GlobalPos.of(level.dimension(), pos);
        l.update(m -> WorldCodecs.without(m, at));
    }

    /** {@code p}'s nearest Nest that is still standing as far as the ledger knows: same dimension first. */
    public static java.util.Optional<GlobalPos> nearest(ServerPlayer p) {
        return get(p.server).get().entrySet().stream()
                .filter(e -> e.getValue().owner().equals(p.getUUID()))
                .map(Map.Entry::getKey)
                .min(Comparator.<GlobalPos>comparingInt(g -> g.dimension().equals(p.level().dimension()) ? 0 : 1)
                        .thenComparingDouble(g -> g.pos().distToCenterSqr(p.position())));
    }

    /** {@code p}'s Nests for the journal: the home Nest first, then the rest nearest first. */
    public static List<JournalPages.NestRow> rows(ServerPlayer p) {
        List<GlobalPos> homeList = p.getData(dev.primordia.neoforge.Primordia.HOME);
        GlobalPos home = homeList.isEmpty() ? null : homeList.get(0);
        // A home Nest from before the ledger: load it once so it's recorded (as Nests.home does for a raid).
        if (home != null && !get(p.server).get().containsKey(home)) {
            NestBlockEntity n = dev.primordia.neoforge.entity.Nests.home(p);
            if (n != null) record(n);
        }
        List<Map.Entry<GlobalPos, Entry>> mine = new ArrayList<>();
        for (var e : get(p.server).get().entrySet()) if (e.getValue().owner().equals(p.getUUID())) mine.add(e);
        mine.sort(Comparator.<Map.Entry<GlobalPos, Entry>>comparingInt(e -> e.getKey().equals(home) ? 0 : 1)
                .thenComparingInt(e -> e.getKey().dimension().equals(p.level().dimension()) ? 0 : 1)
                .thenComparingDouble(e -> e.getKey().pos().distToCenterSqr(p.position())));
        List<JournalPages.NestRow> rows = new ArrayList<>();
        for (var e : mine) {
            BlockPos b = e.getKey().pos();
            Entry v = e.getValue();
            rows.add(new JournalPages.NestRow(e.getKey().dimension().location().toString(), b.getX(), b.getY(), b.getZ(),
                    e.getKey().equals(home), v.food(), NestBlockEntity.FOOD_CAPACITY, v.waiting(), v.waitCapacity(),
                    v.residents(), v.residentCapacity()));
        }
        return rows;
    }
}
