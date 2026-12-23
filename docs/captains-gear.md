# Captain's gear (Spore parity F2)

What a captain wears on foot, as Spore's captain outfits do. Numbers are in `core/voyage/GearRules`, the game side in
`neoforge/voyage/CaptainGear`, the look in `core/anim/GearMesh`, the client in `client/GearClient`.

Three slots beside vanilla armour, never in place of it. The weapons of Spore's captains are body parts here (the space
weapon parts: beam organ, stun gland and the rest), so gear has no weapon slot.

| Slot | Piece | Tier I / II / III | Badge |
| --- | --- | --- | --- |
| Shield | Shield Band | takes 4 / 6 / 8 damage after armour, then fills a point a second after 10 quiet seconds | Planets surveyed |
| Movement | Jump Pack | 1 / 1 / 2 jumps in the air, the second tier's higher | Waymarks taken |
| Movement | Glider | hold Jump to sail at 5.6 / 6.8 / 8 blocks a second | Planets landed on |
| Movement | Striders | sprint 10 / 15 / 20% faster | Relic sets |
| Helper | Mender | heals you and friends within 6 blocks by 4 / 6 / 8, every 60 / 50 / 40 s | Species surveyed |
| Helper | Pack Caller | brings your pack to you with Speed and Resistance I for 10 / 12 / 15 s, every 90 / 75 / 60 s | Apexes dealt with |

## Getting it

- **Badges**: each tier of a badge gives that tier of its piece, once. It improves the one you wear or carry, or comes as an
  item. Badges earned before this was built count.
- **Adventures** (`docs/adventures.md`): the first time a captain finishes some of them, the next tier of a piece, up to tier II.
- **Crafting**: tier I from six pieces of any planet [minerals](minerals.md) and a few things from home, and tier II from tier I,
  two diamonds and three pieces each of two minerals, so it takes two kinds of planet. Tier III is never crafted.
- **Empires**: the Shipyard topic sells one kind for each temperament, tier I at a standing of 20 and tier II at 40, for 1
  and 2 licences' money. Tier III is only earned: the item names its earner and fits nobody else.

## Wearing it

Use a piece to put it on, or press its slot left of the armour in the survival inventory, which also takes it off. It shows
on the body, of any size, with or without legs, and its trim shows the tier. It stays on through death, so nobody is
robbed of it. A small row right of the hotbar shows the shield's charge, the jumps left and the helper's rest. The power key
uses the helper on foot (aboard a ship it is the ship power); there is no new key.

## Rules

- A shield doesn't stop what armour doesn't (hunger, magic, the void). Another player's blow, or their creature's, passes
  it unless the server's `creaturePvp` is on, so gear never decides a duel the server hasn't asked for.
- Nothing in the movement slot works in a ship's rooms, a seat, water or the Tide Pool.
- A shield starts empty when it is put on, and a helper's rest is kept through a swap or a log-out.
- The client moves its own player; the server counts the jumps and decides what a fall costs. An air jump breaks at most 8
  blocks of a fall; only the glider brings you down from any height.
- A Mender heals the wearer, teammates and their creatures, never someone the wearer is trading blows with. A Pack Caller adds
  no damage.

Save: player attachment `primordia:captain_gear` (format `captain_gear` v1).
