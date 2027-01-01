package kr.jipsaja.collector;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** 지도 위의 한 지점. region은 단지(APT)와 동(DONG)에만 있는 시군구코드다. */
record Place(Kind kind, String region, double lat, double lon, String name) {
    enum Kind { APT, DONG, SUBWAY, SCHOOL, MART, PARK, HOSPITAL }

    private static final double METERS_PER_DEGREE = 111_195;

    /** PlaceUpdater가 만들어 둔 places.tsv를 읽는다. */
    static List<Place> loadAll() throws IOException {
        try (var in = Place.class.getResourceAsStream("/places.tsv");
             var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return reader.lines().filter(line -> !line.isBlank() && !line.startsWith("#")).map(Place::parse).toList();
        }
    }

    static Place parse(String line) {
        String[] c = line.split("\t", 5);
        return new Place(Kind.valueOf(c[0]), c[1], Double.parseDouble(c[2]), Double.parseDouble(c[3]), c[4]);
    }

    String tsv() {
        return String.join("\t", kind.name(), region, "%.5f".formatted(lat), "%.5f".formatted(lon), name);
    }

    String json() {
        return "[%.5f,%.5f]".formatted(lat, lon);
    }

    /** 직선거리(m). 수도권 안의 짧은 거리라 평면으로 계산해도 충분하다. */
    double metersTo(Place other) {
        double y = (lat - other.lat) * METERS_PER_DEGREE;
        double x = (lon - other.lon) * METERS_PER_DEGREE * Math.cos(Math.toRadians(lat));
        return Math.hypot(x, y);
    }
}
