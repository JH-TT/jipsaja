package kr.jipsaja.collector;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import kr.jipsaja.collector.Place.Kind;

/** 지도에 표시할 지하철역. */
final class Stations {
    private static final double SAME_STATION = 500;

    private Stations() {}

    /** 노선마다 따로 적힌 환승역은 한 점으로 합치고, 이름 끝에 "역"을 붙인다. */
    static List<Place> merge(List<Place> places) {
        List<Place> merged = new ArrayList<>();
        for (Place p : places) {
            if (p.kind() != Kind.SUBWAY) continue;
            String name = p.name().replaceAll("\\s*\\([^)]*\\)", "").replaceAll("역$", "") + "역";
            if (merged.stream().noneMatch(m -> m.name().equals(name) && m.metersTo(p) < SAME_STATION)) {
                merged.add(new Place(Kind.SUBWAY, "", p.lat(), p.lon(), name));
            }
        }
        return merged;
    }

    static String geoJson(List<Place> places) {
        return merge(places).stream().map(p -> "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[%.5f,%.5f]},\"properties\":{\"name\":%s}}"
                        .formatted(p.lon(), p.lat(), Json.string(p.name())))
                .collect(Collectors.joining(",\n", "{\"type\":\"FeatureCollection\",\"features\":[\n", "\n]}\n"));
    }
}
