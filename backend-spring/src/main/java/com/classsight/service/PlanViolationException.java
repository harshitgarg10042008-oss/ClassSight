package com.classsight.service;

public class PlanViolationException extends RuntimeException {
    private final String code;
    private final String key;
    private final Integer limit;

    public PlanViolationException(String code, String key, Integer limit) {
        super(code);
        this.code = code;
        this.key = key;
        this.limit = limit;
    }

    public String getCode() { return code; }
    public String getKey() { return key; }
    public Integer getLimit() { return limit; }
}
