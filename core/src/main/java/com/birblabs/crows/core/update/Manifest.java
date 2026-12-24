package com.birblabs.crows.core.update;

import com.birblabs.crows.core.Channel;
import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Version;
import java.net.URI;
import java.util.List;
import java.util.Map;

public record Manifest(Channel channel, Version version, int minStarter, Map<Language, List<String>> notes,
        List<Entry> files, String signedText) {

    public record Entry(String os, String path, long size, String sha256, URI url) {
    }

    public List<Entry> filesFor(Os os) {
        return files.stream().filter(file -> file.os().equals("any") || file.os().equals(os.id())).toList();
    }
}
