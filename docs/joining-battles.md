# Taking a side between two lords

When two rival lords at war are about to fight and a town is at war with one of them, its players near may fight beside the other. It
is then a battle on a battlefield (`docs/battlefields.md`) with both lords in it in person (`docs/leaders.md`, "On the field"). This
is part of a larger plan (https://claude.ai/artifact/BGCJg7oZnqnbSsHq9ETqTR). None of the numbers is playtested. Thanks are measured against the 5 a city gives whoever beats a lord that threatened it (`Thanks`): a battle beside a lord is worth about that, a city stormed with him up to twice as much.

Code: `Roamers.clash` and `Roamers.waits` (the wait), `LordMeetings.offer`, `join` and `sides` (who may, and the battle),
`LordMeetings.rides` (another town coming to it), `FieldLedger.Allied` and `FieldForce.with` (one side of two kinds of army),
`AfterBattle.won` (the lord's part of the loot, and each town's money), `FieldBattle.struck` (players' blows). Game tests:
`GarrisonGameTests.aTownFightsBesideALord` and `townsTakeOppositeSidesBetweenLords`. Server setting `joinRivalBattles` (on; needs `townWars`).

## The wait

Two lords who would fight now (`docs/wars.md`, "Lords in a war") wait 30 seconds first if a player who may take a side is within 96
blocks. Those players are told who is about to fight whom, with a line to click (`/town join`). The lord they may help also offers
**Fight beside them** when spoken to. With nobody such near, or when the time is up, the two settle it as ever, by `UnseenFight`.
They wait once: for 5 minutes after it they ask nobody again.

## Who may

| The town and the two sides | |
| --- | --- |
| At war with one of them, in a war that goes on | may fight beside the other |
| At war with both, or with neither | stays out |
| In a ruler's service | his wars are the town's, so it fights beside his lords |
| A player with no town, or with no army that can fight with them | stays out |

It takes a battlefield: six a side and sixteen in all, and room for one. Otherwise the player is told there is no room, and the
lords settle it without them.

## The battle

- The player's army and the lord's party, with the lords who stand beside him, are one side. The other lord and those beside him
  are the other. Everybody fights in their own body and colours.
- The player orders their own groups and sounds the horn. The lord's troops are nobody's to order: their captains run them.
- Friends of the player's town may ride in until the horn, as into any battle of theirs.
- Nobody of either party settles anything else meanwhile (`LordMeetings.inBattle`).
- **Leaving is losing** for the player: their army's loss, no thanks and no loot. For the two lords it was never fought out: they
  are let go, and settle it by the sum at once if they still stand face to face.

## Other towns, and opposite sides

Once one player has taken a side, the battle is open to others near until the horn, like any battle is to friends:

- **Players of the same town** ride in as ever (`/town ride`), on their town's side.
- **Players of another town** are told of it and come with `/town join`, on the side their own town's wars give them by the table
  above. So two towns at war with the same lord stand together, and a town at war with the lord the first one helps stands
  against them, beside the other lord.
- Each one's troops fight for real, and each player orders only their own. The horn is the first player's.
- **Players' own blows** at each other land only if their two towns are at war with each other (rivals, either way) and the
  server lets players harm each other. Otherwise they do nothing, as between friends. Their troops fight all the same.
- A lord who is at war with a town and finds its army near comes at it as ever. Whoever he has caught can't take a side.

## What comes of it

- **Loot and captives** are shared by what each one's troops who stood on the field were worth (`docs/loot.md`, "With friends").
  The lord's part of everything, the money too, is his and gone with him. Money goes to each winning town's own fund by what
  its players' troops were worth. A lord's fallen troops, and what he carried, are loot for whoever beat his side.
- **The lord's city and his ruler's** think 3 to 8 better of the town, by how much of the side's strength was the town's as it
  began; half of that when they lost together.
- **The other lord's city** thinks 3 worse of the town.
- Both hold for every town that came, each by the side it stood on, and each town is told what came of it.
- **The wars.** What each party lost counts for the war between the two sides, and what the enemy lost counts for the town's war
  with them too.
- **A beaten enemy leader** who went down and lives is the town's captive. The lord fought beside, beaten, goes home or into hiding
  as after any lost fight.

## A siege

A town can besiege a city that rival lords besiege too (`docs/sieges.md`, "Lords who besiege"), if it is not at war with those
lords. Code: `SiegeAllies`, with `LordSieges.may` (both camps stand), `Stormers.lend` (their troops in the assault) and
`Sieges.win` (whose the city is). Game test: `SiegeGameTests.lordsStormBesideATown`.

- **Both camps stand.** The town plants its War Banner and builds its camp as in any siege of its own. The lords' camp stays
  where it is, and lords may come to a city the town already besieges. Before this, a town's siege sent the lords away.
- **The town's assault.** When the town sounds it, every lord before the city sends his troops in with the town's. They are
  real bodies in their side's colours, run by themselves like a party whose leader is not there, and they share the places of
  the assault with the town's (`docs/sieges.md`, "Reserves"). The town is told who storms with it, and with how many.
- **Meanwhile** those lords do nothing else: their own assault by the sums stops, nothing is built or weighed at their camp, and
  no other lord fights them on the road.
- **Who falls** in it is the lord's loss, some for good and some hurt, as in any fight of his, and counts for his war with the city.
- **Called off or beaten off,** the lords have their troops again and both camps stand.
- **Won,** the city is the lords' side's, as if they had taken it themselves (`docs/sieges.md`, "Taken"). The town has no say in
  what becomes of it. It gets a part of the spoils first: a fifth of the city's stock and purse, times the share of all who
  stormed that were the town's own. The lord's city and his ruler's think 5 to 12 better of the town, by that same share. It
  counts as a city taken in the town's own war, and as a siege won.
- **If the lords storm by themselves** while the town is in camp and take the city, the town's siege is over and it is told so.
  The lords decide that by their own weighing, as ever; the town can be first by sounding its assault.
- If no lord is left before the city when the walls are won, it is the town's, as after any siege of its own.
- A restart calls the assault off, as it does any, and the lords have their troops as they were.

Not in it yet: the lord himself on the walls, orders for his troops, and the lords' engines in the town's assault.

## Defending a city

A town that fights a lord who has come to besiege or raid a city has that city's garrison beside it, if the town is not at war
with the city itself. Code: `LordMeetings.start` and `sally` (the garrison as a force, its record `Sally`),
`SiegeAllies.besieges` and `garrison`. Game test: `GarrisonGameTests.aGarrisonComesOutBesideATown`.

- It begins as any fight with a lord does (`docs/roaming-parties.md`): the town is at war with him, and the player speaks to
  him and chooses to fight, or he comes at them. He counts as before the city while he is within its reach and came for it,
  also when he has turned to face the player or to run from them.
- **Everybody of the garrison at home who can fight comes out,** in the city's own bodies and colours, and is one side with
  the player's army. The player is told how many. Their captains run them; the player orders only their own.
- **It takes a battlefield** (six a side, sixteen in all, and room for one). A fight too small for one is fought where they
  stand, without the garrison, as before.
- **Who falls of the garrison** is the city's loss at once: dead, or hurt for 2 days.
- **Loot** is shared by what each one's troops were worth; the garrison's part is the city's and not handed out.
- **Won,** the lord goes home beaten, so his camp is lifted if he was the last before the city, and the city thanks the town
  as it does anybody who beats a lord that threatened it (`Thanks`, `docs/roaming-parties.md`).
- While a player fights the lords of a camp, nothing is weighed or built there and no assault of theirs goes on.

Not in it: standing on the walls while the lords storm them. Their own assault is still settled by the sums
(`docs/sieges.md`, "Lords who besiege"), so a town defends a city by beating the besiegers in the field.

## Not built yet

Joining alone without troops, a share of the loot that the lord carries home in his pack, and fighting on the walls of a
city that lords storm. The rule for players'
blows is tested only between towns that are not at war.
