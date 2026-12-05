package org.waypoint;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.stream.Collectors;

import org.waypoint.Hotel.RatePlan;
import org.waypoint.Hotel.Reservation;
import org.waypoint.Hotel.Role;
import org.waypoint.Hotel.Service;
import org.waypoint.Hotel.Stay;
import org.waypoint.Hotel.Type;

public final class ElectronHotel {
    private static final Clock CLOCK = Clock.system(ZoneId.of("Asia/Kolkata"));
    private static final Role DESK = Role.RECEPTIONIST;
    private static final Role HOUSEKEEPING = Role.HOUSEKEEPER;
    private static final Role MANAGEMENT = Role.MANAGER;

    private ElectronHotel() {}

    public static void main(String[] args) {
        try {
            var fields = new String(System.in.readAllBytes(), StandardCharsets.UTF_8).split("\n", -1);
            String command = fields[0];
            for (int index = 1; index < fields.length; index++) {
                fields[index] = new String(Base64.getDecoder().decode(fields[index]), StandardCharsets.UTF_8);
            }
            List<List<String>> rows = new ArrayList<>();
            try (HotelStore store = new HotelStore(Path.of(args[0]))) {
                Hotel hotel = store.load(CLOCK);
                if (execute(hotel, command, fields, rows)) {
                    store.save(hotel);
                }
            }
            System.out.println("ok");
            rows.forEach(ElectronHotel::printRow);
        } catch (IndexOutOfBoundsException failure) {
            System.out.println("error");
            printRow(List.of("The hotel action is missing required fields."));
        } catch (IOException | IllegalArgumentException | IllegalStateException | DateTimeException failure) {
            System.out.println("error");
            printRow(List.of(failure.getMessage() == null ? "The action could not be completed." : failure.getMessage()));
        }
    }

    private static boolean execute(Hotel hotel, String command, String[] fields, List<List<String>> rows) {
        switch (command) {
            case "rooms" -> hotel.roomList().forEach(room ->
                    add(rows, room.number(), room.type(), hotel.roomStatus(room.number())));
            case "guests" -> hotel.guestList().forEach(guest -> add(rows, guest.name(), guest.email()));
            case "reservations" -> hotel.reservationList().forEach(booking -> addReservation(rows, booking));
            case "housekeeping" -> hotel.housekeeping(HOUSEKEEPING).forEach(room ->
                    add(rows, room, hotel.roomStatus(room)));
            case "audit" -> hotel.audit(MANAGEMENT).forEach(entry -> add(rows, entry));
            case "availability" -> hotel.available(Type.valueOf(fields[1]), stay(fields, 2), number(fields, 4))
                    .forEach(room -> add(rows, room.number(), room.type()));
            case "quote" -> {
                var quote = hotel.quote(Type.valueOf(fields[1]), stay(fields, 2), number(fields, 4), fields[5]);
                add(rows, money(quote.lodging()), money(quote.discount()), money(quote.tax()),
                        money(quote.total()), money(quote.deposit()));
            }
            case "report" -> {
                var report = hotel.report(MANAGEMENT, stay(fields, 1));
                add(rows, report.roomNights(), report.availableNights(), money(report.netPayments()));
            }
            case "invoice" -> addInvoice(rows, hotel.invoice(number(fields, 1)));
            default -> {
                switch (command) {
                    case "register" -> hotel.register(DESK, fields[1], fields[2]);
                    case "hold" -> addReservation(rows, hotel.hold(DESK, fields[1], fields[2],
                            Type.valueOf(fields[3]), stay(fields, 4), number(fields, 6),
                            RatePlan.valueOf(fields[7]), fields[8]));
                    case "reschedule" -> hotel.reschedule(DESK, number(fields, 1), stay(fields, 2));
                    case "cancel" -> add(rows, money(hotel.cancel(DESK, number(fields, 1))));
                    case "pay" -> {
                        List<Long> parts = Arrays.stream(fields[3].split(",", -1))
                                .map(ElectronHotel::parsePayment).toList();
                        addReservation(rows, hotel.pay(DESK, number(fields, 2), fields[1], parts));
                    }
                    case "check-in" -> hotel.checkIn(DESK, number(fields, 1));
                    case "check-out" -> addInvoice(rows, hotel.checkOut(DESK, number(fields, 1)));
                    case "service" -> hotel.orderService(DESK, number(fields, 1),
                            Service.valueOf(fields[2]), number(fields, 3));
                    case "clean-start" -> hotel.clean(HOUSEKEEPING, number(fields, 1), false);
                    case "clean-finish" -> hotel.clean(HOUSEKEEPING, number(fields, 1), true);
                    case "maintenance" -> hotel.blockRoom(MANAGEMENT, number(fields, 1), stay(fields, 2));
                    case "waitlist" -> hotel.joinWaitlist(fields[1], Type.valueOf(fields[2]),
                            stay(fields, 3), number(fields, 5));
                    case "review" -> hotel.review(number(fields, 1), fields[2], number(fields, 3), fields[4]);
                    default -> throw new IllegalArgumentException("Unknown hotel action.");
                }
                return true;
            }
        }
        return false;
    }

    private static void addReservation(List<List<String>> rows, Reservation booking) {
        add(rows, booking.id(), booking.room(), booking.guest(), booking.stay().arrival(), booking.stay().departure(),
                booking.status(), money(booking.quote().total() + booking.extras()), money(booking.paid()),
                money(booking.balance()));
    }

    private static void addInvoice(List<List<String>> rows, Hotel.Invoice invoice) {
        add(rows, invoice.reservation(), money(invoice.lodging()), money(invoice.tax()),
                money(invoice.services()), money(invoice.total()));
    }

    private static Stay stay(String[] fields, int index) {
        return new Stay(LocalDate.parse(fields[index]), LocalDate.parse(fields[index + 1]));
    }

    private static int number(String[] fields, int index) {
        return Integer.parseInt(fields[index]);
    }

    private static long parsePayment(String field) {
        try {
            return new BigDecimal(field.strip()).movePointRight(2).longValueExact();
        } catch (NumberFormatException | ArithmeticException failure) {
            throw new IllegalArgumentException("Enter payment amounts in rupees with up to two decimal places.");
        }
    }

    private static String money(long paise) {
        return BigDecimal.valueOf(paise, 2).toPlainString();
    }

    private static void add(List<List<String>> rows, Object... fields) {
        rows.add(Arrays.stream(fields).map(String::valueOf).toList());
    }

    private static void printRow(List<String> row) {
        System.out.println(row.stream()
                .map(value -> Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8)))
                .collect(Collectors.joining("\t")));
    }
}
