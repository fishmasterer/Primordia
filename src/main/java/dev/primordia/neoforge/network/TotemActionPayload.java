package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.tribe.Tribes;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client → server from the Totem screens: one action at the Totem at {@code pos}, with {@code text} for a name. The
 * server checks range, the tribe and who may do it.
 */
public record TotemActionPayload(BlockPos pos, int action, String text) implements CustomPacketPayload {
    public static final int FOUND = 0, HATCH = 1, RENAME = 2, STORES = 3, ABILITY = 4, DISBAND = 5, ROLE = 6, CANCEL_HUT = 8;
    // 9 was the DNA upgrades for kin, which bodies for jobs took the place of.
    /**
     * Job system (redesign step 3): {@code AUTO} "on"/"off"; {@code UNLOCK_JOB} the job id (hands its count back to Auto);
     * {@code PIN} "member-uuid|job" (an empty job unpins); {@code MOVE_JOB} "job|-1" or "job|1" (up or down the order).
     */
    public static final int AUTO = 10, UNLOCK_JOB = 11, PIN = 12, MOVE_JOB = 13;
    /** The Nest tab: the Nest screen of the camp the Totem stands on. */
    public static final int NEST = 14;
    /** Take a meal out of the tribe's store (the Tribe tab's button). */
    public static final int TAKE_MEAL = 15;
    /** The Creatures and Nests tabs of the camp the Totem stands on. */
    public static final int CREATURES = 16, NESTS = 17;
    /** A town's crews: {@code LEAD} "group|member-uuid" (nobody after the bar takes the leader away); {@code LET_CHOOSE} lets go of every number the player set. */
    public static final int LEAD = 19, LET_CHOOSE = 20;
    /** Calls some of a town's people to the player: a job, for its whole crew, a member's uuid, or "home:plot" for a whole House. */
    public static final int CALL = 21;
    /** {@code HOME} "member-uuid|plot" moves a citizen into a House with room; {@code FIND} makes a member or a House's people glow. */
    public static final int HOME = 22, FIND = 23;
    /** {@code HOME} with "home:plot|plot" moves a whole House, and swaps the two if both are lived in. */
    /** {@code GOAL} sets today's goal for a crew, by its job; {@code SPECIALTY} gives a crew that met its goals one, by its id. */
    public static final int GOAL = 25, SPECIALTY = 26;
    /** The chief enters the championship that is open. */
    public static final int CONTEST = 27;
    /** Stakes a hut from the Huts page, with no Hut Stake in hand: "hut#style#turns#x#y#z". */
    public static final int BUILD_HUT = 29;
    /** The chief packs up the camp to move it (Camp page, second press). */
    public static final int MOVE_CAMP = 30;
    /** Which weapon a job takes from the Armoury: "job|weapon". */
    public static final int WEAPON = 28;
    /** The chief's answer whether kin may level the camp: "yes" or "no". */
    public static final int LEVEL_CAMP = 31;
    /** Tribe names are short, like a player name with room for "Tribe". */
    public static final int MAX_NAME = 32;
    /** Other text (a squad's id and a member's) can be longer than a name. */
    public static final int MAX_TEXT = 96;
    public static final Type<TotemActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "totem_action"));
    public static final StreamCodec<ByteBuf, TotemActionPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, TotemActionPayload::pos,
            ByteBufCodecs.VAR_INT, TotemActionPayload::action,
            ByteBufCodecs.stringUtf8(MAX_TEXT), TotemActionPayload::text,
            TotemActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(TotemActionPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) Tribes.action(p, msg.pos(), msg.action(), msg.text());
        });
    }
}
