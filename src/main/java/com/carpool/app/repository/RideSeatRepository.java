package com.carpool.app.repository;

import com.carpool.app.entity.RideSeat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface RideSeatRepository extends JpaRepository<RideSeat, Long> {
    List<RideSeat> findByRideId(Long rideId);

    @Modifying
    @Query("delete from RideSeat s where s.ride.id = :rideId")
    void deleteByRideIdQuery(@Param("rideId") Long rideId);
    List<RideSeat> findByStatusAndHeldUntilBefore(RideSeat.Status status, LocalDateTime cutoff);
}
