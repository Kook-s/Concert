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

DELIMITER //
CREATE PROCEDURE seed_load_test_users()
BEGIN
    DECLARE user_no INT DEFAULT 1;
    WHILE user_no <= 500 DO
        INSERT INTO users (id, username)
        VALUES (user_no, CONCAT('load-user-', user_no));
        INSERT INTO point (user_id, amount, last_update_at)
        VALUES (user_no, 0, NOW());
        SET user_no = user_no + 1;
    END WHILE;
END //
DELIMITER ;

CALL seed_load_test_users();
DROP PROCEDURE seed_load_test_users;

INSERT INTO concert (id, title, description, status)
VALUES (1, 'Load Test Concert', 'K6 reproducible fixture', 'AVAILABLE');

INSERT INTO concert_schedule
    (id, concert_id, reservation_at, deadline, concert_at)
VALUES
    (1, 1, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 7 DAY));

INSERT INTO seat
    (id, concert_schedule_id, seat_no, status, reservation_at, seat_price)
VALUES
    (1, 1, 1, 'AVAILABLE', NULL, 100000);
