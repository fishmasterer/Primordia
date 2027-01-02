# The Catalogue (Spore parity F1)

The Journal's Catalogue, under **Story**, is our Sporepedia: a card for everything a player has met or made. Rules are in
`core/journal/Catalogue`, the server side in `neoforge/voyage/Catalogues`, the page in `client/JournalCatalogue`.

## What gets a card

A client is only ever sent cards for what its player has met or made, so nothing is given away early.

| Kind | How it gets a card | Kept in |
| --- | --- | --- |
| Creature | Bodies you wore, and species in your journal | the journal |
| Ship, vehicle | Within 64 blocks and in sight, or yours (hangar and town blueprints too) | the Catalogue |
| Outfit | Two or more Hide pieces on you or anyone in sight within 16 blocks | the Catalogue |
| Hut, building | A finished one of any tribe or town, or a rival city's, within 24 blocks | the Catalogue |
| Planet, star | Landed on; charted by your team | the planets page; the galaxy map |
| Empire | Your town has dealt with it | relations |
| Relic | Found by your team | relics |

Players are looked over every 2 seconds, and buildings only once they have walked 8 blocks on. The tab is sent without
design codes; a card's code comes when it is opened, so a full shelf stays far under the message limit. World data `primordia_catalogue` (save format `catalogue` v1) holds each player's
cards and favourites, and the shelf. It keeps 60 cards of a kind; past that the oldest goes that is neither yours nor a
favourite. An outfit's card is its wearer's, and changes with what they wear. A design met twice is one card: its id is a hash of its share code. Rival tribes' camps get no hut cards, as
their huts aren't built from the blueprints ours are.

## What a card does

The thing itself, turning (drag it), its numbers, who made it, where and when. Then, by kind:

- Any card: add it to your favourites (100 at most).
- A creature, vehicle or ship you made, or one on the shelf: copy its share code.
- A creature: keep it among your designs for the editor. A ship: write a Ship Plan on a sheet of paper, under its
  maker's name.

Every design is then built under its own editor's rules, parts and costs. Outfits have no code: they are armour, made on
a crafting table.

## The shared shelf

A list of designs for the whole server. Nothing is on it until its maker presses Share. Rules:

- Only a creature, vehicle or ship you made; the client names a card and the server uses its own copy.
- 20 a player, one a minute, and 200 for the whole server. A full shelf drops the oldest design of whoever has the most. Names pass the server's text filter, as chat does. Where it was seen is left off.
- Its maker or an operator can take it down (an operator's is logged).
  `/primordia shelf clear <player>` takes down everything a player shared.
- The server option `sharedShelf` turns it off: nothing can be shared and nothing is sent. What was on it is kept.
- Where no other player's creature can come to a city's championship, creatures from the shelf are its guests ([championships.md](championships.md#guests)).

`-Pshots=catalogue` takes a picture of one card of each kind from the title screen; the release scene has it too.
