# Hotel Management

A Java 17 desktop and console app for guest registration, room reservations, billing, and housekeeping. Interactive sessions save data to disk. Payments are simulated.

## Web front desk

Run `docker compose up -d --build` from the project folder and open [the front desk](http://localhost:8080/).
Spring Boot serves the original HTML, CSS, and JavaScript from `src/main/resources/static`.
The web app uses the same PostgreSQL data as the REST API.

On a fresh database, the sign-in page prompts you to create the first administrator. After setup, administrators can create additional staff accounts with **Add staff**. Staff can use the front desk, and account creation is reserved for administrators. Accounts and BCrypt password hashes are stored in PostgreSQL. The browser session expires after 30 minutes of inactivity.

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
