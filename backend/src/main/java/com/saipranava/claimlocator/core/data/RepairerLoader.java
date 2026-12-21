package com.saipranava.claimlocator.core.data;

import com.saipranava.claimlocator.core.model.DataIssue;
import com.saipranava.claimlocator.core.model.GeoPoint;
import com.saipranava.claimlocator.core.model.Repairer;
import com.saipranava.claimlocator.core.model.RepairerStatus;
import com.saipranava.claimlocator.core.model.Zone;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;

/**
 * Parses and validates {@code repairers.csv}.
 *
 * <p>Policy: a repairer we cannot place with confidence is not offered to customers (and is
 * reported). A broken coordinate is only corrected when the correction is a single well-known
 * mistake (lat/lon swapped, or latitude sign lost) <em>and</em> the corrected point falls inside
 * one of the zones the repairer says it services; otherwise the row is dropped.
 *
 * @author Sai Pranava Rayaprolu
 */
public final class RepairerLoader {

  static final String SOURCE = "repairers.csv";
  static final List<String> REQUIRED_COLUMNS =
      List.of(
          "repairer_id",
          "name",
          "zone_ids",
          "latitude",
          "longitude",
          "status",
          "weekly_capacity",
          "phone");

  private static final Pattern REPAIRER_ID = Pattern.compile("[A-Za-z0-9_-]{1,20}");
  private static final Pattern PHONE = Pattern.compile("\\+?[0-9][0-9 ()-]{5,19}");
  private static final int MAX_NAME = 80;

  private final GeometryFactory factory = new GeometryFactory();

  /** Result of loading: usable repairers plus the issues found. */
  public record Result(List<Repairer> repairers, List<DataIssue> issues) {}

  /**
   * @param zoneVersionsById every zone version that was loaded (active or not), used to validate
   *     zone references and to sanity-check coordinate corrections
   */
  public Result load(Reader in, Map<String, List<Zone>> zoneVersionsById) {
    IssueLog log = new IssueLog(SOURCE);
    List<Repairer> repairers = new ArrayList<>();
    Set<String> seenIds = new HashSet<>();

    CSVFormat format =
        CSVFormat.DEFAULT
            .builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .setIgnoreEmptyLines(true)
            .setIgnoreSurroundingSpaces(false)
            .build();
    try (CSVParser parser = format.parse(in)) {
      List<String> missing =
          REQUIRED_COLUMNS.stream().filter(c -> !parser.getHeaderMap().containsKey(c)).toList();
      if (!missing.isEmpty()) {
        throw new DataLoadException(SOURCE + " is missing columns " + missing);
      }
      for (CSVRecord row : parser) {
        Repairer r = parseRow(row, zoneVersionsById, seenIds, log);
        if (r != null) {
          repairers.add(r);
        }
      }
    } catch (IOException e) {
      throw new DataLoadException(SOURCE + " could not be read", e);
    }
    return new Result(repairers, log.issues());
  }

  private Repairer parseRow(
      CSVRecord row, Map<String, List<Zone>> zones, Set<String> seenIds, IssueLog log) {
    String line = "line " + (row.getRecordNumber() + 1);
    if (!row.isConsistent()) {
      log.error(line, "WRONG_COLUMN_COUNT", "Row skipped: unexpected number of columns.");
      return null;
    }

    String id = row.get("repairer_id").strip();
    String ref = id + " (" + line + ")";
    if (!REPAIRER_ID.matcher(id).matches()) {
      log.error(line, "INVALID_REPAIRER_ID", "Row skipped: repairer_id missing or malformed.");
      return null;
    }
    if (!seenIds.add(id)) {
      log.warn(
          ref,
          "DUPLICATE_REPAIRER_ID",
          "Duplicate repairer_id; first row kept, this row ignored so the customer is never"
              + " offered the same repairer twice. Claims team to confirm which row is correct.");
      return null;
    }

    String rawName = row.get("name");
    String name = DisplayText.clean(rawName, MAX_NAME);
    if (name.isEmpty()) {
      log.error(ref, "MISSING_NAME", "Row skipped: no usable display name.");
      return null;
    }
    if (!name.equals(DisplayText.squash(rawName))) {
      log.warn(
          ref, "NAME_SANITISED", "Markup/control characters removed from name: '" + name + "'.");
    }

    RepairerStatus status = parseStatus(row.get("status"), ref, log);

    Set<String> zoneIds = parseZones(row.get("zone_ids"), zones, ref, log);

    GeoPoint location = parseLocation(row, zoneIds, zones, ref, log);
    if (location == null) {
      return null;
    }

    int capacity;
    try {
      capacity = Integer.parseInt(row.get("weekly_capacity").strip());
      if (capacity < 0) {
        throw new NumberFormatException();
      }
    } catch (NumberFormatException e) {
      capacity = 0;
      log.warn(ref, "INVALID_CAPACITY", "weekly_capacity unusable; treated as 0 for tie-breaks.");
    }

    String phone = row.get("phone").strip();
    if (!PHONE.matcher(phone).matches()) {
      log.warn(ref, "INVALID_PHONE", "Phone number unusable; omitted from responses.");
      phone = null;
    } else if (phone.startsWith("0")) {
      log.info(ref, "PHONE_NATIONAL_FORMAT", "Phone in national format; shown as supplied.");
    }

    return new Repairer(id, name, Set.copyOf(zoneIds), location, status, capacity, phone);
  }

