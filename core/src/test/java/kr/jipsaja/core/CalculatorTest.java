package kr.jipsaja.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class CalculatorTest {
    static final long MAN = 10_000L;
    static final long EOK = 10_000 * MAN;

    static Profile profile(long income, long cash, boolean firstTime) {
        return new Profile(income, cash, 0, 0, 300 * MAN, firstTime, RateType.VARIABLE, 5.0, 30);
    }

    @Test
    void 원리금균등_월상환액() {
        // 3억, 연 5%, 30년: 널리 쓰이는 공식값 1,610,465원
        assertEquals(1_610_465, Loans.monthlyPayment(3 * EOK, 5.0, 30));
        assertEquals(1_000_000, Loans.monthlyPayment(360_000_000, 0, 30));
    }

    @ParameterizedTest
    @CsvSource({"REGULATED,false,40", "REGULATED,true,70", "CAPITAL,false,70",
            "CAPITAL,true,70", "LOCAL,false,70", "LOCAL,true,80"})
    void 지역별_LTV(Area area, boolean firstTime, int expected) {
        // 소득이 충분하면 5억 집에서는 LTV가 대출액을 정한다
        Quote q = Calculator.quote(profile(5 * EOK, 5 * EOK, firstTime), area, 5 * EOK, 84);
        assertEquals(Limit.LTV, q.limit());
        assertEquals(5 * EOK * expected / 100, q.loan());
    }

    @ParameterizedTest
    @CsvSource({"150000,60000", "150001,40000", "250000,40000", "250001,20000"})
    void 집값별_한도(long priceMan, long capMan) {
        Quote q = Calculator.quote(profile(10 * EOK, 0, true), Area.REGULATED, priceMan * MAN, 84);
        assertEquals(Limit.PRICE_CAP, q.limit());
        assertEquals(capMan * MAN, q.loan());
    }

    @Test
    void 지방은_집값별_한도가_없다() {
        Quote q = Calculator.quote(profile(10 * EOK, 0, false), Area.LOCAL, 20 * EOK, 84);
        assertEquals(14 * EOK, q.loan());
    }

    @Test
    void 변동금리_스트레스는_수도권_3_지방_075() {
        Profile p = profile(6000 * MAN, EOK, false);
        assertEquals(8.0, Calculator.stressedRate(p, Area.REGULATED), 1e-9);
        assertEquals(8.0, Calculator.stressedRate(p, Area.CAPITAL), 1e-9);
        assertEquals(5.75, Calculator.stressedRate(p, Area.LOCAL), 1e-9);
    }

    @ParameterizedTest
    @CsvSource({"HYBRID_5Y,30,true,0.8", "HYBRID_5Y,30,false,0.6", "HYBRID_5Y,15,true,0.6",
            "HYBRID_5Y,10,true,0.4", "PERIODIC_5Y,30,true,0.4", "PERIODIC_5Y,30,false,0.3",
            "PERIODIC_5Y,10,false,0.1", "FIXED,30,true,0", "HYBRID_5Y,5,true,0"})
    void 고정기간_비중별_스트레스_비율(RateType type, int term, boolean stage3, double expected) {
        assertEquals(expected, type.stressRatio(term, stage3), 1e-9);
    }

    @Test
    void DSR이_40퍼센트를_넘지_않고_기존대출만큼_줄어든다() {
        Profile base = profile(6000 * MAN, 10 * EOK, false);
        Quote q = Calculator.quote(base, Area.CAPITAL, 8 * EOK, 84);
        assertEquals(Limit.DSR, q.limit());
        assertEquals(40.0, q.dsrPercent(), 0.001);

        Profile debt = new Profile(6000 * MAN, 10 * EOK, 50 * MAN, 0, 0, false, RateType.VARIABLE, 5, 30);
        Quote less = Calculator.quote(debt, Area.CAPITAL, 8 * EOK, 84);
        assertEquals(40.0, less.dsrPercent(), 0.001);
        assertTrue(less.loan() < q.loan());
    }

    @Test
    void 수도권은_만기가_30년으로_제한된다() {
        Profile p = new Profile(6000 * MAN, EOK, 0, 0, 0, false, RateType.VARIABLE, 5, 40);
        assertEquals(30, Calculator.quote(p, Area.CAPITAL, 3 * EOK, 84).termYears());
        assertEquals(40, Calculator.quote(p, Area.LOCAL, 3 * EOK, 84).termYears());
    }

    @Test
    void 직접_정한_월상환액을_지킨다() {
        Profile p = new Profile(EOK, 5 * EOK, 0, 100 * MAN, 0, false, RateType.VARIABLE, 5, 30);
        Quote q = Calculator.quote(p, Area.CAPITAL, 6 * EOK, 84);
        assertEquals(Limit.MONTHLY, q.limit());
        assertEquals(100.0 * MAN, q.monthlyPayment(), 1);
    }

    @ParameterizedTest
    @CsvSource({
            // 만원 단위 집값, 면적, 생애최초, 세금 합계(원)
            "50000,84,false,5500000", "50000,84,true,3500000", "60000,84,false,6600000",
            "75000,84,false,16500000", "90000,84,false,29700000", "100000,84,false,33000000",
            "100000,100,false,35000000", "120000,84,true,37600000", "120001,84,true,39600330"})
    void 취득_관련_세금(long priceMan, double area, boolean firstTime, long expected) {
        assertEquals(expected, Costs.tax(priceMan * MAN, area, firstTime));
    }

    @ParameterizedTest
    @CsvSource({"4000,264000", "4900,275000", "19000,880000", "20000,880000", "50000,2200000",
            "90000,4950000", "120000,7920000", "150000,11550000"})
    void 중개보수_상한과_부가세(long priceMan, long expected) {
        assertEquals(expected, Costs.brokerage(priceMan * MAN));
    }

    @ParameterizedTest
    @EnumSource(Area.class)
    void 최대_집값은_살_수_있고_더_비싼_집은_못_산다(Area area) {
        for (long income : new long[] {0, 3000, 6000, 12000, 50000}) {
            for (long cash : new long[] {1000, 10000, 40000, 150000, 300000}) {
                for (boolean first : new boolean[] {true, false}) {
                    Profile p = profile(income * MAN, cash * MAN, first);
                    Quote max = Calculator.maxAffordable(p, area);
                    assertNotNull(max);
                    assertTrue(max.affordable());
                    for (long up = 100 * MAN; up <= 30 * EOK; up += 700 * MAN) {
                        assertFalse(Calculator.quote(p, area, max.price() + up, 84.9).affordable());
                    }
                }
            }
        }
    }

    @Test
    void 돈이_없으면_살_수_있는_집이_없다() {
        assertNull(Calculator.maxAffordable(profile(6000 * MAN, 0, true), Area.LOCAL));
    }

    @Test
    void 잘못된_입력은_거부한다() {
        assertThrows(IllegalArgumentException.class, () -> profile(-1, 0, true));
        assertThrows(IllegalArgumentException.class,
                () -> new Profile(1, 1, 0, 0, 0, true, RateType.FIXED, Double.NaN, 30));
    }
}
