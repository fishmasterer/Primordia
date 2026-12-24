package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.PenRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * Livestock: animals a tribe keeps in a fenced Pen round a {@link PenPostBlock}. Vanilla farm animals and wild
 * plant-eating creatures are led in on a lead (or lured with their food); once inside they belong to the tribe, eat
 * the Pen's grass or a Feeding Trough's feed, give the tribe's store food at dawn and breed while there is room.
 * See {@link PenRules}. Kept in its own registrations; {@code Primordia} calls {@link #register} once.
 *
 * <p>An animal in a Pen carries a {@value #TAG} compound in its persistent data: the post it belongs to, the tribe
 * and how many dawns in a row it went hungry. An animal that left from hunger carries {@value #LEFT_TAG} until it is
 * fed by hand.
 */
public final class Pens {
    private Pens() {}

    public static final String TAG = "primordia_pen", LEFT_TAG = "primordia_pen_left";

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Primordia.MODID);

    public static final DeferredBlock<PenPostBlock> PEN_POST = BLOCKS.register("pen_post",
            () -> new PenPostBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.0f, 6.0f)
                    .sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredItem<BlockItem> PEN_POST_ITEM = ITEMS.registerSimpleBlockItem("pen_post", PEN_POST, new Item.Properties());
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PenPostBlockEntity>> PEN_POST_ENTITY =
            BLOCK_ENTITIES.register("pen_post", () -> BlockEntityType.Builder.of(PenPostBlockEntity::new, PEN_POST.get()).build(null));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(PEN_POST_ITEM.get());
        });
        NeoForge.EVENT_BUS.addListener(Pens::onInteract);
    }

    // ---- which animals a Pen keeps -----------------------------------------------------------------------------

    /**
     * The kind a Pen would keep this entity as, if any: a vanilla farm animal, or a wild creature that eats no meat
     * and belongs to nobody (no pack, tribe, Nest, rank or rival camp).
     */
    public static Optional<PenRules.Kind> kind(Entity e) {
        if (!(e instanceof Animal a) || !a.isAlive()) return Optional.empty();
        if (e instanceof CreatureEntity c && c.isTame()) return tame(c) ? Optional.of(PenRules.Kind.TAME) : Optional.empty();
        if (e instanceof CreatureEntity c) {
            if (c.isTame() || c.groupOwner().isPresent() || c.isGiant() || c.isApex() || c.isAlpha() || c.homeNest() != null
                    || c.keptAt() != null || c.isDowned() || c.diet().eatsMeat() || c.genome().isEmpty()
                    || c.getTags().contains(dev.primordia.neoforge.nest.Raids.RAIDER_TAG) || RivalCamps.unwonMember(c))
                return Optional.empty();
            return Optional.of(PenRules.Kind.CREATURE);
        }
        return PenRules.Kind.of(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
    }

    // ---- your own creatures (Palworld audit, idea 10) -------------------------------------------------------------

    /**
     * Whether a Pen keeps this tame creature: the player's own (not a tribe's or a town's), up, with a body, and either
     * kept at its post already or led in on a lead now. Who may lead one in is the Pen's to say ({@link #mayLeadIn}).
     */
    static boolean tame(CreatureEntity c) {
        if (c.groupOwner().isPresent() || c.isDowned() || c.genome().isEmpty() || c.getOwnerUUID() == null) return false;
        BlockPos post = postOf(c);
        return post != null ? post.equals(c.keptAt()) : c.isLeashed() && c.getLeashHolder() instanceof ServerPlayer;
    }

    /** A creature may be led into a tribe's Pen by its owner when the owner is the tribe's chief or one of its players. */
    static boolean mayLeadIn(CreatureEntity c, dev.primordia.core.tribe.Tribe t) {
        UUID owner = c.getOwnerUUID();
        return owner != null && (owner.equals(t.chief()) || t.find(owner).isPresent())
                && c.getLeashHolder() instanceof ServerPlayer p && p.getUUID().equals(owner);
    }

    /** Takes a led-in creature into the Pen: off the lead, out of the pack and its Nest, kept round the post. */
    static void penTame(CreatureEntity c, BlockPos post, UUID tribe) {
        c.dropLeash(true, true);
        c.penAt(post, PenRules.MAX_REACH);
        pen(c, post, tribe);
    }

    /** It left its Pen's keeping (a whistle, Storage, fainting): the tag goes, nothing else. Called by the creature. */
    public static void forget(CreatureEntity c) {
        c.getPersistentData().remove(TAG);
    }

    /** The post this animal belongs to, if it is in a Pen. */
    @Nullable
    static BlockPos postOf(Entity e) {
        CompoundTag t = e.getPersistentData().getCompound(TAG);
        return t.contains("post") ? BlockPos.of(t.getLong("post")) : null;
    }

    /** Whether this animal is the livestock of some tribe's Pen. */
    public static boolean penned(Entity e) {
        return postOf(e) != null;
    }

    static int hungryDays(Entity e) {
        return e.getPersistentData().getCompound(TAG).getInt("hungry");
    }

    static void setHungryDays(Entity e, int days) {
        CompoundTag t = e.getPersistentData().getCompound(TAG);
        t.putInt("hungry", days);
        e.getPersistentData().put(TAG, t);
    }

    /** Makes the animal this post's livestock: it stays (never despawns) and shows hearts. */
    static void pen(Entity e, BlockPos post, UUID tribe) {
        CompoundTag t = new CompoundTag();
        t.putLong("post", post.asLong());
        t.putUUID("tribe", tribe);
        t.putInt("hungry", 0);
        e.getPersistentData().put(TAG, t);
        e.getPersistentData().remove(LEFT_TAG);
        if (e instanceof Mob m) m.setPersistenceRequired();
        if (e.level() instanceof ServerLevel sl)
            sl.sendParticles(ParticleTypes.HEART, e.getX(), e.getY() + e.getBbHeight(), e.getZ(), 3, 0.3, 0.2, 0.3, 0);
    }

    /** No longer the tribe's. With {@code hungry}, it won't come back to a Pen until someone feeds it by hand. */
    static void release(Entity e, boolean hungry) {
        e.getPersistentData().remove(TAG);
        if (hungry) e.getPersistentData().putBoolean(LEFT_TAG, true);
        // Your own creature waits where it stands, as one whose Nest is gone does; the whistle takes it back.
        if (e instanceof CreatureEntity c && c.isTame() && c.order() == dev.primordia.core.companion.Order.NEST) c.setOrder(dev.primordia.core.companion.Order.STAY);
    }

    static boolean leftHungry(Entity e) {
        return e.getPersistentData().getBoolean(LEFT_TAG);
    }

    /** Hand-feeding an animal that left from hunger wins it back: a Pen may take it again. */
    private static void onInteract(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getTarget() instanceof Animal a) || !leftHungry(a)) return;
        ItemStack held = e.getItemStack();
        if (held.isEmpty() || !a.isFood(held)) return;
        a.getPersistentData().remove(LEFT_TAG);
        Notify.bar(p, Notify.Tone.HINT, "tribe.pens.won_back", a.getName().getString());
    }
}
