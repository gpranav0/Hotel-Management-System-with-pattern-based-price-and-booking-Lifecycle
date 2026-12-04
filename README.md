# Hotel Management

A Java 17 desktop and console app for guest registration, room reservations, billing, and housekeeping. Interactive sessions save data to disk. Payments are simulated.

## Web front desk

Run `docker compose up -d --build` from the project folder and open [the front desk](http://localhost:8080/).
Spring Boot serves the original HTML, CSS, and JavaScript from `src/main/resources/static`.
The web app uses the same PostgreSQL data as the REST API.

One deployment supports multiple hotels. Each hotel's accounts, rooms, bookings, and settings are scoped separately within PostgreSQL. A hotel administrator or manager can change its name under **Hotel settings**. The shared sign-in page uses the platform name from `HOTEL_WORKSPACE_NAME`.

On a fresh database, the first setup creates the platform superuser and the first hotel. For an existing installation, startup assigns existing accounts and data to the first hotel and grants the existing administrator `hms@gmail.com` platform access. The superuser can use **All hotels** to switch dashboards and review each hotel's accounts.

After platform setup, **Register a hotel** creates a separate hotel and its administrator. The administrator shares the hotel's registration code from **Hotel settings**. Staff select **Request staff access**, enter that code, and request a role:

- **Front desk** can manage guests, bookings, quotes, payments, and check-in and checkout.
- **Housekeeping** can view the cleaning queue and update cleaning status.
- **Manager** can use all hotel operations, including maintenance, reporting, and audit.

Administrators can approve their hotel's requests under **Staff accounts → Review account requests**, or create an active staff account directly. A pending account cannot sign in. Each email signs into one account. PostgreSQL stores BCrypt password hashes, and the browser session expires after 30 minutes of inactivity.

## Spring Boot API and PostgreSQL

```powershell
docker compose up -d --build
```

The API listens locally on port 8080. Set `HOTEL_API_PORT` to use a different port. PostgreSQL runs on the Compose network and stores its data in a named volume. `docker compose down` stops both services.

API clients must sign in with `POST /auth/login` using form fields `email`, `password`, and the CSRF field provided by `GET /auth/bootstrap` in the same cookie session. After sign-in, use `GET /api/session` to obtain the new CSRF token and supply its header on state-changing requests.

| Operation | Endpoint |
| --- | --- |
| Room inventory and availability | `GET /api/rooms`, `GET /api/rooms/available?type=DOUBLE&arrival=YYYY-MM-DD&departure=YYYY-MM-DD&guests=2` |
| Quote | `POST /api/quotes` with `type`, `arrival`, `departure`, `guests`, and optional `coupon` |
| Guest registration | `POST /api/guests` with `email` and `name` |
| Reservation | `POST /api/reservations` with the quote fields, `email`, and `ratePlan` |
| Reservation lookup and changes | `GET /api/reservations/{id}`, `PATCH /api/reservations/{id}/dates`, `POST /api/reservations/{id}/cancel` |
| Payment | `POST /api/reservations/{id}/payments` with `partsPaise`, an array of integer amounts |
| Stay and invoice | `POST /api/reservations/{id}/check-in`, `POST /api/reservations/{id}/check-out`, `GET /api/reservations/{id}/invoice` |
| Room service and review | `POST /api/reservations/{id}/services`, `POST /api/reservations/{id}/review` |
| Housekeeping and maintenance | `GET /api/housekeeping`, `PUT /api/housekeeping/{room}` with `complete`, `POST /api/rooms/{room}/maintenance` with dates |
| Waitlist and reporting | `POST /api/waitlist`, `GET /api/reports?arrival=YYYY-MM-DD&departure=YYYY-MM-DD`, `GET /api/audit` |

Send an `Idempotency-Key` header when creating a reservation or recording a payment. Use the same key when retrying the same request. Dates use ISO format and monetary fields use paise. The local API uses simulated staff roles and payments.

The API stores a single serialized hotel state in PostgreSQL and locks its row during each transaction. The Swing and console apps still use their local file and do not sync with the API.

## Swing desktop

In VS Code, choose **Tasks: Run Task → Run Hotel Management Desktop**. To launch a locally built Maven JAR:

```powershell
java -cp target/hotel-management-0.1.0.jar org.waypoint.Main --gui
```

Run the desktop on your host computer. It shares `data/hotel.bin` with the console, so close the console before launching it or pass a separate file path after `--gui`.

## Docker

The build runs the Maven test suite before packaging the app.

```powershell
docker build -t hotel-management .
docker run --rm hotel-management
```

To keep data between containers, mount a named volume:

```powershell
docker run --rm -it -v hotel-management-data:/app/data hotel-management --interactive
```

## Maven

```powershell
mvn verify
java -cp target/hotel-management-0.1.0.jar org.waypoint.Main
```

Add `--interactive` after the main class to open the numbered console menu. In VS Code, open the menu with **Tasks: Run Task → Run Hotel Management**.

The console uses `data/hotel.bin` by default. Pass a different path after `--interactive` to use a separate data file. Keep the file local to the app. If loading or saving fails, the console stops and reports the error.

## AOOP design evidence

| Outcome | Hotel application evidence |
| --- | --- |
| CO1 | Immutable stay dates validate the number of nights. Pricing uses currency-aware money internally and returns paise at the API boundary. Booking transitions enforce allowed lifecycle changes. |
| CO2 | The allocator receives an eligible room snapshot. Both policies run against one contract test, which also rejects a deliberately invalid policy. |
| CO3 | Room choice and quote calculation are separate strategies. Changing weekend pricing affects the pricing policy. Changing how eligible rooms are ranked affects the allocator. |
| CO4 | A payment replay with the original key keeps the original charge. The test simulates a lost response by saving the successful payment, discarding the response, reopening storage, and retrying. Reusing that key with another amount is rejected. |
| CO5 | PostgreSQL locks the hotel row for each transaction. The concurrency test starts two independent transactions competing for the final suite and verifies that exactly one reservation persists. |
| CO6 | The booking state, transaction boundary, and design decisions below support the architecture defence. Complete the capacity measurements, architecture boundary tests, and remaining dossier before claiming full capstone coverage. |

Run the JUnit suite with `mvn test`. The concurrency test requires a disposable PostgreSQL test database and an account with permission to create schemas. Set `HOTEL_TEST_JDBC_URL`, `HOTEL_TEST_DB_USER`, and `HOTEL_TEST_DB_PASSWORD` in the test shell. The test creates and removes its own schema.

```mermaid
stateDiagram-v2
    [*] --> Held
    Held --> Confirmed: Pay deposit
    Held --> Cancelled: Cancel or expire
    Confirmed --> CheckedIn: Check in
    Confirmed --> Cancelled: Cancel
    Confirmed --> NoShow: Miss arrival
    CheckedIn --> CheckedOut: Settle and check out
```

The web API delegates each hotel operation to the PostgreSQL adapter. The adapter reads the snapshot under a row lock, applies the domain operation, then persists the new snapshot within the transaction. This keeps availability checking and room assignment atomic across application processes. The trade-off is that unrelated hotel operations contend for the same row. Measure transaction duration and lock wait under concurrent booking and browsing before splitting storage into smaller transaction boundaries.

Pricing and allocation are restored to their application defaults when loading a snapshot. The snapshot holds hotel state, while runtime policies are supplied by the application. This lets earlier snapshots load without a storage migration.
