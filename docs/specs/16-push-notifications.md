# Push notifications

Every notification ([13-notifications.md](13-notifications.md)) also appears on the phones and computers of the people it is for, even when the web app is closed, through Firebase Cloud Messaging.

## Words

- **Installation id** (FID): Firebase's name for one browser on one device.
- **Push target**: an installation id with the account that is signed in there.

## Rules

- **PSH-01** A notification for a role goes to the browsers of its people and of the owners; a personal one only to that person's.
- **PSH-02** A browser belongs to whoever signed in on it last. When that sign-in ends (signing out, a new password, a deleted account, its time) the browser gets nothing more.
- **PSH-03** A browser that Firebase doesn't know any more is forgotten.
- **PSH-04** Trouble with one browser doesn't stop the others. We try again only when nobody was reached, so nobody sees a message twice.

A push has the title, the text, and as data `kind`, `record_id` and `notification_id`, with which the app opens the right page.

## Routes

| Route | Who | What |
|---|---|---|
| `POST /v1/push_targets` | everyone signed in | `fid`: registers this browser |
| `DELETE /v1/push_targets/{fid}` | everyone signed in | turns push off for this browser |
| `GET /v1/features` | everyone signed in | which outside services are set up: `online_payments`, `emails`, `push_notifications` |

## Setting it up

In the Firebase console make a project with a web app, and under *Service accounts* a private key. Set `FIREBASE_PROJECT_ID`, and `GOOGLE_APPLICATION_CREDENTIALS` to that JSON file in base64. The web app needs the project's web config and VAPID key ([busify-client](https://github.com/roysitumorang/busify-client)).

## Where to look

`PushTargetController` → `PushService` → `PushTargetRepository`, `FirebaseClient`. Table: `push_targets`. Tests: `PushApiTest`.
