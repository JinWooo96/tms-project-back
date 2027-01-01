package com.tmsproject.dispatch.entity;

import com.tmsproject.global.exception.BusinessException;
import com.tmsproject.global.exception.ErrorCode;
import com.tmsproject.order.entity.OrderStatus;
import com.tmsproject.order.entity.TransportOrder;
import com.tmsproject.vehicle.entity.Vehicle;
import com.tmsproject.vehicle.entity.VehicleStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.auditing.ReactiveIsNewAwareAuditingHandler;

import java.time.LocalDateTime;
import java.util.List;

import static com.tmsproject.support.TestFixtures.order;
import static com.tmsproject.support.TestFixtures.vehicle1Ton;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * DispatchRoute(멀티드롭 경로) 엔티티 단위 테스트.
 * 핵심 원칙: 차량 상태(AVAILABLE ↔ ASSIGNED)는 개별 배차가 아니라 경로가 "딱 한 번만" 바꾼다.
 */
class DispatchRouteTest {

    static final String VEHICLE_NO = "12가0001";

    @Test
    @DisplayName("경로 확정 시 소속 배차 전부가 확정되고, 차량은 한 번만 ASSIGNED로 바뀐다")
    void confirmWith_confirmsAllDispatches() {
        // given: 한 차량에 주문 3건
        Vehicle vehicle = vehicle1Ton(VEHICLE_NO); // 차량 한대 생성
        List<TransportOrder> orders = List.of(order(), order(), order()); // 주문 리스트 생성
        List<Dispatch> dispatches = orders.stream()
                .map(o -> Dispatch.builder().transportOrder(o).vehicle(vehicle).build())
                .toList(); // 배차 리스트 생성
        DispatchRoute route = DispatchRoute.builder().vehicle(vehicle).build(); // 배차 경로 생성
        LocalDateTime start = LocalDateTime.of(2026, 11, 16, 9, 0); // 시작 시간 생성

        // when: 차량 상태를 배차마다 바꿨다면 두 번째 배차에서 VEHICLE_NOT_AVAILABLE 예외가 났을 것
        route.confirmWith(dispatches);

        // then
        assertThat(route.getRouteStatus()).isEqualTo(RouteStatus.CONFIRMED);
        assertThat(route.getDispatchList()).hasSize(3);
        assertThat(dispatches).extracting(Dispatch::getDispatchRoute).containsOnly(route);
        assertThat(dispatches).extracting(Dispatch::getDispatchStatus).containsOnly(DispatchStatus.CONFIRMED);
        assertThat(orders).extracting(TransportOrder::getStatus).containsOnly(OrderStatus.DISPATCHED);
        assertThat(vehicle).extracting(Vehicle::getStatus).isEqualTo(VehicleStatus.ASSIGNED);
    }

    @Test
    @DisplayName("경로 취소 시 소속 배차·주문이 모두 원상복구되고, 차량은 AVAILABLE이 된다")
    void cancel_revertsAll() {
        // given
        Vehicle vehicle = vehicle1Ton(VEHICLE_NO);
        List<TransportOrder> orders = List.of(order(), order());
        DispatchRoute route = confirmedRoute(vehicle, orders);

        // when
        route.cancel();

        // then
        assertThat(route.getRouteStatus()).isEqualTo(RouteStatus.CANCELLED); // 취소
        assertThat(route.getDispatchList()).extracting(Dispatch::getDispatchStatus)
                .containsOnly(DispatchStatus.CANCELLED); // 취소
        assertThat(orders).extracting(TransportOrder::getStatus)
                .containsOnly(OrderStatus.RECEIVED); // 접수
        assertThat(vehicle).extracting(Vehicle::getStatus)
                .isEqualTo(VehicleStatus.AVAILABLE); // 운행 가능
    }

