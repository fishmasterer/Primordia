#!/usr/bin/env python3
"""Builds Primordia's sounds.json, subtitles and PrimordiaSounds.java from tools/sounds/events.py.

    python3 tools/sounds/build_sounds.py            # regenerate the three outputs
    python3 tools/sounds/build_sounds.py --rewrite  # also move the call sites listed in events.SITES (done once)

Vanilla variants are expanded to the files of the vanilla event they name, read from the game's own sounds.json
(downloaded once from Mojang's asset servers into ~/.cache/primordia-sounds). No vanilla audio is copied.
"""
import json
import pathlib
import re
import sys
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import events  # noqa: E402

ASSETS = ROOT / "src/main/resources/assets/primordia"
JAVA_ROOT = ROOT / "src/main/java/dev/primordia/neoforge"
OUT_JAVA = JAVA_ROOT / "sound/PrimordiaSounds.java"
VOICE_JAVA = ROOT / "src/main/java/dev/primordia/core/voice/Voice.java"
CACHE = pathlib.Path.home() / ".cache/primordia-sounds"


def mc_version():
    for line in (ROOT / "gradle.properties").read_text().splitlines():
        if line.startswith("minecraft_version="):
            return line.split("=", 1)[1].strip()
    raise SystemExit("no minecraft_version in gradle.properties")


def fetch_json(url):
    with urllib.request.urlopen(url) as r:
        return json.load(r)


def vanilla_sounds():
    version = mc_version()
    path = CACHE / f"sounds-{version}.json"
    if not path.exists():
        CACHE.mkdir(parents=True, exist_ok=True)
        manifest = fetch_json("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json")
        url = next(v["url"] for v in manifest["versions"] if v["id"] == version)
        index = fetch_json(fetch_json(url)["assetIndex"]["url"])
        h = index["objects"]["minecraft/sounds.json"]["hash"]
        with urllib.request.urlopen(f"https://resources.download.minecraft.net/{h[:2]}/{h}") as r:
            path.write_bytes(r.read())
    return json.loads(path.read_text())


def entries(vanilla, source):
    """The sound entries of a vanilla event, as dicts with name/pitch/volume/weight/attenuation."""
    if source.startswith("primordia:"):
        f = ASSETS / "sounds" / (source.split(":", 1)[1] + ".ogg")
        if not f.exists():
            raise SystemExit(f"missing sound file {f}")
        return [{"name": source}]
    if source not in vanilla:
        raise SystemExit(f"no vanilla sound event {source}")
    out = []
    for s in vanilla[source]["sounds"]:
        s = {"name": s} if isinstance(s, str) else dict(s)
        if s.get("type") == "event":
            out += entries(vanilla, s["name"].removeprefix("minecraft:"))
            continue
        if ":" not in s["name"]:
            s["name"] = "minecraft:" + s["name"]
        out.append(s)
    return out


def r(x):
    return round(x, 3)


def definition(vanilla, path, variants, opts):
    sounds = []
    for source, pitch, volume, weight in variants:
        files = entries(vanilla, source)
        spreads = events.SPREAD if opts.get("spread") else (1.0,)
        each = max(1, round(weight * 12 / (len(files) * len(spreads))))
        for f in files:
            for s in spreads:
                e = {"name": f["name"]}
                v = f.get("volume", 1.0) * volume
                p = f.get("pitch", 1.0) * pitch * s
                if abs(v - 1) > 1e-6: e["volume"] = r(v)
                if abs(p - 1) > 1e-6: e["pitch"] = r(p)
                w = f.get("weight", 1) * each
                if w != 1: e["weight"] = w
                att = opts.get("attenuation_distance", f.get("attenuation_distance"))
                if att: e["attenuation_distance"] = att
                if f.get("stream") or opts.get("stream"): e["stream"] = True
                sounds.append(e)
    return {"subtitle": "subtitles.primordia." + opts.get("subtitle_key", path), "sounds": sounds}


def voice_ids():
    """Every vanilla id the voice code plays, with the slot it is first used for (for its subtitle)."""
    src = VOICE_JAVA.read_text()
    slots = ["idle", "call", "roar", "growl", "hurt", "death", None, None, "bite", "eat", "happy"]
    order = ["call", "roar", "growl", "idle", "hurt", "death", "bite", "eat", "happy"]
    found = {}
    for m in re.finditer(r"new Timbre\((.*?)\);", src, re.S):
        args = [a.strip() for a in m.group(1).split(",")]
        for slot, a in zip(slots, args[1:]):
            if slot and a.startswith('"minecraft:'):
                found.setdefault(a.strip('"'), set()).add(slot)
    pick = {i: min(s, key=order.index) for i, s in found.items()}
    for name, slot in (("DANCE_SOUND", "dance"), ("FLARE_SOUND", "flare"), ("GLOW_SOUND", "glow"), ("SNIFF_SOUND", "sniff")):
        m = re.search(name + r'\s*=\s*"(minecraft:[a-z0-9_.]+)"', src)
        pick.setdefault(m.group(1), slot)
    return dict(sorted(pick.items()))


