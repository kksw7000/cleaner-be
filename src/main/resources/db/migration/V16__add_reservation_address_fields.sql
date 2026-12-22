-- 기존 예약의 주소·주차 정보를 추정하지 않고, 과거 행을 보존할 수 있도록 새 컬럼은 nullable로 추가합니다.
ALTER TABLE reservations
	ADD COLUMN zonecode varchar(10),
	ADD COLUMN road_address varchar(255),
	ADD COLUMN jibun_address varchar(255),
	ADD COLUMN detail_address varchar(255),
	ADD COLUMN parking_available boolean;

-- 도로명 주소와 상세 주소를 합친 최대 511자를 기존 주소 컬럼에 저장할 수 있도록 확장합니다.
ALTER TABLE reservations
	ALTER COLUMN address TYPE varchar(511);
