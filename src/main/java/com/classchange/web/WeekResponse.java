package com.classchange.web;

import java.time.LocalDate;
import java.util.List;

public record WeekResponse(LocalDate from, LocalDate to, List<WeekDay> days) {
}
