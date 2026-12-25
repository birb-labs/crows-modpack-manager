package com.birblabs.crows.account;

public sealed interface Session {
    enum Reason { NONE, EXPIRED }

    record SignedOut(Reason reason) implements Session {}

    record Guest() implements Session {}

    record SignedIn(Account account, boolean offline) implements Session {}
}
