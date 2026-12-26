package com.birblabs.crows.app.view;

import java.util.List;

/** Rows are the keys that sit in the group itself, not in the ones under it. */
record Group(String key, String title, List<Group> children, List<String> rows) {
}
