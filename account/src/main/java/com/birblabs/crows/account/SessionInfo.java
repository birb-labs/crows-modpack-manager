package com.birblabs.crows.account;

public record SessionInfo(String id, String device, long createdAt, long lastUsedAt, boolean current) {}
