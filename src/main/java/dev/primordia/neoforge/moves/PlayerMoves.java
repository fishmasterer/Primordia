package dev.primordia.neoforge.moves;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.companion.HeavyMoves;
import dev.primordia.core.companion.MobPower;
import dev.primordia.core.companion.MoveKeys;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.core.voyage.GearRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.apexmove.ApexPowers;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.mobpower.MobPowers;
import dev.primordia.neoforge.network.MoveKeysPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.progress.Goals;
import dev.primordia.neoforge.progress.Keys;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.CaptainGear;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Every move a player can do, and which of their six keys each is on ({@link MoveKeys}). What a key's press does is asked of the move itself. */
public final class PlayerMoves {
    private PlayerMoves() {}

    public static final Codec<MoveKeys> CODEC = Versioned.codec(RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().optionalFieldOf("fight", List.of()).forGetter(MoveKeys::fight),
            Codec.STRING.listOf().optionalFieldOf("explore", List.of()).forGetter(MoveKeys::explore),
            Codec.STRING.listOf().<Set<String>>xmap(Set::copyOf, s -> s.stream().sorted().toList()).optionalFieldOf("off", Set.of()).forGetter(MoveKeys::off)
    ).apply(i, MoveKeys::new)), SaveFormats.MOVE_KEYS);

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) arrives(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) arrives(p); });
        WorldClock.everyPlayer(10, PlayerMoves::settle);
    }

    private static void arrives(ServerPlayer p) {
        settle(p);
        send(p);
    }

    public static MoveKeys keys(ServerPlayer p) { return p.getData(Primordia.MOVE_KEYS); }

    /** What they can do with the body and the gear they have now, in the order in which keys are given out: what an old save had ready comes before its like. */
    public static List<String> has(ServerPlayer p) {
        List<String> out = new ArrayList<>();
        if (!Forms.isEvolved(p) || Stages.isSpawnling(p)) return out;
        Set<String> body = Forms.abilities(p);
        for (int i = 0; i < SLOTS.length; i++) {
            ActiveAbility a = ActiveAbility.slot(i, body).orElse(null);
            if (a != null && a.availableWith(body) && !a.effect.equals(ActiveAbility.DASH.effect)) out.add(SLOTS[i]); // Evade dashes
        }
        if (HeavyMoves.has(Forms.fight(p))) out.add(MoveKeys.HEAVY);
        if (Goals.style(p) != StageGoals.Style.NONE) out.add(MoveKeys.STYLE);
        if (ApexPowers.unlocked(p)) {
            ApexMove first = ApexPowers.ready(p);
            if (first != null) out.add(word(first));
            for (ApexMove m : ApexPowers.earned(p)) if (m != first) out.add(word(m));
        }
        MobPower first = MobPowers.ready(p);
        if (first != null) out.add(word(first));
        for (MobPower m : MobPowers.has(p)) if (m != first) out.add(word(m));
        if (CaptainGear.worn(p).in(GearRules.Slot.HELPER).isPresent()) out.add(MoveKeys.HELPER);
        return out;
    }

    /** The moves that an ability's own number stands for ({@link ActiveAbility#key}). */
    private static final String[] SLOTS = {MoveKeys.LUNGE, MoveKeys.ROAR, MoveKeys.THIRD, MoveKeys.SHOT};

    public static String word(ApexMove m) { return MoveKeys.APEX + m.name(); }

    public static String word(MobPower m) { return MoveKeys.MOB + m.name(); }

    /** Puts what is new on a key, and says so once when there is none left for it. */
    public static void settle(ServerPlayer p) {
        MoveKeys had = keys(p);
        MoveKeys.Settled s = had.settle(has(p));
        if (s.keys().equals(had)) return;
        p.setData(Primordia.MOVE_KEYS, s.keys());
        // Whoever comes from an old save had one of each ready and the rest in a ring; that isn't news.
        if (!s.noRoom().isEmpty() && !had.equals(MoveKeys.NONE)) Notify.bar(p, Notify.Tone.NEWS, "moves.no_room", Keys.stance());
        send(p);
    }

    /** Puts a move on a key, or frees the key with "". False if that can't be. */
    public static boolean put(ServerPlayer p, int set, int key, String move) {
        if (!move.isEmpty() && !has(p).contains(move)) return false;
        MoveKeys had = keys(p), next = had.put(set, key, move);
        if (next == null || next.equals(had)) return false;
        if (!ApexPowers.calm(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "moves.fighting", ApexMove.CALM / 20);
            return false;
        }
        p.setData(Primordia.MOVE_KEYS, next);
        send(p);
        return true;
    }

    /** The page waits for an answer, and the same keys again mean no. */
    public static void answer(ServerPlayer p, int set, int key, String move) {
        if (!put(p, set, key, move)) send(p);
    }

    private static void send(ServerPlayer p) { Net.send(p, new MoveKeysPayload(keys(p).fight(), keys(p).explore())); }
}
