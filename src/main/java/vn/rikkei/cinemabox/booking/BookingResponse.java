package vn.rikkei.cinemabox.booking;

import java.time.LocalDateTime;
import java.util.List;

public record BookingResponse(
        Long id,
        String customer,
        String movieTitle,
        LocalDateTime starttime,
        Integer quantity,
        Long totalAmount,
        String status,
        Long customerId,
        Long showtimeId,
        String paymentRef,
        LocalDateTime createdAt) {
    public static BookingResponse from(Booking b) {
        return new BookingResponse(b.getId(), b.getCustomer().getName(), b.getMovie().getTitle(),
                (LocalDateTime) b.getStarttime(), b.getQuantity(), b.getTotalAmount(), b.getStatus(),
                b.getCustomer().getId(), b.getShowtime().getId(), b.getPaymentRef(), b.getCreatedAt());
    }
}
