-- Data for the load test: 20 cities, 20 routes of 5 stops, 100 buses, 300 trips a day from 180 days ago until 30
-- days ahead, and about 1.3 million tickets. Run it on a new database after the migrations and after creating the
-- owner (see docs/LOAD_TEST.md). Never on a database you want to keep.
\set ON_ERROR_STOP on
BEGIN;
INSERT INTO provinces (name, created_at, updated_at) VALUES ('Load', 0, 0);
INSERT INTO cities (province_id, name, created_at, updated_at)
SELECT provinces.id, 'City ' || lpad(n::text, 2, '0'), 0, 0 FROM provinces, generate_series(1, 20) AS n;
INSERT INTO terminals (city_id, name, created_at, updated_at) SELECT id, 'Terminal', 0, 0 FROM cities;
INSERT INTO bus_types (name, row_count, left_seats, right_seats, back_row_seats, capacity, facilities, created_at, updated_at)
VALUES ('Executive', 10, 2, 2, 5, 45, '{ac,toilet}', 0, 0);
INSERT INTO buses (bus_type_id, registration_number, fleet_number, brand, chassis_number, engine_number
    , manufacture_year, status, odometer_km, created_at, updated_at)
SELECT bus_types.id, 'BK ' || n, 'F' || n, 'Hino', 'C' || n, 'E' || n, 2024, 'active', 0, 0, 0
FROM bus_types, generate_series(1, 100) AS n;
INSERT INTO routes (code, name, created_at, updated_at)
SELECT 'R' || lpad(n::text, 2, '0'), 'Route ' || n, 0, 0 FROM generate_series(1, 20) AS n;
-- route n goes through the cities n, n + 1, ... n + 4 (after 20 comes 1)
INSERT INTO route_stops (route_id, stop_order, terminal_id, distance_km, minutes_from_start)
SELECT routes.id, s, terminals.id, (s - 1) * 100, (s - 1) * 120
FROM routes
CROSS JOIN generate_series(1, 5) AS s
JOIN cities ON cities.name = 'City ' || lpad(((substr(routes.code, 2)::integer + s - 2) % 20 + 1)::text, 2, '0')
JOIN terminals ON terminals.city_id = cities.id;
INSERT INTO fares (route_id, bus_type_id, from_stop, to_stop, price, valid_during, created_at, updated_at)
SELECT routes.id, bus_types.id, f, t, (t - f) * 50000, '[2020-01-01,)', 0, 0
FROM routes, bus_types, generate_series(1, 4) AS f, generate_series(2, 5) AS t WHERE f < t;
-- 15 departures a day on each route, every hour from 06:00 to 20:00 in Jakarta
CREATE TEMPORARY TABLE plan AS
SELECT routes.id AS route_id, day::date AS day, hour, day::date < current_date AS is_past
    , extract(epoch FROM (day::date + make_interval(hours => hour)) AT TIME ZONE 'Asia/Jakarta')::bigint
        * 1000000000 AS departure_at
    , 'BK ' || ((substr(routes.code, 2)::integer * 15 + hour) % 100 + 1) AS registration_number
FROM routes, generate_series(current_date - 180, current_date + 30, interval '1 day') AS day, generate_series(6, 20) AS hour;
INSERT INTO trips (route_id, bus_id, bus_type_id, departure_at, arrival_at, departure_date, status, arrived_at
    , created_at, updated_at)
SELECT plan.route_id, buses.id, buses.bus_type_id, plan.departure_at, plan.departure_at + 28800000000000, plan.day
    , CASE WHEN is_past THEN 'arrived' ELSE 'scheduled' END
    , CASE WHEN is_past THEN plan.departure_at + 28800000000000 END, 0, 0
FROM plan JOIN buses ON buses.registration_number = plan.registration_number
ORDER BY plan.departure_at;
-- past trips: 24 bookings of one seat, half of the route each time. Coming trips stay empty for the test to sell
INSERT INTO bookings (code, trip_id, from_stop, to_stop, contact_name, contact_phone, status, total_amount
    , hold_expires_at, paid_at, created_at, updated_at)
SELECT 'L' || row_number() OVER (), trips.id, CASE WHEN n <= 12 THEN 1 ELSE 3 END, CASE WHEN n <= 12 THEN 3 ELSE 5 END
    , 'Customer ' || n, '0812', 'paid', 100000, 0, trips.departure_at - 86400000000000, 0, 0
FROM trips, generate_series(1, 24) AS n WHERE trips.status = 'arrived';
INSERT INTO tickets (booking_id, trip_id, seat_number, segment, passenger_name, price, status)
SELECT numbered.id, numbered.trip_id, (n - 1) / 4 + 1 || chr(65 + (n - 1) % 4)
    , int4range(from_stop, to_stop), contact_name, total_amount, 'boarded'
FROM (
    SELECT *, (row_number() OVER (PARTITION BY trip_id, from_stop))::integer AS n FROM bookings
) AS numbered;
COMMIT;
VACUUM ANALYZE trips, bookings, tickets, routes, route_stops, fares, buses, bus_types, cities, terminals;
