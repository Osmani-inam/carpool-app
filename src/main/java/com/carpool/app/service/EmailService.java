package com.carpool.app.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Service
public class EmailService {

    private final RestClient restClient = RestClient.create("https://api.brevo.com");

    @Value("${app.mail.from:}")
    private String from;

    @Value("${app.mail.api-key:}")
    private String apiKey;

    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank() && from != null && !from.isBlank();
    }

    public void sendEmail(String to, String subject, String text) {
        Map<String, Object> body = Map.of(
                "sender", Map.of("name", "Team Carpool", "email", from),
                "to", List.of(Map.of("email", to)),
                "subject", subject,
                "textContent", text);
        restClient.post().uri("/v3/smtp/email").header("api-key", apiKey)
                .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().toBodilessEntity();
    }

    public void sendOtpEmail(String to, String otp) {
        Map<String, Object> body = Map.of(
                "sender", Map.of("name", "Team Carpool", "email", from),
                "to", List.of(Map.of("email", to)),
                "subject", "Your Carpool login OTP: " + otp,
                "textContent", "Namaste!\n\nYour Carpool (Nanded - Hyderabad) login OTP is: " + otp
                        + "\n\nIt is valid for 5 minutes. Do not share it with anyone.\n\n- Team Carpool");
        restClient.post()
                .uri("/v3/smtp/email")
                .header("api-key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toBodilessEntity();
    }
}
