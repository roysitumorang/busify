# Testing

| | Unit tests | API tests |
|---|---|---|
| Run | `make test` | `make test-api` |
| Need | nothing | PostgreSQL 19 and Kafka 4.4 |
| Take | seconds | about a minute |
| Check | rules, sanitizers, tokens, SQL helpers, that specifications and code agree | every route, constraint and event, through HTTP |
| Where | next to the class they test | `src/test/java/…/api`, tagged `api` |

GitHub runs both on every push to `dev` and on pull requests (`.github/workflows/test.yml`).

## Running the API tests

They start the whole server on a free port, so PostgreSQL and Kafka must run. With Docker:

```sh
docker compose up -d
docker compose exec postgres createdb -U busify busify_test
export TEST_DB_URL=postgresql://busify:busify@localhost:5432/busify_test
export TEST_KAFKA_BROKERS=localhost:9092
make test-api
```

The database user must be allowed to create databases (`ALTER ROLE busify CREATEDB;`, already so with Docker): the migration tests use `busify_test_migrations`, which they create and drop.

**The test database is emptied at every start.** Its URL must contain `test`, or the tests refuse to run.

One class or one test: `mvn test -Dtest.groups=api -Dtest=BookingApiTest#refunds`.

Kasera, kirim.email and Firebase are never really called: `FakeServices` stands in for them inside the test run, and keeps what we sent.

## Writing one

- Name the rule in `@DisplayName`: `"BKG-07: the refund depends on the time left"`. `SpecificationTest` looks for it.
- `CompanyApiTest` makes what most tests need: `createBus`, `createDriver`, `createRoute`. Each test makes its own records, so tests run in any order.
- `CLOCK` stands still until you move it: `CLOCK.advance(Duration.ofMinutes(30))`. It starts at 2 June 2027, 08:00 in Jakarta. Set it back when you moved it.
- `.expect(422, "already on board")` checks the status and a part of the message.
- What comes through Kafka takes a moment: `eventually("the sales are in the report", () -> …)`.
