package com.tmsproject.dispatch.entity;

import com.tmsproject.global.exception.BusinessException;
import com.tmsproject.global.exception.ErrorCode;
import com.tmsproject.vehicle.entity.Vehicle;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 배차경로(멀티드롭) 엔티티. 한 차량의 하나의 운행에 속한 여러 배차(Dispatch)를 묶는 상위 단위.
 * (DB 설계 문서 v3, 3장 참고)
 *
 * 설계 원칙: 차량 상태(AVAILABLE ↔ ASSIGNED)를 바꾸는 책임은 개별 Dispatch가 아니라
 * 이 DispatchRoute가 경로 전체에 대해 "딱 한 번"만 진다. (백엔드 아키텍처 문서 v3, 5장 참고)
 */
@Entity
@Getter
@Table(name = "dispatch_route")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DispatchRoute {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vehicle_id", nullable = false)
    private Vehicle vehicle;

    @Enumerated(EnumType.STRING)
    @Column(name = "route_status", nullable = false, length = 20)
    private RouteStatus routeStatus;

    // 차고지 출발 일시. 정류장별 예상 도착 시각의 기준이 된다.
    @Column(name = "departure_at", nullable = false)
    private LocalDateTime departureAt;

    // 총 이동거리(km). V1 스키마의 DECIMAL(8,2)와 정밀도를 일치시킨다. (최대 999,999.99KM)
    @Column(name = "total_distance_km", precision = 8, scale = 2)
    private BigDecimal totalDistanceKm;

    @Column(name = "total_duration_min")
    private Integer totalDurationMin;

    @Column(name = "confirmed_at", nullable = false)
    private LocalDateTime confirmedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    // 이 경로에 속한 배차들. mappedBy="dispatchRoute" : 연관관계의 주인은 Dispatch 쪽(FK를 가진 쪽)이다.
    @OneToMany(mappedBy = "dispatchRoute", fetch = FetchType.LAZY)
    private List<Dispatch> dispatchList = new ArrayList<>();

    // 방문 순서대로 정렬된 정류장들. 정류장은 경로 없이 존재할 수 없으므로 경로를 저장할 때 함께 저장한다.
    @OneToMany(mappedBy = "dispatchRoute", fetch = FetchType.LAZY, cascade = CascadeType.PERSIST)
    @OrderBy("stopSequence ASC")
    private List<RouteStop> stops = new ArrayList<>();

    @Builder
    private DispatchRoute(Vehicle vehicle, LocalDateTime departureAt,
                          BigDecimal totalDistanceKm, Integer totalDurationMin) {
        this.vehicle = vehicle;
        this.departureAt = departureAt;
        this.totalDistanceKm = totalDistanceKm;
        this.totalDurationMin = totalDurationMin;
        this.routeStatus = RouteStatus.CONFIRMED;
        this.confirmedAt = LocalDateTime.now();
        this.createdAt = LocalDateTime.now();
    }

    /**
     * 이 경로를 확정하면서, 소속될 배차들을 함께 확정한다.
     * 방문 순서는 여기서 정하지 않는다. addStop()으로 추가한 정류장이 순서를 갖는다.
     */
    public void confirmWith(List<Dispatch> dispatches) {
        for (Dispatch dispatch : dispatches) {
            dispatch.confirmWithinRoute(this);
        }
        this.dispatchList.addAll(dispatches);
        this.vehicle.markAsAssigned(); // 차량 상태 변경은 경로 전체에 대해 딱 한 번만
    }

    /** 정류장을 방문 순서대로 추가한다. 순서 번호는 추가한 차례대로 1부터 매긴다. */
    public void addStop(RouteStop stop) {
        stop.assignTo(this, this.stops.size() + 1);
        this.stops.add(stop);
    }

    /**
     * 경로 전체를 취소한다. 소속된 모든 배차를 함께 취소하고, 차량 상태를 원상복구한다.
     * (1차 범위에서는 경로 안 특정 배차만 취소하는 "부분 취소"는 지원하지 않는다.)
     */
    public void cancel() {
        // 이미 취소된 경로를 다시 취소하면, 그 사이 같은 차량이 다른 경로에 배정된 경우
        // 그 차량을 AVAILABLE로 잘못 되돌리게 된다. 상태 전이는 CONFIRMED -> CANCELLED 한 번만 허용한다.
        if (this.routeStatus == RouteStatus.CANCELLED) {
            throw new BusinessException(ErrorCode.ROUTE_ALREADY_CANCELLED);
        }
        this.routeStatus = RouteStatus.CANCELLED;
        for (Dispatch dispatch : this.dispatchList) {
            dispatch.cancelWithinRoute();
        }
        this.vehicle.markAsAvailable(); // 차량 상태 복구도 경로 전체에 대해 딱 한 번만
    }
}