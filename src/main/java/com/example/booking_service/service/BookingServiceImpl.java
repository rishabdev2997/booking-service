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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.*;

@Service
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingService {

    private final BookingRepository bookingRepository;
    private final RestTemplate restTemplate;

    @Value("${seat.service.url}")
    private String seatServiceUrl;

    @Value("${user.service.url}")
    private String userServiceUrl;

    @Value("${train.service.url}")
    private String trainServiceUrl;

    @lombok.Data
    static class SeatDTO {
        private String seatNumber;
        private String status;
    }

    @Override
    public Booking createBooking(BookingRequestDTO request, String authorizationHeader) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", authorizationHeader);
        HttpEntity<Void> httpEntity = new HttpEntity<>(headers);

        // Check seat availability
        ResponseEntity<SeatDTO[]> response = restTemplate.exchange(
                seatServiceUrl + "?trainId=" + request.getTrainId() + "&departureDate=" + request.getJourneyDate(),
                HttpMethod.GET,
                httpEntity,
                SeatDTO[].class
        );
        SeatDTO[] seatArray = response.getBody();
        assert seatArray != null;
        Set<String> availableSeats = new HashSet<>();
        for (SeatDTO seat : seatArray) {
            if ("AVAILABLE".equals(seat.getStatus())) {
                availableSeats.add(seat.getSeatNumber());
            }
        }
        // Find which requested seats aren't available
        List<String> unavailableSeats = new ArrayList<>();
        for (String seatNo : request.getSeatNumbers()) {
            if (!availableSeats.contains(seatNo)) {
                unavailableSeats.add(seatNo);
            }
        }
        if (!unavailableSeats.isEmpty()) {
            throw new SeatUnavailableException("Not available: " + String.join(", ", unavailableSeats));
        }

        // Mark as booked
        for (String seatNo : request.getSeatNumbers()) {
            Map<String, Object> patchPayload = new HashMap<>();
            patchPayload.put("trainId", request.getTrainId().toString());
            patchPayload.put("departureDate", request.getJourneyDate().toString());
            patchPayload.put("seatNumber", seatNo);
            patchPayload.put("status", "BOOKED");
            HttpEntity<Map<String, Object>> patchEntity = new HttpEntity<>(patchPayload, headers);
            restTemplate.postForObject(seatServiceUrl + "/update", patchEntity, Void.class);
        }

        Booking booking = Booking.builder()
                .userId(request.getUserId())
                .trainId(request.getTrainId())
                .seatNumbers(request.getSeatNumbers())
                .journeyDate(request.getJourneyDate())
                .status(BookingStatus.CONFIRMED)
                .build();
        return bookingRepository.save(booking);
    }

    @Override
    public Booking cancelBooking(UUID bookingId, String authorizationHeader) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new RuntimeException("Booking not found!"));
        booking.setStatus(BookingStatus.CANCELLED);

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", authorizationHeader);

        for (String seatNo : booking.getSeatNumbers()) {
            Map<String, Object> patchPayload = new HashMap<>();
            patchPayload.put("trainId", booking.getTrainId().toString());
            patchPayload.put("departureDate", booking.getJourneyDate().toString());
            patchPayload.put("seatNumber", seatNo);
            patchPayload.put("status", "AVAILABLE");
            HttpEntity<Map<String, Object>> patchEntity = new HttpEntity<>(patchPayload, headers);
            restTemplate.postForObject(seatServiceUrl + "/update", patchEntity, Void.class);
        }

        return bookingRepository.save(booking);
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
            result.add(toAdminDTO(booking, authorizationHeader)); // this does the enrichment!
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
                    userServiceUrl + "/api/v1/users/" + booking.getUserId(),
                    HttpMethod.GET, entity, UserProfileAdminDTO.class
            );
            user = userResp.getBody();
        } catch (Exception e) {
            System.out.println("User fetch failed: " + e.getMessage());
        }

        TrainInfoAdminDTO train = null;
        try {
            ResponseEntity<TrainInfoAdminDTO> trainResp = restTemplate.exchange(
                    trainServiceUrl + "/api/v1/trains/" + booking.getTrainId(),
                    HttpMethod.GET, entity, TrainInfoAdminDTO.class
            );
            train = trainResp.getBody();
        } catch (Exception e) {
            System.out.println("Train fetch failed: " + e.getMessage());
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
