# Reports

Events add every sale, trip and work order to three small tables. A report reads those, so it stays fast however many tickets were ever sold. It is a moment behind.

## Rules

- **RPT-01** Sales count on the day of the payment, refunds on the day of the cancellation, per route. `net_amount` is one less the other, so a day with only refunds is negative.
- **RPT-02** Occupancy is seat-kilometres sold ÷ offered, for arrived trips by departure date: a seat sold for half the route counts half. Paid tickets count, also of passengers who didn't come.
- **RPT-03** A bus's cost is its completed work orders, in the month they were completed. `cost_per_km` divides it by the distance of its trips in the same months, and is empty for a bus that didn't drive.

A report covers at most 366 days.

## Routes

| Route | Who | What |
|---|---|---|
| `GET /v1/reports/sales` | owner, ticketing | `from`, `until` |
| `GET /v1/reports/occupancy` | owner, ticketing | `from`, `until` |
| `GET /v1/reports/bus_costs` | owner, mechanic | `from`, `until`: any day in the first and last month |

## Example

12 seats, 300 km. Three passengers go all the way, one goes 100 km: (3 × 300 + 1 × 100) ÷ (12 × 300) = 27.8%.

## Where to look

`ReportController` → `ReportService` → `ReportRepository`. Tables: `daily_sales`, `trip_results`, `bus_costs`. Tests: `BookingApiTest.reports`, `MaintenanceApiTest`, `TicketingRulesTest`.
