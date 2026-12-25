package com.birblabs.crows.account;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.core.Os;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;

class BrowserTest {
    @Test
    void passesTheAddressAsOneArgument() {
        var url = URI.create("https://crows.birblabs.com/authorize?a=1&b=2");

        assertEquals(List.of("xdg-open", url.toString()), Browser.command(Os.LINUX, url));
        assertEquals(List.of("rundll32", "url.dll,FileProtocolHandler", url.toString()), Browser.command(Os.WINDOWS, url));
    }
}
