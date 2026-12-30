# Specifications

One file per feature. Each has the same parts:

1. **What it is for**, in a few sentences.
2. **Words** that have a special meaning.
3. **Rules**, each with a number such as `BKG-07`. The code that carries out a rule and the tests that check it name the same number, so `grep -rn BKG-07 .` shows the rule, its code and its tests.
4. **Routes**, with who may call them. An owner may call every route.
5. **Example**, with real requests.
6. **Where to look** in the code.

| File | Feature | Rules |
|---|---|---|
| [01-users.md](01-users.md) | accounts, roles, signing in | USR |
| [02-master-data.md](02-master-data.md) | settings, provinces, cities, terminals, bus types | MST |
| [03-bus-assets.md](03-bus-assets.md) | buses, documents, odometers | AST |
| [04-maintenance.md](04-maintenance.md) | regular services, work orders, spare parts | MNT |
| [05-employees.md](05-employees.md) | positions, employees, contracts, driving licences | HR |
| [06-payroll.md](06-payroll.md) | salaries and payslips | PAY |
| [07-attendance-and-leaves.md](07-attendance-and-leaves.md) | shifts, clocking in and out, leaves | ATT, LEV |
| [08-routes-and-fares.md](08-routes-and-fares.md) | routes, stops, prices | RTE |
| [09-trips.md](09-trips.md) | planning and driving trips | TRP |
| [10-bookings.md](10-bookings.md) | selling seats, refunds, boarding | BKG |
| [11-events.md](11-events.md) | how modules tell each other things through Kafka | EVT |
| [12-reports.md](12-reports.md) | sales, occupancy, bus costs | RPT |
| [13-notifications.md](13-notifications.md) | messages for the staff | NTF |
| [14-online-payments.md](14-online-payments.md) | paying through Kasera Pay | PMT |
| [15-emails.md](15-emails.md) | tickets and payment links by email | EML |
| [16-push-notifications.md](16-push-notifications.md) | notifications on phones and computers | PSH |

`SpecificationTest` keeps this true: it fails when a rule has no test, when the code names a rule that isn't written here, or when a route or its roles differ from the tables here.

## Every request and answer

- JSON in, JSON out. Send `Authorization: Bearer <id_token>`.
- Every answer has the same envelope, also an error:

  ```json
  {
    "request_id": "6ba3451b-ac73-483e-8481-2ac53f5e75a2",
    "request_url": "POST /v1/bookings",
    "status_code": 422,
    "status": "Unprocessable Entity",
    "message": "a seat was just taken, please choose another one",
    "timestamp": "2027-06-02T01:00:00Z",
    "latency": "7ms",
    "data": null
  }
  ```

- Send `X-Request-Id` to use your own id; it is in the answer and in the log.
- Times are RFC 3339 in UTC (`2027-06-02T01:00:00Z`); send them with any offset (`2027-06-02T08:00:00+07:00`). Dates are `2027-06-02`, and mean the company's day (`TIME_ZONE`).
- Money is whole rupiah.
- A `PUT` sends the whole record: a field that is left out becomes empty.
- Lists take `page` (from 1) and `limit` (1 to 100, 10 when missing) and answer `{"rows": [...], "page", "limit", "pages", "total"}`. `q` searches in the name.

| Status | Meaning |
|---|---|
| 200, 201 | done; 201 made something new |
| 204 | done, nothing to say |
| 400 | the request can't be read; `message` lists every wrong field |
| 401 | not signed in |
| 403 | signed in, but not with a role that may do this |
| 404 | there is no such record |
| 422 | a rule below says no; `message` says which |
| 502 | an outside service, such as the payment gateway, failed or refused; `message` says which |
| 500 | our mistake; look for the `request_id` in the log |

`GET /ping` and `GET /health` are for monitoring:

| Route | Who | What |
|---|---|---|
| `GET /ping` | public | the process runs |
| `GET /health` | public | the database answers too |
