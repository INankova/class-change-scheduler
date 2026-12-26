package com.classchange.web;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import com.classchange.web.SuggestionView.AttendanceSummary;
import com.classchange.web.SuggestionView.BlockingDetail;
import com.classchange.web.SuggestionView.WhoCannotAttend;
import com.fasterxml.jackson.annotation.JsonFormat;

record FeasibilityResponse(LocalDate date, @JsonFormat(pattern = "HH:mm") LocalTime startTime,
                           @JsonFormat(pattern = "HH:mm") LocalTime endTime, String zoneId,
                           boolean canBeTaken, String said, List<BlockingDetail> inTheWay,
                           AttendanceSummary attendance, List<WhoCannotAttend> whoCannotAttend,
                           List<RoomChoice> rooms) {
}
