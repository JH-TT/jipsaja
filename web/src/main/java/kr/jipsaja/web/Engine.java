package kr.jipsaja.web;

import kr.jipsaja.core.Area;
import kr.jipsaja.core.Calculator;
import kr.jipsaja.core.Household;
import kr.jipsaja.core.Jeonse;
import kr.jipsaja.core.Offer;
import kr.jipsaja.core.PolicyLoans;
import kr.jipsaja.core.Profile;
import kr.jipsaja.core.Quote;
import kr.jipsaja.core.RateType;
import java.util.List;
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
        @JSProperty double getDeposit();
        @JSProperty double getJeonseLoan();
        @JSProperty double getJeonsePay();
        @JSProperty boolean isJeonseStay();
        @JSProperty double getMonthlyLimit();
        @JSProperty double getExtraCost();
        @JSProperty boolean isFirstTime();
        @JSProperty String getRateType();
        @JSProperty double getRate();
        @JSProperty int getTerm();
    }

    /** 정책대출 자격을 가르는 가구 조건. */
    public interface Home extends JSObject {
        @JSProperty String getStatus();
        @JSProperty int getAge();
        @JSProperty int getChildren();
        @JSProperty boolean isNewborn();
        @JSProperty boolean isCaresFamily();
        @JSProperty double getApplicantIncome();
        @JSProperty double getNetAssets();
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

    /** 상품별로 빌릴 수 있는 금액. price가 0이면 모은 돈으로 살 수 있는 가장 비싼 집을 기준으로 한다. */
    @JSExport
    public static String loanOffers(Input in, Home home, String area, double price, double areaM2) {
        Household h = new Household(Household.Status.valueOf(home.getStatus()), home.getAge(), home.getChildren(),
                home.isNewborn(), home.isCaresFamily(), (long) home.getApplicantIncome(), (long) home.getNetAssets());
        Area where = Area.valueOf(area);
        List<Offer> offers = price > 0
                ? PolicyLoans.forHome(profile(in), h, where, (long) price, areaM2)
                : PolicyLoans.best(profile(in), h, where);
        StringBuilder out = new StringBuilder("[");
        for (Offer o : offers) {
            if (out.length() > 1) out.append(',');
            out.append("{\"product\":\"").append(o.product().name()).append("\",\"rate\":").append(o.ratePercent())
                    .append(",\"blocks\":[");
            for (int i = 0; i < o.blocks().size(); i++) {
                Offer.Block b = o.blocks().get(i);
                out.append(i == 0 ? "" : ",").append("{\"reason\":\"").append(b.reason().name())
                        .append("\",\"limit\":").append(b.limit()).append('}');
            }
            out.append("],\"quote\":").append(o.quote() == null ? "null" : json(o.quote())).append('}');
        }
        return out.append(']').toString();
    }

    @JSExport
    public static String policyRulesAsOf() {
        return PolicyLoans.RULES_AS_OF;
    }

    @JSExport
    public static String rulesAsOf() {
        return Calculator.RULES_AS_OF;
    }

    private static Profile profile(Input in) {
        Jeonse jeonse = new Jeonse((long) in.getDeposit(), (long) in.getJeonseLoan(), (long) in.getJeonsePay(),
                in.isJeonseStay());
        return new Profile((long) in.getIncome(), jeonse.cashWith((long) in.getCash()),
                jeonse.monthlyPayWith((long) in.getExistingPay()),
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
