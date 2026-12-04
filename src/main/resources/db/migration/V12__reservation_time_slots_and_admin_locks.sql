ALTER TABLE reservations ADD COLUMN scheduled_time time;
UPDATE reservations SET scheduled_time = CAST(scheduled_at AS time);
ALTER TABLE reservations ALTER COLUMN scheduled_time SET NOT NULL;

DROP INDEX uk_reservations_active_scheduled_date;
CREATE UNIQUE INDEX uk_reservations_active_scheduled_slot
	ON reservations (scheduled_date, scheduled_time)
	WHERE status IN ('PENDING', 'APPROVED');

CREATE TABLE reservation_slot_guards (
	id bigint PRIMARY KEY
);
INSERT INTO reservation_slot_guards (id) VALUES (1);

CREATE TABLE reservation_slot_locks (
	id bigserial PRIMARY KEY,
	scheduled_date date NOT NULL,
	scheduled_time time NOT NULL,
	CONSTRAINT uk_reservation_slot_locks_date_time UNIQUE (scheduled_date, scheduled_time)
);
