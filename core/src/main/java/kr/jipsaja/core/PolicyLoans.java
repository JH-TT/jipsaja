package kr.jipsaja.core;

import java.util.ArrayList;
import java.util.List;
import kr.jipsaja.core.Offer.Block;
import kr.jipsaja.core.Offer.Reason;

/**
 * 디딤돌, 신생아 특례 디딤돌, 보금자리론으로 빌릴 수 있는 금액.
 *
 * <p>기준: 주택도시기금 상품 안내와 한국주택금융공사 보금자리론 안내(2027-01-01 확인).
 * 두 기관 상품은 DSR 대신 DTI로 심사한다. DTI에서 기존 대출은 이자만 세지만,
 * 입력이 원리금이라 그대로 더하므로 실제 한도는 더 클 수 있다.
 */
public final class PolicyLoans {
    public static final String RULES_AS_OF = "2027-01-01";

    private static final long MAN = 10_000L;
    private static final long EOK = 10_000 * MAN;
    private static final long STEP = 100 * MAN;
    /** 2027년 디딤돌 순자산 기준. */
    private static final long ASSET_LIMIT = 53_900 * MAN;
    private static final int[] TERMS = {10, 15, 20, 30, 40};

    private static final long[] DIDIMDOL_INCOME = {2000 * MAN, 4000 * MAN, 7000 * MAN, 8500 * MAN};
    private static final double[][] DIDIMDOL_RATE = {
            {2.85, 2.95, 3.05, 3.10}, {3.20, 3.30, 3.40, 3.45}, {3.55, 3.65, 3.75, 3.80}, {3.90, 4.00, 4.10, 4.15}};
    private static final long[] NEWBORN_INCOME = {2000 * MAN, 4000 * MAN, 6000 * MAN, 8500 * MAN, EOK,
            13_000 * MAN, 15_000 * MAN, 17_000 * MAN, 2 * EOK};
    private static final double[][] NEWBORN_RATE = {
            {1.80, 1.90, 2.00, 2.05}, {2.15, 2.25, 2.35, 2.40}, {2.40, 2.50, 2.60, 2.65},
            {2.65, 2.75, 2.85, 2.90}, {2.90, 3.00, 3.10, 3.20}, {3.20, 3.30, 3.40, 3.50},
            {3.50, 3.60, 3.70, 3.80}, {3.85, 3.95, 4.05, 4.15}, {4.20, 4.30, 4.40, 4.50}};
    /** 아낌e 보금자리론 2027년 1월 금리. 매달 바뀐다. */
    private static final double[] BOGEUMJARI_RATE = {5.00, 5.10, 5.15, 5.20, 5.25};

    /** @param dtiIncome DTI에 쓰는 소득. 신혼 1인 소득 특례면 신청자 소득만 */
    private record Terms(long cap, long maxPrice, double maxArea, int ltv, int dti, long dtiIncome,
                         double rate, int years) {}

    private PolicyLoans() {}

    /** 정해 둔 집을 살 때 상품마다 빌릴 수 있는 금액. */
    public static List<Offer> forHome(Profile p, Household h, Area area, long price, double areaM2) {
        List<Offer> offers = new ArrayList<>();
        for (Product product : Product.values()) {
            if (product == Product.BANK) {
                offers.add(new Offer(product, List.of(), p.ratePercent(), Calculator.quote(p, area, price, areaM2)));
                continue;
            }
            List<Block> blocks = new ArrayList<>();
            Terms t = terms(product, p, h, area, blocks);
            if (t != null && price > t.maxPrice) blocks.add(new Block(Reason.PRICE, t.maxPrice));
            if (t != null && areaM2 > t.maxArea) blocks.add(new Block(Reason.SIZE, (long) t.maxArea));
            offers.add(blocks.isEmpty()
                    ? new Offer(product, blocks, t.rate, quote(product, p, area, t, price, areaM2))
                    : new Offer(product, blocks, 0, null));
        }
        return offers;
    }

