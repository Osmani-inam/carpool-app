package com.carpool.app.scheduler;

import com.carpool.app.entity.Ride;
import com.carpool.app.repository.RideRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Runs every minute. Any ride still UPCOMING whose date+time has already
 * passed is automatically marked COMPLETED, so it stops showing up on the
 * home page / upcoming list / search results — without deleting it (so
 * booking history and ratings tied to it stay intact).
 */
@Component
@RequiredArgsConstructor
public class RideExpiryScheduler {

    private final RideRepository rideRepository;

    @Scheduled(fixedRate = 60_000)
    public void expireFinishedRides() {
        LocalDateTime now = LocalDateTime.now();
        List<Ride> upcoming = rideRepository.findByStatusOrderByRideDateAscRideTimeAsc(Ride.Status.UPCOMING);

        for (Ride ride : upcoming) {
            LocalDateTime rideDateTime = LocalDateTime.of(ride.getRideDate(), ride.getRideTime());
            if (rideDateTime.isBefore(now)) {
                ride.setStatus(Ride.Status.COMPLETED);
                rideRepository.save(ride);
            }
        }
    }
}
