package com.birblabs.crows.account;

import com.google.gson.annotations.SerializedName;

public enum Visibility {
    @SerializedName("all") ALL,
    @SerializedName("friends") FRIENDS,
    @SerializedName("me") ME
}
