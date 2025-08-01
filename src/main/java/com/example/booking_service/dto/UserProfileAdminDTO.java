package com.example.booking_service.dto;

import lombok.Data;

@Data
public class UserProfileAdminDTO {
    private String firstName;
    private String lastName;
    private String email;

    public String getFullName() {
        if (firstName == null && lastName == null) return "";
        if (firstName == null) return lastName;
        if (lastName == null) return firstName;
        return firstName + " " + lastName;
    }
}
