package com.birblabs.crows.starter;

import com.birblabs.crows.core.Protocol;

public final class CrashingApp {
    public static void main(String[] args) {
        System.out.println(Protocol.READY);
        System.exit(3);
    }
}
