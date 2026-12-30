package com.roysitumorang.busify.repositories;

import java.util.ArrayList;
import java.util.List;

/**
 * Collects the conditions of a WHERE with their parameters. Write ? for the parameter; it becomes $1, $2, ...:
 *
 * <pre>{@code
 * new SqlConditions().add("buses.deleted_at IS NULL").addIfPresent("buses.status = ?", filter.status())
 * }</pre>
 */
public final class SqlConditions {
    private final List<String> conditions = new ArrayList<>();
    private final List<Object> parameters = new ArrayList<>();

    public SqlConditions add(String condition, Object... values) {
        StringBuilder numbered = new StringBuilder();
        int next = 0;
        for (char character : condition.toCharArray()) {
            if (character == '?') {
                parameters.add(values[next++]);
                numbered.append('$').append(parameters.size());
            } else {
                numbered.append(character);
            }
        }
        if (next != values.length) {
            throw new IllegalArgumentException(values.length + " values for " + next + " placeholders: " + condition);
        }
        conditions.add(numbered.toString());
        return this;
    }

    /** Adds the condition only when the caller filters by it. */
    public SqlConditions addIfPresent(String condition, Object value) {
        return value == null ? this : add(condition, value);
    }

    /** Text search in one column; the column's case_insensitive collation ignores the case. */
    public SqlConditions addKeyword(String column, String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return this;
        }
        return add(column + " LIKE ?", toPattern(keyword));
    }

    /**
     * Text search in a column of a table that keeps growing. It needs a trigram index on the same expression, and at
     * least 3 characters to make use of it; see bookings_contact_name_idx.
     */
    public SqlConditions addIndexedKeyword(String column, String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return this;
        }
        return add(column + " COLLATE \"und-x-icu\" ILIKE ?", toPattern(keyword));
    }

    /** Matches the keyword anywhere; its own % and _ are ordinary characters. */
    private static String toPattern(String keyword) {
        return "%" + keyword.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    public String where() {
        return conditions.isEmpty() ? "" : "WHERE " + String.join(" AND ", conditions);
    }

    public Object[] parameters() {
        return parameters.toArray();
    }
}