    /** 집을 정하지 않았을 때 상품마다 살 수 있는 가장 비싼 집과 그때의 대출. */
    public static List<Offer> best(Profile p, Household h, Area area) {
        List<Offer> offers = new ArrayList<>();
        for (Product product : Product.values()) {
            if (product == Product.BANK) {
                offers.add(new Offer(product, List.of(), p.ratePercent(), Calculator.maxAffordable(p, area)));
                continue;
            }
            List<Block> blocks = new ArrayList<>();
            Terms t = terms(product, p, h, area, blocks);
            offers.add(new Offer(product, blocks, t == null ? 0 : t.rate,
                    t == null ? null : maxAffordable(product, p, area, t)));
        }
        return offers;
    }

    private static Quote maxAffordable(Product product, Profile p, Area area, Terms t) {
        double areaM2 = Math.min(t.maxArea, Calculator.DEFAULT_AREA_M2);
        for (long price = Math.min(t.maxPrice, p.cash() + t.cap) / STEP * STEP; price > 0; price -= STEP) {
            Quote q = quote(product, p, area, t, price, areaM2);
            if (q.affordable()) return q;
        }
        return null;
    }

    private static Quote quote(Product product, Profile p, Area area, Terms t, long price, double areaM2) {
        long loan = price * t.ltv / 100 - roomDeduction(product, p, area, price);
        Limit limit = Limit.LTV;
        if (t.cap < loan) {
            loan = t.cap;
            limit = Limit.PRODUCT_CAP;
        }
        double monthlyRoom = t.dtiIncome * (t.dti / 100.0) / 12 - p.existingMonthlyPay();
        long dti = Loans.principalFor(monthlyRoom, t.rate, t.years);
        if (dti < loan) {
            loan = dti;
            limit = Limit.DTI;
        }
        if (p.monthlyLimit() > 0) {
            long own = Loans.principalFor(p.monthlyLimit(), t.rate, t.years);
            if (own < loan) {
                loan = own;
                limit = Limit.MONTHLY;
            }
        }
        loan = Math.max(0, loan) / STEP * STEP;
        return Calculator.build(p, price, areaM2, loan, limit, t.ltv, t.rate, t.years, t.rate);
    }

    /**
     * 수도권 아파트 디딤돌대출에서 빼는 소액임차보증금(방공제).
     * 규제지역은 서울, 그 외 수도권은 과밀억제권역 금액으로 계산해 한도를 넉넉히 잡지 않는다.
     */
    private static long roomDeduction(Product product, Profile p, Area area, long price) {
        if (product != Product.DIDIMDOL || area == Area.LOCAL) return 0;
        if (p.annualIncome() <= 4000 * MAN && price <= 3 * EOK) return 0;
        return (area == Area.REGULATED ? 5500 : 4800) * MAN;
    }

    /** 가구 조건을 확인한다. 자격이 없으면 blocks에 이유를 넣고 null을 돌려준다. */
    private static Terms terms(Product product, Profile p, Household h, Area area, List<Block> blocks) {
        return switch (product) {
            case DIDIMDOL -> didimdol(p, h, area, blocks);
            case NEWBORN -> newborn(p, h, area, blocks);
            case BOGEUMJARI -> bogeumjari(p, h, area, blocks);
            case BANK -> throw new IllegalArgumentException("은행 대출은 Calculator가 계산합니다");
        };
    }

    private static Terms didimdol(Profile p, Household h, Area area, List<Block> blocks) {
        long income = p.annualIncome();
        boolean family = h.newlywed() || h.children() >= 2;
        long incomeLimit = (h.newlywed() ? 8500 : p.firstTime() || h.children() >= 2 ? 7000 : 6000) * MAN;
        boolean oneIncome = income > incomeLimit && h.newlywed() && h.applicantIncome() <= 6000 * MAN;
        if (income > incomeLimit && !oneIncome) blocks.add(new Block(Reason.INCOME, incomeLimit));
        if (h.netAssets() > ASSET_LIMIT) blocks.add(new Block(Reason.ASSETS, ASSET_LIMIT));
        if (h.alone() && h.age() < 30) blocks.add(new Block(Reason.AGE, 30));
        if (!blocks.isEmpty()) return null;

        int term = term(p, 3);
        double rate = oneIncome ? DIDIMDOL_RATE[3][term] + 0.3
                : DIDIMDOL_RATE[band(DIDIMDOL_INCOME, income)][term];
        if (area == Area.LOCAL) rate -= 0.2;
        double discount = h.children() >= 3 ? 0.7 : h.children() == 2 ? 0.5 : h.children() == 1 ? 0.3
                : h.newlywed() || p.firstTime() ? 0.2 : 0;
        if (h.singleParent() && income <= 6000 * MAN) discount = Math.max(discount, 0.5);
        rate = Math.max(1.5, rate - discount);

        long cap = h.alone() ? (p.firstTime() ? 2 * EOK : 15_000 * MAN)
                : family ? 32_000 * MAN : p.firstTime() ? 24_000 * MAN : 2 * EOK;
        long maxPrice = h.alone() ? 3 * EOK : family ? 6 * EOK : 5 * EOK;
        return new Terms(cap, maxPrice, h.alone() ? 60 : 85, fundLtv(p, area), 60,
                oneIncome ? h.applicantIncome() : income, rate, TERMS[term]);
    }

