package dev.primordia.core;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.Stats;
import dev.primordia.core.social.Display;
import dev.primordia.core.voice.Voice;
import dev.primordia.core.voice.Voice.Layer;
import dev.primordia.core.voice.Voice.Utterance;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;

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
        check("voice: every sound id is namespaced", Voice.allSounds().stream().allMatch(s -> s.startsWith("minecraft:")));
    }
}
