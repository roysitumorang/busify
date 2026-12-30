# Maintenance and spare parts

Regular services are never forgotten, repairs are planned around trips, and every part and rupiah is accounted for.

## Words

- **Service schedule**: a regular service of one bus: "engine oil every 10,000 km or 180 days". It is `not_due`, `due_soon` or `overdue`.
- **Work order**: a bus in the workshop, for a `service` or a `repair`.

  ```
  planned ──start──▶ in_progress ──complete──▶ completed
     └────cancel─────────┴──────────────────▶ cancelled
  ```

- **Movement**: a change of the stock of a spare part: `purchase`, `adjustment` (after counting the shelf), `usage` and `return` (by work orders).

## Rules

- **MNT-01** A service has an interval in km, in days, or both. It is overdue once the odometer or the date reaches the next one, whichever comes first, and due soon within the settings' `reminder_km` or `reminder_days`.
- **MNT-02** A work order takes the bus's calendar for its planned time, so it can't overlap a trip or another work order. Planning again (`planned_time`) follows the same rule.
- **MNT-03** The status only moves along the arrows above. Work starts before its planned end; started early, the bus is taken from that moment.
- **MNT-04** Parts are used only while the work order is `in_progress`. They cost their average cost at that moment.
- **MNT-05** The stock never goes below 0. People write purchases and adjustments (with a note); only work orders write usage and returns. A part with stock can't be deleted.
- **MNT-06** Completing needs the odometer and the labour cost. It sets the bus's odometer, restarts the service schedule from that day and distance, gives back the rest of the planned time, and tells the reports (`work_order.completed`).
- **MNT-07** Cancelling puts every part back in the stock, sets the cost to 0 and frees the bus.
- **MNT-08** A purchase moves the average cost: 10 at 1,000 and 10 at 2,000 make 20 at 1,500. Other movements keep it.
- **MNT-09** When the stock falls below `minimum_quantity`, the mechanics get one notification (`spare_part.low`).
- **MNT-10** The mechanic of a work order is an employee with the job type `mechanic` who still works for the company.

## Routes

| Route | Who | What |
|---|---|---|
| `GET /v1/buses/{id}/service_schedules` | owner, mechanic | each with how `due` it is |
| `POST /v1/buses/{id}/service_schedules` | owner, mechanic | `name`, `interval_km`, `interval_days`, `last_service_km`, `last_service_on` |
| `GET /v1/service_schedules/due` | owner, mechanic | overdue and due soon, over all active buses |
| `PUT /v1/service_schedules/{id}` | owner, mechanic | like creating |
| `DELETE /v1/service_schedules/{id}` | owner, mechanic | the service isn't needed any more |
| `GET /v1/work_orders` | owner, mechanic | filters: `bus_id`, `status` |
| `POST /v1/work_orders` | owner, mechanic | see the example |
| `GET /v1/work_orders/{id}` | owner, mechanic | with the parts used |
| `PUT /v1/work_orders/{id}/planned_time` | owner, mechanic | `planned_start_at`, `planned_end_at` |
| `POST /v1/work_orders/{id}/start` | owner, mechanic | MNT-03 |
| `POST /v1/work_orders/{id}/parts` | owner, mechanic | `spare_part_id`, `quantity` |
| `POST /v1/work_orders/{id}/complete` | owner, mechanic | `odometer_km`, `labor_cost`, `notes` (optional) |
| `POST /v1/work_orders/{id}/cancel` | owner, mechanic | `reason` |
| `GET /v1/spare_parts` | owner, mechanic | filters: `q`, `low=true` (below the minimum) |
| `POST /v1/spare_parts` | owner, mechanic | `sku`, `name`, `unit`, `minimum_quantity` |
| `GET /v1/spare_parts/{id}` | owner, mechanic | with `stock_quantity` and `average_cost` |
| `PUT /v1/spare_parts/{id}` | owner, mechanic | like creating |
| `DELETE /v1/spare_parts/{id}` | owner, mechanic | MNT-05 |
| `GET /v1/spare_parts/{id}/movements` | owner, mechanic | the newest first |
| `POST /v1/spare_parts/{id}/movements` | owner, mechanic | `movement_type`, `quantity`, `unit_cost` (purchase), `note` (adjustment) |

## Example

```json
POST /v1/work_orders
{"bus_id": "…", "service_schedule_id": "…", "mechanic_id": "…", "work_type": "service",
 "description": "Engine oil and filter",
 "planned_start_at": "2027-06-02T09:00:00+07:00", "planned_end_at": "2027-06-02T12:00:00+07:00"}
```

## Where to look

`MaintenanceController` → `MaintenanceService` → `MaintenanceRepository`; `SparePartController` → `SparePartService` → `SparePartRepository`. The arithmetic is in `ServiceSchedule.dueOn` and `SparePart`. Tables: `service_schedules`, `work_orders`, `spare_parts`, `spare_part_movements`, `bus_schedules`. Tests: `MaintenanceApiTest`, `AssetRulesTest`.
