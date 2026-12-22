SET FOREIGN_KEY_CHECKS = 0;

TRUNCATE TABLE outbox_entity;
TRUNCATE TABLE processed_payment_event;
TRUNCATE TABLE payment;
TRUNCATE TABLE point;
TRUNCATE TABLE reservation;
TRUNCATE TABLE seat;
TRUNCATE TABLE concert_schedule;
TRUNCATE TABLE concert;
TRUNCATE TABLE users;

SET FOREIGN_KEY_CHECKS = 1;

INSERT INTO concert (id, title, description, status)
VALUES (1, 'Expiry Test Concert', 'Expired reservation recovery fixture', 'AVAILABLE');

INSERT INTO concert_schedule
    (id, concert_id, reservation_at, deadline, concert_at)
VALUES
    (1, 1, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 7 DAY));

DELIMITER //
CREATE PROCEDURE seed_expired_reservations()
BEGIN
    DECLARE item_no INT DEFAULT 1;
    WHILE item_no <= 50 DO
        INSERT INTO users (id, username)
        VALUES (item_no, CONCAT('expiry-user-', item_no));
        INSERT INTO point (user_id, amount, last_update_at)
        VALUES (item_no, 0, NOW());
        INSERT INTO seat
            (id, concert_schedule_id, seat_no, status, reservation_at, seat_price)
        VALUES
            (item_no, 1, item_no, 'UNAVAILABLE', DATE_SUB(NOW(), INTERVAL 6 MINUTE), 100000);
        INSERT INTO reservation
            (id, concert_id, concert_schedule_id, seat_id, user_id, status, reservation_at)
        VALUES
            (item_no, 1, 1, item_no, item_no, 'PAYMENT_WAITING', DATE_SUB(NOW(), INTERVAL 6 MINUTE));
        SET item_no = item_no + 1;
    END WHILE;
END //
DELIMITER ;

CALL seed_expired_reservations();
DROP PROCEDURE seed_expired_reservations;
