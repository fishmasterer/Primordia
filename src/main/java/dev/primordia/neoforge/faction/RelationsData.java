package dev.primordia.neoforge.faction;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The world's relations ledger ({@code data/primordia_relations.dat} in the overworld): every pair of sides that
 * have dealt with each other, and each team's loyalty bars. Readable with every player offline. Changed only
 * through {@link Relations}.
 *
 * <pre>
 * Relations: [{A: "player:…", B: "species:…", Meter, Stance, Since, GiftDay, Gifts}]
 * Loyalty:   [{Team: "team:…", Members: [{Id, Value}]}]
 * </pre>
 */
public final class RelationsData extends WorldStore<RelationLedger> {
    public static final String NAME = "primordia_relations";

    /** One saved relation; {@code Since} is left out at 0, and the gift fields when no gift was given today. */
    private record Entry(String a, String b, int meter, String stance, Optional<Long> since, Optional<Long> giftDay, Optional<Integer> gifts) {
        static Entry of(RelationLedger.Pair p, Relation r) {
            boolean gave = r.giftsToday() != 0;
            return new Entry(p.a().key(), p.b().key(), r.meter(), r.stance().name(),
                    r.stanceSince() != 0 ? Optional.of(r.stanceSince()) : Optional.empty(),
                    gave ? Optional.of(r.giftDay()) : Optional.empty(), gave ? Optional.of(r.giftsToday()) : Optional.empty());
        }

        Relation relation() {
            return new Relation(meter, Stance.parse(stance), since.orElse(0L), giftDay.orElse(0L), gifts.orElse(0));
        }
    }

    private static final Codec<Entry> ENTRY = RecordCodecBuilder.<Entry>create(i -> i.group(
            WorldCodecs.field(Codec.STRING, "A", "").forGetter(Entry::a),
            WorldCodecs.field(Codec.STRING, "B", "").forGetter(Entry::b),
            WorldCodecs.field(Codec.INT, "Meter", 0).forGetter(Entry::meter),
            WorldCodecs.field(Codec.STRING, "Stance", "").forGetter(Entry::stance),
            WorldCodecs.optional(Codec.LONG, "Since").forGetter(Entry::since),
            WorldCodecs.optional(Codec.LONG, "GiftDay").forGetter(Entry::giftDay),
            WorldCodecs.optional(Codec.INT, "Gifts").forGetter(Entry::gifts)
    ).apply(i, Entry::new)).validate(e -> {
        Optional<Side> a = Side.parse(e.a()), b = Side.parse(e.b());
        return a.isPresent() && b.isPresent() && !a.equals(b) ? DataResult.success(e)
                : DataResult.error(() -> "A saved relation with a bad side: " + e.a() + " / " + e.b());
    });

    private static final Codec<Side> SIDE = WorldCodecs.byId(Side::parse, Side::key, "side");

    private static final Codec<Map<Side, Map<String, Integer>>> LOYALTY = WorldCodecs.keyed(
            SIDE.fieldOf("Team"),
            WorldCodecs.field(WorldCodecs.keyed(Codec.STRING.fieldOf("Id"), WorldCodecs.field(Codec.INT, "Value", 0)), "Members", Map.of()));

    static final Codec<RelationLedger> CODEC = RecordCodecBuilder.<RelationLedger>create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(ENTRY), "Relations", List.of()).forGetter(RelationsData::entries),
            WorldCodecs.field(LOYALTY, "Loyalty", Map.of()).forGetter(RelationsData::loyalty)
    ).apply(i, RelationsData::ledger));

    private static List<Entry> entries(RelationLedger l) {
        List<Entry> out = new ArrayList<>();
        l.all().forEach((p, r) -> out.add(Entry.of(p, r)));
        return out;
    }

    private static Map<Side, Map<String, Integer>> loyalty(RelationLedger l) {
        Map<Side, Map<String, Integer>> out = new LinkedHashMap<>();
        for (Side team : l.teamsWithLoyalty()) out.put(team, l.loyaltyOf(team));
        return out;
    }

    private static RelationLedger ledger(List<Entry> relations, Map<Side, Map<String, Integer>> loyalty) {
        RelationLedger l = new RelationLedger();
        for (Entry e : relations) l.restore(Side.parse(e.a()).orElseThrow(), Side.parse(e.b()).orElseThrow(), e.relation());
        loyalty.forEach((team, members) -> members.forEach((id, v) -> l.setLoyalty(team, id, v)));
        return l;
    }

    public static final Kind<RelationLedger, RelationsData> KIND =
            WorldStore.kind(NAME, SaveFormats.RELATIONS, CODEC, RelationLedger::new, RelationsData::new).copyOnWrite(RelationLedger::copy);
    public static final Factory<RelationsData> FACTORY = KIND.factory();

    private RelationsData(RelationLedger ledger) {
        super(KIND, ledger);
    }
}
