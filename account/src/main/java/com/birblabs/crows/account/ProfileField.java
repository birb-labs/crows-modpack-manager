package com.birblabs.crows.account;

public enum ProfileField {
    AVATAR("avatar"),
    BIO("bio"),
    GENDER("gender"),
    PRONOUNS("pronouns"),
    PHONE("phone"),
    FIRST_NAME("firstName"),
    MIDDLE_NAME("middleName"),
    LAST_NAME("lastName"),
    COUNTRY("country"),
    STATE("state");

    private final String key;

    ProfileField(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }
}
