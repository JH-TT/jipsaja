package kr.jipsaja.core;

/**
 * 특정 집값에 대한 계산 결과.
 *
 * @param requiredCash 대출을 최대로 받았을 때 필요한 내 돈
 * @param shortfall    모자란 돈. 0이면 살 수 있다
 */
public record Quote(long price, long loan, long monthlyPayment, long tax, long brokerage,
                    long extraCost, long requiredCash, long shortfall, Limit limit,
                    int ltvPercent, int termYears, double dsrPercent) {
    public boolean affordable() {
        return shortfall == 0;
    }
}