  private static RepairerStatus parseStatus(String raw, String ref, IssueLog log) {
    String normalised = raw.strip().toUpperCase(Locale.ROOT);
    try {
      RepairerStatus status = RepairerStatus.valueOf(normalised);
      if (!raw.equals(normalised)) {
        log.info(ref, "STATUS_NORMALISED", "Status '" + raw + "' read as " + normalised + ".");
      }
      return status;
    } catch (IllegalArgumentException e) {
      log.warn(
          ref, "UNKNOWN_STATUS", "Status '" + raw + "' not recognised; treated as not ACTIVE.");
      return RepairerStatus.SUSPENDED;
    }
  }

  private static Set<String> parseZones(
      String raw, Map<String, List<Zone>> zones, String ref, IssueLog log) {
    Set<String> result = new LinkedHashSet<>();
    for (String part : raw.split("\\|")) {
      String zoneId = part.strip().toUpperCase(Locale.ROOT);
      if (zoneId.isEmpty()) {
        continue;
      }
      List<Zone> versions = zones.get(zoneId);
      if (versions == null) {
        log.warn(
            ref,
            "UNKNOWN_ZONE",
            "Zone '" + zoneId + "' does not exist in service_zones; reference ignored.");
        continue;
      }
      if (versions.stream().noneMatch(Zone::active)) {
        log.info(ref, "INACTIVE_ZONE", "Services inactive zone '" + zoneId + "' only.");
      }
      result.add(zoneId);
    }
    if (result.isEmpty()) {
      log.warn(ref, "NO_KNOWN_ZONES", "Repairer services no known zone; it is never offered.");
    }
    return result;
  }

  private GeoPoint parseLocation(
      CSVRecord row, Set<String> zoneIds, Map<String, List<Zone>> zones, String ref, IssueLog log) {
    GeoPoint asWritten;
    try {
      asWritten =
          new GeoPoint(
              Double.parseDouble(row.get("latitude").strip()),
              Double.parseDouble(row.get("longitude").strip()));
    } catch (NumberFormatException e) {
      log.error(ref, "MISSING_COORDINATES", "Row skipped: latitude/longitude missing or invalid.");
      return null;
    }
    if (asWritten.isInNewZealand()) {
      return asWritten;
    }

    GeoPoint swapped = asWritten.swapped();
    if (swapped.isInNewZealand() && insideAnyZone(swapped, zoneIds, zones)) {
      log.warn(
          ref,
          "COORDINATES_SWAPPED",
          "Latitude/longitude were swapped; corrected (corrected point is inside its zone).");
      return swapped;
    }
    GeoPoint flipped = asWritten.withLatitudeSignFlipped();
    if (flipped.isInNewZealand() && insideAnyZone(flipped, zoneIds, zones)) {
      log.warn(
          ref,
          "LATITUDE_SIGN_MISSING",
          "Latitude was positive (northern hemisphere); corrected to negative (corrected point is"
              + " inside its zone).");
      return flipped;
    }
    log.error(
        ref,
        "COORDINATES_OUTSIDE_NZ",
        "Row skipped: location is outside New Zealand and no safe correction exists.");
    return null;
  }

  private boolean insideAnyZone(
      GeoPoint p, Set<String> zoneIds, Map<String, List<Zone>> zonesById) {
    Point point = factory.createPoint(new Coordinate(p.lon(), p.lat()));
    return zoneIds.stream()
        .flatMap(id -> zonesById.getOrDefault(id, List.of()).stream())
        .anyMatch(z -> z.outerShell().covers(point));
  }
}
