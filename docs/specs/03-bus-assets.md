# Buses, documents and odometers

The company's buses, the papers they need on the road, and how far they drove.

## Words

- **Fleet number**: the company's own number on the bus.
- **Document**: `stnk` (registration), `kir` (roadworthiness test), `insurance`, `route_permit`. A renewal is a new document, so the history stays; the one that expires last counts.
- **Calendar**: the table `bus_schedules`. Trips and work orders write the time they take a bus. One PostgreSQL constraint refuses two entries that overlap; that is how ticketing and the workshop never plan the same bus twice.

## Rules

- **AST-01** The registration, fleet, chassis and engine number each belong to one bus. A new bus is `active`.
- **AST-02** An odometer never goes back. It grows by a reading, by a completed work order, and by itself with the length of the route when a trip arrives.
- **AST-03** A bus that has a trip or a work order now or later can't retire, change its type or be deleted. Cancel or reassign those first.
- **AST-04** To be on a trip a bus needs an `stnk`, a `kir` and an `insurance` that are valid until the day it arrives, that day included. A document doesn't expire before it is issued.

## Routes

| Route | Who | What |
|---|---|---|
| `GET /v1/buses` | owner, ticketing, mechanic | filters: `q` (registration number), `bus_type_id`, `status` |
| `POST /v1/buses` | owner, mechanic | see the example |
| `GET /v1/buses/{id}` | owner, ticketing, mechanic | one bus |
| `PUT /v1/buses/{id}` | owner, mechanic | like creating, with `status` (`active`, `retired`), without `odometer_km` |
| `DELETE /v1/buses/{id}` | owner, mechanic | AST-03 |
| `GET /v1/buses/{id}/odometer_readings` | owner, mechanic | the newest first |
| `POST /v1/buses/{id}/odometer_readings` | owner, mechanic | `reading_km` |
| `GET /v1/buses/{id}/documents` | owner, ticketing, mechanic | all documents of the bus |
| `POST /v1/buses/{id}/documents` | owner, mechanic | `document_type`, `document_number`, `issued_on`, `expires_on` |
| `GET /v1/bus_documents` | owner, mechanic | `expires_until`: what needs renewing by that date |
| `PUT /v1/bus_documents/{id}` | owner, mechanic | like creating |
| `DELETE /v1/bus_documents/{id}` | owner, mechanic | a document typed in by mistake |

## Example

```json
POST /v1/buses
{"bus_type_id": "…", "registration_number": "BK 7001 AA", "fleet_number": "101", "brand": "Hino RK8",
 "chassis_number": "MJERK8JSKHJN12345", "engine_number": "J08EUGJ12345", "manufacture_year": 2024,
 "purchased_on": "2024-03-01", "purchase_price": 1450000000, "odometer_km": 120000}
```

## Where to look

`BusController` → `BusSanitizer` → `BusService` → `BusRepository`, `CalendarRepository`; `BusDocument.missingOn` is AST-04. Tables: `buses`, `bus_documents`, `odometer_readings`, `bus_schedules`. Tests: `BusApiTest`, `AssetRulesTest`.
