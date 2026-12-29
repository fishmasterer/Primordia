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
`_IDLE` (300 seconds, 0 for never), `_KEEP` (12 backups), and `PRIMORDIA_JAVA`.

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

(`--offline` is in Prism Launcher's current code; `--help` says whether an older one has it.) For Solo, leave `--server` out and open the
phone's own save. Join only after `start` has come back.

- **The name is the player.** The server knows somebody by their name alone: their creature, Nest, tribe and town hang on it. So the app keeps
  each phone's name and doesn't let two phones have the same one, or two that differ only in capitals (`Sky` and `sky` would be two players).
- A name has 3 to 16 letters, digits or underscores. Changing it later means starting as somebody new.
- If a name joins that is already in, the first one is put out. That is what a phone coming back after losing its signal needs.
- Minecraft is sold per person, so each friend should own the game even though the copies on the Mac start offline.

New players begin as in a world of their own. Whether they can hurt each other is `hostility` in `server/config/primordia-server.toml`,
which is `CO_OP` unless changed.

## The limit test

How many phones can one Mac host while a lot goes on? `limit-test --mod <jar> 4` starts another server, on a new world of its own on
the same port (stop the shared world first), and `PartyBench` runs it:

1. It builds a city, then writes `waiting` `for player 1`. Start the first copy of the game now, and the next each time it asks.
2. Everyone flies round over the roofs of the city with its people out: 45 seconds to settle, then a minute measured.
3. Everyone is in one battle of 300 a side, 200 of them on the field at once: a minute measured. Then it asks for the next player.

It takes about 4 minutes for each number of players and stops when done, or when nobody has come for 15 minutes. `server/party-bench.jsonl` has a
line for each thing it does. A `measured` line has the server's ticks for that minute, and `from` and `to` in ms since 1970, so that the Mac's
load and the stream can be laid beside it. For the games' side start each copy with `-Dprimordia.frameLog=<file>`: a line a second of
time, frames a second, the longest wait for a frame in ms, and whether it is in a world.

`STAND_INS=1` in front makes the players up, which tries the server's side without a game.
