# Talking to a city's people

As in Bannerlord, everybody in a rival city can be talked to. The governor and the market keeper have pages of their own
(`docs/city-dealings.md`); this is about the rest: those at work in the wards, the guards at its door and the people in the street.
Rules: `core/civ/rival/FolkTalk`. World side: `neoforge/civ/rival/CityFolk`. The screen is the governor's, `client/CityTalkScreen`.

Use somebody at work or a door guard with anything in hand, and a citizen in the street with an empty one. Nobody talks during a siege.

| Who | What they are good for |
| --- | --- |
| Stall-holder, smith, farmer, mason | Opens the city's market, with the keeper's prices, stock and purse |
| Smith | Also which weapons the city has ordered, and what they pay |
| Soldier, door guard | The city's recruits, as at the governor |
| Porter | Takes a crate for the town's trade route |
| Shrine keeper | Takes a candle, one a day from each town: whoever lit it heals for 60 seconds, and the city thinks 2 better of the town |
| Citizen | Says something about the city at once. May ask to come home with you (`docs/city-sheet.md`) |
| Everybody | News, and the way to the governor, the market and each trade |

- **News** comes from `CrowdTalk`. Three different people in a day and the town knows the city's numbers for 10 online days; people at work count.
- **Help wanted.** Each online day one worker of a city asks a town for a few things of their trade (`RequestRules`), and everybody else says who it is.
  It is asked in cities the town holds, and in those nobody else holds that aren't hostile to it. It pays a lot of the city's speciality, and
  loyalty +3 in a held city or standing +3 in another.
- **A hostile city's** people warn you off. They take no candle, ask for no help and trade nothing, by the rules those things have anyway.
- The day of the last candle is kept in the standing's progress under `folk`, so the save format is unchanged.
