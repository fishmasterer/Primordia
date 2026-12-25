package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.tribe.RivalTribe.Route;
import dev.primordia.core.tribe.RivalView;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeCard;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The consequence cards players hold ({@code primordia_tribe_cards}), kept by player so a card outlasts the tribe that
 * earned it. A tribe that has won every rival awards its chief the card for how it won ({@link TribeCard#decide}).
 */
public final class TribeCards extends SavedData {
    public static final String NAME = "primordia_tribe_cards";
    public static final Factory<TribeCards> FACTORY = new Factory<>(TribeCards::new, TribeCards::load, null);
    /** How far from the Totem the abilities reach. */
    static final int RANGE = 48;

    private final Map<UUID, TribeCard.Held> held = new HashMap<>();

    /** When each player last used their two powers as chief ({@link ChiefPowers}). */
    private final Map<UUID, dev.primordia.core.tribe.ChiefPower.Used> powers = new HashMap<>();

    static dev.primordia.core.tribe.ChiefPower.Used powers(MinecraftServer server, UUID player) {
        return get(server).powers.getOrDefault(player, dev.primordia.core.tribe.ChiefPower.Used.NEVER);
    }

    void putPowers(UUID player, dev.primordia.core.tribe.ChiefPower.Used u) {
        powers.put(player, u);
        setDirty();
    }

    public static TribeCards get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public static TribeCard.Held of(MinecraftServer server, UUID player) {
        return get(server).held.getOrDefault(player, TribeCard.Held.NONE);
    }

    void put(UUID player, TribeCard.Held h) {
        held.put(player, h);
        setDirty();
    }

    /** For rival wins: pay DNA only toward a card this player has not earned on an earlier tribe. */
    public static boolean paysWinDna(MinecraftServer server, UUID player, Route route) {
        return of(server, player).paysWinDna(route);
    }

    /** Awards the tribe's card once every rival is won. Returns the card if it was awarded now. */
    public static Optional<TribeCard> check(MinecraftServer server, Tribe t) {
        TribeCard.Held h = of(server, t.chief());
        if (h.awarded(t.id())) return Optional.empty();
        RivalView.Board board = Rivals.board(server, t.id());
        if (!board.readyForTown()) return Optional.empty();
        Optional<TribeCard> card = TribeCard.decide(RivalView.routesRecord(Rivals.of(server, t.id())), dev.primordia.neoforge.home.HomeCamps.lean(server, t.id()));
        card.ifPresent(c -> {
            get(server).put(t.chief(), h.award(c, t.id()));
            ServerLevel level = Tribes.levelOf(server, t);
            if (level != null) Tribes.members(level, t, CreatureEntity::celebrate); // every rival won: the tribe cheers
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            if (chief != null) Notify.event(chief, "tribe", "tribe.tribe_cards.tribe_new_ability_at", c.displayName, c.ability, c.effect);
        });
        return card;
    }

    /** The chief uses their active card's ability at the Totem, once a day. */
    public static boolean use(ServerPlayer p, Tribe t, ServerLevel level, BlockPos totem) {
        long day = WorldClock.day(p.server);
        TribeCard.Held h = of(p.server, p.getUUID());
        if (!t.chief().equals(p.getUUID()) || !h.mayUse(day)) return false;
        TribeCard card = h.active().orElseThrow();
        switch (card) {
            case AGGRESSIVE -> forMembers(level, t, totem, c -> {
                c.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, TribeCard.ABILITY_TICKS, 0));
                c.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, TribeCard.ABILITY_TICKS, 0));
            });
            case INDUSTRIOUS -> {
                if (Tribes.storeFood(p.server, t.id(), TribeCard.FEAST_FOOD) <= 0) {
                    Notify.bar(p, Notify.Tone.NOTE, "tribe.tribe_cards.totem_food_store_full");
                    return false;
                }
                forMembers(level, t, totem, CreatureEntity::playEat); // the feast
            }
            case FRIENDLY -> {
                forMembers(level, t, totem, c -> c.addEffect(new MobEffectInstance(MobEffects.REGENERATION, TribeCard.ABILITY_TICKS / 2, 1)));
                for (Monster m : level.getEntitiesOfClass(Monster.class, new AABB(totem).inflate(RANGE / 2.0))) {
                    m.setTarget(null);
                    m.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, TribeCard.ABILITY_TICKS / 2, 0));
                }
            }
        }
        if (card != TribeCard.INDUSTRIOUS) forMembers(level, t, totem, CreatureEntity::celebrate);
        get(p.server).put(p.getUUID(), h.used(day));
        Notify.news(p, Notify.Tone.NEWS, "tribe.tribe_cards.msg", card.ability, card.effect);
        return true;
    }

    private static void forMembers(ServerLevel level, Tribe t, BlockPos totem, java.util.function.Consumer<CreatureEntity> f) {
        for (TribeMember m : t.members())
            if (level.getEntity(m.id()) instanceof CreatureEntity c && c.blockPosition().closerThan(totem, RANGE)) f.accept(c);
    }

    // ---- saving -----------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        held.forEach((player, h) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("Player", player);
            ListTag earned = new ListTag();
            for (TribeCard e : h.earned()) earned.add(StringTag.valueOf(e.name()));
            c.put("Earned", earned);
            h.active().ifPresent(a -> c.putString("Active", a.name()));
            h.awardedFor().ifPresent(a -> c.putUUID("AwardedFor", a));
            c.putLong("LastUsedDay", h.lastUsedDay());
            list.add(c);
        });
        tag.put("Cards", list);
        ListTag used = new ListTag();
        powers.forEach((player, u) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("Player", player);
            c.putLong("Diet", u.dietDay());
            c.putLong("Path", u.pathDay());
            used.add(c);
        });
        tag.put("Powers", used);
        return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.TRIBE_CARDS);
    }

    static TribeCards load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.TRIBE_CARDS);
        TribeCards d = new TribeCards();
        for (Tag t : tag.getList("Cards", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            EnumSet<TribeCard> earned = EnumSet.noneOf(TribeCard.class);
            for (Tag e : c.getList("Earned", Tag.TAG_STRING)) card(e.getAsString()).ifPresent(earned::add);
            Optional<TribeCard> active = c.contains("Active") ? card(c.getString("Active")) : Optional.empty();
            Optional<UUID> awarded = c.hasUUID("AwardedFor") ? Optional.of(c.getUUID("AwardedFor")) : Optional.empty();
            d.held.put(c.getUUID("Player"), new TribeCard.Held(earned, active, awarded, c.getLong("LastUsedDay")));
        }
        // A world from before the chief's powers has no list: nobody has used one.
        for (Tag t : tag.getList("Powers", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            d.powers.put(c.getUUID("Player"), new dev.primordia.core.tribe.ChiefPower.Used(c.getLong("Diet"), c.getLong("Path")));
        }
        return d;
    }

    private static Optional<TribeCard> card(String name) {
        try { return Optional.of(TribeCard.valueOf(name)); } catch (IllegalArgumentException e) { return Optional.empty(); }
    }
}
