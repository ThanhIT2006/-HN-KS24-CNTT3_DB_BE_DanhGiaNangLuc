-- F2. Doanh thu theo phòng chiếu (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
--  Cột kết quả: room_name, so_suat (số suất chiếu của phòng, mỗi suất đếm một
-- lần), doanh_thu (tổng total_amount). Phòng chưa có vé CONFIRMED thì
-- doanh_thu bằng 0, không để NULL
SELECT r.room_name, SUM(b.quantity) AS so_suat, SUM(b.total_amount) AS doanh_thu
FROM bookings b
    JOIN showtimes s ON b.showtime_id = s.id
    JOIN rooms r ON b.room_id = r.id
WHERE b.status = 'CONFIRMED'
GROUP BY r.room_name
ORDER BY doanh_thu DESC, r.room_name ASC;