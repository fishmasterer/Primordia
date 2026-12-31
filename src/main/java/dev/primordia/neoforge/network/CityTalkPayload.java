package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Server → client: a rival city's chief or market keeper talks (playtest 19 Dec: the chief's words were a hard-to-read
 * card, the keeper's a chat line). {@code entity} is the speaker, drawn beside its words and looking at the cursor;
 * {@code said} is its speech, {@code notes} what the player can see or do there, and {@code actions} its buttons
 * (each press goes back as a {@link CityTalkActionPayload}). {@code relation} is how its city feels about the player's
 * town, drawn as a face, and {@code feeling} the reasons shown on hover; empty when the speaker has no such feeling.
 * {@code manner} is which {@link dev.primordia.core.civ.rival.CityFront.Kind} of ruler speaks, whose bearing it has, or {@link #PLAIN}.
 */
public record CityTalkPayload(int entity, String city, Component title, Component said, List<Component> notes,
                              List<Action> actions, int relation, List<String> feeling, int manner) implements CustomPacketPayload {
    /** As many buttons as the screen has room for. */
    public static final int MAX_ACTIONS = 10;
    /** The longest an action's id may be: a word or two and a place's own id. */
    public static final int MAX_ID = 80;
    /** An action id ending in this closes the screen once pressed (starting a song you then play in the world, a goodbye). */
    public static final String CLOSES = "!";

    public static final int PLAIN = -1;

    /** A talk with somebody who isn't a city's ruler. */
    public CityTalkPayload(int entity, String city, Component title, Component said, List<Component> notes, List<Action> actions, int relation, List<String> feeling) {
        this(entity, city, title, said, notes, actions, relation, feeling, PLAIN);
    }

    /** A talk with somebody whose feelings aren't shown. */
    public CityTalkPayload(int entity, String city, Component title, Component said, List<Component> notes, List<Action> actions) {
        this(entity, city, title, said, notes, actions, 0, List.of());
    }

    public static final Type<CityTalkPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "city_talk"));

    /** A button: its id, label, hover text (why it is greyed, or what it does) and whether it can be pressed. */
    public record Action(String id, String label, String hint, boolean enabled) {}

    public static final StreamCodec<RegistryFriendlyByteBuf, CityTalkPayload> STREAM_CODEC = StreamCodec.of(CityTalkPayload::write, CityTalkPayload::read);

    private static void write(RegistryFriendlyByteBuf b, CityTalkPayload m) {
        b.writeVarInt(m.entity);
        b.writeUtf(m.city, 64);
        ComponentSerialization.STREAM_CODEC.encode(b, m.title);
        ComponentSerialization.STREAM_CODEC.encode(b, m.said);
        b.writeVarInt(Math.min(m.notes.size(), 32));
        for (int i = 0; i < Math.min(m.notes.size(), 32); i++) ComponentSerialization.STREAM_CODEC.encode(b, m.notes.get(i));
        b.writeVarInt(Math.min(m.actions.size(), MAX_ACTIONS));
        for (int i = 0; i < Math.min(m.actions.size(), MAX_ACTIONS); i++) {
            Action a = m.actions.get(i);
            b.writeUtf(a.id, MAX_ID);
            b.writeUtf(a.label, 128);
            b.writeUtf(a.hint, 512);
            b.writeBoolean(a.enabled);
        }
        b.writeVarInt(m.relation + 1_000);
        b.writeVarInt(Math.min(m.feeling.size(), 16));
        for (int i = 0; i < Math.min(m.feeling.size(), 16); i++) b.writeUtf(m.feeling.get(i), 256);
        b.writeByte(m.manner);
    }

    private static CityTalkPayload read(RegistryFriendlyByteBuf b) {
        int entity = b.readVarInt();
        String city = b.readUtf(64);
        Component title = ComponentSerialization.STREAM_CODEC.decode(b);
        Component said = ComponentSerialization.STREAM_CODEC.decode(b);
        int n = Math.min(b.readVarInt(), 32);
        List<Component> notes = new ArrayList<>();
        for (int i = 0; i < n; i++) notes.add(ComponentSerialization.STREAM_CODEC.decode(b));
        int k = Math.min(b.readVarInt(), MAX_ACTIONS);
        List<Action> actions = new ArrayList<>();
        for (int i = 0; i < k; i++) actions.add(new Action(b.readUtf(MAX_ID), b.readUtf(128), b.readUtf(512), b.readBoolean()));
        int relation = b.readVarInt() - 1_000, f = Math.min(b.readVarInt(), 16);
        List<String> feeling = new ArrayList<>();
        for (int i = 0; i < f; i++) feeling.add(b.readUtf(256));
        return new CityTalkPayload(entity, city, title, said, List.copyOf(notes), List.copyOf(actions), relation, List.copyOf(feeling), b.readByte());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
