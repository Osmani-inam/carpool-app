package com.carpool.app.service;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${app.mail.from:}")
    private String from;

    @Value("${spring.mail.username:}")
    private String username;

    public boolean isConfigured() {
        return username != null && !username.isBlank();
    }

    public void sendOtpEmail(String to, String otp) {
        SimpleMailMessage msg = new SimpleMailMessage();
        msg.setFrom(from == null || from.isBlank() ? username : from);
        msg.setTo(to);
        msg.setSubject("Your Carpool login OTP: " + otp);
        msg.setText("Namaste!\n\nYour Carpool (Nanded - Hyderabad) login OTP is: " + otp
                + "\n\nIt is valid for 5 minutes. Do not share it with anyone.\n\n- Team Carpool");
        mailSender.send(msg);
    }
}
