# Primordia on an Android phone

The phone runs the whole game itself, in the ordinary [Zalith Launcher 2](https://github.com/ZalithLauncher/ZalithLauncher2) app.
We ship no launcher: each player installs Zalith from its own releases and signs in there with a Microsoft account that owns
Minecraft Java. Ours is one small file, the pack, which sets Zalith up and keeps Primordia the newest.
(The phone page of `docs/phone.md` is another thing: there a Mac runs the game and the phone shows it.)

No real phone has run this yet. The updater was tried on a NeoForge 21.1.268 server on Linux.

## The pack

`./gradlew phonePack` writes `build/distributions/primordia-phone.zip`, from `src/phonePack`. It is in the MCBBS format, the only one
Zalith reads that sets the memory. Checked in the source of Zalith 2.9.3:

- `mcbbs.packmeta`: Minecraft and NeoForge versions (from `gradle.properties`), 4096 MB for the game, Java arguments.
- `overrides/ZalithLauncher/version.config`: the renderer, MobileGlues by its id. Zalith takes only `renderer`, `driver` and `graphicsApi` from here.
- `overrides/options.txt`: view 8 and simulation 6, as in the shared world, 60 frames a second at most, plain graphics.
- `overrides/mods/primordia-updater.jar`: the updater.

A pack already on a phone is not changed by a newer one. So a new NeoForge version means everyone imports the pack again.

## The updater

NeoForge asks it for mods before it loads any (`PhoneModLocator`). It reads from `primordia-builds`:

- `latest.txt`: the first line is Primordia's jar, as for `Play Primordia.command`.
- `phone/mods.txt`: `<sha256>  <path>` for each jar. Primordia's line is its checksum. Any other line is one more mod for phones,
  under `phone/`: this is how to add one to every phone without a new pack.

Jars are kept in `primordia-updates/` in the game's folder. A new set is used only once all of it is downloaded and matches; until
then, and without internet, the last whole set is played. Old versions are deleted. If there is none at all, NeoForge's error screen
says to go online. Zalith turns NeoForge's loading window off, so the screen stays black while a new version downloads (about 90 MB).

Tests: `./gradlew phonePackTests` (part of `check`). To try it against another copy of the builds repository, start the game with
`-Dprimordia.phonePack.from=<address>`.

`tools/play/publish-build.sh` writes Primordia's line in `phone/mods.txt`. After a change to `src/phonePack`, copy the new pack to
`phone/primordia-phone.zip` in `primordia-builds`; the steps for players are next to it, in `phone/README.md`.
