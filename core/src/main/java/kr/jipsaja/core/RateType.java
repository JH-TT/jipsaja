package kr.jipsaja.core;

/** 금리 유형. 고정 기간이 길수록 DSR에 더하는 스트레스 금리가 줄어든다. */
public enum RateType {
    VARIABLE, HYBRID_5Y, PERIODIC_5Y, FIXED;

    /** 스트레스 금리에 곱하는 비율. 고정 기간 5년이 전체 만기에서 차지하는 비중으로 정한다. */
    double stressRatio(int termYears, boolean stage3) {
        if (this == VARIABLE) return 1.0;
        if (this == FIXED) return 0.0;
        double fixedShare = 5.0 / termYears;
        if (fixedShare >= 0.7) return 0.0;
        int band = fixedShare < 0.3 ? 0 : fixedShare < 0.5 ? 1 : 2;
        double[] ratios = this == HYBRID_5Y
                ? (stage3 ? new double[] {0.8, 0.6, 0.4} : new double[] {0.6, 0.4, 0.2})
                : (stage3 ? new double[] {0.4, 0.3, 0.2} : new double[] {0.3, 0.2, 0.1});
        return ratios[band];
    }
}
