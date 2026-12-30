# Notifications

Messages for everyone with a role, or for one person. They are read in the app, and pushed to phones and computers ([16-push-notifications.md](16-push-notifications.md)). Their text is in Indonesian.

| Kind | For | When |
|---|---|---|
| `bus_document_expiring` | mechanic | the latest document of its type expires within `reminder_days` |
| `driving_licence_expiring` | hr | the latest licence of its class expires within `reminder_days` |
| `service_due` | mechanic | a service is due soon or overdue (MNT-01) |
| `spare_part_low` | mechanic | the stock falls below the minimum (MNT-09) |
| `online_payment_received` | ticketing | an online payment paid a booking (PMT-03) |
| `refund_needed` | ticketing | an online payment has to go back (PMT-05) |
| `leave_requested` | hr | someone asks for a leave |
| `trip_assigned`, `trip_cancelled` | each of the crew | they are put on a trip, or it is cancelled |
| `leave_decided` | the employee | HR approved or rejected their leave |

## Rules

- **NTF-01** Every day at 06:00, company time, we look for what expires or is due, over active buses and working employees. Each warning is written once for each expiry date; renewing ends it.
- **NTF-02** A notification belongs to a role: its people see it and mark it as read, for all of them. An owner sees all roles'.
- **NTF-03** A personal notification is for the account of an employee, and only that person sees it. An employee without an account gets none.

## Routes

| Route | Who | What |
|---|---|---|
| `GET /v1/notifications` | everyone signed in | the newest first; filter: `unread=true` |
| `POST /v1/notifications/{id}/read` | everyone signed in | NTF-02 |

## Where to look

`Application.remind` calls `remindExpiringDocuments`, `remindExpiringLicences` and `remindDueServices`; `NotificationService.notifyOnce` keeps a warning from coming twice (the constraint `notifications_occasion_key`). Table: `notifications`. Tests: `BusApiTest`, `EmployeeApiTest`, `MaintenanceApiTest`.
