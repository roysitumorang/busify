# Notifications

Warnings for everyone with a role, read in the app.

| Kind | For | When |
|---|---|---|
| `bus_document_expiring` | mechanic | the latest document of its type expires within `reminder_days` |
| `driving_licence_expiring` | hr | the latest licence of its class expires within `reminder_days` |
| `service_due` | mechanic | a service is due soon or overdue (MNT-01) |
| `spare_part_low` | mechanic | the stock falls below the minimum (MNT-09) |

## Rules

- **NTF-01** Every day at 06:00, company time, we look for what expires or is due, over active buses and working employees. Each warning is written once for each expiry date; renewing ends it.
- **NTF-02** A notification belongs to a role: its people see it and mark it as read, for all of them. An owner sees all.

## Routes

| Route | Who | What |
|---|---|---|
| `GET /v1/notifications` | everyone signed in | the newest first; filter: `unread=true` |
| `POST /v1/notifications/{id}/read` | everyone signed in | NTF-02 |

## Where to look

`Application.remind` calls `remindExpiringDocuments`, `remindExpiringLicences` and `remindDueServices`; `NotificationService.notifyOnce` keeps a warning from coming twice (the constraint `notifications_occasion_key`). Table: `notifications`. Tests: `BusApiTest`, `EmployeeApiTest`, `MaintenanceApiTest`.
