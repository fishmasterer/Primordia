package dev.primordia.neoforge.skill;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillBook;
import dev.primordia.core.skill.Talent;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** World data {@code primordia_skills}: the {@link SkillBook}. */
public final class SkillsData extends WorldStore<SkillBook> {
    public static final String NAME = "primordia_skills";

    private static final Codec<Skill> SKILL = WorldCodecs.byId(Skill::byId, Skill::id, "skill");
    private static final Codec<Sheet.Today> TODAY = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("Day").forGetter(Sheet.Today::day),
            WorldCodecs.field(WorldCodecs.map(SKILL, Codec.INT), "Learnt", Map.of()).forGetter(Sheet.Today::learnt),
            WorldCodecs.unless(WorldCodecs.map(SKILL, Codec.INT), "Minecraft", Map.of()).forGetter(Sheet.Today::minecraft)
    ).apply(i, Sheet.Today::new));

    private static final Codec<Skill.Attribute> ATTRIBUTE = WorldCodecs.byId(Skill.Attribute::byId, Skill.Attribute::id, "attribute");
    private static final Codec<Growth> GROWTH = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(Codec.DOUBLE, "Raw", 0.0).forGetter(Growth::raw),
            WorldCodecs.field(WorldCodecs.map(ATTRIBUTE, Codec.INT), "Attributes", Map.of()).forGetter(Growth::attributes),
            WorldCodecs.field(WorldCodecs.map(SKILL, Codec.INT), "Focus", Map.of()).forGetter(Growth::focus),
            WorldCodecs.field(WorldCodecs.list(Codec.STRING), "Gifts", List.of()).forGetter(g -> g.gifts().stream().sorted().toList()),
            WorldCodecs.flag("ByHand").forGetter(Growth::byHand)
    ).apply(i, (raw, attributes, focus, gifts, byHand) -> new Growth(raw, attributes, focus, Set.copyOf(gifts), byHand)));

    /** What somebody chose, by id; one this version doesn't know is left out. */
    public static final Codec<Set<Talent>> TALENTS = WorldCodecs.list(WorldCodecs.byId(Talent::byId, Talent::id, "talent")).xmap(Set::copyOf, t -> t.stream().sorted().toList());

    /** A sheet, wherever it is kept or sent: a hero's too. */
    public static final Codec<Sheet> SHEET = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.map(SKILL, Codec.DOUBLE), "Skills", Map.of()).forGetter(Sheet::skills),
            WorldCodecs.unless(TODAY, "Today", Sheet.Today.NONE).forGetter(Sheet::today),
            WorldCodecs.unless(GROWTH, "Growth", Growth.NONE).forGetter(Sheet::growth),
            WorldCodecs.unless(TALENTS, "Talents", Set.of()).forGetter(Sheet::talents)
    ).apply(i, Sheet::new));

    private static final Codec<SkillBook> BOOK = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, SHEET, () -> SaveBackups.skipped(NAME)), "Sheets", Map.of()).forGetter(SkillBook::sheets),
            WorldCodecs.flag("Adopted").forGetter(SkillBook::adopted)
    ).apply(i, SkillBook::new));

    public static final Kind<SkillBook, SkillsData> KIND = WorldStore.kind(NAME, SaveFormats.SKILLS, BOOK, () -> SkillBook.EMPTY, SkillsData::new);
    public static final Factory<SkillsData> FACTORY = KIND.factory();

    private SkillsData(SkillBook book) {
        super(KIND, book);
    }

    /** The book as it is, and as it would be after a restart. Both for tests. */
    public static SkillBook of(MinecraftServer server) { return get(server).get(); }

    public static SkillBook again(MinecraftServer server) {
        return FACTORY.deserializer().apply(get(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess()).get();
    }

    static SkillsData get(MinecraftServer server) {
        return KIND.get(server);
    }
}
