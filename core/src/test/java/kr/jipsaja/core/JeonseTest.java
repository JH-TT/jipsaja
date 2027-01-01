package kr.jipsaja.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class JeonseTest {
    static final long MAN = 10_000L;

    @Test
    void 전세에서_나오면_대출을_갚고_남은_보증금을_쓴다() {
        Jeonse j = new Jeonse(30_000 * MAN, 20_000 * MAN, 70 * MAN, false);
        assertEquals(15_000 * MAN, j.cashWith(5_000 * MAN));
        assertEquals(10 * MAN, j.monthlyPayWith(10 * MAN));
    }

    @Test
    void 계속_살면_보증금은_못_쓰고_이자만_심사에_들어간다() {
        Jeonse j = new Jeonse(30_000 * MAN, 20_000 * MAN, 70 * MAN, true);
        assertEquals(5_000 * MAN, j.cashWith(5_000 * MAN));
        assertEquals(80 * MAN, j.monthlyPayWith(10 * MAN));
    }

    @Test
    void 보증금보다_대출이_많으면_모은_돈에서_갚는다() {
        Jeonse j = new Jeonse(10_000 * MAN, 12_000 * MAN, 0, false);
        assertEquals(3_000 * MAN, j.cashWith(5_000 * MAN));
        assertEquals(0, j.cashWith(1_000 * MAN));
    }
}
