package com.carpool.app.service;

import com.carpool.app.dto.CarDtos.*;
import com.carpool.app.entity.Car;
import com.carpool.app.entity.User;
import com.carpool.app.repository.CarRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CarService {

    private final CarRepository carRepository;

    public CarResponse createCar(User owner, CreateCarRequest req) {
        List<String> layout = req.getSeatLabels();
        if (layout == null || layout.isEmpty()) {
            layout = new ArrayList<>();
            for (int i = 1; i <= req.getTotalSeats(); i++) {
                layout.add("seat-" + i);
            }
        }

        Car car = Car.builder()
                .owner(owner)
                .model(req.getModel())
                .numberPlate(req.getNumberPlate())
                .totalSeats(req.getTotalSeats())
                .seatLayout(layout)
                .build();
        car = carRepository.save(car);
        return toResponse(car);
    }

    public List<CarResponse> myCars(User owner) {
        return carRepository.findByOwnerId(owner.getId()).stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    private CarResponse toResponse(Car car) {
        CarResponse r = new CarResponse();
        r.setId(car.getId());
        r.setModel(car.getModel());
        r.setNumberPlate(car.getNumberPlate());
        r.setTotalSeats(car.getTotalSeats());
        r.setSeatLayout(car.getSeatLayout());
        return r;
    }
}
