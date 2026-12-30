package com.carpool.app.controller;

import com.carpool.app.dto.RideDtos.RideResponse;
import com.carpool.app.repository.BookingRequestRepository;
import com.carpool.app.repository.RatingRepository;
import com.carpool.app.repository.UserRepository;
import com.carpool.app.security.CurrentUser;
import com.carpool.app.service.AdminService;
import com.carpool.app.service.RideService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Admin only: review every ride, user, booking and rating, and delete any ride. */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final RideService rideService;
    private final UserRepository userRepository;
    private final BookingRequestRepository bookingRequestRepository;
    private final RatingRepository ratingRepository;

    private void requireAdmin() {
        if (!adminService.isAdmin(CurrentUser.get())) {
            throw new AccessDeniedException("Admin access only");
        }
    }

    @GetMapping("/rides")
    public List<RideResponse> allRides() {
        requireAdmin();
        return rideService.allRides();
    }

    /** Admin can delete any person's ride, with its seats, bookings and ratings. */
    @DeleteMapping("/rides/{rideId}")
    public ResponseEntity<Void> deleteAnyRide(@PathVariable Long rideId) {
        requireAdmin();
        rideService.deleteRide(CurrentUser.get(), rideId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/users")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> allUsers() {
        requireAdmin();
        return userRepository.findAll().stream()
                .map(u -> Map.<String, Object>of(
                        "id", u.getId(),
                        "name", u.getName(),
                        "phone", u.getPhone(),
                        "email", u.getEmail() == null ? "" : u.getEmail(),
                        "admin", adminService.isAdmin(u)))
                .toList();
    }

    @GetMapping("/bookings")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> allBookings() {
        requireAdmin();
        return bookingRequestRepository.findAll().stream()
                .map(b -> Map.<String, Object>of(
                        "id", b.getId(),
                        "rideId", b.getRide().getId(),
                        "route", b.getRide().getOrigin() + " -> " + b.getRide().getDestination(),
                        "passengerName", b.getPassenger().getName(),
                        "passengerPhone", b.getPassenger().getPhone(),
                        "seatLabel", b.getSeat().getSeatLabel(),
                        "status", b.getStatus().name()))
                .toList();
    }

    @GetMapping("/ratings")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> allRatings() {
        requireAdmin();
        return ratingRepository.findAll().stream()
                .map(r -> Map.<String, Object>of(
                        "id", r.getId(),
                        "rideId", r.getRide().getId(),
                        "ratedBy", r.getRatedBy().getName(),
                        "ratedUser", r.getRatedUser().getName(),
                        "stars", r.getStars(),
                        "comment", r.getComment() == null ? "" : r.getComment()))
                .toList();
    }
}
