package com.carpool.app.service;

import com.carpool.app.dto.RideDtos.*;
import com.carpool.app.entity.*;
import com.carpool.app.repository.BookingRequestRepository;
import com.carpool.app.repository.CarRepository;
import com.carpool.app.repository.LiveLocationRepository;
import com.carpool.app.repository.RatingRepository;
import com.carpool.app.repository.RideRepository;
import com.carpool.app.repository.RideSeatRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RideService {

    private final RideRepository rideRepository;
    private final CarRepository carRepository;
    private final RideSeatRepository rideSeatRepository;
    private final BookingRequestRepository bookingRequestRepository;
    private final LiveLocationRepository liveLocationRepository;
    private final RatingRepository ratingRepository;
    private final AdminService adminService;

    public RideResponse createRide(User owner, CreateRideRequest req) {
        Car car = carRepository.findById(req.getCarId())
                .orElseThrow(() -> new IllegalArgumentException("Car not found"));

        if (!car.getOwner().getId().equals(owner.getId())) {
            throw new IllegalArgumentException("You do not own this car");
        }

        Ride ride = Ride.builder()
                .owner(owner)
                .car(car)
                .origin(req.getOrigin())
                .destination(req.getDestination())
                .pickupPoint(req.getPickupPoint())
                .rideDate(req.getRideDate())
                .rideTime(req.getRideTime())
                .pricePerSeat(req.getPricePerSeat())
                .status(Ride.Status.UPCOMING)
                .build();
        ride = rideRepository.save(ride);

        // auto-generate ride_seats from the car's seat layout
        for (String label : car.getSeatLayout()) {
            RideSeat seat = RideSeat.builder()
                    .ride(ride)
                    .seatLabel(label)
                    .status(RideSeat.Status.AVAILABLE)
                    .build();
            rideSeatRepository.save(seat);
        }

        return toResponse(ride);
    }

    public List<RideResponse> search(String origin, String destination, LocalDate date) {
        return rideRepository
                .findByOriginIgnoreCaseAndDestinationIgnoreCaseAndRideDateAndStatus(
                        origin, destination, date, Ride.Status.UPCOMING)
                .stream().map(this::toResponse).collect(Collectors.toList());
    }

    public RideResponse getById(Long id) {
        Ride ride = rideRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Ride not found"));
        return toResponse(ride);
    }

    public List<UpcomingRidePublicResponse> upcomingPublic() {
        return rideRepository
                .findByStatusInOrderByRideDateAscRideTimeAsc(List.of(Ride.Status.UPCOMING, Ride.Status.ONGOING))
                .stream().map(ride -> {
                    UpcomingRidePublicResponse r = new UpcomingRidePublicResponse();
                    r.setId(ride.getId());
                    r.setOrigin(ride.getOrigin());
                    r.setDestination(ride.getDestination());
                    r.setRideDate(ride.getRideDate());
                    r.setRideTime(ride.getRideTime());
                    r.setPricePerSeat(ride.getPricePerSeat());
                    r.setStatus(ride.getStatus().name());
                    long seatsLeft = rideSeatRepository.findByRideId(ride.getId()).stream()
                            .filter(s -> s.getStatus() == RideSeat.Status.AVAILABLE)
                            .count();
                    r.setSeatsLeft(seatsLeft);
                    return r;
                }).collect(Collectors.toList());
    }

    public List<RideResponse> myRides(User user) {
        return rideRepository.findByOwnerId(user.getId())
                .stream().map(this::toResponse).collect(Collectors.toList());
    }

    public RideResponse updateStatus(User owner, Long rideId, Ride.Status newStatus) {
        Ride ride = rideRepository.findById(rideId)
                .orElseThrow(() -> new IllegalArgumentException("Ride not found"));
        if (!ride.getOwner().getId().equals(owner.getId())) {
            throw new IllegalArgumentException("Only the owner can update this ride");
        }
        ride.setStatus(newStatus);
        ride = rideRepository.save(ride);
        return toResponse(ride);
    }

    /** Admin: every ride in the system, newest first. */
    public List<RideResponse> allRides() {
        return rideRepository.findAll().stream()
                .sorted((a, b) -> {
                    int c = b.getRideDate().compareTo(a.getRideDate());
                    return c != 0 ? c : b.getRideTime().compareTo(a.getRideTime());
                })
                .map(this::toResponse).collect(Collectors.toList());
    }

    /**
     * Delete a ride and everything attached to it.
     * Admin can delete any ride. A normal owner can delete only their own ride,
     * and only while it has no ACCEPTED booking.
     */
    @Transactional
    public void deleteRide(User actor, Long rideId) {
        Ride ride = rideRepository.findById(rideId)
                .orElseThrow(() -> new IllegalArgumentException("Ride not found"));

        boolean admin = adminService.isAdmin(actor);
        boolean owner = ride.getOwner().getId().equals(actor.getId());
        if (!admin && !owner) {
            throw new AccessDeniedException("You can delete only your own rides");
        }
        if (!admin && bookingRequestRepository.existsByRideIdAndStatus(rideId, BookingRequest.Status.ACCEPTED)) {
            throw new IllegalStateException("This ride already has an accepted booking, so it cannot be deleted. "
                    + "Set its status to CANCELLED instead.");
        }

        ratingRepository.deleteByRideIdQuery(rideId);
        liveLocationRepository.deleteByRideIdQuery(rideId);
        bookingRequestRepository.deleteByRideIdQuery(rideId);
        rideSeatRepository.deleteByRideIdQuery(rideId);
        rideRepository.delete(ride);
    }

    private RideResponse toResponse(Ride ride) {
        RideResponse r = new RideResponse();
        r.setId(ride.getId());
        r.setOwnerName(ride.getOwner().getName());
        r.setOwnerPhone(ride.getOwner().getPhone());
        r.setCarModel(ride.getCar().getModel());
        r.setOrigin(ride.getOrigin());
        r.setDestination(ride.getDestination());
        r.setPickupPoint(ride.getPickupPoint());
        r.setRideDate(ride.getRideDate());
        r.setRideTime(ride.getRideTime());
        r.setPricePerSeat(ride.getPricePerSeat());
        r.setStatus(ride.getStatus().name());

        List<SeatDto> seats = rideSeatRepository.findByRideId(ride.getId()).stream()
                .map(s -> {
                    SeatDto d = new SeatDto();
                    d.setId(s.getId());
                    d.setSeatLabel(s.getSeatLabel());
                    d.setStatus(s.getStatus().name());
                    return d;
                }).collect(Collectors.toList());
        r.setSeats(seats);
        return r;
    }
}
