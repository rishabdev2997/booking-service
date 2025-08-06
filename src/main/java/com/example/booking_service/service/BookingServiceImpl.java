package com.example.booking_service.service;

import com.example.booking_service.dto.BookingAdminViewDTO;
import com.example.booking_service.dto.BookingRequestDTO;
import com.example.booking_service.dto.UserProfileAdminDTO;
import com.example.booking_service.dto.TrainInfoAdminDTO;
import com.example.booking_service.exception.SeatUnavailableException;
import com.example.booking_service.model.Booking;
import com.example.booking_service.model.BookingStatus;
import com.example.booking_service.repository.BookingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class BookingServiceImpl implements BookingService {

    private final BookingRepository bookingRepository;
    private final RestTemplate restTemplate;

    @Value("${seat.service.url}")
    private String seatServiceUrl;

    @Value("${user.service.url}")
    private String userServiceUrl;

    @Value("${train.service.url}")
    private String trainServiceUrl;

    // DTO for deserializing seat info from seat service
    @lombok.Data
    private static class SeatDTO {
        private String seatNumber;
        private String status;
    }

    // Helper methods to build full URLs
    private String buildSeatCheckUrl(UUID trainId, String journeyDate) {
        return seatServiceUrl + "/api/v1/seats?trainId=" + trainId + "&departureDate=" + journeyDate;
    }

    private String buildSeatUpdateUrl() {
        return seatServiceUrl + "/api/v1/seats/update";
    }

    private String buildUserUrl(UUID userId) {
        return userServiceUrl + "/api/v1/users/" + userId;
    }

    private String buildTrainUrl(UUID trainId) {
        return trainServiceUrl + "/api/v1/trains/" + trainId;
    }

    @Override
    public Booking createBooking(BookingRequestDTO request, String authorizationHeader) {
        log.info("Starting booking creation for user {} on train {} for date {}", request.getUserId(), request.getTrainId(), request.getJourneyDate());

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", authorizationHeader);
        HttpEntity<Void> httpEntity = new HttpEntity<>(headers);

        // 1. Check seat availability
        ResponseEntity<SeatDTO[]> response;
        try {
            response = restTemplate.exchange(
                    buildSeatCheckUrl(request.getTrainId(), request.getJourneyDate().toString()),
                    HttpMethod.GET,
                    httpEntity,
                    SeatDTO[].class
            );
        } catch (RestClientException e) {
            log.error("Failed to fetch seats from seat service: {}", e.getMessage());
            throw new RuntimeException("Failed to check seat availability, please try again later.");
        }

        SeatDTO[] seatArray = response.getBody();
        if (seatArray == null) {
            log.error("Empty seat list received from seat service.");
            throw new RuntimeException("Seat service returned empty seat list.");
        }

        Set<String> availableSeats = new HashSet<>();
        for (SeatDTO seat : seatArray) {
            if ("AVAILABLE".equalsIgnoreCase(seat.getStatus())) {
                availableSeats.add(seat.getSeatNumber());
            }
        }

        // 2. Validate requested seats are all available
        List<String> unavailableSeats = new ArrayList<>();
        for (String seatNo : request.getSeatNumbers()) {
            if (!availableSeats.contains(seatNo)) {
                unavailableSeats.add(seatNo);
            }
        }
        if (!unavailableSeats.isEmpty()) {
            String message = "Seats not available: " + String.join(", ", unavailableSeats);
            log.warn(message);
            throw new SeatUnavailableException(message);
        }

        // 3. Mark selected seats as booked in seat service
        HttpHeaders patchHeaders = new HttpHeaders();
        patchHeaders.setContentType(MediaType.APPLICATION_JSON);
        patchHeaders.set("Authorization", authorizationHeader);

        for (String seatNo : request.getSeatNumbers()) {
            Map<String, Object> patchPayload = new HashMap<>();
            patchPayload.put("trainId", request.getTrainId().toString());
            patchPayload.put("departureDate", request.getJourneyDate().toString());
            patchPayload.put("seatNumber", seatNo);
            patchPayload.put("status", "BOOKED");
            HttpEntity<Map<String, Object>> patchEntity = new HttpEntity<>(patchPayload, patchHeaders);
            try {
                restTemplate.postForObject(buildSeatUpdateUrl(), patchEntity, Void.class);
                log.info("Seat {} booked successfully", seatNo);
            } catch (RestClientException e) {
                log.error("Failed to mark seat {} as BOOKED: {}", seatNo, e.getMessage());
                throw new RuntimeException("Failed to update seat booking status, please try again.");
            }
        }

        // 4. Create and save booking entity
        Booking booking = Booking.builder()
                .userId(request.getUserId())
                .trainId(request.getTrainId())
                .seatNumbers(request.getSeatNumbers())
                .journeyDate(request.getJourneyDate())
                .status(BookingStatus.CONFIRMED)
                .build();

        Booking savedBooking = bookingRepository.save(booking);
        log.info("Booking saved with ID {}", savedBooking.getId());
        return savedBooking;
    }

    @Override
    public Booking cancelBooking(UUID bookingId, String authorizationHeader) {
        log.info("Cancelling booking {}", bookingId);

        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new RuntimeException("Booking not found!"));

        booking.setStatus(BookingStatus.CANCELLED);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Authorization", authorizationHeader);

        // Release seats in seat service
        for (String seatNo : booking.getSeatNumbers()) {
            Map<String, Object> patchPayload = new HashMap<>();
            patchPayload.put("trainId", booking.getTrainId().toString());
            patchPayload.put("departureDate", booking.getJourneyDate().toString());
            patchPayload.put("seatNumber", seatNo);
            patchPayload.put("status", "AVAILABLE");
            HttpEntity<Map<String, Object>> patchEntity = new HttpEntity<>(patchPayload, headers);

            try {
                restTemplate.postForObject(buildSeatUpdateUrl(), patchEntity, Void.class);
                log.info("Seat {} marked as AVAILABLE", seatNo);
            } catch (RestClientException e) {
                log.error("Failed to release seat {}: {}", seatNo, e.getMessage());
                throw new RuntimeException("Failed to update seat status during cancellation.");
            }
        }

        Booking cancelledBooking = bookingRepository.save(booking);
        log.info("Booking {} cancelled", bookingId);
        return cancelledBooking;
    }

    @Override
    public List<Booking> userBookings(UUID userId) {
        return bookingRepository.findByUserId(userId);
    }

    @Override
    public List<Booking> getAllBookings() {
        return bookingRepository.findAll();
    }

    @Override
    public List<BookingAdminViewDTO> getAllBookingsForAdmin(String authorizationHeader) {
        List<Booking> bookings = bookingRepository.findAll();
        List<BookingAdminViewDTO> result = new ArrayList<>();
        for (Booking booking : bookings) {
            result.add(toAdminDTO(booking, authorizationHeader));
        }
        return result;
    }

    @Override
    public List<BookingAdminViewDTO> userBookingsEnriched(UUID userId, String authorizationHeader) {
        List<Booking> bookings = bookingRepository.findByUserId(userId);
        List<BookingAdminViewDTO> result = new ArrayList<>();
        for (Booking booking : bookings) {
            result.add(toAdminDTO(booking, authorizationHeader));
        }
        return result;
    }

    private BookingAdminViewDTO toAdminDTO(Booking booking, String authorizationHeader) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", authorizationHeader);
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        UserProfileAdminDTO user = null;
        try {
            ResponseEntity<UserProfileAdminDTO> userResp = restTemplate.exchange(
                    buildUserUrl(booking.getUserId()),
                    HttpMethod.GET,
                    entity,
                    UserProfileAdminDTO.class
            );
            user = userResp.getBody();
        } catch (RestClientException e) {
            log.warn("User fetch failed for userId {}: {}", booking.getUserId(), e.getMessage());
        }

        TrainInfoAdminDTO train = null;
        try {
            ResponseEntity<TrainInfoAdminDTO> trainResp = restTemplate.exchange(
                    buildTrainUrl(booking.getTrainId()),
                    HttpMethod.GET,
                    entity,
                    TrainInfoAdminDTO.class
            );
            train = trainResp.getBody();
        } catch (RestClientException e) {
            log.warn("Train fetch failed for trainId {}: {}", booking.getTrainId(), e.getMessage());
        }

        String trainRoute = (train != null && train.getSource() != null && train.getDestination() != null)
                ? train.getSource() + " → " + train.getDestination()
                : "";

        return new BookingAdminViewDTO(
                booking.getId(),
                user != null ? user.getFullName() : booking.getUserId().toString(),
                user != null ? user.getEmail() : "",
                train != null ? train.getTrainNumber() : "",
                trainRoute,
                booking.getJourneyDate(),
                booking.getSeatNumbers(),
                booking.getStatus().name()
        );
    }
}
