package dev.primordia.neoforge.entity;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.LongStream;

/**
 * Everything a {@link CreatureEntity} saves of its own, in one versioned record under {@value #KEY} in the entity's
 * tag (vanilla's own keys, such as health, position and owner, stay where vanilla puts them). The chain is
 * {@link SaveFormats#CREATURE}: version 0 is the loose keys every release up to 0.24.10 wrote at the top level of the
 * entity tag, and its first step gathers them into this shape.
 *
 * <p>The fields are grouped the way later work will split them into components: {@link Combat}, {@link Wild},
 * {@link Bond} and {@link Work}. Three payloads keep their own formats, owned elsewhere: the genome (its own
 * {@code format} field, {@code GenomeCodecs}), the wild mark ({@code WildMark.save}) and item stacks (vanilla).
 *
 * <p>The record is plain data: the entity builds one when it saves ({@code CreatureEntity.toRecord}) and applies one
 * when it loads. It lives in {@code neoforge} rather than {@code core} because those three payloads are Minecraft
 * types.
 *
 * <p>{@code dwelling} (a {@link dev.primordia.core.dwell.Dwelling} id, "" for land) needs no step in the chain: a
 * creature saved without it lives on land, or where its wild mark says. Nor does {@code elements}, without which a
 * creature is as if it had never left its element. New fields go into that one: the record's own codec is full.
 */
