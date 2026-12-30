# busify

The backend of a bus company: a JSON API for

- **ticketing**: routes, fares, trips, seat bookings, refunds, boarding
- **bus assets and maintenance**: buses, documents, regular services, work orders, spare parts
- **human resources**: employees, contracts, licences, attendance, leaves, payroll

Customers can pay online ([Kasera Pay](docs/specs/14-online-payments.md)) and get their ticket by email ([kirim.email](docs/specs/15-emails.md)); staff get [push notifications](docs/specs/16-push-notifications.md) (Firebase). Each is off until its settings in `.env` are filled in. The web app for the staff is [busify-client](https://github.com/roysitumorang/busify-client).

Written in plain Java 25 without a framework, on PostgreSQL 19 and Kafka 4.4.

## Start here

1. [docs/DEVELOPER_GUIDE.md](docs/DEVELOPER_GUIDE.md): the layers, one request from start to end, how to add a feature.
2. [docs/specs](docs/specs/README.md): what each feature does, rule by rule, with its routes.
3. [docs/TESTING.md](docs/TESTING.md): running and writing tests.
4. [docs/LOAD_TEST.md](docs/LOAD_TEST.md): how fast it is, and how to measure it.

## Requirements

| What | Version | For |
|---|---|---|
| JDK | 25 | building and running |
| Maven | 3.9 | building |
| PostgreSQL | 19, with ICU, `btree_gist` and `pg_trgm` (contrib) | the database |
| Kafka | 4.4, with share groups on (they are in a new cluster) | events |

Libraries: the Vert.x PostgreSQL client, `kafka-clients`, Jackson for JSON, and JUnit for tests.

## Run it

```sh
docker compose up -d              # PostgreSQL and Kafka; or use your own
cp .env.sample .env
make build
make keys >> .env                 # the last line of a name counts
java -jar target/busify.jar migration run
java -jar target/busify.jar account create_owner owner "Your Name"
make run
curl localhost:8080/health
```

The server also updates the schema at every start.

Without Docker, create the database like this:

```sql
CREATE ROLE busify LOGIN PASSWORD 'change-me';
CREATE DATABASE busify OWNER busify;
```

## Commands

| Command | Does |
|---|---|
| `make build` | `target/busify.jar`, with its libraries in `target/libs` |
| `make test`, `make test-api` | see [docs/TESTING.md](docs/TESTING.md) |
| `make run` | starts the server; Ctrl-C or SIGTERM lets running requests finish |
| `make migration name=create_washes` | the two empty files of a migration, `.up.sql` and `.down.sql` |
| `make migration-down`, `make migration-down count=3` | undoes the last migrations; lists them and asks first. **It deletes the data of the tables it drops** |
| `make migration-status` | which migrations ran |
| `make routes` | every route and who may call it |

## In production

- Put nginx or another proxy with TLS in front; the server speaks plain HTTP.
- Several servers can run side by side. They share events and scheduled tasks by themselves. Each takes up to `DB_MAX_CONNECTIONS` + 1 connections.
- Start it with `java -XX:+UseSerialGC -Xmx128m -jar target/busify.jar run`: about 230 MB with 50 clients at once. Raise `-Xmx` when many more work at the same time ([docs/LOAD_TEST.md](docs/LOAD_TEST.md)).
- `GET /health` answers 200 while the database does.
- The web app calls the API from the browser: put its address in `CORS_ORIGINS`, unless both share one address.
- Watch the topic `busify-dead`: an event there failed five times ([docs/specs/11-events.md](docs/specs/11-events.md)).

### Going back to an older version

1. Back up the database.
2. Stop every server: a server that starts applies its migrations again.
3. With the **newer** jar, which has the files: `java -jar busify.jar migration down <how many>`. `migration status` shows what is applied. Scripts add `--yes`.
4. Start the older jar.

A migration that only added something can usually stay. Once there is real data, a new migration that corrects the old one is safer than `down`.

## Not in it yet

Passengers booking by themselves, and calculating PPh 21 and BPJS.
