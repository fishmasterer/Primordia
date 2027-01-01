package dev.primordia.core;

import dev.primordia.core.companion.MoveKeys;

import java.util.List;
import java.util.Set;

import static dev.primordia.core.CoreTests.check;
import static dev.primordia.core.companion.MoveKeys.*;

/** Which move is on which key: where new ones go, and what putting one there does to the rest. */
final class MoveKeysTests {
    private MoveKeysTests() {}

    static void run() {
        // An old save: each goes where its key was, and what has none of its own takes what is left.
        var old = MoveKeys.NONE.settle(List.of(LUNGE, ROAR, SHOT, HEAVY, STYLE, "apex:RAM", "apex:FURROW", "mob:FUSE"));
        check("moves keep the keys they had", old.keys().fight().equals(List.of("apex:RAM", STYLE, SHOT, LUNGE, ROAR, HEAVY)));
        check("what has no room is left off and told", old.noRoom().equals(List.of("apex:FURROW", "mob:FUSE")) && old.keys().off().equals(Set.of("apex:FURROW", "mob:FUSE")));
        check("settled is settled", old.keys().settle(List.of(LUNGE, ROAR, SHOT, HEAVY, STYLE, "apex:RAM", "apex:FURROW", "mob:FUSE")).equals(new Settled(old.keys(), List.of())));

        var few = MoveKeys.NONE.settle(List.of(LUNGE, "mob:SWAP", "mob:FUSE")).keys();
        check("a move without a key of its own takes a free one", few.fight().equals(List.of("", "mob:FUSE", "mob:SWAP", LUNGE, "", "")));
        check("a lost part leaves its move on its key", few.settle(List.of(LUNGE)).keys().equals(few));
        check("a full row gives a new move the key of a lost one", old.keys().settle(List.of(LUNGE, ROAR, SHOT, HEAVY, "apex:RAM", "mob:SHED")).keys().keyOf(FIGHT, "mob:SHED") == 1);

        var swapped = few.put(FIGHT, 3, "mob:SWAP");
        check("two on keys change places", swapped.keyOf(FIGHT, "mob:SWAP") == 3 && swapped.keyOf(FIGHT, LUNGE) == 2 && swapped.off().isEmpty());
        var freed = few.put(FIGHT, 3, "");
        check("a freed key's move stays off", freed.off().equals(Set.of(LUNGE)) && freed.settle(List.of(LUNGE, "mob:SWAP", "mob:FUSE")).keys().equals(freed));
        check("until it is put back", freed.put(EXPLORE, 0, LUNGE).off().isEmpty());
        var both = few.put(EXPLORE, 0, LUNGE);
        check("a move can be in both sets, and off one of them isn't off", both.keyOf(FIGHT, LUNGE) == 3 && both.keyOf(EXPLORE, LUNGE) == 0 && both.put(EXPLORE, 0, "").off().isEmpty());
        check("there are six keys and two sets", few.put(FIGHT, 6, LUNGE) == null && few.put(FIGHT, -1, LUNGE) == null && few.put(2, 0, LUNGE) == null);
        check("a broken save is mended", new MoveKeys(List.of(LUNGE, LUNGE), List.of(), Set.of()).fight().equals(List.of(LUNGE, "", "", "", "", "")));
    }
}
