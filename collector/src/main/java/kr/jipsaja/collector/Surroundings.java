package kr.jipsaja.collector;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import kr.jipsaja.collector.Place.Kind;

/** 단지에서 가장 가까운 생활시설. 점수는 화면이 매기고 여기서는 거리만 잰다. */
final class Surroundings {
    /** 화면(homes.js의 ENV)과 순서가 같아야 한다. */
    static final List<Kind> KINDS = List.of(Kind.SUBWAY, Kind.SCHOOL, Kind.MART, Kind.PARK, Kind.HOSPITAL);
    private static final double CELL = 0.02; // 위도 기준 약 2.2km
    private static final int REACH = 2;

    private record Cell(Kind kind, int y, int x) {}

    private final Map<Cell, List<Place>> grid = new java.util.HashMap<>();

    Surroundings(List<Place> places) {
        for (Place p : places) {
            if (KINDS.contains(p.kind())) grid.computeIfAbsent(cell(p.kind(), p, 0, 0), k -> new ArrayList<>()).add(p);
        }
    }

    /** 약 3km 안에 없는 시설은 빠진다. */
    Map<Kind, Place> nearest(Place from) {
        Map<Kind, Place> found = new EnumMap<>(Kind.class);
        for (Kind kind : KINDS) {
            double best = 3_000;
            for (int dy = -REACH; dy <= REACH; dy++) {
                for (int dx = -REACH; dx <= REACH; dx++) {
                    for (Place p : grid.getOrDefault(cell(kind, from, dy, dx), List.of())) {
                        double meters = from.metersTo(p);
                        if (meters < best) {
                            best = meters;
                            found.put(kind, p);
                        }
                    }
                }
            }
        }
        return found;
    }

    /** [[거리(m), "이름"], 0, ...] 형식. 없으면 0. */
    String json(Place from) {
        Map<Kind, Place> near = nearest(from);
        return "[" + String.join(",", KINDS.stream().map(kind -> {
            Place p = near.get(kind);
            return p == null ? "0" : "[" + Math.round(from.metersTo(p)) + "," + Json.string(p.name()) + "]";
        }).toList()) + "]";
    }

    private static Cell cell(Kind kind, Place p, int dy, int dx) {
        return new Cell(kind, (int) Math.floor(p.lat() / CELL) + dy, (int) Math.floor(p.lon() / CELL) + dx);
    }
}
