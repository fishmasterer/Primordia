package dev.primordia.neoforge.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.BodyBuild;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.PartShape;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.UnlockRule;
import net.minecraft.core.UUIDUtil;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Mojang codecs for the core records: the on-disk/NBT/network format described in the design doc. */
public final class GenomeCodecs {
    private GenomeCodecs() {}

    public static final Codec<Vec3> VEC3 = Codec.DOUBLE.listOf().comapFlatMap(
            l -> l.size() == 3 ? DataResult.success(new Vec3(l.get(0), l.get(1), l.get(2)))
                    : DataResult.error(() -> "Expected [x, y, z], got " + l),
            v -> List.of(v.x(), v.y(), v.z()));

    /** "#RRGGBB" strings. */
    public static final Codec<Integer> HEX_COLOR = Codec.STRING.comapFlatMap(s -> {
        try {
            String h = s.startsWith("#") ? s.substring(1) : s;
            if (h.length() != 6) return DataResult.error(() -> "Colour must be #RRGGBB: " + s);
            return DataResult.success(Integer.parseInt(h, 16));
        } catch (NumberFormatException e) {
            return DataResult.error(() -> "Bad colour: " + s);
        }
    }, c -> String.format(Locale.ROOT, "#%06X", c & 0xFFFFFF));

