package com.carpool.app.repository;

import com.carpool.app.entity.BookingRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BookingRequestRepository extends JpaRepository<BookingRequest, Long> {
    List<BookingRequest> findByPassengerId(Long passengerId);
    List<BookingRequest> findByRideOwnerId(Long ownerId);

    boolean existsByRideIdAndStatus(Long rideId, BookingRequest.Status status);

    @Modifying
    @Query("delete from BookingRequest b where b.ride.id = :rideId")
    void deleteByRideIdQuery(@Param("rideId") Long rideId);
}
