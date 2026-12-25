package com.birblabs.crows.app.view;

public interface AccountActions {
    void signIn(String lang);

    void cancelSignIn();

    void continueAsGuest();

    void signOut();

    void changeServer(String text);

    void openPanel(String panel);
}