    public static final Codec<SpineSegment> SPINE_SEGMENT = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.fieldOf("t").forGetter(SpineSegment::t),
            Codec.DOUBLE.fieldOf("radius").forGetter(SpineSegment::radius),
            Codec.DOUBLE.optionalFieldOf("pitch", 0.0).forGetter(SpineSegment::pitchDeg),
            // Optional, so older saves load with the body's overall build at every vertebra.
            Codec.DOUBLE.optionalFieldOf("depth", 1.0).forGetter(SpineSegment::depth)
    ).apply(i, SpineSegment::new));

    record Spine(List<SpineSegment> segments, double length) {}

    static final Codec<Spine> SPINE = RecordCodecBuilder.create(i -> i.group(
            SPINE_SEGMENT.listOf().fieldOf("segments").forGetter(Spine::segments),
            Codec.DOUBLE.fieldOf("length").forGetter(Spine::length)
    ).apply(i, Spine::new));

    /** Every field optional, so older saves and hand-written files load unsculpted. */
    public static final Codec<PartShape> PART_SHAPE = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.optionalFieldOf("length", 1.0).forGetter(PartShape::length),
            Codec.DOUBLE.optionalFieldOf("width", 1.0).forGetter(PartShape::width),
            Codec.DOUBLE.optionalFieldOf("bend", 0.0).forGetter(PartShape::bend),
            Codec.DOUBLE.optionalFieldOf("pitch", 0.0).forGetter(PartShape::pitch),
            Codec.DOUBLE.optionalFieldOf("yaw", 0.0).forGetter(PartShape::yaw),
            Codec.DOUBLE.optionalFieldOf("roll", 0.0).forGetter(PartShape::roll)
    ).apply(i, PartShape::new));

    public static final Codec<PartPlacement> PART_PLACEMENT = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("part").forGetter(PartPlacement::partId),
            Codec.DOUBLE.fieldOf("seg").forGetter(PartPlacement::seg),
            Codec.DOUBLE.optionalFieldOf("angle", 0.0).forGetter(PartPlacement::angleDeg),
            VEC3.optionalFieldOf("offset", Vec3.ZERO).forGetter(PartPlacement::offset),
            Codec.DOUBLE.optionalFieldOf("scale", 1.0).forGetter(PartPlacement::scale),
            Codec.BOOL.optionalFieldOf("mirror", false).forGetter(PartPlacement::mirror),
            PART_SHAPE.optionalFieldOf("shape", PartShape.DEFAULT).forGetter(PartPlacement::shape)
    ).apply(i, PartPlacement::new));

    public static final Codec<Paint> PAINT = RecordCodecBuilder.create(i -> i.group(
            HEX_COLOR.fieldOf("base").forGetter(Paint::base),
            HEX_COLOR.fieldOf("accent").forGetter(Paint::accent),
            HEX_COLOR.fieldOf("detail").forGetter(Paint::detail),
            Codec.STRING.optionalFieldOf("pattern", "solid").forGetter(Paint::pattern)
    ).apply(i, Paint::new));

    record Evolution(int generation, int dnaSpent) {}

    static final Codec<Evolution> EVOLUTION = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("generation", 1).forGetter(Evolution::generation),
            Codec.INT.optionalFieldOf("dnaSpent", 0).forGetter(Evolution::dnaSpent)
    ).apply(i, Evolution::new));

    /** Every field optional, so older saves load with the default build. */
    public static final Codec<BodyBuild> BODY_BUILD = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.optionalFieldOf("depth", 1.0).forGetter(BodyBuild::depth),
            Codec.DOUBLE.optionalFieldOf("head_wide", 1.0).forGetter(BodyBuild::headWide),
            Codec.DOUBLE.optionalFieldOf("head_tall", 1.0).forGetter(BodyBuild::headTall)
    ).apply(i, BodyBuild::new));

    public static final Codec<Genome> GENOME = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("format").forGetter(Genome::format),
            UUIDUtil.STRING_CODEC.fieldOf("id").forGetter(Genome::id),
            Codec.STRING.fieldOf("name").forGetter(Genome::name),
            UUIDUtil.STRING_CODEC.fieldOf("author").forGetter(Genome::author),
            SPINE.fieldOf("spine").forGetter(g -> new Spine(g.segments(), g.spineLength())),
            PART_PLACEMENT.listOf().fieldOf("parts").forGetter(Genome::parts),
            PAINT.optionalFieldOf("paint", Paint.DEFAULT).forGetter(Genome::paint),
            EVOLUTION.optionalFieldOf("evolution", new Evolution(1, 0)).forGetter(g -> new Evolution(g.generation(), g.dnaSpent())),
            BODY_BUILD.optionalFieldOf("build", BodyBuild.DEFAULT).forGetter(Genome::build)
    ).apply(i, (format, id, name, author, spine, parts, paint, evo, build) ->
            new Genome(format, id, name, author, spine.segments(), spine.length(), parts, paint, evo.generation(), evo.dnaSpent(), build)));

    // ---- part definitions (data/<namespace>/parts/*.json) -----------------------------------------------

    public static final Codec<Stats> STATS = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.optionalFieldOf("health", 0.0).forGetter(Stats::health),
            Codec.DOUBLE.optionalFieldOf("speed", 0.0).forGetter(Stats::speed),
            Codec.DOUBLE.optionalFieldOf("attack", 0.0).forGetter(Stats::attack),
            Codec.DOUBLE.optionalFieldOf("defence", 0.0).forGetter(Stats::defence),
            Codec.DOUBLE.optionalFieldOf("perception", 0.0).forGetter(Stats::perception),
            Codec.DOUBLE.optionalFieldOf("jump", 0.0).forGetter(Stats::jump)
    ).apply(i, Stats::new));

    /** A built-in slot ("mouth") or a datapack slot ("namespace:name"); see {@link PartSlot#byId}. */
    public static final Codec<PartSlot> SLOT = Codec.STRING.comapFlatMap(s -> PartSlot.byId(s)
            .map(DataResult::success).orElseGet(() -> DataResult.error(() -> "Unknown part slot: " + s)), PartSlot::id);

    public static final Codec<Diet> DIET = Codec.STRING.comapFlatMap(
            s -> Diet.parse(s).map(DataResult::success).orElseGet(() -> DataResult.error(() -> "Unknown diet: " + s)),
            Diet::id);

    private record UnlockJson(String type, String biomeTag, String lootTable, double chance, String mob) {}

    private static final Codec<UnlockJson> UNLOCK_JSON = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("type").forGetter(UnlockJson::type),
            Codec.STRING.optionalFieldOf("biome_tag", "").forGetter(UnlockJson::biomeTag),
            Codec.STRING.optionalFieldOf("loot_table", "").forGetter(UnlockJson::lootTable),
            Codec.DOUBLE.optionalFieldOf("chance", 0.5).forGetter(UnlockJson::chance),
            Codec.STRING.optionalFieldOf("mob", "").forGetter(UnlockJson::mob)
    ).apply(i, UnlockJson::new));

    /** {"type": "starter"}, {"type": "fossil", "biome_tag": ...} {"type": "loot", "loot_table": ..., "chance": 0.5} or {"type": "mob", "mob": "minecraft:goat"}. */
    public static final Codec<UnlockRule> UNLOCK = UNLOCK_JSON.comapFlatMap(j -> {
        var type = UnlockRule.Type.parse(j.type());
        if (type.isEmpty()) return DataResult.error(() -> "Unknown unlock type: " + j.type());
        return switch (type.get()) {
            case FOSSIL -> j.biomeTag().isEmpty() ? DataResult.error(() -> "Fossil unlock needs biome_tag")
                    : DataResult.success(new UnlockRule(UnlockRule.Type.FOSSIL, j.biomeTag(), 0));
            case LOOT -> j.lootTable().isEmpty() ? DataResult.error(() -> "Loot unlock needs loot_table")
                    : DataResult.success(new UnlockRule(UnlockRule.Type.LOOT, j.lootTable(), j.chance()));
            case MOB -> j.mob().isEmpty() ? DataResult.error(() -> "Mob unlock needs mob")
                    : DataResult.success(new UnlockRule(UnlockRule.Type.MOB, j.mob(), 0));
            case STARTER -> DataResult.success(UnlockRule.STARTER);
            case ALIEN -> DataResult.success(UnlockRule.ALIEN);
            case SPACE -> DataResult.success(UnlockRule.SPACE);
            case REFINE -> DataResult.error(() -> "Refine unlocks are made by \"tiers\", not written in a part file");
            // A part an apex carries may name the apex's biome, for the Parts page's hint.
            case NONE -> DataResult.success(j.biomeTag().isEmpty() ? UnlockRule.NONE : new UnlockRule(UnlockRule.Type.NONE, j.biomeTag(), 0));
        };
    }, r -> new UnlockJson(r.type().id(), r.type() == UnlockRule.Type.FOSSIL || r.type() == UnlockRule.Type.NONE ? r.where() : "",
            r.type() == UnlockRule.Type.LOOT ? r.where() : "", r.chance(), r.type() == UnlockRule.Type.MOB ? r.where() : ""));

    /** The JSON body of a part file. The id comes from the file path, so it is not in the JSON. */
    public record PartJson(String model, PartSlot slot, String socket, int complexity, int cost, Stats stats,
                           List<String> abilities, double reach, Diet diet, UnlockRule unlock, dev.primordia.core.part.PartDisplay display,
                           List<String> moves, String guard, int tiers, String family, List<String> chores,
                           boolean blunt, List<String> work, List<String> senses) {
        public PartJson {
            chores = chores == null ? List.of() : List.copyOf(chores);
            work = work == null ? List.of() : List.copyOf(work);
            senses = senses == null ? List.of() : List.copyOf(senses);
        }

        public PartJson(String model, PartSlot slot, String socket, int complexity, int cost, Stats stats,
                        List<String> abilities, double reach, Diet diet, UnlockRule unlock, dev.primordia.core.part.PartDisplay display,
                        List<String> moves, String guard, int tiers, String family) {
            this(model, slot, socket, complexity, cost, stats, abilities, reach, diet, unlock, display, moves, guard, tiers, family, List.of(), false, List.of(), List.of());
        }

        public PartJson(String model, PartSlot slot, String socket, int complexity, int cost, Stats stats,
                        List<String> abilities, double reach, Diet diet, UnlockRule unlock, dev.primordia.core.part.PartDisplay display,
                        List<String> moves, String guard, int tiers) {
            this(model, slot, socket, complexity, cost, stats, abilities, reach, diet, unlock, display, moves, guard, tiers, "");
        }

        public PartJson(String model, PartSlot slot, String socket, int complexity, int cost, Stats stats,
                        List<String> abilities, double reach, Diet diet, UnlockRule unlock, dev.primordia.core.part.PartDisplay display,
                        List<String> moves, String guard) {
            this(model, slot, socket, complexity, cost, stats, abilities, reach, diet, unlock, display, moves, guard, 1);
        }

        public PartDefinition toDefinition(String id) {
            return new PartDefinition(id, slot, complexity, cost, stats, Set.copyOf(abilities), reach, diet, unlock, display,
                    moves, dev.primordia.core.companion.MoveRules.Guard.parse(guard), family, blunt,
                    dev.primordia.core.work.BodyWork.Kind.parse(work), dev.primordia.core.sense.Sense.parse(senses));
        }

        /** The same file as a tier of its part: tier 1 is this file, higher tiers keep the model and socket. */
        public PartJson asTier(PartDefinition def) {
            return new PartJson(model, slot, socket, def.complexity(), def.cost(), def.stats(), List.copyOf(def.abilities()),
                    reach, diet, def.unlock(), def.display(), moves, guard, 1, family, chores, blunt, work, senses);
        }
    }

    public static final Codec<dev.primordia.core.part.PartDisplay> DISPLAY = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("type").forGetter(dev.primordia.core.part.PartDisplay::type),
            Codec.INT.optionalFieldOf("power", 1).forGetter(dev.primordia.core.part.PartDisplay::power)
    ).apply(i, dev.primordia.core.part.PartDisplay::new));

    /** How a part takes and gives blows. One entry of the part file's codec for two of its fields, since a group holds 16 at most. */
    private record Blows(String guard, boolean blunt) {
        static final com.mojang.serialization.MapCodec<Blows> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.optionalFieldOf("guard", "none").forGetter(Blows::guard),
                Codec.BOOL.optionalFieldOf("blunt", false).forGetter(Blows::blunt)
        ).apply(i, Blows::new));
    }

    /** What a part is good for beside a fight. One entry of the part file's codec for three of its fields, as {@link Blows} is. */
    private record Uses(List<String> chores, List<String> work, List<String> senses) {
        static final com.mojang.serialization.MapCodec<Uses> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                // Chores at vanilla blocks this part lets a Nest's resident do (core/nest/Tending): "kindle" or "water".
                Codec.STRING.listOf().optionalFieldOf("chores", List.of()).forGetter(Uses::chores),
                // What a player breaks with it and no tool (core/work/BodyWork): "earth", "wood", "plants" or "stone".
                Codec.STRING.listOf().optionalFieldOf("work", List.of()).forGetter(Uses::work),
                // What a scout goes by with it (core/sense/Sense): "eyes", "nose", "ears" or "heat".
                Codec.STRING.listOf().optionalFieldOf("senses", List.of()).forGetter(Uses::senses)
        ).apply(i, Uses::new));
    }

    public static final Codec<PartJson> PART_JSON = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("model").forGetter(PartJson::model),
            SLOT.fieldOf("slot").forGetter(PartJson::slot),
            Codec.STRING.optionalFieldOf("socket", "side").forGetter(PartJson::socket),
            Codec.INT.fieldOf("complexity").forGetter(PartJson::complexity),
            Codec.INT.fieldOf("cost").forGetter(PartJson::cost),
            STATS.optionalFieldOf("stats", Stats.ZERO).forGetter(PartJson::stats),
            Codec.STRING.listOf().optionalFieldOf("abilities", List.of()).forGetter(PartJson::abilities),
            Codec.DOUBLE.optionalFieldOf("reach", 0.5).forGetter(PartJson::reach),
            DIET.optionalFieldOf("diet", Diet.NONE).forGetter(PartJson::diet),
            UNLOCK.optionalFieldOf("unlock", UnlockRule.NONE).forGetter(PartJson::unlock),
            DISPLAY.optionalFieldOf("display", dev.primordia.core.part.PartDisplay.NONE).forGetter(PartJson::display),
            Codec.STRING.listOf().optionalFieldOf("moves", List.of()).forGetter(PartJson::moves),
            Blows.CODEC.forGetter(p -> new Blows(p.guard(), p.blunt())),
            Codec.intRange(1, dev.primordia.core.part.PartTiers.FOUND_MAX).optionalFieldOf("tiers", 1).forGetter(PartJson::tiers),
            Codec.STRING.optionalFieldOf("family", "").forGetter(PartJson::family),
            Uses.CODEC.forGetter(p -> new Uses(p.chores(), p.work(), p.senses()))
    ).apply(i, (model, slot, socket, complexity, cost, stats, abilities, reach, diet, unlock, display, moves, blows, tiers, family, uses) ->
            new PartJson(model, slot, socket, complexity, cost, stats, abilities, reach, diet, unlock, display, moves, blows.guard(), tiers, family,
                    uses.chores(), blows.blunt(), uses.work(), uses.senses())));
}
