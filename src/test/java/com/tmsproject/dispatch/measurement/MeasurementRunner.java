package com.tmsproject.dispatch.measurement;

import com.tmsproject.dispatch.measurement.GreedyAssigner.Strategy;
import com.tmsproject.dispatch.optimization.DispatchOptimizer;
import com.tmsproject.dispatch.optimization.dto.AssignmentCandidate;
import com.tmsproject.dispatch.optimization.dto.OptimizationResult;
import com.tmsproject.dispatch.optimization.dto.OptimizationResult.Assignment;
import com.tmsproject.dispatch.optimization.dto.SolveStatus;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * 규모별로 최적화와 그리디를 비교 측정하고, 결과를 docs/measurements에 Markdown으로 저장한다.
 *
 * 통과·실패가 없고 몇 분씩 걸리므로 테스트가 아니라 main으로 실행한다.
 * 결과에 커밋 번호가 남으므로, 코드를 커밋한 뒤에 실행한다.
 */
public class MeasurementRunner {

    /** 결과 파일 이름에 붙는 이름표. 옵티마이저를 개선한 뒤 다시 잴 때 바꾼다. */
    private static final String LABEL = "v2-baseline";

    private static final int SEED_COUNT = 20;

    private static final List<Scale> SCALES = List.of(
            // 주문이 차량의 2배: 거리 차이와 계산 한계를 본다
            new Scale(10, 5), new Scale(50, 25), new Scale(100, 50), new Scale(200, 100),
            // 주문과 차량이 같은 수: 배정 건수 차이를 본다
            new Scale(25, 25), new Scale(50, 50), new Scale(100, 100)
    );

    private final ScenarioGenerator generator = new ScenarioGenerator();
    private final DispatchOptimizer optimizer = new DispatchOptimizer();
    private final GreedyAssigner requestOrder = new GreedyAssigner(Strategy.REQUEST_ORDER);
    private final GreedyAssigner shortestFirst = new GreedyAssigner(Strategy.SHORTEST_FIRST);

    /** 측정한 코드의 커밋 번호. 확인할 수 없으면 몇 분을 재기 전에 바로 멈추도록 객체를 만들 때 읽는다. */
    private final String measuredCode = codeVersion();

    /** 측정 규모 (주문 수 x 차량 수) */
    private record Scale(int orders, int vehicles) {
        String label() {
            return orders + " x " + vehicles;
        }
    }

    /** 같은 시나리오 하나를 세 방식으로 푼 결과 */
    private record Trial(OptimizationResult optimized, OptimizationResult requestOrder,
                         OptimizationResult shortestFirst) {
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of("docs", "measurements", LocalDate.now() + "-" + LABEL + ".md");
        // 몇 분을 잰 뒤에 저장이 실패하거나 이전 기록을 덮어쓰지 않도록, 시작하기 전에 확인한다.
        if (Files.exists(output)) {
            throw new IllegalStateException("이미 측정 기록이 있습니다. LABEL을 바꾸거나 기존 파일을 옮겨 주십시오: " + output);
        }

        String report = new MeasurementRunner().run();

        Files.createDirectories(output.getParent());
        Files.writeString(output, report, StandardCharsets.UTF_8);
        System.out.println("저장했습니다: " + output.toAbsolutePath());
    }

    /** 연습 풀이 후 모든 규모를 재고 보고서 문자열을 만든다. */
    private String run() {
        warmUp();

        StringBuilder timeRows = new StringBuilder();
        StringBuilder countRows = new StringBuilder();
        StringBuilder distanceRows = new StringBuilder();
        for (Scale scale : SCALES) {
            System.out.println("측정 중: " + scale.label());
            List<Trial> trials = new ArrayList<>();
            for (long seed = 1; seed <= SEED_COUNT; seed++) {
                trials.add(measure(scale, seed));
            }
            timeRows.append(timeRow(scale, trials));
            countRows.append(countRow(scale, trials));
            distanceRows.append(distanceRow(scale, "접수순", trials, Trial::requestOrder));
            distanceRows.append(distanceRow(scale, "최단거리순", trials, Trial::shortestFirst));
        }
        return report(timeRows, countRows, distanceRows);
    }

    /** 자바는 처음 실행하는 코드가 느리므로, 본 측정에 쓰지 않는 시드로 몇 문제를 풀고 결과를 버린다. */
    private void warmUp() {
        System.out.println("연습 풀이 중");
        for (long seed = 1001; seed <= 1010; seed++) {
            measure(new Scale(50, 25), seed);
        }
    }

    /** 시나리오 하나를 세 방식으로 푼다. 후보 생성은 세 방식에 공통이므로 시간에 포함되지 않는다. */
    private Trial measure(Scale scale, long seed) {
        Scenario scenario = generator.generate(seed, scale.orders(), scale.vehicles());
        List<AssignmentCandidate> candidates = scenario.toCandidates();
        List<Long> orderIds = scenario.orderIds();
        List<Long> vehicleIds = scenario.vehicleIds();

        return new Trial(
                optimizer.solve(candidates, orderIds, vehicleIds),
                requestOrder.solve(candidates, orderIds, vehicleIds),
                shortestFirst.solve(candidates, orderIds, vehicleIds));
    }

    // ---------- 집계 ----------

