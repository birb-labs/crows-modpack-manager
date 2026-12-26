package com.birblabs.crows.account;

import com.birblabs.crows.core.Messages;
import java.util.List;
import java.util.stream.Stream;

/**
 * The choices offered for pronouns and gender. The server keeps the English value, which older versions
 * show as is; each reader sees it in their own language.
 */
public final class Presets {
    public record Preset(String key, String value) {}

    public static final String XENOGENDER = "Xenogender";

    public static final List<Preset> PRONOUNS = List.of(
            new Preset("pronoun.he", "He/Him"), new Preset("pronoun.she", "She/Her"),
            new Preset("pronoun.they", "They/Them"), new Preset("pronoun.he_they", "He/They"),
            new Preset("pronoun.she_they", "She/They"), new Preset("pronoun.it", "It/Its"),
            new Preset("pronoun.any", "Any/All"), new Preset("pronoun.none", "None"));

    // Written the same in every language.
    public static final List<Preset> NEOPRONOUNS = Stream
            .of("Xe/Xem", "Ze/Hir", "Ze/Zir", "Ey/Em", "Fae/Faer", "Ve/Ver", "Per/Per")
            .map(value -> new Preset(value, value))
            .toList();

    public static final List<Preset> GENDERS = List.of(
            new Preset("gender.woman", "Woman"), new Preset("gender.man", "Man"),
            new Preset("gender.non_binary", "Non-binary"), new Preset("gender.trans_woman", "Trans woman"),
            new Preset("gender.trans_man", "Trans man"), new Preset("gender.genderfluid", "Genderfluid"),
            new Preset("gender.agender", "Agender"), new Preset("gender.bigender", "Bigender"),
            new Preset("gender.genderqueer", "Genderqueer"), new Preset("gender.demigirl", "Demigirl"),
            new Preset("gender.demiboy", "Demiboy"), new Preset("gender.two_spirit", "Two-spirit"),
            new Preset("gender.questioning", "Questioning"),
            new Preset("gender.undisclosed", "Prefer not to say"),
            new Preset("gender.xenogender", XENOGENDER));

    /** Suggestions; any other name can be written. */
    public static final List<Preset> XENOGENDERS = Stream
            .of("Aesthetigender", "Aliengender", "Catgender", "Cosmicgender", "Faunagender", "Floragender",
                    "Lunagender", "Musicgender", "Solgender", "Stargender", "Voidgender")
            .map(value -> new Preset(value, value))
            .toList();

    private Presets() {
    }

    /** A stored value as the reader should see it; free text stays as written. */
    public static String label(Messages messages, String stored) {
        var named = XENOGENDER + ": ";
        if (stored.startsWith(named)) {
            return messages.get("preset.gender.xenogender") + ": " + stored.substring(named.length());
        }
        return Stream.of(PRONOUNS, GENDERS)
                .flatMap(List::stream)
                .filter(preset -> preset.value().equals(stored))
                .findFirst()
                .map(preset -> messages.get("preset." + preset.key()))
                .orElse(stored);
    }
}
