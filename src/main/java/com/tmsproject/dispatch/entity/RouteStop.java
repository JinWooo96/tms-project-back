package com.tmsproject.dispatch.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Getter
@Table(name = "route_stop")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RouteStop {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "dispatch_route_id", nullable = false)
    private DispatchRoute dispatchRoute;

    // 상차·하차할 배차. 차고지(START, RETURN)는 null
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "dispatch_id")
    private Dispatch dispatch;

    // 방문 순서. START가 1이다.
    @Column(name = "stop_sequence", nullable = false)
    private int stopSequence;

    @Enumerated(EnumType.STRING)
    @Column(name = "stop_type", nullable = false, length = 20)
    private StopType stopType;

    // 바로 앞 정류장부터의 거리(km)와 시간(분)
    @Column(name = "leg_distance_km", nullable = false, precision = 8, scale = 2)
    private BigDecimal legDistanceKm;

    @Column(name = "leg_duration_min", nullable = false)
    private int legDurationMin;

    // 출발부터의 누적 거리(km)와 시간(분)
    @Column(name = "cumulative_distance_km", nullable = false, precision = 8, scale = 2)
    private BigDecimal cumulativeDistanceKm;

    @Column(name = "cumulative_duration_min", nullable = false)
    private int cumulativeDurationMin;

    @Column(name = "estimated_arrival_at", nullable = false)
    private LocalDateTime estimatedArrivalAt;

    // 이 정류장에서 싣거나 내린 직후의 적재량
    @Column(name = "load_weight_kg", nullable = false, precision = 8, scale = 2)
    private BigDecimal loadWeightKg;

    @Column(name = "load_volume_cm3", nullable = false)
    private long loadVolumeCm3;

    @Builder
    private RouteStop(StopType stopType, Dispatch dispatch,
                      BigDecimal legDistanceKm, int legDurationMin,
                      BigDecimal cumulativeDistanceKm, int cumulativeDurationMin,
                      LocalDateTime estimatedArrivalAt,
                      BigDecimal loadWeightKg, long loadVolumeCm3) {
        // 상차·하차에는 배차가 반드시 있고, 차고지에는 없어야 한다. 어긋나면 코드의 실수이므로 바로 멈춘다.
        if (stopType.hasOrder() != (dispatch != null)) {
            throw new IllegalArgumentException("정류장 종류와 배차가 맞지 않습니다: " + stopType);
        }
        this.stopType = stopType;
        this.dispatch = dispatch;
        this.legDistanceKm = legDistanceKm;
        this.legDurationMin = legDurationMin;
        this.cumulativeDistanceKm = cumulativeDistanceKm;
        this.cumulativeDurationMin = cumulativeDurationMin;
        this.estimatedArrivalAt = estimatedArrivalAt;
        this.loadWeightKg = loadWeightKg;
        this.loadVolumeCm3 = loadVolumeCm3;
    }

    /** 경로에 추가될 때 소속과 순서를 정한다. DispatchRoute.addStop()에서만 호출한다. (같은 패키지 전용) */
    void assignTo(DispatchRoute route, int stopSequence) {
        this.dispatchRoute = route;
        this.stopSequence = stopSequence;
    }
}
