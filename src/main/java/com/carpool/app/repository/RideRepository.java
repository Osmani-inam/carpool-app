package com.carpool.app.repository;

import com.carpool.app.entity.Ride;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface RideRepository extends JpaRepository<Ride, Long> {

    List<Ride> findByOriginIgnoreCaseAndDestinationIgnoreCaseAndRideDateAndStatus(
            String origin, String destination, LocalDate rideDate, Ride.Status status);

    List<Ride> findByStatusOrderByRideDateAscRideTimeAsc(Ride.Status status);

    List<Ride> findByStatusInOrderByRideDateAscRideTimeAsc(Collection<Ride.Status> statuses);

    List<Ride> findByOwnerId(Long ownerId);
}
