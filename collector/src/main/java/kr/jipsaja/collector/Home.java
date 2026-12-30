package kr.jipsaja.collector;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/** 같은 단지, 같은 면적의 거래를 묶은 것. 값은 가장 최근 거래를 쓴다. */
record Home(Trade latest, int count) {
    static List<Home> group(Collection<Trade> trades) {
        return trades.stream()
                .collect(Collectors.groupingBy(
                        t -> List.of(t.dong(), t.jibun(), t.apt(), Math.round(t.areaM2()))))
                .values().stream()
                .map(same -> new Home(same.stream().max(
                        Comparator.comparing(Trade::date).thenComparing(Trade::priceMan)).orElseThrow(), same.size()))
                .sorted(Comparator.comparing((Home h) -> h.latest().priceMan()).reversed()
                        .thenComparing(h -> h.latest().apt()))
                .toList();
    }

    String json() {
        return "{\"n\":" + Json.string(latest.apt()) + ",\"d\":" + Json.string(latest.dong())
                + ",\"m\":" + latest.areaM2() + ",\"y\":" + latest.builtYear()
                + ",\"f\":" + latest.floor() + ",\"t\":\"" + latest.date()
                + "\",\"p\":" + latest.priceMan() + ",\"c\":" + count + "}";
    }
}
