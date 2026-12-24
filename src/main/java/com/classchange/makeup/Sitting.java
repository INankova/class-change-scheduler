package com.classchange.makeup;

import java.util.List;

public sealed interface Sitting {

    record Once(Candidate candidate) implements Sitting {
    }

    record Twice(Candidate first, Candidate second) implements Sitting {
    }

    static List<Sitting> each(List<Candidate> candidates) {
        return candidates.stream().map(candidate -> (Sitting) new Once(candidate)).toList();
    }
}
