package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.tribe.KinStory;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.skill.SkillsData;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server to client: the page of one hero, or of somebody who could become one (docs/heroes.md).
 *
 * @param id     the creature, or the city for somebody who waits at its Playhouse
 * @param kin    whether they are the player's own kin
 * @param about  what can be decided about them
 * @param why    what stops it, a key under {@code hero.stop}, or for somebody for hire under {@code hero.hire.stop}, or ""
 * @param body   what they look like, if that is known where they are
 * @param colour the town's colour
 * @param task   what they do or where they are, a key under {@code hero.task}, and {@code place} where, and {@code hours} until they are well again
 * @param pay    what they are paid a day, and {@code price} what hiring them costs
 * @param knows  what they have learnt and chosen, and {@code fights} which of the three ways of fighting is theirs
 * @param outfit what they wear, from head to feet
 * @param story  the deeds told of them
 * @param offer  for somebody for hire, what hiring them comes with; {@code place} is then the city
 * @param heart  what they care for and how they feel
 */
public record HeroPayload(UUID id, String name, boolean kin, About about, String why, Optional<Genome> body, int colour, String task, String place, int hours, int pay, int price,
                          Sheet knows, Skill fights, List<ItemStack> outfit, List<KinStory.Deed> story, Optional<Offer> offer,
                          Heart heart) implements CustomPacketPayload {
    /** A hero of the player's; a companion they can make one, kin they can raise, or somebody for hire. */
    public enum About { HERO, NAME, RAISE, HIRE }

    /**
     * @param days   how many days they still wait there
     * @param fund   what the player's town has to pay them with
     * @param stored whether the player's pack is full, so that they go to Storage
     */
    public record Offer(int days, int fund, boolean stored) {}

    /**
     * @param temper   what they care for, by {@link dev.primordia.core.civ.hero.HeroHeart.Temper#id}, or "" where there is nothing to say of it
     * @param feels    how they feel about following the player, -100 to 100
     * @param says     the deed they speak up about and wait for an answer to, or ""
     * @param believes whether they would believe a promise
     */
    public record Heart(String temper, int feels, String says, boolean believes) {
        public static final Heart NONE = new Heart("", 0, "", false);
    }

    public static final Type<HeroPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "hero"));
    private static final StreamCodec<ByteBuf, Genome> BODY = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME);
    private static final StreamCodec<ByteBuf, Sheet> SHEET = ByteBufCodecs.fromCodec(SkillsData.SHEET);
    public static final StreamCodec<RegistryFriendlyByteBuf, HeroPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeUUID(m.id);
        b.writeUtf(m.name);
        b.writeBoolean(m.kin);
        b.writeEnum(m.about);
        b.writeUtf(m.why);
        b.writeOptional(m.body, BODY);
        b.writeInt(m.colour);
        b.writeUtf(m.task);
        b.writeUtf(m.place);
        b.writeVarInt(m.hours);
        b.writeVarInt(m.pay);
        b.writeVarInt(m.price);
        SHEET.encode(b, m.knows);
        b.writeEnum(m.fights);
        ItemStack.OPTIONAL_LIST_STREAM_CODEC.encode(b, m.outfit);
        b.writeCollection(m.story, (o, d) -> KinPagePayload.write(o, d));
        b.writeOptional(m.offer, (o, x) -> {
            o.writeVarInt(x.days);
            o.writeVarInt(x.fund);
            o.writeBoolean(x.stored);
        });
        b.writeUtf(m.heart.temper);
        b.writeVarInt(m.heart.feels);
        b.writeUtf(m.heart.says);
        b.writeBoolean(m.heart.believes);
    }, b -> new HeroPayload(b.readUUID(), b.readUtf(), b.readBoolean(), b.readEnum(About.class), b.readUtf(), b.readOptional(BODY), b.readInt(), b.readUtf(), b.readUtf(), b.readVarInt(),
            b.readVarInt(), b.readVarInt(), SHEET.decode(b), b.readEnum(Skill.class), ItemStack.OPTIONAL_LIST_STREAM_CODEC.decode(b), b.readList(o -> KinPagePayload.deed(o)), b.readOptional(o -> new Offer(o.readVarInt(), o.readVarInt(), o.readBoolean())),
            new Heart(b.readUtf(), b.readVarInt(), b.readUtf(), b.readBoolean())));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
