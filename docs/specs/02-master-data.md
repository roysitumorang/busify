# Master data and settings

What the other modules build on: the company's rules, the places buses stop at, and the kinds of buses.

## Words

- **Terminal**: any place a bus stops: a terminal, a pool, an agent's office. It is in a city, and the city in a province.
- **Bus type**: buses with the same seats and facilities, such as "Executive 2-2". Fares are per bus type.
- **Seat plan**: `row_count` rows of `left_seats` + `right_seats`, then a back row of `back_row_seats` across, less the `removed_seats` (a door, a toilet). Rows count from the front, letters from the left:

  ```
  row_count 3, left 2, right 2, back row 5, removed 3D
    1A 1B    1C 1D
    2A 2B    2C 2D
    3A 3B    3C
    4A 4B 4C 4D 4E      → capacity 16
  ```

- **Setting**: one record with the rules a company chooses:

  | Field | At first | Meaning |
  |---|---|---|
  | `seat_hold_minutes` | 30 | how long an unpaid booking keeps its seats (BKG-05) |
  | `free_cancellation_hours` | 24 | cancelled this long before: everything back (BKG-07) |
  | `no_refund_hours` | 2 | cancelled later than this: nothing back (BKG-07) |
  | `cancellation_fee_percent` | 25 | the fee between the two (BKG-07) |
  | `bus_turnaround_minutes` | 60 | what a bus needs between two trips (TRP-03) |
  | `reminder_days`, `reminder_km` | 30, 1000 | how early to warn (NTF-01, MNT-01) |
  | `annual_leave_days` | 12 | per employee per year (LEV-01) |

## Rules

- **MST-01** What is still in use can't be deleted: a province with cities, a city with terminals, a terminal on a route, a bus type with buses. Deleting only hides a record; old trips still show it.
- **MST-02** Names are unique whatever their case (a city within its province, a terminal within its city). A deleted record's name is free again.
- **MST-03** The capacity is counted from the seat plan, never typed in. A removed seat must be one the plan has.
- **MST-04** The seat plan of a bus type can't change once it has trips, because tickets name its seats. Make a new bus type.
- **MST-05** Only an owner changes master data and settings; everyone signed in reads them. `no_refund_hours` is at most `free_cancellation_hours`.

## Routes

| Route | Who | What |
|---|---|---|
| `GET /v1/setting` | everyone signed in | the settings |
| `PUT /v1/setting` | owner | the whole record |
| `GET /v1/provinces` | everyone signed in | filter: `q` |
| `POST /v1/provinces` | owner | `name` |
| `GET /v1/provinces/{id}` | everyone signed in | one province |
| `PUT /v1/provinces/{id}` | owner | like creating |
| `DELETE /v1/provinces/{id}` | owner | MST-01 |
| `GET /v1/cities` | everyone signed in | filters: `q`, `province_id` |
| `POST /v1/cities` | owner | `province_id`, `name` |
| `GET /v1/cities/{id}` | everyone signed in | one city |
| `PUT /v1/cities/{id}` | owner | like creating |
| `DELETE /v1/cities/{id}` | owner | MST-01 |
| `GET /v1/terminals` | everyone signed in | filters: `q`, `city_id` |
| `POST /v1/terminals` | owner | `city_id`, `name`, `address` (optional) |
| `GET /v1/terminals/{id}` | everyone signed in | one terminal |
| `PUT /v1/terminals/{id}` | owner | like creating |
| `DELETE /v1/terminals/{id}` | owner | MST-01 |
| `GET /v1/bus_types` | everyone signed in | filter: `q` |
| `POST /v1/bus_types` | owner | `name`, the seat plan's fields, `facilities` |
| `GET /v1/bus_types/{id}` | everyone signed in | with `seat_plan` and `capacity` |
| `PUT /v1/bus_types/{id}` | owner | like creating |
| `DELETE /v1/bus_types/{id}` | owner | MST-01 |

## Example

```json
POST /v1/bus_types
{"name": "Executive 2-2", "row_count": 8, "left_seats": 2, "right_seats": 2, "back_row_seats": 5,
 "removed_seats": ["8C", "8D"], "facilities": ["ac", "toilet"]}
```

Facilities: `ac`, `toilet`, `reclining_seat`, `leg_rest`, `tv`, `wifi`, `usb_charger`, `blanket`, `smoking_area`.

## Where to look

`SettingController`, `LocationController`, `BusTypeController` and the classes named like them; `SeatPlan` numbers the seats. Tables: `settings`, `provinces`, `cities`, `terminals`, `bus_types`. Tests: `MasterDataApiTest`, `AssetRulesTest`, `SanitizerTest`.
