package org.waypoint;

import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.time.Clock;

final class HotelSnapshot {
    private static final ObjectInputFilter FILTER = ObjectInputFilter.Config.createFilter(
            "maxdepth=32;org.waypoint.Hotel;org.waypoint.Hotel$*;"
            + "java.lang.String;java.lang.Integer;java.lang.Number;java.lang.Enum;java.lang.Object;"
            + "java.util.ArrayList;java.util.HashMap;java.util.LinkedHashMap;java.util.Map$Entry;"
            + "java.time.Ser;java.time.LocalDate;java.time.Instant;!*");

    private HotelSnapshot() {}

    static Hotel read(InputStream source, Clock clock) throws IOException {
        try (ObjectInputStream input = new ObjectInputStream(source)) {
            input.setObjectInputFilter(FILTER);
            if (!(input.readObject() instanceof Hotel hotel)) {
                throw new IOException("The snapshot does not contain hotel data.");
            }
            hotel.useClock(clock);
            return hotel;
        } catch (ClassNotFoundException e) {
            throw new IOException("The hotel snapshot uses an unsupported type.", e);
        }
    }

    static void write(Hotel hotel, OutputStream destination) throws IOException {
        try (ObjectOutputStream output = new ObjectOutputStream(destination)) {
            output.writeObject(hotel);
        }
    }
}
