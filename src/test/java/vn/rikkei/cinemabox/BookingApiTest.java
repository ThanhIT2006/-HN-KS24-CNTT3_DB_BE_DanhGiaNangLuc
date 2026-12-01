package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class BookingApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper objectMapper;

    private Long showtimeId;

    @BeforeEach
    void createShowtime() {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update((Connection connection) -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO showtimes (movie_id, room_id, start_time, price, available_seats) "
                            + "VALUES (1, 1, CURRENT_TIMESTAMP, ?, ?)",
                    new String[]{"id"});
            statement.setLong(1, 120_000L);
            statement.setInt(2, 12);
            return statement;
        }, keyHolder);
        showtimeId = keyHolder.getKey().longValue();
    }

    @AfterEach
    void deleteShowtime() {
        jdbc.update("DELETE FROM bookings WHERE showtime_id = ?", showtimeId);
        jdbc.update("DELETE FROM showtimes WHERE id = ?", showtimeId);
    }

    @Test
    void createBookingChargesAndConfirmsWithRequiredResponseFields() throws Exception {
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(2, showtimeId, 2)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.customerId").value(2))
                .andExpect(jsonPath("$.showtimeId").value(showtimeId))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalAmount").value(240_000))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").isString())
                .andExpect(jsonPath("$.createdAt").isNotEmpty());

        assertEquals(10, availableSeats());
    }

    @Test
    void invalidAndMissingFieldsReturnValidationFailed() throws Exception {
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(2, showtimeId, 0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("quantity"));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(2, showtimeId, 9)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
    }

    @Test
    void missingCustomerOrShowtimeReturnsNotFound() throws Exception {
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(999_999, showtimeId, 1)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(2, 999_999, 1)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void insufficientSeatsReturnsConflictWithoutChangingSeats() throws Exception {
        jdbc.update("UPDATE showtimes SET available_seats = 1 WHERE id = ?", showtimeId);

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(2, showtimeId, 2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));

        assertEquals(1, availableSeats());
        assertEquals(0, confirmedBookings());
    }

    @Test
    void databaseRejectsNegativeAvailableSeats() {
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE showtimes SET available_seats = -1 WHERE id = ?", showtimeId));
        assertEquals(12, availableSeats());
    }

    @Test
    void goldCustomerReceivesFifteenPercentDiscountRoundedDown() throws Exception {
        jdbc.update("UPDATE showtimes SET price = 100001 WHERE id = ?", showtimeId);

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(1, showtimeId, 1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(85_000));
    }

    @Test
    void rejectedPaymentRollsBackSeatsAndConfirmedBooking() throws Exception {
        jdbc.update("UPDATE showtimes SET price = 250001, available_seats = 8 WHERE id = ?", showtimeId);
        int confirmedBefore = confirmedBookings();
        int bookingsBefore = bookingsForShowtime();

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(2, showtimeId, 4)))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        assertEquals(8, availableSeats());
        assertEquals(confirmedBefore, confirmedBookings());
        assertEquals(bookingsBefore, bookingsForShowtime());
    }

    @Test
    void failedPaymentDoesNotBlockLaterSuccessfulBookingForSameShowtime() throws Exception {
        jdbc.update("UPDATE showtimes SET price = 1100000, available_seats = 2 WHERE id = ?", showtimeId);

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(2, showtimeId, 1)))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));
        assertEquals(2, availableSeats());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(1, showtimeId, 1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").isNotEmpty());

        assertEquals(1, availableSeats());
        assertEquals(1, confirmedBookings());
    }

    @Test
    void cancellationRestoresSeatsOnce() throws Exception {
        MvcResult created = mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(2, showtimeId, 2)))
                .andExpect(status().isCreated())
                .andReturn();
        long bookingId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Callable<MvcResult>> calls = List.of(
                    () -> mvc.perform(post("/api/bookings/{id}/cancel", bookingId)).andReturn(),
                    () -> mvc.perform(post("/api/bookings/{id}/cancel", bookingId)).andReturn());
            List<Future<MvcResult>> results = executor.invokeAll(calls);
            List<Integer> statuses = new ArrayList<>();
            for (Future<MvcResult> result : results) {
                MvcResult response = result.get();
                statuses.add(response.getResponse().getStatus());
                JsonNode body = objectMapper.readTree(response.getResponse().getContentAsString());
                if (response.getResponse().getStatus() == 200) {
                    assertEquals("CANCELLED", body.get("status").asText());
                } else {
                    assertEquals("INVALID_STATE", body.get("error").asText());
                }
            }
            assertTrue(statuses.contains(200));
            assertTrue(statuses.contains(409));
        } finally {
            executor.shutdown();
        }
        assertEquals(12, availableSeats());

        mvc.perform(post("/api/bookings/{id}/cancel", bookingId + 999_999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void concurrentRequestsDoNotOversellAndEveryConfirmedBookingHasPaymentRef() throws Exception {
        jdbc.update("UPDATE showtimes SET price = 100, available_seats = 10 WHERE id = ?", showtimeId);
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            List<Callable<MvcResult>> calls = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                calls.add(() -> mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(request(2, showtimeId, 2)))
                        .andReturn());
            }

            List<Future<MvcResult>> results = executor.invokeAll(calls);
            int created = 0;
            int rejectedForSeats = 0;
            for (Future<MvcResult> future : results) {
                MvcResult result = future.get();
                if (result.getResponse().getStatus() == 201) {
                    JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
                    assertTrue(body.get("paymentRef").asText().startsWith("PAY-"));
                    created++;
                } else {
                    assertEquals(409, result.getResponse().getStatus());
                    assertEquals("NOT_ENOUGH_SEATS",
                            objectMapper.readTree(result.getResponse().getContentAsString()).get("error").asText());
                    rejectedForSeats++;
                }
            }

            assertEquals(5, created);
            assertEquals(3, rejectedForSeats);
            assertEquals(0, availableSeats());
            assertEquals(5, confirmedBookings());
            assertEquals(10, confirmedQuantity());
            assertEquals(5, bookingsWithPaymentRef());
        } finally {
            executor.shutdown();
        }
    }

    private String request(long customerId, long requestedShowtimeId, int quantity) {
        return "{\"customerId\":" + customerId + ",\"showtimeId\":" + requestedShowtimeId
                + ",\"quantity\":" + quantity + "}";
    }

    private int availableSeats() {
        return jdbc.queryForObject("SELECT available_seats FROM showtimes WHERE id = ?", Integer.class, showtimeId);
    }

    private int confirmedBookings() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                Integer.class, showtimeId);
    }

    private int bookingsForShowtime() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM bookings WHERE showtime_id = ?",
                Integer.class, showtimeId);
    }

    private int confirmedQuantity() {
        return jdbc.queryForObject("SELECT COALESCE(SUM(quantity), 0) FROM bookings "
                + "WHERE showtime_id = ? AND status = 'CONFIRMED'", Integer.class, showtimeId);
    }

    private int bookingsWithPaymentRef() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM bookings WHERE showtime_id = ? "
                + "AND status = 'CONFIRMED' AND payment_ref IS NOT NULL", Integer.class, showtimeId);
        assertNotNull(count);
        return count;
    }
}
