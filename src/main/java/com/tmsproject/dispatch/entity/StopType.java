package com.tmsproject.dispatch.entity;

/**
 * 정류장 종류.
 * START(차고지 출발) → PICKUP(상차)·DELIVERY(하차)가 섞여 반복 → RETURN(차고지 복귀)
 */
public enum StopType {
    START,
    PICKUP,
    DELIVERY,
    RETURN;

    /** 주문을 싣거나 내리는 정류장인지 여부. 차고지(START, RETURN)는 주문이 없다. */
    public boolean hasOrder() {
        return this == PICKUP || this == DELIVERY;
    }
}