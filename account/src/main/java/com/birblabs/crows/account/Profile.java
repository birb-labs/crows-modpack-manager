package com.birblabs.crows.account;

public record Profile(
        String bio,
        String gender,
        String pronouns,
        String phone,
        String firstName,
        String middleName,
        String lastName,
        String country,
        String state) {}
