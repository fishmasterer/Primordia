# The world several phones share

One Primordia world, like a realm, that several phones are in at once ([phone.md](phone.md) has how one phone plays). It is a server
without a picture on the owner's Mac, and each phone's copy of the game joins it there. Whoever would rather play alone opens their own
save as before; the two have nothing to do with each other.

Nothing outside that Mac can reach the server: it listens on 127.0.0.1 only, that is written again before every start, and a start that
finds it open wider stops it. That is also why it can take players at their word about who they are (below).

## Running it

`tools/shared-world/shared-world.sh`, by hand or from the Mac app. It needs Java 21 (it finds the one Prism Launcher brings).

| Command | What it does |
| --- | --- |
| `setup --mod <jar> --accept-eula` | Once. Gets NeoForge's server and puts the mod in. The flag is the owner's yes to Minecraft's EULA |
| `start [--mod <jar>]` | Backs the world up, starts it, and comes back when it can be joined, printing its status. Fine to call when it already runs. Pass the same jar the phones' copies have, so that both are always the same version |
| `stop` | Saves and stops |
| `status` | One line of JSON, below |
| `backup`, `backups`, `restore <name>` | Only while it is stopped. A restore first backs up the world as it is |
| `limit-test --mod <jar> [players]`, `limit-test-stop` | The limit test, below |

It exits with 0 when it worked, 1 when it failed, 2 for wrong use, 3 when it isn't set up, 4 when it must be stopped first, and says why
on stderr. Settings are environment variables: `PRIMORDIA_SHARED_DIR` (`~/primordia-phone/shared-world`), `_PORT` (47700), `_MEMORY` (4G),
`_IDLE` (300 seconds, 0 for never), `_VIEW` and `_SIMULATION` (8 and 6 chunks, below), `_KEEP` (12 backups), and `PRIMORDIA_JAVA`.

**Status.** `state` is `not_set_up`, `stopped`, `starting`, `ready`, `stopping`. From `ready` on there are `players` (names), `tickMs` (of the
50 there are: above that the world runs slow), `memoryMb`, `emptySeconds`, `port` and `at` (ms since 1970, written every 2 seconds). The
server writes it (`phone/SharedWorld`), so nobody needs to read its log.

**Stopping.** It saves and stops by itself once nobody has been in for 5 minutes, also if the app that started it is gone. A start while it
is stopping waits and starts it again.

**Saves.** The game saves every 5 minutes and on stopping. A backup of the whole world is made at each start if anybody has played since the
last one, and the 12 newest are kept. If a backup can't be made, the world isn't started.

## Joining

Each phone has its own copy of the game, in a folder of its own: two running games can't share one. A copy joins with

```
prismlauncher --launch "<that phone's instance>" --offline "<player name>" --server 127.0.0.1:47700
```

(`--offline` came with Prism Launcher 10.0.0. Without it, start the game's Java directly with `--username <name>
--quickPlayMultiplayer 127.0.0.1:47700`: the same player to the server.) For Solo, leave `--server` out and open the
phone's own save. Join only after `start` has come back.

- **The name is the player.** The server knows somebody by their name alone: their creature, Nest, tribe and town hang on it. So the app keeps
  each phone's name and doesn't let two phones have the same one, or two that differ only in capitals (`Sky` and `sky` would be two players).
- A name has 3 to 16 letters, digits or underscores. Changing it later means starting as somebody new.
- If a name joins that is already in, the first one is put out. That is what a phone coming back after losing its signal needs.
- Minecraft is sold per person, so each friend should own the game even though the copies on the Mac start offline.

New players begin as in a world of their own. Whether they can hurt each other is `hostility` in `server/config/primordia-server.toml`,
which is `CO_OP` unless changed.

## When nobody is at the phone

Only in the shared world (`phone/Resting`), nothing but another player can hurt somebody, and no creature goes for them:

- **from joining until they first walk, hit or use something**, for a minute at most, as the game may be in before its picture is on the phone;
- **while their phone is away**, for 6 minutes at most. The app says so (`away` in [phone.md](phone.md)). Their character stays in the world, and the app closes
  the game after 5 minutes;
- **when the phone is back**, for 10 seconds or until they do something.

Another player still can, where the world's `hostility` lets them, so that nobody gets out of a duel by switching their phone off.

## The limit test

How many phones can one Mac host while a lot goes on? `limit-test --mod <jar> 4` starts another server, on a new world of its own on
the same port (stop the shared world first), and `PartyBench` runs it:

1. It builds a city, then writes `waiting` `for player 1`. Start the first copy of the game now, and the next each time it asks.
2. Everyone flies round over the roofs of the city with its people out: 45 seconds to settle, then a minute measured.
3. Everyone is in one battle of 300 a side, 200 of them on the field at once. The armies march for a minute or two; once they have met everyone goes slowly round the thick of it, looking in: a minute
   measured. `troopsInView` says how many were on each player's screen, worked out from where they stood, and
   `troopsFighting` how many had a foe in reach. The round is `failed`, and `wrong` says why, if the armies never met or anybody had fewer than 30 in view. Then it asks for the next player.

It takes about 5 minutes for each number of players and stops when done, or when nobody has come for 15 minutes. `server/party-bench.jsonl` has a
line for each thing it does. A `measured` line has the server's ticks for that minute, and `from` and `to` in ms since 1970, so that the Mac's
load and the stream can be laid beside it. For the games' side start each copy with `-Dprimordia.frameLog=<file>`: a line a second of
time, frames a second, the longest wait for a frame in ms, whether it is in a world, and how many entities the last frame
really drew. Lay that beside `troopsInView`: a battle where a game drew only a few is not a battle measured.

`STAND_INS=1` in front makes the players up, which tries the server's side without a game.

### What it found

The spare Mac (M4, 16 GB) on 29 Dec 2026, Primordia 0.45.0, over the city, with view 10 and simulation 8. Each phone's picture was 720 lines high.

| Phones | Frames a second, the worst phone | Graphics chip | Server's tick (of 50 ms) | Memory free |
| --- | --- | --- | --- | --- |
| 1 | 58 | 39% | 5.6 ms | 78% |
| 2 | 58 | 83% | 9.6 ms | 69% |
| 3 | about 50, dipping to 36 | 91% | 29 ms | 49% |
| 4 | about 22 | 82% | 93 ms, the world at under half speed | 30% |

- **Two phones run well, three sometimes, four don't.** The graphics chip is what runs out. A 1,200-line picture costs nearly the same (43% for one phone), so
  what is in view counts and not its size. That is why the shared world now shows 8 chunks and has creatures living in 6; what this gains is not measured yet.
- The server by itself costs the same for 1 to 4 players (made-up ones, in the cloud). On the Mac it slows because the games take the processor from it.
- The battle was not measured fairly: the test looked at it before the armies had met. It waits for that now.
