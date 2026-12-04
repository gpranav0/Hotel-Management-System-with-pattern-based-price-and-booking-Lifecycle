package org.waypoint;

import java.util.function.Function;

interface HotelTransactions {
    /** Applies one operation to the current hotel state and commits its changes atomically. */
    <T> T operate(Function<Hotel, T> operation);
}
