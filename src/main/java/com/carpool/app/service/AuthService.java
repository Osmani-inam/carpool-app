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
    private record PendingSignup(String name, String email, String otp, long expiresAtEpochSec) {}
    private record PendingEmailChange(String newEmail, String otp, long expiresAtEpochSec) {}
    private final Map<String, PendingSignup> pendingSignups = new ConcurrentHashMap<>();
    private final Map<String, PendingEmailChange> pendingEmailChanges = new ConcurrentHashMap<>();

    static String maskEmail(String email) {
        if (email == null || !email.contains("@")) return "your registered email";
        String[] parts = email.split("@", 2);
        String local = parts[0];
        String shown = local.length() <= 2 ? local.substring(0, 1) : local.substring(0, 2);
        return shown + "***@" + parts[1];
    }

    private User findUser(String phone) {
        return java.util.stream.Stream.of(phone, "+91" + phone, "91" + phone)
                .map(userRepository::findByPhone).flatMap(java.util.Optional::stream)
                .sorted((a, b) -> Boolean.compare(
                        b.getEmail() != null && !b.getEmail().isBlank(),
                        a.getEmail() != null && !a.getEmail().isBlank()))
                .findFirst().orElse(null);
    }

    private String newOtp() { return String.format("%06d", RANDOM.nextInt(1_000_000)); }
    private long otpExpiry() { return Instant.now().getEpochSecond() + OTP_TTL_SECONDS; }

    public StartResponse startSignup(SignupRequest req) {
        String phone = normalizePhone(req.getPhone());
        if (phone.length() != 10) throw new IllegalArgumentException("Enter a valid 10-digit phone number");
        if (req.getEmail() == null || !req.getEmail().contains("@"))
            throw new IllegalArgumentException("Enter a valid email - OTP will come there");
        User existing = findUser(phone);
        if (existing != null) {
            return new StartResponse("exists", maskEmail(existing.getEmail()),
                    "This number is already registered with " + maskEmail(existing.getEmail()));
        }
        String otp = newOtp();
        pendingSignups.put(phone, new PendingSignup(req.getName(), req.getEmail().trim(), otp, otpExpiry()));
        if (emailService.isConfigured()) emailService.sendOtpEmail(req.getEmail().trim(), otp);
        return new StartResponse("otp_sent", maskEmail(req.getEmail()),
                "OTP sent to " + maskEmail(req.getEmail()) + ". Enter it to create your account.");
    }

    public AuthResponse verifySignup(String rawPhone, String otp) {
        String phone = normalizePhone(rawPhone);
        PendingSignup pending = pendingSignups.get(phone);
        if (pending == null) throw new IllegalArgumentException("No signup OTP requested - click Create account first");
        if (Instant.now().getEpochSecond() > pending.expiresAtEpochSec()) {
            pendingSignups.remove(phone);
            throw new IllegalArgumentException("OTP has expired - request a new one");
        }
        if (!pending.otp().equals(otp == null ? "" : otp.trim()))
            throw new IllegalArgumentException("Incorrect OTP - check your email and try again");
        if (findUser(phone) != null) throw new IllegalArgumentException("Phone number already registered");
        pendingSignups.remove(phone);
        User user = userRepository.save(User.builder().name(pending.name()).phone(phone)
                .email(pending.email())
                .passwordHash(passwordEncoder.encode(UUID.randomUUID().toString())).build());
        AuthResponse resp = new AuthResponse(jwtUtil.generateToken(user.getId(), user.getPhone()), user.getId(), user.getName());
        resp.setAdmin(adminService.isAdmin(user));
        return resp;
    }

    public StartResponse startEmailChange(String rawPhone, String newEmail) {
        String phone = normalizePhone(rawPhone);
        if (newEmail == null || !newEmail.contains("@"))
            throw new IllegalArgumentException("Enter a valid new email");
        User user = findUser(phone);
        if (user == null) throw new IllegalArgumentException("No account found for this phone number - sign up first");
        String otp = newOtp();
        pendingEmailChanges.put(phone, new PendingEmailChange(newEmail.trim(), otp, otpExpiry()));
        if (emailService.isConfigured()) emailService.sendOtpEmail(newEmail.trim(), otp);
        return new StartResponse("otp_sent", maskEmail(newEmail),
                "OTP sent to " + maskEmail(newEmail) + ". Enter it to change your email.");
    }

    public AuthResponse verifyEmailChange(String rawPhone, String otp) {
        String phone = normalizePhone(rawPhone);
        PendingEmailChange pending = pendingEmailChanges.get(phone);
        if (pending == null) throw new IllegalArgumentException("No email-change OTP requested");
        if (Instant.now().getEpochSecond() > pending.expiresAtEpochSec()) {
            pendingEmailChanges.remove(phone);
            throw new IllegalArgumentException("OTP has expired - request a new one");
        }
        if (!pending.otp().equals(otp == null ? "" : otp.trim()))
            throw new IllegalArgumentException("Incorrect OTP - check your new email and try again");
        User user = findUser(phone);
        if (user == null) throw new IllegalArgumentException("No account found for this phone number");
        String oldEmail = user.getEmail();
        pendingEmailChanges.remove(phone);
        user.setEmail(pending.newEmail());
        user = userRepository.save(user);
        if (emailService.isConfigured() && oldEmail != null && !oldEmail.isBlank()
                && !oldEmail.equalsIgnoreCase(pending.newEmail())) {
            try {
                emailService.sendEmail(oldEmail, "Your Carpool email was changed",
                        "Namaste!\n\nThe email on your Carpool account was changed to "
                        + maskEmail(pending.newEmail()) + ". If this was not you, please contact us.\n\n- Team Carpool");
            } catch (Exception ignored) { }
        }
        AuthResponse resp = new AuthResponse(jwtUtil.generateToken(user.getId(), user.getPhone()), user.getId(), user.getName());
        resp.setAdmin(adminService.isAdmin(user));
        return resp;
    }

    static String normalizePhone(String phone) {
        String digits = phone == null ? "" : phone.replaceAll("\\D", "");
        return digits.length() > 10 ? digits.substring(digits.length() - 10) : digits;
    }

    public AuthResponse signup(SignupRequest req) {
        if (userRepository.existsByPhone(normalizePhone(req.getPhone()))) {
            throw new IllegalArgumentException("Phone number already registered");
        }
        User user = User.builder()
                .name(req.getName())
                .phone(normalizePhone(req.getPhone()))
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

    public SendOtpResponse sendOtp(String rawPhone) {
        String phone = normalizePhone(rawPhone);
        User user = java.util.stream.Stream.of(phone, "+91" + phone, "91" + phone)
                .map(userRepository::findByPhone)
                .flatMap(java.util.Optional::stream)
                .sorted((a, b) -> Boolean.compare(
                        b.getEmail() != null && !b.getEmail().isBlank(),
                        a.getEmail() != null && !a.getEmail().isBlank()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No account found for this phone number — sign up first"));

        String otp = String.format("%06d", RANDOM.nextInt(1_000_000));
        long expiresAt = Instant.now().getEpochSecond() + OTP_TTL_SECONDS;
        otpStore.put(phone, new OtpEntry(otp, expiresAt));

        if (emailService.isConfigured() && user.getEmail() != null && !user.getEmail().isBlank()) {
            emailService.sendOtpEmail(user.getEmail(), otp);
            return new SendOtpResponse(null, OTP_TTL_SECONDS, OTP_RESEND_SECONDS,
                    "OTP sent to your email. Please check your inbox (and spam folder).");
        }
        return new SendOtpResponse(otp, OTP_TTL_SECONDS, OTP_RESEND_SECONDS,
                "OTP generated (demo mode — email not configured yet).");
    }

    public AuthResponse otpLogin(OtpLoginRequest req) {
        String phone = normalizePhone(req.getPhone());
        OtpEntry entry = otpStore.get(phone);
        if (entry == null) {
            throw new IllegalArgumentException("No OTP was requested for this phone number — click Send OTP first");
        }
        if (Instant.now().getEpochSecond() > entry.expiresAtEpochSec()) {
            otpStore.remove(phone);
            throw new IllegalArgumentException("OTP has expired — request a new one");
        }
        if (!entry.otp().equals(req.getOtp() == null ? "" : req.getOtp().trim())) {
            throw new IllegalArgumentException("Incorrect OTP");
        }
        otpStore.remove(phone);

        User user = userRepository.findByPhone(phone)
                .or(() -> userRepository.findByPhone("+91" + phone))
                .or(() -> userRepository.findByPhone("91" + phone))
                .orElseThrow(() -> new IllegalArgumentException("No account found for this phone number"));

        String token = jwtUtil.generateToken(user.getId(), user.getPhone());
        AuthResponse resp = new AuthResponse(token, user.getId(), user.getName());
        resp.setAdmin(adminService.isAdmin(user));
        return resp;
    }
}
