package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Server → client: the op Test menu ({@code /primordia test}), built in {@code debug.TestMenu}. Every button only runs
 * its command as the player, so the server's permission check on commands is the one gate. {@code refresh} updates a
 * menu that is still open and never opens one.
 */
public record TestMenuPayload(boolean refresh, List<Tab> tabs) implements CustomPacketPayload {
    /** How a button behaves: it closes the menu, keeps it open, asks twice, or only types its command into the chat box. */
    public enum Kind { CLOSE, STAY, CONFIRM, TYPE }

    /** One button. {@code command} has no slash; {@code on} lights it. */
    public record Button(String label, String command, String tip, Kind kind, boolean on) {
        static final StreamCodec<RegistryFriendlyByteBuf, Button> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Button::label, ByteBufCodecs.STRING_UTF8, Button::command, ByteBufCodecs.STRING_UTF8, Button::tip,
                ByteBufCodecs.idMapper(i -> Kind.values()[Math.floorMod(i, Kind.values().length)], Kind::ordinal), Button::kind,
                ByteBufCodecs.BOOL, Button::on, Button::new);
    }

    public record Section(String title, List<Button> buttons) {
        static final StreamCodec<RegistryFriendlyByteBuf, Section> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Section::title, Button.CODEC.apply(ByteBufCodecs.list(64)), Section::buttons, Section::new);
    }

    public record Tab(String title, List<Section> sections) {
        static final StreamCodec<RegistryFriendlyByteBuf, Tab> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Tab::title, Section.CODEC.apply(ByteBufCodecs.list(16)), Tab::sections, Tab::new);
    }

    public static final Type<TestMenuPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "test_menu"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TestMenuPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, TestMenuPayload::refresh, Tab.CODEC.apply(ByteBufCodecs.list(16)), TestMenuPayload::tabs, TestMenuPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
