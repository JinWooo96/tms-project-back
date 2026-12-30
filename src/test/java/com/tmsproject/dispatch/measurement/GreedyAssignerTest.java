package com.tmsproject.dispatch.measurement;

import com.tmsproject.dispatch.measurement.GreedyAssigner.Strategy;
import com.tmsproject.dispatch.optimization.DispatchOptimizer;
import com.tmsproject.dispatch.optimization.dto.AssignmentCandidate;
import com.tmsproject.dispatch.optimization.dto.OptimizationResult;
import com.tmsproject.dispatch.optimization.dto.OptimizationResult.Assignment;
import com.tmsproject.dispatch.optimization.dto.SolveStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** 비교 대상인 그리디가 틀리면 "최적화가 더 좋다"는 결론도 틀리므로, 그리디도 따로 검증한다. */
class GreedyAssignerTest {

    private final ScenarioGenerator generator = new ScenarioGenerator();
    private final DispatchOptimizer optimizer = new DispatchOptimizer();

    @ParameterizedTest
    @EnumSource(Strategy.class)
    @DisplayName("[정리본 10.5 예시] 최적은 28km지만 그리디는 35km가 나온다")
    void textbookExample_isWorseThanOptimum(Strategy strategy) {
        // given: DispatchOptimizerTest.choosesGlobalOptimum_notGreedy()와 같은 입력
        List<AssignmentCandidate> candidates = List.of(
                candidate(1L, 10L, 5.0), candidate(1L, 20L, 20.0),
                candidate(2L, 10L, 8.0), candidate(2L, 20L, 30.0)
        );

        // when
        OptimizationResult result = new GreedyAssigner(strategy).solve(candidates, List.of(1L, 2L), List.of(10L, 20L));

        // then: 가장 짧은 5km를 먼저 잡은 대가로 30km를 떠안는다
        assertThat(totalDistance(result)).isEqualTo(35.0);
    }

    @ParameterizedTest
    @EnumSource(Strategy.class)
    @DisplayName("앞 주문이 차량을 차지하면, 그 차량만 가능한 뒤 주문은 미배정으로 남는다")
    void earlierChoice_blocksLaterOrder(Strategy strategy) {
        // given: 주문 1은 두 차량 모두 가능, 주문 2는 차량 10만 가능 (최적화는 2건 모두 배정한다)
        List<AssignmentCandidate> candidates = List.of(
                candidate(1L, 10L, 1.0), candidate(1L, 20L, 100.0),
                candidate(2L, 10L, 1.0)
        );

        // when
        OptimizationResult result = new GreedyAssigner(strategy).solve(candidates, List.of(1L, 2L), List.of(10L, 20L));

        // then
        assertThat(result.assignments())
                .extracting(Assignment::orderId, Assignment::vehicleId)
                .containsExactly(tuple(1L, 10L));
        assertThat(result.unassignedOrderIds()).containsExactly(2L);
        assertThat(result.unassignedVehicleIds()).containsExactly(20L);
    }

    @Test
    @DisplayName("차량이 1대뿐이면 접수순은 먼저 온 주문을, 최단거리순은 가까운 주문을 고른다")
    void strategies_chooseDifferentOrders() {
        List<AssignmentCandidate> candidates = List.of(
                candidate(1L, 10L, 10.0),
                candidate(2L, 10L, 3.0)
        );

        OptimizationResult byRequest = new GreedyAssigner(Strategy.REQUEST_ORDER)
                .solve(candidates, List.of(1L, 2L), List.of(10L));
        OptimizationResult byDistance = new GreedyAssigner(Strategy.SHORTEST_FIRST)
                .solve(candidates, List.of(1L, 2L), List.of(10L));

        assertThat(byRequest.assignments()).extracting(Assignment::orderId).containsExactly(1L);
        assertThat(byDistance.assignments()).extracting(Assignment::orderId).containsExactly(2L);
    }

    @ParameterizedTest
    @EnumSource(Strategy.class)
    @DisplayName("거리가 모두 같아도 후보의 입력 순서와 상관없이 결과가 같다")
    void ties_areBrokenDeterministically(Strategy strategy) {
        List<AssignmentCandidate> candidates = List.of(
                candidate(1L, 10L, 5.0), candidate(1L, 20L, 5.0),
                candidate(2L, 10L, 5.0), candidate(2L, 20L, 5.0)
        );
        GreedyAssigner greedy = new GreedyAssigner(strategy);

        OptimizationResult original = greedy.solve(candidates, List.of(1L, 2L), List.of(10L, 20L));
        OptimizationResult reversed = greedy.solve(candidates.reversed(), List.of(1L, 2L), List.of(10L, 20L));

        assertThat(reversed.assignments()).isEqualTo(original.assignments());
    }

    @ParameterizedTest
    @EnumSource(Strategy.class)
    @DisplayName("최적화는 그리디보다 적게 배정하지 않고, 건수가 같으면 더 멀지도 않다 (시드 1~20)")
    void optimizer_isNeverWorseThanGreedy(Strategy strategy) {
        GreedyAssigner greedy = new GreedyAssigner(strategy);

        for (long seed = 1; seed <= 20; seed++) {
            // 주문과 차량 수가 같아야 건수 차이까지 드러난다.
            Scenario scenario = generator.generate(seed, 25, 25);
            List<AssignmentCandidate> candidates = scenario.toCandidates();

            OptimizationResult optimal = optimizer.solve(candidates, scenario.orderIds(), scenario.vehicleIds());
            OptimizationResult greedyResult = greedy.solve(candidates, scenario.orderIds(), scenario.vehicleIds());

            // 최적임이 증명된 답일 때만 "더 나쁠 수 없다"고 말할 수 있다.
            assertThat(optimal.solveStatus()).as("시드 %d", seed).isEqualTo(SolveStatus.OPTIMAL);

            int optimalCount = optimal.assignments().size();
            int greedyCount = greedyResult.assignments().size();
            assertThat(optimalCount).as("시드 %d 배정 건수", seed).isGreaterThanOrEqualTo(greedyCount);

            if (optimalCount == greedyCount) {
                // 옵티마이저는 거리를 0.01km 단위로 반올림해 풀기 때문에, 배정 1건당 0.01km까지는 오차로 본다.
                double tolerance = 0.01 * optimalCount;
                assertThat(totalDistance(optimal)).as("시드 %d 거리 합", seed)
                        .isLessThanOrEqualTo(totalDistance(greedyResult) + tolerance);
            }
        }
    }

    // ---------- 테스트 도우미 ----------

    /** 후보 조합을 짧게 만들기 위한 도우미 (주문 ID, 차량 ID, 거리 km) */
    private AssignmentCandidate candidate(Long orderId, Long vehicleId, double distanceKm) {
        return new AssignmentCandidate(orderId, vehicleId, distanceKm);
    }

    /** 배정 결과의 거리 합(km) */
    private double totalDistance(OptimizationResult result) {
        return result.assignments().stream().mapToDouble(Assignment::distanceKm).sum();
    }
}