package com.classchange.web;

import java.time.LocalDate;
import java.util.List;

record StudentWeekResponse(LocalDate from, LocalDate to, List<StudentDay> days) {
}
