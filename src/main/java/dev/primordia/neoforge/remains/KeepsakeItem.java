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
    public record Data(String part, String species, String speciesName, long day, String stamp, String rank) {
        public Data {
            if (rank == null || rank.isEmpty()) rank = "ordinary";
        }

        public Data(String part, String species, String speciesName, long day, String stamp) {
            this(part, species, speciesName, day, stamp, "ordinary");
        }

        public static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("part").forGetter(Data::part),
                Codec.STRING.optionalFieldOf("species", "").forGetter(Data::species),
                Codec.STRING.optionalFieldOf("species_name", "").forGetter(Data::speciesName),
                Codec.LONG.optionalFieldOf("day", 0L).forGetter(Data::day),
                Codec.STRING.optionalFieldOf("stamp", "taken").forGetter(Data::stamp),
                Codec.STRING.optionalFieldOf("rank", "ordinary").forGetter(Data::rank)
        ).apply(i, Data::new));
        public static final StreamCodec<ByteBuf, Data> STREAM = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Data::part, ByteBufCodecs.STRING_UTF8, Data::species,
                ByteBufCodecs.STRING_UTF8, Data::speciesName, ByteBufCodecs.VAR_LONG, Data::day,
                ByteBufCodecs.STRING_UTF8, Data::stamp, ByteBufCodecs.STRING_UTF8, Data::rank, Data::new);

        /** The rank of the creature it came from: rarer creatures, worth more in towns (step 4). */
        public RemainsRules.Rank parsedRank() {
            for (RemainsRules.Rank r : RemainsRules.Rank.values()) if (r.name().equalsIgnoreCase(rank)) return r;
            return RemainsRules.Rank.ORDINARY;
        }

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
        if (d.family() == RemainsRules.Family.HORN) {
            // A Horn Keepsake carries its species' call (step 3): blow it and that species is easier to impress.
            if (player instanceof ServerPlayer sp) {
                KeepsakeGrants.record(sp, d, null);
                blow(sp, d);
            }
            player.getCooldowns().addCooldown(this, dev.primordia.core.remains.KeepsakeUses.CALL_COOLDOWN);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        if (player instanceof ServerPlayer sp) {
            if (KeepsakeGrants.record(sp, d, null))
                sp.displayClientMessage(Notify.text("remains.keepsake.recorded", Keepsakes.title(Progression.prettyPart(d.part()), d.speciesName())), true);
            else sp.displayClientMessage(Notify.text("remains.keepsake.already"), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Players who blew a species' call, and until which game tick that species is receptive to them. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, java.util.Map<String, Long>>> CALLED = dev.primordia.neoforge.util.ServerScoped.of(() -> new java.util.concurrent.ConcurrentHashMap<>()); // memory-only: a call's short window

    static void blow(ServerPlayer p, Data d) {
        var level = p.serverLevel();
        var near = level.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class,
                p.getBoundingBox().inflate(dev.primordia.core.remains.KeepsakeUses.CALL_RANGE),
                c -> c.isAlive() && d.species().equals(dev.primordia.neoforge.social.Social.species(c)));
        var design = dev.primordia.neoforge.species.SpeciesRegistry.get(p.server).find(d.species()).map(dev.primordia.core.species.Species::body)
                .or(() -> near.stream().findFirst().flatMap(dev.primordia.neoforge.entity.CreatureEntity::genome));
        if (design.isPresent()) dev.primordia.neoforge.voice.Voices.sayAs(p, design.get(), dev.primordia.core.voice.Voice.Utterance.CALL);
        else level.playSound(null, p.blockPosition(), net.minecraft.sounds.SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(0).value(), net.minecraft.sounds.SoundSource.PLAYERS, 2.0f, 1.0f);
        CALLED.get().computeIfAbsent(p.getUUID(), k -> new java.util.concurrent.ConcurrentHashMap<>())
                .put(d.species(), level.getGameTime() + dev.primordia.core.remains.KeepsakeUses.CALL_TICKS);
        for (var c : near) if (!c.isTame()) c.getLookControl().setLookAt(p);
        p.displayClientMessage(Notify.text("remains.keepsake.call", d.speciesName(), near.size()), true);
    }

    /** Rapport an Impress starts with for a species this player called with its own horn in the last minute. */
    public static int callRapport(ServerPlayer p, String species) {
        var mine = CALLED.get().get(p.getUUID());
        Long until = mine == null ? null : mine.get(species);
        return until != null && until >= p.serverLevel().getGameTime() ? dev.primordia.core.remains.KeepsakeUses.CALL_RAPPORT : 0;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        Data d = data(stack);
        if (d == null) return;
        var tip = dev.primordia.neoforge.util.Tooltips.into(lines)
                .headline(d.day() >= 0 ? Notify.text("remains.keepsake.stamp", d.parsedStamp().title, d.day() + 1)
                        : Notify.text("remains.keepsake.stamp_only", d.parsedStamp().title))
                .summary(Notify.text("remains.keepsake.family", d.family().title))
                .summary(Notify.text(d.family() == RemainsRules.Family.HORN ? "remains.keepsake.use_horn" : "remains.keepsake.use"));
        boolean fin = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(d.part())
                .map(def -> def.slot().is(dev.primordia.core.part.PartSlot.FIN)).orElse(false);
        tip.more(Notify.text("remains.keepsake.uses"));
        for (String u : dev.primordia.core.remains.KeepsakeUses.usesFor(d.family(), fin, d.parsedStamp(), d.parsedRank()))
            tip.moreItem(Component.literal(u.replace("[money]", Component.translatable("primordia.ui.money.name").getString())));
        tip.done();
    }

    @Override
    public Component getName(ItemStack stack) {
        Data d = data(stack);
        return d == null ? super.getName(stack) : Component.literal(Keepsakes.title(Progression.prettyPart(d.part()), d.speciesName()));
    }
}
