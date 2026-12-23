package com.classchange.scheduling.importer;

import java.util.List;

public class ImportValidationException extends IllegalArgumentException {

    private final transient List<String> problems;

    ImportValidationException(String resource, List<String> problems) {
        super(resource + " cannot be imported: " + String.join("; ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> getProblems() {
        return problems;
    }
}
