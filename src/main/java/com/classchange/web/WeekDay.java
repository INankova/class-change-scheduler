package com.classchange.web;

import java.time.LocalDate;
import java.util.List;

public record WeekDay(LocalDate date, List<WeekSession> sessions) {
}
