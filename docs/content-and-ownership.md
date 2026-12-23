# Data-driven content and shared ownership

Added in 0.12.0 as groundwork for the Tribe stage and later ones.

## Content kinds

Every kind of data-driven content goes through one path, `neoforge/content/ContentPipeline`:

1. On server (re)load, each registered kind's folder `data/<namespace>/<kind>/*.json` is read, in registration
   order (slots, then abilities, then parts), so later kinds can use earlier ones.
2. Each file is decoded with the kind's codec. A bad file is reported and skipped.
3. The kind validates the whole set (core `ContentRegistry`), skips bad entries (a built-in with the same id
   comes back) and swaps the live set in one step.
4. The same JSON text goes to clients in one `SyncContentPayload`; they run steps 2 and 3.

`/primordia content` shows what each kind loaded and any problems.

To add a kind (outfits, huts, buildings, vehicles): write a codec, make a `ContentRegistry<T>` in core with a
validator, and call `ContentPipeline.register(ContentType.of("huts", HUT_CODEC, Huts.REGISTRY))` during mod
construction. Loading, /reload, client sync and the report then work with no further code.

### Part slots: `data/<ns>/slots/<name>.json`

```json
{"kind": "leg", "name": "Tentacle", "order": 20, "max": 4}
```

`kind` is the built-in slot whose shape, placement and gait rules the new slot borrows (mouth, eyes, leg, arm,
wing, fin, body, detail). `locomotion` defaults to the kind's. `max` caps parts of this slot on one body (mirrored
parts count twice); 0 means no cap of its own. Part files then use `"slot": "<ns>:tentacle"`. Built-in slots
can't be redefined.

In code, `PartSlot` is now a class: switch on `slot.kind()`, and compare with `slot.is(PartSlot.LEG)` when the
rule is about shape or movement.

### Abilities: `data/<ns>/abilities/<name>.json`

```json
{"name": "Pounce", "description": "Leap and bite.",
 "active": {"requires": "primordia:bite", "effect": "primordia:lunge", "cooldown": 60, "key": 0}}
```

Leave out `active` for a passive ability (something parts grant). An active one needs a passive in `requires`,
one of the coded effects (`primordia:lunge`, `primordia:roar`, `primordia:dash`; code can add more with
`ActiveAbilities.effect`), and a free key 0 to 3 (3 is taken by the built-in Spit). A file named like a built-in (`data/primordia/abilities/roar.json`)
retunes it. Part files naming an unknown ability still load, with a warning.

Adventures are content too: `data/<ns>/adventures/*.json` (`docs/adventures.md`).

## Designs players share

The Catalogue's shared shelf (`docs/catalogue.md`) holds share codes of creatures, vehicles and ships. A shared design is
never a content entry: it is read by its own codec each time and built under its editor's rules, parts and costs.

## Shared ownership

A creature's owner (`core/ownership/Owner`) is a player, a species or a settlement, saved on the creature as
`PrimordiaOwner` (e.g. `species:<uuid>`). Player-owned pets keep working as before through `TamableAnimal`.

- **Species**: every player in the species registry's `owners` set leads its members (orders, feeding, revive,
  editor). Members of one species, and of its settlements, are allies.
- **Settlement** (`core/ownership/Settlement`): a place a species lives, led through its species.
- **Offline**: all checks read world data (species registry, settlements, teams), never online players. Owned
  creatures never despawn. Species members don't count against a player's personal pack limit.
- **Roster** (`OwnershipData`, world data `primordia_ownership`, versioned): every owned creature with its
  owner and last position. When its chunk unloads, the roster keeps a full saved copy of the entity, so counts and
  populations work without loading chunks. Killed or discarded creatures leave the roster.

Op commands: `/primordia owner species|me|settlement <name>` (nearest creature you lead),
`/primordia settlement found <name>`, `/primordia settlement list`, `/primordia roster`.

## Editor core

`core/editor/EditSession<D>` is the part of an editor that doesn't know what it edits: saved design and draft,
undo and redo (`History<D>`), live drags as one undo step, and the design's `Rules<D>` for problems and cost.
`GenomeEditRules` plugs the creature validator into it; outfits, huts or vehicles supply their own rules.
