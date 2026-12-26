package com.birblabs.crows.app.view;

import com.birblabs.crows.account.Account;
import com.birblabs.crows.account.FakeServer;
import com.birblabs.crows.account.Session;
import com.birblabs.crows.app.Drafts;
import com.birblabs.crows.app.UiPrefs;
import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.core.Settings;
import com.birblabs.crows.core.Version;
import com.google.gson.Gson;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Screen state for tests, with actions that only write down what was asked of them. */
final class Views {
    static final Messages MESSAGES = Messages.load(Language.EN_US);

    final List<String> calls = new ArrayList<>();
    final Drafts drafts = new Drafts();
    boolean refusing;

    <T> T record(Class<T> actions) {
        return actions.cast(Proxy.newProxyInstance(actions.getClassLoader(), new Class<?>[] {actions},
                (proxy, method, args) -> {
                    var call = new StringBuilder(method.getName());
                    if (args != null) {
                        for (var arg : args) {
                            call.append(' ').append(arg);
                        }
                    }
                    calls.add(call.toString());
                    return method.getReturnType() == boolean.class ? !refusing : null;
                }));
    }

    static Account account(String... replacements) {
        var json = FakeServer.ACCOUNT;
        for (var i = 0; i < replacements.length; i += 2) {
            json = json.replace(replacements[i], replacements[i + 1]);
        }
        return new Gson().fromJson(json, Account.class);
    }

    static Session signedIn(String... replacements) {
        return new Session.SignedIn(account(replacements), false);
    }

    static AccountState state(Session session) {
        return new AccountState(session, URI.create("http://localhost"), false, null, false, null, null, null, null,
                null, null, null, List.of(), List.of(), null, Map.of(),
                session instanceof Session.SignedIn(var account, var offline) && account.mustEnroll());
    }

    ViewState view(Tab tab, AccountState account, UiPrefs prefs) {
        return new ViewState(MESSAGES, Settings.defaults(Locale.US), Version.parse("1.0.0"), tab, Optional.empty(),
                false, Version.parse("1.0.0"), List.of(), false, null, account, drafts, prefs, true);
    }

    ViewState view(Tab tab, AccountState account) {
        return view(tab, account, UiPrefs.defaults());
    }
}
