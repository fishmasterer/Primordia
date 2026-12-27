package dev.primordia.core;

import com.google.gson.JsonParser;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.Stats;
import dev.primordia.core.social.Display;
import dev.primordia.core.voice.ApexVoice;
import dev.primordia.core.voice.Voice;
import dev.primordia.core.voice.Voice.Layer;
import dev.primordia.core.voice.Voice.Utterance;
import dev.primordia.core.wild.ApexDesign;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

import static dev.primordia.core.CoreTests.check;
import static dev.primordia.core.CoreTests.genome;
import static dev.primordia.core.CoreTests.place;

/** Creature voices: the mouth picks the voice, size picks the pitch, wishes are performed. Run from CoreTests. */
final class VoiceTests {
    private VoiceTests() {}

    static final PartLookup PARTS;
    static {
        Map<String, PartDefinition> m = new HashMap<>();
        for (String id : List.of("mouth_basic", "mouth_beak", "mouth_fangs", "mouth_crusher", "mouth_tusks", "mouth_grazer", "mouth_filter"))
            m.put("primordia:" + id, new PartDefinition("primordia:" + id, PartSlot.MOUTH, 6, 20, Stats.ZERO, Set.of(), 0.25));
        m.put("primordia:leg_stout", new PartDefinition("primordia:leg_stout", PartSlot.LEG, 8, 20, Stats.ZERO, Set.of(), 0.6));
        PARTS = PartLookup.of(m);
    }

    static void run() {
        Genome fangs = genome(List.of(place("primordia:leg_stout", 0.2, 90, 1, true), place("primordia:mouth_fangs", 1.0, 0, 1, false)));
        Voice.Profile v = Voice.of(fangs, PARTS, 1.0);
        check("voice: fangs give the hunter voice", v.timbre() == Voice.HUNTER && v.second().isEmpty());
        check("voice: legs don't change the voice", Voice.of(genome(List.of(place("primordia:mouth_fangs", 1.0, 0, 1, false))), PARTS, 1.0).timbre() == Voice.HUNTER);
        check("voice: no mouth chitters", Voice.of(genome(List.of(place("primordia:leg_stout", 0.2, 90, 1, true))), PARTS, 1.0).timbre() == Voice.CHITTER);
        check("voice: every built-in mouth has its own voice", PARTS.get("primordia:mouth_beak").isPresent()
                && List.of("basic", "beak", "fangs", "crusher", "tusks", "grazer", "filter").stream()
                .map(n -> Voice.timbre("primordia:mouth_" + n)).distinct().count() == 7);
        check("voice: an add-on mouth sounds like the basic mouth", Voice.timbre("addon:mouth_weird") == Voice.CRITTER);

        Genome two = genome(List.of(place("primordia:mouth_beak", 0.6, 0, 1, false), place("primordia:mouth_crusher", 1.0, 0, 1, false)));
        Voice.Profile mixed = Voice.of(two, PARTS, 1.0);
        check("voice: the front mouth leads, a second kind mixes in", mixed.timbre() == Voice.BRUTE && mixed.second().equals(Optional.of(Voice.BIRD)));
        Genome twin = genome(List.of(place("primordia:mouth_beak", 0.6, 0, 1, false), place("primordia:mouth_beak", 1.0, 0, 1, false)));
        check("voice: two of the same mouth is one voice", Voice.of(twin, PARTS, 1.0).second().isEmpty());
        List<Layer> roar = Voice.speak(mixed, Utterance.ROAR, new SplittableRandom(1));
        check("voice: a mixed roar layers both mouths, the second quieter and later", roar.size() == 2
                && roar.get(1).sound().equals(Voice.BIRD.roar()) && roar.get(1).volume() < roar.get(0).volume() && roar.get(1).delay() > 0);
        check("voice: idle stays single even with two mouths", Voice.speak(mixed, Utterance.IDLE, new SplittableRandom(1)).size() == 1);

        check("voice: bigger bodies are lower", Voice.sizePitch(2.0) < Voice.sizePitch(1.0) && Voice.sizePitch(1.0) < Voice.sizePitch(0.5));
        check("voice: half size is about a vanilla baby's pitch", Math.abs(Voice.sizePitch(0.5) - 1.41) < 0.02);
        boolean inRange = true, varies = false;
        float first = -1;
        for (Voice.Timbre t : Voice.TIMBRES) for (double s : new double[]{0.1, 0.5, 1, 3, 10}) for (Utterance u : Utterance.values()) {
            for (int i = 0; i < 8; i++) for (Layer l : Voice.speak(new Voice.Profile(t, Optional.of(Voice.BIRD), Voice.sizePitch(s)), u, new SplittableRandom(i * 31L + Double.hashCode(s)))) {
                inRange &= l.pitch() >= 0.5f && l.pitch() <= 2.0f && l.volume() > 0 && l.delay() >= 0;
            }
        }
        for (int i = 0; i < 8; i++) {
            float p = Voice.speak(v, Utterance.IDLE, new SplittableRandom(i)).get(0).pitch();
            if (first < 0) first = p; else varies |= p != first;
        }
        check("voice: every layer's pitch stays in Minecraft's range", inRange);
        check("voice: repeats wobble", varies);
        check("voice: a call is two notes, the second higher", Voice.speak(v, Utterance.CALL, new SplittableRandom(2)).get(1).pitch()
                > Voice.speak(v, Utterance.CALL, new SplittableRandom(2)).get(0).pitch());

        check("voice: asking for a call is its own call", Voice.ask(v, Optional.of(Display.CALL), new SplittableRandom(3)).get(0).sound().equals(Voice.HUNTER.call()));
        check("voice: asking for a dance stomps", Voice.ask(v, Optional.of(Display.DANCE), new SplittableRandom(3)).stream().allMatch(l -> l.sound().equals(Voice.DANCE_SOUND)));
        check("voice: asking for food sniffs", Voice.ask(v, Optional.empty(), new SplittableRandom(3)).get(0).sound().equals(Voice.SNIFF_SOUND));
        check("voice: each mouth bites and eats its own way", Voice.TIMBRES.stream().filter(t -> t != Voice.CHITTER).map(Voice.Timbre::bite).distinct().count() == 9
                && Voice.speak(v, Utterance.BITE, new SplittableRandom(4)).get(0).sound().equals(Voice.HUNTER.bite())
                && Voice.speak(mixed, Utterance.EAT, new SplittableRandom(4)).size() == 1);

        Genome four = genome(List.of(place("primordia:leg_stout", 0.2, 90, 1, true), place("primordia:leg_stout", 0.8, 90, 1, true)));
        Genome bigFeet = genome(List.of(place("primordia:leg_stout", 0.2, 90, 1.6, true), place("primordia:leg_stout", 0.8, 90, 1.6, true)));
        Genome six = genome(List.of(place("primordia:leg_stout", 0.2, 90, 1, true), place("primordia:leg_stout", 0.5, 90, 1, true), place("primordia:leg_stout", 0.8, 90, 1, true)));
        Voice.Footfall f4 = Voice.footfall(four, PARTS, 1.0), fBig = Voice.footfall(bigFeet, PARTS, 1.0), f6 = Voice.footfall(six, PARTS, 1.0);
        check("steps: starter-size feet sound like the block", Math.abs(f4.pitch() - 1) < 1e-6 && Math.abs(f4.volume() - 1) < 1e-6 && !f4.skitter());
        check("steps: bigger feet are deeper and louder", fBig.pitch() < f4.pitch() && fBig.volume() > f4.volume());
        check("steps: a bigger body has bigger feet", Voice.footfall(four, PARTS, 2.0).pitch() < f4.pitch());
        check("steps: six legs skitter, lighter and higher", f6.skitter() && f6.pitch() > f4.pitch() && f6.volume() < f4.volume());
        check("steps: no legs is soft", Voice.footfall(genome(List.of(place("primordia:mouth_basic", 1.0, 0, 1, false))), PARTS, 1.0).volume() < 1);
        check("voice: every sound id is namespaced", Voice.allSounds().stream().allMatch(s -> s.startsWith("minecraft:") || s.startsWith("primordia:")));
        apexes();
    }

