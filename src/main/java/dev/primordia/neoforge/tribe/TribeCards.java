package dev.primordia.neoforge.tribe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;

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
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.List;
import java.util.UUID;

/**
 * The consequence cards players hold ({@code primordia_tribe_cards}), kept by player so a card outlasts the tribe that
 * earned it. A tribe that has won every rival awards its chief the card for how it won ({@link TribeCard#decide}).
 */
public final class TribeCards extends WorldStore<Map<UUID, TribeCard.Held>> {
    public static final String NAME = "primordia_tribe_cards";
    /** How far from the Totem the abilities reach. */
    static final int RANGE = 48;

    private static final Codec<TribeCard> CARD = WorldCodecs.byName(TribeCard.class);
    /** Earned cards, in card order; unknown names are dropped. */
    private static final Codec<Set<TribeCard>> EARNED = WorldCodecs.list(CARD).xmap(
            l -> l.isEmpty() ? Set.of() : EnumSet.copyOf(l),
            s -> s.isEmpty() ? List.of() : List.copyOf(EnumSet.copyOf(s)));

    static final Codec<Map<UUID, TribeCard.Held>> CODEC = WorldCodecs.root("Cards", WorldCodecs.keyed(
            WorldCodecs.UUID.fieldOf("Player"),
            RecordCodecBuilder.mapCodec(i -> i.group(
                    WorldCodecs.field(EARNED, "Earned", Set.of()).forGetter(TribeCard.Held::earned),
                    WorldCodecs.optional(CARD, "Active").forGetter(TribeCard.Held::active),
                    WorldCodecs.optional(WorldCodecs.UUID, "AwardedFor").forGetter(TribeCard.Held::awardedFor),
                    WorldCodecs.field(Codec.LONG, "LastUsedDay", 0L).forGetter(TribeCard.Held::lastUsedDay)
            ).apply(i, TribeCard.Held::new))), Map.of());

    public static final Kind<Map<UUID, TribeCard.Held>, TribeCards> KIND =
            WorldStore.kind(NAME, dev.primordia.neoforge.save.SaveFormats.TRIBE_CARDS, CODEC, Map::of, TribeCards::new);
    public static final Factory<TribeCards> FACTORY = KIND.factory();

    private TribeCards(Map<UUID, TribeCard.Held> held) {
        super(KIND, held);
    }

    public static TribeCards get(MinecraftServer server) {
        return KIND.get(server);
    }

    public static TribeCard.Held of(MinecraftServer server, UUID player) {
        return get(server).get().getOrDefault(player, TribeCard.Held.NONE);
    }

    void put(UUID player, TribeCard.Held h) {
        update(m -> h.equals(m.get(player)) ? m : WorldCodecs.with(m, player, h));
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
        Optional<TribeCard> card = TribeCard.decide(RivalView.routesRecord(Rivals.of(server, t.id())));
        card.ifPresent(c -> {
            get(server).put(t.chief(), h.award(c, t.id()));
            ServerLevel level = Tribes.levelOf(server, t);
            if (level != null) Tribes.members(level, t, CreatureEntity::celebrate); // every rival won: the tribe cheers
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            if (chief != null) Notify.chat(chief, Notify.Tone.NEWS, "tribe.tribe_cards.tribe_new_ability_at", c.displayName, c.ability, c.effect);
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
                    Notify.chat(p, Notify.Tone.NOTE, "tribe.tribe_cards.totem_food_store_full");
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
        Notify.chat(p, Notify.Tone.NEWS, "tribe.tribe_cards.msg", card.ability, card.effect);
        return true;
    }

    private static void forMembers(ServerLevel level, Tribe t, BlockPos totem, java.util.function.Consumer<CreatureEntity> f) {
        for (TribeMember m : t.members())
            if (level.getEntity(m.id()) instanceof CreatureEntity c && c.blockPosition().closerThan(totem, RANGE)) f.accept(c);
    }
}
