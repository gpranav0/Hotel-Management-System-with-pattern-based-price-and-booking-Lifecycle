package org.waypoint;

import java.io.Serializable;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class Hotel implements Serializable {
    private static final long serialVersionUID = 1L;
    public enum Type {
        SINGLE(2, 250_000), DOUBLE(3, 400_000), SUITE(4, 900_000);

        final int capacity;
        final long nightlyRate;

        Type(int capacity, long nightlyRate) {
            this.capacity = capacity;
            this.nightlyRate = nightlyRate;
        }
    }

    public enum Status { HELD, CONFIRMED, CHECKED_IN, CHECKED_OUT, CANCELLED, NO_SHOW }
    public enum RoomStatus { AVAILABLE, OCCUPIED, DIRTY, CLEANING }
    public enum Role { RECEPTIONIST, HOUSEKEEPER, MANAGER }
    public enum RatePlan { FLEXIBLE, NON_REFUNDABLE }
    public enum Service {
        MEAL(45_000), BREAKFAST(60_000), LAUNDRY(30_000), SPA(250_000), AIRPORT_PICKUP(120_000);

        final long price;

        Service(long price) {
            this.price = price;
        }
    }

    public record Stay(LocalDate arrival, LocalDate departure) implements Serializable {
        public Stay {
            Objects.requireNonNull(arrival);
            Objects.requireNonNull(departure);
            long nights = ChronoUnit.DAYS.between(arrival, departure);
            require(nights >= 1 && nights <= 30, "A stay must be 1 to 30 nights");
        }

        boolean overlaps(Stay other) {
            return arrival.isBefore(other.departure) && other.arrival.isBefore(departure);
        }
    }

    public record Room(int number, Type type) implements Serializable {}
    public record Guest(String email, String name) implements Serializable {}
    public record Quote(long lodging, long discount, long tax, long total, long deposit) implements Serializable {}
    public record Reservation(int id, int room, String guest, Stay stay, Status status,
                              Quote quote, long extras, long paid) {
        public long balance() {
            return quote.total() + extras - paid;
        }
    }
    public record Invoice(int reservation, long lodging, long tax, long services, long total) {}
    public record Review(int reservation, int stars, String comment) implements Serializable {}
    public record Report(long roomNights, long availableNights, long netPayments) {}
    private record Request(String email, Type type, Stay stay, int guests, RatePlan rate,
                           String coupon) implements Serializable {}
    private record WaitEntry(String email, Type type, Stay stay, int guests) implements Serializable {}
    private record Payment(int reservation, long amount) implements Serializable {}

    private transient Clock clock;
    private final Map<Integer, Room> rooms = new LinkedHashMap<>();
    private final Map<Integer, RoomStatus> roomStates = new HashMap<>();
    private final Map<Integer, List<Stay>> maintenance = new HashMap<>();
    private final Map<String, Guest> guests = new LinkedHashMap<>();
    private final Map<Integer, Booking> bookings = new LinkedHashMap<>();
    private final Map<String, Booking> requests = new HashMap<>();
    private final Map<String, Payment> payments = new HashMap<>();
    private final Map<Integer, Review> reviews = new LinkedHashMap<>();
    private final List<WaitEntry> waitlist = new ArrayList<>();
    private final List<String> audit = new ArrayList<>();

    public Hotel(Clock clock) {
        this.clock = Objects.requireNonNull(clock);
        for (int index = 0; index < 36; index++) {
            int number = (index % 5 + 1) * 100 + index / 5 + 1;
            Type type = index < 12 ? Type.SINGLE : index < 30 ? Type.DOUBLE : Type.SUITE;
            rooms.put(number, new Room(number, type));
            roomStates.put(number, RoomStatus.AVAILABLE);
        }
    }

    void useClock(Clock clock) {
        this.clock = Objects.requireNonNull(clock);
    }

    public Guest register(Role role, String email, String name) {
        reception(role);
        String key = email.strip().toLowerCase(Locale.ROOT);
        require(key.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"), "Enter a valid email address");
        require(!name.isBlank() && !guests.containsKey(key), "Name required and email must be unique");
        Guest guest = new Guest(key, name.strip());
        guests.put(key, guest);
        audit.add("Registered " + key);
        return guest;
    }

    public List<Room> available(Type type, Stay stay, int occupants) {
        tick();
        validateStay(stay, occupants, type);
        return candidates(type, stay, occupants, null);
    }

    public Quote quote(Type type, Stay stay, int occupants, String coupon) {
        validateStay(stay, occupants, type);
        long lodging = 0;
        for (LocalDate night = stay.arrival; night.isBefore(stay.departure); night = night.plusDays(1)) {
            long amount = type.nightlyRate;
            if (night.getMonthValue() == 5 || (night.getMonthValue() == 12 && night.getDayOfMonth() >= 20)) {
                amount = percent(amount, 135);
            }
            switch (night.getDayOfWeek()) {
                case FRIDAY, SATURDAY -> amount = percent(amount, 120);
                default -> { }
            }
            lodging += amount;
        }
        long nights = ChronoUnit.DAYS.between(stay.arrival, stay.departure);
        long discount = nights >= 7 || ChronoUnit.DAYS.between(today(), stay.arrival) >= 30
                ? percent(lodging, 10) : 0;
        if ("WELCOME500".equalsIgnoreCase(coupon) && lodging >= 300_000) {
            discount += 50_000;
        }
        long tax = percent(lodging - discount, 12);
        long total = lodging - discount + tax;
        return new Quote(lodging, discount, tax, total, percent(total, 30));
    }

    public Reservation hold(Role role, String key, String email, Type type, Stay stay,
                            int occupants, RatePlan rate, String coupon) {
        reception(role);
        tick();
        require(!key.isBlank(), "Booking key is required");
        Request request = new Request(email, type, stay, occupants, Objects.requireNonNull(rate), coupon);
        Booking previous = requests.get(key);
        if (previous != null) {
            require(previous.request.equals(request), "Booking key already used for another request");
            return previous.snapshot();
        }
        require(guests.containsKey(email), "Register the guest first");
        Quote price = quote(type, stay, occupants, coupon);
        Room room = candidates(type, stay, occupants, null).stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No suitable room available"));
        Booking booking = new Booking(bookings.size() + 1, room, request, price, clock.instant());
        bookings.put(booking.id, booking);
        requests.put(key, booking);
        audit.add("Held reservation " + booking.id);
        return booking.snapshot();
    }

    public Reservation pay(Role role, int id, String key, List<Long> parts) {
        reception(role);
        tick();
        Booking booking = booking(id);
        require(!key.isBlank() && !parts.isEmpty(), "Payment key and amounts are required");
        long amount = 0;
        for (long part : parts) {
            require(part > 0, "Payment parts must be positive");
            amount = Math.addExact(amount, part);
        }
        Payment payment = new Payment(id, amount);
        Payment previous = payments.get(key);
        if (previous != null) {
            require(previous.equals(payment), "Payment key already used for another payment");
            return booking.snapshot();
        }
        require(booking.status == Status.HELD || booking.status == Status.CONFIRMED
                || booking.status == Status.CHECKED_IN, "This reservation cannot accept payments");
        require(amount <= booking.snapshot().balance(), "Payment exceeds the balance");
        require(booking.status != Status.HELD || amount >= booking.quote.deposit, "Payment must cover the deposit");
        booking.paid += amount;
        payments.put(key, payment);
        if (booking.status == Status.HELD) {
            booking.status = Status.CONFIRMED;
        }
        audit.add("Recorded simulated payment for reservation " + id);
        return booking.snapshot();
    }

    public Reservation reschedule(Role role, int id, Stay stay) {
        reception(role);
        tick();
        Booking booking = booking(id);
        require(booking.status == Status.CONFIRMED, "Only confirmed bookings can be rescheduled");
        Request request = booking.request;
        Quote price = quote(request.type, stay, request.guests, request.coupon);
        require(booking.paid <= price.total, "New stay costs less than the amount already paid");
        List<Room> choices = candidates(request.type, stay, request.guests, booking);
        Room room = choices.stream().filter(booking.room::equals).findFirst()
                .or(() -> choices.stream().findFirst())
                .orElseThrow(() -> new IllegalArgumentException("No room available for the new dates"));
        booking.room = room;
        booking.stay = stay;
        booking.quote = price;
        audit.add("Rescheduled reservation " + id);
        return booking.snapshot();
    }

    public long cancel(Role role, int id) {
        reception(role);
        tick();
        Booking booking = booking(id);
        require(booking.status == Status.HELD || booking.status == Status.CONFIRMED,
                "Only held or confirmed reservations can be cancelled");
        Instant checkIn = booking.stay.arrival.atTime(14, 0).atZone(clock.getZone()).toInstant();
        long hours = ChronoUnit.HOURS.between(clock.instant(), checkIn);
        long refund = booking.request.rate == RatePlan.NON_REFUNDABLE || hours < 24
                ? 0 : hours >= 48 ? booking.paid : percent(booking.paid, 50);
        booking.paid -= refund;
        release(booking, Status.CANCELLED);
        return refund;
    }

    public Reservation checkIn(Role role, int id) {
        reception(role);
        tick();
        Booking booking = booking(id);
        require(booking.status == Status.CONFIRMED && today().equals(booking.stay.arrival),
                "Check-in requires a confirmed booking on its arrival date");
        require(booking.paid >= booking.quote.deposit, "Deposit is outstanding");
        require(roomStates.get(booking.room.number) == RoomStatus.AVAILABLE, "Room is not clean and available");
        booking.status = Status.CHECKED_IN;
        roomStates.put(booking.room.number, RoomStatus.OCCUPIED);
        audit.add("Checked in reservation " + id);
        return booking.snapshot();
    }

    public void orderService(Role role, int id, Service service, int quantity) {
        reception(role);
        Booking booking = booking(id);
        require(booking.status == Status.CHECKED_IN && quantity >= 1 && quantity <= 20,
                "Services require check-in and a quantity of 1 to 20");
        booking.extras = Math.addExact(booking.extras, service.price * quantity);
        audit.add("Added " + service + " to reservation " + id);
    }

    public Invoice checkOut(Role role, int id) {
        reception(role);
        Booking booking = booking(id);
        require(booking.status == Status.CHECKED_IN && booking.snapshot().balance() == 0,
                "Checkout requires a checked-in booking with a settled balance");
        booking.status = Status.CHECKED_OUT;
        roomStates.put(booking.room.number, RoomStatus.DIRTY);
        audit.add("Checked out reservation " + id + "; cleaning required");
        return invoice(id);
    }

    public Invoice invoice(int id) {
        Booking booking = booking(id);
        require(booking.status == Status.CHECKED_OUT, "Invoice is available after checkout");
        return new Invoice(id, booking.quote.lodging - booking.quote.discount, booking.quote.tax,
                booking.extras, booking.quote.total + booking.extras);
    }

    public void clean(Role role, int room, boolean complete) {
        require(role == Role.MANAGER || role == Role.HOUSEKEEPER, "Housekeeping role required");
        RoomStatus expected = complete ? RoomStatus.CLEANING : RoomStatus.DIRTY;
        require(roomStates.get(room) == expected, "Invalid housekeeping transition");
        roomStates.put(room, complete ? RoomStatus.AVAILABLE : RoomStatus.CLEANING);
        audit.add((complete ? "Finished" : "Started") + " cleaning room " + room);
    }

    public void blockRoom(Role role, int room, Stay dates) {
        require(role == Role.MANAGER, "Manager role required");
        require(rooms.containsKey(room) && !dates.arrival.isBefore(today()), "Invalid maintenance block");
        tick();
        require(isFree(rooms.get(room), dates, null), "Maintenance overlaps a booking or existing block");
        maintenance.computeIfAbsent(room, ignored -> new ArrayList<>()).add(dates);
        audit.add("Blocked room " + room + " for maintenance");
    }

    public void joinWaitlist(String email, Type type, Stay dates, int guestsCount) {
        require(guests.containsKey(email), "Register the guest first");
        require(available(type, dates, guestsCount).isEmpty(), "A suitable room is already available");
        WaitEntry entry = new WaitEntry(email, type, dates, guestsCount);
        require(!waitlist.contains(entry), "Guest is already on this waitlist");
        waitlist.add(entry);
    }

    public Review review(int id, String email, int stars, String comment) {
        Booking booking = booking(id);
        require(booking.status == Status.CHECKED_OUT && booking.request.email.equals(email),
                "Only the departed guest can review this stay");
        require(stars >= 1 && stars <= 5 && comment.length() <= 1000, "Invalid review");
        Review review = new Review(id, stars, comment);
        require(reviews.putIfAbsent(id, review) == null, "Reservation already reviewed");
        return review;
    }

    public Report report(Role role, Stay period) {
        require(role == Role.MANAGER, "Manager role required");
        tick();
        long sold = bookings.values().stream()
                .filter(b -> b.status == Status.CONFIRMED || b.status == Status.CHECKED_IN
                        || b.status == Status.CHECKED_OUT)
                .mapToLong(b -> overlapNights(b.stay, period)).sum();
        long blocked = maintenance.values().stream().flatMap(List::stream)
                .mapToLong(stay -> overlapNights(stay, period)).sum();
        long net = bookings.values().stream().filter(b -> b.stay.overlaps(period)).mapToLong(b -> b.paid).sum();
        return new Report(sold, rooms.size() * overlapNights(period, period) - blocked, net);
    }

    public List<String> audit(Role role) {
        require(role == Role.MANAGER, "Manager role required");
        return List.copyOf(audit);
    }

    public Reservation reservation(int id) {
        tick();
        return booking(id).snapshot();
    }

    List<Guest> guestList() {
        return List.copyOf(guests.values());
    }

    List<Reservation> reservationList() {
        tick();
        return bookings.values().stream().map(Booking::snapshot).toList();
    }

    List<Room> roomList() {
        return List.copyOf(rooms.values());
    }

    RoomStatus roomStatus(int room) {
        return roomStates.get(room);
    }

    public List<Integer> housekeeping(Role role) {
        require(role == Role.MANAGER || role == Role.HOUSEKEEPER, "Housekeeping role required");
        return rooms.keySet().stream().filter(room -> roomStates.get(room) == RoomStatus.DIRTY
                || roomStates.get(room) == RoomStatus.CLEANING).toList();
    }

    private List<Room> candidates(Type type, Stay stay, int occupants, Booking except) {
        return rooms.values().stream()
                .filter(room -> room.type.ordinal() >= type.ordinal() && room.type.capacity >= occupants)
                .filter(room -> isFree(room, stay, except))
                .sorted(Comparator.comparing(Room::type).thenComparingInt(Room::number))
                .toList();
    }

    private boolean isFree(Room room, Stay stay, Booking except) {
        return maintenance.getOrDefault(room.number, List.of()).stream().noneMatch(stay::overlaps)
                && bookings.values().stream().noneMatch(b -> b != except && b.room.equals(room)
                && (b.status == Status.CHECKED_IN && !stay.arrival.isAfter(today())
                        || b.active() && b.stay.overlaps(stay)));
    }

    private void tick() {
        for (Booking booking : bookings.values()) {
            if (booking.status == Status.HELD
                    && !clock.instant().isBefore(booking.created.plusSeconds(600))) {
                release(booking, Status.CANCELLED);
            } else if (booking.status == Status.CONFIRMED && today().isAfter(booking.stay.arrival)) {
                release(booking, Status.NO_SHOW);
            }
        }
    }

    private void release(Booking booking, Status status) {
        booking.status = status;
        audit.add("Reservation " + booking.id + " is " + status);
        Optional<WaitEntry> next = waitlist.stream()
                .filter(entry -> !entry.stay.arrival.isBefore(today()) && entry.stay.overlaps(booking.stay))
                .filter(entry -> !candidates(entry.type, entry.stay, entry.guests, null).isEmpty())
                .findFirst();
        next.ifPresent(entry -> {
            waitlist.remove(entry);
            audit.add("Waitlist availability notice for " + entry.email);
        });
    }

    private void validateStay(Stay stay, int occupants, Type type) {
        require(!stay.arrival.isBefore(today()) && !stay.arrival.isAfter(today().plusDays(365)),
                "Arrival must be within the next 365 days");
        require(occupants >= 1 && occupants <= type.capacity, "Guest count exceeds room type capacity");
    }

    private Booking booking(int id) {
        Booking booking = bookings.get(id);
        if (booking == null) {
            throw new ReservationNotFound(id);
        }
        return booking;
    }

    static final class ReservationNotFound extends IllegalArgumentException {
        ReservationNotFound(int id) {
            super("Reservation " + id + " was not found");
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private static long percent(long amount, int rate) {
        return (amount * rate + 50) / 100;
    }

    private static long overlapNights(Stay first, Stay second) {
        LocalDate start = first.arrival.isAfter(second.arrival) ? first.arrival : second.arrival;
        LocalDate end = first.departure.isBefore(second.departure) ? first.departure : second.departure;
        return Math.max(0, ChronoUnit.DAYS.between(start, end));
    }

    private static void reception(Role role) {
        require(role == Role.RECEPTIONIST || role == Role.MANAGER, "Receptionist or manager role required");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }

    private static final class Booking implements Serializable {
        private static final long serialVersionUID = 1L;
        final int id;
        final Request request;
        final Instant created;
        Room room;
        Stay stay;
        Quote quote;
        Status status = Status.HELD;
        long extras;
        long paid;

        Booking(int id, Room room, Request request, Quote quote, Instant created) {
            this.id = id;
            this.room = room;
            this.request = request;
            this.stay = request.stay;
            this.quote = quote;
            this.created = created;
        }

        boolean active() {
            return status == Status.HELD || status == Status.CONFIRMED || status == Status.CHECKED_IN;
        }

        Reservation snapshot() {
            return new Reservation(id, room.number, request.email, stay, status, quote, extras, paid);
        }
    }
}
