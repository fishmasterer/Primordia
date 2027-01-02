package dev.primordia.neoforge.client;

import dev.primordia.core.contest.BodyClass;
import dev.primordia.core.contest.TrialRules;
import dev.primordia.core.people.Contest;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.contest.Trials;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What the Atlas and the city sheet say of a city's people (CityPeople.tag, docs/peoples.md). */
final class PeopleWords {
    private PeopleWords() {}

    /** How they live and when they are awake, in a few words. */
    static String lives(CompoundTag people) {
        return Tidepool.tr("its_people.lives", Tidepool.tr("its_people.way." + people.getString("Way")), Tidepool.tr("its_people.waking." + people.getString("Waking")));
    }

    /** What they respect, and what they like or that the town doesn't know it. */
    static List<String> more(CompoundTag people) {
        List<String> out = new ArrayList<>();
        out.add(Tidepool.tr("its_people.respects", Tidepool.tr("its_people.contest." + people.getString("Contest"))));
        Contest.byId(people.getString("Contest")).filter(c -> c != Contest.NONE).map(TrialRules::held).ifPresent(c -> out.add(Tidepool.tr("its_people.holds", Trials.name(c), BodyClass.byId(people.getString("Class")).map(Trials::name).map(net.minecraft.network.chat.Component::getString).orElse(""), Trials.tests(c))));
        if (people.contains("Chain")) out.add(Tidepool.tr("its_people.chain." + people.getString("Chain")));
        if (!people.contains("Likes")) {
            out.add(Tidepool.tr("its_people.unknown"));
            return out;
        }
        var likes = people.getList("Likes", Tag.TAG_STRING);
        out.add(Tidepool.tr("its_people.likes", display(likes.getString(0)), display(likes.getString(1)), display(people.getString("Dislikes"))));
        out.add(Tidepool.tr("its_people.food", JournalScreen.itemName(people.getString("Food"))));
        if (people.contains("Teaches")) out.add(Tidepool.tr("its_people.teaches", people.getString("Teaches")));
        return out;
    }

    private static String display(String name) { return Tidepool.tr("journal.parts.display." + name.toLowerCase(Locale.ROOT)); }
}
