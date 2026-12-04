package org.waypoint;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import org.waypoint.Hotel.RatePlan;
import org.waypoint.Hotel.Role;
import org.waypoint.Hotel.Service;
import org.waypoint.Hotel.Stay;
import org.waypoint.Hotel.Type;

@RestController
@RequestMapping("/api")
class HotelApi {
    private static final Role DESK = Role.RECEPTIONIST;
    private final HotelTransactions store;
    private final HotelScope scope;

    HotelApi(HotelTransactions store, HotelScope scope) {
        this.store = store;
        this.scope = scope;
    }

    private <T> T operate(Function<Hotel, T> operation) {
        return store.operate(scope.hotelId(), operation);
    }

    @GetMapping("/rooms")
    List<RoomView> rooms() {
        return operate(hotel -> hotel.roomList().stream().map(room -> room(hotel, room)).toList());
    }

    @GetMapping("/rooms/available")
    List<RoomView> availability(@RequestParam Type type, @RequestParam LocalDate arrival,
                                @RequestParam LocalDate departure, @RequestParam @Positive int guests) {
        return operate(hotel -> hotel.available(type, new Stay(arrival, departure), guests).stream()
                .map(room -> room(hotel, room)).toList());
    }

    @PostMapping("/quotes")
    Hotel.Quote quote(@Valid @RequestBody QuoteRequest request) {
        return operate(hotel -> hotel.quote(request.type(), new Stay(request.arrival(), request.departure()),
                request.guests(), coupon(request.coupon())));
    }

    @GetMapping("/guests")
    List<Hotel.Guest> guests() {
        return operate(Hotel::guestList);
    }

    @PostMapping("/guests")
    @ResponseStatus(HttpStatus.CREATED)
    Hotel.Guest register(@Valid @RequestBody GuestRequest request) {
        return operate(hotel -> hotel.register(DESK, request.email(), request.name()));
    }

    @GetMapping("/reservations")
    List<ReservationView> reservations() {
        return operate(hotel -> hotel.reservationList().stream().map(ReservationView::from).toList());
    }

    @GetMapping("/reservations/{id}")
    ReservationView reservation(@PathVariable @Positive int id) {
        return operate(hotel -> ReservationView.from(hotel.reservation(id)));
    }

    @PostMapping("/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    ReservationView hold(@RequestHeader("Idempotency-Key") @NotBlank @Size(max = 128) String key,
                         @Valid @RequestBody HoldRequest request) {
        return operate(hotel -> ReservationView.from(hotel.hold(DESK, key, email(request.email()),
                request.type(), new Stay(request.arrival(), request.departure()), request.guests(),
                request.ratePlan(), coupon(request.coupon()))));
    }

    @PatchMapping("/reservations/{id}/dates")
    ReservationView move(@PathVariable @Positive int id, @Valid @RequestBody Dates dates) {
        return operate(hotel -> ReservationView.from(hotel.reschedule(DESK, id, dates.stay())));
    }

    @PostMapping("/reservations/{id}/cancel")
    Map<String, Long> cancel(@PathVariable @Positive int id) {
        return operate(hotel -> Map.of("refundPaise", hotel.cancel(DESK, id)));
    }

