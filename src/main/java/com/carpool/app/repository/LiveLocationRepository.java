package com.carpool.app.repository;

import com.carpool.app.entity.LiveLocation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LiveLocationRepository extends JpaRepository<LiveLocation, Long> {

    @Modifying
    @Query("delete from LiveLocation l where l.ride.id = :rideId")
    void deleteByRideIdQuery(@Param("rideId") Long rideId);
}
