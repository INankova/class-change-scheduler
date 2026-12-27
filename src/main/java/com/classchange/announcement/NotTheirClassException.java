package com.classchange.announcement;

public class NotTheirClassException extends RuntimeException {

    NotTheirClassException() {
        super("this class is somebody else's to change, not yours");
    }
}
