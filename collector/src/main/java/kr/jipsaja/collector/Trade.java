package kr.jipsaja.collector;

import java.time.LocalDate;

/** 아파트 매매 한 건. priceMan은 만원 단위. */
record Trade(String dong, String jibun, String apt, double areaM2, int builtYear,
             int floor, LocalDate date, long priceMan) {}
