package com.birblabs.crows.app.view;

import com.birblabs.crows.account.ProfileField;
import com.birblabs.crows.account.Role;
import com.birblabs.crows.account.Visibility;
import java.nio.file.Path;

public interface AccountActions {
    void signIn(String lang);

    void cancelSignIn();

    void continueAsGuest();

    void signOut();

    void changeServer(String text);

    void openPanel(String panel);

    void reload();

    void saveProfile();

    /** A link written in a profile; only web and mail addresses are followed. */
    void openLink(String url);

    void setVisibility(ProfileField field, Visibility level);

    void chooseAvatar(Path image);

    void removeAvatar();

    void changeUsername();

    void changeEmail();

    void changePassword();

    void deleteAccount();

    void startTotp();

    void confirmTotp();

    void disableTotp();

    void newRecoveryCodes();

    void addPasskey();

    void removePasskey(String id);

    void loadSessions();

    void endSession(String id);

    void loadFriends();

    void search();

    void addFriend(String id);

    void removeFriend(String id);

    void viewPerson(String id);

    void loadUsers();

    void createUser();

    void setRole(String id, Role role);

    void setDisabled(String id, boolean disabled);

    void deleteUser(String id);

    void userLink(String id);

    void resetMfa(String id);

    void setRegistration(boolean open);

    void setRequireMfa(boolean required);
}