    /** Every apex in the game has a voice nobody else has, with every sound it can be asked for, and its warnings are never heard but as warnings. */
    private static void apexes() {
        try {
            Path assets = Path.of("src/main/resources/assets/primordia");
            var events = JsonParser.parseString(Files.readString(assets.resolve("sounds.json"))).getAsJsonObject();
            List<Path> designs;
            try (var files = Files.list(Path.of("src/main/resources/data/primordia/apex"))) { designs = files.sorted().toList(); }
            Set<String> bodies = new HashSet<>(), files = new HashSet<>();
            Set<Utterance> warnings = Set.of(Utterance.WARN_LIGHT, Utterance.WARN_HEAVY);
            int sounds = 0;
            for (Path f : designs) {
                var g = ApexDesign.read(JsonParser.parseString(Files.readString(f)).getAsJsonObject(), new UUID(1, 2), RealParts.PARTS);
                Voice.Profile v = Voice.of(g, RealParts.PARTS, 2.5);
                String body = v.apex();
                check("apex voice: " + f.getFileName() + " has its own", body != null && bodies.add(body));
                Map<Utterance, String> said = new HashMap<>();
                for (Utterance u : Utterance.values()) {
                    List<Layer> heard = Voice.speak(v, u, new SplittableRandom(1));
                    if (u != Utterance.BITE && u != Utterance.EAT) said.put(u, heard.get(0).sound());
                }
                Set<String> ids = new HashSet<>(said.values());
                for (Kind k : Kind.values()) if (ApexVoice.blow(body, k) != null) ids.add(ApexVoice.blow(body, k));
                for (String id : ids) {
                    var event = events.getAsJsonObject(id.replace("primordia:", ""));
                    check("apex voice: " + id + " is in the game", event != null);
                    if (event == null) continue;
                    for (var s : event.getAsJsonArray("sounds")) {
                        String name = s.getAsJsonObject().get("name").getAsString();
                        sounds++;
                        check("apex voice: " + name + " is its own file", name.startsWith("primordia:apex/" + body + "/") && files.add(name)
                                && Files.exists(assets.resolve("sounds/" + name.replace("primordia:", "") + ".ogg")));
                    }
                }
                check("apex voice: " + body + "'s warnings are only warnings", said.entrySet().stream().noneMatch(e -> !warnings.contains(e.getKey())
                        && (e.getValue().equals(said.get(Utterance.WARN_LIGHT)) || e.getValue().equals(said.get(Utterance.WARN_HEAVY))))
                        && !said.get(Utterance.WARN_LIGHT).equals(said.get(Utterance.WARN_HEAVY)));
            }
            check("apex voice: every voice belongs to an apex", bodies.equals(ApexVoice.bodies()));
            check("apex voice: there was something to check", sounds > 200);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
