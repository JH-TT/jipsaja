package kr.jipsaja.core;

/** 대출 규제가 달라지는 지역 구분. 스트레스 금리는 변동금리 기준 가산 %p. */
public enum Area {
    /** 서울 전역과 경기 규제지역. */
    REGULATED(40, 70, true, 3.0, true),
    /** 규제지역이 아닌 수도권. */
    CAPITAL(70, 70, true, 3.0, true),
    /** 비수도권. 스트레스 DSR 2단계(1.5% x 50%)가 2027-06-30까지 유지된다. */
    LOCAL(70, 80, false, 0.75, false);

    final int ltvNoHome;
    final int ltvFirstTime;
    final boolean priceCapped;
    final double stressRate;
    final boolean stage3;

    Area(int ltvNoHome, int ltvFirstTime, boolean priceCapped, double stressRate, boolean stage3) {
        this.ltvNoHome = ltvNoHome;
        this.ltvFirstTime = ltvFirstTime;
        this.priceCapped = priceCapped;
        this.stressRate = stressRate;
        this.stage3 = stage3;
    }

    int ltvPercent(boolean firstTime) {
        return firstTime ? ltvFirstTime : ltvNoHome;
    }

    int termYears(int requested) {
        return priceCapped ? Math.min(requested, 30) : requested;
    }
}
