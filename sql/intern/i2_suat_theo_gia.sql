-- I2. Suất chiếu giá từ 90.000 đến 110.000 còn ghế (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT m.title, r.room_name, s.start_time, s.price, s.available_seats
FROM showtimes  s
         JOIN movies m ON s.movie_id = m.movie_id
         JOIN rooms r ON s.room_id = r.room_id
WHERE price BETWEEN 90000 AND 110000 AND available_seats > 0
ORDER BY price DESC , start_time ASC;