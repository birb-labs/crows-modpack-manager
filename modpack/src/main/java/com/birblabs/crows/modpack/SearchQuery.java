package com.birblabs.crows.modpack;

public record SearchQuery(String text, ContentKind kind, SearchFilters filters, int offset) {}
