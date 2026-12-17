package dev.primordia.neoforge.remains;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.remains.Keepsakes;
import dev.primordia.core.remains.RemainsRules;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.util.Notify;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * A Keepsake (creature loot, step 2): a named piece of one creature, "Tail club of a Thornback". It remembers its
 * part, species, day and stamp (Taken, Given or Found). Its icon is its part's family. Use it to add it to your
 * journal's body outline for that species (pieces you are given are added already).
 */
public class KeepsakeItem extends Item {
    /** What a Keepsake remembers. {@code part} is the base part id, {@code species} the species id. */
    public record Data(String part, String species, String speciesName, long day, String stamp) {
        public static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("part").forGetter(Data::part),
                Codec.STRING.optionalFieldOf("species", "").forGetter(Data::species),
                Codec.STRING.optionalFieldOf("species_name", "").forGetter(Data::speciesName),
                Codec.LONG.optionalFieldOf("day", 0L).forGetter(Data::day),
                Codec.STRING.optionalFieldOf("stamp", "taken").forGetter(Data::stamp)
        ).apply(i, Data::new));
        public static final StreamCodec<ByteBuf, Data> STREAM = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Data::part, ByteBufCodecs.STRING_UTF8, Data::species,
                ByteBufCodecs.STRING_UTF8, Data::speciesName, ByteBufCodecs.VAR_LONG, Data::day,
                ByteBufCodecs.STRING_UTF8, Data::stamp, Data::new);

        public Keepsakes.Stamp parsedStamp() {
            return Keepsakes.Stamp.parse(stamp).orElse(Keepsakes.Stamp.FOUND);
        }

        /** The part's loot family, from the loaded part (the slot's if the part is gone). */
        public RemainsRules.Family family() {
            return PartDataLoader.INSTANCE.get(part).map(RemainsRules::familyOf).orElse(RemainsRules.Family.HIDE);
        }
    }

    public KeepsakeItem(Properties props) {
        super(props);
    }

    public static ItemStack of(Data data) {
        ItemStack s = new ItemStack(Remains.KEEPSAKE.get());
        s.set(Remains.KEEPSAKE_DATA.get(), data);
        return s;
    }

    public static Data data(ItemStack stack) {
        return stack.get(Remains.KEEPSAKE_DATA.get());
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Data d = data(stack);
        if (d == null || d.species().isEmpty()) return InteractionResultHolder.pass(stack);
        if (player instanceof ServerPlayer sp) {
            if (KeepsakeGrants.record(sp, d, null))
                sp.displayClientMessage(Notify.text("remains.keepsake.recorded", Keepsakes.title(Progression.prettyPart(d.part()), d.speciesName())), true);
            else sp.displayClientMessage(Notify.text("remains.keepsake.already"), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        Data d = data(stack);
        if (d == null) return;
        lines.add(Notify.text("remains.keepsake.stamp", d.parsedStamp().title, d.day() + 1).withStyle(ChatFormatting.GOLD));
        lines.add(Notify.text("remains.keepsake.family", d.family().title).withStyle(ChatFormatting.GRAY));
        lines.add(Notify.text("remains.keepsake.use").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public Component getName(ItemStack stack) {
        Data d = data(stack);
        return d == null ? super.getName(stack) : Component.literal(Keepsakes.title(Progression.prettyPart(d.part()), d.speciesName()));
    }
}
