package com.carpool.app.repository;

import com.carpool.app.entity.Rating;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface RatingRepository extends JpaRepository<Rating, Long> {
    List<Rating> findByRatedUserId(Long ratedUserId);

    @Modifying
    @Query("delete from Rating r where r.ride.id = :rideId")
    void deleteByRideIdQuery(@Param("rideId") Long rideId);
}
