package com.carpool.app.service;

import com.carpool.app.entity.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Decides who is an admin. Admin phone numbers come from application.properties
 * (app.admin-phones, comma separated) so no database change is needed.
 */
@Service
public class AdminService {

    private final Set<String> adminPhones;

    public AdminService(@Value("${app.admin-phones:}") String phones) {
        this.adminPhones = Arrays.stream(phones.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }

    public boolean isAdmin(User user) {
        return user != null && adminPhones.contains(user.getPhone());
    }
}
