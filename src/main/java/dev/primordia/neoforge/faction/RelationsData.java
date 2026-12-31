package dev.primordia.neoforge.faction;

import com.mojang.logging.LogUtils;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

import java.util.Optional;

/**
 * The world's relations ledger ({@code data/primordia_relations.dat} in the overworld): every pair of sides that
 * have dealt with each other, and each team's loyalty bars. Readable with every player offline.
 *
 * <pre>
 * Relations: [{A: "player:…", B: "species:…", Meter, Stance, Since, GiftDay, Gifts}]
 * Loyalty:   [{Team: "team:…", Members: [{Id, Value}]}]
 * </pre>
 */
public final class RelationsData extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String NAME = "primordia_relations";
    public static final Factory<RelationsData> FACTORY = new Factory<>(RelationsData::new, RelationsData::load, null);

    final RelationLedger ledger = new RelationLedger();
    private boolean perCity;

    static RelationsData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = Versioned.upgrade(saved, SaveFormats.RELATIONS);
        RelationsData d = new RelationsData();
        for (Tag t : tag.getList("Relations", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            Optional<Side> a = Side.parse(e.getString("A")), b = Side.parse(e.getString("B"));
            if (a.isEmpty() || b.isEmpty() || a.get().equals(b.get())) {
                LOG.warn("Skipping a saved relation with a bad side: {}", e);
                continue;
            }
            d.ledger.restore(a.get(), b.get(), new Relation(e.getInt("Meter"), Stance.parse(e.getString("Stance")),
                    e.getLong("Since"), e.getLong("GiftDay"), e.getInt("Gifts")));
        }
        d.perCity = !d.sides(Side.CITY).isEmpty();
        for (Tag t : tag.getList("Loyalty", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            Optional<Side> team = Side.parse(e.getString("Team"));
            if (team.isEmpty()) continue;
            for (Tag m : e.getList("Members", Tag.TAG_COMPOUND)) {
                CompoundTag mt = (CompoundTag) m;
                d.ledger.setLoyalty(team.get(), mt.getString("Id"), mt.getInt("Value"));
            }
        }
        return d;
    }

    /** Whether cities still have a number each, as before each nation had one ({@code civ.rival.Opinions} gathers them). */
    public boolean perCity() { return perCity; }

    public void gathered() { perCity = false; }

    public void forTestsPerCity() { perCity = true; }

    /** Every side of one kind that has dealt with anybody. */
    public java.util.List<Side> sides(String kind) {
        return ledger.all().keySet().stream().flatMap(p -> java.util.stream.Stream.of(p.a(), p.b())).filter(s -> s.is(kind)).distinct().toList();
    }

    public void gather(Side into, java.util.List<Side> from, boolean over) {
        if (ledger.gather(into, from, over)) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag rels = new ListTag();
        ledger.all().forEach((pair, r) -> {
            CompoundTag e = new CompoundTag();
            e.putString("A", pair.a().key());
            e.putString("B", pair.b().key());
            e.putInt("Meter", r.meter());
            e.putString("Stance", r.stance().name());
            if (r.stanceSince() != 0) e.putLong("Since", r.stanceSince());
            if (r.giftsToday() != 0) {
                e.putLong("GiftDay", r.giftDay());
                e.putInt("Gifts", r.giftsToday());
            }
            rels.add(e);
        });
        tag.put("Relations", rels);
        ListTag loyalty = new ListTag();
        for (Side team : ledger.teamsWithLoyalty()) {
            CompoundTag e = new CompoundTag();
            e.putString("Team", team.key());
            ListTag members = new ListTag();
            ledger.loyaltyOf(team).forEach((id, v) -> {
                CompoundTag m = new CompoundTag();
                m.putString("Id", id);
                m.putInt("Value", v);
                members.add(m);
            });
            e.put("Members", members);
            loyalty.add(e);
        }
        tag.put("Loyalty", loyalty);
        return Versioned.stamp(tag, SaveFormats.RELATIONS);
    }
}