def build():
    vanilla = vanilla_sounds()
    sounds, subtitles = {}, {}
    for const, (path, subtitle, variants, opts) in events.EVENTS.items():
        d = definition(vanilla, path, variants, opts)
        sounds[path] = d
        subtitles[d["subtitle"]] = subtitle
    for vid, slot in voice_ids().items():
        path = "voice." + vid.split(":", 1)[1]
        key = "subtitles.primordia.creature." + slot
        sounds[path] = {"subtitle": key, "sounds": entries(vanilla, vid.split(":", 1)[1])}
        subtitles[key] = events.VOICE_SUBTITLES[slot]
    (ASSETS / "sounds.json").write_text(json.dumps(sounds, indent=2) + "\n")
    write_lang(subtitles)
    write_java()
    print(f"{len(events.EVENTS)} events, {len(sounds) - len(events.EVENTS)} voice events, {len(subtitles)} subtitles")


def write_lang(subtitles):
    lang = ASSETS / "lang/en_us.json"
    lines = [l for l in lang.read_text().rstrip().splitlines() if '"subtitles.primordia.' not in l]
    assert lines[-1] == "}"
    body = lines[:-1]
    body[-1] = body[-1].rstrip(",") + ","
    new = [f' {json.dumps(k)}: {json.dumps(v, ensure_ascii=False)},' for k, v in sorted(subtitles.items())]
    new[-1] = new[-1].rstrip(",")
    lang.write_text("\n".join(body + new + ["}"]) + "\n")
    json.loads(lang.read_text())


def write_java():
    fields = []
    for const, (path, subtitle, _, _) in events.EVENTS.items():
        fields.append(f"    /** {subtitle}. */\n    public static final DeferredHolder<SoundEvent, SoundEvent> {const} = register(\"{path}\");")
    OUT_JAVA.parent.mkdir(parents=True, exist_ok=True)
    OUT_JAVA.write_text(JAVA.replace("%FIELDS%", "\n".join(fields)))


JAVA = '''package dev.primordia.neoforge.sound;

import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.Primordia;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Primordia's own sound events. Each has its own subtitle and its own entry in assets/primordia/sounds.json, so a
 * resource pack can change any of them without touching vanilla sounds.
 * <p>Generated by tools/sounds/build_sounds.py from tools/sounds/events.py: edit those, not this file.
 */
public final class PrimordiaSounds {
    private PrimordiaSounds() {}

    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, Primordia.MODID);

%FIELDS%

    static {
        // Creature voices: one event per vanilla sound the voice code plays, with a creature subtitle.
        for (String id : Voice.allSounds()) if (id.startsWith("minecraft:")) register(voicePath(id));
    }

    /** The event that plays a voice sound: "minecraft:entity.fox.screech" becomes "voice.entity.fox.screech". */
    public static String voicePath(String vanillaId) {
        return "voice." + ResourceLocation.parse(vanillaId).getPath();
    }

    private static DeferredHolder<SoundEvent, SoundEvent> register(String path) {
        return SOUNDS.register(path, () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, path)));
    }

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }
}
'''


def rewrite():
    pat = r"(?:net\.minecraft\.sounds\.)?SoundEvents\.{tok}(?:\.get\(0\))?(?:\.value\(\))?(?![A-Z_0-9])"
    by_file = {}
    for f, line, tok, const in events.SITES:
        by_file.setdefault(f, []).append((line, tok, const))
    for f, sites in by_file.items():
        p = JAVA_ROOT / f
        lines = p.read_text().split("\n")
        for line, tok, const in sites:
            new, n = re.subn(pat.format(tok=tok), f"PrimordiaSounds.{const}.get()", lines[line - 1], count=1)
            if n != 1:
                raise SystemExit(f"{f}:{line}: no SoundEvents.{tok}")
            lines[line - 1] = new
        text = "\n".join(lines)
        if "import dev.primordia.neoforge.sound.PrimordiaSounds;" not in text:
            text = re.sub(r"(\npackage [^;]+;\n)", r"\1\nimport dev.primordia.neoforge.sound.PrimordiaSounds;", "\n" + text, count=1)[1:]
        p.write_text(text)
    print(f"rewrote {len(events.SITES)} call sites in {len(by_file)} files")


if __name__ == "__main__":
    if "--rewrite" in sys.argv:
        rewrite()
    build()
