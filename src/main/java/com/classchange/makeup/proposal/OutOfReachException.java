package com.classchange.makeup.proposal;

public class OutOfReachException extends IllegalArgumentException {

    OutOfReachException(String why) {
        super(why);
    }
}
