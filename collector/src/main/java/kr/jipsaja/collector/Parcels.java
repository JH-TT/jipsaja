package kr.jipsaja.collector;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** 지번의 위치. ParcelUpdater가 국토교통부 연속지적도형정보에서 뽑아 둔 parcels.tsv.gz를 읽는다. */
final class Parcels {
    private final Map<String, double[]> spots = new HashMap<>();

    Parcels(List<String> lines) {
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] c = line.split("\t");
            spots.put(String.join("\t", c[0], c[1], c[2]), new double[] {Double.parseDouble(c[3]), Double.parseDouble(c[4])});
        }
    }

    static Parcels load() throws IOException {
        try (var in = new GZIPInputStream(Parcels.class.getResourceAsStream("/parcels.tsv.gz"));
             var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return new Parcels(reader.lines().toList());
        }
    }

    static String key(String region, String dong, String jibun) {
        return region + "\t" + dong.strip() + "\t" + jibun.replace(" ", "");
    }

    /** 없으면 null. */
    Place find(String region, Trade trade) {
        double[] at = spots.get(key(region, trade.dong(), trade.jibun()));
        return at == null ? null : new Place(Place.Kind.APT, region, at[0], at[1], trade.apt());
    }
}
