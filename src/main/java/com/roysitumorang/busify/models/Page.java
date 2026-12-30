package com.roysitumorang.busify.models;

import java.util.List;

/** One page of a list. {@code pages} and {@code total} count the whole list. */
public record Page<T>(List<T> rows, int page, int limit, long pages, long total) {
    public static <T> Page<T> of(List<T> rows, long total, PageRequest request) {
        long pages = Math.ceilDiv(total, (long) request.limit());
        return new Page<>(rows, request.page(), request.limit(), pages, total);
    }
}
