package org.waypoint;

import java.util.UUID;
import java.util.function.Function;

interface HotelTransactions {
    /** Applies one operation to the current hotel state and commits its changes atomically. */
    <T> T operate(UUID hotelId, Function<Hotel, T> operation);
}
