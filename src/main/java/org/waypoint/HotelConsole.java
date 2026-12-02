package org.waypoint;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Scanner;
import java.util.UUID;

import org.waypoint.Hotel.RatePlan;
import org.waypoint.Hotel.Role;
import org.waypoint.Hotel.Service;
import org.waypoint.Hotel.Stay;
import org.waypoint.Hotel.Type;

final class HotelConsole {
    private static final Role DESK = Role.RECEPTIONIST;
    private final Hotel hotel;
    private final HotelStore store;
    private final Scanner input;
    private final PrintStream out;

    HotelConsole(Hotel hotel, HotelStore store, InputStream input, PrintStream out) {
        this.hotel = hotel;
        this.store = store;
        this.input = new Scanner(input);
        this.out = out;
    }

    void run() throws IOException {
        out.println("HOTEL MANAGEMENT");
        out.println("Simulated payments | Changes saved to disk");
        try {
            while (true) {
                out.println("""

                        FRONT DESK                     HOTEL OPERATIONS
                         1  Register guest             11  View cleaning queue
                         2  Find available rooms       12  Start cleaning
                         3  Get a price quote          13  Complete cleaning
                         4  Hold a room                14  Block room for maintenance
                         5  View reservation           15  Join waitlist
                         6  Change reservation dates   16  Leave a review
                         7  Cancel reservation         17  View occupancy and payments
                         8  Check in                   18  View audit log
                         9  Record payment             19  Add room service
                        10  Check out and invoice

                         0  Exit""");
                int option = integer("Choose an option");
                if (option == 0) {
                    break;
                }
                try {
                    execute(option);
                } catch (IllegalArgumentException | ArithmeticException | DateTimeException e) {
                    out.println("Could not complete action. " + e.getMessage());
                }
                try {
                    store.save(hotel);
                } catch (IOException e) {
                    throw new IOException("Could not save this action. The session has stopped. "
                            + e.getMessage(), e);
                }
            }
        } catch (NoSuchElementException e) {
            if (input.ioException() != null) {
                throw new IOException("Could not read console input.", input.ioException());
            }
            out.println();
        }
        out.println("Goodbye.");
    }

    private void execute(int option) {
        switch (option) {
            case 1 -> {
                Hotel.Guest guest = hotel.register(DESK, prompt("Guest email"), prompt("Full name"));
                out.printf("Registered %s (%s).%n", guest.name(), guest.email());
            }
            case 2 -> findRooms();
            case 3 -> printQuote(hotel.quote(choose("Room type", Type.values()), stay(),
                    integer("Number of guests"), coupon()));
            case 4 -> hold();
            case 5 -> printReservation(hotel.reservation(reservationId()));
            case 6 -> printReservation(hotel.reschedule(DESK, reservationId(), stay()));
            case 7 -> cancel();
            case 8 -> printReservation(hotel.checkIn(DESK, reservationId()));
            case 9 -> pay();
            case 10 -> checkout();
            case 11 -> printList("Rooms awaiting or undergoing cleaning", hotel.housekeeping(Role.HOUSEKEEPER));
            case 12 -> clean(false);
            case 13 -> clean(true);
            case 14 -> {
                hotel.blockRoom(Role.MANAGER, integer("Room number"), stay());
                out.println("Maintenance block added.");
            }
            case 15 -> {
                hotel.joinWaitlist(prompt("Guest email"), choose("Room type", Type.values()),
                        stay(), integer("Number of guests"));
                out.println("Guest added to the waitlist.");
            }
            case 16 -> {
                Hotel.Review review = hotel.review(reservationId(), prompt("Guest email"),
                        integer("Rating (1-5)"), prompt("Comment"));
                out.printf("Saved %d-star review for reservation #%d.%n", review.stars(), review.reservation());
            }
            case 17 -> report();
            case 18 -> printList("Audit log", hotel.audit(Role.MANAGER));
            case 19 -> {
                hotel.orderService(DESK, reservationId(), choose("Service", Service.values()),
                        integer("Quantity (1-20)"));
                out.println("Service added to the bill.");
            }
            default -> out.println("Choose a number from 0 to 19.");
        }
    }

    private void findRooms() {
        List<Hotel.Room> rooms = hotel.available(choose("Room type", Type.values()), stay(),
                integer("Number of guests"));
        printList("Available rooms", rooms.stream().map(room ->
                "%d  %s".formatted(room.number(), label(room.type()))).toList());
    }

