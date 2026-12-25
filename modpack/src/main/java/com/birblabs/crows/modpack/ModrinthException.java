package com.birblabs.crows.modpack;

public final class ModrinthException extends RuntimeException {
    private final String code;

    public ModrinthException(String code) {
        this(code, null);
    }

    public ModrinthException(String code, Throwable cause) {
        super(code, cause);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
