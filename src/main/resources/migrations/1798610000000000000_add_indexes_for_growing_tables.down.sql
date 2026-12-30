-- the extension stays: a database administrator may have installed it, and it does no harm
DROP INDEX IF EXISTS bookings_contact_name_idx;
DROP INDEX IF EXISTS trips_departure_date_idx;
CREATE INDEX IF NOT EXISTS trips_route_id_idx ON trips (route_id, departure_date);
DROP INDEX IF EXISTS trips_route_departure_idx;
