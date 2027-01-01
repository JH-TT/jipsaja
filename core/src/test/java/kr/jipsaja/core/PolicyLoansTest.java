package kr.jipsaja.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import kr.jipsaja.core.Household.Status;
import kr.jipsaja.core.Offer.Reason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PolicyLoansTest {
    static final long MAN = 10_000L;
    static final long EOK = 10_000 * MAN;

    static Profile profile(long incomeMan, boolean firstTime, int term) {
        return new Profile(incomeMan * MAN, 5 * EOK, 0, 0, 300 * MAN, firstTime, RateType.FIXED, 5.0, term);
    }

    static Household home(Status status, int age, int children, boolean newborn, long applicantMan) {
        return new Household(status, age, children, newborn, false, applicantMan * MAN, 2 * EOK);
    }

    static Offer offer(Product product, Profile p, Household h, Area area, long priceMan, double m2) {
        return PolicyLoans.forHome(p, h, area, priceMan * MAN, m2).get(product.ordinal());
    }

    static List<Reason> reasons(Offer o) {
        return o.blocks().stream().map(Offer.Block::reason).toList();
    }

    @ParameterizedTest
    @CsvSource({
            // 상태, 자녀, 생애최초, 소득(만원), 한도(만원). 한도에 걸리도록 상한 가격의 집으로 계산
            "MARRIED,0,false,6000,20000,50000", "MARRIED,0,true,7000,24000,50000",
            "NEWLYWED,0,true,8500,32000,60000", "MARRIED,2,false,7000,32000,60000"})
    void 디딤돌_가구별_한도(Status s, int children, boolean first, long income, long cap, long price) {
        Offer o = offer(Product.DIDIMDOL, profile(income, first, 30), home(s, 35, children, false, income),
                Area.LOCAL, price, 84);
        assertEquals(cap * MAN, o.quote().loan());
        assertEquals(Limit.PRODUCT_CAP, o.quote().limit());
    }

    @ParameterizedTest
    @CsvSource({"MARRIED,0,false,6001", "MARRIED,0,true,7001", "NEWLYWED,0,true,8501", "MARRIED,2,false,7001"})
    void 디딤돌_소득_상한(Status s, int children, boolean first, long income) {
        Offer o = offer(Product.DIDIMDOL, profile(income, first, 30), home(s, 35, children, false, income),
                Area.LOCAL, 30000, 84);
        assertEquals(List.of(Reason.INCOME), reasons(o));
        assertNull(o.quote());
    }

    @Test
    void 신혼은_한_사람_소득으로_심사받을_수_있다() {
        Profile p = profile(11000, true, 30);
        Offer o = offer(Product.DIDIMDOL, p, home(Status.NEWLYWED, 32, 0, false, 5500), Area.CAPITAL, 30000, 84);
        assertEquals(4.25, o.ratePercent(), 1e-9); // 4.15 + 0.3 - 신혼 0.2
        assertEquals(List.of(Reason.INCOME),
                reasons(offer(Product.DIDIMDOL, p, home(Status.NEWLYWED, 32, 0, false, 7000), Area.CAPITAL, 30000, 84)));
        assertNotNull(offer(Product.BOGEUMJARI, p, home(Status.NEWLYWED, 32, 0, false, 7000), Area.CAPITAL, 30000, 84).quote());
    }

    @Test
    void 미혼_단독세대주는_나이와_집이_제한된다() {
        Profile p = profile(4500, true, 30);
        assertEquals(List.of(Reason.AGE),
                reasons(offer(Product.DIDIMDOL, p, home(Status.SINGLE, 29, 0, false, 0), Area.LOCAL, 20000, 59)));
        Household h = home(Status.SINGLE, 30, 0, false, 0);
        assertEquals(List.of(Reason.PRICE, Reason.SIZE),
                reasons(offer(Product.DIDIMDOL, p, h, Area.LOCAL, 30001, 84)));
        assertEquals(2 * EOK, offer(Product.DIDIMDOL, p, h, Area.LOCAL, 30000, 60).quote().loan());
        Household cares = new Household(Status.SINGLE, 29, 0, false, true, 0, 0);
        assertEquals(24_000 * MAN, offer(Product.DIDIMDOL, p, cares, Area.LOCAL, 40000, 84).quote().loan());
    }

    @Test
    void 수도권_디딤돌은_소액임차보증금을_뺀다() {
        Household h = home(Status.NEWLYWED, 35, 0, false, 5000);
        assertEquals(15_500 * MAN, offer(Product.DIDIMDOL, profile(5000, true, 30), h, Area.REGULATED, 30000, 84).quote().loan());
        assertEquals(16_200 * MAN, offer(Product.DIDIMDOL, profile(5000, true, 30), h, Area.CAPITAL, 30000, 84).quote().loan());
        // 연소득 4천만원 이하가 3억원 이하 집을 사면 빼지 않는다
        assertEquals(21_000 * MAN, offer(Product.DIDIMDOL, profile(4000, true, 30), h, Area.REGULATED, 30000, 84).quote().loan());
        assertEquals(24_000 * MAN, offer(Product.DIDIMDOL, profile(5000, true, 30), h, Area.LOCAL, 30000, 84).quote().loan());
    }

    @Test
    void 순자산_기준은_디딤돌에만_있다() {
        Household rich = new Household(Status.MARRIED, 40, 1, true, false, 0, 53_901 * MAN);
        List<Offer> offers = PolicyLoans.forHome(profile(5000, true, 30), rich, Area.LOCAL, 3 * EOK, 84);
        assertEquals(List.of(Reason.ASSETS), reasons(offers.get(Product.DIDIMDOL.ordinal())));
        assertEquals(List.of(Reason.ASSETS), reasons(offers.get(Product.NEWBORN.ordinal())));
        assertNotNull(offers.get(Product.BOGEUMJARI.ordinal()).quote());
    }

    @Test
    void 신생아_특례는_출산과_소득을_본다() {
        Profile p = profile(20000, true, 30);
        assertEquals(List.of(Reason.NO_NEWBORN), reasons(offer(Product.NEWBORN, profile(8000, true, 30),
                home(Status.MARRIED, 35, 1, false, 8000), Area.CAPITAL, 80000, 84)));
        Offer dual = offer(Product.NEWBORN, p, home(Status.MARRIED, 35, 1, true, 10000), Area.CAPITAL, 90000, 84);
        assertEquals(4 * EOK, dual.quote().loan());
        assertEquals(4.5, dual.ratePercent(), 1e-9);
        // 외벌이거나 한 사람이 1억 3천만원을 넘으면 안 된다
        for (long applicant : new long[] {20000, 13001, 6000}) {
            assertEquals(List.of(Reason.INCOME), reasons(offer(Product.NEWBORN, p,
                    home(Status.MARRIED, 35, 1, true, applicant), Area.CAPITAL, 90000, 84)));
        }
    }

    @ParameterizedTest
    @CsvSource({"SINGLE,0,7000,true", "SINGLE,0,7001,false", "NEWLYWED,0,8500,true", "NEWLYWED,0,8501,false",
            "MARRIED,1,9000,true", "MARRIED,1,9001,false", "MARRIED,2,10000,true", "MARRIED,2,10001,false"})
    void 보금자리론_소득_상한(Status s, int children, long income, boolean ok) {
        Offer o = offer(Product.BOGEUMJARI, profile(income, true, 30), home(s, 35, children, false, income),
                Area.CAPITAL, 60000, 100);
        assertEquals(ok, o.blocks().isEmpty());
        if (ok) assertEquals(42_000 * MAN, o.quote().loan());
    }

    @Test
    void 보금자리론_규제지역_비율과_금리() {
        Household h = home(Status.MARRIED, 45, 1, false, 8000);
        // 생애최초가 아니고 소득이 7천만원을 넘으면 LTV 60%, DTI 50%
        assertEquals(30_000 * MAN, offer(Product.BOGEUMJARI, profile(8000, false, 30), h, Area.REGULATED, 50000, 84).quote().loan());
        assertEquals(35_000 * MAN, offer(Product.BOGEUMJARI, profile(7000, false, 30), h, Area.REGULATED, 50000, 84).quote().loan());
        assertEquals(5.4, offer(Product.BOGEUMJARI, profile(7000, false, 30), h, Area.REGULATED, 50000, 84).ratePercent(), 1e-9);
        // 신혼 0.3 + 청년 0.1 + 3자녀 0.7은 1.0%p까지만 깎인다
        assertEquals(4.2, offer(Product.BOGEUMJARI, profile(7000, false, 30),
                home(Status.NEWLYWED, 35, 3, false, 7000), Area.CAPITAL, 50000, 84).ratePercent(), 1e-9);
    }

    @ParameterizedTest
    @CsvSource({"SINGLE,39,40", "SINGLE,40,30", "NEWLYWED,49,40", "NEWLYWED,50,30"})
    void 보금자리론_40년_만기는_나이를_본다(Status s, int age, int expected) {
        Offer o = offer(Product.BOGEUMJARI, profile(5000, true, 40), home(s, age, 0, false, 5000), Area.LOCAL, 30000, 84);
        assertEquals(expected, o.quote().termYears());
        assertEquals(30, offer(Product.DIDIMDOL, profile(5000, true, 40),
                home(Status.MARRIED, 35, 0, false, 5000), Area.LOCAL, 30000, 84).quote().termYears());
    }

    @Test
    void 소득이_적으면_DTI가_한도를_정한다() {
        Offer o = offer(Product.BOGEUMJARI, profile(2400, true, 30), home(Status.SINGLE, 45, 0, false, 0), Area.LOCAL, 60000, 84);
        assertEquals(Limit.DTI, o.quote().limit());
        assertTrue(o.quote().monthlyPayment() <= 120 * MAN);
    }

    @Test
    void 집을_정하지_않으면_살_수_있는_가장_비싼_집을_찾는다() {
        Profile p = new Profile(5000 * MAN, EOK, 0, 0, 300 * MAN, true, RateType.FIXED, 5.0, 30);
        Household h = home(Status.NEWLYWED, 32, 0, false, 5000);
        for (Area area : Area.values()) {
            for (Offer o : PolicyLoans.best(p, h, area)) {
                if (o.product() == Product.NEWBORN) continue;
                assertTrue(o.quote().affordable());
                Offer next = offer(o.product(), p, h, area, o.quote().price() / MAN + 100, 84.9);
                assertTrue(next.quote() == null || !next.quote().affordable());
            }
        }
    }
}