    // 실패 이유: 예외가 나지 않음
    @Test
    @DisplayName("[버그①] 이미 취소된 경로는 다시 취소할 수 없다")
    void cancel_twice_throws() {
        // given
        DispatchRoute route = confirmedRoute(vehicle1Ton(VEHICLE_NO), List.of(order()));

        // when
        route.cancel();

        // then
        assertThatThrownBy(route::cancel)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ROUTE_ALREADY_CANCELLED);
    }

    // 실패 이유: 예외가 나지 않고 경로 B의 차량이 AVAILABLE로 바뀜
    @Test
    @DisplayName("[버그① 실제 피해] 취소된 경로를 또 취소해도, 같은 차량이 배정된 다른 경로의 차량 상태는 바뀌지 않는다")
    void cancelTwice_doesNotReleaseVehicleOfAnotherRoute() {
        // given: 경로 A 확정 → 취소 → 같은 차량으로 경로 B 확정
        Vehicle vehicle = vehicle1Ton(VEHICLE_NO);
        DispatchRoute routeA = confirmedRoute(vehicle, List.of(order()));
        routeA.cancel();
        confirmedRoute(vehicle, List.of(order()));  // 경로 B: 차량은 다시 ASSIGNED

        // when: 누군가 이미 취소된 경로 A를 또 취소하려 한다 (화면 중복 클릭, 재시도 요청 등)

        // then: 막혀야 하고, 경로 B를 운행 중인 차량은 계속 ASSIGNED여야 한다
        assertThatThrownBy(routeA::cancel).isInstanceOf(BusinessException.class);
        assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.ASSIGNED);
    }

    @Test
    @DisplayName("정류장은 추가한 차례대로 1번부터 순서가 매겨지고, 주문 1건의 상차와 하차가 따로 기록된다")
    void addStop_assignsSequenceInOrder() {
        Vehicle vehicle = vehicle1Ton(VEHICLE_NO);
        Dispatch dispatch = Dispatch.builder().transportOrder(order()).vehicle(vehicle).build();
        DispatchRoute route = DispatchRoute.builder().vehicle(vehicle).build();

        route.addStop(stop(StopType.START, null));
        route.addStop(stop(StopType.PICKUP, dispatch));
        route.addStop(stop(StopType.DELIVERY, dispatch));
        route.addStop(stop(StopType.RETURN, null));

        assertThat(route.getStops()).extracting(RouteStop::getStopSequence).containsExactly(1, 2, 3, 4);
        assertThat(route.getStops()).extracting(RouteStop::getStopType)
                .containsExactly(StopType.START, StopType.PICKUP, StopType.DELIVERY, StopType.RETURN);
        assertThat(route.getStops()).extracting(RouteStop::getDispatchRoute).containsOnly(route);
    }

    @Test
    @DisplayName("상차·하차에 배차가 없거나, 차고지에 배차가 있으면 정류장을 만들 수 없다")
    void routeStop_typeAndDispatchMismatch_throws() {
        Dispatch dispatch = Dispatch.builder().transportOrder(order()).vehicle(vehicle1Ton(VEHICLE_NO)).build();

        assertThatThrownBy(() -> stop(StopType.PICKUP, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> stop(StopType.START, dispatch)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---------- 테스트 도우미 ----------

    /** 종류와 배차만 지정한 정류장 (거리·시각은 이 테스트의 관심사가 아니므로 비워 둔다) */
    private RouteStop stop(StopType type, Dispatch dispatch) {
        return RouteStop.builder().stopType(type).dispatch(dispatch).build();
    }

    /** 주어진 차량과 주문들로 확정된 경로를 만든다 (방문 예정 시각은 30분 간격) */
    private DispatchRoute confirmedRoute(Vehicle vehicle, List<TransportOrder> orders) {
        List<Dispatch> dispatches = orders.stream()
                .map(o -> Dispatch.builder().transportOrder(o).vehicle(vehicle).build())
                .toList();
        DispatchRoute route = DispatchRoute.builder().vehicle(vehicle).build();
        route.confirmWith(dispatches);
        return route;
    }
}