    /** 표 1: 최적임을 증명한 횟수와 계산 시간 */
    private String timeRow(Scale scale, List<Trial> trials) {
        long optimalCount = trials.stream()
                .filter(t -> t.optimized().solveStatus() == SolveStatus.OPTIMAL)
                .count();
        double averageMillis = trials.stream().mapToLong(t -> t.optimized().solveMillis()).average().orElse(0);
        long maxMillis = trials.stream().mapToLong(t -> t.optimized().solveMillis()).max().orElse(0);
        long greedyMaxMillis = trials.stream()
                .mapToLong(t -> Math.max(t.requestOrder().solveMillis(), t.shortestFirst().solveMillis()))
                .max().orElse(0);

        return "| %s | %d / %d | %.0f | %d | %d |\n".formatted(
                scale.label(), optimalCount, trials.size(), averageMillis, maxMillis, greedyMaxMillis);
    }

    /** 표 2: 평균 배정 건수 */
    private String countRow(Scale scale, List<Trial> trials) {
        return "| %s | %.2f | %.2f | %.2f |\n".formatted(scale.label(),
                averageCount(trials, Trial::optimized),
                averageCount(trials, Trial::requestOrder),
                averageCount(trials, Trial::shortestFirst));
    }

    /**
     * 표 3: 그리디 대비 거리 절감률.
     * 덜 배정하면 거리도 짧아지므로, 배정 건수가 같은 시나리오끼리만 비교한다.
     * 음수는 최적화의 거리가 더 길다는 뜻이다.
     */
    private String distanceRow(Scale scale, String greedyName, List<Trial> trials,
                               Function<Trial, OptimizationResult> greedy) {
        List<Trial> comparable = trials.stream()
                .filter(t -> count(t.optimized()) == count(greedy.apply(t)))
                .toList();
        if (comparable.isEmpty()) {
            return "| %s | %s | 0 / %d | - | - | - |\n".formatted(scale.label(), greedyName, trials.size());
        }

        double optimizedKm = comparable.stream().mapToDouble(t -> totalKm(t.optimized())).average().orElse(0);
        double greedyKm = comparable.stream().mapToDouble(t -> totalKm(greedy.apply(t))).average().orElse(0);
        double savingPercent = (greedyKm - optimizedKm) / greedyKm * 100;

        return "| %s | %s | %d / %d | %.1f | %.1f | %.1f%% |\n".formatted(scale.label(), greedyName,
                comparable.size(), trials.size(), optimizedKm, greedyKm, savingPercent);
    }

    private double averageCount(List<Trial> trials, Function<Trial, OptimizationResult> method) {
        return trials.stream().mapToInt(t -> count(method.apply(t))).average().orElse(0);
    }

    private int count(OptimizationResult result) {
        return result.assignments().size();
    }

    private double totalKm(OptimizationResult result) {
        return result.assignments().stream().mapToDouble(Assignment::distanceKm).sum();
    }

    // ---------- 보고서 ----------

    private String report(CharSequence timeRows, CharSequence countRows, CharSequence distanceRows) {
        return """
                # 배차 최적화 측정: %s

                ## 측정 조건
                - 측정일: %s
                - 코드: %s
                - 환경: %s %s, 논리 코어 %d개, Java %s
                - 문제: 규모마다 고정 시드 1~%d (ScenarioGenerator)
                - 거리: 차고지에서 상차지까지의 직선거리 합 (하차지까지의 운송 거리는 포함하지 않음)
                - 물량: 파레트 1~2개 60%%, 3~4개 30%%, 5~8개 10%%로 가정한 값 (실제 통계 아님)

                ## 1. 최적화 계산 시간
                | 주문 x 차량 | 최적 증명 | 평균(ms) | 최대(ms) | 그리디 최대(ms) |
                |---|---|---|---|---|
                %s
                ## 2. 평균 배정 건수
                | 주문 x 차량 | 최적화 | 접수순 그리디 | 최단거리순 그리디 |
                |---|---|---|---|
                %s
                ## 3. 그리디 대비 거리 절감률
                배정 건수가 같은 시나리오만 비교했다. 음수는 최적화의 거리가 더 길다는 뜻이다.

                | 주문 x 차량 | 비교 대상 | 비교한 시나리오 | 최적화(km) | 그리디(km) | 절감률 |
                |---|---|---|---|---|---|
                %s""".formatted(LABEL, LocalDate.now(), measuredCode,
                System.getProperty("os.name"), System.getProperty("os.arch"),
                Runtime.getRuntime().availableProcessors(), System.getProperty("java.version"),
                SEED_COUNT, timeRows, countRows, distanceRows);
    }

    /** 어떤 코드로 쟀는지 남긴다. src에 커밋하지 않은 수정이 있으면 커밋 번호만으로 재현할 수 없으므로 표시한다. */
    private String codeVersion() {
        String commit = git("rev-parse", "--short", "HEAD");
        String changes = git("status", "--porcelain", "--", "src", "build.gradle");
        return changes.isEmpty() ? commit : commit + " (커밋하지 않은 수정 있음)";
    }

    private String git(String... args) {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(args));
        try {
            // git이 출력한 오류 메시지는 콘솔에 그대로 보여 준다.
            Process process = new ProcessBuilder(command)
                    .redirectError(ProcessBuilder.Redirect.INHERIT)
                    .start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            // git은 실패해도 예외가 나지 않고 종료 코드로만 알려 준다. (0이 아니면 실패)
            if (process.waitFor() != 0) {
                throw new IllegalStateException("커밋 번호를 확인할 수 없습니다. 콘솔의 git 오류를 확인해 주십시오.");
            }
            return output;
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException("git을 실행할 수 없습니다.", e);
        }
    }
}