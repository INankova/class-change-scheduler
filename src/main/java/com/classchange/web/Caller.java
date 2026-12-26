package com.classchange.web;

import java.util.UUID;

sealed interface Caller {

    UUID id();

    record Instructor(UUID id) implements Caller { }

    record Student(UUID id) implements Caller { }

    record Watcher(UUID id) implements Caller { }
}
