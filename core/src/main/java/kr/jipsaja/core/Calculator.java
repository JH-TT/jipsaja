package kr.jipsaja.core;

/** 은행권 주택담보대출 규제로 살 수 있는 집값을 계산한다. 기준일은 {@link #RULES_AS_OF}. */
public final class Calculator {
    public static final String RULES_AS_OF = "2026-12-30";
    /** 은행권 차주 단위 DSR 한도(%). */
    static final double DSR_LIMIT = 40;
    static final double DEFAULT_AREA_M2 = 84.9;

    private static final long EOK = 100_000_000L;
    private static final long STEP = 1_000_000L;

    private Calculator() {}

    public static Quote quote(Profile p, Area area, long price, double areaM2) {
        int term = area.termYears(p.termYears());
        int ltv = area.ltvPercent(p.firstTime());

        long loan = price * ltv / 100;
        Limit limit = Limit.LTV;

        long dsr = dsrLoanLimit(p, area);
        if (dsr < loan) {
            loan = dsr;
            limit = Limit.DSR;
        }
        if (area.priceCapped && priceCap(price) < loan) {
            loan = priceCap(price);
            limit = Limit.PRICE_CAP;
        }
        if (p.monthlyLimit() > 0) {
            long own = Loans.principalFor(p.monthlyLimit(), p.ratePercent(), term);
            if (own < loan) {
                loan = own;
                limit = Limit.MONTHLY;
            }
        }

        return build(p, price, areaM2, loan, limit, ltv, p.ratePercent(), term, stressedRate(p, area));
    }

    /** 대출액이 정해진 뒤 세금, 부대비용, 월 상환액을 더한다. reviewRate는 상환 비율을 심사하는 금리. */
    static Quote build(Profile p, long price, double areaM2, long loan, Limit limit, int ltv,
                       double rate, int term, double reviewRate) {
        long tax = Costs.tax(price, areaM2, p.firstTime());
        long brokerage = Costs.brokerage(price);
        long required = price - loan + tax + brokerage + p.extraCost();
        double dsrPercent = p.annualIncome() == 0 ? 0
                : (Loans.monthlyPayment(loan, reviewRate, term) + p.existingMonthlyPay())
                        * 12 * 100.0 / p.annualIncome();
        return new Quote(price, loan, Loans.monthlyPayment(loan, rate, term), tax, brokerage,
                p.extraCost(), required, Math.max(0, required - p.cash()), limit, ltv, term, dsrPercent);
    }

    /** 살 수 있는 가장 비싼 집(100만원 단위). 살 수 있는 집이 없으면 null. */
    public static Quote maxAffordable(Profile p, Area area) {
        // 15억, 25억에서 대출 한도가 줄어 가격에 대해 단조롭지 않으므로 위에서부터 훑는다.
        // 대출은 DSR 한도를 넘을 수 없으니 현금 + DSR 한도보다 비싼 집은 볼 필요가 없다.
        long ceiling = p.cash() + dsrLoanLimit(p, area);
        for (long price = ceiling / STEP * STEP; price > 0; price -= STEP) {
            Quote q = quote(p, area, price, DEFAULT_AREA_M2);
            if (q.affordable()) return q;
        }
        return null;
    }

    static double stressedRate(Profile p, Area area) {
        int term = area.termYears(p.termYears());
        return p.ratePercent() + area.stressRate * p.rateType().stressRatio(term, area.stage3);
    }

    static long dsrLoanLimit(Profile p, Area area) {
        double monthlyRoom = p.annualIncome() * DSR_LIMIT / 100 / 12 - p.existingMonthlyPay();
        return Loans.principalFor(monthlyRoom, stressedRate(p, area), area.termYears(p.termYears()));
    }

    static long priceCap(long price) {
        if (price <= 15 * EOK) return 6 * EOK;
        if (price <= 25 * EOK) return 4 * EOK;
        return 2 * EOK;
    }
}
