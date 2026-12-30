package kr.jipsaja.core;

/** 무주택자가 1주택을 살 때 드는 세금과 중개보수. */
final class Costs {
    private static final long EOK = 100_000_000L;

    private Costs() {}

    /** 취득세 + 지방교육세 + 농어촌특별세. 생애최초 감면은 취득세 본세에만 반영한다. */
    static long tax(long price, double areaM2, boolean firstTime) {
        double rate; // 취득세율(%)
        if (price <= 6 * EOK) {
            rate = 1;
        } else if (price <= 9 * EOK) {
            // 지방세법 제11조: 취득가액 x 2/3억원 - 3, 소수점 다섯째 자리에서 반올림한 비율
            rate = Math.round((price * 2.0 / (3 * EOK) - 3) * 100) / 100.0;
        } else {
            rate = 3;
        }
        long acquisition = Math.round(price * rate / 100);
        long education = Math.round(price * rate / 1000);
        long rural = areaM2 > 85 ? Math.round(price * 0.002) : 0;
        if (firstTime && price <= 12 * EOK) acquisition -= Math.min(acquisition, 2_000_000L);
        return acquisition + education + rural;
    }

    /** 중개보수 상한에 부가세 10%를 더한 금액. */
    static long brokerage(long price) {
        double fee;
        if (price < 50_000_000L) fee = Math.min(price * 0.006, 250_000);
        else if (price < 2 * EOK) fee = Math.min(price * 0.005, 800_000);
        else if (price < 9 * EOK) fee = price * 0.004;
        else if (price < 12 * EOK) fee = price * 0.005;
        else if (price < 15 * EOK) fee = price * 0.006;
        else fee = price * 0.007;
        return Math.round(fee * 1.1);
    }
}