    @PostMapping("/reservations/{id}/payments")
    ReservationView pay(@PathVariable @Positive int id,
                        @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 128) String key,
                        @Valid @RequestBody PaymentRequest request) {
        return operate(hotel -> ReservationView.from(hotel.pay(DESK, id, key, request.partsPaise())));
    }

    @PostMapping("/reservations/{id}/check-in")
    ReservationView checkIn(@PathVariable @Positive int id) {
        return operate(hotel -> ReservationView.from(hotel.checkIn(DESK, id)));
    }

    @PostMapping("/reservations/{id}/check-out")
    Hotel.Invoice checkOut(@PathVariable @Positive int id) {
        return operate(hotel -> hotel.checkOut(DESK, id));
    }

    @GetMapping("/reservations/{id}/invoice")
    Hotel.Invoice invoice(@PathVariable @Positive int id) {
        return operate(hotel -> hotel.invoice(id));
    }

    @PostMapping("/reservations/{id}/services")
    ReservationView service(@PathVariable @Positive int id, @Valid @RequestBody ServiceRequest request) {
        return operate(hotel -> {
            hotel.orderService(DESK, id, request.service(), request.quantity());
            return ReservationView.from(hotel.reservation(id));
        });
    }

    @PostMapping("/reservations/{id}/review")
    @ResponseStatus(HttpStatus.CREATED)
    Hotel.Review review(@PathVariable @Positive int id, @Valid @RequestBody ReviewRequest request) {
        return operate(hotel -> hotel.review(id, email(request.email()), request.stars(), request.comment()));
    }

    @GetMapping("/housekeeping")
    List<RoomView> housekeeping() {
        return operate(hotel -> {
            List<Integer> queue = hotel.housekeeping(Role.HOUSEKEEPER);
            return hotel.roomList().stream().filter(room -> queue.contains(room.number()))
                    .map(room -> room(hotel, room)).toList();
        });
    }

    @PutMapping("/housekeeping/{room}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clean(@PathVariable @Positive int room, @Valid @RequestBody CleaningRequest request) {
        operate(hotel -> {
            hotel.clean(Role.HOUSEKEEPER, room, request.complete());
            return null;
        });
    }

    @PostMapping("/rooms/{room}/maintenance")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void blockRoom(@PathVariable @Positive int room, @Valid @RequestBody Dates dates) {
        operate(hotel -> {
            hotel.blockRoom(Role.MANAGER, room, dates.stay());
            return null;
        });
    }

    @PostMapping("/waitlist")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void waitlist(@Valid @RequestBody WaitlistRequest request) {
        operate(hotel -> {
            hotel.joinWaitlist(email(request.email()), request.type(),
                    new Stay(request.arrival(), request.departure()), request.guests());
            return null;
        });
    }

    @GetMapping("/reports")
    Hotel.Report report(@RequestParam LocalDate arrival, @RequestParam LocalDate departure) {
        return operate(hotel -> hotel.report(Role.MANAGER, new Stay(arrival, departure)));
    }

    @GetMapping("/audit")
    List<String> audit() {
        return operate(hotel -> hotel.audit(Role.MANAGER));
    }

    private static RoomView room(Hotel hotel, Hotel.Room room) {
        return new RoomView(room.number(), room.type(), hotel.roomStatus(room.number()));
    }

    private static String email(String address) {
        return address.toLowerCase(Locale.ROOT);
    }

    private static String coupon(String code) {
        return code == null ? "" : code.strip().toUpperCase(Locale.ROOT);
    }

    record RoomView(int number, Type type, Hotel.RoomStatus status) {}
    record ReservationView(int id, int room, String guest, Stay stay, Hotel.Status status, Hotel.Quote quote,
                           long extras, long paid, long balance) {
        static ReservationView from(Hotel.Reservation booking) {
            return new ReservationView(booking.id(), booking.room(), booking.guest(), booking.stay(),
                    booking.status(), booking.quote(), booking.extras(), booking.paid(), booking.balance());
        }
    }
    record Dates(@NotNull LocalDate arrival, @NotNull LocalDate departure) {
        Stay stay() {
            return new Stay(arrival, departure);
        }
    }
    record GuestRequest(@NotBlank @Email @Size(max = 254) String email,
                        @NotBlank @Size(max = 120) String name) {}
    record QuoteRequest(@NotNull Type type, @NotNull LocalDate arrival, @NotNull LocalDate departure,
                        @Positive int guests, @Size(max = 64) String coupon) {}
    record HoldRequest(@NotBlank @Email @Size(max = 254) String email, @NotNull Type type,
                       @NotNull LocalDate arrival, @NotNull LocalDate departure, @Positive int guests,
                       @NotNull RatePlan ratePlan, @Size(max = 64) String coupon) {}
    record PaymentRequest(@NotEmpty @Size(max = 20) List<@NotNull @Positive Long> partsPaise) {}
    record ServiceRequest(@NotNull Service service, @Min(1) @Max(20) int quantity) {}
    record ReviewRequest(@NotBlank @Email @Size(max = 254) String email, @Min(1) @Max(5) int stars,
                         @NotNull @Size(max = 1000) String comment) {}
    record CleaningRequest(@NotNull Boolean complete) {}
    record WaitlistRequest(@NotBlank @Email @Size(max = 254) String email, @NotNull Type type,
                           @NotNull LocalDate arrival, @NotNull LocalDate departure, @Positive int guests) {}
}
