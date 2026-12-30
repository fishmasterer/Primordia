package dev.primordia.neoforge.network;

import dev.primordia.core.tribe.KinStory;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.UUID;

/**
 * Server to client: the page of one of a tribe's own (docs/kin-look.md).
 *
 * @param entity  its body in the world the player is in, or -1 when it is away
 * @param kin     hatched by the tribe, and not a companion
 * @param pinned whether it was given its job by hand, and is never moved to another
 * @param task    what it is doing, or {@code reason} why it can't
 * @param marks   its marks of skill at the job it has, 0 to 3, and {@code days} until the next, 0 when there is none to come
 * @param knack   the job it was born good at, or has learnt
 * @param story   its deeds, oldest first
 * @param jobs    the jobs it can be given now
 * @param canPack whether it can go to the player's pack: companions only, kin live at the camp
 * @param canHero whether it can be made a hero now
 * @param canGrow whether its bond has earned it a part that is still to be picked
 * @param before  who comes before it on the tribe's list, and {@code after} it
 */
public record KinPagePayload(UUID id, int entity, String name, boolean kin, String job, boolean pinned, String task, String reason, float health, float maxHealth, int marks, int days,
                             String knack, List<KinStory.Deed> story, List<String> jobs, boolean canPack, boolean canHero, boolean canGrow, UUID before, UUID after) implements CustomPacketPayload {
    public static final Type<KinPagePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "kin_page"));
    public static final StreamCodec<FriendlyByteBuf, KinPagePayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeUUID(m.id);
        b.writeVarInt(m.entity + 1);
        b.writeUtf(m.name);
        b.writeBoolean(m.kin);
        b.writeUtf(m.job);
        b.writeBoolean(m.pinned);
        b.writeUtf(m.task);
        b.writeUtf(m.reason);
        b.writeFloat(m.health);
        b.writeFloat(m.maxHealth);
        b.writeVarInt(m.marks);
        b.writeVarInt(m.days);
        b.writeUtf(m.knack);
        b.writeCollection(m.story, KinPagePayload::write);
        b.writeCollection(m.jobs, FriendlyByteBuf::writeUtf);
        b.writeBoolean(m.canPack);
        b.writeBoolean(m.canHero);
        b.writeBoolean(m.canGrow);
        b.writeUUID(m.before);
        b.writeUUID(m.after);
    }, b -> new KinPagePayload(b.readUUID(), b.readVarInt() - 1, b.readUtf(), b.readBoolean(), b.readUtf(), b.readBoolean(), b.readUtf(), b.readUtf(), b.readFloat(), b.readFloat(),
            b.readVarInt(), b.readVarInt(), b.readUtf(), b.readList(KinPagePayload::deed),
            b.readList(FriendlyByteBuf::readUtf), b.readBoolean(), b.readBoolean(), b.readBoolean(), b.readUUID(), b.readUUID()));

    static void write(FriendlyByteBuf b, KinStory.Deed d) {
        b.writeEnum(d.kind());
        b.writeUtf(d.about());
        b.writeVarLong(d.day());
    }

    static KinStory.Deed deed(FriendlyByteBuf b) { return new KinStory.Deed(b.readEnum(KinStory.Kind.class), b.readUtf(), b.readVarLong()); }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