public record CreatureRecord(Optional<CompoundTag> genome, String order, Optional<Long> keptAt, long moultDay,
                             boolean fedSinceMoult, Optional<Integer> growTicks, boolean heatproof, String groupOwner,
                             String tribeTool, Optional<Integer> colourVariant, Combat combat, Wild wild,
                             Optional<Bond> bond, Optional<Work> work, NestLife nest, Place place) {

    private static final Logger LOG = LogUtils.getLogger();

    /** The entity tag key holding the record. */
    public static final String KEY = "PrimordiaCreature";

    /** Rank, the alpha's part and its species' paint under its own coat, a downed creature's count-down and the creatures an apex guards. */
    public record Combat(int rank, String alphaPart, Optional<dev.primordia.core.genome.Paint> alphaPaint, int downedTicks, List<UUID> apexGuarding) {
        public static final Combat NONE = new Combat(0, "", Optional.empty(), 0, List.of());
    }

    /**
     * The wild side: the spawner's mark (in {@code WildMark}'s own format), the players who impressed it, its herd's
     * nest, what it remembers of single players ({@code memory}: player id to -100..100), and {@code preSpawner}: saved before the wild spawner existed (0.24 and older worlds), so a plain wild
     * creature with no mark is old never-despawning wildlife that drains away.
     */
    public record Wild(Optional<CompoundTag> mark, List<UUID> impressedBy, Optional<Long> herdNest, boolean preSpawner,
                       java.util.Map<UUID, Integer> memory) {
        public static final Wild NONE = new Wild(Optional.empty(), List.of(), Optional.empty(), false, java.util.Map.of());
    }

    /**
     * A companion's bond: when it was fed, groomed and so on, what it wants, its favourite, its pouch, its saddlebags'
     * items (absent when it wears none) and the day it last moulted.
     */
    public record Bond(long[] times, String want, String favourite, List<ItemStack> pouch, Optional<List<ItemStack>> bags, long moultedOn, String lived) {
        public Bond(long[] times, String want, String favourite, List<ItemStack> pouch) {
            this(times, want, favourite, pouch, Optional.empty(), dev.primordia.core.remains.Moulting.NEVER, "");
        }
    }

    /** A job, its work spot and what a gatherer is carrying. Absent when the creature has no job. */
    public record Work(String job, Optional<BlockPos> post, List<ItemStack> carried) {}

    /**
     * Its working life at a Nest: the role it has there, the one its owner pinned it to ("" for none), and the fed days
     * it has worked in each ({@code NestService}), kept for good.
     */
    public record NestLife(String role, String pin, java.util.Map<String, Integer> days) {
        public static final NestLife NONE = new NestLife("", "", java.util.Map.of());
    }

    /**
     * Where it is at home and how it fares out of there. Not a group of its own in the save: {@code dwelling} was a field
     * of the record before {@code elements} came.
     */
    public record Place(String dwelling, Elements elements) {
        public static final Place NONE = new Place("", Elements.NONE);
    }

    /** What water and dry land do to it: {@code clock}, how much of its time out of its element is used up (0 to 1). */
    public record Elements(double clock) {
        public static final Elements NONE = new Elements(0);
    }

    // The sub-records' codecs live here, not in the nested records, so the classes initialise in one order: a nested
    // record's static codec that called back into this class could otherwise see this class's codecs still null.
    private static final Codec<Combat> COMBAT_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.lenientOptionalFieldOf("rank", 0).forGetter(Combat::rank),
            Codec.STRING.lenientOptionalFieldOf("alpha_part", "").forGetter(Combat::alphaPart),
            dev.primordia.neoforge.data.GenomeCodecs.PAINT.lenientOptionalFieldOf("alpha_paint").forGetter(Combat::alphaPaint),
            Codec.INT.lenientOptionalFieldOf("downed_ticks", 0).forGetter(Combat::downedTicks),
            lenientList(UUIDUtil.CODEC).lenientOptionalFieldOf("apex_guarding", List.of()).forGetter(Combat::apexGuarding)
    ).apply(i, Combat::new));
    private static final Codec<Wild> WILD_CODEC = RecordCodecBuilder.create(i -> i.group(
            CompoundTag.CODEC.lenientOptionalFieldOf("mark").forGetter(Wild::mark),
            lenientList(UUIDUtil.CODEC).lenientOptionalFieldOf("impressed_by", List.of()).forGetter(Wild::impressedBy),
            Codec.LONG.lenientOptionalFieldOf("herd_nest").forGetter(Wild::herdNest),
            Codec.BOOL.lenientOptionalFieldOf("pre_spawner", false).forGetter(Wild::preSpawner),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.INT).lenientOptionalFieldOf("memory", java.util.Map.of()).forGetter(Wild::memory)
    ).apply(i, Wild::new));
    private static final Codec<Bond> BOND_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG_STREAM.xmap(LongStream::toArray, Arrays::stream).lenientOptionalFieldOf("times", new long[0]).forGetter(Bond::times),
            Codec.STRING.lenientOptionalFieldOf("want", "").forGetter(Bond::want),
            Codec.STRING.lenientOptionalFieldOf("favourite", "").forGetter(Bond::favourite),
            lenientList(ItemStack.CODEC).lenientOptionalFieldOf("pouch", List.of()).forGetter(Bond::pouch),
            lenientList(ItemStack.CODEC).lenientOptionalFieldOf("bags").forGetter(Bond::bags),
            Codec.LONG.lenientOptionalFieldOf("moulted_on", dev.primordia.core.remains.Moulting.NEVER).forGetter(Bond::moultedOn),
            Codec.STRING.lenientOptionalFieldOf("lived", "").forGetter(Bond::lived)
    ).apply(i, Bond::new));
    private static final Codec<Work> WORK_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.lenientOptionalFieldOf("job", "").forGetter(Work::job),
            BlockPos.CODEC.lenientOptionalFieldOf("post").forGetter(Work::post),
            lenientList(ItemStack.CODEC).lenientOptionalFieldOf("carried", List.of()).forGetter(Work::carried)
    ).apply(i, Work::new));

    private static final Codec<NestLife> NEST_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.lenientOptionalFieldOf("role", "").forGetter(NestLife::role),
            Codec.STRING.lenientOptionalFieldOf("pin", "").forGetter(NestLife::pin),
            Codec.unboundedMap(Codec.STRING, Codec.INT).lenientOptionalFieldOf("days", java.util.Map.of()).forGetter(NestLife::days)
    ).apply(i, NestLife::new));

    private static final Codec<Elements> ELEMENTS_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.lenientOptionalFieldOf("clock", 0.0).forGetter(Elements::clock)
    ).apply(i, Elements::new));
    private static final MapCodec<Place> PLACE_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.STRING.lenientOptionalFieldOf("dwelling", "").forGetter(Place::dwelling),
            ELEMENTS_CODEC.lenientOptionalFieldOf("elements", Elements.NONE).forGetter(Place::elements)
    ).apply(i, Place::new));

    private static final Codec<CreatureRecord> BASE = RecordCodecBuilder.create(i -> i.group(
            CompoundTag.CODEC.lenientOptionalFieldOf("genome").forGetter(CreatureRecord::genome),
            Codec.STRING.lenientOptionalFieldOf("order", "").forGetter(CreatureRecord::order),
            Codec.LONG.lenientOptionalFieldOf("kept_at").forGetter(CreatureRecord::keptAt),
            Codec.LONG.lenientOptionalFieldOf("moult_day", -1L).forGetter(CreatureRecord::moultDay),
            Codec.BOOL.lenientOptionalFieldOf("fed_since_moult", false).forGetter(CreatureRecord::fedSinceMoult),
            Codec.INT.lenientOptionalFieldOf("grow_ticks").forGetter(CreatureRecord::growTicks),
            Codec.BOOL.lenientOptionalFieldOf("heatproof", false).forGetter(CreatureRecord::heatproof),
            Codec.STRING.lenientOptionalFieldOf("group_owner", "").forGetter(CreatureRecord::groupOwner),
            Codec.STRING.lenientOptionalFieldOf("tribe_tool", "").forGetter(CreatureRecord::tribeTool),
            Codec.INT.lenientOptionalFieldOf("colour_variant").forGetter(CreatureRecord::colourVariant),
            COMBAT_CODEC.lenientOptionalFieldOf("combat", Combat.NONE).forGetter(CreatureRecord::combat),
            WILD_CODEC.lenientOptionalFieldOf("wild", Wild.NONE).forGetter(CreatureRecord::wild),
            BOND_CODEC.lenientOptionalFieldOf("bond").forGetter(CreatureRecord::bond),
            WORK_CODEC.lenientOptionalFieldOf("work").forGetter(CreatureRecord::work),
            NEST_CODEC.lenientOptionalFieldOf("nest", NestLife.NONE).forGetter(CreatureRecord::nest),
            PLACE_CODEC.forGetter(CreatureRecord::place)
    ).apply(i, CreatureRecord::new));

    /** The record's codec: writes {@code data_version} and upgrades older records before reading. */
    public static final Codec<CreatureRecord> CODEC = Versioned.codec(BASE, SaveFormats.CREATURE);

    /**
     * The fields the roster and journal read from a saved companion that isn't loaded, without decoding its items.
     * Read through the same chain, so it works on every version of a saved creature.
     */
    public record Summary(Optional<CompoundTag> genome, String order, String groupOwner, int downedTicks, String job,
                         long[] bondTimes, String want, String favourite, java.util.Map<String, Integer> nestDays) {}

    /** The record's part of an entity tag: the {@value #KEY} compound, or the whole tag when it is a v0 save. */
    public static Tag recordTag(CompoundTag entityTag) {
        return entityTag.contains(KEY, Tag.TAG_COMPOUND) ? entityTag.getCompound(KEY) : entityTag;
    }

    /** Reads the record from a whole entity tag, of any version. */
    public static CreatureRecord read(CompoundTag entityTag, HolderLookup.Provider registries) {
        return CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), recordTag(entityTag))
                .resultOrPartial(e -> LOG.warn("Primordia creature record: {}", e)).orElseGet(CreatureRecord::empty);
    }

    /** The roster's view of a saved creature (see {@link Summary}); null data reads as an empty one. */
    @SuppressWarnings("unchecked")
    public static Summary summary(CompoundTag entityTag) {
        Dynamic<Tag> in = new Dynamic<>(NbtOps.INSTANCE, entityTag == null ? new CompoundTag() : recordTag(entityTag));
        Dynamic<Tag> r = (Dynamic<Tag>) SaveFormats.CREATURE.upgrade(in.get(Versioned.FIELD).asInt(0), in);
        Dynamic<Tag> bond = r.get("bond").orElseEmptyMap();
        return new Summary(r.get("genome").result().map(Dynamic::getValue).filter(t -> t instanceof CompoundTag).map(t -> (CompoundTag) t),
                r.get("order").asString(""), r.get("group_owner").asString(""),
                r.get("combat").get("downed_ticks").asInt(0), r.get("work").get("job").asString(""),
                bond.get("times").asLongStream().toArray(), bond.get("want").asString(""), bond.get("favourite").asString(""),
                r.get("nest").get("days").asMap(k -> k.asString(""), v -> v.asInt(0)));
    }

    /** The rank a saved creature had, an ordinal of {@code StageGoals.Rank}. */
    @SuppressWarnings("unchecked")
    public static int rank(CompoundTag entityTag) {
        Dynamic<Tag> in = new Dynamic<>(NbtOps.INSTANCE, recordTag(entityTag));
        return ((Dynamic<Tag>) SaveFormats.CREATURE.upgrade(in.get(Versioned.FIELD).asInt(0), in)).get("combat").get("rank").asInt(0);
    }

    /** Writes the record into an entity tag under {@value #KEY}. */
    public void write(CompoundTag entityTag, HolderLookup.Provider registries) {
        CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), this)
                .resultOrPartial(e -> LOG.error("Primordia creature record didn't save whole: {}", e))
                .ifPresent(t -> entityTag.put(KEY, t));
    }

    /** What a creature with nothing saved reads as (the defaults every field falls back to). */
    public static CreatureRecord empty() {
        return new CreatureRecord(Optional.empty(), "", Optional.empty(), -1, false, Optional.empty(), false, "", "",
                Optional.empty(), Combat.NONE, Wild.NONE, Optional.empty(), Optional.empty(), NestLife.NONE, Place.NONE);
    }

    /**
     * A list that drops the entries it can't read (an item from a mod that's gone) instead of failing the whole
     * record, the way the hand-written loading skipped them one at a time.
     */
    static <A> Codec<List<A>> lenientList(Codec<A> element) {
        Codec<List<A>> strict = element.listOf();
        return new Codec<>() {
            @Override
            public <T> DataResult<Pair<List<A>, T>> decode(DynamicOps<T> ops, T input) {
                return ops.getStream(input).map(s -> Pair.of(s.flatMap(t -> element.parse(ops, t)
                        .resultOrPartial(e -> LOG.warn("Primordia creature record: skipped an entry: {}", e)).stream()).toList(), input));
            }

            @Override
            public <T> DataResult<T> encode(List<A> input, DynamicOps<T> ops, T prefix) {
                return strict.encode(input, ops, prefix);
            }
        };
    }

    // ---- version 0: the loose keys (SaveFormats.CREATURE step 0) ---------------------------------------------------

    /**
     * Gathers the loose keys of a v0 entity tag into the record's shape. Its input is the whole entity tag; only the
     * creature's own keys are taken. {@code WildSpawnVersion} (written from 0.24 on) is folded in here: a tag without
     * it was saved before the wild spawner, which {@link Wild#preSpawner} carries on.
     */
    public static <T> Dynamic<T> fromLooseKeys(Dynamic<T> in) {
        Dynamic<T> out = in.emptyMap();
        out = copy(in, "Genome", out, "genome");
        out = copy(in, "Order", out, "order");
        out = copy(in, "KeptAt", out, "kept_at");
        out = copy(in, "MoultDay", out, "moult_day");
        out = copy(in, "FedSinceMoult", out, "fed_since_moult");
        out = copy(in, "GrowTicks", out, "grow_ticks");
        out = copy(in, "Heatproof", out, "heatproof");
        out = copy(in, "PrimordiaOwner", out, "group_owner");
        out = copy(in, "TribeTool", out, "tribe_tool");
        out = copy(in, "ColourVariant", out, "colour_variant");

        Dynamic<T> combat = in.emptyMap();
        combat = copy(in, "Rank", combat, "rank");
        combat = copy(in, "AlphaPart", combat, "alpha_part");
        combat = copy(in, "DownedTicks", combat, "downed_ticks");
        combat = copy(in, "ApexGuarding", combat, "apex_guarding");
        out = out.set("combat", combat);

        Dynamic<T> wild = in.emptyMap();
        wild = copy(in, "WildSpawn", wild, "mark");
        wild = copy(in, "ImpressedBy", wild, "impressed_by");
        wild = copy(in, "HerdNest", wild, "herd_nest");
        if (in.get("WildSpawnVersion").result().isEmpty()) wild = wild.set("pre_spawner", wild.createBoolean(true));
        out = out.set("wild", wild);

        Optional<Dynamic<T>> bond = in.get("PrimordiaBond").result();
        if (bond.isPresent()) {
            Dynamic<T> b = in.emptyMap();
            b = copy(bond.get(), "Times", b, "times");
            b = copy(bond.get(), "Want", b, "want");
            b = copy(bond.get(), "Favourite", b, "favourite");
            b = copy(bond.get(), "Pouch", b, "pouch");
            out = out.set("bond", b);
        }

        if (!in.get("Job").asString("").isEmpty()) {
            Dynamic<T> w = in.emptyMap();
            w = copy(in, "Job", w, "job");
            w = copy(in, "JobPost", w, "post");
            w = copy(in, "Carried", w, "carried");
            out = out.set("work", w);
        }
        return out;
    }

    private static <T> Dynamic<T> copy(Dynamic<T> from, String key, Dynamic<T> to, String as) {
        Optional<Dynamic<T>> v = from.get(key).result();
        return v.isPresent() ? to.set(as, v.get()) : to;
    }
}
