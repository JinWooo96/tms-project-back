package com.tmsproject.dispatch.optimization.dto;

/**
 * 옵티마이저 풀이 결과의 품질(상태)
 *
 * OR-Tools의 CpSolverStatus를 그대로 노출하지 않고 우리 enum으로 바꿔서 돌려준다.
 * - 결과를 받는 쪽(서비스, 측정 하네서)이 솔버 라이브러리를 몰라도 되게 한다.
 * - v3의 RouteOptimizer(RoutingModel)도 같은 enum으로 변환해서, v2와 v3 결과를 같은 기준으로 비교한다.
 */
public enum SolveStatus {

    /** 최적임이 증명된 답 (더 좋은 답이 없다는 것까지 확인됨) */
    OPTIMAL,

    /** 제한 시간 안에 찾은 유효한 답. 최적이 아닐 수도 있다 (규모가 커지면 여기서 멈춘다) */
    FEASIBLE,

    /** 제한 시간 안에 유효한 답을 찾지 못함 */
    NO_SOLUTION;

    /**
     * 두 단계(건수 최대화 → 거리 최소화)의 상태를 하나로 합친다.
     * 규칙: "가장 약한 쪽을 따른다" (NO_SOLUTION < FEASIBLE < OPTIMAL)
     */
    public static SolveStatus weakerOf(SolveStatus a, SolveStatus b) {
        // enum은 선언 순서대로 ordinal이 0, 1, 2로 매겨진다. 숫자가 클수록 약한 상태가 되도록 선언했다.
        return a.ordinal() >= b.ordinal() ? a : b;
    }
}
