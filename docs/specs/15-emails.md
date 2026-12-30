# Emails

Customers who leave an email address get their ticket by email, through [kirim.email](https://smtp-docs.kirim.email). The emails are in Indonesian.

| Kind | When |
|---|---|
| `payment_link` | the counter asks for it with the payment request |
| `ticket` | the booking is paid, however it was paid |
| `cancellation` | a paid booking is cancelled, by the customer or with its trip |

## Rules

- **EML-01** An email goes only to a booking with a `contact_email`. Without an address, or when kirim.email isn't set up, everything else works the same.
- **EML-02** An email is written in the transaction of the change and sent a moment later, so a slow or broken mail service never stops the counter. When kirim.email doesn't answer, limits us or has trouble, we try again (EVT-04); a refusal, or a fifth failure, makes the email `failed`.
- **EML-03** Staff can send the ticket of a paid booking again, also to a corrected address, which the booking then keeps.

What people typed (names, reasons) is always escaped in the HTML.

An email can arrive twice, when the server stops between sending it and writing that down. That is better than a ticket that never comes.

## Routes

| Route | Who | What |
|---|---|---|
| `POST /v1/bookings/{id}/email` | owner, ticketing | `email`: EML-03 |

`GET /v1/bookings/{id}` shows a booking's `emails` with their status.

## Setting it up

Verify the company's domain at kirim.email, then set `KIRIM_EMAIL_USERNAME`, `KIRIM_EMAIL_TOKEN`, `KIRIM_EMAIL_DOMAIN` and `KIRIM_EMAIL_FROM` (an address of that domain). The sender's name is the `company_name` of the settings.

## Where to look

`EmailService` queues and sends; `EmailContent` writes the text; `KirimEmailClient` calls kirim.email. Table: `emails`. Tests: `EmailApiTest`, `KaseraClientTest`.
