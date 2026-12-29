package com.saipranava.claimlocator.tools;

import com.saipranava.claimlocator.core.geocode.AddressImportFormat;
import com.saipranava.claimlocator.core.geocode.AddressRecord;
import com.saipranava.claimlocator.core.geocode.LinzAddressMapper;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;

/**
 * Converts a LINZ "NZ Addresses" CSV export (.csv, .csv.gz or the .zip LINZ delivers) into the
 * gzipped CSV that CDK imports into DynamoDB. Repeatable: same input, same output.
 *
 * <pre>
 * java -cp target/claim-locator-lambda.jar com.saipranava.claimlocator.tools.PrepareAddresses \
 *     ../data/linz/nz-addresses.zip ../data/addresses-import.csv.gz
 * </pre>
 *
 * @author Sai Pranava Rayaprolu
 */
public final class PrepareAddresses {

  public static void main(String[] args) throws IOException {
    if (args.length != 2) {
      System.err.println("Usage: PrepareAddresses <linz-export.csv|.csv.gz|.zip> <out.csv.gz>");
      System.exit(64);
    }
    Path in = Path.of(args[0]);
    Path out = Path.of(args[1]);
    long kept = 0;
    long skipped = 0;
    CSVFormat inFormat = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build();
    CSVFormat outFormat =
        CSVFormat.DEFAULT
            .builder()
            .setHeader(AddressImportFormat.HEADER.toArray(String[]::new))
            .build();

    try (Reader reader = open(in);
        CSVParser parser = inFormat.parse(reader);
        BufferedWriter writer =
            new BufferedWriter(
                new OutputStreamWriter(
                    new GZIPOutputStream(Files.newOutputStream(out)), StandardCharsets.UTF_8));
        CSVPrinter printer = outFormat.print(writer)) {
      Map<String, Integer> header = parser.getHeaderMap();
      var missing = LinzAddressMapper.missingColumns(header.keySet());
      if (!missing.isEmpty()) {
        System.err.println("Not a LINZ NZ Addresses export; missing columns " + missing);
        System.exit(65);
      }
      for (CSVRecord row : parser) {
        Optional<AddressRecord> r =
            LinzAddressMapper.map(c -> header.containsKey(c) ? row.get(c) : null);
        if (r.isPresent()) {
          printer.printRecord(AddressImportFormat.toRow(r.get()));
          kept++;
        } else {
          skipped++;
        }
      }
    }
    System.out.printf(
        "Wrote %,d addresses to %s (%,d rows skipped: proposed, no road or bad coordinates)%n",
        kept, out, skipped);
  }

  private static Reader open(Path path) throws IOException {
    InputStream raw = Files.newInputStream(path);
    String name = path.getFileName().toString().toLowerCase();
    if (name.endsWith(".gz")) {
      raw = new GZIPInputStream(raw);
    } else if (name.endsWith(".zip")) {
      ZipInputStream zip = new ZipInputStream(raw);
      ZipEntry e;
      while ((e = zip.getNextEntry()) != null && !e.getName().toLowerCase().endsWith(".csv")) {
        // skip metadata files LINZ puts in the zip
      }
      if (e == null) {
        throw new IOException("No .csv inside " + path);
      }
      raw = zip;
    }
    return LinzAddressMapper.withoutByteOrderMark(
        new InputStreamReader(raw, StandardCharsets.UTF_8));
  }

  private PrepareAddresses() {}
}
