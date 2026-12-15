CREATE TABLE reservation_service_categories (
	reservation_id bigint NOT NULL,
	category_order integer NOT NULL,
	service_category varchar(30) NOT NULL,
	CONSTRAINT pk_reservation_service_categories PRIMARY KEY (reservation_id, category_order),
	CONSTRAINT uk_reservation_service_categories_category UNIQUE (reservation_id, service_category),
	CONSTRAINT fk_reservation_service_categories_reservation
		FOREIGN KEY (reservation_id) REFERENCES reservations (id) ON DELETE CASCADE
);

INSERT INTO reservation_service_categories (reservation_id, category_order, service_category)
SELECT id, 0, service_category
FROM reservations;

ALTER TABLE reservations DROP COLUMN service_category;
