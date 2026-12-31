package dev.primordia.neoforge.weapon;

import dev.primordia.core.companion.HeavyMoves;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Shape;
import dev.primordia.core.weapon.GiantBone;
import dev.primordia.core.weapon.GiantBone.Wake;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Stuns;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.CombatFeedbackPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A giant's bone in the world (docs/giant-bone.md): the item each of its hunters gets, and what a weapon with a blade of it does. The rules
 * are {@link GiantBone}'s; the Heavy move itself is {@code PlayerHeavy}'s and a companion's {@code PartMoves}'.
 */
public final class GiantBones {
    private GiantBones() {}

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    public static final DeferredItem<Item> ITEM = ITEMS.registerItem("giant_bone", p -> new Item(p) {
        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            for (int i = 1; i <= 3; i++) lines.add(Component.translatable("item.primordia.giant_bone.tip." + i).withStyle(ChatFormatting.GRAY));
        }
    }, new Item.Properties().stacksTo(16).fireResistant());

    private static final ServerScoped<Map<UUID, Wake>> WAKES = ServerScoped.perPlayer(HashMap::new); // memory-only: a minute long
    private static final ServerScoped<Map<UUID, Integer>> COMPANIONS = ServerScoped.of(HashMap::new); // memory-only: moves since the last giant one

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> { if (e.getTabKey() == CreativeModeTabs.INGREDIENTS) e.accept(ITEM.get()); });
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.tickCount % 10 == 0 && WAKES.get().containsKey(p.getUUID())) glow(p);
        });
    }

    // ---- the item -------------------------------------------------------------------------------------------------

    /** One of a giant's bones, which says whose it was. */
    public static ItemStack of(String giant) {
        ItemStack s = new ItemStack(ITEM.get());
        if (!giant.isBlank()) s.set(DataComponents.LORE, new ItemLore(List.of(Notify.text("weapon.giant.of", giant))));
        return s;
    }

    public static void give(ServerPlayer p, String giant) { p.getInventory().placeItemBackInInventory(of(giant)); }

    // ---- waking ---------------------------------------------------------------------------------------------------

    /** Whether they wear a blade of it. */
    public static boolean wears(ServerPlayer p) { return Weapons.worn(p).stream().anyMatch(w -> w.design().blade().giant()); }

    public static boolean awake(ServerPlayer p) { return WAKES.get().getOrDefault(p.getUUID(), Wake.ASLEEP).awake(now(p)) && wears(p); }

    /** They did something that wakes it. */
    public static void did(ServerPlayer p, int worth) {
        if (!wears(p) || !HeavyMoves.has(Forms.fight(p))) return;
        Wake was = WAKES.get().getOrDefault(p.getUUID(), Wake.ASLEEP), is = was.after(worth, now(p));
        WAKES.get().put(p.getUUID(), is);
        if (!is.awake(now(p))) Notify.bar(p, Notify.Tone.NOTE, "weapon.giant.stirs", is.deeds(), GiantBone.WAKES);
        else if (!was.awake(now(p))) {
            Notify.bar(p, Notify.Tone.NEWS, "weapon.giant.awake", Component.keybind("key.primordia.heavy"));
            p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.STOMP.get(), net.minecraft.sounds.SoundSource.PLAYERS, .7f, .6f);
        }
    }

    /** A big foe was knocked down: everyone who fought it, and is still by it, did that. */
    public static void felled(CreatureEntity big) {
        for (LivingEntity e : List.copyOf(big.recovery().fighters().keySet()))
            if (e instanceof ServerPlayer p && p.level() == big.level() && p.distanceToSqr(big) < 24 * 24) did(p, GiantBone.KNOCKDOWN);
    }

    /** The giant move is being made. */
    public static void spend(ServerPlayer p) { WAKES.get().remove(p.getUUID()); }

    private static void glow(ServerPlayer p) {
        Wake w = WAKES.get().get(p.getUUID());
        if (w.now(now(p)) == 0) WAKES.get().remove(p.getUUID());
        else if (awake(p)) p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY(.5), p.getZ(), 2, p.getBbWidth() * .5, .3, p.getBbWidth() * .5, .01);
    }

    private static long now(ServerPlayer p) { return p.level().getGameTime(); }

    /** Whether this part move of a companion's is a giant one: every third, with a blade of the bone on. Counts it. */
    public static boolean companion(CreatureEntity c, Kind k) {
        if (!c.isTame() || !GiantBone.carries(k) || c.weapon().filter(w -> w.design().blade().giant()).isEmpty()) return false;
        int n = COMPANIONS.get().merge(c.getUUID(), 1, Integer::sum);
        if (n < GiantBone.COMPANION_EVERY) return false;
        COMPANIONS.get().remove(c.getUUID());
        shown(c, c.getBbWidth() / 2 + 3);
        return true;
    }

    // ---- the move -------------------------------------------------------------------------------------------------

    /** The move as it meets this one: a player gets the plain one, and a boss no harder a blow. */
    public static Shape shape(Shape plain, LivingEntity struck) {
        return struck instanceof Player ? plain : Stuns.boss(struck) ? GiantBone.boss(plain) : GiantBone.giant(plain);
    }

    /** After it hit: whatever has a stagger bar gets some of it filled, and the rest are knocked down. */
    public static void landed(LivingEntity hit) {
        if (hit instanceof Player || !hit.isAlive()) return;
        if (hit instanceof CreatureEntity c && c.staggers()) c.addStagger(c.staggerCapacity() * GiantBone.STAGGER);
        else if (!Stuns.boss(hit)) hit.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, GiantBone.DOWN_TICKS, 9));
    }

    /** The ground thrown up in rings round whoever made it, and everybody near feels it. It changes no block. */
    public static void shown(LivingEntity by, double far) {
        if (!(by.level() instanceof ServerLevel level)) return;
        var dust = new BlockParticleOption(ParticleTypes.BLOCK, ground(by));
        for (double r = 1.2; r <= far; r += .8) {
            int n = (int) (r * 7);
            for (int i = 0; i < n; i++) {
                double a = i * 2 * Math.PI / n;
                level.sendParticles(dust, by.getX() + Math.cos(a) * r, by.getY() + .15, by.getZ() + Math.sin(a) * r, 2, .1, .1, .1, .15);
            }
        }
        level.playSound(null, by.blockPosition(), PrimordiaSounds.STOMP.get(), by.getSoundSource(), 1.4f, .7f);
        for (ServerPlayer p : level.getPlayers(p -> p.distanceToSqr(by) < 16 * 16)) Net.send(p, CombatFeedbackPayload.shake(.4));
    }

    /** What a giant charge throws up behind it. */
    public static void trail(ServerPlayer p) {
        p.serverLevel().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground(p)), p.getX(), p.getY() + .2, p.getZ(), 14, .5, .1, .5, .2);
    }

    private static BlockState ground(LivingEntity e) {
        BlockState s = e.level().getBlockState(e.getBlockPosBelowThatAffectsMyMovement());
        return s.isAir() ? Blocks.DIRT.defaultBlockState() : s;
    }
}
