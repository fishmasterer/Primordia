package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.skill.SkillsData;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.UUID;

/**
 * Server to client: the skill page of a player and their heroes (docs/skills.md).
 *
 * @param stage  the furthest stage the player has come to, which is where the page is set
 * @param people the player first
 */
public record SkillPagePayload(String stage, List<Person> people) implements CustomPacketPayload {
    /**
     * @param open  the skills they can learn, which are those shown
     * @param lacks those of them that their body has no part for
     */
    public record Person(UUID id, String name, Genome body, Sheet sheet, List<Skill> open, List<Skill> lacks) {}

    public static final Type<SkillPagePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "skill_page"));
    private static final StreamCodec<ByteBuf, Genome> BODY = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME);
    private static final StreamCodec<ByteBuf, Sheet> SHEET = ByteBufCodecs.fromCodec(SkillsData.SHEET);
    public static final StreamCodec<FriendlyByteBuf, SkillPagePayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeUtf(m.stage);
        b.writeCollection(m.people, (o, p) -> {
            o.writeUUID(p.id);
            o.writeUtf(p.name);
            BODY.encode(o, p.body);
            SHEET.encode(o, p.sheet);
            o.writeCollection(p.open, FriendlyByteBuf::writeEnum);
            o.writeCollection(p.lacks, FriendlyByteBuf::writeEnum);
        });
    }, b -> new SkillPagePayload(b.readUtf(), b.readList(o -> new Person(o.readUUID(), o.readUtf(), BODY.decode(o), SHEET.decode(o), skills(o), skills(o)))));

    private static List<Skill> skills(FriendlyByteBuf b) { return b.readList(o -> o.readEnum(Skill.class)); }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
