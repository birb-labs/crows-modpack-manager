package com.birblabs.crows.app;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.account.ProfileField;
import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Messages;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class ErrorMessagesTest {
    @Test
    void everyErrorHasATextInEveryLanguage() throws IOException {
        var codes = new TreeSet<>(List.of(
                "offline", "server_error", "update_required", "invalid_server", "invalid_image", "username_taken", "email_taken",
                "instance_running", "undo_conflict", "bad_download", "unsafe_name", "disk_error", "invalid_name",
                "curseforge_unavailable", "curseforge_off", "blocked", "rate_limited", "no_loader", "mfa_last_method"));
        var thrown = Pattern.compile("(?:ApiError\\(\\d+, |error: )'(\\w+)'");
        List<Path> sources;
        try (var files = Files.walk(Path.of("../server/src"))) {
            sources = files.filter(file -> file.toString().endsWith(".ts") && !file.endsWith("i18n.ts")).toList();
        }
        for (var source : sources) {
            var matcher = thrown.matcher(Files.readString(source));
            while (matcher.find()) {
                codes.add(matcher.group(1));
            }
        }
        for (var field : ProfileField.values()) {
            if (field != ProfileField.AVATAR) {
                codes.add("invalid_" + field.key());
            }
        }
        assertTrue(codes.contains("username_taken"), codes.toString());

        var missing = new ArrayList<String>();
        for (var language : Language.values()) {
            var messages = Messages.load(language);
            codes.stream().filter(code -> !messages.has("error." + code)).forEach(code -> missing.add(language + " " + code));
        }
        assertTrue(missing.isEmpty(), missing.toString());
    }

    @Test
    void theSetupScreenNamesTheTabsThatStayOpen() {
        for (var language : Language.values()) {
            var messages = Messages.load(language);
            var text = messages.get("enroll.text");
            assertTrue(text.contains(messages.get("nav.home")), language + " " + text);
            assertTrue(text.contains(messages.get("nav.settings")), language + " " + text);
        }
    }
}
