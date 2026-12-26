package com.birblabs.crows.modpack;

/** A category of projects under one name, with what each site calls it; null where a site does not have it. */
public record SearchTag(String name, String modrinth, Integer curseforge) {}
