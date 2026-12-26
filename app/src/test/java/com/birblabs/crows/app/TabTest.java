package com.birblabs.crows.app;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.account.Account;
import com.birblabs.crows.account.FakeServer;
import com.birblabs.crows.account.Session;
import com.birblabs.crows.app.view.Tab;
import com.google.gson.Gson;
import java.util.List;
import org.junit.jupiter.api.Test;

class TabTest {
    private static Session signedIn(String role, boolean offline) {
        var account = new Gson().fromJson(FakeServer.ACCOUNT.replace("\"role\":\"admin\"", "\"role\":\"" + role + "\""), Account.class);
        return new Session.SignedIn(account, offline);
    }

    @Test
    void showsOnlyWhatTheRoleMayUse() {
        var member = List.of(Tab.HOME, Tab.MODPACKS, Tab.FRIENDS, Tab.PROFILE, Tab.SETTINGS);
        var manager = List.of(Tab.HOME, Tab.MODPACKS, Tab.FRIENDS, Tab.PROFILE, Tab.USERS, Tab.SETTINGS);

        assertEquals(List.of(), Tab.visible(new Session.SignedOut(Session.Reason.NONE)));
        assertEquals(List.of(Tab.HOME, Tab.SETTINGS), Tab.visible(new Session.Guest()));
        assertEquals(member, Tab.visible(signedIn("member", false)));
        assertEquals(member, Tab.visible(signedIn("editor", false)));
        assertEquals(manager, Tab.visible(signedIn("admin", false)));
        assertEquals(manager, Tab.visible(signedIn("root", true)));
    }
}
