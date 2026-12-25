package com.classchange.web;

import java.time.Instant;

public record Notified(Heard heard, String said, Instant at, int told, int read, int unreachable) {
}
