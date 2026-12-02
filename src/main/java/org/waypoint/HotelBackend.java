package org.waypoint;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class HotelBackend {
    public static void main(String[] args) {
        SpringApplication.run(HotelBackend.class, args);
    }

    @Bean
    Clock hotelClock() {
        return Clock.system(ZoneId.of("Asia/Kolkata"));
    }
}
