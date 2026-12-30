# Events

When something happens that others need to know, the module publishes an event and goes on. The others follow a moment later, through Kafka. So selling a ticket doesn't wait for a report, and a report that fails doesn't stop a sale.

```
service ──▶ outbox_events ──▶ EventRelay ──▶ Kafka ──▶ EventConsumer ──▶ EventService.handle
        same transaction                                              one transaction with its effect
```

| Event | Topic | Published by | Handled by |
|---|---|---|---|
| `booking.paid` | ticketing | BookingService.pay | ReportService.addSale |
| `booking.cancelled` | ticketing | BookingService.cancel (paid bookings) | ReportService.addRefund |
| `trip.arrived` | ticketing | TripService.arrive | ReportService.addTripResult, BusService.addTripDistance |
| `work_order.completed` | assets | MaintenanceService.complete | ReportService.addBusCost |
| `spare_part.low` | assets | SparePartService | SparePartService.notifyLowStock |
| `email.requested` | messages | EmailService.queue… | EmailService.send, outside |
| `notification.created` | messages | NotificationService.notifyOnce | PushService.push, outside |

`KAFKA_PREFIX` comes in front of a topic: `busify-ticketing`. An event has the id of its record only; the handler reads the record.

**Outside** means that the handler calls another company's service. It is added with `onOutside`, runs without a transaction, so that a slow service holds no database connection, and itself knows what it already did (an email is `queued` or `sent`).

## Rules

- **EVT-01** An event is written to `outbox_events` in the transaction of its change. Both exist, or neither.
- **EVT-02** The relay deletes an event from the outbox only after Kafka has it on all replicas. If anything fails it is sent again.
- **EVT-03** So an event may arrive twice. A handler's transaction first writes the event's id to `processed_events`; if it is already there, nothing happens.
- **EVT-04** An event whose handler fails goes back to the outbox and waits 10 s, 40 s, 90 s and 160 s between attempts. After the 5th it goes to the topic `dead` with `last_error`, for a person.

A server handles 4 events at once, so events can be handled in any order. Handlers must not count on one coming before another, and add to a row (`x = x + 1`) instead of writing what they read before.

## Adding one

1. Add it to `EventName` with its topic.
2. Publish it: `eventService.publish(transaction, EventName.…, id)`, inside the transaction of the change.
3. Say who listens in `Application`: `.on(EventName.…, someService::method)`.
4. Add it to the table above, and test it with `eventually(…)` in an API test.

## Looking at the dead topic

```sh
kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic busify-dead --from-beginning
```

After fixing the cause, put the event back: insert it into `outbox_events` with `attempts` 0 and its old `id`.

## Where to look

`EventService`, `EventRelay` (LISTEN/NOTIFY, FOR UPDATE SKIP LOCKED), `EventConsumer` (a Kafka share group: every server takes events from every partition), `KafkaTopics`. Tables: `outbox_events`, `processed_events`. Tests: `EventApiTest`, `TicketingRulesTest`.
