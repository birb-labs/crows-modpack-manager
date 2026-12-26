package com.birblabs.crows.app.view;

import com.birblabs.crows.account.Session;
import java.util.List;

public enum Tab {
    HOME, MODPACKS, FRIENDS, PROFILE, USERS, SETTINGS;

    public static List<Tab> visible(Session session) {
        return switch (session) {
            case Session.SignedOut signedOut -> List.of();
            case Session.Guest guest -> List.of(HOME, SETTINGS);
            case Session.SignedIn signedIn -> signedIn.account().role().managesUsers()
                    ? List.of(HOME, MODPACKS, FRIENDS, PROFILE, USERS, SETTINGS)
                    : List.of(HOME, MODPACKS, FRIENDS, PROFILE, SETTINGS);
        };
    }
}
