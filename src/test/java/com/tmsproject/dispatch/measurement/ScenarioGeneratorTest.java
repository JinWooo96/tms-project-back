package com.tmsproject.dispatch.measurement;

import com.tmsproject.dispatch.measurement.Scenario.OrderSpec;
import com.tmsproject.dispatch.measurement.Scenario.VehicleSpec;
import com.tmsproject.dispatch.optimization.dto.AssignmentCandidate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** 측정 결과를 믿으려면 "항상 같은 문제가 나온다"는 전제부터 검증해야 한다. */
class ScenarioGeneratorTest {

    private final ScenarioGenerator generator = new ScenarioGenerator();

    @Test
    @DisplayName("시드와 규모가 같으면 완전히 같은 시나리오가 나온다")
    void sameSeed_generatesSameScenario() {
        // record와 List의 equals는 모든 값을 비교하므로 좌표, 중량, 부피까지 전부 확인된다.
        assertThat(generator.generate(1L, 50, 25)).isEqualTo(generator.generate(1L, 50, 25));
    }

    @Test
    @DisplayName("차량 수를 바꿔도 주문은 그대로다")
    void changingVehicleCount_keepsOrders() {
        Scenario fewVehicles = generator.generate(1L, 50, 5);
        Scenario manyVehicles = generator.generate(1L, 50, 25);

        assertThat(fewVehicles.orders()).isEqualTo(manyVehicles.orders());
    }

    @Test
    @DisplayName("주문 수를 늘려도 앞쪽 주문과 차량은 그대로다")
    void increasingOrderCount_keepsExistingOrdersAndVehicles() {
        Scenario small = generator.generate(1L, 50, 25);
        Scenario large = generator.generate(1L, 100, 25);

        assertThat(large.orders().subList(0, 50)).isEqualTo(small.orders());
        // 난수 생성기를 하나로 합치면 이 줄이 실패한다. (주문을 더 뽑은 만큼 차량 난수가 밀린다)
        assertThat(large.vehicles()).isEqualTo(small.vehicles());
    }

    @Test
    @DisplayName("모든 주문은 실을 수 있는 차량이 1대 이상 있다 (시드 1~20)")
    void everyOrder_hasAtLeastOneCandidate() {
        for (long seed = 1; seed <= 20; seed++) {
            // 차량 5대는 5톤 차량이 포함되는 최소 규모다.
            Scenario scenario = generator.generate(seed, 200, 5);

            Set<Long> coveredOrderIds = scenario.toCandidates().stream()
                    .map(AssignmentCandidate::orderId)
                    .collect(Collectors.toSet());

            assertThat(coveredOrderIds).as("시드 %d", seed).containsAll(scenario.orderIds());
        }
    }

    @Test
    @DisplayName("시드 1의 첫 주문과 첫 차량은 어느 컴퓨터에서나 같은 값이다")
    void seedOne_matchesRecordedValues() {
        Scenario scenario = generator.generate(1L, 1, 1);

        // 실패하면 생성 규칙이 바뀐 것이다. 이전 측정값과 비교할 수 없으므로, 값만 고치지 말고 전부 다시 측정한다.
        assertThat(scenario.orders().getFirst()).isEqualTo(new OrderSpec(1L,
                35.09904609159738, 128.85987021426797,
                35.137502092947535, 129.11682651982042,
                new BigDecimal("400"), 1210000L));
        assertThat(scenario.vehicles().getFirst()).isEqualTo(new VehicleSpec(1L, "1TON",
                new BigDecimal("1000.00"), 160, 280, 170,
                35.13280538039226, 128.9062854416429));
    }
}