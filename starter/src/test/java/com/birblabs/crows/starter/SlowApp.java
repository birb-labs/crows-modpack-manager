package com.birblabs.crows.starter;

import com.birblabs.crows.core.Protocol;

public final class SlowApp {
    public static void main(String[] args) throws InterruptedException {
        System.out.println(Protocol.READY);
        Thread.sleep(1_000);
        System.out.println("still running");
    }
}
