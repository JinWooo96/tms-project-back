package com.tmsproject.dispatch.measurement;

import com.tmsproject.dispatch.measurement.Scenario.OrderSpec;
import com.tmsproject.dispatch.measurement.Scenario.VehicleSpec;
import com.tmsproject.geocoding.dto.GeoPoint;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 고정 시드 시나리오 생성기. (시드, 주문 수, 차량 수)가 같으면 항상 같은 배차 문제를 만든다.
 *
 * 주의: 난수를 뽑는 순서나 횟수, 아래 상수를 바꾸면 같은 시드라도 다른 문제가 된다.
 * 바꾼 뒤에는 이전 측정값과 비교할 수 없으므로 전부 다시 측정해야 한다.
 */
public class ScenarioGenerator {

    // ---------- 위치 (시드 데이터 V2_1의 좌표 기준) ----------

    /** 상차 허브: 녹산, 사상, 양산 */
    private static final List<GeoPoint> PICKUP_HUBS = List.of(
            new GeoPoint(35.087, 128.858),
            new GeoPoint(35.145, 128.988),
            new GeoPoint(35.365, 129.03)
    );

    /** 하차지: 부산·김해·양산·창원 17곳 */
    private static final List<GeoPoint> DELIVERY_POINTS = List.of(
            new GeoPoint(35.1046, 128.9749), // 사하구
            new GeoPoint(35.091, 129.0679),  // 영도구
            new GeoPoint(35.1063, 129.0324), // 중구
            new GeoPoint(35.0979, 129.0243), // 서구
            new GeoPoint(35.2121, 128.9806), // 강서구
            new GeoPoint(35.2285, 128.8894), // 김해시
            new GeoPoint(35.228, 128.6811),  // 창원시
            new GeoPoint(35.163, 129.0532),  // 부산진구
            new GeoPoint(35.1762, 129.0797), // 연제구
            new GeoPoint(35.2046, 129.0838), // 동래구
            new GeoPoint(35.243, 129.092),   // 금정구
            new GeoPoint(35.1972, 128.9903), // 북구
            new GeoPoint(35.1366, 129.0843), // 남구
            new GeoPoint(35.335, 129.0373),  // 양산시
            new GeoPoint(35.2445, 129.2223), // 기장군
            new GeoPoint(35.1631, 129.1635), // 해운대구
            new GeoPoint(35.1456, 129.1131)  // 수영구
    );

    /** 차고지: 강서 미음, 양산 물금 */
    private static final List<GeoPoint> DEPOTS = List.of(
            new GeoPoint(35.137, 128.876),
            new GeoPoint(35.3247, 129.0008)
    );

    /** 기준점에서 흩뿌리는 폭(도). 위도 0.01도는 약 1.1km */
    private static final double PICKUP_SPREAD = 0.03;
    private static final double DELIVERY_SPREAD = 0.01;
    private static final double DEPOT_SPREAD = 0.05;

    // ---------- 난수 분리 ----------

    /** 같은 시드에서 주문용과 차량용 난수열을 서로 다르게 만드는 값 */
    private static final long ORDER_SALT = 1L;
    private static final long VEHICLE_SALT = 2L;

    /** 시나리오 하나를 만든다. */
    public Scenario generate(long seed, int orderCount, int vehicleCount) {
        // 난수 생성기를 따로 두어, 한쪽 설정을 바꿔도 다른 쪽 데이터는 그대로 유지한다.
        Random orderRandom = new Random(mixSeed(seed, ORDER_SALT));
        Random vehicleRandom = new Random(mixSeed(seed, VEHICLE_SALT));

        List<OrderSpec> orders = new ArrayList<>();
        for (int i = 0; i < orderCount; i++) {
            orders.add(createOrder(i + 1L, orderRandom));
        }

        List<VehicleSpec> vehicles = new ArrayList<>();
        for (int i = 0; i < vehicleCount; i++) {
            vehicles.add(createVehicle(i, vehicleRandom));
        }

        // copyOf: 여러 알고리즘이 같은 시나리오를 돌려쓰므로, 중간에 목록이 바뀌지 않게 막는다.
        return new Scenario(seed, List.copyOf(orders), List.copyOf(vehicles));
    }

    /** 주문 1건: 허브 근처에서 상차, 하차지 근처에서 하차, 파레트 화물 1~8개 */
    private OrderSpec createOrder(long id, Random random) {
        GeoPoint origin = scatter(random, PICKUP_HUBS, PICKUP_SPREAD);
        GeoPoint dest = scatter(random, DELIVERY_POINTS, DELIVERY_SPREAD);

        int palletCount = pickPalletCount(random);
        int palletWeightKg = 250 + 10 * random.nextInt(26); // 250~500kg, 10kg 단위
        int palletHeightCm = 100 + 10 * random.nextInt(6);  // 100~150cm, 10cm 단위

        BigDecimal weightKg = BigDecimal.valueOf((long) palletWeightKg * palletCount);
        long volumeCm3 = 110L * 110L * palletHeightCm * palletCount; // 파레트 바닥 110 x 110cm

        return new OrderSpec(id, origin.lat(), origin.lng(), dest.lat(), dest.lng(), weightKg, volumeCm3);
    }

    /** 파레트 수: 1~2개 60%, 3~4개 30%, 5~8개 10% (실제 통계가 아니라 측정을 위한 가정) */
    private int pickPalletCount(Random random) {
        int dice = random.nextInt(10);
        if (dice < 6) {
            return 1 + random.nextInt(2);
        }
        if (dice < 9) {
            return 3 + random.nextInt(2);
        }
        return 5 + random.nextInt(4);
    }

    /** 차량 1대: 톤급은 5대 주기로 고정(1톤 2, 2.5톤 2, 5톤 1), 차고지만 무작위 */
    private VehicleSpec createVehicle(int index, Random random) {
        long id = index + 1L;
        GeoPoint base = scatter(random, DEPOTS, DEPOT_SPREAD);

        return switch (index % 5) {
            case 0, 2 -> new VehicleSpec(id, "1TON", new BigDecimal("1000.00"),
                    160, 280, 170, base.lat(), base.lng());
            case 1, 3 -> new VehicleSpec(id, "2_5TON", new BigDecimal("2500.00"),
                    180, 420, 190, base.lat(), base.lng());
            default -> new VehicleSpec(id, "5TON", new BigDecimal("5000.00"),
                    230, 620, 220, base.lat(), base.lng());
        };
    }

    /** 기준점 하나를 골라 그 주변 ±spread(도) 안에 점을 찍는다. */
    private GeoPoint scatter(Random random, List<GeoPoint> centers, double spread) {
        GeoPoint center = centers.get(random.nextInt(centers.size()));
        double lat = center.lat() + (random.nextDouble() * 2 - 1) * spread;
        double lng = center.lng() + (random.nextDouble() * 2 - 1) * spread;
        return new GeoPoint(lat, lng);
    }

    /**
     * 1, 2, 3처럼 붙어 있는 시드를 서로 멀리 떨어진 값으로 섞는다. (SplitMix64 방식의 비트 섞기)
     * Random은 비슷한 시드를 넣으면 첫 난수도 비슷하게 나오기 때문에 필요하다.
     */
    private static long mixSeed(long seed, long salt) {
        long z = seed * 0x9E3779B97F4A7C15L + salt * 0xD1B54A32D192ED03L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

}
