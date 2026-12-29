package com.carpool.app.service;

import com.carpool.app.dto.AuthDtos.*;
import com.carpool.app.entity.User;
import com.carpool.app.repository.UserRepository;
import com.carpool.app.security.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final AdminService adminService;
    private final EmailService emailService;

    private static final int OTP_TTL_SECONDS = 300;   // 5 minutes
    private static final int OTP_RESEND_SECONDS = 30;
    private static final SecureRandom RANDOM = new SecureRandom();

    // phone -> current OTP + expiry. In-memory demo store — fine for local dev,
    // would need a shared store (e.g. Redis) if the app runs on multiple instances.
    private final Map<String, OtpEntry> otpStore = new ConcurrentHashMap<>();

    private record OtpEntry(String otp, long expiresAtEpochSec) {}

    public AuthResponse signup(SignupRequest req) {
        if (userRepository.existsByPhone(req.getPhone())) {
            throw new IllegalArgumentException("Phone number already registered");
        }
        User user = User.builder()
                .name(req.getName())
                .phone(req.getPhone())
                .email(req.getEmail())
                // no password in the OTP flow — store a random unusable hash just to
                // satisfy the not-null DB column
                .passwordHash(passwordEncoder.encode(UUID.randomUUID().toString()))
                .build();
        user = userRepository.save(user);

        String token = jwtUtil.generateToken(user.getId(), user.getPhone());
        AuthResponse resp = new AuthResponse(token, user.getId(), user.getName());
        resp.setAdmin(adminService.isAdmin(user));
        return resp;
    }

    public SendOtpResponse sendOtp(String phone) {
        if (!userRepository.existsByPhone(phone)) {
            throw new IllegalArgumentException("No account found for this phone number — sign up first");
        }

        String otp = String.format("%06d", RANDOM.nextInt(1_000_000));
        long expiresAt = Instant.now().getEpochSecond() + OTP_TTL_SECONDS;
        otpStore.put(phone, new OtpEntry(otp, expiresAt));

        User user = userRepository.findByPhone(phone).orElseThrow();
        if (emailService.isConfigured() && user.getEmail() != null && !user.getEmail().isBlank()) {
            emailService.sendOtpEmail(user.getEmail(), otp);
            return new SendOtpResponse(null, OTP_TTL_SECONDS, OTP_RESEND_SECONDS,
                    "OTP sent to your email. Please check your inbox (and spam folder).");
        }
        return new SendOtpResponse(otp, OTP_TTL_SECONDS, OTP_RESEND_SECONDS,
                "OTP generated (demo mode — email not configured yet).");
    }

    public AuthResponse otpLogin(OtpLoginRequest req) {
        OtpEntry entry = otpStore.get(req.getPhone());
        if (entry == null) {
            throw new IllegalArgumentException("No OTP was requested for this phone number — click Send OTP first");
        }
        if (Instant.now().getEpochSecond() > entry.expiresAtEpochSec()) {
            otpStore.remove(req.getPhone());
            throw new IllegalArgumentException("OTP has expired — request a new one");
        }
        if (!entry.otp().equals(req.getOtp())) {
            throw new IllegalArgumentException("Incorrect OTP");
        }
        otpStore.remove(req.getPhone());

        User user = userRepository.findByPhone(req.getPhone())
                .orElseThrow(() -> new IllegalArgumentException("No account found for this phone number"));

        String token = jwtUtil.generateToken(user.getId(), user.getPhone());
        AuthResponse resp = new AuthResponse(token, user.getId(), user.getName());
        resp.setAdmin(adminService.isAdmin(user));
        return resp;
    }
}