    private void hold() {
        String guest = prompt("Registered guest email");
        Type type = choose("Room type", Type.values());
        Stay dates = stay();
        int occupants = integer("Number of guests");
        RatePlan ratePlan = choose("Rate plan", RatePlan.values());
        Hotel.Reservation booking = hotel.hold(DESK, UUID.randomUUID().toString(),
                guest, type, dates, occupants, ratePlan, coupon());
        printReservation(booking);
        out.printf("Room held for 10 minutes. Record a deposit of %s to confirm.%n",
                money(booking.quote().deposit()));
    }

    private void pay() {
        Hotel.Reservation booking = hotel.reservation(reservationId());
        printReservation(booking);
        if (booking.status() == Hotel.Status.HELD) {
            out.println("Minimum deposit " + money(booking.quote().deposit()));
        }
        String amounts = prompt("Amount in INR (use commas to split the payment)");
        List<Long> parts = Arrays.stream(amounts.split(",", -1))
                .map(String::strip)
                .map(amount -> new BigDecimal(amount).movePointRight(2).longValueExact())
                .toList();
        printReservation(hotel.pay(DESK, booking.id(), UUID.randomUUID().toString(), parts));
    }

    private void cancel() {
        int id = reservationId();
        printReservation(hotel.reservation(id));
        if (prompt("Cancel this reservation? (y/N)").equalsIgnoreCase("y")) {
            out.println("Reservation cancelled. Refund " + money(hotel.cancel(DESK, id)));
        } else {
            out.println("Reservation kept.");
        }
    }

    private void checkout() {
        Hotel.Invoice invoice = hotel.checkOut(DESK, reservationId());
        out.printf("Invoice for reservation #%d%n", invoice.reservation());
        out.printf("Lodging  %s%nTax      %s%nServices %s%nTotal    %s%n",
                money(invoice.lodging()), money(invoice.tax()), money(invoice.services()), money(invoice.total()));
        out.println("Checked out. Room added to the cleaning queue.");
    }

    private void clean(boolean complete) {
        hotel.clean(Role.HOUSEKEEPER, integer("Room number"), complete);
        out.println(complete ? "Cleaning complete. Room available." : "Cleaning started.");
    }

    private void report() {
        Hotel.Report report = hotel.report(Role.MANAGER, stay());
        out.printf("Booked room-nights     %d%nAvailable room-nights  %d%nNet payments           %s%n",
                report.roomNights(), report.availableNights(), money(report.netPayments()));
    }

    private void printQuote(Hotel.Quote quote) {
        out.printf("Lodging   %s%nDiscount  %s%nTax       %s%nTotal     %s%nDeposit   %s%n",
                money(quote.lodging()), money(quote.discount()), money(quote.tax()),
                money(quote.total()), money(quote.deposit()));
    }

    private void printReservation(Hotel.Reservation booking) {
        out.printf("Reservation #%d | Room %d | %s%n", booking.id(), booking.room(), label(booking.status()));
        out.printf("%s | %s to %s%nPaid %s | Balance %s%n",
                booking.guest(), booking.stay().arrival(), booking.stay().departure(),
                money(booking.paid()), money(booking.balance()));
    }

    private void printList(String title, List<?> values) {
        out.println(title);
        if (values.isEmpty()) {
            out.println("None.");
        } else {
            values.forEach(value -> out.println("  " + value));
        }
    }

    private Stay stay() {
        return new Stay(date("Arrival (YYYY-MM-DD)"), date("Departure (YYYY-MM-DD)"));
    }

    private LocalDate date(String label) {
        while (true) {
            try {
                return LocalDate.parse(prompt(label));
            } catch (DateTimeException e) {
                out.println("Enter a valid date in YYYY-MM-DD format.");
            }
        }
    }

    private String coupon() {
        return prompt("Coupon (Enter to skip)");
    }

    private int reservationId() {
        return integer("Reservation number");
    }

    private int integer(String label) {
        while (true) {
            try {
                return Integer.parseInt(prompt(label));
            } catch (NumberFormatException e) {
                out.println("Enter a whole number.");
            }
        }
    }

    private <E extends Enum<E>> E choose(String title, E[] values) {
        out.println(title);
        for (int index = 0; index < values.length; index++) {
            out.printf("  %d  %s%n", index + 1, label(values[index]));
        }
        while (true) {
            int choice = integer("Choose");
            if (choice >= 1 && choice <= values.length) {
                return values[choice - 1];
            }
            out.printf("Choose a number from 1 to %d.%n", values.length);
        }
    }

    private String prompt(String label) {
        out.print(label + "> ");
        out.flush();
        return input.nextLine().strip();
    }

    private static String money(long paise) {
        return "INR " + BigDecimal.valueOf(paise, 2).toPlainString();
    }

    private static String label(Enum<?> value) {
        return value.name().replace('_', ' ');
    }
}
