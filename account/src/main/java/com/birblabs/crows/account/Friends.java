package com.birblabs.crows.account;

import java.util.List;

public record Friends(List<Person> friends, List<Person> incoming, List<Person> outgoing) {}
