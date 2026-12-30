package kr.jipsaja.core;

/** 원리금균등상환 계산. */
final class Loans {
    private Loans() {}

    /** 원금 1원당 월 상환액. */
    static double monthlyFactor(double annualPercent, int years) {
        int n = years * 12;
        double r = annualPercent / 100 / 12;
        if (r == 0) return 1.0 / n;
        return r / (1 - Math.pow(1 + r, -n));
    }

    static long monthlyPayment(long principal, double annualPercent, int years) {
        return Math.round(principal * monthlyFactor(annualPercent, years));
    }

    static long principalFor(double monthlyPayment, double annualPercent, int years) {
        return monthlyPayment <= 0 ? 0 : (long) (monthlyPayment / monthlyFactor(annualPercent, years));
    }
}
