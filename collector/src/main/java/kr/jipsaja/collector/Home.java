package kr.jipsaja.collector;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/** 같은 단지, 같은 면적의 거래를 최근 순으로 묶은 것. 값은 가장 최근 거래를 쓴다. */
record Home(List<Trade> trades) {
    private static final int HISTORY = 8;

    Trade latest() {
        return trades.getFirst();
    }

    static List<Home> group(Collection<Trade> trades) {
        return trades.stream()
                .collect(Collectors.groupingBy(
                        t -> List.of(t.dong(), t.jibun(), t.apt(), Math.round(t.areaM2()))))
                .values().stream()
                .map(same -> new Home(same.stream().sorted(
                        Comparator.comparing(Trade::date).thenComparing(Trade::priceMan).reversed()).toList()))
                .sorted(Comparator.comparing((Home h) -> h.latest().priceMan()).reversed()
                        .thenComparing(h -> h.latest().apt()))
                .toList();
    }

    /** at은 단지 위치. 찾지 못했으면 null이고 a(위치)와 e(주변 시설)를 뺀다. */
    String json(Place at, Surroundings surroundings) {
        Trade latest = latest();
        String where = at == null ? "" : ",\"a\":" + at.json() + ",\"e\":" + surroundings.json(at);
        return "{\"n\":" + Json.string(latest.apt()) + ",\"d\":" + Json.string(latest.dong())
                + ",\"m\":" + latest.areaM2() + ",\"y\":" + latest.builtYear()
                + ",\"p\":" + latest.priceMan() + ",\"c\":" + trades.size()
                + ",\"h\":[" + trades.stream().limit(HISTORY)
                        .map(t -> "[\"" + t.date() + "\"," + t.priceMan() + "," + t.floor() + "]")
                        .collect(Collectors.joining(",")) + "]" + where + "}";
    }
}
