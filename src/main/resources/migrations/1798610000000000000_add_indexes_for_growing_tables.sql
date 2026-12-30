-- found by the load test (docs/LOAD_TEST.md): these searches read more rows with every day of history

-- the trip search: the departures of a route around a day, instead of all it ever had
CREATE INDEX trips_route_departure_idx ON trips (route_id, departure_at);
DROP INDEX trips_route_id_idx;

-- the list of one day's trips
CREATE INDEX trips_departure_date_idx ON trips (departure_date, departure_at, id);

-- a customer's booking by a part of their name. Trigrams need a collation that tells upper from lower case, so the
-- search uses ILIKE with this one instead of the column's own case_insensitive
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE INDEX bookings_contact_name_idx ON bookings USING gin ((contact_name COLLATE "und-x-icu") gin_trgm_ops);
