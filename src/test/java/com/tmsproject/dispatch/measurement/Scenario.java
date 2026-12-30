package com.tmsproject.dispatch.measurement;

import com.tmsproject.dispatch.optimization.dto.AssignmentCandidate;
import com.tmsproject.global.util.DistanceCalculator;
import com.tmsproject.vehicle.entity.Vehicle;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 측정용 배차 문제 하나 (주문 목록 + 차량 목록).
 * v2 할당, 그리디, v3 경로 최적화가 모두 이 시나리오에서 출발해야 같은 문제로 비교할 수 있다.
 * <p>
 * 엔티티를 사용하지 않는 이유 :
 * 옵티마이저는 ID로 주문과 차량을 구분하는데, 엔티티의 ID는 DB에 저장해야 생김.
 * 그래서 데이터는 record로 들고, 용량 판단은 실제 엔티티에 맡긴다.
 */
public record Scenario(long seed, List<OrderSpec> orders, List<VehicleSpec> vehicles) {

    /**
     * 주문 1건.
     * 하차지는 v2 후보에는 쓰이지 않지만 v3 경로 비교를 위해 담아 둔다.
     */
    public record OrderSpec(Long id,
                            double originLat, double originLng,
                            double destLat, double destLng,
                            BigDecimal weightKg, long volumeCm3) {
    }

    /**
     * 차량 1대.
     * 엔티티는 ID를 직접 지정할 수 없어서(IDENTITY 전략) 측정용 ID를 여기서 관리한다.
     */
    public record VehicleSpec(Long id, String vehicleType, BigDecimal maxWeightKg,
                              int bedWidthCm, int bedLengthCm, int bedHeightCm,
                              double baseLat, double baseLng) {

        /**
         * 실제 canCarry() 규칙을 쓰기 위해 엔티티로 변환한다. DB에는 저장하지 않는다.
         */
        Vehicle toEntity() {
            return Vehicle.builder()
                    .vehicleNo("SIM-" + id)
                    .vehicleType(vehicleType)
                    .maxWeightKg(maxWeightKg)
                    .bedWidthCm(bedWidthCm)
                    .bedLengthCm(bedLengthCm)
                    .bedHeightCm(bedHeightCm)
                    .baseLat(baseLat)
                    .baseLng(baseLng)
                    .build();
        }
    }

    /**
     * v2 옵티마이저 입력으로 변환한다. DispatchService.getRecommendations()와 기준을 맞춘다.
     * - canCarry를 통과한 조합만 후보로 만든다.
     * - 거리는 차고지에서 상차지까지의 직선거리다.
     */
    public List<AssignmentCandidate> toCandidates() {
        List<AssignmentCandidate> candidates = new ArrayList<>();
        for (OrderSpec order : orders) {
            for (VehicleSpec vehicle : vehicles) {
                if (!vehicle.toEntity().canCarry(order.weightKg(), order.volumeCm3())) {
                    continue;
                }
                double distanceKm = DistanceCalculator.haversine(
                        vehicle.baseLat(), vehicle.baseLng(),
                        order.originLat(), order.originLng());
                candidates.add(new AssignmentCandidate(order.id(), vehicle.id(), distanceKm));
            }
        }
        return candidates;
    }

    /**
     * 옵티마이저 solve()에 넘길 주문 ID 목록
     */
    public List<Long> orderIds() {
        return orders.stream().map(OrderSpec::id).toList();
    }

    /**
     * 옵티마이저 solve()에 넘길 차량 ID 목록
     */
    public List<Long> vehicleIds() {
        return vehicles.stream().map(VehicleSpec::id).toList();
    }

}
