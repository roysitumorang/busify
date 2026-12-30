# Online payments

At the counter a customer can also pay online, through the payment gateway [Kasera Pay](https://pay.kasera.id/docs/api): by QRIS, a virtual account, or any method on Kasera's page. The booking turns paid by itself a moment after the customer paid.

## Words

- **Payment request**: a payment we asked Kasera for. A booking can have several, but at most one ever pays it.

  ```
  pending ──▶ paid
     ├──────▶ failed, expired
     └──────▶ refund_needed ──▶ refunded
  ```

- **Webhook**: the request Kasera sends us when a payment came in.
- **Hold**: the time an unpaid booking keeps its seats (BKG-05).

## Rules

- **PMT-01** Only a `held` booking gets a payment request, for its exact total. The payment ends when the hold ends, rounded down to whole minutes, so nobody can pay for seats that are gone. With less than a minute left it is refused.
- **PMT-02** Asking again for the same method shows the same payment while it is open. Another method makes another request. Kasera can't take a request back, so the first one stays payable; PMT-05 deals with that.
- **PMT-03** Only Kasera says that an online payment came in, by its webhook or its answer to PMT-06; the counter can't choose the method `kasera`. The amount must be right. The same webhook twice does nothing the second time. If the hold ended while the webhook was on its way, the booking gets its seats back, as long as they are free and the bus hasn't left.
- **PMT-04** A webhook counts only with a right signature (`Kasera-Signature-V1`) that is at most five minutes old.
- **PMT-05** Money that can't pay the booking any more (it was paid already, was cancelled, or its seats were sold) is never lost from sight: the request becomes `refund_needed`, ticketing is notified, and staff send the money back and write down how.
- **PMT-06** If a webhook gets lost, staff can ask Kasera how the payment stands.

Refunds of a cancelled booking are paid by staff, in cash or by bank transfer: Kasera has no automatic refund for QRIS and virtual accounts. Its fee isn't in our reports.

## Routes

| Route | Who | What |
|---|---|---|
| `GET /v1/payment_methods` | owner, ticketing | what Kasera has turned on; empty when online payments are off |
| `POST /v1/bookings/{id}/payment_requests` | owner, ticketing | `payment_method` (optional: without it the customer chooses on Kasera's page), `send_email` (EML-01) |
| `GET /v1/payment_requests` | owner, ticketing | the newest first; filter: `status` |
| `POST /v1/payment_requests/{id}/check` | owner, ticketing | PMT-06 |
| `POST /v1/payment_requests/{id}/refunded` | owner, ticketing | `note`: how the money went back |
| `POST /v1/payments/kasera` | public | the webhook; Kasera calls it |

## Example

```json
POST /v1/bookings/{id}/payment_requests
{"payment_method": "qris"}

→ {"id": "…", "status": "pending", "payment_type": "qr", "payment_code": "00020101…", "expires_at": "…",
   "checkout_url": "https://pay.kasera.id/p/…"}
```

`payment_type` says what to show: `qr` (draw `payment_code` as a QR code), `payment_code` (a virtual account number, with its `bank`) or `redirect` (open or draw `checkout_url`).

## Setting it up

1. In Kasera's dashboard make an API key, and a webhook endpoint with the address `https://<this API>/v1/payments/kasera`.
2. Set `KASERA_PAY_KEY` and `KASERA_PAY_WEBHOOK_SECRET`. Start with a key that begins with `kp_test_`: it moves no money.

[laukpauk-mock](https://github.com/roysitumorang/laukpauk-mock) can stand in for Kasera while developing: set `KASERA_PAY_BASE_URL=http://localhost:8090`, `KASERA_PAY_KEY=kp_test_mock` and `KASERA_PAY_WEBHOOK_SECRET=mock-kasera-webhook-secret`.

## Where to look

`PaymentRequestController` → `PaymentRequestService` → `PaymentRequestRepository`, `KaseraClient`; `BookingService.payOnline` books the payment. Table: `payment_requests`. Tests: `PaymentRequestApiTest`, `KaseraClientTest`.
