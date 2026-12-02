package org.waypoint;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.waypoint.Hotel.Role;
import org.waypoint.Hotel.Stay;
import org.waypoint.Hotel.Type;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        Clock clock = Clock.system(ZoneId.of("Asia/Kolkata"));
        if (args.length > 0) {
            if (args.length > 2 || (!args[0].equals("--interactive") && !args[0].equals("--gui"))) {
                System.err.println("Usage: org.waypoint.Main [--interactive|--gui [data-file]]");
                System.exit(2);
            }
            try {
                Path dataFile = Path.of(args.length == 2 ? args[1] : "data/hotel.bin");
                if (args[0].equals("--gui")) {
                    HotelDesktop.launch(dataFile, clock);
                    return;
                }
                try (HotelStore store = new HotelStore(dataFile)) {
                    Hotel hotel = store.load(clock);
                    new HotelConsole(hotel, store, System.in, System.out).run();
                }
            } catch (IOException | IllegalArgumentException | SecurityException failure) {
                System.err.println("Hotel storage error. " + failure.getMessage());
                System.exit(1);
            }
            return;
        }
        Hotel hotel = new Hotel(clock);
        LocalDate today = LocalDate.now(clock);
        Stay stay = new Stay(today, today.plusDays(1));
        Hotel.Guest guest = hotel.register(Role.RECEPTIONIST, "guest@example.com", "Demo Guest");
        Hotel.Reservation booking = hotel.hold(Role.RECEPTIONIST, "demo-booking", guest.email(),
                Type.DOUBLE, stay, 2, Hotel.RatePlan.FLEXIBLE, "WELCOME500");
        hotel.pay(Role.RECEPTIONIST, booking.id(), "demo-deposit", List.of(booking.quote().deposit()));
        hotel.checkIn(Role.RECEPTIONIST, booking.id());
        hotel.orderService(Role.RECEPTIONIST, booking.id(), Hotel.Service.BREAKFAST, 2);
        long balance = hotel.reservation(booking.id()).balance();
        hotel.pay(Role.RECEPTIONIST, booking.id(), "demo-balance", List.of(balance / 2, balance - balance / 2));
        Hotel.Invoice invoice = hotel.checkOut(Role.RECEPTIONIST, booking.id());
        hotel.clean(Role.HOUSEKEEPER, booking.room(), false);
        hotel.clean(Role.HOUSEKEEPER, booking.room(), true);
        System.out.printf("Room %d | Reservation %d | %s%n",
                booking.room(), booking.id(), hotel.reservation(booking.id()).status());
        System.out.printf("Invoice total INR %s | Room cleaned%n", BigDecimal.valueOf(invoice.total(), 2));
    }
}
