package com.example.booking_service.controller;

import com.example.booking_service.dto.BookingRequestDTO;
import com.example.booking_service.dto.BookingAdminViewDTO;
import com.example.booking_service.model.Booking;
import com.example.booking_service.service.BookingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;

    @PostMapping
    public ResponseEntity<Booking> book(
            @RequestBody BookingRequestDTO request,
            @RequestHeader("Authorization") String authorizationHeader
    ) {
        return ResponseEntity.ok(bookingService.createBooking(request, authorizationHeader));
    }

    @PostMapping("/{bookingId}/cancel")
    public ResponseEntity<Booking> cancel(
            @PathVariable UUID bookingId,
            @RequestHeader("Authorization") String authorizationHeader
    ) {
        return ResponseEntity.ok(bookingService.cancelBooking(bookingId, authorizationHeader));
    }

    @GetMapping("/user/{userId}")
    public ResponseEntity<List<Booking>> userBookings(@PathVariable UUID userId) {
        return ResponseEntity.ok(bookingService.userBookings(userId));
    }
    @GetMapping
    public ResponseEntity<List<BookingAdminViewDTO>> getAllBookings(
            @RequestHeader("Authorization") String authorizationHeader
    ) {
        return ResponseEntity.ok(bookingService.getAllBookingsForAdmin(authorizationHeader));
    }

    @GetMapping("/user/{userId}/enriched")
    public ResponseEntity<List<BookingAdminViewDTO>> userBookingsEnriched(
            @PathVariable UUID userId,
            @RequestHeader("Authorization") String authorizationHeader
    ) {
        return ResponseEntity.ok(bookingService.userBookingsEnriched(userId, authorizationHeader));
    }

}
