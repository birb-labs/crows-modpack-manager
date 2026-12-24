package com.birblabs.crows.starter;

import com.birblabs.crows.core.Protocol;

public final class FakeApp {
    public static void main(String[] args) {
        System.out.println("version " + System.getProperty(Protocol.VERSION));
        System.out.println("acentuação");
        System.out.println(Protocol.READY);
    }
}
