package com.tmsproject.dispatch.measurement;

import com.tmsproject.dispatch.optimization.dto.AssignmentCandidate;
import com.tmsproject.dispatch.optimization.dto.OptimizationResult;
import com.tmsproject.dispatch.optimization.dto.OptimizationResult.Assignment;
import com.tmsproject.dispatch.optimization.dto.SolveStatus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;


/**
 * 최적화의 효과를 재기 위한 비교용 그리디 배정기. (운영에서는 쓰지 않는다)
 *
 * 후보를 한 줄로 세운 뒤 앞에서부터 확정하고, 한 번 확정한 배정은 되돌리지 않는다.
 * 되돌리지 않는 것이 그리디의 특징이자, 전체 최적화와 차이가 나는 이유다.
 */
public class GreedyAssigner {

    /** 후보를 줄 세우는 기준. 배정 과정은 같고 이 기준만 다르다. */
    public enum Strategy {

        /** 접수순: 주문을 접수된 순서(ID순)로 보며 가장 가까운 빈 차량을 붙인다. */
        REQUEST_ORDER(Comparator.comparing(AssignmentCandidate::orderId)
                .thenComparing(AssignmentCandidate::distanceKm)
                .thenComparing(AssignmentCandidate::vehicleId)),

        /** 최단거리순: 전체 조합 중 거리가 가장 짧은 것부터 확정한다. */
        SHORTEST_FIRST(Comparator.comparing(AssignmentCandidate::distanceKm)
                .thenComparing(AssignmentCandidate::orderId)
                .thenComparing(AssignmentCandidate::vehicleId));

        // 마지막 기준까지 가면 동점이 남지 않으므로, 입력 순서와 상관없이 항상 같은 결과가 나온다.
        private final Comparator<AssignmentCandidate> comparator;

        Strategy(Comparator<AssignmentCandidate> comparator) {
            this.comparator = comparator;
        }
    }

    private final Strategy strategy;

    public GreedyAssigner(Strategy strategy) {
        this.strategy = strategy;
    }

    /** DispatchOptimizer.solve()와 입력·결과 형식을 맞춰, 측정 코드가 같은 방법으로 채점할 수 있게 한다. */
    public OptimizationResult solve(List<AssignmentCandidate> candidates,
                                    List<Long> orderIds,
                                    List<Long> vehicleIds) {
        long startNanos = System.nanoTime();

        // 1. 기준에 따라 후보를 줄 세운다. (sorted는 새 목록을 만들므로 원본 후보는 바뀌지 않는다)
        List<AssignmentCandidate> sorted = candidates.stream()
                .sorted(strategy.comparator)
                .toList();

        // 2. 앞에서부터 보며, 주문과 차량이 둘 다 비어 있으면 바로 확정한다.
        List<Assignment> assignments = new ArrayList<>();
        Set<Long> assignedOrderIds = new HashSet<>();
        Set<Long> assignedVehicleIds = new HashSet<>();
        for (AssignmentCandidate candidate : sorted) {
            if (assignedOrderIds.contains(candidate.orderId())
                    || assignedVehicleIds.contains(candidate.vehicleId())) {
                continue;
            }
            assignments.add(new Assignment(candidate.orderId(), candidate.vehicleId(), candidate.distanceKm()));
            assignedOrderIds.add(candidate.orderId());
            assignedVehicleIds.add(candidate.vehicleId());
        }

        // 3. 끝까지 배정되지 못한 주문과 차량을 남긴다.
        List<Long> unassignedOrderIds = orderIds.stream()
                .filter(id -> !assignedOrderIds.contains(id))
                .toList();
        List<Long> unassignedVehicleIds = vehicleIds.stream()
                .filter(id -> !assignedVehicleIds.contains(id))
                .toList();

        // 우연히 최적과 같더라도 그리디는 최적임을 증명하지 못하므로 항상 FEASIBLE이다.
        long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000;
        return new OptimizationResult(assignments, unassignedOrderIds, unassignedVehicleIds,
                SolveStatus.FEASIBLE, elapsedMillis);
    }
}
