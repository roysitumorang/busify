package com.roysitumorang.busify.models;

/** Which page a list request asks for: {@code page} from 1, {@code limit} rows of 1 to 100. */
public record PageRequest(int page, int limit) {
    public static final int DEFAULT_LIMIT = 10;
    public static final int MAXIMUM_LIMIT = 100;
    public static final int MAXIMUM_PAGE = 1_000_000;

    public long offset() {
        return (page - 1L) * limit;
    }
}
