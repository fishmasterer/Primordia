# Planet tools: changing a planet from the ship

Tools on the ship's belt that work on the planet below. They are belt tools like any other (`ShipPart`, `BeltRules`,
`ShipTools`): the pilot or the operator uses them, and they cost energy.

## Air and heat

| Tool | Gauge | What is seen |
| --- | --- | --- |
| Cloud seeder | air up | clouds gather and it rains for a minute |
| Vaporiser | air down | a shimmer, and the clouds burn off |
| Ember strike | heat up | 14 small meteors fall and glow |
| Frost comet | heat down | an ice comet breaks up into snow |

The rules are in `Climate` (`Push`, `pushed`, `refusal`), the world side in `ClimateTools`.

- One use moves the gauge 4, which is two dawns of one device, and takes 0.8 energy. On its way to 50 a push stops there.
- A team can push each gauge of each planet once a day. The day is the world's, so it is free again at dawn. It is saved with
  the climate (`Pushes`, in `primordia_voyage` v6). A crew member with no town pushes for the ship owner's town.
- Tools push, living things hold. A push doesn't reset the days counted without life, so a planet pushed past what its rows
  hold slips back as it does with devices.
- While another team has a colony on the planet, a push away from 50 is refused, as it would undo their work. In a war with
  every such team, and with someone of each online, it goes through.
- A push that lowers the planet's level is a deed empires hear of (`EmpireDeeds.WORLD_LOWERED`), whoever lives there.
- They open at rank 3. A Builder or Warden empire that likes your town (standing 20) sells each one's licence sooner, for 32
  credits, under Ship tools in its Shipyard. The tool still costs its items at the pad.
- The show is particles and sound only: no block changes and nothing is hurt.
