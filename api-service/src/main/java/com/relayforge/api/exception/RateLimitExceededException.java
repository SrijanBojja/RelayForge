package com.relayforge.api.exception;

public class RateLimitExceededException extends RuntimeException {

    private final String tenantId;
    private final int limit;
    private final long retryAfterSeconds;

    public RateLimitExceededException(String tenantId, int limit, long retryAfterSeconds) {
        super("Rate limit exceeded for tenant '" + tenantId + "' (limit: " + limit + " requests/minute)");
        this.tenantId = tenantId;
        this.limit = limit;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public String getTenantId() {
        return tenantId;
    }

    public int getLimit() {
        return limit;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
