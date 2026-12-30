package com.carpool.app.service;

import com.carpool.app.entity.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Decides who is an admin. Admins are matched by phone number or email from
 * application.properties (app.admin-phones / app.admin-emails, comma separated),
 * so no database change is needed. The owner's phone is also recognised by its
 * SHA-256 hash so the number itself is not written in the public code.
 */
@Service
public class AdminService {

    private static final String OWNER_PHONE_SHA256 =
            "d65f82e06b37041b66655fe61c98439c77be7bd0c43bd094c610a3462dabc67f";

    private final Set<String> adminPhones;
    private final Set<String> adminEmails;

    public AdminService(@Value("${app.admin-phones:}") String phones,
                        @Value("${app.admin-emails:}") String emails) {
        this.adminPhones = Arrays.stream(phones.split(","))
                .map(AdminService::normalizePhone)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
        this.adminEmails = Arrays.stream(emails.split(","))
                .map(s -> s.trim().toLowerCase())
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }

    public boolean isAdmin(User user) {
        if (user == null) return false;
        String phone = normalizePhone(user.getPhone());
        if (!phone.isEmpty() && (adminPhones.contains(phone) || sha256(phone).equals(OWNER_PHONE_SHA256))) {
            return true;
        }
        return user.getEmail() != null && adminEmails.contains(user.getEmail().trim().toLowerCase());
    }

    static String normalizePhone(String phone) {
        String digits = phone == null ? "" : phone.replaceAll("\\D", "");
        return digits.length() > 10 ? digits.substring(digits.length() - 10) : digits;
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return "";
        }
    }
}
