package com.example.booking_service.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Data
@AllArgsConstructor
public class BookingAdminViewDTO {
    private UUID bookingId;
    private String userFullName;
    private String userEmail;
    private String trainNumber;
    private String trainRoute; // e.g., "Pune → Mumbai"
    private LocalDate journeyDate;
    private List<String> seatNumbers;
    private String status;
}
