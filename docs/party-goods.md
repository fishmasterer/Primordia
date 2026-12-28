# The party's goods

From the Civilization stage on a player has two inventories. **Personal** is Minecraft's own, untouched. **Party** is what their troops carry: goods
counted by kind, with no slots, as in an Applied Energistics network, and limited as Mount & Blade II: Bannerlord limits it. Rules: `core/civ/war/CarryRules`
(`CarryTests` in `./gradlew civTests`). What there is and how it is saved: `neoforge/civ/war/GoodsStore`. Who may use it and when: `PartyGoods`. The screen: `PartyGoodsMenu`,
`client/PartyGoodsScreen`. Tests: `PartyGoodsGameTests`. None of the numbers is playtested.

## Bannerlord's rule and ours

Bannerlord (read from its code): capacity = 10 + 20 per healthy man + 20 per spare mount
+ 100 per pack animal. Load up to -2% pace at full; over it a further -40% x excess / capacity. No hard limit. Beasts beyond one a man: -30% x excess / men.
Perks (bannerlorddb.com): Deeper Sacks +20% from pack animals, Energetic -20% overload penalty.

Ours is that divided by 20, so that the unit is **one Minecraft stack**. An item weighs 1 / its max stack size, a bundle's own rule. What has contents (shulker box,
bundle) weighs itself and all that is in it.

| Bannerlord | Here | Stacks |
| --- | --- | --- |
| Base 10 | the player | 1, or 5 with a Hauler body (2 pips, as saddlebags ask) |
| Healthy man 20 | each fit troop; hurt troops and captives carry nothing | 1 |
| Spare mount 20 | a hero beside the player; a horse or camel led along | 1 |
| Pack animal 100 | a hero with a Hauler body; a donkey, mule or llama with a chest, led along | 5 |
| Deeper Sacks | talent Full Bags | +20% from pack beasts |
| Energetic | talent Light Packs | -20% overload penalty |

- Pace: `PartyRules.pace` x (1 - 0.02 x min(1, load/cap) - 0.40 x max(0, load - cap)/cap). Beasts beyond one a troop slow it by Bannerlord's herd rule.
  Only the party is slowed, never the player.
- Ours, not Bannerlord's: nothing more goes in at **twice** the capacity, so that one troop in camp is no endless chest. Losing troops never removes anything.

## Where it is kept

- In a **player attachment** (`copyOnDeath`, versioned in `SaveFormats`), not in `primordia_armies`: a move between pockets and party then lies in one player file,
  so a crash can neither double nor lose it. What also touches world data (market money, Rations, spoils) has the same small crash window pockets have today.
- `GoodsStore`: a list of (prototype `ItemStack` of 1, `long` count, kept flag), same item and same components = same row. An entry that no longer decodes (a mod was removed) is
  kept as raw NBT and written back: decoded row by row, never the list as a whole, for a decode that throws would drop the attachment. Minecraft's own
  DataVersion is saved beside the rows, and items are upgraded with it. At most 512 rows, 32 KB a row and 1 MB in all, refused as they are put in. Weights are exact integers.
- Animals: entity NBT in the same attachment. "Bring animals along" takes those within 16 blocks that the leader tamed (a camel has no owner, so it has to be on their lead), with nothing in the chest and no rider; at most one for each fit troop; given back 8 at a time under a new UUID.
- `Party.food` stays where it is and is shown as the row Rations (64 to a stack, counted in the load). Dawn eats rations first, then food in the store that isn't
  marked Kept, cheapest first. While the leader is offline only rations are eaten: nothing touches the store of somebody who isn't on. "Food for n days" counts both.
- Its place is saved with it: a party's id or a town's. A party on its way home carries it, to be looked at only, until it arrives. A new party picks it up within
  `GATE` of that Hall and nowhere else. A town that is gone, or that the player has left: whatever is in it can be taken out anywhere, and nothing put in.
- Parties led by a hero have no store.

## Who can use it, and when

- Only the player who leads the party. Others get things by hand.
- Moves need the player alive, in the same dimension and within 64 blocks (`PartyRules.WITH`), and no battlefield. Further off it can only be looked at.
- No party (sent home, or all troops gone): it lies at the Hall. Things can be taken out within 96 blocks of it, and nothing put in. It goes along with the next party.
- Before Civilization nothing is shown. In Space it stays as long as there is a party.

## Death and defeat

- The player dies: pockets drop as Minecraft says, the party keeps its goods.
- The party is beaten: it keeps everything (decided 28 Dec 2026).

## What uses it

- How much can be taken from a won field is what the store has room for, up to twice the capacity.
- Spoils: goods go to the party's store, food to Rations. Crafted weapons stay in their own book.
- Market, bargains, city jobs and requests count and take from pockets, then from the party's goods when it is near. Kept rows are skipped. `PartyGoods.count` and `spend` do it for jobs; a market sees
  `PartyGoods.chest`, a chest with a stack in each place, so that it can try a trade on copies first (`MarketDesk.slots`).
- Vehicles and siege works are paid from pockets and chests only.
- Vehicle holds and creatures' saddlebags stay their own containers and are not part of the store.

## Screen and network

- Opened from the word **Party** over the inventory, beside **Personal**, and from **Goods** on the Party screen. It is a real `AbstractContainerMenu`: the 36 slots are vanilla's, the store
  is no slots. Client sends (row id, action, amount); the server checks everything again on the tick it arrives and moves only what both sides have. Row ids are per open menu.
- The list goes out in pages of at most 256 KB, contents of boxes left out, then only changed rows, whoever changed them (dawn, spoils, market).
- A click chooses a row, Shift takes a stack, the right button takes 1; what the pointer holds goes in where it is clicked. Shift on a slot of one's own puts it in. "Store all I carry" leaves the hotbar.
- An amount is held to 1 and what the row has; a row id is never used twice in a menu; reach, dimension, battle and being alive are asked at every action.

## Existing worlds

Nothing moves by itself. The store begins empty, and food the party has now is its Rations.
