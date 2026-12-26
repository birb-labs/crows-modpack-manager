package com.birblabs.crows.modpack;

/** An empty url means only the site itself can give the file. */
public record FileRef(String url, String filename, String hashFormat, String hash, long size) {}
