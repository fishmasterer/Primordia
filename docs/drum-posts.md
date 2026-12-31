# Drum posts

Redstone at an Alarm Drum calls the tribe to that drum, so Minecraft's sensors decide where its people fight. A wire warns and steers;
it makes nobody stronger. Rules: `core/tribe/DrumRules`; in the world: `neoforge/tribe/DrumPosts`, `Tactics.post`, `AlarmDrumBlock`.
Nothing is needed: a tribe with a drum and a guard still gets its line before the Totem when a raid is announced.

| | In a raid | With no raid on |
| --- | --- | --- |
| What calls | A new signal, or a blow by the tribe's side | A new signal, or a blow with a foe within 24 blocks |
| Who comes | Every grown member within 64 blocks, with a weapon | Guards within 64 blocks and kin within 32. Their order stays Work |
| Where | 2 blocks outside the drum, 14 from the Totem at most, facing out. A drum within 6 blocks of the Totem means the Totem | The same |
| Until | No raider is within 24 blocks of the line, or one is nearer the Totem than the line is and 8 from it. Before they arrive, a wire's call lasts 15 s, a blow's until they come | 15 s, or longer while a foe that one of them can see is within 12 blocks, 60 s at most |

- **The chief's word first.** A wire moves nobody who follows, charges or holds a place for the chief.
- **Nobody leaves a foe** within 8 blocks for another drum.
- **Called for nothing**, a drum isn't heeded for 30 s, then 60, 120 and 240; a call with a foe there clears that. One message a day says which drum.
- **Every signal calls the same**, however weak. That won't change: a later part gives each drum a setting for how many come.
- **More signals at a drum that is already calling do nothing.** A later part gives Charge an input of its own.
- **Raids that hold a line** form it 8 blocks beyond the tribe's when that stands on their side (22 from the Totem at most).
- **Signals out.** The called drum gives 15 while its call lasts; any blow gives a one-second pulse; a comparator reads 15 from every drum
  while the tribe is at arms. Until 0.46 every drum gave 15 through the whole alarm, which left them deaf to a second wire. A drum
  that gives a signal listens to none, and what is left in its wires as it stops is no call.
- In a town the drums do nothing without a tribe raid: towns have their own bell.
- **Saves.** Calls last seconds and aren't saved. The drum has one more block state, `triggered`.
- Not played yet: every number here is from a design review.
