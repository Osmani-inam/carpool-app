package com.carpool.app.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

public class AuthDtos {

    @Data
    public static class SignupRequest {
        @NotBlank private String name;
        @NotBlank private String phone;
        private String email;
    }

    @Data
    public static class SendOtpRequest {
        @NotBlank private String phone;
    }

    @Data
    public static class OtpLoginRequest {
        @NotBlank private String phone;
        @NotBlank private String otp;
    }

    @Data
    public static class SendOtpResponse {
        private String otp; // demo mode only — a real app would never return this to the client
        private int expiresInSeconds;
        private int resendInSeconds;
        private String message;

        public SendOtpResponse(String otp, int expiresInSeconds, int resendInSeconds, String message) {
            this.otp = otp;
            this.expiresInSeconds = expiresInSeconds;
            this.resendInSeconds = resendInSeconds;
            this.message = message;
        }
    }

    @Data
    public static class VerifyOtpRequest {
        @NotBlank private String phone;
        @NotBlank private String otp;
    }

    @Data
    public static class ChangeEmailRequest {
        @NotBlank private String phone;
        @NotBlank private String newEmail;
    }

    @Data
    public static class StartResponse {
        private String status; // otp_sent | exists
        private String maskedEmail;
        private String message;
        public StartResponse(String status, String maskedEmail, String message) {
            this.status = status; this.maskedEmail = maskedEmail; this.message = message;
        }
    }

    @Data
    public static class AuthResponse {
        private String token;
        private Long userId;
        private String name;
        private boolean admin;

        public AuthResponse(String token, Long userId, String name) {
            this.token = token;
            this.userId = userId;
            this.name = name;
        }
    }
}
