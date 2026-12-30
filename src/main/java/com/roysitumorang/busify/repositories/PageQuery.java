package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

/**
 * Reads one page of a table. It first finds the ids of the page from the table alone, then joins the rows (a deferred
 * join), so a far page doesn't read the wide rows it skips.
 *
 * @param table   the table paged over; the conditions and the order may only use its columns
 * @param columns the columns to read, from the table and the joins
 * @param joins   JOINs needed by the columns, or ""
 * @param orderBy the order, ending with the id so that pages never overlap
 */
public record PageQuery(String table, String columns, String joins, String orderBy) {
    public <T> Page<T> find(
            SqlSession session, SqlConditions conditions, PageRequest request, Function<ResultRow, T> mapper) {
        String where = conditions.where();
        Object[] parameters = conditions.parameters();
        long total = session.findExactlyOne(
                row -> row.number("total"),
                "SELECT count(*) AS total FROM " + table + " " + where,
                parameters);
        if (total == 0) {
            return Page.of(List.of(), 0, request);
        }
        // the limit and the offset are parameters too: every page is the same statement, prepared once
        Object[] pageParameters = Arrays.copyOf(parameters, parameters.length + 2);
        pageParameters[parameters.length] = (long) request.limit();
        pageParameters[parameters.length + 1] = request.offset();
        String sql = """
                SELECT %s
                FROM %s
                JOIN (
                    SELECT id FROM %s %s ORDER BY %s LIMIT $%d OFFSET $%d
                ) AS page USING (id)
                %s
                ORDER BY %s""".formatted(
                columns, table, table, where, orderBy, parameters.length + 1, parameters.length + 2, joins, orderBy);
        return Page.of(session.findAll(mapper, sql, pageParameters), total, request);
    }
}
