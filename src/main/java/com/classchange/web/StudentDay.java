package com.classchange.web;

import java.time.LocalDate;
import java.util.List;

record StudentDay(LocalDate date, List<StudentHour> hours) {
}
