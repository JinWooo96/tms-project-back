-- =========================================================
-- V3: 경로 최적화(v3.0)용 정류장 테이블 추가
-- 주문 1건 = 상차 정류장 + 하차 정류장. 방문 순서는 route_stop이 책임진다.
-- =========================================================

-- 1) 경로의 출발 일시: 정류장별 예상 도착 시각의 기준
ALTER TABLE `dispatch_route`
    ADD COLUMN `departure_at` DATETIME NOT NULL COMMENT '차고지 출발 일시' AFTER `route_status`;

-- 2) 정류장
CREATE TABLE `route_stop` (
                              `id`                      BIGINT       NOT NULL AUTO_INCREMENT COMMENT '정류장 ID',
                              `dispatch_route_id`       BIGINT       NOT NULL COMMENT '배차경로 ID (FK)',
                              `dispatch_id`             BIGINT       DEFAULT NULL COMMENT '배차 ID (FK, START·RETURN은 NULL)',
                              `stop_sequence`           INT          NOT NULL COMMENT '방문 순서 (1부터, START 포함)',
                              `stop_type`               VARCHAR(20)  NOT NULL COMMENT '정류장 종류 (START:출발, PICKUP:상차, DELIVERY:하차, RETURN:복귀)',
                              `leg_distance_km`         DECIMAL(8,2) NOT NULL COMMENT '앞 정류장부터의 거리(km)',
                              `leg_duration_min`        INT          NOT NULL COMMENT '앞 정류장부터의 시간(분)',
                              `cumulative_distance_km`  DECIMAL(8,2) NOT NULL COMMENT '출발부터의 누적 거리(km)',
                              `cumulative_duration_min` INT          NOT NULL COMMENT '출발부터의 누적 시간(분)',
                              `estimated_arrival_at`    DATETIME     NOT NULL COMMENT '예상 도착 일시',
                              `load_weight_kg`          DECIMAL(8,2) NOT NULL COMMENT '상차·하차 직후 적재 중량(kg)',
                              `load_volume_cm3`         BIGINT       NOT NULL COMMENT '상차·하차 직후 적재 부피(㎤)',
                              PRIMARY KEY (`id`),
                              UNIQUE KEY `uk_route_stop_sequence` (`dispatch_route_id`, `stop_sequence`),
                              UNIQUE KEY `uk_route_stop_dispatch_type` (`dispatch_id`, `stop_type`),
                              CONSTRAINT `fk_route_stop_route`    FOREIGN KEY (`dispatch_route_id`) REFERENCES `dispatch_route` (`id`),
                              CONSTRAINT `fk_route_stop_dispatch` FOREIGN KEY (`dispatch_id`)       REFERENCES `dispatch` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='경로 정류장 (방문 순서대로 1행씩)';

-- 3) 방문 순서와 예상 시각은 route_stop으로 옮겼으므로 dispatch에서 제거
ALTER TABLE `dispatch`
DROP COLUMN `sequence`,
    DROP COLUMN `estimated_arrival_at`;