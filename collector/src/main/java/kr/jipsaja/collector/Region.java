package kr.jipsaja.collector;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

record Region(String code, String province, String name, String area) {
    static List<Region> loadAll() throws IOException {
        try (var in = Region.class.getResourceAsStream("/regions.csv");
             var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return reader.lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("#"))
                    .map(line -> line.split(","))
                    .map(c -> new Region(c[0], c[1], c[2], c[3]))
                    .toList();
        }
    }
}
