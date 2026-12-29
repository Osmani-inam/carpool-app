package com.carpool.app.controller;

import com.carpool.app.dto.RideDtos.*;
import com.carpool.app.entity.Ride;
import com.carpool.app.security.CurrentUser;
import com.carpool.app.service.RideService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/rides")
@RequiredArgsConstructor
public class RideController {

    private final RideService rideService;

    @PostMapping
    public RideResponse createRide(@Valid @RequestBody CreateRideRequest req) {
        return rideService.createRide(CurrentUser.get(), req);
    }

    @GetMapping("/search")
    public List<RideResponse> search(@RequestParam String origin,
                                      @RequestParam String destination,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return rideService.search(origin, destination, date);
    }

    @GetMapping("/upcoming")
    public List<UpcomingRidePublicResponse> upcomingPublic() {
        return rideService.upcomingPublic();
    }

    @GetMapping("/my")
    public List<RideResponse> myRides() {
        return rideService.myRides(CurrentUser.get());
    }

    @GetMapping("/{id}")
    public RideResponse getById(@PathVariable Long id) {
        return rideService.getById(id);
    }

    @DeleteMapping("/{id}")
    public java.util.Map<String, String> deleteRide(@PathVariable Long id) {
        rideService.deleteRide(CurrentUser.get(), id);
        return java.util.Map.of("message", "Ride " + id + " deleted");
    }

    @PatchMapping("/{id}/status")
    public RideResponse updateStatus(@PathVariable Long id, @RequestParam Ride.Status status) {
        return rideService.updateStatus(CurrentUser.get(), id, status);
    }
}
