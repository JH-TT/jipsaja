package kr.jipsaja.core;

/**
 * 지금 사는 전셋집. 집을 사며 나오면 보증금으로 전세대출을 갚고 남은 돈을 쓴다.
 * 계속 살면 보증금을 쓸 수 없고 전세대출 이자가 상환 비율에 들어간다.
 *
 * @param monthlyInterest 전세대출의 월 이자. DSR은 전세대출의 원금을 세지 않는다
 */
public record Jeonse(long deposit, long loan, long monthlyInterest, boolean staying) {
    public Jeonse {
        if (deposit < 0 || loan < 0 || monthlyInterest < 0) {
            throw new IllegalArgumentException("금액은 0 이상이어야 합니다");
        }
    }

    /** 집 살 때 쓸 수 있는 돈. 보증금으로 전세대출을 다 못 갚으면 모은 돈에서 갚는다. */
    public long cashWith(long savings) {
        return staying ? savings : Math.max(0, savings + deposit - loan);
    }

    public long monthlyPayWith(long otherPay) {
        return staying ? otherPay + monthlyInterest : otherPay;
    }
}
