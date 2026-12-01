# Bài làm CinemaBox – Database + Backend

Họ tên: Nguyễn Ngọc Thanh
Mã sinh viên:  PTIT-172
Lớp: K24-CNTT3

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [x] I1  - [x] I2  - [x] I3  - [x] Endpoint GET /api/bookings/{id}
- [ ] F1  - [ ] F2  - [ ] F3  - [ ] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có):

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

Mỗi yêu cầu đặt vé mở transaction tại `BookingService` và khóa bi quan dòng showtime bằng `PESSIMISTIC_WRITE` trước khi đọc/cập nhật `available_seats`. Các yêu cầu cùng suất chiếu được xử lý tuần tự trong CSDL, nên yêu cầu sau đọc số ghế mới nhất; không đủ ghế thì transaction kết thúc mà không ghi booking. Chọn khóa dòng thay vì khóa trong bộ nhớ để đồng bộ được giữa các request/thread và dựa trên cơ chế khóa của CSDL. Đã kiểm chứng bằng `concurrentRequestsDoNotOversellAndEveryConfirmedBookingHasPaymentRef`: 8 request tranh 10 ghế, đúng 5 booking CONFIRMED, còn 0 ghế, tổng quantity 10 và tất cả có `paymentRef`; schema cũng có CHECK cấm `available_seats` âm.

### Cách bạn hoàn tác khi thanh toán lỗi

Việc tạo booking và trừ ghế chạy trong cùng phương thức `@Transactional` của Spring, được gọi qua service bean proxy từ controller. Booking được flush tạm ở trạng thái `PENDING` trước khi gọi gateway để transaction có cả thay đổi ghế lẫn booking cần bảo vệ; chỉ sau khi gateway trả `paymentRef` hợp lệ mới chuyển thành `CONFIRMED`. `PaymentFailedException` là `RuntimeException`, được để truyền ra ngoài nên Spring mặc định rollback transaction, hoàn tác cả ghế và booking; exception handler chỉ chuyển lỗi thành HTTP 402 sau khi lời gọi transactional kết thúc. `rejectedPaymentRollsBackSeatsAndConfirmedBooking` kiểm tra ghế không đổi và không có booking CONFIRMED mới sau khi gateway từ chối.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

- `BookingApiTest.createBookingChargesAndConfirmsWithRequiredResponseFields`: đặt thành công trả 201, đủ trường response, booking CONFIRMED có paymentRef và ghế giảm đúng.
- `BookingApiTest.invalidAndMissingFieldsReturnValidationFailed`: thiếu trường, quantity 0 hoặc 9 đều trả 400 `VALIDATION_FAILED`.
- `BookingApiTest.missingCustomerOrShowtimeReturnsNotFound`: customer/showtime không tồn tại đều trả 404 `NOT_FOUND`.
- `BookingApiTest.insufficientSeatsReturnsConflictWithoutChangingSeats`: thiếu ghế trả 409 và không đổi ghế/không tạo booking.
- `BookingApiTest.databaseRejectsNegativeAvailableSeats`: CHECK của schema từ chối giá trị `available_seats` âm.
- `BookingApiTest.goldCustomerReceivesFifteenPercentDiscountRoundedDown`: kiểm tra giảm GOLD 15% và làm tròn xuống (100001 đồng thành 85000 đồng).
- `BookingApiTest.rejectedPaymentRollsBackSeatsAndConfirmedBooking`: gateway từ chối trả 402, giữ nguyên ghế và không tạo booking CONFIRMED.
- `BookingApiTest.failedPaymentDoesNotBlockLaterSuccessfulBookingForSameShowtime`: request lỗi không làm ảnh hưởng request GOLD thành công kế tiếp trên cùng suất chiếu.
- `BookingApiTest.cancellationRestoresSeatsOnce`: hai request hủy đồng thời chỉ có một request thành công; request còn lại trả 409, ghế chỉ được cộng lại một lần và booking không tồn tại trả 404.
- `BookingApiTest.concurrentRequestsDoNotOversellAndEveryConfirmedBookingHasPaymentRef`: request đồng thời không bán vượt ghế; kiểm tra ghế còn lại, số booking/vé CONFIRMED và paymentRef.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Hoàn thiện riêng mục 4.3: đặt vé an toàn với validation, thanh toán/rollback, xử lý request đồng thời, test và mục cancel nâng cao. | Dùng `PESSIMISTIC_WRITE` khóa dòng showtime trong transaction; kiểm tra/cập nhật ghế, lưu booking rồi gọi gateway trong cùng transaction; bổ sung test tích hợp API và khóa showtime trước booking khi hủy. | Giữ khóa dòng DB thay vì khóa JVM để đồng bộ các request cùng suất chiếu; đặt booking tạm `PENDING` và flush trước gateway để việc gateway từ chối thực sự rollback cả ghi booking lẫn ghế; thêm ràng buộc DB cho ghế không âm và booking CONFIRMED phải có paymentRef. Đã kiểm chứng bằng test rollback và test 8 request tranh 10 ghế, đồng thời chạy `gradlew.bat test` thành công. |
