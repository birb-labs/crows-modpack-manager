package com.birblabs.crows.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Messages;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class PresetsTest {
    @Test
    void offersTheUsualPronounsAndTheOnesAskedFor() {
        var values = Stream.concat(Presets.PRONOUNS.stream(), Presets.NEOPRONOUNS.stream())
                .map(Presets.Preset::value).toList();

        assertTrue(values.containsAll(List.of("He/Him", "She/Her", "They/Them", "Any/All", "None", "Xe/Xem",
                "Fae/Faer")), values.toString());
    }

    @Test
    void offersGendersWithXenogendersToName() {
        var genders = Presets.GENDERS.stream().map(Presets.Preset::value).toList();

        assertTrue(genders.containsAll(List.of("Woman", "Man", "Non-binary", "Agender", "Xenogender")),
                genders.toString());
        assertTrue(Presets.XENOGENDERS.stream().map(Presets.Preset::value).toList().contains("Catgender"));
    }

    @Test
    void everyPresetHasAWordInEveryLanguage() {
        var all = Stream.of(Presets.PRONOUNS, Presets.GENDERS).flatMap(List::stream).toList();
        for (var language : Language.values()) {
            var messages = Messages.load(language);
            all.forEach(preset -> assertTrue(messages.has("preset." + preset.key()),
                    language + " " + preset.key()));
        }
    }

    @Test
    void showsAStoredValueInTheReadersLanguage() {
        var portuguese = Messages.load(Language.PT_BR);

        assertEquals("Ele/Dele", Presets.label(portuguese, "He/Him"));
        assertEquals("Elu/Delu", Presets.label(portuguese, "They/Them"));
        assertEquals("Ella", Presets.label(Messages.load(Language.ES), "She/Her"));
        assertEquals("Xe/Xem", Presets.label(portuguese, "Xe/Xem"));
        assertEquals("Não binário", Presets.label(portuguese, "Non-binary"));
        assertEquals("Xenogênero: Catgender", Presets.label(portuguese, "Xenogender: Catgender"));
        assertEquals("qualquer coisa", Presets.label(portuguese, "qualquer coisa"));
        assertEquals("", Presets.label(portuguese, ""));
    }
}
