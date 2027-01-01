# gvoRBA

**Geoff Vargo's Own Room Booking App**

[![Backend CI](https://github.com/geoffvargo/gvoRBA/actions/workflows/backend.yml/badge.svg)](https://github.com/geoffvargo/gvoRBA/actions/workflows/backend.yml)
[![Frontend CI](https://github.com/geoffvargo/gvoRBA/actions/workflows/frontend.yml/badge.svg)](https://github.com/geoffvargo/gvoRBA/actions/workflows/frontend.yml)

**Live site:** https://d38ts9jzxh4ijl.cloudfront.net/

## What it is

gvoRBA is a web app for finding and booking conference rooms, where two bookings can never overlap in the same room.
It is a full-stack portfolio project built with Angular 21, Spring Boot 4 and PostgreSQL.

<!-- TODO: save a screenshot of /rooms/:id, showing the week calendar, as docs/images/room-calendar.png.
     Then replace the placeholder line below with:
     ![A room's week calendar](docs/images/room-calendar.png) -->

## Architecture

```mermaid
flowchart LR
    B[Browser] --> CF[CloudFront]
    CF -->|pages and assets| S3[S3: Angular 21 app]
    CF -->|API and OAuth2 paths| EC2[EC2: Spring Boot 4 in Docker]
    EC2 --> DB[(PostgreSQL)]
```

- **One origin.** CloudFront serves the Angular app and forwards API calls to the backend, so the browser talks to a
  single address.
- **Database changes.** Flyway migrations create and update the schema when the backend starts.
- **Deployment.** GitHub Actions tests every pull request that changes the backend or frontend. A merge to `master`
  deploys that part: the frontend to S3, and the backend as a Docker image through Amazon ECR to EC2. The workflows
  sign in to AWS with OIDC, so no long-lived AWS access keys are stored in GitHub.

## Highlights

- **No double bookings.** A PostgreSQL exclusion constraint rejects overlapping bookings, even when requests arrive at
  the same moment. A test sends 8 simultaneous requests for one slot to a real PostgreSQL database and checks that
  exactly one succeeds. ([ADR-0001](docs/adr/ADR-0001.md), [ADR-0009](docs/adr/ADR-0009.md))
- **Two-factor sign-in.** Users can add an authenticator app (TOTP). Its secrets are encrypted in the database, each
  code works once, and single-use recovery codes cover a lost phone. ([ADR-0006](docs/adr/ADR-0006.md))
- **Google and GitHub sign-in.** Signing in with a provider links to an existing account with the same email address, and
  no token ever appears in a URL. ([ADR-0007](docs/adr/ADR-0007.md))
- **State in Angular signals.** Each store is an injectable service that holds signals, with no separate state library.
  ([ADR-0003](docs/adr/ADR-0003.md))
- **Hand-built calendar.** The week view uses CSS Grid and subgrid instead of a calendar library.
  ([ADR-0005](docs/adr/ADR-0005.md))

## Try it

Open the [live site](https://d38ts9jzxh4ijl.cloudfront.net/), then create an account on the
[sign-up page](https://d38ts9jzxh4ijl.cloudfront.net/signup) or sign in with Google or GitHub.

New accounts are regular members: they can browse rooms and manage their own bookings. To see the admin pages, run the
app locally and sign in as `admin`.

## Run locally

You need Docker, Java 21, and Node.js 20.19+, 22.12+ or 24+.

**1. Start the database.** From the repository root:

```bash
docker compose up -d
```

This starts PostgreSQL only. The backend and frontend run separately.

**2. Start the backend.** Set these environment variables first:

| Variable                  | Value                                                                                           |
|---------------------------|-------------------------------------------------------------------------------------------------|
| `JWT_SECRET`              | A Base64 key of at least 32 bytes. Make one with `openssl rand -base64 48`. |
| `MFA_ENCRYPTION_PASSWORD` | Any password. It encrypts the two-factor secrets, so keep the same value between runs.          |
| `MFA_ENCRYPTION_SALT`     | At least 16 hexadecimal characters, such as `0123456789abcdef`. Keep the same value between runs. |
| `SEED_PASSWORD`           | The password for the two demo accounts, `user1` and `admin`.                                    |
| `SPRING_PROFILES_ACTIVE`  | `dev`, which creates the demo accounts.                                                         |

Then, from `backend/gvoRBA-Backend`:

```bash
./mvnw spring-boot:run
```

The API runs at `http://localhost:8080`. To check it, open `http://localhost:8080/api/health`.

**3. Start the frontend.** From `frontend/gvorba-frontend`:

```bash
npm ci
npm start
```

Open `http://localhost:4200` and sign in as `user1` or `admin` with your `SEED_PASSWORD`.

**Optional services.** These are off or incomplete in a local run:

- **Google and GitHub sign-in** need your own OAuth2 client IDs and secrets. Under the `dev` profile, they finish at a
  test endpoint instead of the Angular app.
- **Email** goes to `localhost:1025` under the `dev` profile. Run a local mail catcher there to see the messages.
- **Google Calendar sync** is off unless `GOOGLE_CAL_ENABLED` is `true`.

**Run the tests.** The backend tests need Docker, the database from step 1, and both `MFA_` variables:

```bash
./mvnw verify
```

For the frontend:

```bash
npm test
```

## Docs

- [Specification](docs/gvoRBA_specifications.md): requirements, data model, API, and
  [known gaps](docs/gvoRBA_specifications.md#12-known-gaps-spec-vs-master)
- Architecture decision records:
  - [ADR-0001](docs/adr/ADR-0001.md): preventing double bookings
  - [ADR-0002](docs/adr/ADR-0002.md): stateless JWT authentication
  - [ADR-0003](docs/adr/ADR-0003.md): Angular signals for state
  - [ADR-0004](docs/adr/ADR-0004.md): loading a room's bookings by date range
  - [ADR-0005](docs/adr/ADR-0005.md): the room calendar
  - [ADR-0006](docs/adr/ADR-0006.md): two-factor authentication
  - [ADR-0007](docs/adr/ADR-0007.md): OAuth2 sign-in handoff
  - [ADR-0008](docs/adr/ADR-0008.md): one-way Google Calendar sync
  - [ADR-0009](docs/adr/ADR-0009.md): booking rules enforced on the server
- [Fix write-ups](docs/fixes/): notes on bugs that took some work to track down
