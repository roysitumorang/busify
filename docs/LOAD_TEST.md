# Load test

How fast the server is with half a year of history, what the test found, and how to repeat it.

## Results

Measured on 30 December 2026 on one machine with 2 processor cores that ran everything: PostgreSQL 19.0, Kafka 4.4.0, the server and the test's 50 clients. A real server with a database of its own does better. The same test differs by up to about a third from run to run here, so read these as sizes, not as promises.

The data: 63,300 trips, 1.3 million tickets, 20 routes, 100 buses. "Before" is the first version of the backend.

| 50 clients | Before, requests/s | After, requests/s | After, p50 | After, p99 |
|---|---|---|---|---|
| trip search | 84 | 1,120 to 1,340 | 35 to 41 ms | 87 to 94 ms |
| seat map | 1,924 | 1,716 to 2,086 | 23 to 26 ms | 45 to 65 ms |
| hold a seat, then pay | 791 | 841 to 912 | 52 to 59 ms | 85 to 104 ms |
| mixed: 70% search, 20% seats, 10% sales | 136 | 680 to 1,030 | | |

| | Before | After |
|---|---|---|
| finding a booking by the customer's name | 1.2 to 1.7 s | 3 ms; 0.2 s for a name that thousands have |
| most memory under load (50 clients) | 297 MB | about 230 MB |
| most events waiting for the reports, mixed traffic | about 800 | 8 |

With 200 clients the mixed traffic stayed at the same rate without an error; answers took longer (search p99 225 ms) and memory reached 315 MB. In a run of 4 minutes no request failed, no seat was sold twice, and every payment of all runs (77,170) was handled exactly once.

## What it found

1. **The trip search was planned again for every request.** The PostgreSQL driver only keeps statements shorter than 2,048 characters prepared, and this one is longer. `Database.LONGEST_PREPARED_STATEMENT` raises that limit. Pages of lists had their numbers written in the SQL, so each page was a new statement; they are parameters now. `PreparedStatementApiTest` guards both.
2. **Searches read all history.** The trip search read every trip a route ever had, and a search by name every booking ever made. The migration `add indexes for growing tables` gives them an index.
3. **Events were handled one by one**, so reports fell behind heavy sales. A server now handles 4 at once (`EventConsumer.WORKERS`).
4. **Java took more memory than it needs.** `-XX:+UseSerialGC -Xmx128m` saves about a quarter without a measurable loss of speed. `make run` uses it. Of what remains, about 100 MB is Java itself, not data.

## What it didn't fix

- `GET /v1/bookings` without a filter counts every booking: 50 ms at 1.5 million, and it grows. Filter by trip, code or name.
- When selling only, at over 350 payments a second, a few thousand events still queue up. They clear in about a second afterwards.

## Repeating it

On a machine you can spare, with a **new** database, because the seed fills it with half a year of trips:

```sh
createdb -O busify busify_load
export DB_URL=postgresql://busify:busify@localhost:5432/busify_load KAFKA_PREFIX=busify-load
make build
java -jar target/busify.jar migration run
java -jar target/busify.jar account create_owner owner "Load test"
psql "$DB_URL" -f loadtest/seed.sql
java -XX:+UseSerialGC -Xmx128m -jar target/busify.jar run
```

In another terminal, with the owner's password; the last argument is optional and prints the server's memory (Linux):

```sh
java loadtest/LoadTest.java http://localhost:8080 owner PASSWORD mixed 50 30 $(pgrep -f 'busify.jar run')
```

Scenarios: `search`, `seats`, `sell`, `mixed`. The test sells real seats: seed a new database after a few runs, or more and more seats are taken.

To see whether the reports keep up, compare the payments with the events that were handled:

```sql
SELECT (SELECT count(*) FROM payments WHERE kind = 'payment') - (SELECT count(*) FROM processed_events) AS waiting;
```
