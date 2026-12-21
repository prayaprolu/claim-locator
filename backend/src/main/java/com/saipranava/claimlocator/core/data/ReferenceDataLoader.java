package com.saipranava.claimlocator.core.data;

import com.saipranava.claimlocator.core.model.DataIssue;
import com.saipranava.claimlocator.core.model.ReferenceData;
import com.saipranava.claimlocator.core.model.Severity;
import com.saipranava.claimlocator.core.model.Zone;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Loads both data files, cross-validates them and reports every issue.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class ReferenceDataLoader {

  private ReferenceDataLoader() {}

  /** Loads the data pack bundled in the jar under {@code /data}. */
  public static ReferenceData fromClasspath(LocalDate today) {
    return load(
        readResource("/data/service_zones.geojson"), readResource("/data/repairers.csv"), today);
  }

  public static ReferenceData fromFiles(Path zones, Path repairers, LocalDate today)
      throws IOException {
    return load(Files.readAllBytes(zones), Files.readAllBytes(repairers), today);
  }

  public static ReferenceData load(byte[] zonesBytes, byte[] repairersBytes, LocalDate today) {
    ZoneLoader.Result zones = new ZoneLoader().load(new ByteArrayInputStream(zonesBytes));
    Map<String, List<Zone>> byId =
        zones.zones().stream()
            .collect(Collectors.groupingBy(Zone::id, LinkedHashMap::new, Collectors.toList()));

    RepairerLoader.Result repairers =
        new RepairerLoader()
            .load(
                new InputStreamReader(
                    new ByteArrayInputStream(repairersBytes), StandardCharsets.UTF_8),
                byId);

    List<DataIssue> issues = new ArrayList<>(zones.issues());
    issues.addAll(crossChecks(byId, today));
    issues.addAll(repairers.issues());

    return new ReferenceData(
        zones.zones(), repairers.repairers(), issues, version(zonesBytes, repairersBytes));
  }

  /** Checks that need the whole zone set: versions and same-priority overlaps on {@code today}. */
  private static List<DataIssue> crossChecks(Map<String, List<Zone>> byId, LocalDate today) {
    List<DataIssue> issues = new ArrayList<>();
    String src = ZoneLoader.SOURCE;
    for (var entry : byId.entrySet()) {
      List<Zone> versions = entry.getValue();
      long effective = versions.stream().filter(z -> z.isEffectiveOn(today)).count();
      if (versions.size() > 1) {
        issues.add(
            new DataIssue(
                Severity.INFO,
                src,
                entry.getKey(),
                "MULTIPLE_VERSIONS",
                versions.size()
                    + " versions of this zone; only the one valid today ("
                    + today
                    + ", NZ time) is used."));
      }
      if (effective > 1) {
        issues.add(
            new DataIssue(
                Severity.WARNING,
                src,
                entry.getKey(),
                "OVERLAPPING_VERSIONS",
                "More than one version is valid today; the most recent valid_from wins."));
      }
    }

    List<Zone> effective =
        byId.values().stream().flatMap(List::stream).filter(z -> z.isEffectiveOn(today)).toList();
    for (int i = 0; i < effective.size(); i++) {
      for (int j = i + 1; j < effective.size(); j++) {
        Zone a = effective.get(i);
        Zone b = effective.get(j);
        if (!a.id().equals(b.id())
            && a.priority() == b.priority()
            && a.geometry().intersection(b.geometry()).getArea() > 0) {
          issues.add(
              new DataIssue(
                  Severity.INFO,
                  src,
                  a.id() + "/" + b.id(),
                  "EQUAL_PRIORITY_OVERLAP",
                  "Zones overlap with equal priority "
                      + a.priority()
                      + "; resolved by the configured tie-break policy."));
        }
      }
    }
    return issues;
  }

  private static byte[] readResource(String path) {
    try (InputStream in = ReferenceDataLoader.class.getResourceAsStream(path)) {
      if (in == null) {
        throw new DataLoadException("Missing bundled resource " + path);
      }
      return in.readAllBytes();
    } catch (IOException e) {
      throw new DataLoadException("Cannot read " + path, e);
    }
  }

  private static String version(byte[] a, byte[] b) {
    try {
      MessageDigest sha = MessageDigest.getInstance("SHA-256");
      sha.update(a);
      sha.update(b);
      return HexFormat.of().formatHex(sha.digest()).substring(0, 12);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
