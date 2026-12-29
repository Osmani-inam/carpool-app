package com.carpool.app.controller;

import com.carpool.app.dto.AuthDtos.*;
import com.carpool.app.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/signup")
    public AuthResponse signup(@Valid @RequestBody SignupRequest req) {
        return authService.signup(req);
    }

    @PostMapping("/send-otp")
    public SendOtpResponse sendOtp(@Valid @RequestBody SendOtpRequest req) {
        return authService.sendOtp(req.getPhone());
    }

    @PostMapping("/resend-otp")
    public SendOtpResponse resendOtp(@Valid @RequestBody SendOtpRequest req) {
        return authService.sendOtp(req.getPhone());
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody OtpLoginRequest req) {
        return authService.otpLogin(req);
    }
}
