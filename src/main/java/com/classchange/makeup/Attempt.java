package com.classchange.makeup;

import com.classchange.availability.AvailabilitySnapshot;

public record Attempt(AvailabilitySnapshot snapshot, SuggestionPolicy policy) {
}
