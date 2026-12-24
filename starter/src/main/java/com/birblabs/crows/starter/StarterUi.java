package com.birblabs.crows.starter;

import com.birblabs.crows.core.update.Progress;

public interface StarterUi {
    Progress progress();

    boolean askRetry(String message);

    void error(String message);

    void close();
}
