# Routes and fares

## Words

- **Route**: a line such as Medan – Siantar – Parapat, with its **stops** in order. Each stop has its distance and minutes from the first one; a trip's timetable comes from these.
- **Stop number**: 1 for the first stop, 2 for the next. A **journey** is from one stop number to a later one: 1 → 3.
- **Fare**: the price of a journey for a bus type, for departures in a period. Each journey has its own fare: 1 → 3 isn't 1 → 2 plus 2 → 3.

## Rules

- **RTE-01** A route has 2 to 50 stops at different terminals. The first is at 0 km and 0 minutes; both grow at every stop.
- **RTE-02** The stops can't change once the route has fares or trips, because these name stops by number. Its code and name can.
- **RTE-03** A route with trips to finish can't be deleted. A deleted route still shows on its old trips.
- **RTE-04** A journey has one price per bus type on any day; PostgreSQL refuses periods that overlap. To change a price, end the old fare and add the new one from the next day. Sold tickets keep their price.

## Routes

| Route | Who | What |
|---|---|---|
| `GET /v1/routes` | owner, ticketing | filter: `q` |
| `POST /v1/routes` | owner | see the example |
| `GET /v1/routes/{id}` | owner, ticketing | with its stops |
| `PUT /v1/routes/{id}` | owner | like creating |
| `DELETE /v1/routes/{id}` | owner | RTE-03 |
| `GET /v1/routes/{id}/fares` | owner, ticketing | all fares, past ones too |
| `POST /v1/routes/{id}/fares` | owner | `bus_type_id`, `from_stop`, `to_stop`, `price`, `valid_from`, `valid_until` (optional) |
| `PUT /v1/fares/{id}/end` | owner | `valid_until`: the last departure day |
| `DELETE /v1/fares/{id}` | owner | a fare typed in by mistake |

## Example

```json
POST /v1/routes
{"code": "MDN-PRP", "name": "Medan – Parapat", "stops": [
  {"terminal_id": "…", "distance_km": 0, "minutes_from_start": 0},
  {"terminal_id": "…", "distance_km": 128, "minutes_from_start": 150},
  {"terminal_id": "…", "distance_km": 176, "minutes_from_start": 240}]}
```

## Where to look

`RouteController` → `RouteSanitizer` → `RouteService` → `RouteRepository`; `Route.areStopsInOrder` is RTE-01. Tables: `routes`, `route_stops`, `fares`. Tests: `TripApiTest`, `TicketingRulesTest`, `SanitizerTest`.
