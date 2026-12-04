package org.waypoint;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class HotelConcurrencyTest {
    @Test
    void independentTransactionsCompeteForTheLastRoom() throws Exception {
        String url = System.getenv("HOTEL_TEST_JDBC_URL");
        assumeTrue(url != null && !url.isBlank(), "A PostgreSQL test database is required");
        var dataSource = new DriverManagerDataSource(url, System.getenv("HOTEL_TEST_DB_USER"),
                System.getenv("HOTEL_TEST_DB_PASSWORD"));
        var jdbc = new JdbcTemplate(dataSource);
        UUID hotelId = UUID.randomUUID();
        String schema = "hotel_test_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE SCHEMA " + schema);
        try {
            jdbc.execute("CREATE TABLE " + schema + ".hotel_tenant_state (hotel_id UUID PRIMARY KEY, payload BYTEA, "
                    + "updated_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP)");
            jdbc.update("INSERT INTO " + schema + ".hotel_tenant_state (hotel_id) VALUES (?)", hotelId);
            var transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
            Clock clock = Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneOffset.UTC);
            LocalDate today = LocalDate.now(clock);
            var stay = new Hotel.Stay(today, today.plusDays(1));
            var firstStore = new PostgresHotelStore(jdbc, clock);
            var secondStore = new PostgresHotelStore(jdbc, clock);
            var role = Hotel.Role.MANAGER;
            transactions.executeWithoutResult(status -> {
                jdbc.execute("SET LOCAL search_path TO " + schema);
                firstStore.operate(hotelId, hotel -> {
                    hotel.register(role, "guest@example.com", "Guest");
                    var suites = hotel.available(Hotel.Type.SUITE, stay, 1);
                    suites.subList(1, suites.size()).forEach(room -> hotel.blockRoom(role, room.number(), stay));
                    return null;
                });
            });
            var workers = Executors.newFixedThreadPool(2);
            var start = new CountDownLatch(1);
            try {
                var first = workers.submit(() -> reserve(start, transactions, jdbc, schema, firstStore, hotelId, stay, "first"));
                var second = workers.submit(() -> reserve(start, transactions, jdbc, schema, secondStore, hotelId, stay, "second"));
                start.countDown();
                assertEquals(1, first.get(10, TimeUnit.SECONDS) + second.get(10, TimeUnit.SECONDS));
                int persisted = transactions.execute(status -> {
                    jdbc.execute("SET LOCAL search_path TO " + schema);
                    return firstStore.operate(hotelId, hotel -> hotel.reservationList().size());
                });
                assertEquals(1, persisted);
            } finally {
                workers.shutdownNow();
                workers.awaitTermination(10, TimeUnit.SECONDS);
            }
        } finally {
            jdbc.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }

    private static int reserve(CountDownLatch start, TransactionTemplate transactions, JdbcTemplate jdbc,
                               String schema, PostgresHotelStore store, UUID hotelId, Hotel.Stay stay, String key)
            throws InterruptedException {
        start.await();
        try {
            return transactions.execute(status -> {
                jdbc.execute("SET LOCAL search_path TO " + schema);
                jdbc.execute("SET LOCAL statement_timeout TO '5s'");
                store.operate(hotelId, hotel -> hotel.hold(Hotel.Role.RECEPTIONIST, key, "guest@example.com",
                        Hotel.Type.SUITE, stay, 1, Hotel.RatePlan.FLEXIBLE, null));
                return 1;
            });
        } catch (IllegalArgumentException rejected) {
            assertEquals("No suitable room available", rejected.getMessage());
            return 0;
        }
    }
}
