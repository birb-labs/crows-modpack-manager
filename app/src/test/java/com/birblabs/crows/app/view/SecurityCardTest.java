package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.account.Account;
import com.birblabs.crows.account.FakeServer;
import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

class SecurityCardTest {
    private static String hint(String account) {
        return SecurityCard.mfaHint(new Gson().fromJson(account, Account.class));
    }

    @Test
    void saysWhatSigningInAsksFor() {
        var withoutApp = FakeServer.ACCOUNT.replace("\"totp\":true", "\"totp\":false");

        assertEquals("security.mfa.on", hint(FakeServer.ACCOUNT));
        assertEquals("security.mfa.passkey", hint(withoutApp));
        assertEquals("security.mfa.off", hint(withoutApp.replaceAll("\"passkeys\":\\[[^\\]]*]", "\"passkeys\":[]")));
    }
}
