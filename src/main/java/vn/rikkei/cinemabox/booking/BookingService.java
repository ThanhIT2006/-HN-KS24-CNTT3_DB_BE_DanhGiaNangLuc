package vn.rikkei.cinemabox.booking;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.payment.PaymentGateway;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@Service
@Transactional(readOnly = true)
public class BookingService {
    private final BookingRepository bookingRepository;
    private final CustomerRepository customerRepository;
    private final ShowtimeRepository showtimeRepository;
    private final PaymentGateway paymentGateway;

    public BookingService(BookingRepository bookingRepository, CustomerRepository customerRepository,
                          ShowtimeRepository showtimeRepository, PaymentGateway paymentGateway) {
        this.bookingRepository = bookingRepository;
        this.customerRepository = customerRepository;
        this.showtimeRepository = showtimeRepository;
        this.paymentGateway = paymentGateway;
    }

    public BookingResponse getById(Long id) {
        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy booking id=" + id));
        return BookingResponse.from(booking);
    }

    @Transactional
    public BookingResponse create(BookingRequest request) {
        Customer customer = customerRepository.findById(request.customerId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy customer id=" + request.customerId()));
        Showtime showtime = showtimeRepository.findByIdForUpdate(request.showtimeId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy showtime id=" + request.showtimeId()));

        if (showtime.getAvailableSeats() < request.quantity()) {
            throw new NotEnoughSeatsException("Không đủ ghế cho suất chiếu id=" + request.showtimeId());
        }

        long amount = calculateAmount(showtime, customer, request.quantity());
        showtime.setAvailableSeats(showtime.getAvailableSeats() - request.quantity());

        Booking booking = new Booking();
        booking.setCustomer(customer);
        booking.setShowtime(showtime);
        booking.setQuantity(request.quantity());
        booking.setTotalAmount(amount);
        booking.setStatus("PENDING");
        bookingRepository.saveAndFlush(booking);

        String paymentRef = paymentGateway.charge(customer.getId(), amount);
        if (paymentRef == null || paymentRef.isBlank()) {
            throw new IllegalStateException("PaymentGateway trả về paymentRef không hợp lệ");
        }
        booking.setPaymentRef(paymentRef);
        booking.setStatus("CONFIRMED");
        return BookingResponse.from(booking);
    }

    @Transactional
    public BookingResponse cancel(Long id) {
        Long showtimeId = bookingRepository.findShowtimeIdById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy booking id=" + id));
        Showtime showtime = showtimeRepository.findByIdForUpdate(showtimeId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy showtime id=" + showtimeId));
        Booking booking = bookingRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy booking id=" + id));

        if (!"CONFIRMED".equals(booking.getStatus())) {
            throw new InvalidBookingStateException("Chỉ có thể hủy booking CONFIRMED");
        }

        booking.setStatus("CANCELLED");
        showtime.setAvailableSeats(showtime.getAvailableSeats() + booking.getQuantity());
        return BookingResponse.from(booking);
    }

    private long calculateAmount(Showtime showtime, Customer customer, int quantity) {
        BigDecimal amount = BigDecimal.valueOf(showtime.getPrice()).multiply(BigDecimal.valueOf(quantity));
        if ("GOLD".equals(customer.getMemberLevel())) {
            amount = amount.multiply(BigDecimal.valueOf(85))
                    .divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN);
        }
        return amount.longValueExact();
    }
}