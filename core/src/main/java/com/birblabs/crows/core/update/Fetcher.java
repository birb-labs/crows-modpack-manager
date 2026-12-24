package com.birblabs.crows.core.update;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;

public interface Fetcher {
    InputStream open(URI uri) throws IOException;
}
