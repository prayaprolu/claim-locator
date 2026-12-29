package com.saipranava.claimlocator.core.geocode;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/**
 * Address store held in memory. Used by tests and for local runs; reads either a raw LINZ export or
 * the prepared import file (detected from the header), plain or gzipped.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class InMemoryAddressStore implements AddressStore {

  private final Map<String, List<AddressRecord>> byRoad = new HashMap<>();

  public InMemoryAddressStore(List<AddressRecord> records) {
    records.forEach(r -> byRoad.computeIfAbsent(r.roadKey(), k -> new ArrayList<>()).add(r));
  }

  public static InMemoryAddressStore fromFile(Path path) throws IOException {
    try (InputStream raw = Files.newInputStream(path)) {
      InputStream in = path.toString().endsWith(".gz") ? new GZIPInputStream(raw) : raw;
      return fromReader(new InputStreamReader(in, StandardCharsets.UTF_8));
    }
  }

  public static InMemoryAddressStore fromReader(Reader reader) throws IOException {
    CSVFormat format = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build();
    List<AddressRecord> records = new ArrayList<>();
    try (CSVParser parser = format.parse(LinzAddressMapper.withoutByteOrderMark(reader))) {
      Map<String, Integer> header = parser.getHeaderMap();
      boolean prepared = header.containsKey(AddressImportFormat.PK);
      if (!prepared) {
        List<String> missing = LinzAddressMapper.missingColumns(header.keySet());
        if (!missing.isEmpty()) {
          throw new IOException("Not a LINZ NZ Addresses export; missing columns " + missing);
        }
      }
      for (CSVRecord row : parser) {
        if (prepared) {
          records.add(AddressImportFormat.fromRow(row::get));
        } else {
          LinzAddressMapper.map(c -> header.containsKey(c) ? row.get(c) : null)
              .ifPresent(records::add);
        }
      }
    }
    return new InMemoryAddressStore(records);
  }

  @Override
  public List<AddressRecord> find(String roadKey, String number) {
    return byRoad.getOrDefault(roadKey, List.of()).stream()
        .filter(r -> r.number().equals(number))
        .limit(MAX_RESULTS)
        .toList();
  }

  public int size() {
    return byRoad.values().stream().mapToInt(List::size).sum();
  }
}
