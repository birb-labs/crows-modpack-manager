package com.birblabs.crows.account;

public class ApiException extends RuntimeException {
    private final int status;
    private final String code;

    public ApiException(int status, String code) {
        super(status + " " + code);
        this.status = status;
        this.code = code;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }
}
