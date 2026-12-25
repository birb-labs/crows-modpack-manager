package com.birblabs.crows.account;

public record AdminUser(String id, String username, String email, Role role, boolean disabled, boolean pending, Long lastLoginAt) {}
