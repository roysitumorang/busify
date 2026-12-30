# Bookings

The counter sells seats. A booking first holds them, then the customer pays; if they don't, the seats go back on sale.

## Words

- **Booking**: 1 to 10 seats for one customer, one trip and one journey. Its **code** (`K7M2QX`) is what people quote.
- **Ticket**: one seat for one passenger of a booking.
- **Segment**: the part of the route a ticket takes its seat for. Seat 1A can be sold from stop 1 to 2 and again from 2 to 3.

  ```
  held ──pay──▶ paid ──cancel──▶ cancelled
    ├──time runs out──▶ expired      ▲
    └──────────cancel────────────────┘
  ```

## Rules

- **BKG-01** A journey is on sale until the timetable's departure from its first stop. From the route's first stop it also ends when the bus leaves. For later stops it goes on while the bus is on its way.
- **BKG-02** Each passenger has their own seat, one that the bus type has.
- **BKG-03** A seat is sold once for each part of the route. The constraint `tickets_seat_overlap` guards it, also when two counters click at the same moment: one gets the seat, the other a clear message, and a refused booking keeps none of its seats.
- **BKG-04** The price is the journey's fare on the departure date. Without a fare there is no sale.
- **BKG-05** A hold lasts `seat_hold_minutes`, but never past the departure. An expired one gives its seats back at the next booking on that trip, and at the latest within a minute.
- **BKG-06** Payment is the exact total, by `cash` or `bank_transfer` (with its reference), before the hold ends, once. Online payments have their own rules ([14-online-payments.md](14-online-payments.md)).
- **BKG-07** Cancelling a paid booking gives back, counted from the departure at the passenger's stop: everything until `free_cancellation_hours` before; the price less `cancellation_fee_percent` until `no_refund_hours` before; nothing after that. After the departure, or with a passenger on board, it can't be cancelled.
- **BKG-08** A passenger boards with a paid ticket, once, while the trip is `boarding` or `departed`. A driver boards passengers of their own trips.
- **BKG-09** A code is 6 letters and digits, without those that sound or look alike (0 O, 1 I L, U V).
- **BKG-10** The search goes from city to city: every pair of stops in the two cities with a fare, that can still be booked, with the seats that are free for the whole journey.
- **BKG-11** Bookings are found by a part of the contact name, whatever its case, of at least 3 characters: fewer can't use the index, and would read every booking ever made.

## Routes

| Route | Who | What |
|---|---|---|
| `GET /v1/bookings` | owner, ticketing | filters: `code`, `q` (contact name), `trip_id`, `status` |
| `POST /v1/bookings` | owner, ticketing | see the example |
| `GET /v1/bookings/{id}` | owner, ticketing | with tickets, payments, payment requests and emails |
| `POST /v1/bookings/{id}/pay` | owner, ticketing | `method`, `amount`, `reference` |
| `POST /v1/bookings/{id}/cancel` | owner, ticketing | `reason`, `refund_method` |
| `POST /v1/tickets/{id}/board` | owner, ticketing, driver | BKG-08 |

The search is `GET /v1/trips/search?from_city_id=…&to_city_id=…&date=2027-06-04`.

## Example

```json
POST /v1/bookings
{"trip_id": "…", "from_stop": 1, "to_stop": 3, "contact_name": "Siti", "contact_phone": "081234567890",
 "contact_email": "siti@example.com",
 "passengers": [{"seat_number": "1A", "name": "Siti Aminah"}, {"seat_number": "1B", "name": "Budi"}]}

POST /v1/bookings/{id}/pay
{"method": "cash", "amount": 240000}
```

## Where to look

`BookingController` → `BookingSanitizer` → `BookingService` → `BookingRepository`. `Booking.refund`, `Booking.holdExpiry` and `Trip.isOnSale` are the rules about time. Tables: `bookings`, `tickets`, `payments`. Tests: `BookingApiTest` (with twenty counters at once), `TicketingRulesTest`, `BookingCodeTest`.
