package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.hero.HeroDesk;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** Client to server: what a player wants with a hero. {@code perk} is the one they choose or the duty they give, or "". The server checks it all again. */
public record HeroActionPayload(Action action, UUID id, String perk) implements CustomPacketPayload {
    /**
     * Ask for a page, or for the one who waits at the Playhouse of the city the player hires in; then what the page's buttons do. {@code DUTIES} asks what a hero could do,
     * {@code GOVERNORS} who could govern the place {@code id}, {@code FIEFS} which member could be given it, {@code SEND} who could go to the city {@code id} and what for, and {@code DUTY} gives one of what was offered.
     * {@code SKILLS} asks for the skill page of the player and all their heroes. On it, for either, {@code FOCUS} and {@code ATTRIBUTE} place a point in the one {@code perk}
     * names, {@code TALENT} takes one, and {@code POINTS} hands the placing of a hero's to the player or back.
     * {@code PROMISE} and {@code REFUSE} answer what a hero had to say of the town's deeds.
     */
    public enum Action { ASK, PLAYHOUSE, NAME, RAISE, HIRE, DISMISS, PERK, DUTIES, GOVERNORS, DUTY, FIEFS, SKILLS, FOCUS, ATTRIBUTE, POINTS, TALENT, PROMISE, REFUSE, SEND }

    /** The longest {@code perk}. */
    static final int TEXT = 64;

    /** For {@code PLAYHOUSE} and {@code HIRE}, where the server knows whom it is about. */
    public static final UUID NOBODY = new UUID(0, 0);

    public static final Type<HeroActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "hero_action"));
    public static final StreamCodec<FriendlyByteBuf, HeroActionPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeEnum(m.action);
        b.writeUUID(m.id);
        b.writeUtf(m.perk, TEXT);
    }, b -> new HeroActionPayload(b.readEnum(Action.class), b.readUUID(), b.readUtf(TEXT)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(HeroActionPayload m, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) HeroDesk.act(p, m);
        });
    }
}
