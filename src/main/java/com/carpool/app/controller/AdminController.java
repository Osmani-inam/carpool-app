package com.carpool.app.controller;

import com.carpool.app.dto.RideDtos.RideResponse;
import com.carpool.app.security.CurrentUser;
import com.carpool.app.service.AdminService;
import com.carpool.app.service.RideService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final RideService rideService;

    @GetMapping("/rides")
    public List<RideResponse> allRides() {
        if (!adminService.isAdmin(CurrentUser.get())) {
            throw new AccessDeniedException("Admin access only");
        }
        return rideService.allRides();
    }
}
