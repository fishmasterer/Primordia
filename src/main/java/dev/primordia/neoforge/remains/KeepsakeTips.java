package dev.primordia.neoforge.remains;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.remains.KeepsakeUses;
import dev.primordia.core.remains.KeepsakeUses.Gear;
import dev.primordia.core.remains.Keepsakes;
import dev.primordia.core.remains.RemainsRules.Family;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.progress.Progression;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Optional;

/**
 * Keepsake tips (creature loot, step 3): at a smithing table, a Keepsake (template slot), a vanilla tool or piece of
 * gear (base) and a string (addition) make the gear "tipped" with that piece. The tip shows on the item (a glint and
 * a tooltip line) and adds one small effect from its family (see {@link KeepsakeUses}).
 */
public final class KeepsakeTips {
    private KeepsakeTips() {}

    /** What a tipped item carries. {@code family} is a {@link Family} id; {@code fin} marks a fin's piece. */
    public record Tip(String part, String species, String speciesName, String family, boolean fin) {
        public static final Codec<Tip> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("part").forGetter(Tip::part),
                Codec.STRING.optionalFieldOf("species", "").forGetter(Tip::species),
                Codec.STRING.optionalFieldOf("species_name", "").forGetter(Tip::speciesName),
                Codec.STRING.fieldOf("family").forGetter(Tip::family),
                Codec.BOOL.optionalFieldOf("fin", false).forGetter(Tip::fin)
        ).apply(i, Tip::new));
        public static final StreamCodec<ByteBuf, Tip> STREAM = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Tip::part, ByteBufCodecs.STRING_UTF8, Tip::species,
                ByteBufCodecs.STRING_UTF8, Tip::speciesName, ByteBufCodecs.STRING_UTF8, Tip::family,
                ByteBufCodecs.BOOL, Tip::fin, Tip::new);

        public Optional<Family> parsedFamily() { return Family.parse(family); }

        public boolean is(Family f) { return parsedFamily().orElse(null) == f; }
    }

    /** The kind of gear a stack is, if a Keepsake can tip it. */
    public static Optional<Gear> gear(ItemStack s) {
        if (s.isEmpty()) return Optional.empty();
        if (s.is(Items.TRIDENT)) return Optional.of(Gear.TRIDENT);
        if (s.is(Items.BOW)) return Optional.of(Gear.BOW);
        if (s.is(Items.CROSSBOW)) return Optional.of(Gear.CROSSBOW);
        if (s.getItem() instanceof ShieldItem) return Optional.of(Gear.SHIELD);
        if (s.is(ItemTags.SWORDS)) return Optional.of(Gear.SWORD);
        if (s.is(ItemTags.AXES)) return Optional.of(Gear.AXE);
        if (s.is(ItemTags.PICKAXES)) return Optional.of(Gear.PICKAXE);
        if (s.is(ItemTags.SHOVELS)) return Optional.of(Gear.SHOVEL);
        if (s.is(ItemTags.HOES)) return Optional.of(Gear.HOE);
        if (s.is(ItemTags.CHEST_ARMOR)) return Optional.of(Gear.CHESTPLATE);
        if (s.is(ItemTags.FOOT_ARMOR)) return Optional.of(Gear.BOOTS);
        return Optional.empty();
    }

    public static Tip tip(ItemStack s) {
        return s.isEmpty() ? null : s.get(Remains.TIP.get());
    }

    /** The tipped copy of {@code base}, or empty if this Keepsake can't tip it (or it is tipped already). */
    public static ItemStack tipped(ItemStack keepsake, ItemStack base) {
        var d = KeepsakeItem.data(keepsake);
        var g = gear(base);
        if (d == null || g.isEmpty() || tip(base) != null || !KeepsakeUses.tips(d.family(), g.get())) return ItemStack.EMPTY;
        boolean fin = PartDataLoader.INSTANCE.get(d.part()).map(def -> def.slot().is(PartSlot.FIN)).orElse(false);
        ItemStack out = base.copyWithCount(1);
        out.set(Remains.TIP.get(), new Tip(d.part(), d.species(), d.speciesName(), d.family().id(), fin));
        out.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return out;
    }

    // ---- the smithing recipe ------------------------------------------------------------------------------

    public static final class Recipe implements SmithingRecipe {
        @Override public boolean isTemplateIngredient(ItemStack s) { return s.getItem() instanceof KeepsakeItem; }
        @Override public boolean isBaseIngredient(ItemStack s) { return gear(s).isPresent() && tip(s) == null; }
        @Override public boolean isAdditionIngredient(ItemStack s) { return s.is(Items.STRING); }

        @Override
        public boolean matches(SmithingRecipeInput in, Level level) {
            return in.addition().is(Items.STRING) && !tipped(in.template(), in.base()).isEmpty();
        }

        @Override
        public ItemStack assemble(SmithingRecipeInput in, HolderLookup.Provider registries) {
            return tipped(in.template(), in.base());
        }

        @Override
        public ItemStack getResultItem(HolderLookup.Provider registries) { return new ItemStack(Items.IRON_SWORD); }

        @Override
        public RecipeSerializer<?> getSerializer() { return Remains.TIP_RECIPE.get(); }
    }

    public static final Recipe INSTANCE = new Recipe();
    public static final RecipeSerializer<Recipe> SERIALIZER = new RecipeSerializer<>() {
        private final MapCodec<Recipe> codec = MapCodec.unit(INSTANCE);
        private final StreamCodec<RegistryFriendlyByteBuf, Recipe> stream = StreamCodec.unit(INSTANCE);
        @Override public MapCodec<Recipe> codec() { return codec; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, Recipe> streamCodec() { return stream; }
    };

    // ---- the effects --------------------------------------------------------------------------------------

    public static void register() {
        NeoForge.EVENT_BUS.addListener(KeepsakeTips::hit);
        NeoForge.EVENT_BUS.addListener(KeepsakeTips::breakSpeed);
        NeoForge.EVENT_BUS.addListener(KeepsakeTips::knockback);
        NeoForge.EVENT_BUS.addListener(KeepsakeTips::fall);
        NeoForge.EVENT_BUS.addListener(KeepsakeTips::attributes);
        NeoForge.EVENT_BUS.addListener(KeepsakeTips::tooltip);
    }

    private static void hit(LivingIncomingDamageEvent e) {
        if (!(e.getSource().getEntity() instanceof Player p) || e.getEntity().level().isClientSide) return;
        LivingEntity target = e.getEntity();
        if (e.getSource().getDirectEntity() == p) {
            Tip t = tip(p.getMainHandItem());
            if (t == null) return;
            if (t.is(Family.FANG)) target.addEffect(new MobEffectInstance(MobEffects.POISON, KeepsakeUses.BLEED_TICKS, 0), p);
            else if (t.is(Family.GLAND)) target.addEffect(new MobEffectInstance(MobEffects.GLOWING, KeepsakeUses.GLOW_TICKS, 0), p);
            else if (t.is(Family.HORN)) target.knockback(KeepsakeUses.HORN_KNOCKBACK, p.getX() - target.getX(), p.getZ() - target.getZ());
        } else if (e.getSource().getDirectEntity() instanceof AbstractArrow) {
            Tip t = tip(p.getMainHandItem());
            if (t == null || !gear(p.getMainHandItem()).map(g -> g == Gear.BOW || g == Gear.CROSSBOW).orElse(false)) t = tip(p.getOffhandItem());
            if (t != null && t.is(Family.QUILL)) target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, KeepsakeUses.SLOW_TICKS, 1), p);
        }
    }

    private static void breakSpeed(PlayerEvent.BreakSpeed e) {
        Tip t = tip(e.getEntity().getMainHandItem());
        if (t == null || !t.is(Family.CLAW)) return;
        var state = e.getState();
        if (state.is(BlockTags.LEAVES) || state.is(BlockTags.CROPS)) e.setNewSpeed(e.getNewSpeed() * KeepsakeUses.CLAW_SPEED);
    }

    private static void knockback(LivingKnockBackEvent e) {
        if (!(e.getEntity() instanceof Player p) || !p.isBlocking()) return;
        Tip t = tip(p.getUseItem());
        if (t != null && t.is(Family.PLATE)) e.setStrength((float) (e.getStrength() * KeepsakeUses.PLATE_KNOCKBACK));
    }

    private static void fall(LivingFallEvent e) {
        Tip t = tip(e.getEntity().getItemBySlot(EquipmentSlot.FEET));
        if (t != null && t.is(Family.FEATHER) && !t.fin()) e.setDamageMultiplier((float) (e.getDamageMultiplier() * KeepsakeUses.FEATHER_FALL));
    }

    private static final ResourceLocation FIN_SWIM = ResourceLocation.fromNamespaceAndPath(dev.primordia.neoforge.Primordia.MODID, "keepsake_fin");

    private static void attributes(ItemAttributeModifierEvent e) {
        Tip t = tip(e.getItemStack());
        if (t != null && t.is(Family.FEATHER) && t.fin())
            e.addModifier(Attributes.WATER_MOVEMENT_EFFICIENCY, new AttributeModifier(FIN_SWIM, KeepsakeUses.FIN_SWIM, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.FEET);
    }

    private static void tooltip(ItemTooltipEvent e) {
        Tip t = tip(e.getItemStack());
        if (t == null) return;
        e.getToolTip().add(dev.primordia.neoforge.util.Notify.text("remains.tip.tipped",
                Keepsakes.title(Progression.prettyPart(t.part()), t.speciesName())).withStyle(net.minecraft.ChatFormatting.GOLD));
        t.parsedFamily().ifPresent(f -> e.getToolTip().add(net.minecraft.network.chat.Component.literal(KeepsakeUses.tipEffect(f, t.fin()))
                .withStyle(net.minecraft.ChatFormatting.GRAY)));
    }

    /** Hide tip: how much of a species' flee distance is left for someone wearing a hide-tipped chestplate of it. */
    public static double noticeFactor(Player p, String species) {
        Tip t = tip(p.getItemBySlot(EquipmentSlot.CHEST));
        return t != null && t.is(Family.HIDE) && t.species().equals(species) ? KeepsakeUses.HIDE_NOTICE : 1.0;
    }
}
