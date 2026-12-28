package dev.primordia.neoforge.tribe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.tribe.OutfitRules;
import dev.primordia.core.tribe.OutfitRules.Stat;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.util.Notify;
import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tribe outfits ({@link OutfitRules}): four Hide pieces that are real armour (armour slots, leather-like armour points,
 * dyeable with any dye, enchantable, repaired with leather). A bead is threaded on one, or on any other armour, at a
 * Smithing Table, as an armour trim is. A bead
 * gives points in Prowess, Charisma, Gathering or Hardiness, attributes of the mod's own, so they show in the item's
 * tooltip like any armour value and work on anything that wears the piece: the chief, a tribe member or a companion.
 *
 * <p>Use a piece on one of your tribe members or companions to dress it (a piece already there comes back to you);
 * shears take its outfit off, as with wolf armour. Where each stat is read: Prowess in {@link #hit}, Charisma in
 * {@link Rivals} (the chief's deeds with rivals), Gathering in {@link GatheringLoot}, and every stat in a member's job
 * skills ({@link #withOutfit}). A matched outfit shares its points with the wearer's party ({@link #shareWithParty}).
 */
public final class Outfits {
    private Outfits() {}

    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    static final DeferredRegister<ArmorMaterial> MATERIALS = DeferredRegister.create(Registries.ARMOR_MATERIAL, Primordia.MODID);
    static final DeferredRegister<Attribute> ATTRIBUTES = DeferredRegister.create(Registries.ATTRIBUTE, Primordia.MODID);
    static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Primordia.MODID);
    static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Primordia.MODID);
    static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> LOOT_MODIFIERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, Primordia.MODID);

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, path);
    }

    // ---- the stats ------------------------------------------------------------------------------------------------

    /** A registry, filled once at class load. */
    static final Map<Stat, DeferredHolder<Attribute, Attribute>> STATS = registerStats();

    private static Map<Stat, DeferredHolder<Attribute, Attribute>> registerStats() {
        Map<Stat, DeferredHolder<Attribute, Attribute>> m = new EnumMap<>(Stat.class);
        for (Stat s : Stat.values())
            m.put(s, ATTRIBUTES.register(s.id, () -> new RangedAttribute("attribute.name.primordia." + s.id, 0, 0, 1024).setSyncable(true)));
        return java.util.Collections.unmodifiableMap(m);
    }

    /** The attribute that holds a stat's points ("primordia:prowess"). */
    public static Holder<Attribute> attribute(Stat s) {
        return STATS.get(s);
    }

    /** The points of a stat {@code e} has from what it wears (and a matched outfit it follows), 0 if it can't have any. */
    public static double points(LivingEntity e, Stat s) {
        AttributeInstance a = e.getAttribute(attribute(s));
        return a == null ? 0 : a.getValue();
    }

    // ---- the bead a piece carries ------------------------------------------------------------------------------------

    /** A bead threaded on a piece: its stat and grade (1 to 3). */
    public record Bead(Stat stat, int grade) {
        public Bead {
            grade = OutfitRules.points(grade);
        }

        static final Codec<Stat> STAT_CODEC = Codec.STRING.comapFlatMap(
                s -> Stat.parse(s).map(com.mojang.serialization.DataResult::success)
                        .orElseGet(() -> com.mojang.serialization.DataResult.error(() -> "Unknown outfit stat " + s)), st -> st.id);
        public static final Codec<Bead> CODEC = RecordCodecBuilder.create(i -> i.group(
                STAT_CODEC.fieldOf("stat").forGetter(Bead::stat),
                Codec.INT.fieldOf("grade").forGetter(Bead::grade)).apply(i, Bead::new));
        public static final StreamCodec<ByteBuf, Bead> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8.map(s -> Stat.parse(s).orElse(Stat.PROWESS), st -> st.id), Bead::stat,
                ByteBufCodecs.VAR_INT, Bead::grade, Bead::new);

        public int points() {
            return OutfitRules.points(grade);
        }
    }

    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>, net.minecraft.core.component.DataComponentType<Bead>> BEAD =
            COMPONENTS.registerComponentType("outfit_bead", b -> b.persistent(Bead.CODEC).networkSynchronized(Bead.STREAM_CODEC));

    /** Whether a bead can be threaded on this: anything worn as armour on a head, chest, legs or feet, whoever made it. */
    public static boolean takesBead(ItemStack s) {
        return s.getItem() instanceof ArmorItem a && a.getEquipmentSlot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
    }

    /** The bead on this stack, if it is armour with one. */
    public static Optional<Bead> bead(ItemStack s) {
        return takesBead(s) ? Optional.ofNullable(s.get(BEAD.get())) : Optional.empty();
    }

    /** A beaded piece's points, beside what the armour gives by itself. */
    static void points(ItemAttributeModifierEvent e) {
        Bead b = bead(e.getItemStack()).orElse(null);
        if (b == null) return;
        ArmorItem piece = (ArmorItem) e.getItemStack().getItem();
        EquipmentSlotGroup worn = EquipmentSlotGroup.bySlot(piece.getEquipmentSlot());
        e.addModifier(attribute(b.stat()), new AttributeModifier(id("outfit_" + piece.getType().getName()), b.points(), AttributeModifier.Operation.ADD_VALUE), worn);
        // Hardiness is health, which the game reads for itself: the points go on as a share of the wearer's own.
        if (b.stat() == Stat.HARDINESS) e.addModifier(Attributes.MAX_HEALTH, new AttributeModifier(id("outfit_health_" + piece.getType().getName()),
                OutfitRules.bonus(b.points()), AttributeModifier.Operation.ADD_MULTIPLIED_BASE), worn);
    }

    /** Names the bead under a beaded piece's own name. */
    static void tip(ItemTooltipEvent e) {
        bead(e.getItemStack()).ifPresent(b -> e.getToolTip().add(Math.min(1, e.getToolTip().size()),
                Component.translatable("item.primordia.outfit.bead", Component.translatable("item.primordia." + b.stat().bead),
                        Component.translatable("item.primordia.outfit.grade." + b.grade())).withStyle(s -> s.withColor(TextColor.fromRgb(b.stat().path.colour & 0xFFFFFF)))));
    }

    // ---- the items ---------------------------------------------------------------------------------------------------

    /** Hide: leather's armour points and toughness, a dyed layer and an undyed one (beads and fringe). */
    public static final DeferredHolder<ArmorMaterial, ArmorMaterial> HIDE = MATERIALS.register("hide", () -> new ArmorMaterial(
            Map.of(ArmorItem.Type.HELMET, 1, ArmorItem.Type.CHESTPLATE, 3, ArmorItem.Type.LEGGINGS, 2, ArmorItem.Type.BOOTS, 1, ArmorItem.Type.BODY, 3),
            15, SoundEvents.ARMOR_EQUIP_LEATHER, () -> Ingredient.of(Items.LEATHER),
            List.of(new ArmorMaterial.Layer(id("hide"), "", true), new ArmorMaterial.Layer(id("hide"), "_overlay", false)), 0, 0));

    /** A wearable outfit piece: cheap armour that says it can take a bead, as all armour can ({@link #takesBead}). */
    public static class OutfitItem extends ArmorItem {
        public OutfitItem(ArmorItem.Type type) {
            super(HIDE, type, new Item.Properties().durability(type.getDurability(8)));
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
            if (bead(stack).isEmpty()) lines.add(Component.translatable("item.primordia.outfit.no_bead").withStyle(ChatFormatting.GRAY));
        }
    }

    public static final DeferredItem<OutfitItem> HEADDRESS = ITEMS.registerItem("hide_headdress", p -> new OutfitItem(ArmorItem.Type.HELMET));
    public static final DeferredItem<OutfitItem> MANTLE = ITEMS.registerItem("hide_mantle", p -> new OutfitItem(ArmorItem.Type.CHESTPLATE));
    public static final DeferredItem<OutfitItem> KILT = ITEMS.registerItem("hide_kilt", p -> new OutfitItem(ArmorItem.Type.LEGGINGS));
    public static final DeferredItem<OutfitItem> WRAPS = ITEMS.registerItem("hide_wraps", p -> new OutfitItem(ArmorItem.Type.BOOTS));

    public static List<DeferredItem<OutfitItem>> pieces() {
        return List.of(HEADDRESS, MANTLE, KILT, WRAPS);
    }

    /** A bead, threaded on a piece at a Smithing Table (the template slot): one per stat. */
    public static class BeadItem extends Item {
        public final Stat stat;

        public BeadItem(Stat stat) {
            super(new Item.Properties());
            this.stat = stat;
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("item.primordia." + stat.bead + ".tip").withStyle(s -> s.withColor(TextColor.fromRgb(stat.path.colour & 0xFFFFFF))));
            lines.add(Component.translatable("item.primordia.outfit.bead_how").withStyle(ChatFormatting.GRAY));
        }
    }

    /** A registry, filled once at class load. */
    static final Map<Stat, DeferredItem<BeadItem>> BEADS = registerBeads();

    private static Map<Stat, DeferredItem<BeadItem>> registerBeads() {
        Map<Stat, DeferredItem<BeadItem>> m = new EnumMap<>(Stat.class);
        for (Stat s : Stat.values()) m.put(s, ITEMS.registerItem(s.bead, p -> new BeadItem(s)));
        return java.util.Collections.unmodifiableMap(m);
    }

    public static Item beadItem(Stat s) {
        return BEADS.get(s).get();
    }

    // ---- threading a bead: the Smithing Table -----------------------------------------------------------------------

    /** Additions that set a bead's grade: copper (I), gold (II), emerald (III). Item tags, so packs can change them. */
    static final List<TagKey<Item>> GRADES = List.of(
            TagKey.create(Registries.ITEM, id("bead_grade_1")), TagKey.create(Registries.ITEM, id("bead_grade_2")), TagKey.create(Registries.ITEM, id("bead_grade_3")));

    /** The grade this addition gives, 0 if none. */
    public static int grade(ItemStack addition) {
        for (int g = GRADES.size(); g >= 1; g--) if (addition.is(GRADES.get(g - 1))) return g;
        return 0;
    }

    /** The piece with this bead threaded on (replacing any it had), or empty if that changes nothing or isn't allowed. */
    public static ItemStack thread(ItemStack template, ItemStack base, ItemStack addition) {
        if (!(template.getItem() instanceof BeadItem bead) || !takesBead(base)) return ItemStack.EMPTY;
        int g = grade(addition);
        if (g == 0) return ItemStack.EMPTY;
        Bead b = new Bead(bead.stat, g);
        if (b.equals(base.get(BEAD.get()))) return ItemStack.EMPTY;
        ItemStack out = base.copyWithCount(1);
        out.set(BEAD.get(), b);
        return out;
    }

    public static final class BeadRecipe implements SmithingRecipe {
        @Override public boolean isTemplateIngredient(ItemStack s) { return s.getItem() instanceof BeadItem; }
        @Override public boolean isBaseIngredient(ItemStack s) { return takesBead(s); }
        @Override public boolean isAdditionIngredient(ItemStack s) { return grade(s) > 0; }

        @Override
        public boolean matches(SmithingRecipeInput in, Level level) {
            return !thread(in.template(), in.base(), in.addition()).isEmpty();
        }

        @Override
        public ItemStack assemble(SmithingRecipeInput in, HolderLookup.Provider registries) {
            return thread(in.template(), in.base(), in.addition());
        }

        @Override
        public ItemStack getResultItem(HolderLookup.Provider registries) {
            ItemStack s = new ItemStack(MANTLE.get());
            s.set(BEAD.get(), new Bead(Stat.PROWESS, 1));
            return s;
        }

        @Override
        public RecipeSerializer<?> getSerializer() { return BEAD_RECIPE.get(); }
    }

    static final BeadRecipe RECIPE = new BeadRecipe();
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<BeadRecipe>> BEAD_RECIPE = SERIALIZERS.register("outfit_bead", () -> new RecipeSerializer<>() {
        private final MapCodec<BeadRecipe> codec = MapCodec.unit(RECIPE);
        private final StreamCodec<RegistryFriendlyByteBuf, BeadRecipe> stream = StreamCodec.unit(RECIPE);
        @Override public MapCodec<BeadRecipe> codec() { return codec; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, BeadRecipe> streamCodec() { return stream; }
    });

    // ---- Gathering: more from a harvest ------------------------------------------------------------------------------

    /**
     * Blocks whose drops Gathering adds to when fully grown: crops, cocoa, berry bushes, nether wart. Only plants that
     * must grow, so placing and breaking a block can't multiply it.
     */
    public static final TagKey<Block> GATHERED = TagKey.create(Registries.BLOCK, id("gathered"));

    /** Adds Gathering's extra items to a harvested block's drops (data/primordia/loot_modifiers/outfit_gathering.json). */
    public static final class GatheringLoot extends LootModifier {
        public static final MapCodec<GatheringLoot> CODEC = RecordCodecBuilder.mapCodec(i -> codecStart(i).apply(i, GatheringLoot::new));

        public GatheringLoot(LootItemCondition[] conditions) {
            super(conditions);
        }

        @Override
        protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
            BlockState state = context.getParamOrNull(LootContextParams.BLOCK_STATE);
            if (state == null || !harvest(state) || !(context.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof LivingEntity e)) return loot;
            double gathering = points(e, Stat.GATHERING);
            if (gathering <= 0) return loot;
            List<ItemStack> extra = new ArrayList<>();
            for (ItemStack s : loot) {
                int n = OutfitRules.extraItems(s.getCount(), gathering, () -> context.getRandom().nextDouble());
                if (n > 0) extra.add(s.copyWithCount(n));
            }
            loot.addAll(extra);
            return loot;
        }

        @Override
        public MapCodec<? extends IGlobalLootModifier> codec() {
            return CODEC;
        }
    }

    /** Whether breaking this block is a harvest Gathering counts: in {@link #GATHERED}, and fully grown. */
    public static boolean harvest(BlockState state) {
        if (!state.is(GATHERED)) return false;
        if (state.getBlock() instanceof CropBlock crop) return crop.isMaxAge(state);
        for (var p : state.getProperties())
            if (p.getName().equals("age") && p instanceof net.minecraft.world.level.block.state.properties.IntegerProperty age)
                return state.getValue(age) >= java.util.Collections.max(age.getPossibleValues());
        return false;
    }

    static {
        LOOT_MODIFIERS.register("outfit_gathering", () -> GatheringLoot.CODEC);
    }

    // ---- Prowess: harder hits ----------------------------------------------------------------------------------------

    static void hit(LivingIncomingDamageEvent e) {
        if (!(e.getSource().getEntity() instanceof LivingEntity attacker) || attacker.level().isClientSide) return;
        double prowess = points(attacker, Stat.PROWESS);
        if (prowess > 0) dev.primordia.neoforge.skill.Learnt.raise(e, OutfitRules.damage(1, prowess));
    }

    // ---- Charisma: the chief's deeds with rivals ---------------------------------------------------------------------

    /** The Charisma of a tribe's chief, if online (the chief speaks for the tribe); 0 otherwise. */
    public static double chiefCharisma(MinecraftServer server, UUID tribe) {
        return TribeSavedData.get(server).get(tribe).map(Tribe::chief).map(server.getPlayerList()::getPlayer)
                .map(p -> points(p, Stat.CHARISMA)).orElse(0.0);
    }

    /** A deed warming a rival by {@code delta}, raised by the chief's Charisma ({@link OutfitRules#warmth}) and Befriending. */
    public static int warmth(MinecraftServer server, UUID tribe, int delta) {
        return delta <= 0 ? delta : PartySkills.warmth(TribeSavedData.get(server).get(tribe).map(t -> server.getPlayerList().getPlayer(t.chief())).orElse(null), OutfitRules.warmth(delta, chiefCharisma(server, tribe)));
    }

    // ---- members' job skills -----------------------------------------------------------------------------------------

    /** Raises each job skill by the member's points in the stat that helps it ({@link OutfitRules#statFor}). */
    public static Map<String, Double> withOutfit(Map<String, Double> skills, LivingEntity member) {
        skills.replaceAll((job, v) -> OutfitRules.statFor(job).map(s -> OutfitRules.skill(v, points(member, s))).orElse(v));
        return skills;
    }

    // ---- dressing members and companions -----------------------------------------------------------------------------

    /** Whether {@code p} may dress or undress {@code c}: its own companion, or a member of a tribe it may command. */
    public static boolean mayDress(ServerPlayer p, CreatureEntity c) {
        if (c.isTame() && c.isOwnedBy(p)) return true;
        return TribeRoles.tribeOf(c).map(t -> TribeRoles.mayCommand(p, t)).orElse(false);
    }

    static void interact(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getTarget() instanceof CreatureEntity c) || !c.isAlive()) return;
        ItemStack held = e.getItemStack();
        boolean dress = held.getItem() instanceof OutfitItem;
        boolean undress = held.is(Items.SHEARS) && wearsOutfit(c);
        if (!dress && !undress) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide));
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        if (!mayDress(p, c)) {
            p.displayClientMessage(Notify.text("outfit.not_yours"), true);
            return;
        }
        if (dress) dress(p, c, held);
        else undress(p, c);
    }

    /** Puts {@code held}'s piece on {@code c}, giving back what it wore in that slot. */
    public static void dress(Player p, CreatureEntity c, ItemStack held) {
        if (!(held.getItem() instanceof OutfitItem piece)) return;
        EquipmentSlot slot = piece.getEquipmentSlot();
        ItemStack old = c.getItemBySlot(slot);
        c.setItemSlot(slot, held.copyWithCount(1));
        c.setGuaranteedDrop(slot);
        if (!p.getAbilities().instabuild) held.shrink(1);
        if (!old.isEmpty() && !p.addItem(old)) p.drop(old, false);
        c.level().playSound(null, c, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 1, 1);
    }

    /** Takes every outfit piece off {@code c} and gives them to {@code p}. */
    public static void undress(Player p, CreatureEntity c) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) continue;
            ItemStack worn = c.getItemBySlot(slot);
            if (!(worn.getItem() instanceof OutfitItem)) continue;
            c.setItemSlot(slot, ItemStack.EMPTY);
            if (!p.addItem(worn)) p.drop(worn, false);
        }
        c.level().playSound(null, c, SoundEvents.SHEEP_SHEAR, SoundSource.NEUTRAL, 1, 1);
    }

    static boolean wearsOutfit(LivingEntity e) {
        for (EquipmentSlot slot : EquipmentSlot.values())
            if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && e.getItemBySlot(slot).getItem() instanceof OutfitItem) return true;
        return false;
    }

    /** The stat all four worn pieces share, if {@code e} wears a matched outfit. */
    public static Optional<Stat> matched(LivingEntity e) {
        List<Stat> stats = new ArrayList<>();
        for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET))
            stats.add(bead(e.getItemBySlot(slot)).map(Bead::stat).orElse(null));
        return OutfitRules.matched(stats);
    }

    /** The points the worn pieces give in a stat (not counting a party share). */
    public static int worn(LivingEntity e, Stat s) {
        int n = 0;
        for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET))
            n += bead(e.getItemBySlot(slot)).filter(b -> b.stat() == s).map(Bead::points).orElse(0);
        return n;
    }

    // ---- a matched outfit is shared with the party -------------------------------------------------------------------

    static final ResourceLocation PARTY = id("outfit_party");
    static final int SHARE_TICKS = 40;

    /** Members holding a party share now. */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, CreatureEntity>> SHARED = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a transient modifier given again every 2 s

    /** Gives each chief's party its share of the chief's matched outfit, and takes it from members no longer in one. */
    public static void shareWithParty(MinecraftServer server) {
        Map<UUID, CreatureEntity> now = new HashMap<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Optional<Stat> stat = matched(p);
            if (stat.isEmpty()) continue;
            int share = OutfitRules.partyPoints(worn(p, stat.get()));
            if (share <= 0) continue;
            for (CreatureEntity c : Party.of(p)) {
                for (Stat s : Stat.values()) setShare(c, s, s == stat.get() ? share : 0);
                now.put(c.getUUID(), c);
            }
        }
        for (var e : SHARED.get().entrySet())
            if (!now.containsKey(e.getKey())) for (Stat s : Stat.values()) setShare(e.getValue(), s, 0);
        SHARED.get().clear();
        SHARED.get().putAll(now);
    }

    static void setShare(LivingEntity c, Stat s, int points) {
        AttributeInstance a = c.getAttribute(attribute(s));
        if (a == null) return;
        AttributeModifier had = a.getModifier(PARTY);
        if (had != null && had.amount() == points) return;
        a.removeModifier(PARTY);
        if (points > 0) a.addTransientModifier(new AttributeModifier(PARTY, points, AttributeModifier.Operation.ADD_VALUE));
        AttributeInstance health = s == Stat.HARDINESS ? c.getAttribute(Attributes.MAX_HEALTH) : null;
        if (health == null) return;
        health.removeModifier(PARTY);
        if (points > 0) health.addTransientModifier(new AttributeModifier(PARTY, OutfitRules.bonus(points), AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
    }

    // ---- registration ------------------------------------------------------------------------------------------------

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        MATERIALS.register(modBus);
        ATTRIBUTES.register(modBus);
        COMPONENTS.register(modBus);
        SERIALIZERS.register(modBus);
        LOOT_MODIFIERS.register(modBus);
        modBus.addListener((EntityAttributeModificationEvent e) -> {
            for (var h : STATS.values()) {
                e.add(EntityType.PLAYER, h);
                e.add(Primordia.CREATURE.get(), h);
            }
        });
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.COMBAT) pieces().forEach(p -> e.accept(p.get()));
            if (e.getTabKey() == CreativeModeTabs.INGREDIENTS) BEADS.values().forEach(b -> e.accept(b.get()));
        });
        NeoForge.EVENT_BUS.addListener(Outfits::hit);
        NeoForge.EVENT_BUS.addListener((ItemAttributeModifierEvent e) -> points(e));
        NeoForge.EVENT_BUS.addListener(Outfits::tip); // only ever posted on a client
        NeoForge.EVENT_BUS.addListener(Outfits::interact);
        WorldClock.every(SHARE_TICKS, Outfits::shareWithParty);
    }
}
