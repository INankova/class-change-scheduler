package com.classchange.notification;

public class EmailRefusedForeverException extends RuntimeException {

    private final String address;

    public EmailRefusedForeverException(String address, String reason) {
        super(address + " was refused for good: " + reason);
        this.address = address;
    }

    public String getAddress() {
        return address;
    }
}
