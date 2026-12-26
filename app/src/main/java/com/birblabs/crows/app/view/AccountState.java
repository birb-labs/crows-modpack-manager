package com.birblabs.crows.app.view;

import com.birblabs.crows.account.AdminUsers;
import com.birblabs.crows.account.ApiClient;
import com.birblabs.crows.account.Friends;
import com.birblabs.crows.account.Person;
import com.birblabs.crows.account.PersonProfile;
import com.birblabs.crows.account.Session;
import com.birblabs.crows.account.SessionInfo;
import java.net.URI;
import java.util.List;
import java.util.Map;

public record AccountState(Session session, URI server, boolean waitingBrowser, URI loginUrl, boolean busy, String messageKey,
        Friends friends, List<Person> results, PersonProfile viewing, AdminUsers users, String createdLink,
        ApiClient.TotpSetup totp, List<String> recoveryCodes, List<SessionInfo> sessions, String openPanel,
        Map<String, byte[]> photos, boolean held) {
}
