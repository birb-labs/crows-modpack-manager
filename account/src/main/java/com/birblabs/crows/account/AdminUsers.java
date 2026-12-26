package com.birblabs.crows.account;

import java.util.List;

public record AdminUsers(List<AdminUser> users, boolean registrationOpen, boolean requireMfa) {}
