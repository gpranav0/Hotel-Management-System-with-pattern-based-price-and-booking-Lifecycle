package org.waypoint;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Currency;

@FunctionalInterface
interface HotelPricing {
    Hotel.Quote quote(Hotel.Type type, Hotel.Stay stay, LocalDate today, String coupon);

    HotelPricing STANDARD = HotelPricing::standardQuote;

    private static Hotel.Quote standardQuote(Hotel.Type type, Hotel.Stay stay, LocalDate today, String coupon) {
        Currency rupees = Currency.getInstance("INR");
        Money lodging = new Money(0, rupees);
        for (LocalDate night = stay.arrival(); night.isBefore(stay.departure()); night = night.plusDays(1)) {
            long amount = type.nightlyRate;
            if (night.getMonthValue() == 5 || (night.getMonthValue() == 12 && night.getDayOfMonth() >= 20)) {
                amount = percent(amount, 135);
            }
            switch (night.getDayOfWeek()) {
                case FRIDAY, SATURDAY -> amount = percent(amount, 120);
                default -> { }
            }
            lodging = lodging.plus(new Money(amount, rupees));
        }
        long nights = ChronoUnit.DAYS.between(stay.arrival(), stay.departure());
        long discount = nights >= 7 || ChronoUnit.DAYS.between(today, stay.arrival()) >= 30
                ? percent(lodging.minorUnits(), 10) : 0;
        if ("WELCOME500".equalsIgnoreCase(coupon) && lodging.minorUnits() >= 300_000) {
            discount += 50_000;
        }
        Money subtotal = lodging.minus(new Money(discount, rupees));
        Money tax = new Money(percent(subtotal.minorUnits(), 12), rupees);
        long total = subtotal.plus(tax).minorUnits();
        return new Hotel.Quote(lodging.minorUnits(), discount, tax.minorUnits(), total, percent(total, 30));
    }

    static long percent(long amount, int rate) {
        return Math.addExact(Math.multiplyExact(amount, rate), 50) / 100;
    }
}
