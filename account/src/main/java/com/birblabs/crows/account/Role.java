package com.birblabs.crows.account;

import com.google.gson.annotations.SerializedName;
import java.util.Locale;

public enum Role {
    @SerializedName("root") ROOT,
    @SerializedName("admin") ADMIN,
    @SerializedName("editor") EDITOR,
    @SerializedName("member") MEMBER;

    public boolean managesUsers() {
        return this == ROOT || this == ADMIN;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
