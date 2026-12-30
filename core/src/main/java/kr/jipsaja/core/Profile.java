package kr.jipsaja.core;

/**
 * 사는 사람의 조건. 금액은 모두 원 단위.
 *
 * @param annualIncome       세전 연소득(합산할 배우자 소득 포함)
 * @param cash               집을 사는 데 쓸 수 있는 돈
 * @param existingMonthlyPay 기존 대출의 월 원리금
 * @param monthlyLimit       스스로 정한 월 상환 상한. 0이면 제한 없음
 * @param extraCost          등기, 이사 등 직접 정한 기타 비용
 * @param ratePercent        예상 대출 금리(연 %)
 */
public record Profile(long annualIncome, long cash, long existingMonthlyPay, long monthlyLimit,
                      long extraCost, boolean firstTime, RateType rateType,
                      double ratePercent, int termYears) {
    public Profile {
        if (annualIncome < 0 || cash < 0 || existingMonthlyPay < 0 || monthlyLimit < 0 || extraCost < 0) {
            throw new IllegalArgumentException("금액은 0 이상이어야 합니다");
        }
        if (!(ratePercent >= 0 && ratePercent <= 30)) {
            throw new IllegalArgumentException("금리는 0~30% 사이여야 합니다");
        }
        if (termYears < 1 || termYears > 50) {
            throw new IllegalArgumentException("만기는 1~50년 사이여야 합니다");
        }
    }
}