    private static Terms newborn(Profile p, Household h, Area area, List<Block> blocks) {
        long income = p.annualIncome();
        long applicant = Math.min(h.applicantIncome(), income);
        long higher = Math.max(applicant, income - applicant);
        boolean dual = h.status() != Household.Status.SINGLE && applicant > 0 && applicant < income;
        boolean incomeOk = income <= 13_000 * MAN || dual && income <= 2 * EOK && higher <= 13_000 * MAN;
        if (!h.newborn()) blocks.add(new Block(Reason.NO_NEWBORN, 0));
        if (!incomeOk) blocks.add(new Block(Reason.INCOME, dual && higher <= 13_000 * MAN ? 2 * EOK : 13_000 * MAN));
        if (h.netAssets() > ASSET_LIMIT) blocks.add(new Block(Reason.ASSETS, ASSET_LIMIT));
        if (!blocks.isEmpty()) return null;

        int term = term(p, 3);
        double rate = NEWBORN_RATE[band(NEWBORN_INCOME, income)][term] - (area == Area.LOCAL ? 0.2 : 0);
        return new Terms(4 * EOK, 9 * EOK, 85, fundLtv(p, area), 60, income, rate, TERMS[term]);
    }

    private static Terms bogeumjari(Profile p, Household h, Area area, List<Block> blocks) {
        long income = p.annualIncome();
        long incomeLimit = (h.children() >= 2 ? 10_000 : h.children() == 1 ? 9000 : h.newlywed() ? 8500 : 7000) * MAN;
        boolean oneIncome = income > incomeLimit && h.newlywed() && h.applicantIncome() <= 7000 * MAN;
        if (income > incomeLimit && !oneIncome) {
            blocks.add(new Block(Reason.INCOME, incomeLimit));
            return null;
        }

        int term = term(p, h.age() < (h.newlywed() ? 50 : 40) ? 4 : 3);
        boolean low = income <= 7000 * MAN;
        double discount = 0;
        if (low && h.age() < 40) discount += 0.1;
        if (low && h.newlywed()) discount += 0.3;
        else if (low && h.newborn()) discount += 0.2;
        if (low && h.singleParent()) discount += 0.7;
        if (income <= EOK) discount += h.children() >= 3 ? 0.7 : h.children() == 2 ? 0.5 : 0;
        double rate = BOGEUMJARI_RATE[term] - Math.min(1.0, discount) + (area == Area.REGULATED ? 0.2 : 0);

        // 규제지역이어도 생애최초이거나 연소득 7천만원 이하 무주택자면 비율을 깎지 않는다.
        int cut = area == Area.REGULATED && !p.firstTime() && !low ? 10 : 0;
        long cap = p.firstTime() ? 42_000 * MAN : h.children() >= 2 ? 4 * EOK : 36_000 * MAN;
        return new Terms(cap, 6 * EOK, Double.MAX_VALUE, fundLtv(p, area) - cut, 60 - cut,
                oneIncome ? h.applicantIncome() : income, rate, TERMS[term]);
    }

    private static int fundLtv(Profile p, Area area) {
        return p.firstTime() && area == Area.LOCAL ? 80 : 70;
    }

    /** 고른 만기 이하에서 상품이 허용하는 가장 긴 만기의 위치. */
    private static int term(Profile p, int longest) {
        int i = longest;
        while (i > 0 && TERMS[i] > p.termYears()) i--;
        return i;
    }

    private static int band(long[] limits, long income) {
        int i = 0;
        while (income > limits[i]) i++;
        return i;
    }
}
