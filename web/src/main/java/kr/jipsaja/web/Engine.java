package kr.jipsaja.web;

import kr.jipsaja.core.Area;
import kr.jipsaja.core.Calculator;
import kr.jipsaja.core.Profile;
import kr.jipsaja.core.Quote;
import kr.jipsaja.core.RateType;
import org.teavm.jso.JSExport;
import org.teavm.jso.JSObject;
import org.teavm.jso.JSProperty;

/** 화면(JavaScript)이 부르는 입구. 금액은 원 단위 숫자로 주고받는다. */
public final class Engine {
    private Engine() {}

    public interface Input extends JSObject {
        @JSProperty double getIncome();
        @JSProperty double getCash();
        @JSProperty double getExistingPay();
        @JSProperty double getMonthlyLimit();
        @JSProperty double getExtraCost();
        @JSProperty boolean isFirstTime();
        @JSProperty String getRateType();
        @JSProperty double getRate();
        @JSProperty int getTerm();
    }

    public static void main(String[] args) {}

    /** 살 수 있는 가장 비싼 집. 없으면 빈 문자열. */
    @JSExport
    public static String maxAffordable(Input in, String area) {
        Quote q = Calculator.maxAffordable(profile(in), Area.valueOf(area));
        return q == null ? "" : json(q);
    }

    @JSExport
    public static String quote(Input in, String area, double price, double areaM2) {
        return json(Calculator.quote(profile(in), Area.valueOf(area), (long) price, areaM2));
    }

    @JSExport
    public static String rulesAsOf() {
        return Calculator.RULES_AS_OF;
    }

    private static Profile profile(Input in) {
        return new Profile((long) in.getIncome(), (long) in.getCash(), (long) in.getExistingPay(),
                (long) in.getMonthlyLimit(), (long) in.getExtraCost(), in.isFirstTime(),
                RateType.valueOf(in.getRateType()), in.getRate(), in.getTerm());
    }

    private static String json(Quote q) {
        return "{\"price\":" + q.price() + ",\"loan\":" + q.loan() + ",\"monthly\":" + q.monthlyPayment()
                + ",\"tax\":" + q.tax() + ",\"brokerage\":" + q.brokerage() + ",\"extra\":" + q.extraCost()
                + ",\"requiredCash\":" + q.requiredCash() + ",\"shortfall\":" + q.shortfall()
                + ",\"limit\":\"" + q.limit().name() + "\",\"ltv\":" + q.ltvPercent()
                + ",\"term\":" + q.termYears() + ",\"dsr\":" + q.dsrPercent() + "}";
    }
}
