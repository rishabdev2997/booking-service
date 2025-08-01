package com.example.booking_service.service;

import com.example.booking_service.dto.BookingAdminViewDTO;
import com.example.booking_service.dto.BookingRequestDTO;
import com.example.booking_service.model.Booking;

import java.util.List;
import java.util.UUID;

public interface BookingService {
    Booking createBooking(BookingRequestDTO request, String authorizationHeader);
    Booking cancelBooking(UUID bookingId, String authorizationHeader);
    List<Booking> userBookings(UUID userId);
    List<Booking> getAllBookings();
    List<BookingAdminViewDTO> getAllBookingsForAdmin(String authorizationHeader);
    List<BookingAdminViewDTO> userBookingsEnriched(UUID userId, String authorizationHeader);

}
