-- F3. Phim bán chạy (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
-- 4.2.3. Phim bán chạy – tệp sql/fresher/f3_phim_ban_chay.sql
-- • Liệt kê các phim có từ 2 lượt đặt vé CONFIRMED trở lên (mỗi dòng bookings
-- CONFIRMED là một lượt).
-- • Cột kết quả: title, so_luot_dat (số lượt đặt CONFIRMED), tong_ve (tổng
-- quantity của các lượt đó).
-- • Sắp xếp: tong_ve giảm dần; bằng nhau thì theo title tăng dần.
SELECT m.title, so_luong_dat = COUNT(b.booking_id), tong_ve = SUM(b.quantity)
FROM movies m
    JOIN bookings b ON m.id = b.movie_id
WHERE b.status = 'CONFIRMED'
HAVING COUNT(b.booking_id) >= 2
GROUP BY m.title
ORDER BY tong_ve DESC, m.title ASC;