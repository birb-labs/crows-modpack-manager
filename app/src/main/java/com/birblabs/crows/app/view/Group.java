package com.birblabs.crows.app.view;

import java.util.List;

/**
 * Rows are the keys that sit in the group itself, not in the ones under it. An empty color is the usual one.
 */
record Group(String key, String title, List<Group> children, List<String> rows, String icon, String color) {
}
