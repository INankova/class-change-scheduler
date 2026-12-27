package com.classchange.web;

class CallerRefusedException extends RuntimeException {

    private CallerRefusedException(String message) {
        super(message);
    }

    static CallerRefusedException theTokenNamesNobodyThisSystemKnows(String subject) {
        return new CallerRefusedException(
                "this token is for " + subject + ", who is not anyone in this school");
    }

    static CallerRefusedException thisIsNotTheRoleTheTokenCarries(String asked, String carried) {
        return new CallerRefusedException("this is for " + asked + "s to ask"
                + (carried == null ? ", and the token says nothing about a role"
                                   : ", and the token is a " + carried + "'s"));
    }
}
