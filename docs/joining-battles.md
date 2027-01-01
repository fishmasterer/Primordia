# Taking a side between two lords

When two rival lords at war are about to fight and a town is at war with one of them, its players near may fight beside the other. It
is then a battle on a battlefield (`docs/battlefields.md`) with both lords in it in person (`docs/leaders.md`, "On the field"). This
is the first part of a larger plan (https://claude.ai/artifact/BGCJg7oZnqnbSsHq9ETqTR): sieges, allies and players on opposite
sides come later. None of the numbers is playtested.

Code: `Roamers.clash` and `Roamers.waits` (the wait), `LordMeetings.offer`, `join` and `sides` (who may, and the battle),
`FieldLedger.Allied` and `FieldForce.with` (one side of two kinds of army), `AfterBattle.won` (the lord's part of the loot). Game
test: `GarrisonGameTests.aTownFightsBesideALord`. Server setting `joinRivalBattles` (on; needs `townWars`).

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

## What comes of it

- **Loot and captives** are shared by what each one's troops who stood on the field were worth (`docs/loot.md`, "With friends").
  The lord's part of everything, the money too, is his and gone with him.
- **The lord's city and his ruler's** think 5 to 15 better of the town, by how much of the side's strength was the town's as it
  began; half of that when they lost together.
- **The other lord's city** thinks 5 worse of the town.
- **The wars.** What each party lost counts for the war between the two sides, and what the enemy lost counts for the town's war
  with them too.
- **A beaten enemy leader** who went down and lives is the town's captive. The lord fought beside, beaten, goes home or into hiding
  as after any lost fight.

## Not built yet

Joining alone without troops, allied towns riding in, players on opposite sides, a share of the loot that the lord carries home in
his pack, and sieges.
