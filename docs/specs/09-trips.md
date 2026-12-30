# Trips

A trip is one departure of a bus with a crew on a route. This is where the modules meet: ticketing plans it, the workshop and the documents say whether the bus may go, and HR's licences and leaves say who may drive.

## Words

- **Crew**: 1 to 6 employees with a **duty**, `driver` or `conductor`.
- **Turnaround**: the time a bus needs after a trip (`bus_turnaround_minutes`).

  ```
  scheduled ──board──▶ boarding ──depart──▶ departed ──arrive──▶ arrived
      └──────cancel───────┴──────────────▶ cancelled
  ```

## Rules

- **TRP-01** A new trip departs in the future. It arrives after the minutes of the route's last stop.
- **TRP-02** The bus is active, with valid documents until the arrival (AST-04).
- **TRP-03** The trip takes the bus's calendar from the departure until the arrival plus the turnaround. It can't overlap another trip or a work order.
- **TRP-04** The crew has a driver. A driver has the job type `driver` and a licence for buses (HR-05), a conductor the job type `conductor`; all are employed on the days of the trip. The trip takes their calendars: nobody is on two trips at once, or on leave.
- **TRP-05** The status only moves along the arrows above.
- **TRP-06** Before departing we look again: the documents are still valid, the bus isn't in a work order that is still going on, and the bus and the crew have arrived from their other trips.
- **TRP-07** On arrival the crew is free at once and the bus after its turnaround, also when that is earlier than planned. The event `trip.arrived` adds the distance to the odometer (AST-02) and the trip to the report (RPT-02).
- **TRP-08** Before departing, a trip can get another bus of the same bus type and another crew. The old ones are free again.
- **TRP-09** Cancelling a trip cancels its bookings: a paid one gets everything back, the way it was paid (an online payment by bank transfer), whatever the time left.

A driver only sees and handles the trips they are on; others answer 404.

## Routes

| Route | Who | What |
|---|---|---|
| `GET /v1/trips` | owner, ticketing | filters: `date`, `route_id`, `bus_id`, `status` |
| `POST /v1/trips` | owner, ticketing | see the example |
| `GET /v1/trips/search` | owner, ticketing | see 10-bookings.md |
| `GET /v1/trips/mine` | everyone signed in | filters: `date`, `status`; for the crew |
| `GET /v1/trips/{id}` | owner, ticketing, driver | with stops and crew |
| `PUT /v1/trips/{id}/assignment` | owner, ticketing | `bus_id`, `crew` |
| `GET /v1/trips/{id}/seats` | owner, ticketing | `from_stop`, `to_stop`: every seat, free or not |
| `GET /v1/trips/{id}/manifest` | owner, ticketing, driver | the passengers, by stop and seat |
| `POST /v1/trips/{id}/board` | owner, ticketing, driver | passengers may get in |
| `POST /v1/trips/{id}/depart` | owner, ticketing, driver | TRP-06 |
| `POST /v1/trips/{id}/arrive` | owner, ticketing, driver | TRP-07 |
| `POST /v1/trips/{id}/cancel` | owner, ticketing | `reason` |

## Example

```json
POST /v1/trips
{"route_id": "…", "bus_id": "…", "departure_at": "2027-06-04T08:00:00+07:00",
 "crew": [{"employee_id": "…", "duty": "driver"}, {"employee_id": "…", "duty": "conductor"}]}
```

## Where to look

`TripController` → `TripSanitizer` → `TripService` → `TripRepository`, `CalendarRepository`. Tables: `trips`, `trip_crews`, `bus_schedules`, `employee_schedules`. Tests: `TripApiTest`, `TicketingRulesTest`; TRP-09 is in `BookingApiTest`.
