package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.Report;
import com.roysitumorang.busify.models.Trip;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Tables daily_sales, trip_results and bus_costs: written by events, read by the reports. */
public final class ReportRepository {
    public void addSale(SqlSession session, LocalDate date, UUID routeId, int tickets, long amount) {
        session.execute(
                """
                INSERT INTO daily_sales (sales_date, route_id, tickets_sold, sales_amount) VALUES ($1, $2, $3, $4)
                ON CONFLICT (sales_date, route_id) DO UPDATE SET
                    tickets_sold = daily_sales.tickets_sold + excluded.tickets_sold
                    , sales_amount = daily_sales.sales_amount + excluded.sales_amount""",
                date, routeId, tickets, amount);
    }

    public void addRefund(SqlSession session, LocalDate date, UUID routeId, int tickets, long amount) {
        session.execute(
                """
                INSERT INTO daily_sales (sales_date, route_id, tickets_refunded, refund_amount) VALUES ($1, $2, $3, $4)
                ON CONFLICT (sales_date, route_id) DO UPDATE SET
                    tickets_refunded = daily_sales.tickets_refunded + excluded.tickets_refunded
                    , refund_amount = daily_sales.refund_amount + excluded.refund_amount""",
                date, routeId, tickets, amount);
    }

    public void insertTripResult(
            SqlSession session,
            Trip trip,
            int distanceKm,
            int ticketsSold,
            int passengersBoarded,
            long seatKmSold,
            long salesAmount) {
        session.execute(
                """
                INSERT INTO trip_results (
                    trip_id, route_id, bus_id, departure_date, capacity, tickets_sold, passengers_boarded
                    , seat_km_sold, seat_km_offered, distance_km, sales_amount
                ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11)""",
                trip.id(), trip.routeId(), trip.busId(), trip.departureDate(), trip.capacity(), ticketsSold,
                passengersBoarded, seatKmSold, (long) trip.capacity() * distanceKm, distanceKm, salesAmount);
    }

    public void addBusCost(SqlSession session, UUID busId, LocalDate month, long partsCost, long laborCost) {
        session.execute(
                """
                INSERT INTO bus_costs (bus_id, month, work_order_count, parts_cost, labor_cost)
                VALUES ($1, $2, 1, $3, $4)
                ON CONFLICT (bus_id, month) DO UPDATE SET
                    work_order_count = bus_costs.work_order_count + 1
                    , parts_cost = bus_costs.parts_cost + excluded.parts_cost
                    , labor_cost = bus_costs.labor_cost + excluded.labor_cost""",
                busId, month, partsCost, laborCost);
    }

    public List<Report.Sales> findSales(SqlSession session, LocalDate from, LocalDate until) {
        return session.findAll(
                row -> new Report.Sales(
                        row.date("sales_date"),
                        row.uuid("route_id"),
                        row.text("route_name"),
                        row.integer("tickets_sold"),
                        row.integer("tickets_refunded"),
                        row.number("sales_amount"),
                        row.number("refund_amount"),
                        row.number("sales_amount") - row.number("refund_amount")),
                """
                SELECT daily_sales.sales_date, daily_sales.route_id, routes.name AS route_name, daily_sales.tickets_sold
                    , daily_sales.tickets_refunded, daily_sales.sales_amount, daily_sales.refund_amount
                FROM daily_sales
                JOIN routes ON routes.id = daily_sales.route_id
                WHERE daily_sales.sales_date BETWEEN $1 AND $2
                ORDER BY daily_sales.sales_date, routes.name, routes.id""",
                from, until);
    }

    public List<Report.Occupancy> findOccupancy(SqlSession session, LocalDate from, LocalDate until) {
        return session.findAll(
                row -> new Report.Occupancy(
                        row.uuid("route_id"),
                        row.text("route_name"),
                        Math.toIntExact(row.number("trip_count")),
                        row.number("tickets_sold"),
                        row.number("passengers_boarded"),
                        row.number("seat_km_sold"),
                        row.number("seat_km_offered"),
                        Report.percent(row.number("seat_km_sold"), row.number("seat_km_offered")),
                        row.number("sales_amount")),
                """
                SELECT routes.id AS route_id
                    , routes.name AS route_name
                    , count(*) AS trip_count
                    , sum(trip_results.tickets_sold)::bigint AS tickets_sold
                    , sum(trip_results.passengers_boarded)::bigint AS passengers_boarded
                    , sum(trip_results.seat_km_sold)::bigint AS seat_km_sold
                    , sum(trip_results.seat_km_offered)::bigint AS seat_km_offered
                    , sum(trip_results.sales_amount)::bigint AS sales_amount
                FROM trip_results
                JOIN routes ON routes.id = trip_results.route_id
                WHERE trip_results.departure_date BETWEEN $1 AND $2
                GROUP BY routes.id
                ORDER BY routes.name, routes.id""",
                from, until);
    }

    /** Costs and distance are added up on their own first, so that joining them doesn't multiply either. */
    public List<Report.BusCost> findBusCosts(SqlSession session, LocalDate from, LocalDate until) {
        return session.findAll(
                row -> new Report.BusCost(
                        row.uuid("bus_id"),
                        row.text("registration_number"),
                        Math.toIntExact(row.number("work_order_count")),
                        row.number("parts_cost"),
                        row.number("labor_cost"),
                        row.number("parts_cost") + row.number("labor_cost"),
                        row.number("distance_km"),
                        Report.costPerKm(
                                row.number("parts_cost") + row.number("labor_cost"), row.number("distance_km"))),
                """
                WITH costs AS (
                    SELECT bus_id
                        , sum(work_order_count) AS work_order_count
                        , sum(parts_cost)::bigint AS parts_cost
                        , sum(labor_cost)::bigint AS labor_cost
                    FROM bus_costs
                    WHERE month BETWEEN $1 AND $2
                    GROUP BY bus_id
                ), distances AS (
                    SELECT bus_id, sum(distance_km) AS distance_km
                    FROM trip_results
                    WHERE departure_date BETWEEN $1 AND $2
                    GROUP BY bus_id
                )
                SELECT buses.id AS bus_id
                    , buses.registration_number
                    , coalesce(costs.work_order_count, 0) AS work_order_count
                    , coalesce(costs.parts_cost, 0) AS parts_cost
                    , coalesce(costs.labor_cost, 0) AS labor_cost
                    , coalesce(distances.distance_km, 0) AS distance_km
                FROM costs
                FULL JOIN distances ON distances.bus_id = costs.bus_id
                JOIN buses ON buses.id = coalesce(costs.bus_id, distances.bus_id)
                ORDER BY buses.registration_number, buses.id""",
                from, until);
    }
}
