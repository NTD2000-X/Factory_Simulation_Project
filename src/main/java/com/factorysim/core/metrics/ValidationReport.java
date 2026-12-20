package com.factorysim.core.metrics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ValidationReport {
    private final String moduleName;
    private final List<String> violations = new ArrayList<>();

    public ValidationReport(String moduleName) {
        this.moduleName = moduleName;
    }

    public void addViolation(String message) {
        violations.add(message);
    }

    public void fail(String message) {
        addViolation(message);
    }

    public boolean isValid() {
        return violations.isEmpty();
    }

    public String getModuleName() {
        return moduleName;
    }

    public List<String> getViolations() {
        return Collections.unmodifiableList(violations);
    }
}
