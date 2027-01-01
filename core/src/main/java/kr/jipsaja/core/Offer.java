package kr.jipsaja.core;

import java.util.List;

/**
 * 한 상품의 결과. 받을 수 없으면 blocks에 이유가 있고 quote는 null이다.
 * blocks가 비었는데 quote가 null이면 자격은 되지만 모은 돈으로 살 수 있는 집이 없다.
 */
public record Offer(Product product, List<Block> blocks, double ratePercent, Quote quote) {
    public enum Reason { INCOME, ASSETS, AGE, NO_NEWBORN, PRICE, SIZE }

    /** @param limit 넘은 기준. 원, 세, ㎡ 단위이고 없으면 0 */
    public record Block(Reason reason, long limit) {}
}
