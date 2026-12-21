package com.saipranava.claimlocator.tools;

import com.saipranava.claimlocator.core.LocateService;
import com.saipranava.claimlocator.core.data.DataLoadException;
import com.saipranava.claimlocator.core.data.ReferenceDataLoader;
import com.saipranava.claimlocator.core.model.DataIssue;
import com.saipranava.claimlocator.core.model.ReferenceData;
import com.saipranava.claimlocator.core.model.Severity;
import java.nio.file.Path;
import java.time.LocalDate;

/**
 * Data-quality report for the claims team (and the CI gate on data changes).
 *
 * <pre>
 * java -cp target/claim-locator-lambda.jar com.saipranava.claimlocator.tools.ValidateData \
 *     ../data/service_zones.geojson ../data/repairers.csv [--strict]
 * </pre>
 *
 * Exit 0 = usable; 1 = ERROR issues and --strict; 2 = files unusable.
 */
public final class ValidateData {

  public static void main(String[] args) throws Exception {
    if (args.length < 2) {
      System.err.println("Usage: ValidateData <zones.geojson> <repairers.csv> [--strict]");
      System.exit(64);
    }
    boolean strict = args.length > 2 && args[2].equals("--strict");
    ReferenceData data;
    try {
      data =
          ReferenceDataLoader.fromFiles(
              Path.of(args[0]), Path.of(args[1]), LocalDate.now(LocateService.NZ));
    } catch (DataLoadException e) {
      System.err.println("UNUSABLE: " + e.getMessage());
      System.exit(2);
      return;
    }
    System.out.printf(
        "Data version %s: %d zone versions, %d usable repairers, %d issues%n",
        data.version(), data.zones().size(), data.repairers().size(), data.issues().size());
    data.issues().forEach(i -> System.out.println("  " + i));
    boolean hasErrors =
        data.issues().stream().map(DataIssue::severity).anyMatch(Severity.ERROR::equals);
    System.exit(strict && hasErrors ? 1 : 0);
  }

  private ValidateData() {}
}
