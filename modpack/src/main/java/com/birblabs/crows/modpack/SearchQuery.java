package com.birblabs.crows.modpack;

import java.util.Optional;

public record SearchQuery(String text, ContentKind kind, String minecraft, Optional<Loader> loader, int offset) {}
